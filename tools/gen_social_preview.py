"""Draws docs/assets/social-preview.png: the 1280x640 picture GitHub and other sites show when the repository or the web
site is shared (upload it under Settings, Social preview on GitHub; the web site uses it from docs/_config.yml).
Studio colours (docs/DESIGN.md). Needs Pillow and the Arial fonts of Windows.

usage: python tools/gen_social_preview.py
"""
from pathlib import Path


ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "assets" / "social-preview.png"
FONTS = Path("C:/Windows/Fonts")

BACKGROUND, PANEL, TEXT, SECONDARY, ACCENT = "#101214", "#181B1F", "#E8E6E1", "#A0A5AD", "#E6A23C"
BRANDS = ["Soundcore", "Bose", "JBL", "Sony", "Galaxy Buds", "AirPods", "Nothing", "Pixel Buds", "SOUNDPEATS", "QCY", "1MORE", "EarFun", "Cambridge", "Sennheiser", "Jabra", "Skullcandy", "Huawei", "OnePlus", "Baseus", "Dell", "Fairbuds", "Moondrop", "Yandex", "Beyerdynamic", "Teufel", "Motorola", "KZ", "Xiaomi", "TOZO", "Walker's", "EPOS", "HONOR", "boAt", "GOBOULT", "Technics", "HOCO", "Lenovo", "Shokz", "Philips", "UGREEN", "Edifier", "Vivo", "Denon", "Bang & Olufsen"]


def font(name, size):
    from PIL import ImageFont

    return ImageFont.truetype(str(FONTS / name), size)


def main():
    from PIL import Image, ImageDraw

    image = Image.new("RGB", (1280, 640), BACKGROUND)
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, 18, 640], fill=ACCENT)
    draw.text((84, 70), "PairFree", font=font("arialbd.ttf", 132), fill=TEXT)
    draw.text((88, 232), "One open-source app for your earbuds and headphones", font=font("arial.ttf", 44), fill=SECONDARY)
    # The brands as chips, wrapped to the width: small enough that every row stays above the footer.
    chip_font = font("arialbd.ttf", 25)
    x, y, gap, pad = 88, 310, 10, 15
    for name in BRANDS:
        w = draw.textlength(name, font=chip_font) + 2 * pad
        if x + w > 1200:
            x, y = 88, y + 50
        draw.rounded_rectangle([x, y, x + w, y + 43], radius=8, fill=PANEL, outline="#2B3037", width=2)
        draw.text((x + pad, y + 6), name, font=chip_font, fill=TEXT)
        x += w + gap
    assert y + 43 < 560, "the brand chips run into the footer"
    draw.text((88, 566), "Android and Windows  ·  Open source (GPL-3.0)  ·  No account", font=font("arialbd.ttf", 34), fill=ACCENT)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    image.save(OUT, optimize=True)
    print(OUT, OUT.stat().st_size, "bytes")


if __name__ == "__main__":
    main()
