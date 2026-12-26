#!/usr/bin/env python3
"""Generate PixiTV's original brand mark, launcher icon and Android TV banner."""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
FONTS = Path("C:/Windows/Fonts")
BRAND_FONT = FONTS / "bahnschrift.ttf"
CHINESE_FONT = FONTS / "msyhbd.ttc"


def hex_rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[i : i + 2], 16) for i in (0, 2, 4))


def gradient(size: tuple[int, int], start: str, end: str, axis: tuple[float, float] = (0.6, 1.0)) -> Image.Image:
    width, height = size
    xs = np.linspace(0.0, 1.0, width, dtype=np.float32)
    ys = np.linspace(0.0, 1.0, height, dtype=np.float32)
    grid_x, grid_y = np.meshgrid(xs, ys)
    t = (grid_x * axis[0] + grid_y * axis[1]) / (axis[0] + axis[1])
    c1 = np.array(hex_rgb(start), dtype=np.float32)
    c2 = np.array(hex_rgb(end), dtype=np.float32)
    arr = c1[None, None, :] + (c2 - c1)[None, None, :] * t[..., None]
    rgb = np.clip(arr, 0, 255).astype(np.uint8)
    return Image.fromarray(rgb, "RGB").convert("RGBA")


def rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    mask = Image.new("L", size, 0)
    draw = ImageDraw.Draw(mask)
    draw.rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255)
    return mask


def add_glow(canvas: Image.Image, center: tuple[int, int], radius: int, color: str, opacity: float) -> None:
    glow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(glow)
    r, g, b = hex_rgb(color)
    draw.ellipse(
        (center[0] - radius, center[1] - radius, center[0] + radius, center[1] + radius),
        fill=(r, g, b, int(255 * opacity)),
    )
    glow = glow.filter(ImageFilter.GaussianBlur(radius * 0.55))
    canvas.alpha_composite(glow)


def star(draw: ImageDraw.ImageDraw, cx: float, cy: float, outer: float, inner: float, fill: tuple[int, int, int, int]) -> None:
    points = []
    for i in range(8):
        angle = -math.pi / 2 + i * math.pi / 4
        r = outer if i % 2 == 0 else inner
        points.append((cx + math.cos(angle) * r, cy + math.sin(angle) * r))
    draw.polygon(points, fill=fill)


def brand_mark(size: int) -> Image.Image:
    scale = 2
    big = size * scale
    base = gradient((big, big), "#48C8FF", "#0063C8", axis=(0.45, 1.0))
    add_glow(base, (int(big * 0.82), int(big * 0.86)), int(big * 0.35), "#FF6FAE", 0.55)
    add_glow(base, (int(big * 0.2), int(big * 0.16)), int(big * 0.28), "#B7F0FF", 0.42)
    draw = ImageDraw.Draw(base)
    # Stylised P drawn from a rounded stem and bowl so it stays legible at launcher size.
    stem_box = (int(big * 0.27), int(big * 0.23), int(big * 0.39), int(big * 0.79))
    draw.rounded_rectangle(stem_box, radius=int(big * 0.06), fill=(255, 255, 255, 248))
    bowl_box = (int(big * 0.34), int(big * 0.23), int(big * 0.69), int(big * 0.55))
    draw.ellipse(bowl_box, fill=(255, 255, 255, 248))
    hole_box = (int(big * 0.45), int(big * 0.325), int(big * 0.58), int(big * 0.455))
    hole_color = (13, 104, 192, 255)
    draw.ellipse(hole_box, fill=hole_color)
    star(draw, big * 0.76, big * 0.25, big * 0.15, big * 0.052, (255, 241, 248, 255))
    star(draw, big * 0.2, big * 0.77, big * 0.045, big * 0.016, (216, 246, 255, 235))
    base = base.resize((size, size), Image.LANCZOS)
    mask = rounded_mask((size, size), int(size * 0.26))
    output = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    output.paste(base, (0, 0), mask)
    return output


