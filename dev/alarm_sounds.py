#!/usr/bin/env python3
"""Generate the app's built-in alarm sounds.

Run `python3 dev/alarm_sounds.py`; it writes Ogg Opus files to the app's res/raw, which are committed.
Synthesized here, so there are no license questions; encoded with ffmpeg (with libopus) to the same
format as own sounds, without metadata, so the same ffmpeg version gives the same files. See
docs/technical/architecture.md#alarm-sounds.

Looping sounds are one loop each, taken from the middle of a longer rendering, so the reverb and the
decay of the loop before carry into it and the loop joins without a gap or click.
"""

import math
import shutil
import struct
import subprocess
import sys
import tempfile
import wave
from collections.abc import Callable
from pathlib import Path

RAW = Path(__file__).parents[1] / "android/app/src/main/res/raw"
RATE = 48000  # Opus' own rate, so ffmpeg does not resample
TAU = 2 * math.pi

type Signal = Callable[[float], float]


# Building blocks


def falling_tone() -> Signal:
    """DIN 33404-3 unified emergency signal: a tone falling from 1200 to 500 Hz, once per second.

    Like an electronic sounder: a rounded square wave. The sweep averages 850 Hz, so each second holds
    exactly 850 periods and the loop joins without a click.
    """
    harmonics = [(1, 1.0), (3, 0.33), (5, 0.18), (7, 0.1), (9, 0.05)]

    def sample(t: float) -> float:
        p = t % 1.0
        # Phase of the linear sweep, integrated: 1200 p - 350 p²
        phase = TAU * (1200 * p - 350 * p * p)
        return sum(a * math.sin(n * phase) for n, a in harmonics)

    return sample


def fm(freq: float, t: float, ratio: float, index: float, index_decay: float, decay: float) -> float:
    """A struck FM note: a sine carrier modulated at freq * ratio; brightness fades faster than loudness."""
    if t < 0:
        return 0.0
    amp = min(1.0, t / 0.003) * math.exp(-t / decay)
    if amp < 1e-4:
        return 0.0
    return amp * math.sin(TAU * freq * t + index * math.exp(-t / index_decay) * math.sin(TAU * freq * ratio * t))


def glass_note(f: float, t: float) -> float:
    return fm(f, t, 3.5, 1.5, 0.15, 1.0) + 0.4 * fm(f * 2, t, 1.0, 0.2, 0.1, 0.6)


def marimba_note(f: float, t: float) -> float:
    return fm(f, t, 4.0, 2.0, 0.03, 0.35) + 0.5 * fm(f, t, 1.0, 0.3, 0.05, 0.4)


def pattern(note: Callable[[float, float], float], notes: list[tuple[float, float]], period: float) -> Signal:
    """Notes (start, frequency) repeating every period; a note rings on into the next periods."""

    def sample(t: float) -> float:
        return sum(note(f, t - s - k * period) for k in range(int(t // period) + 1) for s, f in notes)

    return sample


def once(note: Callable[[float, float], float], notes: list[tuple[float, float]]) -> Signal:
    def sample(t: float) -> float:
        return sum(note(f, t - s) for s, f in notes)

    return sample


def reverb(samples: list[float]) -> list[float]:
    """Schroeder reverb, a small room: parallel combs, then allpasses; delays scaled from 44.1 kHz."""
    scale = RATE / 44100
    wet = [0.0] * len(samples)
    for delay, gain in ((1557, 0.74), (1617, 0.73), (1491, 0.75), (1422, 0.76)):
        buf, i = [0.0] * round(delay * scale), 0
        for n, x in enumerate(samples):
            y = buf[i]
            buf[i] = x + y * gain
            i = (i + 1) % len(buf)
            wet[n] += y / 4
    for delay, gain in ((225, 0.5), (556, 0.5)):
        buf, i = [0.0] * round(delay * scale), 0
        for n, x in enumerate(wet):
            b = buf[i]
            buf[i] = x + b * gain
            i = (i + 1) % len(buf)
            wet[n] = b - x * gain
    return [d * 0.8 + w * 0.35 for d, w in zip(samples, wet, strict=True)]


def render(signal: Signal, seconds: float) -> list[float]:
    return [signal(i / RATE) for i in range(round(seconds * RATE))]


def loop(signal: Signal, period: float, *, room: bool) -> list[float]:
    """One loop from the steady state: the third of four renderings, so earlier ones ring into it."""
    samples = render(signal, period * 4)
    if room:
        samples = reverb(samples)
    n = round(period * RATE)
    return samples[2 * n : 3 * n]


def normalized(samples: list[float]) -> list[float]:
    gain = 0.89 / (max(abs(s) for s in samples) or 1.0)  # -1 dBFS
    return [s * gain for s in samples]


# The sounds

C6, E6, G5 = 1046.5, 1318.5, 783.99
GLASS = [(0.0, E6), (0.3, C6), (0.6, E6), (0.9, C6)]
MARIMBA = [(0.0, G5), (0.12, C6), (0.24, G5), (0.36, C6), (0.48, E6)]


def sounds() -> dict[str, list[float]]:
    """Raw resource name: samples. The app plays sound_* in a loop; channel_* are notification channel
    sounds, named for their channel, so their content may change while the name a channel holds stays."""
    falling = loop(falling_tone(), 1.0, room=False)
    glass = loop(pattern(glass_note, GLASS, 2.5), 2.5, room=True)
    return {
        "sound_falling_tone": falling,
        "sound_glass": glass,
        "sound_marimba": loop(pattern(marimba_note, MARIMBA, 2.0), 2.0, room=True),
        # Info rings once: the figure from silence, with its decay
        "channel_info": reverb(render(once(marimba_note, MARIMBA), 1.8)),
        # Looped by Android (FLAG_INSISTENT) if the service cannot start
        "channel_fallback": falling,
        "channel_alert_fallback": glass,
    }


def encode(name: str, samples: list[float], ffmpeg: str) -> None:
    data = b"".join(struct.pack("<h", round(max(-1.0, min(1.0, s)) * 32767)) for s in normalized(samples))
    with tempfile.TemporaryDirectory() as temp:
        source = Path(temp) / f"{name}.wav"
        with wave.open(str(source), "wb") as file:
            file.setnchannels(1)
            file.setsampwidth(2)
            file.setframerate(RATE)
            file.writeframes(data)
        subprocess.run(
            [
                ffmpeg,
                *("-hide_banner", "-loglevel", "error", "-y", "-i", str(source)),
                *("-c:a", "libopus", "-b:a", "96k", "-map_metadata", "-1"),
                *("-fflags", "+bitexact", "-flags:a", "+bitexact"),
                str(RAW / f"{name}.ogg"),
            ],
            check=True,
        )


def find_ffmpeg() -> str:
    ffmpeg = shutil.which("ffmpeg")
    if ffmpeg is None:
        sys.exit("ffmpeg is missing: install it with libopus, e.g. `sudo apt install ffmpeg` (see CONTRIBUTING.md).")
    encoders = subprocess.run([ffmpeg, "-hide_banner", "-encoders"], capture_output=True, text=True, check=True)
    if "libopus" not in encoders.stdout:
        sys.exit("This ffmpeg has no libopus encoder; install one built with it, e.g. Debian's or Ubuntu's.")
    return ffmpeg


def main() -> None:
    ffmpeg = find_ffmpeg()
    RAW.mkdir(parents=True, exist_ok=True)
    for name, samples in sounds().items():
        encode(name, samples, ffmpeg)
        print(f"{RAW / name}.ogg")


if __name__ == "__main__":
    main()
