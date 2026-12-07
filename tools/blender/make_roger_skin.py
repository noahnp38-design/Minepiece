"""Gol D. Roger « vrai skin Minecraft » : un skin joueur 64 x 64 (modèle Steve, bras de 4 pixels, deux couches) et son
long manteau porté en cape à la façon d'une cape Minecraft (10 x 16 x 1), dessinés pixel par pixel puis montés dans
Blender pour les aperçus. Aucun bloc 3D ajouté : la seule épaisseur vient de la seconde couche du skin (+0,5 / +0,25).

D'après les images officielles (One Piece Wiki) : Gol_D._Roger_Anime_Infobox.png (chapeau rouge au Jolly Roger à
moustache, bandeau doré, plumes blanches et mauves, cheveux noirs, grosse moustache relevée, grand sourire, chemise rose,
jabot blanc, manteau rouge galonné d'or, épaulettes dorées à franges, haut col doré, pantalon moutarde, chaîne de perles)
et Gol_D_Roger_Anime_Concept_Art.png (manteau long jusqu'aux mollets, brandebourgs dorés, bottes brunes).

Lancer :  blender -b --factory-startup --python tools/blender/make_roger_skin.py
Produit :
  src/client/resources/assets/minepiece/textures/entity/roger_skin.png       skin 64 x 64 (utilisable tel quel comme skin
                                                                             de joueur, bras larges « Steve »)
  src/client/resources/assets/minepiece/textures/entity/roger_skin_cape.png  cape 64 x 32
  tools/blender/out/roger_skin_*.png (aperçus, planche, skin agrandi), roger_skin.png (le skin seul) et roger_skin.blend
En jeu : SkinMesh.create() (géométrie exacte d'un skin joueur) + la cape, rendus par RogerSkinRenderer.
"""
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out")
os.makedirs(OUT, exist_ok=True)
TEX_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures", "entity")
SKIN_PATH = os.path.join(TEX_DIR, "roger_skin.png")
CAPE_PATH = os.path.join(TEX_DIR, "roger_skin_cape.png")

# --------------------------------------------------------------------------- palette (un caractère = une couleur)

PAL = {
    ".": None,
    # cheveux, sourcils, moustache
    "H": 0x231F26, "h": 0x3A3440, "K": 0x110F14, "M": 0x151318, "m": 0x2F2B35,
    # peau
    "S": 0xD39B6C, "s": 0xB07C50, "z": 0x8C5E3A, "L": 0xE8B588,
    # yeux, dents, bouche
    "E": 0xF2F2F2, "O": 0x3B2414, "T": 0xF7F4EC, "x": 0x6A1E22,
    # rouge du chapeau et du manteau
    "R": 0xB5202B, "r": 0x8C1721, "q": 0x630F18, "Q": 0xD63B43,
    # or (bandeau, galons, épaulettes, col)
    "G": 0xEDBE3A, "g": 0xB8861F, "J": 0xFFE58C, "n": 0x7E5810,
    # blanc du jabot, perles
    "W": 0xF6F6F1, "w": 0xD8D8D2, "v": 0xB4B4AE, "e": 0xF3EFE3,
    # rose de la chemise
    "P": 0xF2A3B5, "p": 0xD8869C, "o": 0xB96880, "I": 0xFBC6D2,
    # ceinture jaune, pantalon moutarde
    "F": 0xF0D468, "f": 0xC9AA42,
    "Y": 0xD9A43C, "u": 0xB3832A, "U": 0x8A621B, "A": 0xF0C25E,
    # bottes
    "B": 0x6E4529, "k": 0x50301A, "j": 0x34200F, "N": 0x8E5C37,
    # plumes mauves
    "l": 0xB9A0DC, "i": 0x8E76B8,
}


def rgba(ch):
    h = PAL[ch]
    if h is None:
        return (0.0, 0.0, 0.0, 0.0)
    return ((h >> 16 & 255) / 255.0, (h >> 8 & 255) / 255.0, (h & 255) / 255.0, 1.0)