def tv_banner() -> Image.Image:
    width, height = 640, 360
    canvas = gradient((width, height), "#080D1A", "#121B31", axis=(0.25, 1.0))
    add_glow(canvas, (560, 24), 250, "#007FDB", 0.55)
    add_glow(canvas, (34, 342), 220, "#FF4F9D", 0.24)
    add_glow(canvas, (470, 300), 190, "#6B4EFF", 0.25)
    # Faint grid lines for a gallery / blueprint feel. Draw on a separate overlay so
    # semi-transparent strokes never punch holes in the opaque banner.
    grid = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(grid)
    for x in range(0, width, 32):
        draw.line((x, 0, x + 80, height), fill=(164, 207, 255, 16), width=1)
    for y in range(18, height, 38):
        draw.line((0, y, width, y - 28), fill=(164, 207, 255, 14), width=1)
    canvas.alpha_composite(grid)

    # Tilted artwork cards.
    cards = [
        (487, 63, 70, 124, "#FF6FAE", "#7A4CFF", 9),
        (535, 86, 81, 138, "#44C7FF", "#0068C9", -6),
        (570, 55, 68, 118, "#FFC46B", "#FF6F91", 13),
    ]
    for x, y, cw, ch, c1, c2, angle in cards:
        card = gradient((cw, ch), c1, c2, axis=(0.6, 1.0))
        card_mask = rounded_mask((cw, ch), 11)
        card.putalpha(card_mask)
        art = Image.new("RGBA", (cw, ch), (0, 0, 0, 0))
        card_draw = ImageDraw.Draw(art)
        card_draw.ellipse((cw * 0.32, ch * 0.2, cw * 0.68, ch * 0.2 + cw * 0.36), fill=(255, 255, 255, 92))
        card_draw.polygon([(0, ch), (cw * 0.45, ch * 0.52), (cw, ch * 0.78), (cw, ch)], fill=(6, 18, 42, 108))
        star(card_draw, cw * 0.77, ch * 0.2, cw * 0.11, cw * 0.038, (255, 255, 255, 230))
        card.alpha_composite(art)
        rotated = card.rotate(angle, resample=Image.BICUBIC, expand=True)
        canvas.alpha_composite(rotated, (x - (rotated.width - cw) // 2, y - (rotated.height - ch) // 2))

    mark = brand_mark(118)
    canvas.alpha_composite(mark, (44, 111))
    draw = ImageDraw.Draw(canvas)
    title_font = ImageFont.truetype(str(BRAND_FONT), 86)
    try:
        title_font.set_variation_by_name("Bold")
    except Exception:
        pass
    draw.text((184, 100), "PIXITV", font=title_font, fill=(246, 249, 255, 255))
    eyebrow_font = ImageFont.truetype(str(BRAND_FONT), 14)
    draw.text((188, 68), "P I X I V   ·   U N O F F I C I A L  T V  C L I E N T", font=eyebrow_font, fill=(69, 189, 255, 255))
    tagline_font = ImageFont.truetype(str(CHINESE_FONT), 25)
    draw.text((187, 206), "把喜欢的画，放大到客厅", font=tagline_font, fill=(221, 233, 251, 255))
    pill_text = ImageFont.truetype(str(CHINESE_FONT), 16)
    pill = "发现 · 排行 · 搜索 · 全屏鉴赏"
    pill_box = draw.textbbox((0, 0), pill, font=pill_text)
    pill_width = pill_box[2] - pill_box[0]
    draw.rounded_rectangle((187, 260, 187 + pill_width + 30, 294), radius=17, fill=(22, 63, 102, 200), outline=(69, 189, 255, 100), width=1)
    draw.text((202, 266), pill, font=pill_text, fill=(178, 233, 255, 255))
    star(draw, 466, 93, 6, 2, (255, 223, 240, 210))
    star(draw, 117, 64, 4, 1.5, (169, 228, 255, 220))
    return canvas


def main() -> None:
    (RES / "drawable-xhdpi").mkdir(parents=True, exist_ok=True)
    (RES / "mipmap-xhdpi").mkdir(parents=True, exist_ok=True)
    brand_mark(144).save(RES / "drawable-xhdpi" / "brand_mark.png")
    brand_mark(288).save(RES / "mipmap-xhdpi" / "ic_launcher.png")
    tv_banner().save(RES / "drawable-xhdpi" / "tv_banner.png")
    # A copy for README / release notes.
    docs = ROOT / "docs"
    docs.mkdir(exist_ok=True)
    brand_mark(288).save(docs / "brand-mark.png")
    tv_banner().save(docs / "tv-banner.png")
    print("Generated brand_mark.png, ic_launcher.png and tv_banner.png")


if __name__ == "__main__":
    main()
