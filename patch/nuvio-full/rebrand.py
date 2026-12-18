#!/usr/bin/env python3
"""Rebrand NuvioMobile to Playtorrio: names, ids, colours, icons, wordmarks."""
import glob
import os
import re
import sys
from pathlib import Path

ROOT = Path.cwd()
BRAND = "Playtorrio"
PKG = "com.playtorrio.tv"
PKG_DEBUG = "com.playtorrio.tv.debug"

ACCENT_A = (0xFF, 0x7A, 0x18)
ACCENT_B = (0xFF, 0xB0, 0x20)
ACCENT_C = (0xFF, 0x4E, 0x50)
BG_DARK = (0x09, 0x09, 0x0D)


def replace_in_strings():
    count = 0
    files = list(ROOT.glob("composeApp/src/**/composeResources/values*/strings.xml"))
    files += list(ROOT.glob("composeApp/src/androidMain/res/values*/strings.xml"))
    files += list(ROOT.glob("androidApp/src/*/res/values*/strings.xml"))
    files += [ROOT / "composeApp/src/androidMain/res/values/strings.xml"]
    for p in files:
        if not p.exists():
            continue
        t = p.read_text(encoding="utf-8")
        out = []
        for line in t.split("\n"):
            if "Nuvio" in line and ("attribution" in line.lower() or "license" in line.lower()):
                out.append(line)
                continue
            line = line.replace("Nuvio/Debug", BRAND + " Debug")
            line = line.replace("Nuvio Debug", BRAND + " Debug")
            line = line.replace("Nuvio Benchmark", BRAND + " Benchmark")
            line = re.sub(r"(<string[^>]*>)([^<]*)Nuvio([^<]*)(</string>)",
                          lambda m: m.group(1) + m.group(2) + BRAND + m.group(3) + m.group(4),
                          line)
            out.append(line)
        new = "\n".join(out)
        if new != t:
            p.write_text(new, encoding="utf-8")
            count += 1
    print("strings files changed:", count)


def replace_package():
    p = ROOT / "androidApp/build.gradle.kts"
    t = p.read_text(encoding="utf-8")
    t = t.replace('applicationId = "com.nuvio.app"', 'applicationId = "%s"' % PKG)
    t = t.replace('com.nuviodebug.com', PKG_DEBUG)
    p.write_text(t, encoding="utf-8")
    print("applicationId:", PKG)


def replace_palette():
    p = ROOT / "composeApp/src/commonMain/kotlin/com/nuvio/app/core/ui/ThemeColors.kt"
    t = p.read_text(encoding="utf-8")
    start = t.index("val White = ThemeColorPalette(")
    end = t.index("\n    )", start) + len("\n    )")
    block = """val White = ThemeColorPalette(
        secondary = Color(0xFFFF7A18),
        secondaryVariant = Color(0xFFFFB020),
        accentGradient = listOf(
            Color(0xFFFFB020),
            Color(0xFFFF7A18),
            Color(0xFFFF4E50),
        ),
        nativeAccentHex = "#FF7A18",
        onSecondary = Color(0xFF111111),
        onSecondaryVariant = Color(0xFF111111),
        focusRing = Color(0xFFFFC247),
        focusBackground = Color(0xFF3A2410),
        background = Color(0xFF09090D),
        backgroundElevated = Color(0xFF14141B),
        backgroundCard = Color(0xFF1C1C26),
    )"""
    t = t[:start] + block + t[end:]
    p.write_text(t, encoding="utf-8")
    print("palette replaced")
    colors = ROOT / "composeApp/src/androidMain/res/values/colors.xml"
    if colors.exists():
        c = colors.read_text(encoding="utf-8")
        c = c.replace('<color name="app_icon_background">#000000</color>',
                      '<color name="app_icon_background">#09090D</color>')
        colors.write_text(c, encoding="utf-8")
        print("icon background colour set")


def find_font():
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf",
        "/usr/share/fonts/google-droid-sans-fonts/DroidSans-Bold.ttf",
    ]
    for c in candidates:
        if os.path.exists(c):
            return c
    hits = glob.glob("/usr/share/fonts/**/*Bold*.ttf", recursive=True)
    return hits[0] if hits else None


FONT = find_font()


