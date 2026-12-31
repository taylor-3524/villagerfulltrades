#!/usr/bin/env python3
"""Generate the Villager Full Trades 26.x GUI art (1.7.1 "Simple Emerald" theme).

Everything is drawn at native 1x resolution with integer bounds so grid lines and slot wells
line up exactly with the in-game item/slot coordinates (no resampling blur, no off-by-one offsets).

Outputs:
  assets/villagerfulltrades/textures/gui/vft_background.png  340x230
  assets/villagerfulltrades/textures/gui/vft_widgets.png     512x128
"""
import os
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(os.path.dirname(ROOT), "src", "main", "resources", "assets", "villagerfulltrades", "textures", "gui")
os.makedirs(OUT, exist_ok=True)

# Palette: warm paper + single emerald accent + muted gold for secondary/lock accents.
PAPER_TOP = (250, 248, 242, 255)
PAPER_BOTTOM = (240, 235, 224, 255)
BORDER = (201, 193, 178, 255)
DIVIDER = (219, 212, 198, 255)
SLOT_TOP = (233, 228, 217, 255)
SLOT_BOTTOM = (225, 219, 206, 255)
SLOT_BORDER = (206, 199, 185, 255)
WELL_TOP = (255, 253, 249, 255)
WELL_BOTTOM = (247, 243, 235, 255)
EMERALD = (46, 139, 110, 255)
EMERALD_DARK = (31, 111, 88, 255)
EMERALD_LIGHT = (74, 181, 145, 255)
GOLD = (201, 162, 74, 255)
GOLD_DARK = (156, 120, 42, 255)
TEXT_MUTED = (122, 118, 109, 255)
TEXT_RED = (184, 74, 62, 255)


def rr(base, x, y, w, h, r, fill=None, outline=None, width=1):
    ImageDraw.Draw(base).rounded_rectangle((x, y, x + w - 1, y + h - 1), radius=r, fill=fill, outline=outline, width=width)


def alpha_rr(base, x, y, w, h, r, fill=None, outline=None, width=1):
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).rounded_rectangle((x, y, x + w - 1, y + h - 1), radius=r, fill=fill, outline=outline, width=width)
    base.alpha_composite(layer)


def rr_grad(base, x, y, w, h, r, top, bottom, outline=None, width=1):
    grad = Image.new("RGBA", (w, h))
    px = grad.load()
    for yy in range(h):
        t = yy / max(1, h - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,)
        for xx in range(w):
            px[xx, yy] = c
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w - 1, h - 1), radius=r, fill=255)
    grad.putalpha(mask)
    base.alpha_composite(grad, (x, y))
    if outline:
        rr(base, x, y, w, h, r, outline=outline, width=width)


def draw_background():
    img = Image.new("RGBA", (340, 230), (0, 0, 0, 0))
    # soft window shadow
    alpha_rr(img, 1, 2, 338, 227, 7, fill=(0, 0, 0, 22))
    alpha_rr(img, 0, 1, 340, 228, 7, fill=(0, 0, 0, 30))
    # single flat paper window
    rr_grad(img, 0, 0, 340, 230, 6, PAPER_TOP, PAPER_BOTTOM, outline=BORDER, width=1)
    alpha_rr(img, 1, 1, 338, 1, 0, fill=(255, 255, 255, 170))
    d = ImageDraw.Draw(img)
    # tiny emerald corner studs
    for cx, cy in ((7, 7), (332, 7)):
        d.polygon([(cx, cy - 2), (cx + 2, cy), (cx, cy + 2), (cx - 2, cy)], fill=EMERALD)
    # section dividers (single thin lines, no nested panels)
    d.line((188, 12, 188, 120), fill=DIVIDER)
    d.line((8, 123, 331, 123), fill=DIVIDER)
    d.line((198, 44, 330, 44), fill=DIVIDER)

    # search well
    rr_grad(img, 10, 8, 115, 14, 3, WELL_TOP, WELL_BOTTOM, outline=SLOT_BORDER)
    # trade grid wells: exactly 18x18 at (cx-1, cy-1) matching item rendering at (cx, cy)
    for row in range(5):
        for col in range(9):
            cx = 10 + col * 18
            cy = 28 + row * 18
            rr_grad(img, cx - 1, cy - 1, 18, 18, 2, SLOT_TOP, SLOT_BOTTOM, outline=SLOT_BORDER)
            alpha_rr(img, cx, cy, 16, 1, 0, fill=(255, 255, 255, 110))
    # scrollbar track
    rr(img, 175, 28, 6, 90, 3, fill=(232, 227, 215, 255), outline=SLOT_BORDER)

    # trade slots: flat single wells directly on the window (SLOT_Y = 22 -> well at y=21..38)
    for sx, accent in ((206, SLOT_BORDER), (232, SLOT_BORDER), (294, GOLD)):
        rr_grad(img, sx - 1, 21, 18, 18, 2, SLOT_TOP, SLOT_BOTTOM, outline=accent)
        alpha_rr(img, sx, 22, 16, 1, 0, fill=(255, 255, 255, 110))
    # experience bar well (centered under progress text)
    rr(img, 213, 60, 102, 5, 2, fill=(229, 223, 210, 255), outline=SLOT_BORDER)

    # inventory wells directly on the window (no separate inventory panel)
    for row in range(3):
        for col in range(9):
            sx = 89 + col * 18
            sy = 140 + row * 18
            rr_grad(img, sx - 1, sy - 1, 18, 18, 2, SLOT_TOP, SLOT_BOTTOM, outline=SLOT_BORDER)
            alpha_rr(img, sx, sy, 16, 1, 0, fill=(255, 255, 255, 110))
    for col in range(9):
        sx = 89 + col * 18
        sy = 198
        rr_grad(img, sx - 1, sy - 1, 18, 18, 2, SLOT_TOP, SLOT_BOTTOM, outline=SLOT_BORDER)
        alpha_rr(img, sx, sy, 16, 1, 0, fill=(255, 255, 255, 110))

    img.save(os.path.join(OUT, "vft_background.png"))


