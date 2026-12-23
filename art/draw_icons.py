"""Renders the four NetMode 0.3 icon concept sheets (app icon, QS glyph, splash mock)."""
import os
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "concepts")
os.makedirs(OUT, exist_ok=True)

FONT_BOLD = "C:/Windows/Fonts/segoeuib.ttf"
FONT_REG = "C:/Windows/Fonts/segoeui.ttf"

SS = 3  # supersample factor for smooth edges


def font(size, bold=True):
    try:
        return ImageFont.truetype(FONT_BOLD if bold else FONT_REG, size)
    except Exception:
        return ImageFont.load_default()


def vgrad(size, top, bottom):
    img = Image.new("RGB", (size, size), top)
    d = ImageDraw.Draw(img)
    for y in range(size):
        t = y / max(1, size - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (size, y)], fill=c)
    return img


def dgrad(size, c1, c2):
    img = Image.new("RGB", (size, size), c1)
    d = ImageDraw.Draw(img)
    for y in range(size):
        t = y / max(1, size - 1)
        c = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
        d.line([(0, y), (size, y)], fill=c)
    return img


def centered_text(d, box, text, fnt, fill):
    x1, y1, x2, y2 = box
    bb = d.textbbox((0, 0), text, font=fnt)
    w, h = bb[2] - bb[0], bb[3] - bb[1]
    d.text(((x1 + x2 - w) / 2 - bb[0], (y1 + y2 - h) / 2 - bb[1]), text, font=fnt, fill=fill)


# ---------------------------------------------------------------- icon drawing (1024 canvas)

def icon_a(size):
    """Split Pill: a toggle track with 4G knob on the left and 5G on the right."""
    S = size * SS
    base = dgrad(S, (30, 111, 232), (11, 43, 102)).convert("RGBA")
    layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x1, x2, y1, y2 = 0.12 * S, 0.88 * S, 0.33 * S, 0.67 * S
    r = (y2 - y1) / 2
    d.rounded_rectangle([x1, y1, x2, y2], radius=r, fill=(255, 255, 255, 44),
                        outline=(255, 255, 255, 120), width=int(S * 0.012))
    mid = (x1 + x2) / 2
    pad = 0.024 * S
    d.rounded_rectangle([x1 + pad, y1 + pad, mid - pad, y2 - pad], radius=r - pad,
                        fill=(63, 224, 197, 255))
    centered_text(d, (x1 + pad, y1, mid - pad, y2), "4G", font(int(S * 0.125)), (7, 37, 79, 255))
    centered_text(d, (mid + pad, y1, x2 - pad, y2), "5G", font(int(S * 0.125)), (255, 255, 255, 255))
    return Image.alpha_composite(base, layer).convert("RGB").resize((size, size), Image.LANCZOS)


def icon_b(size):
    """Signal Knob: three rising bars and a teal 5G dot as the last signal step."""
    S = size * SS
    img = dgrad(S, (18, 38, 66), (8, 22, 44)).convert("RGBA")
    d = ImageDraw.Draw(img, "RGBA")
    base = 0.74 * S
    bw = 0.10 * S
    gap = 0.052 * S
    start = 0.18 * S
    heights = [0.26, 0.40, 0.54]
    for i, hgt in enumerate(heights):
        x = start + i * (bw + gap)
        d.rounded_rectangle([x, base - hgt * S, x + bw, base], radius=bw / 2, fill=(255, 255, 255, 235))
    cx = start + 3 * (bw + gap) + bw / 2
    cy = base - 0.62 * S
    rr = 0.095 * S
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(63, 224, 197, 255))
    # inner 5G dot mark
    d.ellipse([cx - rr * 0.36, cy - rr * 0.36, cx + rr * 0.36, cy + rr * 0.36], fill=(10, 32, 64, 255))
    # baseline
    d.rounded_rectangle([start, base + 0.045 * S, cx + rr + 0.02 * S, base + 0.075 * S],
                        radius=0.015 * S, fill=(255, 255, 255, 60))
    return img.convert("RGB").resize((size, size), Image.LANCZOS)


