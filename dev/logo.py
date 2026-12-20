#!/usr/bin/env -S uv run python
"""Generate Avertly's logo in every variant from one geometry.

Run `dev/logo.py`; the files it writes are committed. The logo is a house with a siren cut out of it, drawn on a
48 by 48 grid. Every shape is built from exact outlines (lines and circular arcs), so the same paths go into SVG,
Android vector drawables and, flattened, the PNGs for Home Assistant; nesting decides fill: the house is filled,
the siren and rays are holes, the highlight on the dome is filled again (even-odd).

Two cuts: `full` for sizes of about 32 px and more, `small` for the status bar and notifications, without the
thin highlight and with thicker rays. In two colors the holes are white instead of empty, so the siren looks the
same on light and dark backgrounds; one-color uses keep them empty. See docs/technical/development/conventions.md#logo.
"""

import math
from dataclasses import dataclass
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
LOGO_DIR = ROOT / "docs/logo"
RES = ROOT / "android/app/src/main/res"
BRAND = ROOT / "custom_components/avertly/brand"
FAVICON = ROOT / "site/public/favicon.svg"

# The logo's red (android/app/src/main/res/values/colors.xml, logo_background)
RED = "#C62828"
WHITE = "#FFFFFF"
# Trimmed bounds of the house outline on the grid, as a square around its center
TRIM = (5.0, 4.5, 38.0)  # x, y, size
# App icon: corner radius and glyph scale relative to the tile, as in the approved draft
TILE_RADIUS = 36 / 160
TILE_GLYPH = 104 / 160
# Android adaptive icon: 108 dp canvas; at 1.2 dp per grid unit the house's corners stay inside the 66 dp safe zone
ADAPTIVE = 108
ADAPTIVE_SCALE = 1.2
# Center of the house's outline on the grid
CENTER = (24.0, 23.5)
SUPERSAMPLE = 4
ARC_STEP = math.radians(3)

Point = tuple[float, float]


@dataclass(frozen=True)
class Arc:
    center: Point
    radius: float
    start: float
    sweep: float  # radians; positive turns clockwise on screen (y down)

    def at(self, angle: float) -> Point:
        return (self.center[0] + self.radius * math.cos(angle), self.center[1] + self.radius * math.sin(angle))

    @property
    def end(self) -> Point:
        return self.at(self.start + self.sweep)


# A closed outline: a start point, then lines (Point) and arcs
Outline = tuple[Point, list[Point | Arc]]


def rounded(points: list[Point], radius: float) -> Outline:
    """A convex polygon (or a line for two points) grown by `radius` with round corners: a stroke's outline."""
    cx = sum(p[0] for p in points) / len(points)
    cy = sum(p[1] for p in points) / len(points)

    def normal(a: Point, b: Point) -> float:
        angle = math.atan2(b[1] - a[1], b[0] - a[0]) - math.pi / 2
        mid = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        outward = (mid[0] - cx) * math.cos(angle) + (mid[1] - cy) * math.sin(angle)
        return angle if outward > 0 or len(points) == 2 else angle + math.pi

    n = len(points)
    normals = [normal(points[i], points[(i + 1) % n]) for i in range(n)]
    if n == 2:
        normals[1] = normals[0] + math.pi
    segments: list[Point | Arc] = []
    for i in range(n):
        p = points[i]
        start = normals[i - 1]
        sweep = (normals[i] - start + math.pi) % (2 * math.pi) - math.pi
        middle = start + sweep / 2
        if (p[0] - cx) * math.cos(middle) + (p[1] - cy) * math.sin(middle) < 0:
            sweep -= math.copysign(2 * math.pi, sweep)
        arc = Arc(p, radius, start, sweep)
        segments += [arc.at(start), arc]
    first = segments[0]
    assert not isinstance(first, Arc)
    return first, segments[1:]


def line(a: Point, b: Point, width: float) -> Outline:
    return rounded([a, b], width / 2)


HOUSE = rounded([(24, 7), (41, 22), (41, 40), (7, 40), (7, 22)], 2)
DOME: Outline = ((16, 33), [(16, 27.5), Arc((24, 27.5), 8, math.pi, math.pi), (32, 33)])
BASE = line((14.8, 36), (33.2, 36), 3.6)
# The dome's highlight: a quarter ring with round ends
HIGHLIGHT: Outline = (
    (19.3, 30.5),
    [
        (19.3, 27.8),
        Arc((24, 27.8), 4.7, math.pi, math.pi / 2),
        Arc((24, 24.1), 1, -math.pi / 2, math.pi),
        Arc((24, 27.8), 2.7, -math.pi / 2, -math.pi / 2),
        (21.3, 30.5),
        Arc((20.3, 30.5), 1, 0, math.pi),
    ],
)


def rays(top: tuple[Point, Point], left: tuple[Point, Point], width: float) -> list[Outline]:
    """The top ray and the left one, mirrored for the right."""
    (ax, ay), (bx, by) = left
    return [line(*top, width), line(*left, width), line((48 - ax, ay), (48 - bx, by), width)]


CUTS = {
    "full": [HOUSE, DOME, BASE, *rays(((24, 15.2), (24, 17.6)), ((14.6, 19.6), (16.3, 21.3)), 2.6), HIGHLIGHT],
    "small": [HOUSE, DOME, BASE, *rays(((24, 14.8), (24, 17.8)), ((14.4, 19.4), (16.4, 21.4)), 3.0)],
}


def number(value: float) -> str:
    return f"{value:.3f}".rstrip("0").rstrip(".")


