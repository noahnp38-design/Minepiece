#!/usr/bin/env python3
"""Textures du Gear 5 (Gomu Gomu no Mi éveillé), générées de façon reproductible (graine fixe).

- textures/fx/gear5/energy.png : couche d'énergie blanche aux coordonnées d'une peau 64 x 64 (cheveux et vêtements
  blanchis, reflets bleutés et chauds, veines lumineuses sur les bras) ; la peau du joueur reste visible dessous.
- textures/fx/gear5/steam.png : voxel de vapeur (16 x 16).
- textures/gui/fruit/gomu_gear5_0..3.png : logos des techniques (Gigant, Kaminari, Dawn Gatling, Bajrang Gun), même style
  que les autres logos du Gomu (médaillon rond, contour doré).

Usage : python3 tools/textures/make_gear5_textures.py (depuis la racine du dépôt).
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "client", "resources", "assets", "minepiece", "textures")
WHITE = (255, 255, 255)
BLUE = (220, 235, 255)
WARM = (255, 245, 214)
GOLD = (231, 184, 71)
GOLD_DARK = (154, 106, 28)
HAKI = (16, 11, 24)
BORDER = (189, 21, 61)

rnd = random.Random(5150)


def energy():
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = img.load()

    def put(x, y, a, tone=None):
        if a <= 0:
            return
        if tone is None:
            r = rnd.random()
            tone = BLUE if r < 0.25 else WARM if r < 0.35 else WHITE
        px[x, y] = tone + (max(0, min(255, int(a))),)

    def rect(x0, y0, x1, y1, alpha, jitter=25):
        for y in range(y0, y1):
            for x in range(x0, x1):
                put(x, y, alpha + rnd.randint(-jitter, jitter))

    # tête : dessus blanc, cheveux sur les côtés et l'arrière (haut), ligne des cheveux devant
    rect(8, 0, 16, 8, 235, 15)                      # dessus
    for (x0, x1) in ((0, 8), (16, 24), (24, 32)):   # droite, gauche, arrière
        for y in range(8, 16):
            row = y - 8
            a = 225 if row < 4 else (200 - (row - 4) * 45 if x0 == 24 else 120 - (row - 4) * 40)
            for x in range(x0, x1):
                put(x, y, a + rnd.randint(-20, 20))
    for x in range(8, 16):                          # devant : mèches sur le front
        put(x, 8, 220)
        if x in (8, 9, 11, 13, 15):
            put(x, 9, 190)
        if x in (8, 15):
            put(x, 10, 150)
    # corps : gilet blanc ouvert (le torse se voit au milieu), ceinture claire
    for y in range(20, 32):
        for x in range(16, 40):
            front = 20 <= x < 28
            if front and 22 <= x < 26 and y < 29:
                a = 35
            elif y >= 29 and y < 31:
                a = 215
            else:
                a = 150
            put(x, y, a + rnd.randint(-25, 25), WARM if y in (29, 30) else None)
    rect(20, 16, 36, 20, 140)
    # bras : fine pellicule et veines lumineuses ; mains plus claires
    for (ax, ay) in ((40, 16), (32, 48)):
        for y in range(ay + 4, ay + 16):
            for x in range(ax, ax + 16):
                a = 70 if y < ay + 13 else 115
                put(x, y, a + rnd.randint(-15, 15))
        rect(ax + 4, ay, ax + 12, ay + 4, 80)
        for _ in range(6):
            x = rnd.randint(ax, ax + 15)
            y = rnd.randint(ay + 4, ay + 11)
            for k in range(rnd.randint(2, 4)):
                if ay + 4 <= y + k < ay + 16:
                    put(x, y + k, 175, WHITE)
    # jambes : pantalon blanc, pieds plus légers
    for (lx, ly) in ((0, 16), (16, 48)):
        for y in range(ly + 4, ly + 16):
            for x in range(lx, lx + 16):
                a = 175 if y < ly + 14 else 95
                put(x, y, a + rnd.randint(-20, 20))
        rect(lx + 4, ly, lx + 12, ly + 4, 160)
    # couches extérieures (chapeau, veste, manches, pantalon) : transparentes, pas de double couche
    out = os.path.join(ROOT, "fx", "gear5")
    os.makedirs(out, exist_ok=True)
    img.save(os.path.join(out, "energy.png"))


def steam():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5)) / 7.5
            if d > 0.94:
                c, a = BLUE, 150
            else:
                k = 1.0 - 0.25 * d * d
                tone = WHITE if rnd.random() > 0.2 else BLUE
                c = tuple(int(v * (0.92 + 0.08 * k)) for v in tone)
                a = int(235 - 40 * d)
            px[x, y] = c + (a,)
    img.save(os.path.join(ROOT, "fx", "gear5", "steam.png"))


def badge(draw_symbol, name):
    s = 256
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # médaillon : contour doré, fond blanc-bleuté en dégradé, halo chaud
    d.ellipse((4, 4, s - 5, s - 5), fill=GOLD_DARK + (255,))
    d.ellipse((14, 14, s - 15, s - 15), fill=GOLD + (255,))
    inner = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    di = ImageDraw.Draw(inner)
    for r in range(110, 0, -2):
        t = r / 110.0
        col = tuple(int(WHITE[i] * (1 - t) + BLUE[i] * t * 0.9 + 20 * t) for i in range(3))
        col = tuple(min(255, c) for c in col)
        di.ellipse((128 - r, 128 - r, 128 + r, 128 + r), fill=col + (255,))
    img.alpha_composite(inner)
    sym = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    draw_symbol(ImageDraw.Draw(sym))
    # ombre portée du symbole, puis le symbole
    shadow = sym.copy()
    sp = shadow.load()
    for y in range(s):
        for x in range(s):
            if sp[x, y][3] > 0:
                sp[x, y] = (40, 30, 60, int(sp[x, y][3] * 0.45))
    shadow = shadow.filter(ImageFilter.GaussianBlur(4))
    img.alpha_composite(shadow, (5, 6))
    img.alpha_composite(sym)
    img = img.resize((64, 64), Image.LANCZOS)
    img.save(os.path.join(ROOT, "gui", "fruit", name))


def fist(d, cx, cy, size, fill=WHITE, outline=HAKI):
    w = size
    d.rounded_rectangle((cx - w, cy - w * 0.75, cx + w, cy + w * 0.75), radius=int(w * 0.35), fill=fill + (255,), outline=outline + (255,), width=6)
    for k in range(3):
        x = cx - w + (k + 1) * (2 * w) / 4
        d.line((x, cy - w * 0.75, x, cy - w * 0.05), fill=outline + (255,), width=5)
    d.rounded_rectangle((cx - w * 1.05, cy + w * 0.05, cx - w * 0.35, cy + w * 0.55), radius=10, fill=fill + (255,), outline=outline + (255,), width=5)


def gigant(d):
    # poing géant levé, flèches vers le haut
    d.rectangle((110, 150, 146, 222), fill=WHITE + (255,), outline=HAKI + (255,), width=6)
    fist(d, 128, 112, 52)
    for x in (58, 198):
        d.polygon([(x, 70), (x - 22, 104), (x + 22, 104)], fill=GOLD + (255,), outline=GOLD_DARK + (255,))
        d.rectangle((x - 8, 104, x + 8, 150), fill=GOLD + (255,), outline=GOLD_DARK + (255,))


def kaminari(d):
    bolt = [(150, 30), (88, 132), (126, 132), (96, 228), (176, 108), (136, 108), (170, 30)]
    d.polygon(bolt, fill=WHITE + (255,), outline=(111, 134, 184, 255))
    d.line(bolt + [bolt[0]], fill=(111, 134, 184, 255), width=7)
    for (x, y) in ((62, 70), (196, 160), (70, 190)):
        d.line((x - 14, y, x + 14, y), fill=BLUE + (255,), width=6)
        d.line((x, y - 14, x, y + 14), fill=BLUE + (255,), width=6)


def gatling(d):
    for (x, y, sz) in ((84, 92, 30), (170, 84, 30), (128, 136, 36), (78, 176, 28), (180, 172, 28)):
        fist(d, x, y, sz)
    for k in range(5):
        y = 60 + k * 34
        d.line((24, y, 48, y + 6), fill=(111, 134, 184, 255), width=5)


def bajrang(d):
    # bras géant et poing énorme qui sort du cadre, vapeur
    d.polygon([(20, 236), (60, 196), (110, 230), (70, 250)], fill=WHITE + (255,), outline=HAKI + (255,))
    fist(d, 140, 118, 78)
    for (x, y, r) in ((60, 70, 18), (40, 110, 12), (210, 210, 16)):
        d.ellipse((x - r, y - r, x + r, y + r), fill=BLUE + (230,))


def glow():
    """Lueur ronde et douce (rendu additif) : couleur et opacité décroissent du centre vers le bord, nulles au bord."""
    n = 32
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    px = img.load()
    c = (n - 1) / 2.0
    for y in range(n):
        for x in range(n):
            d = ((x - c) ** 2 + (y - c) ** 2) ** 0.5 / (n / 2.0)
            k = max(0.0, 1.0 - d)
            k = k * k * (3.0 - 2.0 * k)
            v = int(round(255 * k))
            px[x, y] = (v, v, v, v)
    img.save(os.path.join(ROOT, "fx", "gear5", "glow.png"))


if __name__ == "__main__":
    energy()
    steam()
    glow()
    for i, f in enumerate((gigant, kaminari, gatling, bajrang)):
        badge(f, "gomu_gear5_%d.png" % i)
    print("textures du Gear 5 écrites")