def arc_arrow(d, cx, cy, r, a0, a1, colour, width):
    import math
    # PIL arc uses degrees, 0 = 3 o'clock, clockwise
    d.arc([cx - r, cy - r, cx + r, cy + r], a0, a1, fill=colour, width=width)
    rad = math.radians(a1)
    tx, ty = cx + r * math.cos(rad), cy + r * math.sin(rad)
    # arrow head tangent
    tang = rad + math.pi / 2
    size = r * 0.30
    left = rad + math.pi - 0.9
    right = rad + math.pi + 0.9
    p1 = (tx + size * math.cos(left), ty + size * math.sin(left))
    p2 = (tx + size * math.cos(right), ty + size * math.sin(right))
    d.polygon([(tx + r * 0.12 * math.cos(tang), ty + r * 0.12 * math.sin(tang)), p1, p2], fill=colour)


def icon_c(size):
    """Swap Ring: two circular arrows around 5G."""
    S = size * SS
    img = dgrad(S, (13, 27, 56), (9, 48, 97)).convert("RGBA")
    d = ImageDraw.Draw(img, "RGBA")
    cx = cy = S / 2
    r = 0.30 * S
    w = int(S * 0.055)
    arc_arrow(d, cx, cy, r, 200, 320, (63, 224, 197, 255), w)
    arc_arrow(d, cx, cy, r, 20, 140, (255, 255, 255, 255), w)
    centered_text(d, (cx - r, cy - r * 0.8, cx + r, cy + r * 0.8), "5G", font(int(S * 0.26)),
                  (255, 255, 255, 255))
    return img.convert("RGB").resize((size, size), Image.LANCZOS)


def icon_d(size):
    """5G Monogram on a light card with signal arcs."""
    S = size * SS
    img = dgrad(S, (247, 250, 255), (214, 229, 252)).convert("RGBA")
    d = ImageDraw.Draw(img, "RGBA")
    f = font(int(S * 0.44))
    bb = d.textbbox((0, 0), "5", font=f)
    w5 = bb[2] - bb[0]
    fg = font(int(S * 0.44))
    bbg = d.textbbox((0, 0), "G", font=fg)
    wg = bbg[2] - bbg[0]
    total = w5 + wg + S * 0.02
    x = (S - total) / 2
    y = S * 0.30
    d.text((x - bb[0], y), "5", font=f, fill=(20, 102, 214, 255))
    d.text((x + w5 + S * 0.02 - bbg[0], y), "G", font=fg, fill=(18, 170, 150, 255))
    # signal arcs
    cx, cy = S * 0.74, S * 0.30
    for i, rr in enumerate([0.05, 0.10, 0.15]):
        d.arc([cx - rr * S, cy - rr * S, cx + rr * S, cy + rr * S], 200, 340,
              fill=(20, 102, 214, 150), width=int(S * 0.022))
    d.ellipse([cx - S * 0.018, cy - S * 0.018, cx + S * 0.018, cy + S * 0.018], fill=(20, 102, 214, 220))
    return img.convert("RGB").resize((size, size), Image.LANCZOS)


# ---------------------------------------------------------------- QS glyphs (white on transparent)

def qs_a(size):
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    w = int(S * 0.075)
    box = [S * 0.10, S * 0.30, S * 0.90, S * 0.70]
    r = (box[3] - box[1]) / 2
    d.rounded_rectangle(box, radius=r, outline=(255, 255, 255, 255), width=w)
    mid = S * 0.5
    d.rounded_rectangle([box[0] + w * 1.4, box[1] + w * 1.4, mid - w * 0.2, box[3] - w * 1.4],
                        radius=(box[3] - box[1]) / 2 - w * 1.4, fill=(255, 255, 255, 255))
    return img.resize((size, size), Image.LANCZOS)


def qs_b(size):
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    base = S * 0.80
    bw = S * 0.13
    gap = S * 0.075
    for i, hgt in enumerate([0.30, 0.46, 0.62]):
        x = S * 0.10 + i * (bw + gap)
        d.rounded_rectangle([x, base - hgt * S, x + bw, base], radius=bw / 2, fill=(255, 255, 255, 255))
    cx = S * 0.10 + 3 * (bw + gap) + bw / 2
    cy = base - 0.70 * S
    rr = S * 0.12
    d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(255, 255, 255, 255))
    return img.resize((size, size), Image.LANCZOS)


