#!/usr/bin/env python3
"""Generate the Villager Full Trades 26.x GUI art (background + widget atlas).

Outputs 1x RGBA PNGs (drawn at 2x and downsampled for smooth rounded corners):
  assets/villagerfulltrades/textures/gui/vft_background.png  340x230
  assets/villagerfulltrades/textures/gui/vft_widgets.png     512x128
"""
import os
from PIL import Image, ImageDraw

S = 2
ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(os.path.dirname(ROOT), "src", "main", "resources", "assets", "villagerfulltrades", "textures", "gui")
os.makedirs(OUT, exist_ok=True)

GOLD = (214, 178, 96, 255)
GOLD_DIM = (150, 122, 62, 255)
EDGE = (48, 96, 82, 255)
EDGE_SOFT = (35, 74, 63, 255)
DEEP = (7, 22, 19, 255)


def sc(v):
    return int(round(v * S))


def box(x, y, w, h):
    return (sc(x), sc(y), sc(x + w - 1), sc(y + h - 1))


def vgrad(size, top, bottom, radius=0):
    w, h = size
    grad = Image.new("RGBA", (w, h))
    px = grad.load()
    for yy in range(h):
        t = yy / max(1, h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (int(top[3] + (bottom[3] - top[3]) * t),)
        for xx in range(w):
            px[xx, yy] = c
    if radius <= 0:
        return grad
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=radius, fill=255)
    grad.putalpha(Image.composite(grad.getchannel("A"), Image.new("L", (w, h), 0), mask))
    return grad


def rounded(base, x, y, w, h, radius, fill=None, outline=None, width=1):
    d = ImageDraw.Draw(base)
    d.rounded_rectangle((sc(x), sc(y), sc(x + w - 1), sc(y + h - 1)), radius=sc(radius),
                        fill=fill, outline=outline, width=sc(width) if outline else 0)


def rounded_gradient(base, x, y, w, h, radius, top, bottom, outline=None, width=1):
    wpx, hpx = sc(w), sc(h)
    g = vgrad((wpx, hpx), top, bottom, radius=sc(radius))
    base.alpha_composite(g, (sc(x), sc(y)))
    if outline:
        ImageDraw.Draw(base).rounded_rectangle((sc(x), sc(y), sc(x + wpx - 1), sc(y + hpx - 1)), radius=sc(radius),
                                               outline=outline, width=sc(width))



def alpha_rr(base, x, y, w, h, radius, fill=None, outline=None, width=1):
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).rounded_rectangle((sc(x), sc(y), sc(x + w - 1), sc(y + h - 1)), radius=sc(radius),
                                            fill=fill, outline=outline, width=sc(width) if outline else 0)
    base.alpha_composite(layer)


