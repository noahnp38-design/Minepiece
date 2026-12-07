"""Forge à sabre (bloc minepiece:forge_de_sabre) : enclume de forgeron sur un billot cerclé de fer, marteau et katana posés
sur la table. Fabriqué dans Blender avec tools/blender/mcmodel.py (cubes en unités Minecraft, texture peinte pixel par pixel).

Lancer :  blender -b --factory-startup --python tools/blender/make_forge_block.py
Produit :
  assets/minepiece/models/block/forge_de_sabre.json     modèle du bloc (enclume le long de x, comme avant : FACING nord)
  assets/minepiece/textures/block/forge_de_sabre.png    sa texture
  tools/blender/out/forge_block/apercu_*.png            rendus de contrôle (Blender)
"""
import json
import math
import os
import sys

import bpy
from mathutils import Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcmodel as mc  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
JSON = os.path.join(ASSETS, "models", "block", "forge_de_sabre.json")
TEX = os.path.join(ASSETS, "textures", "block", "forge_de_sabre.png")
OUT = os.path.join(HERE, "out", "forge_block")
os.makedirs(os.path.dirname(TEX), exist_ok=True)
os.makedirs(OUT, exist_ok=True)


# --------------------------------------------------------------------------- couleurs et bruit

def h2c(c):
    return (c >> 16 & 255, c >> 8 & 255, c & 255)


def c2h(r, g, b):
    cl = lambda v: max(0, min(255, int(round(v))))
    return cl(r) << 16 | cl(g) << 8 | cl(b)


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    ra, ga, ba = h2c(a)
    rb, gb, bb = h2c(b)
    return c2h(ra + (rb - ra) * t, ga + (gb - ga) * t, ba + (bb - ba) * t)


def mul(c, f):
    r, g, b = h2c(c)
    return c2h(r * f, g * f, b * f)


def hsh(x, y, s=0):
    n = (x * 374761393 + y * 668265263 + s * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0x7FFFFFFF) / 0x7FFFFFFF


def noise(x, y, s=0):
    xi, yi = math.floor(x), math.floor(y)
    fx, fy = x - xi, y - yi
    fx, fy = fx * fx * (3 - 2 * fx), fy * fy * (3 - 2 * fy)
    a, b = hsh(xi, yi, s), hsh(xi + 1, yi, s)
    c, d = hsh(xi, yi + 1, s), hsh(xi + 1, yi + 1, s)
    return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy


def fbm(x, y, s=0):
    return 0.55 * noise(x, y, s) + 0.3 * noise(x * 2.3, y * 2.3, s + 1) + 0.15 * noise(x * 5.1, y * 5.1, s + 2)


def uv_of(f, wp):
    """Coordonnées 2D d'un point sur une face (en unités), pour le bruit."""
    x, y, z = wp
    if f in ("up", "down"):
        return x, z
    if f in ("north", "south"):
        return x, y
    return z, y


def edge(lp, el_size, f):
    """Distance au bord de la face (unités)."""
    (ua, _), (va, _), _ = mc.FACE_AXES[f]
    u, v = lp[ua], lp[va]
    return min(u, el_size[ua] - u, v, el_size[va] - v)


# --------------------------------------------------------------------------- peintures

def iron(polished_top=False, seed=0):
    """Fonte noire bleutée, grain, arêtes éclaircies ; dessus poli (rayures) pour la table."""
    def p(f, lp, wp, i, j, w, h, el=None):
        u, v = uv_of(f, wp)
        n = fbm(u * 1.3, v * 1.3, 11 + seed)
        c = mix(0x24262C, 0x3E424B, n)
        if f == "up" and polished_top:
            c = mix(0x5E646E, 0x949AA4, fbm(u * 0.8, v * 3.0, 21))
            # rayures du travail au marteau
            s = (u * 0.9 + v * 2.7) % 1.7
            if s < 0.05:
                c = mul(c, 0.82)
            if hsh(int(u * 6), int(v * 6), 22) > 0.97:
                c = mul(c, 0.7)
        elif f == "down":
            c = mul(c, 0.7)
        if p.el is not None and f != "down":
            e = edge(lp, p.el.size, f)
            if e < 0.22:
                c = mix(c, 0x8C929C if f != "up" else 0xD6DBE0, 0.55 * (1 - e / 0.22))
        # rouille légère dans les creux
        if f != "up" and fbm(u * 0.7 + 3, v * 0.7, 31) > 0.72:
            c = mix(c, 0x5A3A26, 0.35)
        return c
    p.el = None
    return p