def qs_c(size):
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = cy = S / 2
    r = S * 0.33
    w = int(S * 0.095)
    arc_arrow(d, cx, cy, r, 195, 315, (255, 255, 255, 255), w)
    arc_arrow(d, cx, cy, r, 15, 135, (255, 255, 255, 255), w)
    d.ellipse([cx - S * 0.11, cy - S * 0.11, cx + S * 0.11, cy + S * 0.11], fill=(255, 255, 255, 255))
    return img.resize((size, size), Image.LANCZOS)


def qs_d(size):
    S = size * SS
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    centered_text(d, (0, 0, S, S), "5G", font(int(S * 0.62)), (255, 255, 255, 255))
    return img.resize((size, size), Image.LANCZOS)


CONCEPTS = [
    ("A", "Split Pill", "Two-option switch: the phone's selector as a toggle.", icon_a, qs_a,
     (30, 111, 232), (11, 43, 102)),
    ("B", "Signal Knob", "Rising signal bars, the last step is a 5G dot.", icon_b, qs_b,
     (18, 38, 66), (8, 22, 44)),
    ("C", "Swap Ring", "Two arrows swapping around 5G.", icon_c, qs_c,
     (13, 27, 56), (9, 48, 97)),
    ("D", "5G Monogram", "Light card, bold 5G with signal arcs.", icon_d, qs_d,
     (247, 250, 255), (214, 229, 252)),
]