# --------------------------------------------------------------------------- dessins, face par face
# Conventions (celles des skins Minecraft, vues de l'extérieur) :
#   front : comme on le regarde de face (à gauche = droite du perso) ; back : vu de dos (à gauche = gauche du perso) ;
#   right (côté droit du perso) : à gauche = arrière, à droite = avant ; left : à gauche = avant, à droite = arrière ;
#   top / bottom : lignes de l'arrière (haut) vers l'avant (bas), colonnes de la droite du perso vers sa gauche.


def blank(w, h):
    return ["." * w for _ in range(h)]


def mirror(faces):
    """Le même membre de l'autre côté : droite <-> gauche, chaque ligne retournée."""
    out = {}
    for k, rows in faces.items():
        src = {"right": "left", "left": "right"}.get(k, k)
        out[k] = [r[::-1] for r in faces[src]]
    return out


def patch(rows, *edits):
    """edits : (ligne, colonne, caractère)."""
    rows = [list(r) for r in rows]
    for j, i, ch in edits:
        rows[j][i] = ch
    return ["".join(r) for r in rows]


# ---- tête (8 x 8 x 8)
HEAD = {
    "top": [
        "HHhHHHHH",
        "HHHHHhHH",
        "HhHHHHHH",
        "HHHHhHHH",
        "HHHHHHhH",
        "HhHHHHHH",
        "HHHhHHHH",
        "HHHHHHHH",
    ],
    "bottom": [
        "HHHHHHHH",
        "HHHHHHHH",
        "HHHHHHHH",
        "HHzzzzHH",
        "HzsSSszH",
        "HzSSSSzH",
        "zsSSSSsz",
        "zzzzzzzz",
    ],
    "front": [
        "HHHHHHHH",
        "HhHHHHhH",
        "HHHHHHHH",   # (sous le bandeau du chapeau)
        "HKKSSKKH",   # sourcils épais
        "HEOSSOEH",   # yeux
        "sSSLsSSs",   # joues, nez
        "MMMmmMMM",   # grosse moustache
        "HxTTTTxH",   # grand sourire
    ],
    "right": [
        "HHHHHHHH",
        "HHhHHHHH",
        "HHHHHHHH",
        "HHHHHHHH",
        "HhHHHHHH",
        "HHHHHsSs",
        "HHHHHHMM",
        "KHHHHHHH",
    ],
    "back": [
        "HHHHHHHH",
        "HHhHHHhH",
        "HHHHhHHH",
        "HhHHHHHH",
        "HHHHHhHH",
        "HHhHHHHH",
        "HHHHHHhH",
        "KHKHHKHK",
    ],
}
HEAD["left"] = [r[::-1] for r in HEAD["right"]]

# ---- seconde couche de la tête : le chapeau, les pointes de la moustache, le haut col doré derrière la nuque
HAT = {
    "top": [
        "rrrrrrrr",
        "rRRRRRRr",
        "rRQRRRRl",
        "rRRQRRlW",
        "rRRRRRWl",
        "rRRRQRRr",
        "rRRRRRRr",
        "rrrrrrrr",
    ],
    "bottom": blank(8, 8),
    "front": [
        "wRWWWWRw",   # Jolly Roger : haut du crâne, bouts des tibias aux coins
        "RwKWWKwR",   # orbites, tibias en croix
        "gGGJJGGg",   # bandeau doré
        "........",
        "........",
        "M......M",   # pointes relevées de la moustache
        "........",
        "........",
    ],
    "right": [
        "RRRRRRRR",   # bord relevé : ombre en creux
        "rQRRRRQr",
        "gGGGGGGg",
        "........",
        "........",
        "........",
        "GG......",   # haut col doré derrière la nuque
        "Gg......",
    ],
    "left": [
        "RRRWlWlR",   # panache de plumes blanches et mauves
        "rQRlWlQr",
        "gGGGGGGg",
        "........",
        "........",
        "........",
        "......GG",
        "......gG",
    ],
    "back": [
        "RRRRRRRR",
        "rRRQRRRr",
        "gGGGGGGg",
        "........",
        "........",
        "........",
        "gGGJGGGg",
        "GGgGGgGG",
    ],
}