def bark(f, lp, wp, *a):
    x, y, z = wp
    if f == "up":
        r = math.hypot(x - 8, z - 8)
        ring = 0.5 + 0.5 * math.sin(r * 3.4 + 0.6 * noise(x * 0.8, z * 0.8, 5))
        c = mix(0xA0764A, 0xC9A06A, ring)
        if r > 5.3:
            c = mix(0x4E3520, 0x6A4A2C, fbm(x, z, 6))   # écorce vue de dessus
        elif r > 5.0:
            c = 0x7A5432
        # fentes de séchage
        ang = math.atan2(z - 8, x - 8)
        if r > 1.2 and r < 5.0 and abs(((ang * 3 / math.pi) % 2) - 1) < 0.025 * (5 - r):
            c = mul(c, 0.55)
        # entailles de lame
        if abs((x - 4.2) - (z - 11.5) * 0.4) < 0.12 and 9 < z < 12.5:
            c = mul(c, 0.6)
        return c
    if f == "down":
        return 0x3A2818
    u = x + z
    furrow = noise(u * 1.6, y * 0.35, 7)
    c = mix(0x3E2A18, 0x6E4C2E, furrow)
    if furrow < 0.3:
        c = mul(c, 0.7)
    c = mix(c, 0x55402A, 0.3 * noise(u * 5, y * 5, 8))
    return c


def band(f, lp, wp, *a):
    x, y, z = wp
    u = x + z
    c = mix(0x2A2C30, 0x4A4E56, noise(u * 2, y * 2, 41))
    yy = y % 2.8
    if abs(yy - 1.0) < 0.12 or abs(yy - 1.75) < 0.12:
        c = mix(c, 0x80868F, 0.5)
    # rivets
    if abs((u % 3.0) - 1.5) < 0.22 and abs(yy - 1.4) < 0.22:
        c = 0x9AA0A8
    if fbm(u * 0.9, y * 0.9, 42) > 0.68:
        c = mix(c, 0x6A3E22, 0.45)
    return c


def steel(f, lp, wp, *a):
    x, y, z = wp
    c = mix(0x8A9099, 0xC2C8CF, noise(x * 1.5, (y + z) * 1.5, 51))
    if f in ("north", "south") and abs(lp[0] - 0.0) < 0.18:
        c = mix(c, 0xE6EAEE, 0.6)
    return c


def hammer_face(f, lp, wp, *a):
    c = steel(f, lp, wp, *a)
    if f in ("east", "west"):   # faces de frappe : polies
        c = mix(c, 0xE0E4E8, 0.4)
    if f == "up" and 7.05 < wp[0] < 7.65:
        c = 0x2A2620   # œil du manche
    return c


def handle_wood(f, lp, wp, *a):
    x, y, z = wp
    c = mix(0x8A5A30, 0xB98552, noise(z * 0.6, (x + y) * 6, 61))
    if 14.4 < z < 15.9:   # cuir enroulé au bout du manche
        c = mix(0x3A2416, 0x5A3A24, ((z * 3.3) % 1.0))
    return c


def blade(f, lp, wp, *a):
    x, y, z = wp
    if f != "up":
        return 0xC8CDD3 if f in ("south", "east") else 0x5A6068
    # largeur le long de z : dos (z petit) foncé, hamon ondulé côté tranchant (z grand)
    zr = (z - 5.0) / 0.9
    ham = 0.62 + 0.08 * math.sin(x * 2.4) + 0.04 * math.sin(x * 6.1 + 1)
    c = mix(0x6E747D, 0x9CA2AA, zr)
    if zr > ham:
        c = mix(0xD8DCE1, 0xF4F6F8, (zr - ham) / (1 - ham + 1e-6))
    if abs(zr - 0.36) < 0.05:
        c = 0xE0E4E8   # arête
    if zr > 0.95:
        c = 0xFFFFFF
    return c


