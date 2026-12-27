"""Own sounds: uploaded under Configure, re-encoded by ffmpeg, offered to alarms and loaded by devices.

These tests run the real ffmpeg (with libopus), as Home Assistant OS and Container ship it.
"""

import asyncio
import hashlib
import io
import json
import math
import os
import struct
import subprocess
import sys
from http import HTTPStatus
from pathlib import Path

import pytest
from homeassistant.auth.models import User
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.exceptions import ServiceValidationError
from homeassistant.helpers.service import async_get_cached_service_description
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry
from pytest_homeassistant_custom_component.typing import ClientSessionGenerator

from custom_components.avertly.crypto import Key
from custom_components.avertly.installations import Installation
from custom_components.avertly.sounds import (
    MAX_SOUNDS,
    MAX_UPLOAD,
    SoundEncoder,
    encoder,
    opus_seconds,
    sound_path,
    sounds,
)

from .conftest import add_alarm_type, received
from .test_api import BASE, app_client

SIREN = "siren.fire"

COMPONENT = Path(__file__).parents[1] / "custom_components" / "avertly"


def wav(seconds: float, *, rate: int = 8000, comment: bytes | None = None) -> bytes:
    """A 440 Hz tone as 16-bit mono WAV, optionally with a comment in a LIST/INFO chunk."""
    frames = b"".join(
        struct.pack("<h", int(8000 * math.sin(2 * math.pi * 440 * i / rate))) for i in range(int(seconds * rate))
    )
    chunks = struct.pack("<4sIHHIIHH", b"fmt ", 16, 1, 1, rate, rate * 2, 2, 16)
    if comment is not None:
        text = comment + b"\0" * (2 - len(comment) % 2)
        info = b"INFO" + struct.pack("<4sI", b"ICMT", len(text)) + text
        chunks += struct.pack("<4sI", b"LIST", len(info)) + info
    chunks += struct.pack("<4sI", b"data", len(frames)) + frames
    return struct.pack("<4sI4s", b"RIFF", 4 + len(chunks), b"WAVE") + chunks


async def upload(hass_client: ClientSessionGenerator, data: bytes, name: str = "sound.wav") -> str:
    """Upload as HA's file selector does; returns the file ID."""
    client = await hass_client()
    form = {"file": io.BytesIO(data)}
    form["file"].name = name
    response = await client.post("/api/file_upload", data=form)
    assert response.status == HTTPStatus.OK
    return (await response.json())["file_id"]


async def sounds_menu(hass: HomeAssistant, entry: MockConfigEntry) -> dict:
    """Configure → Sounds."""
    result = await hass.config_entries.options.async_init(entry.entry_id)
    assert result["type"] is FlowResultType.MENU
    result = await hass.config_entries.options.async_configure(result["flow_id"], {"next_step_id": "sounds"})
    assert result["type"] is FlowResultType.MENU
    return result


async def options_step(hass: HomeAssistant, entry: MockConfigEntry, step: str) -> dict:
    """An entry of the Sounds menu: `add_sound`, or `sound_<n>` for the n-th sound by name."""
    menu = await sounds_menu(hass, entry)
    return await hass.config_entries.options.async_configure(menu["flow_id"], {"next_step_id": step})


async def try_add(
    hass: HomeAssistant, entry: MockConfigEntry, hass_client: ClientSessionGenerator, name: str, data: bytes
) -> dict:
    form = await options_step(hass, entry, "add_sound")
    file_id = await upload(hass_client, data)
    result = await hass.config_entries.options.async_configure(form["flow_id"], {"name": name, "file": file_id})
    await hass.async_block_till_done()
    return result


async def add_sound(
    hass: HomeAssistant, entry: MockConfigEntry, hass_client: ClientSessionGenerator, name: str = "Doorbell"
) -> str:
    """Adds a sound as in the UI; returns how alarms name it."""
    result = await try_add(hass, entry, hass_client, name, wav(1))
    assert result["type"] is FlowResultType.CREATE_ENTRY
    return next(s.value for s in sounds(entry) if s.name == name)