def make_gradient(size, height=None):
    from PIL import Image
    w = size
    h = height if height else size
    img = Image.new("RGB", (w, h), BG_DARK)
    px = img.load()
    for y in range(h):
        for x in range(w):
            # diagonal blend ACCENT_A -> ACCENT_C with ACCENT_B sparkle in the middle
            t = (x + y) / (2.0 * max(1, w - 1))
            a = ACCENT_A
            b = ACCENT_C if t > 0.5 else ACCENT_B
            k = abs(t - 0.5) * 2
            r = int(a[0] + (b[0] - a[0]) * k)
            g = int(a[1] + (b[1] - a[1]) * k)
            bl = int(a[2] + (b[2] - a[2]) * k)
            px[x, y] = (r, g, bl)
    return img


def draw_glyph(img, scale=0.62):
    """White play triangle, centred."""
    from PIL import ImageDraw
    w, h = img.size
    cx, cy = w / 2.0, h / 2.0
    s = min(w, h) * scale
    pts = [
        (cx - s * 0.34, cy - s * 0.5),
        (cx - s * 0.34, cy + s * 0.5),
        (cx + s * 0.52, cy),
    ]
    d = ImageDraw.Draw(img)
    d.polygon(pts, fill=(255, 255, 255, 255) if img.mode == "RGBA" else (255, 255, 255))
    return img


def rounded(img, radius_fraction=0.22):
    from PIL import Image, ImageDraw
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(mask)
    r = int(min(w, h) * radius_fraction)
    d.rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out.convert("RGB")


def make_full_icon(size):
    img = make_gradient(size)
    draw_glyph(img)
    return rounded(img)


def make_foreground(size):
    from PIL import Image
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw_glyph(img, scale=0.52)
    return img


def make_monochrome(size):
    from PIL import Image, ImageDraw
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    w = size
    cx, cy = w / 2.0, w / 2.0
    s = w * 0.52
    pts = [
        (cx - s * 0.34, cy - s * 0.5),
        (cx - s * 0.34, cy + s * 0.5),
        (cx + s * 0.52, cy),
    ]
    d.polygon(pts, fill=(255, 255, 255, 255))
    return img


def make_wordmark(width=1085, height=344):
    from PIL import Image, ImageDraw, ImageFont
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    text = BRAND
    if FONT:
        size = 210
        while size > 40:
            f = ImageFont.truetype(FONT, size)
            box = d.textbbox((0, 0), text, font=f)
            if box[2] - box[0] <= width - 60:
                break
            size -= 5
        box = d.textbbox((0, 0), text, font=f)
        tw, th = box[2] - box[0], box[3] - box[1]
        x = (width - tw) / 2 - box[0]
        y = (height - th) / 2 - box[1]
        # gradient fill for the wordmark
        grad = make_gradient(width, height)
        mask = Image.new("L", (width, height), 0)
        ImageDraw.Draw(mask).text((x, y), text, font=f, fill=255)
        img.paste(grad.convert("RGBA"), (0, 0), mask)
    else:
        d.rounded_rectangle([60, 90, width - 60, height - 90], radius=60, fill=ACCENT_A + (255,))
    return img


def replace_icons():
    from PIL import Image
    changed = 0
    # Compose resource icons + wordmarks
    drawable = ROOT / "composeApp/src/commonMain/composeResources/drawable"
    for p in drawable.glob("app_icon_*.png"):
        make_full_icon(256).save(p)
        changed += 1
    for p in drawable.glob("app_logo_wordmark*.png"):
        make_wordmark(1085, 344).save(p)
        changed += 1
    # Android launcher mipmaps
    for p in (ROOT / "composeApp/src/androidMain/res").glob("mipmap-*/*.webp"):
        with Image.open(p) as im:
            w, h = im.size
        name = p.name
        if "monochrome" in name:
            out = make_monochrome(w)
        elif name.endswith("_foreground.webp"):
            out = make_foreground(w)
        else:
            out = make_full_icon(w)
        out.save(p, "WEBP", lossless=True)
        changed += 1
    # Any PNG mipmaps (legacy densities)
    for p in (ROOT / "composeApp/src/androidMain/res").glob("mipmap-*/*.png"):
        with Image.open(p) as im:
            w, h = im.size
        make_full_icon(w).save(p)
        changed += 1
    print("images regenerated:", changed)


def main():
    replace_in_strings()
    replace_package()
    replace_palette()
    replace_icons()
    print("rebrand to %s done" % BRAND)


if __name__ == "__main__":
    main()