def gold(f, lp, wp, *a):
    x, y, z = wp
    c = mix(0xB0852E, 0xE8C060, noise(y * 2 + x, z * 2, 71))
    e = edge(lp, gold.el.size, f) if gold.el is not None else 1
    if e < 0.12:
        c = mix(c, 0x5E3D10, 0.7)
    return c
gold.el = None


def tsuka(f, lp, wp, *a):
    x, y, z = wp
    if f == "up":
        cx = (math.floor((x - 11.7) / 0.9) + 0.5) * 0.9 + 11.7
        q = abs(x - cx) / 0.4 + abs(z - 5.45) / 0.36
        if q < 1:
            return mix(0xB81E28, 0xE05058, 1 - q)
    s = ((x + z) / 0.35) % 1.0
    return mix(0x121214, 0x3A3A40, math.sin(math.pi * s) ** 2)


# --------------------------------------------------------------------------- éléments

def E(frm, to, paint, name, faces=mc.FACE_NAMES, angle_z=0.0, origin=None):
    el = mc.Element(frm, to, paint, angle_z=angle_z, origin=origin, faces=faces, name=name)
    return el


def with_el(paint_factory):
    """Peinture qui connaît son élément (pour éclaircir les arêtes)."""
    def make(frm, to, name, faces=mc.FACE_NAMES, angle_z=0.0):
        p = paint_factory()
        el = E(frm, to, None, name, faces, angle_z)

        def bound(f, lp, wp, i, j, w, h):
            p.el = el
            return p(f, lp, wp, i, j, w, h)
        el.paint = bound
        return el
    return make


iron_el = with_el(lambda: iron())
top_el = with_el(lambda: iron(polished_top=True, seed=3))

SIDES = ("north", "south", "east", "west")
els = []
# billot : trois pavés (octogone grossier), hauteurs un peu différentes pour éviter le scintillement des dessus
els.append(E((2, 0, 3), (14, 5.5, 13), bark, "billot"))
els.append(E((3, 0, 2), (13, 5.45, 14), bark, "billot (côtés)"))
els.append(E((2.45, 0, 2.45), (13.55, 5.4, 13.55), bark, "billot (pans)", faces=SIDES))
# cerclages de fer
for y0 in (0.9, 3.7):
    els.append(E((1.85, y0, 2.85), (14.15, y0 + 0.8, 13.15), band, f"cerclage {y0}", faces=SIDES))
    els.append(E((2.85, y0, 1.85), (13.15, y0 + 0.8, 14.15), band, f"cerclage {y0} (côtés)", faces=SIDES))
# enclume : semelle, pied évasé, taille, épaulement, table, bigorne en trois étages
els.append(iron_el((3.2, 5.5, 4.0), (13.8, 6.4, 12.0), "semelle"))
els.append(iron_el((3.9, 6.4, 4.6), (13.1, 7.4, 11.4), "pied"))
els.append(iron_el((5.2, 7.4, 5.6), (11.8, 9.9, 10.4), "taille"))
els.append(iron_el((4.4, 9.9, 5.0), (12.6, 11.0, 11.0), "épaulement"))
top = top_el((4.0, 11.0, 4.5), (15.6, 13.5, 11.5), "table")
p_top = top.paint


def table_paint(f, lp, wp, i, j, w, h):
    c = p_top(f, lp, wp, i, j, w, h)
    if f == "up":
        x, _, z = wp
        if 13.4 < x < 14.4 and 7.45 < z < 8.55:
            return 0x08090B   # trou carré
        if math.hypot(x - 12.3, z - 8.0) < 0.36:
            return 0x08090B   # trou rond
    return c


