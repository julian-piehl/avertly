#!/usr/bin/env -S uv run python
"""Generate the parts of the site's preview images (shared links) in the alarm screen's style.

Run `dev/og_images.py` after `npm ci` in `site/` (it uses the site's fonts); the files it writes are committed. The
colors are the red alarm screen's (dev/alarm_colors.py), darkened as when acknowledged, so a preview reads as Avertly
without shouting like an emergency. Docs pages are built by astro-og-canvas (`site/src/pages/og/[...route].ts`) on
the background and with the logo and name written here; the home page's image is written whole: the logo and name
large and centered, one line below. See docs/technical/development/site.md#previews-and-ai-tools.
"""

from pathlib import Path

import logo
from alarm_colors import HA_COLORS, screen
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "site/src/assets/og"
HOME = ROOT / "site/public/og/index.png"
FONTS = ROOT / "site/node_modules/@fontsource-variable"

WIDTH, HEIGHT = 1200, 630
# astro-og-canvas's padding, where the logo sits on docs pages
PADDING = 72
SUPERSAMPLE = 4
# As the acknowledged alarm screen (ACKNOWLEDGED_DIM in AlarmScreen.kt)
DIM = 0.28
# The icon's circle and halo, as on the alarm screen: 12 of 136 px halo, at 14 % white
HALO = 12 / 136
HALO_WHITE = 36
# The logo's share of the circle
GLYPH = 0.62

RED = screen("red", HA_COLORS["red"])


def rgb(value: str, dim: float = 0.0) -> tuple[int, int, int]:
    return tuple(round(int(value[i : i + 2], 16) * (1 - dim)) for i in (1, 3, 5))


def font(name: str, size: int, weight: int) -> ImageFont.FreeTypeFont:
    loaded = ImageFont.truetype(str(FONTS / f"{name}/files/{name}-latin-wght-normal.woff2"), size)
    loaded.set_variation_by_axes([weight])
    return loaded


def badge(size: int) -> Image.Image:
    """The logo in white on the alarm red's circle, with a soft halo, as the alarm screen shows an alarm's icon."""
    big = size * SUPERSAMPLE
    image = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    halo = round(big * HALO)
    circle = (*rgb(RED["circle"]), 255)
    draw.ellipse((0, 0, big, big), fill=(255, 255, 255, HALO_WHITE))
    draw.ellipse((halo, halo, big - halo, big - halo), fill=circle)
    x, y, side = logo.TRIM
    glyph = (big - 2 * halo) * GLYPH
    offset = (big - glyph) / 2
    for depth, outline in enumerate(logo.CUTS["full"]):
        # The house white, the siren cut out to the circle, its highlight white again
        filled = depth == 0 or outline is logo.HIGHLIGHT
        points = [(px + offset, py + offset - glyph * 0.03) for px, py in logo.polygon(outline, glyph / side, (x, y))]
        draw.polygon(points, fill=(255, 255, 255, 255) if filled else circle)
    return image.resize((size, size), Image.Resampling.LANCZOS)


def background(center: tuple[float, float], radius: float, strength: float) -> Image.Image:
    """The alarm screen's gradient, darker towards the bottom, with the glow of its red at `center`."""
    image = Image.new("RGB", (WIDTH, HEIGHT))
    top, bottom = rgb(RED["top"], DIM), rgb(RED["bottom"], DIM)
    draw = ImageDraw.Draw(image)
    for y in range(HEIGHT):
        share = y / (HEIGHT - 1)
        color = tuple(round(a + (b - a) * share) for a, b in zip(top, bottom, strict=True))
        draw.line([(0, y), (WIDTH, y)], fill=color)
    glow = Image.new("L", (WIDTH, HEIGHT), 0)
    x, y = center
    ImageDraw.Draw(glow).ellipse((x - radius, y - radius, x + radius, y + radius), fill=round(255 * strength))
    image.paste(
        Image.new("RGB", (WIDTH, HEIGHT), rgb(RED["glow"])), mask=glow.filter(ImageFilter.GaussianBlur(radius * 0.4))
    )
    return image


def lockup(size: int, gap: int, name_size: int, weight: int) -> Image.Image:
    """The badge with "Avertly" beside it, white, on a transparent background."""
    name_font = font("schibsted-grotesk", name_size, weight)
    right = name_font.getbbox("Avertly", anchor="lm")[2]
    image = Image.new("RGBA", (size + gap + right, size), (0, 0, 0, 0))
    # Composited, not pasted: pasting would thin out the halo's alpha on the transparent background
    image.alpha_composite(badge(size))
    ImageDraw.Draw(image).text((size + gap, size / 2), "Avertly", font=name_font, fill="white", anchor="lm")
    return image


def docs_parts() -> None:
    """For astro-og-canvas: the background with the glow behind the logo, and the logo with the name at twice the
    size, so it stays sharp when the route scales it to `LOGO_HEIGHT`."""
    size = 112
    ASSETS.mkdir(parents=True, exist_ok=True)
    background((PADDING + size / 2, PADDING + size / 2), 420, 0.40).save(ASSETS / "background.png", optimize=True)
    lockup(size * 2, 56, 104, 700).save(ASSETS / "logo.png", optimize=True)


def home() -> None:
    """The home page's preview, whole: the logo and name large and centered, the home page's lead below."""
    size, gap, middle = 200, 40, 260
    image = background((WIDTH / 2, 250), 480, 0.48)
    mark = lockup(size, gap, 120, 800)
    image.paste(mark, ((WIDTH - mark.width) // 2, middle - size // 2), mark)
    draw = ImageDraw.Draw(image)
    lead = font("inter", 36, 400)
    lines = [
        "Home Assistant alarms as real alarms on Android:",
        "full screen, through silent mode, until someone answers.",
    ]
    for index, line in enumerate(lines):
        draw.text((WIDTH / 2, 440 + index * 52), line, font=lead, fill=rgb(RED["text"]), anchor="mm")
    HOME.parent.mkdir(parents=True, exist_ok=True)
    image.save(HOME, optimize=True)


if __name__ == "__main__":
    docs_parts()
    home()