# ---- corps (8 x 12 x 4) : chemise rose, jabot, ceinture, haut du pantalon
BODY = {
    "top": [
        "PPPPPPPP",
        "PPPPPPPP",
        "PPpWWpPP",
        "PPWWWWPP",
    ],
    "bottom": [
        "YYYYYYYY",
        "YuYYYYuY",
        "YYYuYYYY",
        "YYYYYYYY",
    ],
    "front": [
        "PPWWWWPP",   # jabot blanc qui s'affine
        "PPWwWWPP",
        "PpWWwWpP",
        "PPwWWwPP",
        "PPPWWPPP",
        "PpPwvPpP",
        "PPPPPPPP",
        "PPPpPPPP",
        "PpPPPPpP",
        "PoPPPPoP",
        "FFfFFfFF",   # ceinture
        "YYYYYYeY",   # perles
    ],
    "right": [
        "PPPP",
        "PPPP",
        "PpPP",
        "PPPP",
        "PPpP",
        "PPPP",
        "pPPP",
        "PPPP",
        "PPoP",
        "PoPP",
        "FFFF",
        "YYYY",
    ],
    "back": [
        "PPPPPPPP",
        "PPpPPpPP",
        "PPPPPPPP",
        "PpPPPPpP",
        "PPPPPPPP",
        "PPPpPPPP",
        "PpPPPPpP",
        "PPPPPPPP",
        "PPoPPoPP",
        "PoPPPPoP",
        "FFFFFFFF",
        "YYYYYYYY",
    ],
}
BODY["left"] = [r[::-1] for r in BODY["right"]]

# ---- seconde couche du corps : le manteau ouvert (galons dorés, brandebourgs), col doré sur les épaules
JACKET = {
    "top": [
        "gGGGGGGg",
        "RRR..RRR",
        "RRQ..QRR",
        "RG....GR",
    ],
    "bottom": [
        "qqqqqqqq",
        "r......r",
        "r......r",
        "rg....gr",
    ],
    "front": [
        "GG....GG",
        "RG....GR",
        "gG....Gg",
        "RG....GR",
        "RJ....JR",
        "gG....Gg",
        "RG....GR",
        "RG....GR",
        "gG....Gg",
        "RG....GR",
        "RJ....JR",
        "rG....Gr",
    ],
    "right": [
        "RRRR",
        "RQRR",
        "RRRR",
        "rRRR",
        "RRQR",
        "RRRR",
        "rRRR",
        "RRRR",
        "RRrR",
        "rRRR",
        "RRRR",
        "qqqq",
    ],
    "back": [
        "GGGGGGGG",
        "RRRrrRRR",
        "RQRrrRQR",
        "RRRrrRRR",
        "RRRrrRRR",
        "RRQrrRRR",
        "RRRrrRRR",
        "RRRrrRQR",
        "RRRrrRRR",
        "RQRrrRRR",
        "RRRrrRRR",
        "qqqqqqqq",
    ],
}
JACKET["left"] = [r[::-1] for r in JACKET["right"]]

# ---- bras droit (4 x 12 x 4) : manche rose, volant blanc, main
R_ARM = {
    "top": ["PPPP", "PIPP", "PPPP", "PPpP"],
    "bottom": ["SSSS", "SssS", "SssS", "ssss"],
    "right": [
        "PPPP",
        "PIPP",
        "PPPP",
        "PPPP",
        "pPPP",
        "PPPP",
        "PPpP",
        "PPPP",
        "oPPo",
        "WwWw",
        "SSSS",
        "sSSs",
    ],
    "front": [
        "PPPP",
        "PPIP",
        "PPPP",
        "PPPP",
        "PPPp",
        "PPPP",
        "PpPP",
        "PPPP",
        "oPPo",
        "wWwW",
        "SLSS",
        "SSSs",
    ],
    "left": [
        "PPPP",
        "PPpP",
        "PPPP",
        "PPPP",
        "PPPp",
        "PPPP",
        "PPPP",
        "PpPP",
        "PoPo",
        "WwWw",
        "SSss",
        "sSss",
    ],
    "back": [
        "PPPP",
        "PpPP",
        "PPPP",
        "PPPP",
        "PPPP",
        "pPPP",
        "PPPP",
        "PPpP",
        "oPPo",
        "wWwW",
        "SSSs",
        "ssss",
    ],
}

