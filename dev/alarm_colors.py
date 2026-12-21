#!/usr/bin/env python3
"""Generate the app's alarm colors from Home Assistant's theme colors.

Run `python3 dev/alarm_colors.py`; it writes AlarmColors.kt, which pre-commit's ktfmt formats and which is
committed. `--preview <file.html>` also writes a page with the alarm screen in every color, to check by eye.
Standard library only.

The alarm screen is a dark shade of the HA color, the same in light and dark mode: each color keeps its place in
lightness, lowered, with its hue kept in OKLCH (perceptually even). Every pair is checked for WCAG contrast, so a
color that cannot be read fails here instead of on a device. See docs/technical/system/alarms.md#look.
"""

import argparse
import html
import math
from pathlib import Path

OUTPUT = Path(__file__).parents[1] / "android/app/src/main/kotlin/de/rimuru/avertly/ui/common/AlarmColors.kt"

# HA frontend, src/resources/theme/color/color.globals.ts; the order of the integration's AlarmColor
HA_COLORS = {
    "red": "#f44336",
    "pink": "#e91e63",
    "purple": "#926bc7",
    "deep-purple": "#6e41ab",
    "indigo": "#3f51b5",
    "blue": "#2196f3",
    "light-blue": "#03a9f4",
    "cyan": "#00bcd4",
    "teal": "#009688",
    "green": "#4caf50",
    "light-green": "#8bc34a",
    "lime": "#cddc39",
    "yellow": "#ffeb3b",
    "amber": "#ffc107",
    "orange": "#ff9800",
    "deep-orange": "#ff6f22",
    "brown": "#795548",
    "blue-grey": "#607d8b",
    "dark-grey": "#606060",
    "grey": "#9e9e9e",
}

MAX_CHROMA = 0.25
# The screen's top: HA lightness from LIGHTNESS_FROM to LIGHTNESS_TO maps onto TOP_FROM to TOP_TO, so light colors
# stay lighter than dark ones; the bottom is half as light
LIGHTNESS_FROM, LIGHTNESS_TO = 0.45, 0.93
TOP_FROM, TOP_TO = 0.30, 0.50
# Bright colors read as themselves only when bright: their circle stays bright, with a dark icon
BRIGHT = {"lime", "yellow", "amber"}
# Darkened, yellow and amber look olive (Bezold-Brücke): their dark tones turn this far towards orange
TURN = {"yellow": 22.0, "amber": 22.0}
DARK_ICON = "#1d1b1b"
# The mark outside the screen (history, notification): a vivid shade readable on the mode's surfaces
MARK = {"light": (0.47, 0.20), "dark": (0.82, 0.14)}

# Where the mark shows an alarm outside its screen: extremes of dynamic color surfaces
SURFACES = {"light": ["#ffffff", "#e6e0e9"], "dark": ["#101014", "#36343b"]}
TEXT_CONTRAST = 4.5
CONTROL_CONTRAST = 3.0
WHITE = "#ffffff"


def to_linear(c: float) -> float:
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def from_linear(c: float) -> float:
    return 12.92 * c if c <= 0.0031308 else 1.055 * c ** (1 / 2.4) - 0.055


def hex_to_rgb(value: str) -> tuple[float, float, float]:
    return tuple(int(value[i : i + 2], 16) / 255 for i in (1, 3, 5))


def rgb_to_oklch(rgb: tuple[float, float, float]) -> tuple[float, float, float]:
    r, g, b = (to_linear(c) for c in rgb)
    l_ = math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
    m_ = math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
    s_ = math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
    lightness = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
    a = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
    b2 = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
    return lightness, math.hypot(a, b2), math.atan2(b2, a)


def oklch_to_linear(lightness: float, chroma: float, hue: float) -> tuple[float, float, float]:
    a, b = chroma * math.cos(hue), chroma * math.sin(hue)
    l_ = lightness + 0.3963377774 * a + 0.2158037573 * b
    m_ = lightness - 0.1055613458 * a - 0.0638541728 * b
    s_ = lightness - 0.0894841775 * a - 1.2914855480 * b
    long, medium, short = l_**3, m_**3, s_**3
    return (
        4.0767416621 * long - 3.3077115913 * medium + 0.2309699292 * short,
        -1.2684380046 * long + 2.6097574011 * medium - 0.3413193965 * short,
        -0.0041960863 * long - 0.7034186147 * medium + 1.7076147010 * short,
    )


