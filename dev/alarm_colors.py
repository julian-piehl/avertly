#!/usr/bin/env python3
"""Generate the app's alarm colors from Home Assistant's theme colors.

Run `python3 dev/alarm_colors.py`; it writes AlarmColors.kt, which pre-commit's ktfmt formats and which is
committed. Standard library only.

The alarm screen is the HA color itself, a little darker in dark mode, with its hue kept in OKLCH (perceptually
even); text and slider are light or dark, whichever is readable. Every pair is checked for WCAG contrast, so a
color that cannot be read fails here instead of on a device. See
docs/technical/architecture.md#alarm-look.
"""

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

# The screen is the HA color itself, darkened by up to this much OKLCH lightness per mode, but only while it keeps
# MIN_CHROMA of its chroma: an alarm looks like one in both modes, dark mode only takes the edge off
DARKEN = {"light": 0.08, "dark": 0.14}
MIN_CHROMA = 0.9
MAX_CHROMA = 0.25
# Darker yellows look green (Bezold-Brücke), so they darken half as much and turn this far towards orange; amber
# and lime are left alone
YELLOW_HUES = (95.0, 110.0)
YELLOW_TURN = 6.0
# Text and slider on the screen: light or dark, whichever is readable on it
LIGHT_TEXT = {"on_container": (0.97, 0.03), "accent": (0.90, 0.10), "on_accent": (0.25, 0.08)}
DARK_TEXT = {"on_container": (0.17, 0.05), "accent": (0.24, 0.07), "on_accent": (0.96, 0.03)}
# The mark outside the screen (history, notification): a vivid shade readable on the mode's surfaces
MARK = {"light": (0.47, 0.20), "dark": (0.82, 0.14)}

# Where the accent marks an alarm outside its screen (history, notification): extremes of dynamic color surfaces
SURFACES = {"light": ["#ffffff", "#e6e0e9"], "dark": ["#101014", "#36343b"]}
TEXT_CONTRAST = 4.5
MARK_CONTRAST = 3.0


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


def reachable_chroma(lightness: float, hue: float, limit: float) -> float:
    chroma = 0.0
    while chroma < limit and in_gamut(oklch_to_linear(lightness, chroma + 0.002, hue)):
        chroma += 0.002
    return chroma


def palette(value: str, mode: str) -> dict[str, str]:
    lightness, chroma, hue = rgb_to_oklch(hex_to_rgb(value))
    yellow = YELLOW_HUES[0] <= math.degrees(hue) <= YELLOW_HUES[1]
    darken = DARKEN[mode] / 2 if yellow else DARKEN[mode]
    if yellow:
        hue -= math.radians(YELLOW_TURN)
    wanted = min(chroma, MAX_CHROMA)
    screen = lightness
    # Yellows gain chroma as they darken towards orange, so they always darken their half
    while screen - 0.01 >= lightness - darken - 1e-9 and (
        yellow or reachable_chroma(screen - 0.01, hue, wanted) >= MIN_CHROMA * wanted
    ):
        screen -= 0.01
    light_text = tone(hue, chroma, *LIGHT_TEXT["on_container"])
    dark_text = tone(hue, chroma, *DARK_TEXT["on_container"])

    def readable(text: str) -> bool:
        return contrast(text, tone(hue, chroma, screen, MAX_CHROMA)) >= TEXT_CONTRAST

    # Neither text readable, as on mid blues: darker until light text is
    while not readable(light_text) and not readable(dark_text):
        screen -= 0.01
    colors = {"container": tone(hue, chroma, screen, MAX_CHROMA)}
    text = LIGHT_TEXT if readable(light_text) else DARK_TEXT
    colors.update({role: tone(hue, chroma, light, limit) for role, (light, limit) in text.items()})
    colors["mark"] = tone(hue, chroma, *MARK[mode])
    return colors


# Black: a black screen in both modes; outside it the strongest neutral of the mode
BLACK = {
    "light": {
        "container": "#000000",
        "on_container": "#ffffff",
        "accent": "#ffffff",
        "on_accent": "#000000",
        "mark": "#1c1b1f",
    },
    "dark": {
        "container": "#000000",
        "on_container": "#ffffff",
        "accent": "#ffffff",
        "on_accent": "#000000",
        "mark": "#e6e1e5",
    },
}


def check(name: str, mode: str, colors: dict[str, str]) -> None:
    pairs = [("on_container", "container", TEXT_CONTRAST), ("on_accent", "accent", TEXT_CONTRAST)]
    for first, second, minimum in pairs:
        ratio = contrast(colors[first], colors[second])
        assert ratio >= minimum, f"{name} {mode}: {first} on {second} only {ratio:.2f}"
    # The slider's track on the screen, and the mark on every surface
    ratio = contrast(colors["accent"], colors["container"])
    assert ratio >= MARK_CONTRAST, f"{name} {mode}: accent on container only {ratio:.2f}"
    for surface in SURFACES[mode]:
        ratio = contrast(colors["mark"], surface)
        assert ratio >= MARK_CONTRAST, f"{name} {mode}: mark on {surface} only {ratio:.2f}"


def kotlin_colors(colors: dict[str, str]) -> str:
    def color(role: str) -> str:
        return f"Color(0xFF{colors[role][1:].upper()})"

    return (
        f"AlarmColors({color('container')}, {color('on_container')}, {color('accent')}, "
        f"{color('on_accent')}, {color('mark')})"
    )


def main() -> None:
    palettes = {name: {mode: palette(v, mode) for mode in ("light", "dark")} for name, v in HA_COLORS.items()}
    palettes["black"] = BLACK
    lines = []
    for name, modes in palettes.items():
        for mode, colors in modes.items():
            check(name, mode, colors)
        lines.append(
            f'        "{name}" to\n'
            f"            AlarmPalette(\n"
            f"                light = {kotlin_colors(modes['light'])},\n"
            f"                dark = {kotlin_colors(modes['dark'])},\n"
            f"            ),\n"
        )
    OUTPUT.write_text(
        "// Generated by dev/alarm_colors.py from Home Assistant's theme colors; change that script, not this file.\n"
        "package de.rimuru.avertly.ui.common\n\n"
        "import androidx.compose.ui.graphics.Color\n\n"
        "/** The alarm colors by HA name; see docs/technical/architecture.md#alarm-look. */\n"
        "internal val ALARM_COLORS: Map<String, AlarmPalette> =\n"
        "    mapOf(\n" + "".join(lines) + "    )\n",
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