def draw_background():
    W, H = sc(340), sc(230)
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    # soft outer shadow (rounded, offset down)
    for spread, alpha in ((7, 20), (5, 28), (3, 38), (1, 55)):
        rounded(img, spread, 2 + spread // 2, 340 - 2 * spread, 228 - spread, 10, fill=(0, 0, 0, alpha))
    # main window
    rounded_gradient(img, 0, 0, 340, 230, 9, (19, 56, 48, 255), (9, 31, 27, 255), outline=GOLD, width=1)
    rounded(img, 1, 1, 338, 228, 8, outline=(52, 108, 92, 255), width=1)
    # top sheen
    sheen = Image.new("RGBA", (sc(340), sc(26)), (0, 0, 0, 0))
    ds = ImageDraw.Draw(sheen)
    for yy in range(sc(26)):
        a = int(26 * (1 - yy / sc(26)))
        ds.line((0, yy, sc(340), yy), fill=(210, 245, 230, a))
    mask = Image.new("L", (sc(340), sc(26)), 0)
    ImageDraw.Draw(mask).rounded_rectangle((sc(2), 0, sc(338), sc(40)), radius=sc(8), fill=255)
    sheen.putalpha(Image.composite(sheen.getchannel("A"), Image.new("L", sheen.size, 0), mask))
    img.alpha_composite(sheen, (0, sc(2)))

    # corner ornaments: small gold diamonds
    d = ImageDraw.Draw(img)
    for cx, cy in ((8, 8), (331, 8), (8, 221), (331, 221)):
        cx, cy = sc(cx), sc(cy)
        r = sc(2)
        d.polygon([(cx, cy - r - 1), (cx + r + 1, cy), (cx, cy + r + 1), (cx - r - 1, cy)], fill=GOLD)

    # ---- left panel ----
    rounded_gradient(img, 4, 4, 184, 120, 6, (17, 48, 42, 244), (9, 30, 26, 248), outline=EDGE, width=1)
    alpha_rr(img, 5, 5, 182, 118, 5, outline=(255, 255, 255, 20), width=1)
    # search field well
    rounded_gradient(img, 10, 8, 115, 14, 4, (6, 20, 17, 255), (10, 29, 24, 255), outline=EDGE_SOFT, width=1)
    alpha_rr(img, 11, 9, 113, 1, 0, fill=(0, 0, 0, 90))
    # trade grid wells (9x5)
    for row in range(5):
        for col in range(9):
            cx = 10 + col * 18
            cy = 28 + row * 18
            rounded_gradient(img, cx - 1, cy - 1, 18, 18, 3, (23, 58, 50, 255), (15, 40, 34, 255), outline=(36, 82, 70, 255), width=1)
            alpha_rr(img, cx, cy, 16, 1, 0, fill=(255, 255, 255, 22))
    # scrollbar track
    rounded_gradient(img, 175, 28, 6, 90, 3, (5, 17, 14, 255), (11, 31, 26, 255), outline=EDGE_SOFT, width=1)

    # ---- right panel ----
    rounded_gradient(img, 192, 4, 144, 120, 6, (21, 59, 50, 244), (11, 35, 30, 248), outline=EDGE, width=1)
    alpha_rr(img, 193, 5, 142, 118, 5, outline=(255, 255, 255, 20), width=1)
    # tiny gold corner ticks on the trade card
    d = ImageDraw.Draw(img)
    for ox, oy, sx, sy in ((196, 8, 1, 1), (332, 8, -1, 1), (196, 120, 1, -1), (332, 120, -1, -1)):
        d.line((sc(ox), sc(oy), sc(ox + 6 * sx), sc(oy)), fill=GOLD_DIM, width=1)
        d.line((sc(ox), sc(oy), sc(ox), sc(oy + 6 * sy)), fill=GOLD_DIM, width=1)
    # slot wells: pay 1, pay 2, result
    for sx, sy, accent in ((206, 30, EDGE), (232, 30, EDGE), (294, 30, GOLD_DIM)):
        rounded_gradient(img, sx - 1, sy - 1, 18, 18, 3, (6, 20, 17, 255), (12, 34, 28, 255), outline=accent, width=1)
        alpha_rr(img, sx, sy, 16, 1, 0, fill=(0, 0, 0, 80))
    # prompt / message bubble
    alpha_rr(img, 194, 68, 140, 25, 4, fill=(6, 20, 17, 200), outline=EDGE_SOFT, width=1)
    # experience bar well
    rounded(img, 213, 116, 102, 5, 2, fill=(5, 17, 14, 255), outline=EDGE_SOFT, width=1)

    # ---- inventory panel ----
    rounded_gradient(img, 81, 124, 178, 98, 6, (15, 43, 37, 244), (9, 29, 25, 248), outline=EDGE, width=1)
    alpha_rr(img, 82, 125, 176, 96, 5, outline=(255, 255, 255, 20), width=1)
    for row in range(3):
        for col in range(9):
            sx = 89 + col * 18
            sy = 140 + row * 18
            rounded_gradient(img, sx - 1, sy - 1, 18, 18, 3, (22, 55, 47, 255), (14, 38, 33, 255), outline=(35, 79, 68, 255), width=1)
    # hotbar separator + hotbar wells
    alpha_rr(img, 89, 196, 162, 1, 0, fill=(48, 96, 82, 180))
    for col in range(9):
        sx = 89 + col * 18
        sy = 198
        rounded_gradient(img, sx - 1, sy - 1, 18, 18, 3, (24, 59, 50, 255), (15, 41, 35, 255), outline=(38, 85, 73, 255), width=1)

    out = img.resize((340, 230), Image.LANCZOS)
    out.save(os.path.join(OUT, "vft_background.png"))


BUTTON_COLORS = {
    "confirm": ((54, 173, 113, 255), (26, 122, 82, 255), GOLD, (84, 214, 148, 255), (35, 151, 102, 255), (246, 216, 132, 255)),
    "batch": ((222, 168, 68, 255), (176, 116, 31, 255), (246, 216, 132, 255), (246, 190, 86, 255), (204, 141, 44, 255), (255, 235, 170, 255)),
    "cancel": ((52, 84, 76, 255), (34, 58, 52, 255), (112, 146, 134, 255), (66, 102, 93, 255), (42, 70, 63, 255), (150, 184, 171, 255)),
}


def draw_button(atlas, x, y, w, h, kind, state):
    top, bot, border, htop, hbot, hborder = BUTTON_COLORS[kind]
    if state == "hover":
        top, bot, border = htop, hbot, hborder
    elif state == "disabled":
        top, bot, border = (58, 76, 70, 255), (43, 57, 52, 255), (86, 106, 99, 255)
    # outer soft shadow
    rounded(atlas, x, y + 1, w, h, 4, fill=(0, 0, 0, 70))
    rounded_gradient(atlas, x, y, w, h, 4, top, bot, outline=border, width=1)
    if state != "disabled":
        # top gloss line + bottom shade
        ImageDraw.Draw(atlas).line((sc(x + 3), sc(y + 2), sc(x + w - 4), sc(y + 2)), fill=(255, 255, 255, 55), width=1)
        ImageDraw.Draw(atlas).line((sc(x + 3), sc(y + h - 3), sc(x + w - 4), sc(y + h - 3)), fill=(0, 0, 0, 50), width=1)
    if state == "hover":
        rounded(atlas, x - 1, y - 1, w + 2, h + 2, 5, outline=(255, 240, 190, 120), width=1)


def draw_chip(atlas, x, y, index, selected):
    bg_top, bg_bot, border, icon = {
        0: ((32, 78, 67, 255), (18, 48, 41, 255), (60, 116, 98, 255), (196, 226, 214, 255)),
        1: ((30, 96, 70, 255), (17, 62, 46, 255), (62, 144, 105, 255), (110, 232, 158, 255)),
        2: ((96, 78, 34, 255), (58, 45, 19, 255), (168, 136, 64, 255), (248, 210, 116, 255)),
        3: ((92, 44, 42, 255), (54, 24, 23, 255), (160, 78, 72, 255), (255, 136, 128, 255)),
    }[index]
    if selected:
        bg_top = tuple(min(255, c + 28) for c in bg_top[:3]) + (255,)
        bg_bot = tuple(min(255, c + 16) for c in bg_bot[:3]) + (255,)
        border = (255, 226, 150, 255)
    rounded_gradient(atlas, x, y, 10, 12, 3, bg_top, bg_bot, outline=border, width=1)
    d = ImageDraw.Draw(atlas)
    cx, cy = sc(x + 5), sc(y + 6)
    if index == 0:  # grid
        for dx in (-2, 1):
            for dy in (-2, 1):
                d.rectangle((cx + sc(dx), cy + sc(dy), cx + sc(dx + 1), cy + sc(dy + 1)), fill=icon)
    elif index == 1:  # check
        d.line([(sc(x + 2.5), cy), (sc(x + 4.5), cy + sc(2)), (sc(x + 7.5), cy - sc(2))], fill=icon, width=sc(1.2))
    elif index == 2:  # lock
        d.rounded_rectangle((cx - sc(2.5), cy - sc(1), cx + sc(2.5), cy + sc(3)), radius=sc(1), fill=icon)
        d.arc((cx - sc(2), cy - sc(4), cx + sc(2), cy + sc(1)), 180, 360, fill=icon, width=sc(1))
    else:  # cross
        d.line((cx - sc(2.5), cy - sc(2.5), cx + sc(2.5), cy + sc(2.5)), fill=icon, width=sc(1.4))
        d.line((cx + sc(2.5), cy - sc(2.5), cx - sc(2.5), cy + sc(2.5)), fill=icon, width=sc(1.4))


def draw_icon_gem(d, cx, cy, r, color=(84, 224, 152, 255), bright=(180, 255, 214, 255)):
    d.polygon([(sc(cx), sc(cy - r)), (sc(cx + r), sc(cy)), (sc(cx), sc(cy + r)), (sc(cx - r), sc(cy))], fill=color)
    d.polygon([(sc(cx), sc(cy - r)), (sc(cx + r * 0.45), sc(cy - r * 0.1)), (sc(cx), sc(cy + r * 0.15)), (sc(cx - r * 0.45), sc(cy - r * 0.1))], fill=bright)


def draw_widgets():
    W, H = sc(512), sc(128)
    a = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    # buttons: confirm row y=0, batch row y=0
    draw_button(a, 0, 0, 66, 18, "confirm", "normal")
    draw_button(a, 66, 0, 66, 18, "confirm", "hover")
    draw_button(a, 132, 0, 66, 18, "confirm", "disabled")
    draw_button(a, 198, 0, 66, 18, "batch", "normal")
    draw_button(a, 264, 0, 66, 18, "batch", "hover")
    draw_button(a, 330, 0, 66, 18, "batch", "disabled")
    # dialog buttons y=20
    draw_button(a, 0, 20, 84, 18, "confirm", "normal")
    draw_button(a, 84, 20, 84, 18, "confirm", "hover")
    draw_button(a, 168, 20, 84, 18, "confirm", "disabled")
    draw_button(a, 252, 20, 84, 18, "cancel", "normal")
    draw_button(a, 336, 20, 84, 18, "cancel", "hover")
    draw_button(a, 420, 20, 84, 18, "cancel", "disabled")
    # filter chips y=42 (normal 0..3 at x=0,12,24,36; selected at 48,60,72,84)
    for i in range(4):
        draw_chip(a, i * 12, 42, i, False)
        draw_chip(a, 48 + i * 12, 42, i, True)
    d = ImageDraw.Draw(a)
    # magnifier 7x7 at (96,42)
    d.ellipse((sc(97), sc(43), sc(101), sc(47)), outline=(220, 240, 232, 255), width=sc(1))
    d.line((sc(101), sc(47), sc(103), sc(49)), fill=(220, 240, 232, 255), width=sc(1))
    # clear x 7x7 at (106,42)
    d.line((sc(107), sc(43), sc(111), sc(47)), fill=(160, 190, 180, 255), width=sc(1))
    d.line((sc(111), sc(43), sc(107), sc(47)), fill=(160, 190, 180, 255), width=sc(1))
    # lock badge 8x8 at (116,42)
    d.rounded_rectangle((sc(117), sc(45), sc(122), sc(50)), radius=sc(1), fill=(246, 208, 112, 255), outline=(90, 66, 20, 255))
    d.arc((sc(117.5), sc(42.5), sc(121.5), sc(47.5)), 180, 360, fill=(246, 208, 112, 255), width=sc(1.3))
    d.point((sc(119.5), sc(47.5)), fill=(80, 58, 18, 255))
    # arrow 18x10 at (0,58)
    d.rounded_rectangle((sc(0), sc(62), sc(10), sc(63)), radius=0, fill=GOLD)
    d.polygon([(sc(9), sc(58)), (sc(17), sc(62.5)), (sc(9), sc(67))], fill=GOLD)
    d.line((sc(1), sc(62), sc(10), sc(62)), fill=(255, 240, 190, 160), width=1)
    # emerald gem 8x8 at (20,58)
    draw_icon_gem(d, 24, 62.5, 4)
    # reward star 8x8 at (32,58)
    cx, cy = 36, 62
    pts = [(cx, cy - 4), (cx + 1.2, cy - 1.2), (cx + 4, cy - 1), (cx + 1.8, cy + 0.8), (cx + 2.5, cy + 3.6), (cx, cy + 2), (cx - 2.5, cy + 3.6), (cx - 1.8, cy + 0.8), (cx - 4, cy - 1), (cx - 1.2, cy - 1.2)]
    d.polygon([(sc(px), sc(py)) for px, py in pts], fill=(250, 214, 122, 255))
    # dialog emblem 12x12 at (44,58)
    draw_icon_gem(d, 50, 64, 5, (64, 196, 134, 255), (190, 255, 220, 255))
    d.arc((sc(46), sc(56), sc(54), sc(64)), 180, 360, fill=GOLD, width=sc(1.2))
    # hover cell overlay 20x20 at (64,58): soft rounded highlight
    rounded(a, 64, 58, 20, 20, 5, fill=(120, 230, 180, 28), outline=(160, 245, 205, 150), width=1)
    # selected cell overlay 20x20 at (88,58)
    rounded(a, 88, 58, 20, 20, 5, outline=(255, 214, 110, 255), width=2)
    rounded(a, 90, 60, 16, 16, 3, outline=(255, 240, 190, 90), width=1)
    # keyboard cursor 20x20 at (112,58): teal/white dashed-like ring
    rounded(a, 112, 58, 20, 20, 5, outline=(140, 235, 255, 230), width=2)
    rounded(a, 114, 60, 16, 16, 3, outline=(220, 250, 255, 90), width=1)

    out = a.resize((512, 128), Image.LANCZOS)
    out.save(os.path.join(OUT, "vft_widgets.png"))


if __name__ == "__main__":
    draw_background()
    draw_widgets()
    print("Generated GUI art in", OUT)