async def test_upload_becomes_opus(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Only the integration's own encoding is kept: mono Ogg Opus, with size and hash for the devices."""
    await add_sound(hass, avertly_entry, hass_client)
    (sound,) = sounds(avertly_entry)
    stored = sound_path(hass, sound.sound_id).read_bytes()
    assert stored.startswith(b"OggS")
    assert b"OpusHead" in stored
    assert opus_seconds(stored) == pytest.approx(1, abs=0.05)
    assert (sound.size, sound.sha256) == (len(stored), hashlib.sha256(stored).hexdigest())


@pytest.mark.parametrize("suffix", ["mp3", "ogg", "flac", "m4a", "wav"])
async def test_every_allowed_format(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    tmp_path: Path,
    suffix: str,
) -> None:
    """Each format is read with the one demuxer its signature allows."""
    source, converted = tmp_path / "tone.wav", tmp_path / f"tone.{suffix}"
    source.write_bytes(wav(1))
    subprocess.run(["ffmpeg", "-loglevel", "error", "-i", source, converted], check=True)
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", converted.read_bytes())
    assert result["type"] is FlowResultType.CREATE_ENTRY


async def test_metadata_does_not_reach_devices(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Whatever a file carries besides its audio is dropped, not passed on."""
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", wav(1, comment=b"secret-note"))
    assert result["type"] is FlowResultType.CREATE_ENTRY
    (sound,) = sounds(avertly_entry)
    assert b"secret-note" not in sound_path(hass, sound.sound_id).read_bytes()


@pytest.mark.parametrize(
    ("data", "error"),
    [
        (b"just text, named like a sound", "not_audio"),
        # A picture with a sound's name: the signature decides, not the name
        (b"\x89PNG\r\n\x1a\n" + bytes(64), "not_audio"),
        # The right signature, but nothing ffmpeg can decode
        (b"RIFF\x00\x00\x00\x00WAVEbroken", "not_audio"),
        (b"RIFF" + bytes(MAX_UPLOAD), "sound_too_large"),
        (wav(61), "sound_too_long"),
    ],
    ids=["text", "picture", "broken", "too_large", "too_long"],
)
async def test_only_usable_sounds(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator, data: bytes, error: str
) -> None:
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", data)
    assert result["type"] is FlowResultType.FORM
    assert result["errors"] == {"file": error}
    assert sounds(avertly_entry) == []


@pytest.fixture
async def missing_ffmpeg(hass: HomeAssistant) -> None:
    """HA configured with an ffmpeg that is not there, before Avertly sets it up."""
    assert await async_setup_component(hass, "ffmpeg", {"ffmpeg": {"ffmpeg_bin": "/nonexistent/ffmpeg"}})


@pytest.mark.usefixtures("missing_ffmpeg")
async def test_without_ffmpeg(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """The form explains it instead of failing; everything else works without ffmpeg."""
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", wav(1))
    assert result["errors"] == {"file": "ffmpeg_missing"}


@pytest.fixture
async def flooding_ffmpeg(hass: HomeAssistant, tmp_path: Path) -> None:
    """An ffmpeg that writes far more than any sound, to both outputs."""
    binary = tmp_path / "ffmpeg"
    binary.write_text("#!/bin/sh\nhead -c 1000000 /dev/zero >&2\nhead -c 3000000 /dev/zero\n")
    binary.chmod(0o700)
    assert await async_setup_component(hass, "ffmpeg", {"ffmpeg": {"ffmpeg_bin": str(binary)}})


@pytest.mark.usefixtures("flooding_ffmpeg")
async def test_flooding_output_is_refused(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Read only up to the limits, without blocking ffmpeg, and nothing is stored."""
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", wav(1))
    assert result["errors"] == {"file": "not_audio"}
    assert sounds(avertly_entry) == []


@pytest.fixture
async def hanging_ffmpeg(hass: HomeAssistant, tmp_path: Path) -> Path:
    """An ffmpeg that never finishes; returns the file it writes its process ID to."""
    pid = tmp_path / "pid"
    binary = tmp_path / "ffmpeg"
    # Answers HA's version check, hangs on everything else
    binary.write_text(f'#!/bin/sh\n[ "$1" = -version ] && exit 0\necho $$ > {pid}\nexec sleep 600\n')
    binary.chmod(0o700)
    assert await async_setup_component(hass, "ffmpeg", {"ffmpeg": {"ffmpeg_bin": str(binary)}})
    return pid


def running(pid_file: Path) -> bool:
    try:
        os.kill(int(pid_file.read_text()), 0)
    except ProcessLookupError:
        return False
    return True


async def test_hanging_ffmpeg_is_stopped(
    hass: HomeAssistant,
    hanging_ffmpeg: Path,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Encoding has a time limit; the sound is refused and nothing is stored."""
    monkeypatch.setattr(sys.modules[SoundEncoder.__module__], "ENCODE_TIMEOUT", 0.5)
    result = await try_add(hass, avertly_entry, hass_client, "Doorbell", wav(1))
    assert result["errors"] == {"file": "not_audio"}
    assert sounds(avertly_entry) == []
    assert not running(hanging_ffmpeg)


async def test_cancelled_encoding_stops_ffmpeg(hass: HomeAssistant, hanging_ffmpeg: Path) -> None:
    """E.g. Home Assistant stopping during an upload: no ffmpeg is left behind."""
    task = hass.async_create_task(encoder(hass).async_encode(wav(1)))
    while not hanging_ffmpeg.exists() or not hanging_ffmpeg.read_text():
        await asyncio.sleep(0.01)
    task.cancel()
    with pytest.raises(asyncio.CancelledError):
        await task
    assert not running(hanging_ffmpeg)


async def test_names_are_unique(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Sounds are chosen by name, so two with one name could not be told apart."""
    await add_sound(hass, avertly_entry, hass_client, "Doorbell")
    result = await try_add(hass, avertly_entry, hass_client, "doorbell", wav(1))
    assert result["errors"] == {"name": "name_taken"}


async def test_number_of_sounds_is_limited(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Every device keeps every sound, so their number stays small."""
    full = [{"sound_id": f"{i:022d}", "name": f"Sound {i}", "size": 1, "sha256": "0" * 64} for i in range(MAX_SOUNDS)]
    hass.config_entries.async_update_entry(avertly_entry, options={"sounds": full})
    await hass.async_block_till_done()
    result = await options_step(hass, avertly_entry, "add_sound")
    assert (result["type"], result["reason"]) == (FlowResultType.ABORT, "too_many_sounds")


@pytest.mark.usefixtures("installation")
async def test_alarm_plays_own_sound(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    notify_calls: list[ServiceCall],
    key: Key,
) -> None:
    """An alarm type and the action name an own sound by its ID, so the device finds the file it loaded."""
    value = await add_sound(hass, avertly_entry, hass_client)
    await add_alarm_type(hass, avertly_entry, level="alert", sound=value)
    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    await hass.services.async_call(
        "avertly", "trigger", {"title": "Door", "level": "alert", "sound": value}, blocking=True
    )
    alarms = [m for m in (received(c, key) for c in notify_calls) if m["type"] == "alarm"]
    assert [m["data"]["sound"] for m in alarms] == [value, value]


async def test_devices_hear_of_changes(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    notify_calls: list[ServiceCall],
    key: Key,
) -> None:
    """Every change pushes `sounds_changed`, so devices load a new sound before an alarm needs it."""
    await add_sound(hass, avertly_entry, hass_client)
    form = await options_step(hass, avertly_entry, "sound_0")
    await hass.config_entries.options.async_configure(form["flow_id"], {"name": "Bell"})
    await hass.async_block_till_done()
    assert [received(c, key)["type"] for c in notify_calls] == ["sounds_changed", "sounds_changed"]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_unknown_own_sound(hass: HomeAssistant) -> None:
    """A removed or mistyped sound fails the action instead of silently playing another."""
    with pytest.raises(ServiceValidationError) as err:
        await hass.services.async_call(
            "avertly", "trigger", {"title": "Door", "sound": "own:AAECAwQFBgcICQoLDA0ODw"}, blocking=True
        )
    assert err.value.translation_key == "unknown_sound"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_offered_by_name(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """The action's sound list, the siren's tones and the alarm type form show own sounds by name."""
    value = await add_sound(hass, avertly_entry, hass_client)
    await add_alarm_type(hass, avertly_entry)

    description = async_get_cached_service_description(hass, "avertly", "trigger")
    options = description["fields"]["ringing"]["fields"]["sound"]["selector"]["select"]["options"]
    assert {"value": value, "label": "Doorbell"} in options
    assert hass.states.get(SIREN).attributes["available_tones"][value] == "Doorbell"

    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN, "tone": "Doorbell"}, blocking=True)
    (alarm,) = avertly_entry.runtime_data.alarms.active
    assert alarm.content.sound == value


async def test_renaming_keeps_alarm_types(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Alarm types and automations refer to the sound, not its name."""
    value = await add_sound(hass, avertly_entry, hass_client)
    await add_alarm_type(hass, avertly_entry, sound=value)
    form = await options_step(hass, avertly_entry, "sound_0")
    (name,) = (key for key in form["data_schema"].schema if key == "name")
    assert name.description == {"suggested_value": "Doorbell"}
    result = await hass.config_entries.options.async_configure(form["flow_id"], {"name": "Bell"})
    await hass.async_block_till_done()
    assert result["type"] is FlowResultType.CREATE_ENTRY
    assert [(s.value, s.name) for s in sounds(avertly_entry)] == [(value, "Bell")]
    assert hass.states.get(SIREN).attributes["available_tones"][value] == "Bell"


async def test_sounds_are_listed_by_name(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Configure → Sounds lists every sound to pick, between adding one and going back."""
    await add_sound(hass, avertly_entry, hass_client, "Doorbell")
    await add_sound(hass, avertly_entry, hass_client, "alarm")
    menu = await sounds_menu(hass, avertly_entry)
    assert menu["menu_options"] == ["add_sound", "sound_0", "sound_1", "init"]
    assert menu["description_placeholders"] == {"sound_0": "alarm", "sound_1": "Doorbell"}

    form = await hass.config_entries.options.async_configure(menu["flow_id"], {"next_step_id": "sound_1"})
    assert (form["step_id"], form["description_placeholders"]) == ("edit_sound", {"sound": "Doorbell"})


async def test_back_to_options(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Menus have a way back, since HA's dialogs have no back button."""
    menu = await sounds_menu(hass, avertly_entry)
    result = await hass.config_entries.options.async_configure(menu["flow_id"], {"next_step_id": "init"})
    assert (result["step_id"], result["menu_options"]) == ("init", ["sounds"])


async def test_a_sound_removed_meanwhile(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Two dialogs open at once: the second one finds its sound gone instead of saving an old list."""
    await add_sound(hass, avertly_entry, hass_client)
    first = await options_step(hass, avertly_entry, "sound_0")
    second = await options_step(hass, avertly_entry, "sound_0")
    await hass.config_entries.options.async_configure(first["flow_id"], {"name": "Doorbell", "remove": True})
    await hass.async_block_till_done()
    result = await hass.config_entries.options.async_configure(second["flow_id"], {"name": "Bell"})
    assert (result["type"], result["reason"]) == (FlowResultType.ABORT, "sound_gone")
    assert sounds(avertly_entry) == []


def test_every_sound_has_a_menu_entry() -> None:
    """Each possible sound needs its labelled slot in every language, or its entry has no name."""
    for path in (COMPONENT / "translations").glob("*.json"):
        translations = json.loads(path.read_text(encoding="utf-8"))
        entries = translations["options"]["step"]["sounds"]["menu_options"]
        assert all(entries[f"sound_{n}"] == f"{{sound_{n}}}" for n in range(MAX_SOUNDS))


async def test_sound_in_use_stays(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """Removing it would make the alarm type play another sound without anyone choosing that."""
    value = await add_sound(hass, avertly_entry, hass_client)
    await add_alarm_type(hass, avertly_entry, name="Door", sound=value)
    form = await options_step(hass, avertly_entry, "sound_0")
    result = await hass.config_entries.options.async_configure(form["flow_id"], {"name": "Doorbell", "remove": True})
    assert result["errors"] == {"base": "sound_in_use"}
    assert result["description_placeholders"] == {"sound": "Doorbell", "alarm_types": "Door"}
    assert [s.value for s in sounds(avertly_entry)] == [value]


async def test_files_without_a_sound_go(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_client: ClientSessionGenerator
) -> None:
    """A removal or a write that failed halfway leaves nothing behind once the entry is set up again."""
    value = await add_sound(hass, avertly_entry, hass_client)
    kept = sound_path(hass, value.removeprefix("own:"))
    stray = [kept.with_name("AAAAAAAAAAAAAAAAAAAAAA.ogg"), kept.with_suffix(".tmp")]
    for path in stray:
        path.write_bytes(b"x")
    await hass.config_entries.async_reload(avertly_entry.entry_id)
    await hass.async_block_till_done()
    assert kept.is_file()
    assert not any(path.exists() for path in stray)


@pytest.mark.usefixtures("installation")
async def test_devices_load_sounds(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    hass_admin_user: User,
    installation: Installation,
) -> None:
    """The app lists the sounds and downloads each file; a removed sound is gone from both."""
    value = await add_sound(hass, avertly_entry, hass_client)
    sound_id = value.removeprefix("own:")
    client = await app_client(hass, hass_client, hass_admin_user)
    query = f"installation_id={installation.installation_id}"

    listed = await (await client.get(f"{BASE}/sounds?{query}")).json()
    file = await client.get(f"{BASE}/sounds/{sound_id}?{query}")
    body = await file.read()
    assert (file.status, file.content_type) == (HTTPStatus.OK, "audio/ogg")
    assert listed == {
        "sounds": [{"id": sound_id, "name": "Doorbell", "size": len(body), "sha256": hashlib.sha256(body).hexdigest()}]
    }

    form = await options_step(hass, avertly_entry, "sound_0")
    await hass.config_entries.options.async_configure(form["flow_id"], {"name": "Doorbell", "remove": True})
    await hass.async_block_till_done()
    assert await (await client.get(f"{BASE}/sounds?{query}")).json() == {"sounds": []}
    assert (await client.get(f"{BASE}/sounds/{sound_id}?{query}")).status == HTTPStatus.NOT_FOUND
    assert not sound_path(hass, sound_id).exists()


async def test_only_own_installations_load_sounds(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    hass_client: ClientSessionGenerator,
    hass_read_only_user: User,
    installation: Installation,
) -> None:
    """Like every endpoint: the installation must belong to the asking user."""
    value = await add_sound(hass, avertly_entry, hass_client)
    other = await app_client(hass, hass_client, hass_read_only_user)
    query = f"installation_id={installation.installation_id}"
    for path in ("/sounds", f"/sounds/{value.removeprefix('own:')}"):
        assert (await other.get(f"{BASE}{path}?{query}")).status == HTTPStatus.NOT_FOUND


@pytest.mark.usefixtures("installation")
async def test_download_only_known_sounds(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, hass_admin_user: User, installation: Installation
) -> None:
    """The ID only becomes part of a path once it names a known sound."""
    client = await app_client(hass, hass_client, hass_admin_user)
    query = f"installation_id={installation.installation_id}"
    for sound_id in ("AAECAwQFBgcICQoLDA0ODw", "..%2F..%2Fsecrets", "..", "%2E%2E"):
        # HA's own filter already refuses paths that climb up
        assert (await client.get(f"{BASE}/sounds/{sound_id}?{query}")).status in {
            HTTPStatus.NOT_FOUND,
            HTTPStatus.BAD_REQUEST,
        }