# ---- seconde couche du bras droit : épaulette dorée à franges, manteau qui retombe sur l'extérieur du bras
R_SLEEVE = {
    "top": ["gGGg", "GJJG", "GJGG", "gGGg"],
    "bottom": blank(4, 4),
    "right": [
        "GGGG",
        "GgGg",
        "gRgR",
        "RRRR",
        "RQRR",
        "RRRR",
        "rRRR",
        "RRRR",
        "RRrR",
        "qqqq",
        "....",
        "....",
    ],
    "front": [
        "GGGG",
        "gGgG",
        "g.g.",
        "R...",
        "R...",
        "R...",
        "R...",
        "R...",
        "R...",
        "q...",
        "....",
        "....",
    ],
    "left": ["gGGg"] + blank(4, 11),
    "back": [
        "GGGG",
        "GgGg",
        ".g.g",
        "RRRR",
        "RRQR",
        "RRRR",
        "rRRR",
        "RRRR",
        "RRrR",
        "qqqq",
        "....",
        "....",
    ],
}

# ---- jambe droite (4 x 12 x 4) : pantalon moutarde, revers et bottes brunes
R_LEG = {
    "top": ["YYYY", "YYYY", "YYYY", "YYYY"],
    "bottom": ["jjjj", "jjjj", "jjjj", "jjjj"],
    "right": [
        "YYYY",
        "YAYY",
        "YYuY",
        "uYYY",
        "YYYA",
        "YuYY",
        "YYYu",
        "uYuY",
        "NNNN",
        "BBBB",
        "BkBB",
        "jjjj",
    ],
    "front": [
        "YYYY",
        "YYAY",
        "YuYY",
        "YYYu",
        "AYYY",
        "YYuY",
        "YuYY",
        "uYuY",
        "NNNN",
        "BNBB",
        "BBNB",
        "jjjj",
    ],
    "left": [
        "YYYY",
        "YuYY",
        "YYYY",
        "YYuY",
        "uYYY",
        "YYYu",
        "YYYY",
        "uYuY",
        "NkNN",
        "BBBB",
        "BBkB",
        "jjjj",
    ],
    "back": [
        "YYYY",
        "YYuY",
        "uYYY",
        "YYYY",
        "YuYY",
        "YYYu",
        "YYYY",
        "YuYu",
        "NNNN",
        "BBBB",
        "kBBk",
        "jjjj",
    ],
}

# ---- seconde couche de la jambe droite : pans du manteau jusqu'aux genoux, ourlet doré
R_PANTS = {
    "top": blank(4, 4),
    "bottom": blank(4, 4),
    "right": [
        "RRRR",
        "RQRR",
        "RRRR",
        "rRRR",
        "RRQR",
        "RRRR",
        "rRRR",
        "RRrR",
        "GGGG",
        "....",
        "....",
        "....",
    ],
    "front": [
        "RG..",
        "RG..",
        "gG..",
        "RG..",
        "RJ..",
        "RG..",
        "gG..",
        "rG..",
        "GG..",
        "....",
        "....",
        "....",
    ],
    "left": blank(4, 12),
    "back": [
        "RRRR",
        "RRQR",
        "RRRR",
        "RrRR",
        "RRRR",
        "QRRR",
        "RRrR",
        "RRRR",
        "GGGG",
        "....",
        "....",
        "....",
    ],
}

L_ARM = mirror(R_ARM)
L_SLEEVE = mirror(R_SLEEVE)
L_LEG = mirror(R_LEG)
# chaîne de perles qui pend de la hanche gauche
L_LEG["front"] = patch(L_LEG["front"], (0, 2, "e"), (1, 2, "e"), (2, 1, "e"), (3, 1, "v"))
L_PANTS = mirror(R_PANTS)