top.paint = table_paint
els.append(top)
els.append(top_el((2.2, 11.5, 5.3), (4.0, 13.4, 10.7), "bigorne 1"))
els.append(top_el((1.0, 12.0, 6.15), (2.2, 13.3, 9.85), "bigorne 2"))
els.append(top_el((0.1, 12.45, 6.95), (1.0, 13.15, 9.05), "bigorne 3"))
# dessous de la bigorne : pente (pavé tourné autour de z)
els.append(iron_el((1.6, 11.0, 5.7), (4.6, 11.9, 10.3), "bigorne (dessous)", angle_z=22.5))
# marteau couché à l'avant de la table, manche qui dépasse
els.append(E((5.8, 13.5, 9.35), (9.0, 14.95, 10.85), hammer_face, "tête du marteau"))
els.append(E((7.0, 13.8, 10.85), (7.7, 14.5, 15.9), handle_wood, "manche du marteau"))
# katana couché à l'arrière
els.append(E((1.2, 13.5, 5.0), (10.6, 13.75, 5.9), blade, "lame"))
els.append(E((0.3, 13.5, 5.0), (1.2, 13.72, 5.6), blade, "pointe"))
for frm, to, nm in (((10.6, 13.5, 4.95), (11.2, 13.85, 5.95), "habaki"),
                    ((11.2, 13.5, 4.2), (11.6, 14.9, 6.7), "tsuba"),
                    ((15.2, 13.52, 4.9), (15.65, 14.3, 6.0), "kashira")):
    el = E(frm, to, None, nm)

    def gp(f, lp, wp, i, j, w, h, el=el):
        gold.el = el
        return gold(f, lp, wp, i, j, w, h)
    el.paint = gp
    els.append(el)
els.append(E((11.6, 13.55, 4.95), (15.2, 14.25, 5.95), tsuka, "tsuka"))

# --------------------------------------------------------------------------- export

mc.paint_and_export(els, 512, 6, TEX, JSON, "minepiece:block/forge_de_sabre")
with open(JSON, encoding="utf-8") as fh:
    txt = fh.read()
txt = txt.replace("{\n", '{\n  "parent": "minecraft:block/block",\n', 1)
with open(JSON, "w", encoding="utf-8") as fh:
    fh.write(txt)
json.loads(txt)
print("modèle :", JSON, "(", len(els), "cubes )")

# --------------------------------------------------------------------------- aperçus

for o in list(bpy.data.objects):
    bpy.data.objects.remove(o, do_unlink=True)
obj, _ = mc.import_json(JSON, TEX, "forge")
sc = bpy.context.scene
sc.render.engine = "BLENDER_EEVEE" if "BLENDER_EEVEE" in [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items] else "BLENDER_WORKBENCH"
sc.render.resolution_x = sc.render.resolution_y = 640
sc.render.film_transparent = False
world = bpy.data.worlds.new("w")
world.use_nodes = True
world.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.7, 0.9, 1)
world.node_tree.nodes["Background"].inputs[1].default_value = 0.8
sc.world = world
sun = bpy.data.lights.new("sun", "SUN")
sun.energy = 3.5
so = bpy.data.objects.new("sun", sun)
so.rotation_euler = (math.radians(50), math.radians(10), math.radians(35))
sc.collection.objects.link(so)
cam = bpy.data.cameras.new("cam")
cam.lens = 50
co = bpy.data.objects.new("cam", cam)
sc.collection.objects.link(co)
sc.camera = co
center = Vector((0.5, -0.5, 0.45))   # blender : x = mc x, y = -mc z, z = mc y
for name, d in (("trois_quarts", Vector((1.6, -2.2, 1.6))), ("face", Vector((0.0, -2.8, 0.9))), ("dessus", Vector((0.4, -0.9, 2.6))),
                ("dos", Vector((-1.4, 2.2, 1.4)))):
    co.location = center + d
    co.rotation_euler = (center - co.location).to_track_quat("-Z", "Y").to_euler()
    sc.render.filepath = os.path.join(OUT, f"apercu_{name}.png")
    bpy.ops.render.render(write_still=True)
print("aperçus :", OUT)