def draw_button(atlas, x, y, w, h, kind, state):
    if state == "disabled":
        top, bottom, border = (214, 218, 213, 255), (201, 206, 201, 255), (186, 192, 187, 255)
        alpha_rr(atlas, x, y + 1, w, h, 4, fill=(0, 0, 0, 26))
        rr_grad(atlas, x, y, w, h, 4, top, bottom, outline=border)
        return
    if kind == "confirm":
        if state == "hover":
            top, bottom, border = (76, 184, 148, 255), (48, 151, 120, 255), EMERALD_DARK
        else:
            top, bottom, border = (60, 163, 128, 255), (39, 132, 104, 255), EMERALD_DARK
    elif kind == "batch":
        if state == "hover":
            top, bottom, border = (255, 252, 241, 255), (252, 243, 219, 255), (180, 140, 48, 255)
        else:
            top, bottom, border = (255, 250, 236, 255), (246, 236, 211, 255), GOLD
    else:  # cancel
        if state == "hover":
            top, bottom, border = (253, 251, 246, 255), (245, 241, 232, 255), (169, 160, 143, 255)
        else:
            top, bottom, border = (247, 244, 237, 255), (237, 233, 223, 255), BORDER
    alpha_rr(atlas, x, y + 1, w, h, 4, fill=(0, 0, 0, 28))
    rr_grad(atlas, x, y, w, h, 4, top, bottom, outline=border)
    if kind == "confirm":
        alpha_rr(atlas, x + 3, y + 2, w - 6, 1, 0, fill=(255, 255, 255, 60))
        alpha_rr(atlas, x + 3, y + h - 3, w - 6, 1, 0, fill=(0, 0, 0, 30))


def draw_chip(atlas, x, y, index, selected):
    if selected:
        bg_top, bg_bottom, border = (60, 163, 128, 255), (39, 132, 104, 255), EMERALD_DARK
        icon = (255, 255, 255, 255)
    else:
        bg_top, bg_bottom, border = (255, 253, 249, 255), (242, 238, 229, 255), SLOT_BORDER
        icon = {0: (104, 100, 92, 255), 1: EMERALD, 2: GOLD_DARK, 3: TEXT_RED}[index]
    rr_grad(atlas, x, y, 10, 12, 2, bg_top, bg_bottom, outline=border)
    d = ImageDraw.Draw(atlas)
    cx, cy = x + 5, y + 6
    if index == 0:  # all: 2x2 dots
        for dx in (-2, 1):
            for dy in (-2, 1):
                d.rectangle((cx + dx, cy + dy, cx + dx + 1, cy + dy + 1), fill=icon)
    elif index == 1:  # available: check
        d.line([(x + 2, cy), (x + 4, cy + 2), (x + 7, cy - 2)], fill=icon, width=1)
        d.point((x + 4, cy + 3), fill=icon)
    elif index == 2:  # locked: lock
        d.rounded_rectangle((cx - 2, cy, cx + 2, cy + 3), radius=1, fill=icon)
        d.arc((cx - 2, cy - 3, cx + 1, cy + 1), 180, 360, fill=icon, width=1)
    else:  # sold out: cross
        d.line((cx - 2, cy - 2, cx + 2, cy + 2), fill=icon, width=1)
        d.line((cx + 2, cy - 2, cx - 2, cy + 2), fill=icon, width=1)