# ---- cape (10 x 16 x 1) : le dos du long manteau
def cape_faces():
    out_rows, in_rows = [], []
    for j in range(16):
        o, n = [], []
        for i in range(10):
            if i in (0, 9) or j == 15:
                o.append("G")
                n.append("g")
            elif j == 0:
                o.append("G")
                n.append("q")
            elif j == 14:
                o.append("q")
                n.append("q")
            elif i in (3, 6):
                o.append("r")
                n.append("q")
            elif (i, j % 5) in ((2, 1), (7, 3), (4, 4), (5, 2)):
                o.append("Q")
                n.append("r")
            else:
                o.append("R")
                n.append("q" if (i + j) % 3 == 0 else "r")
        out_rows.append("".join(o))
        in_rows.append("".join(n))
    # volutes dorées dans les coins du bas
    out_rows = patch(out_rows, (11, 1, "g"), (12, 1, "G"), (12, 2, "G"), (11, 2, "J"), (13, 2, "g"),
                     (11, 8, "g"), (12, 8, "G"), (12, 7, "G"), (11, 7, "J"), (13, 7, "g"))
    return {
        "top": ["GGGGGGGGGG"],
        "bottom": ["gggggggggg"],
        "right": ["G"] * 16,
        "left": ["G"] * 16,
        "front": in_rows,    # côté intérieur (-z), contre le dos : doublure
        "back": out_rows,    # côté extérieur (+z), vu de dos
    }


CAPE = cape_faces()

# --------------------------------------------------------------------------- disposition dans la texture


def regions(U, V, w, h, d):
    return {
        "top": (U + d, V, w, d),
        "bottom": (U + d + w, V, w, d),
        "right": (U, V + d, d, h),
        "front": (U + d, V + d, w, h),
        "left": (U + d + w, V + d, d, h),
        "back": (U + 2 * d + w, V + d, w, h),
    }


def put(arr, U, V, size, faces, label):
    w, h, d = size
    for face, (x, y, fw, fh) in regions(U, V, w, h, d).items():
        rows = faces[face]
        if len(rows) != fh or any(len(r) != fw for r in rows):
            raise ValueError(f"{label}/{face} : {fw} x {fh} attendus, reçu {[len(r) for r in rows]} x {len(rows)}")
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                arr[y + j, x + i] = rgba(ch)


# Pièces du skin : (nom, pivot, origine du cube, taille, (U, V) base, faces base, (U, V) seconde couche, faces, gonflement)
SKIN_PARTS = [
    ("head", (0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0), HEAD, (32, 0), HAT, 0.5),
    ("body", (0, 12, 0), (-4, -12, -2), (8, 12, 4), (16, 16), BODY, (16, 32), JACKET, 0.25),
    ("right_arm", (-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16), R_ARM, (40, 32), R_SLEEVE, 0.25),
    ("left_arm", (5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48), L_ARM, (48, 48), L_SLEEVE, 0.25),
    ("right_leg", (-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16), R_LEG, (0, 32), R_PANTS, 0.25),
    ("left_leg", (1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48), L_LEG, (0, 48), L_PANTS, 0.25),
]
CAPE_PIVOT = (0, -12, 2.6)   # SkinMesh.CAPE_POSE, dans le repère du corps


def paint_skin():
    arr = np.zeros((64, 64, 4), dtype=np.float32)
    for name, _pv, _o, size, uv, faces, uv2, faces2, _g in SKIN_PARTS:
        put(arr, uv[0], uv[1], size, faces, name)
        put(arr, uv2[0], uv2[1], size, faces2, name + "_couche2")
    return arr


def paint_cape():
    arr = np.zeros((32, 64, 4), dtype=np.float32)
    put(arr, 0, 0, (10, 16, 1), CAPE, "cape")
    return arr


# --------------------------------------------------------------------------- modèle Blender (aperçus)