def path_data(outlines: list[Outline]) -> str:
    """SVG path data, also valid as Android pathData."""
    parts = []
    for start, segments in outlines:
        parts.append(f"M{number(start[0])},{number(start[1])}")
        for segment in segments:
            if isinstance(segment, Arc):
                r = number(segment.radius)
                large = int(abs(segment.sweep) > math.pi)
                sweep = int(segment.sweep > 0)
                # A half circle split in two: one 180° arc is ambiguous for some renderers
                arcs = [segment]
                if math.isclose(abs(segment.sweep), math.pi):
                    half = segment.sweep / 2
                    arcs = [
                        Arc(segment.center, segment.radius, segment.start, half),
                        Arc(segment.center, segment.radius, segment.start + half, half),
                    ]
                for arc in arcs:
                    x, y = arc.end
                    parts.append(f"A{r},{r} 0 {large},{sweep} {number(x)},{number(y)}")
            else:
                parts.append(f"L{number(segment[0])},{number(segment[1])}")
        parts.append("Z")
    return "".join(parts)


def polygon(outline: Outline, scale: float, offset: Point) -> list[Point]:
    start, segments = outline
    points = [start]
    for segment in segments:
        if isinstance(segment, Arc):
            steps = max(2, math.ceil(abs(segment.sweep) / ARC_STEP))
            points += [segment.at(segment.start + segment.sweep * i / steps) for i in range(1, steps + 1)]
        else:
            points.append(segment)
    return [((x - offset[0]) * scale, (y - offset[1]) * scale) for x, y in points]


def png(outlines: list[Outline], size: int) -> Image.Image:
    """The trimmed two-color logo on a transparent square: a red house, a white siren, its highlight red again."""
    x, y, side = TRIM
    big = size * SUPERSAMPLE
    image = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    for depth, outline in enumerate(outlines):
        filled = depth == 0 or outline is HIGHLIGHT
        draw.polygon(polygon(outline, big / side, (x, y)), fill=RED if filled else WHITE)
    return image.resize((size, size), Image.Resampling.LANCZOS)


def svg(view_box: str, body: str) -> str:
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view_box}">{body}</svg>\n'


def svg_path(cut: str, color: str, transform: str = "") -> str:
    attribute = f' transform="{transform}"' if transform else ""
    return f'<path fill="{color}" fill-rule="evenodd"{attribute} d="{path_data(CUTS[cut])}"/>'


def svg_two_colors(cut: str) -> str:
    """The red house, and on it the siren in white with the highlight left out, so the red shows through."""
    house, *siren = CUTS[cut]
    return (
        f'<path fill="{RED}" d="{path_data([house])}"/>'
        f'<path fill="{WHITE}" fill-rule="evenodd" d="{path_data(siren)}"/>'
    )


def vector(size_dp: int, viewport: int, path: str, comment: str, scale: float = 0, tint: bool = False) -> str:
    """An Android vector drawable of one white even-odd path, scaled around the logo's center if `scale` is set."""
    indent = "        " if scale else "    "
    lines = [
        f"{indent}<path",
        f'{indent}    android:fillColor="#FFFFFF"',
        f'{indent}    android:fillType="evenOdd"',
        f'{indent}    android:pathData="{path}" />',
    ]
    if scale:
        x, y = (number(viewport / 2 - c * scale) for c in CENTER)
        size = number(scale)
        group = f'android:scaleX="{size}" android:scaleY="{size}" android:translateX="{x}" android:translateY="{y}"'
        lines = [f"    <group {group}>", *lines, "    </group>"]
    tint_line = ['    android:tint="#FFFFFF"'] if tint else []
    return "\n".join(
        [
            '<?xml version="1.0" encoding="utf-8"?>',
            f"<!-- {comment} Generated by dev/logo.py. -->",
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
            f'    android:width="{size_dp}dp"',
            f'    android:height="{size_dp}dp"',
            *tint_line,
            f'    android:viewportWidth="{viewport}"',
            f'    android:viewportHeight="{viewport}">',
            *lines,
            "</vector>",
            "",
        ]
    )


def main() -> None:
    LOGO_DIR.mkdir(exist_ok=True)
    x, y, side = TRIM
    trimmed = f"{number(x)} {number(y)} {number(side)} {number(side)}"
    (LOGO_DIR / "logo.svg").write_text(svg(trimmed, svg_two_colors("full")))
    (LOGO_DIR / "logo-small.svg").write_text(svg(trimmed, svg_path("small", RED)))
    dx, dy = (number(24 - c * TILE_GLYPH) for c in CENTER)
    center = f"translate({dx} {dy}) scale({number(TILE_GLYPH)})"
    tile = f'<rect width="48" height="48" rx="{number(48 * TILE_RADIUS)}" fill="{RED}"/>'
    icon = svg("0 0 48 48", tile + svg_path("full", WHITE, center))
    (LOGO_DIR / "icon.svg").write_text(icon)
    # The documentation site's favicon is the icon
    FAVICON.write_text(icon)

    (RES / "drawable/ic_launcher_foreground.xml").write_text(
        vector(
            ADAPTIVE,
            ADAPTIVE,
            path_data(CUTS["full"]),
            "App icon foreground and themed (monochrome) layer: the logo inside the adaptive icon's safe zone.",
            scale=ADAPTIVE_SCALE,
        )
    )
    (RES / "drawable/ic_notification.xml").write_text(
        vector(24, 48, path_data(CUTS["small"]), "Status bar icon: the logo's small cut.", tint=True)
    )

    BRAND.mkdir(exist_ok=True)
    png(CUTS["full"], 256).save(BRAND / "icon.png", optimize=True)
    png(CUTS["full"], 512).save(BRAND / "icon@2x.png", optimize=True)


if __name__ == "__main__":
    main()
