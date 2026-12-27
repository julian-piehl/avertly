"""Own sounds: uploaded in HA, re-encoded by ffmpeg, loaded by the devices in advance.

See docs/technical/system/sounds.md. Only the integration's own encoding is kept and sent,
never the upload, so whatever a file hides never reaches a device.
"""

import asyncio
import hashlib
import logging
import struct
import tempfile
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

from homeassistant.components.ffmpeg import get_ffmpeg_manager
from homeassistant.components.file_upload import process_uploaded_file
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.helpers.storage import STORAGE_DIR
from homeassistant.util.hass_dict import HassKey

from .const import DOMAIN, OWN_SOUND_PREFIX, STORAGE_FOLDER, BuiltInSound

_LOGGER = logging.getLogger(__name__)

OPTION_SOUNDS = "sounds"
MAX_UPLOAD = 5 * 1024 * 1024
MAX_SECONDS = 60
# What the API may send (spec/openapi.yaml, Sound.size); 60 s of 64 kbit/s Opus is about 0.5 MB
MAX_SOUND = 2 * 1024 * 1024
MAX_SOUNDS = 20
ENCODE_TIMEOUT = 60
# Bytes: the largest single allocation ffmpeg may make, and how much of its error output is kept
FFMPEG_MAX_ALLOC = 16 * 1024 * 1024
FFMPEG_MAX_LOG = 4096
OPUS_RATE = 48000

# The upload's first bytes decide the only demuxer ffmpeg may use, so a file cannot pose as another format
SIGNATURES: tuple[tuple[int, bytes, str], ...] = (
    (0, b"OggS", "ogg"),
    (0, b"fLaC", "flac"),
    (0, b"ID3", "mp3"),
    (4, b"ftyp", "mov"),
)


# English names, where HA cannot translate: a siren's tones, and the fallback of selector options
BUILT_IN_NAMES = {
    BuiltInSound.FALLING_TONE: "Falling tone (DIN 33404)",
    BuiltInSound.GLASS: "Glass",
    BuiltInSound.MARIMBA: "Marimba",
    BuiltInSound.DEVICE_ALARM: "Device's alarm sound",
    BuiltInSound.DEVICE_RINGTONE: "Device's ringtone",
}


class SoundError(Exception):
    """An upload Avertly cannot use; the code is the form's error key."""

    def __init__(self, code: str) -> None:
        super().__init__(code)
        self.code = code


@dataclass(frozen=True, slots=True, kw_only=True)
class Sound:
    sound_id: str
    name: str
    size: int
    sha256: str

    @property
    def value(self) -> str:
        """How an alarm names it."""
        return f"{OWN_SOUND_PREFIX}{self.sound_id}"

    def as_option(self) -> dict[str, Any]:
        return asdict(self)

    def as_api(self) -> dict[str, Any]:
        return {"id": self.sound_id, "name": self.name, "size": self.size, "sha256": self.sha256}


def sounds(entry: ConfigEntry) -> list[Sound]:
    return [Sound(**s) for s in entry.options.get(OPTION_SOUNDS, [])]


def sound(entry: ConfigEntry, sound_id: str) -> Sound | None:
    return next((s for s in sounds(entry) if s.sound_id == sound_id), None)


def sound_choices(own: list[Sound]) -> dict[str, str]:
    """Every sound an alarm can name, with its name: built-in first, then own ones by name."""
    return {str(k): v for k, v in BUILT_IN_NAMES.items()} | {
        s.value: s.name for s in sorted(own, key=lambda s: s.name.casefold())
    }


def sound_options(own: list[Sound]) -> list[dict[str, str]]:
    """For select selectors; built-in sounds are translated through the `sound` translation key."""
    return [{"value": value, "label": label} for value, label in sound_choices(own).items()]


def sound_dir(hass: HomeAssistant) -> Path:
    return Path(hass.config.path(STORAGE_DIR, STORAGE_FOLDER, "sounds"))


