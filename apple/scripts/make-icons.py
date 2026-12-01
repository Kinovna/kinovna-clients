#!/usr/bin/env python3
"""Apple client icons from the Kinovna logo (yellow K on a dark background, like the desktop and TV apps).

  python clients/apple/scripts/make-icons.py

Creates iOS/Assets.xcassets (AppIcon 1024 px) and tvOS/Assets.xcassets (layered icon
400×240 and 1280×768, Top Shelf images). The result is committed, the script only needs to run when the logo changes.
"""

import json
import os
import shutil

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
BG = (16, 16, 23)
YELLOW = (245, 184, 61)
INFO = {"author": "xcode", "version": 1}

# Strokes of the letter K in 512×512 logo coordinates (per clients/desktop/src-tauri/icons/icon.png)
K_STROKES = [((143, 128), (143, 383)), ((152, 262), (290, 130)), ((205, 215), (336, 385))]
K_WIDTH = 46


def draw_k(draw, cx, cy, size):
    """K centered on (cx, cy), `size` = stroke height in px."""
    scale = size / 255
    ox, oy = 240, 256  # center of the K in the logo
    w = K_WIDTH * scale
    for (x1, y1), (x2, y2) in K_STROKES:
        a = (cx + (x1 - ox) * scale, cy + (y1 - oy) * scale)
        b = (cx + (x2 - ox) * scale, cy + (y2 - oy) * scale)
        draw.line([a, b], fill=YELLOW, width=round(w))
        for x, y in (a, b):
            draw.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=YELLOW)


def background(width, height):
    """Dark background with a subtle yellow glow in the middle (opaque)."""
    img = Image.new("RGB", (width, height), BG)
    glow = Image.new("RGB", (width, height), BG)
    d = ImageDraw.Draw(glow)
    r = min(width, height) * 0.55
    d.ellipse([width / 2 - r, height / 2 - r, width / 2 + r, height / 2 + r], fill=(48, 38, 22))
    return Image.blend(img, glow.filter(ImageFilter.GaussianBlur(r / 2)), 0.9)


def font(size):
    for name in ("segoeuib.ttf", "arialbd.ttf", "DejaVuSans-Bold.ttf", "Helvetica.ttc"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return None


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def imageset(path, images):
    """images: [(soubor, Image, scale)]"""
    os.makedirs(path, exist_ok=True)
    for name, img, _ in images:
        img.save(os.path.join(path, name))
    write_json(os.path.join(path, "Contents.json"), {
        "images": [{"filename": name, "idiom": "tv", "scale": scale} for name, _, scale in images],
        "info": INFO,
    })


def ios():
    catalog = os.path.join(ROOT, "iOS", "Assets.xcassets")
    shutil.rmtree(catalog, ignore_errors=True)
    write_json(os.path.join(catalog, "Contents.json"), {"info": INFO})
    icon = Image.new("RGB", (1024, 1024), BG)
    draw_k(ImageDraw.Draw(icon), 512 + 10, 512, 560)
    folder = os.path.join(catalog, "AppIcon.appiconset")
    os.makedirs(folder)
    icon.save(os.path.join(folder, "icon-1024.png"))
    write_json(os.path.join(folder, "Contents.json"), {
        "images": [{"filename": "icon-1024.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}],
        "info": INFO,
    })


def tv_stack(path, width, height, scales):
    """Layered icon: background and K in the foreground (parallax on focus)."""
    write_json(os.path.join(path, "Contents.json"), {
        "info": INFO,
        "layers": [{"filename": "Front.imagestacklayer"}, {"filename": "Back.imagestacklayer"}],
    })
    for layer in ("Front", "Back"):
        folder = os.path.join(path, f"{layer}.imagestacklayer")
        write_json(os.path.join(folder, "Contents.json"), {"info": INFO})
        images = []
        for scale in scales:
            w, h = width * scale, height * scale
            if layer == "Back":
                img = background(w, h)
            else:
                img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
                draw_k(ImageDraw.Draw(img), w / 2 + h * 0.02, h / 2, h * 0.5)
            suffix = "" if scale == 1 else f"@{scale}x"
            images.append((f"{layer.lower()}{suffix}.png", img, f"{scale}x"))
        imageset(os.path.join(folder, "Content.imageset"), images)


def top_shelf(width, height):
    img = background(width, height)
    draw = ImageDraw.Draw(img)
    k = height * 0.42
    f = font(int(height * 0.3))
    if f is None:
        draw_k(draw, width / 2, height / 2, k)
        return img
    text = "Kinovna"
    tw = draw.textlength(text, font=f)
    gap = height * 0.12
    total = k * 0.85 + gap + tw
    x = (width - total) / 2
    draw_k(draw, x + k * 0.42, height / 2, k)
    draw.text((x + k * 0.85 + gap, height / 2), text, font=f, fill=(240, 240, 245), anchor="lm")
    return img


def tvos():
    catalog = os.path.join(ROOT, "tvOS", "Assets.xcassets")
    shutil.rmtree(catalog, ignore_errors=True)
    write_json(os.path.join(catalog, "Contents.json"), {"info": INFO})
    brand = os.path.join(catalog, "App Icon & Top Shelf Image.brandassets")
    write_json(os.path.join(brand, "Contents.json"), {
        "assets": [
            {"filename": "App Icon - App Store.imagestack", "idiom": "tv", "role": "primary-app-icon", "size": "1280x768"},
            {"filename": "App Icon.imagestack", "idiom": "tv", "role": "primary-app-icon", "size": "400x240"},
            {"filename": "Top Shelf Image Wide.imageset", "idiom": "tv", "role": "top-shelf-image-wide", "size": "2320x720"},
            {"filename": "Top Shelf Image.imageset", "idiom": "tv", "role": "top-shelf-image", "size": "1920x720"},
        ],
        "info": INFO,
    })
    tv_stack(os.path.join(brand, "App Icon.imagestack"), 400, 240, [1, 2])
    tv_stack(os.path.join(brand, "App Icon - App Store.imagestack"), 1280, 768, [1])
    for name, (w, h) in (("Top Shelf Image", (1920, 720)), ("Top Shelf Image Wide", (2320, 720))):
        imageset(os.path.join(brand, f"{name}.imageset"), [
            ("shelf.png", top_shelf(w, h), "1x"),
            ("shelf@2x.png", top_shelf(w * 2, h * 2), "2x"),
        ])


if __name__ == "__main__":
    ios()
    tvos()
    print("ok")