def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def rounded_mask_rect(w, h, radius):
    m = Image.new("L", (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=radius, fill=255)
    return m


def paste_icon(sheet, icon, x, y, size, radius=None):
    im = icon.resize((size, size), Image.LANCZOS)
    if radius is not None:
        sheet.paste(im, (x, y), rounded_mask(size, radius))
    else:
        sheet.paste(im, (x, y))


def build_sheet():
    W, H = 1480, 1180
    sheet = Image.new("RGB", (W, H), (246, 247, 251))
    d = ImageDraw.Draw(sheet)
    d.text((48, 30), "NetMode 0.3 — icon concepts", font=font(44), fill=(20, 26, 36))
    d.text((48, 88), "App icon (dark + light), home-screen size, Quick Settings glyph, splash mock",
           font=font(22, False), fill=(95, 106, 122))

    cell_w, cell_h = 700, 520
    for i, (code, name, blurb, icon_fn, qs_fn, c1, c2) in enumerate(CONCEPTS):
        col, row = i % 2, i // 2
        ox, oy = 48 + col * (cell_w + 32), 140 + row * (cell_h + 24)
        d.rounded_rectangle([ox, oy, ox + cell_w, oy + cell_h], radius=28, fill=(255, 255, 255),
                            outline=(220, 226, 236), width=2)
        icon = icon_fn(420)
        # app icon on a dark mock and a light mock
        d.rounded_rectangle([ox + 24, oy + 24, ox + 250, oy + 250], radius=24, fill=(20, 23, 30))
        paste_icon(sheet, icon, ox + 40, oy + 40, 194, radius=92)
        d.rounded_rectangle([ox + 270, oy + 24, ox + 496, oy + 250], radius=24, fill=(236, 240, 248))
        paste_icon(sheet, icon, ox + 286, oy + 40, 194, radius=92)
        # home screen size
        d.rounded_rectangle([ox + 516, oy + 24, ox + 676, oy + 250], radius=24, fill=(238, 242, 249))
        paste_icon(sheet, icon, ox + 536, oy + 70, 56, radius=27)
        paste_icon(sheet, icon, ox + 606, oy + 70, 56, radius=27)
        paste_icon(sheet, icon, ox + 536, oy + 150, 40, radius=19)
        paste_icon(sheet, icon, ox + 590, oy + 150, 40, radius=19)
        paste_icon(sheet, icon, ox + 644, oy + 150, 40, radius=19)

        # QS glyph mock: dark tile row and light tile row
        qs = qs_fn(240)
        d.rounded_rectangle([ox + 24, oy + 274, ox + 396, oy + 440], radius=24, fill=(28, 33, 43))
        big = qs.resize((96, 96), Image.LANCZOS)
        sheet.paste(big, (ox + 60, oy + 309), big)
        small = qs.resize((48, 48), Image.LANCZOS)
        sheet.paste(small, (ox + 190, oy + 333), small)
        d.text((ox + 258, oy + 330), "QS", font=font(22), fill=(180, 190, 205))
        d.rounded_rectangle([ox + 412, oy + 274, ox + 676, oy + 440], radius=24, fill=(241, 244, 250))
        black = Image.new("RGBA", qs.size, (0, 0, 0, 0))
        black.paste((30, 34, 44, 255), (0, 0), qs.split()[3])
        bigb = black.resize((96, 96), Image.LANCZOS)
        sheet.paste(bigb, (ox + 436, oy + 309), bigb)
        smallb = black.resize((48, 48), Image.LANCZOS)
        sheet.paste(smallb, (ox + 560, oy + 333), smallb)

        d.text((ox + 24, oy + 456), f"{code}.  {name}", font=font(28), fill=(20, 26, 36))
        d.text((ox + 24, oy + 492), blurb, font=font(19, False), fill=(95, 106, 122))

    sheet.save(os.path.join(OUT, "concepts-overview.png"))


def build_splash():
    W, H = 1480, 900
    sheet = Image.new("RGB", (W, H), (246, 247, 251))
    d = ImageDraw.Draw(sheet)
    d.text((48, 30), "NetMode splash screen concepts", font=font(40), fill=(20, 26, 36))
    d.text((48, 84), "Centered icon on the brand colour, app name underneath (Android 12+ system splash)",
           font=font(21, False), fill=(95, 106, 122))
    for i, (code, name, blurb, icon_fn, qs_fn, c1, c2) in enumerate(CONCEPTS):
        ox = 48 + i * 350
        oy = 140
        # phone silhouette
        ph_w, ph_h = 320, 660
        d.rounded_rectangle([ox, oy, ox + ph_w, oy + ph_h], radius=44, fill=(20, 23, 30))
        d.rounded_rectangle([ox + 8, oy + 8, ox + ph_w - 8, oy + ph_h - 8], radius=38,
                            fill=c1 if code != "D" else (247, 250, 255))
        if code != "D":
            grad = vgrad(ph_w - 16, c1, c2)
            grad = grad.resize((ph_w - 16, ph_h - 16), Image.BILINEAR)
            sheet.paste(grad, (ox + 8, oy + 8), rounded_mask_rect(ph_w - 16, ph_h - 16, 38))
        icon = icon_fn(300)
        size = 190
        ic = icon.resize((size, size), Image.LANCZOS)
        sheet.paste(ic, (ox + (ph_w - size) // 2, oy + 230), rounded_mask(size, 44))
        title_fg = (20, 26, 36) if code == "D" else (255, 255, 255)
        sub_fg = (70, 84, 104) if code == "D" else (190, 205, 230)
        centered_text(ImageDraw.Draw(sheet), (ox, oy + 440, ox + ph_w, oy + 500), "NetMode",
                      font(40), title_fg)
        centered_text(ImageDraw.Draw(sheet), (ox, oy + 500, ox + ph_w, oy + 540), "4G / 5G control",
                      font(20, False), sub_fg)
        d.text((ox + 18, oy + ph_h + 16), f"{code}.  {name}", font=font(24), fill=(20, 26, 36))
    sheet.save(os.path.join(OUT, "splash-overview.png"))


def build_hero():
    """Large side-by-side of the four app icons on a phone wallpaper tone."""
    S = 1600
    sheet = Image.new("RGB", (S, 720), (14, 17, 24))
    d = ImageDraw.Draw(sheet)
    for i, (code, name, blurb, icon_fn, qs_fn, c1, c2) in enumerate(CONCEPTS):
        icon = icon_fn(360)
        x = 90 + i * 380
        sheet.paste(icon, (x, 90), rounded_mask(360, 84))
        centered_text(d, (x - 20, 470, x + 380, 520), name, font(30), (235, 240, 250))
        centered_text(d, (x - 20, 520, x + 380, 560), f"Concept {code}", font(22, False), (140, 152, 172))
    sheet.save(os.path.join(OUT, "hero-dark.png"))


if __name__ == "__main__":
    build_hero()
    build_sheet()
    build_splash()
    for f in ("hero-dark.png", "concepts-overview.png", "splash-overview.png"):
        p = os.path.join(OUT, f)
        print(f, os.path.getsize(p), Image.open(p).size)