def sound_path(hass: HomeAssistant, sound_id: str) -> Path:
    # IDs are our own random base64url, so they are safe file names
    return sound_dir(hass) / f"{sound_id}.ogg"


def demuxer(head: bytes) -> str | None:
    """The demuxer for an allowed audio format, by the file's signature, not its name."""
    for offset, magic, name in SIGNATURES:
        if head[offset : offset + len(magic)] == magic:
            return name
    if head[:4] == b"RIFF" and head[8:12] == b"WAVE":
        return "wav"
    # MP3 without ID3 tag: an MPEG audio frame sync
    if len(head) >= 2 and head[0] == 0xFF and head[1] & 0xE0 == 0xE0:
        return "mp3"
    return None


def read_upload(hass: HomeAssistant, file_id: str) -> bytes:
    """The uploaded file, at most MAX_UPLOAD bytes; run in the executor."""
    with process_uploaded_file(hass, file_id) as path, path.open("rb") as file:
        data = file.read(MAX_UPLOAD + 1)
    if len(data) > MAX_UPLOAD:
        raise SoundError("sound_too_large")
    return data


def opus_seconds(ogg: bytes) -> float:
    """Length of an Ogg Opus stream: the last page's granule position minus the pre-skip, at 48 kHz.

    Walks the pages (RFC 3533), since the capture pattern may also occur inside audio data.
    """
    offset, granule = 0, None
    while offset < len(ogg):
        if ogg[offset : offset + 4] != b"OggS" or len(ogg) < offset + 27:
            raise SoundError("not_audio")
        segments = ogg[offset + 26]
        body = offset + 27 + segments
        if len(ogg) < body:
            raise SoundError("not_audio")
        (granule,) = struct.unpack_from("<q", ogg, offset + 6)
        offset = body + sum(ogg[offset + 27 : body])
    if offset != len(ogg):
        raise SoundError("not_audio")
    # The first packet is the identification header (RFC 7845); pre-skip follows magic, version, channels
    first = 27 + ogg[26] if len(ogg) > 26 else 0
    if granule is None or ogg[first : first + 8] != b"OpusHead" or len(ogg) < first + 12:
        raise SoundError("not_audio")
    (pre_skip,) = struct.unpack_from("<H", ogg, first + 10)
    return (granule - pre_skip) / OPUS_RATE


def _ffmpeg_args(binary: str, fmt: str, source: Path) -> list[str]:
    return [
        binary,
        *("-hide_banner", "-nostdin", "-loglevel", "error"),
        # No single allocation beyond this; a crafted file cannot ask for huge buffers
        *("-max_alloc", str(FFMPEG_MAX_ALLOC)),
        # One decoder thread; the one at the output options below is the encoder's
        *("-threads", "1"),
        # Only the local file, read with the one demuxer its signature allows
        *("-protocol_whitelist", "file", "-f", fmt, "-i", str(source)),
        # The first audio stream only; pictures, subtitles, data and metadata are dropped
        *("-map", "0:a:0", "-vn", "-sn", "-dn", "-map_metadata", "-1", "-map_chapters", "-1"),
        # A little over the limit, so a too long file is told apart from one just at it
        *("-t", str(MAX_SECONDS + 1)),
        *("-ac", "1", "-ar", str(OPUS_RATE), "-c:a", "libopus", "-b:a", "64k"),
        *("-fflags", "+bitexact", "-flags:a", "+bitexact", "-threads", "1"),
        *("-f", "ogg", "pipe:1"),
    ]


DATA_ENCODER: HassKey[SoundEncoder] = HassKey(f"{DOMAIN}_sound_encoder")


def encoder(hass: HomeAssistant) -> SoundEncoder:
    """One per HA, so uploads are encoded one after another."""
    if DATA_ENCODER not in hass.data:
        hass.data[DATA_ENCODER] = SoundEncoder(hass)
    return hass.data[DATA_ENCODER]