def in_gamut(linear: tuple[float, float, float]) -> bool:
    return all(-1e-6 <= c <= 1 + 1e-6 for c in linear)


def tone(hue: float, chroma: float, lightness: float, max_chroma: float) -> str:
    """The color at this lightness with the hue kept, chroma lowered until it fits sRGB."""
    chroma = min(chroma, max_chroma)
    while not in_gamut(oklch_to_linear(lightness, chroma, hue)):
        chroma -= 0.002
    rgb = (round(from_linear(min(max(c, 0.0), 1.0)) * 255) for c in oklch_to_linear(lightness, chroma, hue))
    return "#" + "".join(f"{c:02x}" for c in rgb)


def luminance(value: str) -> float:
    r, g, b = (to_linear(c) for c in hex_to_rgb(value))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(first: str, second: str) -> float:
    high, low = sorted((luminance(first), luminance(second)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def screen(name: str, value: str) -> dict[str, str]:
    """The alarm screen's colors: background, glow, icon circle, slider and secondary text."""
    lightness, chroma, hue = rgb_to_oklch(hex_to_rgb(value))
    dark_hue = hue - math.radians(TURN.get(name, 0.0))

    def shade(light: float, limit: float, own_hue: bool = False) -> str:
        return tone(hue if own_hue else dark_hue, min(chroma, limit), light, MAX_CHROMA)

    place = min(max((lightness - LIGHTNESS_FROM) / (LIGHTNESS_TO - LIGHTNESS_FROM), 0.0), 1.0)
    top = TOP_FROM + (TOP_TO - TOP_FROM) * place
    bright = name in BRIGHT
    return {
        "top": shade(top, 0.20),
        "bottom": shade(top / 2, 0.12),
        # The glow and the circle in the color's own hue: they carry it most
        "glow": shade(min(top + 0.22, 0.72), 0.22, own_hue=True),
        "circle": shade(min(lightness, 0.88 if bright else 0.62), 0.20 if bright else 0.25, own_hue=True),
        "on_circle": DARK_ICON if bright else WHITE,
        "thumb": shade(0.45, 0.12) if bright else shade(min(lightness, 0.48), 0.22, own_hue=True),
        # Off-white with a hint of the color: less glare at night than pure white
        "track": shade(0.95, 0.025, own_hue=True),
        "text": shade(0.92, 0.035),
    }


# Black: true black, for OLED; nothing pure white
BLACK_SCREEN = {
    "top": "#000000",
    "bottom": "#000000",
    "glow": "#3a3a3a",
    "circle": "#d6d6dc",
    "on_circle": "#000000",
    "thumb": "#1c1b1f",
    "track": "#d6d6dc",
    "text": "#d6d6dc",
}
BLACK_MARK = {"light": "#1c1b1f", "dark": "#e6e1e5"}


def mark(value: str, mode: str) -> str:
    _, chroma, hue = rgb_to_oklch(hex_to_rgb(value))
    return tone(hue, chroma, *MARK[mode])


def check(name: str, colors: dict[str, str], marks: dict[str, str]) -> None:
    def at_least(first: str, second: str, minimum: float) -> None:
        ratio = contrast(colors.get(first, first), colors[second])
        assert ratio >= minimum, f"{name}: {first} on {second} only {ratio:.2f}"

    for background in ("top", "bottom"):
        at_least(WHITE, background, TEXT_CONTRAST)
        at_least("text", background, TEXT_CONTRAST)
    at_least("thumb", "track", TEXT_CONTRAST)  # the slider's label, and its thumb as a control
    at_least(WHITE, "thumb", CONTROL_CONTRAST)  # the thumb's arrow
    at_least("on_circle", "circle", CONTROL_CONTRAST)
    for mode, surfaces in SURFACES.items():
        for surface in surfaces:
            ratio = contrast(marks[mode], surface)
            assert ratio >= CONTROL_CONTRAST, f"{name} {mode}: mark on {surface} only {ratio:.2f}"


def palettes() -> dict[str, tuple[dict[str, str], dict[str, str]]]:
    result = {
        name: (screen(name, value), {mode: mark(value, mode) for mode in MARK}) for name, value in HA_COLORS.items()
    }
    result["black"] = (BLACK_SCREEN, BLACK_MARK)
    for name, (colors, marks) in result.items():
        check(name, colors, marks)
    return result


SCREEN_ROLES = ["top", "bottom", "glow", "circle", "on_circle", "thumb", "track", "text"]


def kotlin(colors: dict[str, str], marks: dict[str, str]) -> str:
    def color(value: str) -> str:
        return f"Color(0xFF{value[1:].upper()})"

    screen_colors = ", ".join(color(colors[role]) for role in SCREEN_ROLES)
    return f"AlarmPalette(AlarmScreenColors({screen_colors}), {color(marks['light'])}, {color(marks['dark'])})"


def write_kotlin(all_colors: dict[str, tuple[dict[str, str], dict[str, str]]]) -> None:
    lines = "".join(f'        "{name}" to {kotlin(*colors)},\n' for name, colors in all_colors.items())
    OUTPUT.write_text(
        "// Generated by dev/alarm_colors.py from Home Assistant's theme colors; change that script, not this file.\n"
        "package de.rimuru.avertly.ui.common\n\n"
        "import androidx.compose.ui.graphics.Color\n\n"
        "/** The alarm colors by HA name; see docs/technical/system/alarms.md#look. */\n"
        "internal val ALARM_COLORS: Map<String, AlarmPalette> =\n"
        "    mapOf(\n" + lines + "    )\n",
        encoding="utf-8",
    )


def write_preview(path: Path, all_colors: dict[str, tuple[dict[str, str], dict[str, str]]]) -> None:
    """A rough sketch of the screen per color: enough to judge the colors, not the layout."""
    cells = []
    for name, (c, marks) in all_colors.items():
        cells.append(
            f"""<figure style="margin:0"><div style="position:relative;width:180px;height:320px;border-radius:16px;
overflow:hidden;font:14px sans-serif;color:#fff;background:linear-gradient({c["top"]},{c["bottom"]})">
<div style="position:absolute;inset:40px -20px 80px;
background:radial-gradient(closest-side,{c["glow"]}88,{c["glow"]}00)"></div>
<div style="position:relative;padding:24px 12px;text-align:center">
<div style="color:{c["text"]}">Emergency · Fire</div>
<div style="margin:32px auto 16px;width:64px;height:64px;border-radius:50%;background:{c["circle"]};
box-shadow:0 0 0 6px #ffffff24;color:{c["on_circle"]};line-height:64px;font-size:28px">!</div>
<div style="font-weight:700;font-size:18px">Smoke in the kitchen</div>
<div style="color:{c["text"]}">Kitchen smoke detector</div></div>
<div style="position:absolute;left:12px;right:12px;bottom:16px;height:36px;border-radius:18px;background:{c["track"]};
color:{c["thumb"]};line-height:36px;text-align:center;font-weight:500">
<span style="position:absolute;left:4px;top:4px;width:28px;height:28px;border-radius:50%;background:{c["thumb"]}">
</span>Slide</div></div>
<figcaption style="font:13px sans-serif;margin-top:4px">{html.escape(name)}
<span style="color:{marks["light"]}">●</span><span style="background:#101014;color:{marks["dark"]}">●</span>
</figcaption></figure>"""
        )
    path.write_text(
        '<!doctype html><meta charset="utf-8"><title>Alarm colors</title>'
        '<body style="background:#f4f1f1;display:grid;grid-template-columns:repeat(auto-fill,180px);gap:24px;'
        'padding:24px">' + "".join(cells) + "</body>",
        encoding="utf-8",
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--preview", type=Path, help="also write an HTML page with the screen in every color")
    args = parser.parse_args()
    all_colors = palettes()
    write_kotlin(all_colors)
    if args.preview:
        write_preview(args.preview, all_colors)


if __name__ == "__main__":
    main()