class GCube(me.Cube):
    """Cube dont la géométrie est gonflée de « grow » de chaque côté mais dont les UV restent ceux de la taille de base
    (CubeDeformation de Minecraft)."""

    def __init__(self, name, origin, size, tex, grow=0.0):
        super().__init__(name, origin, size, None)
        self.tex = tex
        self.grow = grow


def build_object(parts, tex_w, tex_h, tex_path, name, pose):
    """parts : liste de (nom, pivot, rotation, cubes, parent) ; le parent doit précéder l'enfant."""
    verts, faces, uvs = [], [], []
    mats = {}
    for pname, pivot, rot, cubes, parent in parts:
        r = pose.get(pname, rot)
        L = (mats[parent] if parent else Matrix.Identity(4)) @ Matrix.Translation(Vector(pivot)) @ me._rot(*r)
        mats[pname] = L
        for c in cubes:
            g = c.grow
            big = me.Cube(c.name, tuple(v - g for v in c.origin), tuple(v + 2 * g for v in c.size), None)
            big.tex = c.tex
            geo_uv = me.face_geometry(c)
            geo_xyz = me.face_geometry(big)
            ctr = Vector(big.origin) + Vector(big.size) / 2
            for face in me.FACES:
                vs = geo_xyz[face][0]
                u1, v1, u2, v2 = geo_uv[face][1]
                quad = list(zip(vs, ((u2, v1), (u1, v1), (u1, v2), (u2, v2))))
                p = [Vector(q[0]) for q in quad]
                n = (p[1] - p[0]).cross(p[2] - p[0])
                fc = sum(p, Vector()) / 4
                if n.dot(fc - ctr) < 0:
                    quad.reverse()
                idx = []
                for q, (u, v) in quad:
                    verts.append(L @ Vector(q))
                    uvs.append((u / tex_w, 1.0 - v / tex_h))
                    idx.append(len(verts) - 1)
                faces.append(idx)
    base = me.MODEL_TO_BL
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(base @ v) for v in verts], [], faces)
    uvl = mesh.uv_layers.new(name="UV")
    for poly in mesh.polygons:
        for li in poly.loop_indices:
            uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    mat = bpy.data.materials.new(name + "_mat")
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(tex_path, check_existing=False)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    for attr, val in (("blend_method", "CLIP"), ("surface_render_method", "DITHERED")):
        if hasattr(mat, attr):
            try:
                setattr(mat, attr, val)
            except Exception:
                pass
    obj.data.materials.append(mat)
    return obj


# pose de repos proche de celle du jeu (RogerRenderer.Model : bras droit un peu en avant, bras écartés, cape pendante)
REST_POSE = {
    "right_arm": (-0.12, 0.0, 0.06),
    "left_arm": (0.0, 0.0, -0.08),
    "body": (0.02, 0.0, 0.0),
    "cape": (0.06, 0.0, 0.0),
}


def build_models():
    skin_parts = []
    for name, pivot, origin, size, uv, _f, uv2, _f2, grow in SKIN_PARTS:
        cubes = [GCube(name, origin, size, uv), GCube(name + "_2", origin, size, uv2, grow)]
        skin_parts.append((name, pivot, (0, 0, 0), cubes, None))
    me.MODEL_TO_BL  # noqa: B018 (repère du modèle -> Blender, pieds au sol)
    skin = build_object(skin_parts, 64, 64, SKIN_PATH, "roger_skin", REST_POSE)
    cape_parts = [
        ("body", (0, 12, 0), (0, 0, 0), [], None),
        ("cape", CAPE_PIVOT, (0, 0, 0), [GCube("cape", (-5, 0, 0), (10, 16, 1), (0, 0))], "body"),
    ]
    cape = build_object(cape_parts, 64, 32, CAPE_PATH, "roger_skin_cape", REST_POSE)
    return skin, cape


# --------------------------------------------------------------------------- rendu