def draw_gem(d, cx, cy, r, color=EMERALD, bright=(150, 232, 205, 255)):
    d.polygon([(cx, cy - r), (cx + r, cy), (cx, cy + r), (cx - r, cy)], fill=color)
    d.polygon([(cx, cy - r + 1), (cx + max(1, r // 2), cy), (cx, cy + 1), (cx - max(1, r // 2), cy)], fill=bright)


def draw_widgets():
    a = Image.new("RGBA", (512, 128), (0, 0, 0, 0))
    # 66x18 main buttons
    draw_button(a, 0, 0, 66, 18, "confirm", "normal")
    draw_button(a, 66, 0, 66, 18, "confirm", "hover")
    draw_button(a, 132, 0, 66, 18, "confirm", "disabled")
    draw_button(a, 198, 0, 66, 18, "batch", "normal")
    draw_button(a, 264, 0, 66, 18, "batch", "hover")
    draw_button(a, 330, 0, 66, 18, "batch", "disabled")
    # 84x18 dialog buttons
    draw_button(a, 0, 20, 84, 18, "confirm", "normal")
    draw_button(a, 84, 20, 84, 18, "confirm", "hover")
    draw_button(a, 168, 20, 84, 18, "confirm", "disabled")
    draw_button(a, 252, 20, 84, 18, "cancel", "normal")
    draw_button(a, 336, 20, 84, 18, "cancel", "hover")
    draw_button(a, 420, 20, 84, 18, "cancel", "disabled")
    # filter chips: 4 normal at x=0,12,24,36 and 4 selected at 48,60,72,84 (v=42, 10x12)
    for i in range(4):
        draw_chip(a, i * 12, 42, i, False)
        draw_chip(a, 48 + i * 12, 42, i, True)
    d = ImageDraw.Draw(a)
    # magnifier 7x7 at (96,42)
    d.ellipse((97, 43, 100, 46), outline=TEXT_MUTED, width=1)
    d.point((101, 47), fill=TEXT_MUTED)
    d.point((102, 48), fill=TEXT_MUTED)
    # clear cross 7x7 at (106,42)
    d.line((107, 43, 111, 47), fill=(138, 133, 123, 255), width=1)
    d.line((111, 43, 107, 47), fill=(138, 133, 123, 255), width=1)
    # lock badge 8x8 at (116,42)
    d.rounded_rectangle((117, 45, 122, 50), radius=1, fill=(214, 170, 78, 255), outline=GOLD_DARK)
    d.arc((117, 42, 122, 47), 180, 360, fill=GOLD_DARK, width=1)
    d.point((119, 47), fill=(255, 246, 220, 255))
    # arrow 18x10 at (0,58)
    d.line((1, 62, 10, 62), fill=EMERALD, width=1)
    d.polygon([(9, 59), (16, 62), (9, 65)], fill=EMERALD)
    d.line((2, 61, 9, 61), fill=EMERALD_LIGHT, width=1)
    # emerald gem 8x8 at (20,58)
    draw_gem(d, 24, 62, 4)
    # gold star 8x8 at (32,58)
    cx, cy = 36, 62
    d.polygon([(cx, cy - 4), (cx + 1, cy - 1), (cx + 4, cy - 1), (cx + 2, cy + 1), (cx + 3, cy + 4),
               (cx, cy + 2), (cx - 3, cy + 4), (cx - 2, cy + 1), (cx - 4, cy - 1), (cx - 1, cy - 1)], fill=(224, 176, 78, 255))
    # dialog emblem 12x12 at (44,58)
    draw_gem(d, 50, 64, 5)
    d.arc((45, 57, 55, 67), 200, 340, fill=GOLD, width=1)
    # cell overlay 20x20 at (64,58): hover (soft emerald outline + fill)
    alpha_rr(a, 64, 58, 20, 20, 4, fill=(46, 139, 110, 26), outline=(46, 139, 110, 160))
    # selected at (88,58): strong emerald 2px + inner white hairline
    alpha_rr(a, 88, 58, 20, 20, 4, fill=(46, 139, 110, 34), outline=EMERALD_DARK, width=2)
    alpha_rr(a, 90, 60, 16, 16, 2, outline=(255, 255, 255, 130))
    # keyboard cursor at (112,58): warm amber outline 2px, clearly different from selected
    alpha_rr(a, 112, 58, 20, 20, 4, fill=(217, 154, 43, 24), outline=(201, 138, 29, 255), width=2)
    alpha_rr(a, 114, 60, 16, 16, 2, outline=(255, 228, 163, 170))

    a.save(os.path.join(OUT, "vft_widgets.png"))


if __name__ == "__main__":
    draw_background()
    draw_widgets()
    print("Generated 1x GUI art in", OUT)
