"""Generates the Split Pill launcher foreground and splash artwork for the app resources."""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.normpath(os.path.join(HERE, "..", "app", "src", "main", "res"))
FONT = "C:/Windows/Fonts/segoeuib.ttf"
SS = 4

# all geometry in 108-unit adaptive-icon space
PILL = (26.0, 44.0, 82.0, 64.0)      # x1, y1, x2, y2
KNOB = (27.5, 45.5, 55.5, 62.5)
TEXT_4G = (41.5, 54.0)
TEXT_5G = (68.5, 54.0)


def font(size):
    try:
        return ImageFont.truetype(FONT, size)
    except Exception:
        return ImageFont.load_default()


def centered(d, cx, cy, text, fnt, fill):
    bb = d.textbbox((0, 0), text, font=fnt)
    w, h = bb[2] - bb[0], bb[3] - bb[1]
    d.text((cx - w / 2 - bb[0], cy - h / 2 - bb[1]), text, font=fnt, fill=fill)


def foreground(size, transparent_track=False):
    """Pill on a transparent canvas (the adaptive icon foreground)."""
    S = size * SS
    unit = S / 108.0
    base = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x1, y1, x2, y2 = [v * unit for v in PILL]
    r = (y2 - y1) / 2
    if transparent_track:
        # splash: light track on the dark brand background
        d.rounded_rectangle([x1, y1, x2, y2], radius=r, fill=(255, 255, 255, 46),
                            outline=(255, 255, 255, 130), width=int(1.1 * unit))
    else:
        d.rounded_rectangle([x1, y1, x2, y2], radius=r, fill=(255, 255, 255, 46),
                            outline=(255, 255, 255, 130), width=int(1.1 * unit))
    kx1, ky1, kx2, ky2 = [v * unit for v in KNOB]
    d.rounded_rectangle([kx1, ky1, kx2, ky2], radius=(ky2 - ky1) / 2, fill=(63, 224, 197, 255))
    centered(d, TEXT_4G[0] * unit, TEXT_4G[1] * unit, "4G", font(int(9.2 * unit)), (7, 37, 79, 255))
    centered(d, TEXT_5G[0] * unit, TEXT_5G[1] * unit, "5G", font(int(9.2 * unit)), (255, 255, 255, 255))
    return Image.alpha_composite(base, layer).resize((size, size), Image.LANCZOS)


def write(path, image):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    image.save(path, "PNG")


def main():
    dens = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
    for name, px in dens.items():
        src = foreground(px * SS)
        write(os.path.join(RES, "mipmap-" + name, "ic_launcher_foreground.png"), src)
    # splash artwork: 432 px, drawn on transparent so the splash colour shows through
    write(os.path.join(RES, "drawable-nodpi", "ic_splash_icon.png"), foreground(432 * 2))
    print("done")


if __name__ == "__main__":
    main()