class SoundEncoder:
    """Turns uploads into the sound files devices get, one at a time."""

    def __init__(self, hass: HomeAssistant) -> None:
        self.hass = hass
        self._lock = asyncio.Lock()

    async def async_encode(self, data: bytes) -> bytes:
        """Mono Ogg Opus of at most MAX_SECONDS from an upload, or SoundError."""
        if (fmt := demuxer(data[:16])) is None:
            raise SoundError("not_audio")
        async with self._lock:
            source = await self.hass.async_add_executor_job(_write_temp, data)
            try:
                encoded = await self._async_run(fmt, source)
            finally:
                await self.hass.async_add_executor_job(source.unlink)
        seconds = opus_seconds(encoded)
        if seconds > MAX_SECONDS:
            raise SoundError("sound_too_long")
        if seconds <= 0 or len(encoded) > MAX_SOUND:
            raise SoundError("not_audio")
        return encoded

    async def _async_run(self, fmt: str, source: Path) -> bytes:
        binary = get_ffmpeg_manager(self.hass).binary
        try:
            process = await asyncio.create_subprocess_exec(
                *_ffmpeg_args(binary, fmt, source),
                stdin=asyncio.subprocess.DEVNULL,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
            )
        except FileNotFoundError:
            raise SoundError("ffmpeg_missing") from None
        assert process.stdout is not None and process.stderr is not None
        try:
            stdout, stderr, _ = await asyncio.wait_for(
                asyncio.gather(
                    _read_bounded(process.stdout, MAX_SOUND + 1),
                    _read_bounded(process.stderr, FFMPEG_MAX_LOG),
                    process.wait(),
                ),
                ENCODE_TIMEOUT,
            )
        except TimeoutError:
            raise SoundError("not_audio") from None
        finally:
            # Also when cancelled, e.g. by an unload, so no ffmpeg is left running
            if process.returncode is None:
                process.kill()
                await process.wait()
        if process.returncode != 0:
            message = stderr.decode(errors="replace")
            if "libopus" in message and ("Unknown encoder" in message or "not found" in message):
                raise SoundError("ffmpeg_missing")
            # Only the first line: enough to see why, without the whole log
            _LOGGER.debug("ffmpeg refused an upload: %s", next(iter(message.strip().splitlines()), ""))
            raise SoundError("not_audio")
        return stdout


async def _read_bounded(stream: asyncio.StreamReader, limit: int) -> bytes:
    """At most [limit] bytes; the rest is read and dropped, so ffmpeg never blocks on a full pipe."""
    kept = bytearray()
    while chunk := await stream.read(1 << 16):
        kept += chunk[: limit - len(kept)]
    return bytes(kept)


def _write_temp(data: bytes) -> Path:
    with tempfile.NamedTemporaryFile(prefix=f"{DOMAIN}-", delete=False) as file:
        file.write(data)
    return Path(file.name)


def store_sound(hass: HomeAssistant, sound_id: str, encoded: bytes) -> None:
    """Run in the executor."""
    path = sound_path(hass, sound_id)
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_suffix(".tmp")
    temp.write_bytes(encoded)
    temp.replace(path)


def read_sound(hass: HomeAssistant, sound_id: str) -> bytes | None:
    """Run in the executor."""
    try:
        return sound_path(hass, sound_id).read_bytes()
    except FileNotFoundError:
        return None


def remove_unused(hass: HomeAssistant, keep: set[str]) -> None:
    """Delete every file but the kept sounds, e.g. after a removal or write that failed halfway; run in the
    executor."""
    directory = sound_dir(hass)
    if not directory.is_dir():
        return
    for path in directory.iterdir():
        # A leftover <id>.tmp has the stem of a kept sound
        if path.suffix != ".ogg" or path.stem not in keep:
            path.unlink(missing_ok=True)


def new_sound(sound_id: str, name: str, encoded: bytes) -> Sound:
    return Sound(sound_id=sound_id, name=name, size=len(encoded), sha256=hashlib.sha256(encoded).hexdigest())
