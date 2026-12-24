#!/usr/bin/env -S uv run python
"""Make the images and the clip for posts about Avertly, from the app's own screens.

Run `dev/promo_media.py` (needs ffmpeg); it writes into build/promo/, which is not committed: the files go into posts,
not into the repository. `collage.png` shows three alarm screens of the docs (dev/dev.py screenshots app) side by side;
`alarm.mp4` and `alarm.gif` are the clip from PromoFrames, which records the smoke alarm ringing and being
acknowledged with the app's own motion. Each screen sits on a dark background with rounded corners, like a device.
`screens/` has the docs' screenshots that posts show besides, as PNG, which every site takes.
"""

import shutil
import subprocess
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android"
SHOTS = ROOT / "docs/user/screenshots/app"
HA_SHOTS = ROOT / "docs/user/screenshots/ha"
# Shown in galleries and forum posts besides the collage and the clip
SCREENS = [
    SHOTS / "alarm-several.webp",
    SHOTS / "alarm-acknowledged.webp",
    SHOTS / "alarm-colors.webp",
    SHOTS / "home-dark.webp",
    HA_SHOTS / "trigger-alarm-type-chosen-dark.png",
]
FRAMES = ANDROID / "app/build/promo/frames"
OUT = ROOT / "build/promo"

BACKGROUND = (18, 18, 22)
FPS = 30
# The clip's last frame stays this long before it loops
HOLD_SECONDS = 1


def device(screen: Image.Image, height: int, radius: int) -> tuple[Image.Image, Image.Image]:
    """The screen at this height and its mask with rounded corners."""
    screen = screen.convert("RGB").resize((round(screen.width * height / screen.height), height), Image.LANCZOS)
    mask = Image.new("L", screen.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, screen.width - 1, screen.height - 1), radius, fill=255)
    return screen, mask


def background(size: tuple[int, int], boxes: list[tuple[int, int, int, int]], radius: int) -> Image.Image:
    """The dark background with a soft shadow under each box."""
    image = Image.new("RGB", size, BACKGROUND)
    shadow = Image.new("L", size, 0)
    for left, top, right, bottom in boxes:
        ImageDraw.Draw(shadow).rounded_rectangle((left, top + 16, right, bottom + 16), radius, fill=150)
    image.paste((0, 0, 0), (0, 0, *size), shadow.filter(ImageFilter.GaussianBlur(26)))
    return image


def collage() -> None:
    """Smoke, water and the cat side by side: the first image of a post."""
    height, gap, margin_x, margin_y, radius = 1400, 64, 120, 100, 64
    screens = [
        device(Image.open(SHOTS / f"{name}.webp"), height, radius) for name in ("alarm", "alarm-water", "alarm-cat")
    ]
    width = screens[0][0].width
    lefts = [margin_x + i * (width + gap) for i in range(len(screens))]
    size = (len(screens) * width + (len(screens) - 1) * gap + 2 * margin_x, height + 2 * margin_y)
    image = background(size, [(left, margin_y, left + width, margin_y + height) for left in lefts], radius)
    for left, (screen, mask) in zip(lefts, screens, strict=True):
        image.paste(screen, (left, margin_y), mask)
    image.save(OUT / "collage.png", optimize=True)


def screens() -> None:
    """The docs' screenshots as PNG."""
    folder = OUT / "screens"
    shutil.rmtree(folder, ignore_errors=True)
    folder.mkdir()
    for path in SCREENS:
        with Image.open(path) as image:
            image.save(folder / f"{path.stem}.png", optimize=True)


def clip() -> None:
    """The recorded frames on a 4:5 background, as MP4 and as a smaller GIF."""
    shutil.rmtree(FRAMES, ignore_errors=True)
    subprocess.run(
        ["./gradlew", ":app:recordRoborazziDebug", "--tests", "*PromoFrames*", "--rerun", "--quiet"],
        cwd=ANDROID,
        check=True,
    )
    frames = sorted(FRAMES.glob("f*.png"))
    if not frames:
        raise SystemExit("error: PromoFrames recorded no frames")
    size, height, radius = (1080, 1350), 1250, 56
    first, _ = device(Image.open(frames[0]), height, radius)
    left, top = (size[0] - first.width) // 2, (size[1] - height) // 2
    base = background(size, [(left, top, left + first.width, top + height)], radius)
    with tempfile.TemporaryDirectory() as temp:
        for index, frame in enumerate([*frames, *[frames[-1]] * (HOLD_SECONDS * FPS)]):
            screen, mask = device(Image.open(frame), height, radius)
            image = base.copy()
            image.paste(screen, (left, top), mask)
            image.save(Path(temp) / f"o{index:04d}.png")
        pattern = str(Path(temp) / "o%04d.png")
        ffmpeg = ["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS), "-i", pattern]
        video = ["-c:v", "libx264", "-crf", "18", "-preset", "slow", "-pix_fmt", "yuv420p", "-movflags", "+faststart"]
        subprocess.run([*ffmpeg, *video, str(OUT / "alarm.mp4")], check=True)
        # Smaller for places without video: 540 px wide, 20 frames a second, one palette for all frames
        palette = (
            "fps=20,scale=540:-1:flags=lanczos,split[a][b];"
            "[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4"
        )
        subprocess.run([*ffmpeg, "-vf", palette, "-loop", "0", str(OUT / "alarm.gif")], check=True)


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    collage()
    screens()
    clip()
    print(f"Written to {OUT.relative_to(ROOT)}: collage.png, alarm.mp4, alarm.gif, screens/")


if __name__ == "__main__":
    main()