def look_at(obj, target):
    d = Vector(target) - obj.location
    obj.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def setup_scene():
    sc = bpy.context.scene
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_backface_culling = False
    try:
        sh.show_cavity = False
    except Exception:
        pass
    sc.view_settings.view_transform = "Standard"
    sc.render.film_transparent = False
    world = bpy.data.worlds.new("w") if not sc.world else sc.world
    sc.world = world
    world.color = (0.36, 0.52, 0.72)
    sc.render.resolution_percentage = 100
    return sc


def render(sc, cam, path, w, h):
    sc.camera = cam
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


def camera(name, loc, target, ortho=None, lens=50):
    cd = bpy.data.cameras.new(name)
    if ortho:
        cd.type = "ORTHO"
        cd.ortho_scale = ortho
    else:
        cd.lens = lens
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    look_at(cam, target)
    return cam


def load_rgba(path):
    im = bpy.data.images.load(path, check_existing=False)
    w, h = im.size
    return np.array(im.pixels[:], dtype=np.float32).reshape(h, w, 4)


def write_rgba(arr_bottom_up, out):
    hh, ww = arr_bottom_up.shape[:2]
    img = bpy.data.images.new(os.path.basename(out), ww, hh, alpha=True)
    img.pixels.foreach_set(np.ascontiguousarray(arr_bottom_up).ravel())
    img.filepath_raw = out
    img.file_format = "PNG"
    img.save()


def sheet(paths, out):
    imgs = [load_rgba(p) for p in paths]
    H = max(a.shape[0] for a in imgs)
    row = np.concatenate([np.pad(a, ((H - a.shape[0], 0), (0, 0), (0, 0)), constant_values=0) for a in imgs], axis=1)
    write_rgba(row, out)


def zoom_texture(arr, scale, out):
    """La texture agrandie (plus proche voisin) sur un damier, grille de 8 pixels : pour lire le skin."""
    h, w = arr.shape[:2]
    big = np.repeat(np.repeat(arr, scale, axis=0), scale, axis=1)
    yy, xx = np.mgrid[0:h * scale, 0:w * scale]
    checker = (((yy // (scale * 2)) + (xx // (scale * 2))) % 2).astype(np.float32)
    bg = np.stack([0.55 + 0.1 * checker] * 3 + [np.ones_like(checker)], axis=-1)
    a = big[..., 3:4]
    comp = big * a + bg * (1 - a)
    comp[..., 3] = 1.0
    grid = (yy % (scale * 8) == 0) | (xx % (scale * 8) == 0)
    comp[grid, :3] *= 0.75
    write_rgba(np.flipud(comp), out)


def main():
    sc = setup_scene()
    skin = paint_skin()
    cape = paint_cape()
    me.save_png(skin, SKIN_PATH)
    me.save_png(cape, CAPE_PATH)
    me.save_png(skin, os.path.join(OUT, "roger_skin.png"))
    zoom_texture(skin, 10, os.path.join(OUT, "roger_skin_texture.png"))
    zoom_texture(cape, 10, os.path.join(OUT, "roger_skin_cape_texture.png"))
    print("[roger_skin] textures écrites")

    build_models()
    mid = 1.05
    views = [
        ("face", camera("c_face", (0, -9, mid), (0, 0, mid), ortho=2.55)),
        ("trois_quarts", camera("c_tq", (2.6, -3.7, 1.45), (0, 0, 1.05), lens=50)),
        ("profil", camera("c_side", (9, 0, mid), (0, 0, mid), ortho=2.55)),
        ("dos", camera("c_back", (0, 9, mid), (0, 0, mid), ortho=2.55)),
    ]
    paths = []
    for name, cam in views:
        p = os.path.join(OUT, f"roger_skin_{name}.png")
        render(sc, cam, p, 560, 860)
        paths.append(p)
    sheet(paths, os.path.join(OUT, "roger_skin_planche.png"))
    head_cam = camera("c_head", (0.5, -2.2, 1.85), (0, 0, 1.75), lens=60)
    render(sc, head_cam, os.path.join(OUT, "roger_skin_visage.png"), 800, 800)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "roger_skin.blend"))
    print("[roger_skin] terminé")


main()
