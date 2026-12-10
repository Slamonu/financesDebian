"""Turns scanned receipts into photo-like images for the draft benchmark (#113).

Each scan becomes what a phone photo of the same receipt looks like: the paper on a table, slightly turned and seen
at an angle, with uneven light, a soft shadow, a little blur and JPEG compression; a quarter are stored sideways with
an EXIF orientation, as phones do. The same seed always gives the same images, so benchmark runs can be compared.
The photo keeps the scan's name (Image_X.pdf -> Image_X.jpg), which is how the benchmark finds the saved invoice.

    python make_photo_set.py invoices/treated invoices/photos-synthetic [--seed 113] [--limit N]

Needs: pdftoppm (Poppler), Pillow and NumPy.
"""
import argparse
import random
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

PHOTO_LONG_EDGE = 4000  # a 12-megapixel phone photo is about 4000 x 3000


def render(scan: Path, workdir: Path) -> Image.Image:
    if scan.suffix.lower() == ".pdf":
        out = workdir / "page"
        subprocess.run(["pdftoppm", "-r", "200", "-gray", "-png", "-singlefile", "-f", "1", "-l", "1", str(scan), str(out)],
                       check=True, capture_output=True)
        return Image.open(str(out) + ".png").convert("L")
    return Image.open(scan).convert("L")


def crop_to_paper(page: Image.Image) -> Image.Image:
    """A scan is an A4 page with the receipt somewhere on it: keep the receipt (plus a margin)."""
    pixels = np.asarray(page)
    dark = pixels < 200
    rows, cols = np.where(dark)
    if len(rows) < 100:
        return page
    top, bottom = np.percentile(rows, [0.5, 99.5]).astype(int)
    left, right = np.percentile(cols, [0.5, 99.5]).astype(int)
    margin = 40
    return page.crop((max(0, left - margin), max(0, top - margin),
                      min(page.width, right + margin), min(page.height, bottom + margin)))


def table(width: int, height: int, rng: random.Random) -> Image.Image:
    base = rng.randint(70, 140)
    noise = np.random.default_rng(rng.randint(0, 2**31)).normal(0, 12, (height // 8 + 1, width // 8 + 1))
    grain = Image.fromarray(np.clip(base + noise, 0, 255).astype("uint8")).resize((width, height), Image.BILINEAR)
    return grain.filter(ImageFilter.GaussianBlur(3))


def perspective_coefficients(source, target):
    """Coefficients for Image.transform(PERSPECTIVE) mapping target corners back to source corners."""
    matrix = []
    for (x, y), (u, v) in zip(target, source):
        matrix.append([x, y, 1, 0, 0, 0, -u * x, -u * y])
        matrix.append([0, 0, 0, x, y, 1, -v * x, -v * y])
    a = np.array(matrix, dtype=float)
    b = np.array([c for point in source for c in point], dtype=float)
    return np.linalg.solve(a, b).tolist()


def photograph(receipt: Image.Image, rng: random.Random) -> Image.Image:
    # The receipt takes up most of the frame's height, like a photo framed on the receipt.
    height = PHOTO_LONG_EDGE
    width = PHOTO_LONG_EDGE * 3 // 4
    scale = rng.uniform(0.78, 0.92) * height / receipt.height
    paper = receipt.resize((max(1, int(receipt.width * scale)), max(1, int(receipt.height * scale))), Image.LANCZOS)
    if paper.width > width * 0.9:
        paper = paper.resize((int(width * 0.9), int(paper.height * width * 0.9 / paper.width)), Image.LANCZOS)
    photo = table(width, height, rng)
    x = (width - paper.width) // 2 + rng.randint(-width // 20, width // 20)
    y = (height - paper.height) // 2 + rng.randint(-height // 30, height // 30)
    photo.paste(paper, (x, y))
    mask_box = [x, y, x + paper.width, y + paper.height]

    # Turned a little and seen at an angle: move each corner of the frame, then warp.
    jitter = 0.05
    corners = [(0, 0), (width, 0), (width, height), (0, height)]
    moved = [(cx + rng.uniform(-jitter, jitter) * width, cy + rng.uniform(-jitter, jitter) * height) for cx, cy in corners]
    photo = photo.transform((width, height), Image.PERSPECTIVE, perspective_coefficients(corners, moved), Image.BICUBIC,
                            fillcolor=90)
    photo = photo.rotate(rng.uniform(-8, 8), resample=Image.BICUBIC, fillcolor=90)

    # Light from one side, and a soft shadow (a hand or the phone) across part of the receipt.
    array = np.asarray(photo).astype(float)
    gradient = np.linspace(rng.uniform(0.55, 0.8), rng.uniform(0.95, 1.1), width)
    if rng.random() < 0.5:
        gradient = gradient[::-1]
    array *= gradient[np.newaxis, :]
    shadow = Image.new("L", (width, height), 0)
    sx = rng.randint(0, width // 2)
    ImageDraw.Draw(shadow).polygon([(sx, 0), (sx + width // 3, 0), (sx + width // 2, height), (sx + width // 6, height)],
                                   fill=int(255 * rng.uniform(0.25, 0.45)))
    shadow = np.asarray(shadow.filter(ImageFilter.GaussianBlur(120))).astype(float) / 255
    array *= 1 - shadow
    photo = Image.fromarray(np.clip(array, 0, 255).astype("uint8"))
    return photo.filter(ImageFilter.GaussianBlur(rng.uniform(0.6, 1.4))).convert("RGB")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("scans", type=Path)
    parser.add_argument("photos", type=Path)
    parser.add_argument("--seed", type=int, default=113)
    parser.add_argument("--limit", type=int, default=0)
    args = parser.parse_args()
    args.photos.mkdir(parents=True, exist_ok=True)
    scans = sorted(p for p in args.scans.iterdir() if p.suffix.lower() in (".pdf", ".png", ".jpg", ".jpeg"))
    if args.limit:
        scans = scans[:args.limit]
    with tempfile.TemporaryDirectory() as workdir:
        for index, scan in enumerate(scans, 1):
            rng = random.Random(f"{args.seed}:{scan.name}")
            photo = photograph(crop_to_paper(render(scan, Path(workdir))), rng)
            target = args.photos / (scan.stem + ".jpg")
            if rng.random() < 0.25:
                # Stored sideways with EXIF orientation 6 ("turn 90 degrees clockwise to show"), as phones often do.
                exif = Image.Exif()
                exif[0x0112] = 6
                photo.rotate(90, expand=True).save(target, quality=85, exif=exif)
            else:
                photo.save(target, quality=85)
            print(f"[{index}/{len(scans)}] {target.name}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
