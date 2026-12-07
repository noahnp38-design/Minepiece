"""Galaxy Style (style de poing de Monkey D. Garp) : tout ce qui se fabrique dans Blender pour Galaxy Impact.

Référence officielle (One Piece Wiki, Monkey D. Garp > Techniques, Galaxy_Impact.png) : Garp imprègne son poing du Haki
de l'Armement et du Haki des Rois (dans l'anime, le poing lance un énorme éclair rouge pendant la charge), puis frappe :
une onde de choc en DÔME, immense, part du point d'impact, le sol se fend en étoile et tout est rasé dans le rayon.

Lancer :  blender -b --factory-startup --python tools/blender/make_galaxy_style.py
Produit :
  src/client/java/minepiece/noah/client/galaxy/GalaxyImpactAnim.java   animation du joueur (GÉNÉRÉ : clés posées ici sur un
                                                                       squelette de joueur Minecraft, échantillonnées à
                                                                       chaque tick, position du poing comprise)
  textures/fx/galaxy/dome.png, crack.png, crack_glow.png, flash.png, orb.png  dôme blanc, fissures, éclat (bruit de Blender)
  textures/fx/galaxy/rays.png, fissure.png                             flash rouge du poing, grandes fissures noires
  textures/gui/fruit/galaxy_0..2.png                                   logos W X C (Galaxy Divide, Blue Hole,
                                                                       Infinitum Explosion ; V : tools/galaxy)
  textures/item/galaxy_style_scroll.png                                parchemin qui apprend le style
  tools/blender/out/galaxy_*.png (planche de l'animation, images clés, textures agrandies) et galaxy_impact.blend

galaxy_impact.blend, à ouvrir dans Blender pour régler le style : le squelette animé du joueur et, dans la collection
« Effets », une copie des effets du jeu (dôme, liseré, onde, éclat, centre fendu, grandes fissures, énergie et flash du
poing) sur la même ligne de temps (1 image = 1 tick). Réglages de chaque effet : Objet > Propriétés personnalisées
(couleur, force...) ; tailles et durées : images clés. Ce fichier est REFAIT à chaque lancement : reporter d'abord ses
changements dans ce script (KEYS, FX).
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector, noise

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out")
FRAMES = os.path.join(OUT, "galaxy_frames")
os.makedirs(FRAMES, exist_ok=True)
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
FX_DIR = os.path.join(ASSETS, "textures", "fx", "galaxy")
ICON_DIR = os.path.join(ASSETS, "textures", "gui", "fruit")
ITEM_TEX = os.path.join(ASSETS, "textures", "item", "galaxy_style_scroll.png")
ANIM_JAVA = os.path.join(ROOT, "src", "client", "java", "minepiece", "noah", "client", "galaxy", "GalaxyImpactAnim.java")
os.makedirs(FX_DIR, exist_ok=True)
os.makedirs(os.path.dirname(ANIM_JAVA), exist_ok=True)


def save(arr, path):
    """arr : (h, w, 4), ligne 0 en haut."""
    me.save_png(np.clip(arr, 0.0, 1.0).astype(np.float32), path)


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3 - 2 * t)


# =========================================================================== 1. animation du joueur
# Repère du modèle Minecraft (y vers le bas, avant vers -z, droite du perso vers -x), en unités de modèle (1/16 de bloc).
# Squelette d'animation : racine (abaissement) > hanches > torse (penché, tourné) > tête, bras ; hanches > jambes.
# Chaque tick, les matrices finales sont décomposées en pivot + angles (ordre ZYX de ModelPart) pour le modèle vanilla,
# dont toutes les parties sont à plat sous la racine.

def read_timeline():
    """Temps des phases, lus dans GalaxyTimeline.java (source unique pour le serveur, le client et ce script)."""
    import re
    path = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "galaxy", "GalaxyTimeline.java")
    with open(path, encoding="utf-8") as fh:
        return {k: int(v) for k, v in re.findall(r"public static final int (\w+) = (\d+);", fh.read())}


TL = read_timeline()
TICKS = TL["LENGTH"]                 # 0..119
T_LAUNCH, T_APEX, T_CONC, T_PEAK = TL["LAUNCH"], TL["APEX"], TL["CONCENTRATE"], TL["PEAK"]
T_STRIKE, T_RELEASE, T_IMPACT = TL["STRIKE"], TL["RELEASE"], TL["IMPACT"]
T_DESCENT, T_LAND = TL["DESCENT"], TL["LAND"]
T_LEAP = T_LAUNCH                    # anciens noms (aperçus)

#                drop  torse(x, y, z)          tête(x, y, z)        bras droit(x, y, z)     bras gauche(x, y, z)     jambe dr.(x, z) jambe g.(x, z)
# torse x > 0 : penché en avant ; bras/jambes x < 0 : vers l'avant (le bras pend à 0, -pi = levé) ; z > 0 à droite = vers
# l'extérieur (à gauche, z < 0) ; tête x > 0 : regarde vers le bas.
REST = (0.0, (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0, 0.0), (0.0, 0.0), (0.0, 0.0))
COCKED = (0.0, (-0.18, 0.72, 0.06), (0.48, -0.66, 0.0), (-3.7, 0.28, 0.32), (-1.15, -0.38, -0.32), (0.45, 0.12), (-1.15, -0.12))
STRUCK = (0.0, (0.58, -0.46, -0.05), (0.62, 0.32, 0.0), (-1.4, -0.12, 0.1), (0.95, 0.28, -0.38), (0.62, 0.12), (-0.55, -0.1))
CROSSED = (0.0, (-0.06, 0.0, 0.0), (0.12, 0.0, 0.0), (-1.28, -0.62, 0.0), (-1.08, 0.62, 0.0), (0.02, 0.13), (-0.02, -0.13))
KEYS = [
    (0, REST),
    # préparation : jambes écartées, genoux fléchis (bassin abaissé), torse penché en avant, bras tirés en arrière
    (5, (2.6, (0.4, 0.0, 0.0), (-0.3, 0.0, 0.0), (0.62, 0.0, 0.28), (0.62, 0.0, -0.28), (-0.28, 0.22), (0.18, -0.22))),
    # poussée : jambes tendues vers le sol, bras gauche lancé vers le haut
    (T_LAUNCH + 2, (0.0, (-0.12, 0.08, 0.0), (-0.22, 0.0, 0.0), (0.35, 0.0, 0.32), (-0.7, 0.0, -0.22), (0.18, 0.05), (0.12, -0.05))),
    # montée : genoux ramenés, bras écartés pour l'équilibre
    (T_LAUNCH + 7, (0.0, (-0.1, 0.22, 0.0), (0.0, -0.1, 0.0), (-0.5, 0.0, 0.55), (-0.85, 0.0, -0.5), (-1.0, 0.1), (-0.4, -0.1))),
    # sommet : il s'installe dans la pose d'armé (torse tourné, épaule droite en arrière, poing armé au-dessus de
    # l'épaule, bras gauche vers la cible, une jambe repliée, l'autre tendue, tête vers la zone visée)
    (T_APEX + 4, (0.0, (-0.1, 0.55, 0.04), (0.38, -0.5, 0.0), (-3.2, 0.2, 0.36), (-1.3, -0.3, -0.2), (0.32, 0.12), (-1.0, -0.1))),
    (T_CONC, COCKED),
    (T_CONC + 10, (0.0, (-0.2, 0.75, 0.07), (0.5, -0.68, 0.0), (-3.78, 0.3, 0.32), (-1.1, -0.4, -0.38), (0.48, 0.12), (-1.18, -0.12))),
    # pression maximale : tout se tend encore
    (T_PEAK, (0.0, (-0.24, 0.8, 0.08), (0.52, -0.72, 0.0), (-3.88, 0.32, 0.3), (-1.0, -0.42, -0.45), (0.5, 0.12), (-1.2, -0.12))),
    (T_STRIKE, (0.0, (-0.26, 0.84, 0.08), (0.54, -0.74, 0.0), (-3.95, 0.33, 0.28), (-0.95, -0.44, -0.48), (0.52, 0.12), (-1.22, -0.12))),
    # élan : l'épaule part encore en arrière, puis la frappe (épaule ramenée, rotation du torse, bras déplié vers le sol)
    (T_STRIKE + 2, (0.0, (-0.3, 0.9, 0.08), (0.55, -0.78, 0.0), (-4.05, 0.34, 0.26), (-0.9, -0.46, -0.5), (0.55, 0.12), (-1.25, -0.12))),
    (T_RELEASE, STRUCK),
    (T_IMPACT, (0.0, (0.64, -0.52, -0.05), (0.7, 0.34, 0.0), (-1.48, -0.12, 0.1), (1.0, 0.3, -0.4), (0.66, 0.12), (-0.6, -0.1))),
    (T_IMPACT + 14, (0.0, (0.5, -0.4, -0.04), (0.55, 0.26, 0.0), (-1.3, -0.1, 0.1), (0.8, 0.25, -0.35), (0.55, 0.12), (-0.5, -0.1))),
    # le bras revient, le torse se redresse ; descente bras croisés, jambes un peu écartées
    (T_DESCENT - 4, (0.0, (0.05, 0.0, 0.0), (0.15, 0.0, 0.0), (-0.9, -0.3, 0.0), (-0.8, 0.3, 0.0), (0.05, 0.1), (-0.05, -0.1))),
    (T_DESCENT + 2, CROSSED),
    (T_LAND - 1, CROSSED),
    # atterrissage : flexion des jambes, puis retour à la pose normale
    (T_LAND + 2, (1.9, (0.22, 0.0, 0.0), (0.0, 0.0, 0.0), (-1.0, -0.45, 0.0), (-0.85, 0.45, 0.0), (-0.22, 0.14), (0.12, -0.14))),
    (TICKS - 1, REST),
]
# frappe : de l'élan au bras déplié en 3 ticks, sans amorti (le reste en courbes de Bézier)
SNAP = {T_STRIKE + 2, T_RELEASE}

PARTS = ("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")
CUBES = {   # (origine, taille) des cubes du joueur (bras larges)
    "head": ((-4, -8, -4), (8, 8, 8)),
    "body": ((-4, 0, -2), (8, 12, 4)),
    "right_arm": ((-3, -2, -2), (4, 12, 4)),
    "left_arm": ((-1, -2, -2), (4, 12, 4)),
    "right_leg": ((-2, 0, -2), (4, 12, 4)),
    "left_leg": ((-2, 0, -2), (4, 12, 4)),
}
SKIN_UV = {"head": (0, 0), "body": (16, 16), "right_arm": (40, 16), "left_arm": (32, 48), "right_leg": (0, 16), "left_leg": (16, 48)}
FIST = Vector((-1.0, 10.0, 0.0))   # bout du poing droit, repère du bras


def empty(name, parent, loc):
    o = bpy.data.objects.new(name, None)
    bpy.context.scene.collection.objects.link(o)
    o.parent = parent
    o.location = loc
    o.rotation_mode = "XYZ"
    return o


def preview_skin():
    """Skin d'aperçu (64 x 64) : peau, cheveux gris de Garp, chemise blanche, pantalon bleu marine, bras droit durci
    (noir, reflets rouges) par le Haki de l'Armement."""
    a = np.zeros((64, 64, 4), np.float32)

    def fill(x, y, w, h, c):
        a[y:y + h, x:x + w] = (c[0] / 255, c[1] / 255, c[2] / 255, 1.0)

    def box(U, V, w, h, d, c):
        fill(U + d, V, 2 * w, d, c)
        fill(U, V + d, 2 * (w + d), h, c)

    skin, shirt, pants, haki = (214, 160, 112), (236, 236, 228), (40, 52, 92), (18, 14, 18)
    box(0, 0, 8, 8, 8, skin)
    fill(8, 0, 8, 8, (190, 190, 196))           # cheveux gris
    fill(0, 8, 32, 2, (190, 190, 196))
    fill(10, 12, 1, 1, (30, 30, 30))
    fill(13, 12, 1, 1, (30, 30, 30))
    fill(9, 14, 6, 1, (120, 70, 50))
    box(16, 16, 8, 12, 4, shirt)
    box(0, 16, 4, 12, 4, pants)
    box(16, 48, 4, 12, 4, pants)
    box(32, 48, 4, 12, 4, shirt)
    fill(32, 60, 16, 4, skin)
    box(40, 16, 4, 12, 4, haki)                  # bras droit : Haki
    fill(40, 20, 16, 3, shirt)
    for y in range(23, 32, 3):
        fill(41, y, 1, 1, (200, 30, 40))
        fill(49, y + 1, 1, 1, (200, 30, 40))
    return a


def build_rig(skin_path):
    root = empty("galaxy_root", None, (0, 0, 0))
    root.matrix_world = me.MODEL_TO_BL
    rig = empty("rig", root, (0, 0, 0))
    hips = empty("hips", rig, (0, 12, 0))
    torso = empty("torso", hips, (0, 0, 0))
    joints = {
        "body": empty("j_body", torso, (0, -12, 0)),
        "head": empty("j_head", torso, (0, -12, 0)),
        "right_arm": empty("j_right_arm", torso, (-5, -10, 0)),
        "left_arm": empty("j_left_arm", torso, (5, -10, 0)),
        "right_leg": empty("j_right_leg", hips, (-1.9, 0, 0)),
        "left_leg": empty("j_left_leg", hips, (1.9, 0, 0)),
    }
    mat = bpy.data.materials.new("galaxy_skin")
    mat.use_nodes = True
    nt = mat.node_tree
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(skin_path, check_existing=False)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], nt.nodes.get("Principled BSDF").inputs["Base Color"])
    for name in PARTS:
        origin, size = CUBES[name]
        c = me.Cube(name, origin, size, None)
        c.tex = SKIN_UV[name]
        verts, faces, uvs = [], [], []
        ctr = Vector(origin) + Vector(size) / 2
        for face, (vs, (u1, v1, u2, v2)) in me.face_geometry(c).items():
            quad = list(zip(vs, ((u2, v1), (u1, v1), (u1, v2), (u2, v2))))
            p = [Vector(q[0]) for q in quad]
            n = (p[1] - p[0]).cross(p[2] - p[0])
            if n.dot(sum(p, Vector()) / 4 - ctr) < 0:
                quad.reverse()
            idx = []
            for q, (u, v) in quad:
                verts.append(Vector(q))
                uvs.append((u / 64, 1 - v / 64))
                idx.append(len(verts) - 1)
            faces.append(idx)
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata([tuple(v) for v in verts], [], faces)
        uvl = mesh.uv_layers.new(name="UV")
        for poly in mesh.polygons:
            for li in poly.loop_indices:
                uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
        ob = bpy.data.objects.new("m_" + name, mesh)
        ob.data.materials.append(mat)
        bpy.context.scene.collection.objects.link(ob)
        ob.parent = joints[name]
    return root, rig, torso, joints


def key_rig(rig, torso, joints):
    for t, (drop, tor, head, rarm, larm, rleg, lleg) in KEYS:
        rig.location = (0, drop, 0)
        rig.keyframe_insert("location", frame=t)
        torso.rotation_euler = tor
        torso.keyframe_insert("rotation_euler", frame=t)
        for name, r in (("head", head), ("right_arm", rarm), ("left_arm", larm)):
            joints[name].rotation_euler = r
            joints[name].keyframe_insert("rotation_euler", frame=t)
        for name, (rx, rz) in (("right_leg", rleg), ("left_leg", lleg)):
            joints[name].rotation_euler = (rx, 0.0, rz)
            joints[name].keyframe_insert("rotation_euler", frame=t)
    for ob in [rig, torso] + list(joints.values()):
        ad = ob.animation_data
        if ad is None or ad.action is None:
            continue
        for fc in fcurves(ad.action):
            for kp in fc.keyframe_points:
                f = int(round(kp.co.x))
                kp.interpolation = "LINEAR" if f in SNAP else "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"


def fcurves(action):
    """F-courbes d'une action (Blender 5 : rangées dans les calques / bandes / sacs de canaux)."""
    if hasattr(action, "fcurves"):
        try:
            return list(action.fcurves)
        except Exception:
            pass
    out = []
    for layer in getattr(action, "layers", []):
        for strip in layer.strips:
            for bag in getattr(strip, "channelbags", []):
                out.extend(bag.fcurves)
    return out


def sample(root, joints):
    """Pour chaque tick : pivot (x, y, z) et angles (x, y, z) de chaque partie vanilla, puis le poing droit."""
    sc = bpy.context.scene
    inv = me.MODEL_TO_BL.inverted()
    rows = []
    prev = {}
    for t in range(TICKS):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        row = []
        for name in PARTS:
            M = inv @ joints[name].matrix_world
            loc = M.translation
            eul = M.to_3x3().to_euler("XYZ", prev[name]) if name in prev else M.to_3x3().to_euler("XYZ")
            prev[name] = eul
            row += [loc.x, loc.y, loc.z, eul.x, eul.y, eul.z]
        fist = inv @ joints["right_arm"].matrix_world @ FIST
        row += [fist.x, fist.y, fist.z]
        rows.append(row)
    return rows


def write_anim_java(rows):
    lines = []
    for t, r in enumerate(rows):
        lines.append("\t\t\t{" + ", ".join(f"{v:.3f}F" for v in r) + "},   // " + str(t))
    src = f"""package minepiece.noah.client.galaxy;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Galaxy Impact : animation du joueur. FICHIER GÉNÉRÉ par tools/blender/make_galaxy_style.py (ne pas modifier à la main :
 * changer les clés dans le script et le relancer). Les clés sont posées dans Blender sur un squelette de joueur Minecraft
 * (racine > hanches > torse > tête / bras, hanches > jambes) puis échantillonnées à chaque tick et ramenées au modèle
 * vanilla (toutes les parties sous la racine) : pivot et angles de chaque partie, et la position du poing droit.
 * Repère du modèle : unités de 1/16 de bloc, y vers le bas, avant vers -z.
 * Chronologie (GalaxyTimeline) : 0 préparation, {T_LAUNCH} poussée, {T_APEX} sommet, {T_CONC} pose d'armé, {T_PEAK} pression
 * maximale, {T_STRIKE} élan, {T_RELEASE} bras déplié vers le sol, {T_DESCENT} descente bras croisés, {T_LAND} atterrissage,
 * {TICKS - 1} pose normale.
 */
public final class GalaxyImpactAnim {{
	public static final int LENGTH = {TICKS};
	/** Par tick : 6 parties (head, body, right_arm, left_arm, right_leg, left_leg) x (x, y, z, xRot, yRot, zRot), puis le poing (x, y, z). */
	private static final float[][] DATA = {{
{chr(10).join(lines)}
	}};

	private GalaxyImpactAnim() {{}}

	private static float at(float t, int i) {{
		t = Mth.clamp(t, 0.0F, LENGTH - 1);
		int a = (int) Math.floor(t);
		int b = Math.min(LENGTH - 1, a + 1);
		float f = t - a;
		return Mth.lerp(f, DATA[a][i], DATA[b][i]);
	}}

	private static float angle(float t, int i) {{
		t = Mth.clamp(t, 0.0F, LENGTH - 1);
		int a = (int) Math.floor(t);
		int b = Math.min(LENGTH - 1, a + 1);
		return DATA[a][i] + Mth.wrapDegrees((DATA[b][i] - DATA[a][i]) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * (t - a);
	}}

	private static void set(ModelPart p, float t, int k, float w) {{
		int i = k * 6;
		p.x = Mth.lerp(w, p.x, at(t, i));
		p.y = Mth.lerp(w, p.y, at(t, i + 1));
		p.z = Mth.lerp(w, p.z, at(t, i + 2));
		p.xRot = Mth.lerp(w, p.xRot, angle(t, i + 3));
		p.yRot = Mth.lerp(w, p.yRot, angle(t, i + 4));
		p.zRot = Mth.lerp(w, p.zRot, angle(t, i + 5));
	}}

	/** Pose du modèle à l'instant t (ticks, avec fraction) ; w = poids (0 = pose vanilla, 1 = animation). */
	public static void apply(HumanoidModel<?> m, float t, float w) {{
		set(m.head, t, 0, w);
		set(m.body, t, 1, w);
		set(m.rightArm, t, 2, w);
		set(m.leftArm, t, 3, w);
		set(m.rightLeg, t, 4, w);
		set(m.leftLeg, t, 5, w);
	}}

	/** Poing droit à l'instant t, repère du modèle (unités, y vers le bas, avant vers -z). */
	public static float fistX(float t) {{ return at(t, 36); }}
	public static float fistY(float t) {{ return at(t, 37); }}
	public static float fistZ(float t) {{ return at(t, 38); }}
}}
"""
    with open(ANIM_JAVA, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(src)


# =========================================================================== 2. textures des effets (bruit de Blender)

def tex_dome(w=256, h=128):
    """Coque du dôme : u fait le tour (raccord sans couture), v du sommet (0) au sol (1). Comme sur l'image du manga, un
    dôme de lumière BLANCHE, presque opaque, qui recouvre tout ; à peine strié de plasma pour qu'il vive (le liseré rouge
    du Haki des Rois est une coque à part, dans le jeu)."""
    a = np.zeros((h, w, 4), np.float32)
    for j in range(h):
        v = j / (h - 1)
        for i in range(w):
            ang = 2 * math.pi * i / w
            p = Vector((math.cos(ang) * 1.6, math.sin(ang) * 1.6, v * 3.0))
            plasma = noise.turbulence(p * 1.3, 4, False, noise_basis="PERLIN_ORIGINAL", amplitude_scale=0.55, frequency_scale=2.1)
            streak = noise.noise(Vector((p.x * 2.6, p.y * 2.6, v * 0.8)), noise_basis="PERLIN_ORIGINAL")
            b = 0.9 + 0.07 * min(1.0, plasma) + 0.03 * streak
            col = np.array([1.0, 0.995, 0.99]) * min(1.0, b + 0.04)
            alpha = 0.93 + 0.07 * v
            a[j, i] = (*col, alpha)
    return a


def tex_rays(n=256):
    """Flash du poing (anime : pendant la charge, le poing lance un énorme éclair rouge) : gerbe de rayons fins et nets, de
    longueurs inégales, autour d'un cœur éclatant. Blanc : teinté en rouge dans le jeu."""
    rng = np.random.default_rng(1114)
    yy, xx = np.mgrid[0:n, 0:n]
    dx = (xx - (n - 1) / 2) / (n / 2)
    dy = (yy - (n - 1) / 2) / (n / 2)
    r = np.hypot(dx, dy)
    ang = np.arctan2(dy, dx)
    rays = np.zeros((n, n), np.float32)
    for k in range(56):
        a0 = rng.uniform(-math.pi, math.pi)
        length = rng.uniform(0.4, 1.0) if k % 3 else rng.uniform(0.75, 1.0)
        w0 = rng.uniform(0.006, 0.022)
        d = ang - a0
        along = r * np.cos(d)
        perp = np.abs(r * np.sin(d))
        w = w0 * np.clip(1.0 - r / length, 0.0, 1.0) + 0.002
        prof = smooth(w + 0.004, w * 0.3, perp) * (along > 0) * smooth(length, length * 0.55, r)
        rays = np.maximum(rays, prof * rng.uniform(0.55, 1.0))
    core = smooth(0.3, 0.02, r)
    halo = smooth(0.8, 0.0, r) ** 2.4
    a = np.zeros((n, n, 4), np.float32)
    a[..., 0:3] = 1.0
    a[..., 3] = np.clip(rays + core + halo * 0.55, 0.0, 1.0) * smooth(1.0, 0.94, r)
    return a


def tex_fissure(w=128, h=32):
    """Bande d'une grande fissure noire (sol qui éclate au bord du dôme et au-delà) : u le long de la faille (raccord sans
    couture, se répète tous les 2 blocs), v en travers. Bords cassés (bruit), cœur plein. Blanc : teinté en noir dans le jeu."""
    a = np.zeros((h, w, 4), np.float32)
    for i in range(w):
        ang = 2 * math.pi * i / w
        p = Vector((math.cos(ang) * 2.2, math.sin(ang) * 2.2, 0.3))
        q = Vector((math.cos(ang) * 6.0, math.sin(ang) * 6.0, 1.7))
        # demi-largeur cassée : grandes encoches + petits éclats sur chaque bord
        top = 0.3 + 0.1 * noise.noise(p, noise_basis="PERLIN_ORIGINAL") + 0.05 * noise.noise(q, noise_basis="PERLIN_ORIGINAL")
        bot = 0.3 + 0.1 * noise.noise(p + Vector((5.1, 0, 0)), noise_basis="PERLIN_ORIGINAL") \
            + 0.05 * noise.noise(q + Vector((0, 3.3, 0)), noise_basis="PERLIN_ORIGINAL")
        for j in range(h):
            v = (j + 0.5) / h - 0.5
            hw = top if v < 0 else bot
            al = float(smooth(hw + 0.07, hw - 0.03, abs(v)))
            a[j, i] = (1.0, 1.0, 1.0, al)
    return a


def tex_crack(n=256):
    """Fissures en étoile autour de l'impact (alpha) + leur cœur rougeoyant (texture séparée, émissive) :
    grandes failles ramifiées depuis le centre, sol éclaté en cellules de Voronoi près du centre."""
    rng = np.random.default_rng(1080)
    dark = np.zeros((n, n), np.float32)
    glow = np.zeros((n, n), np.float32)
    yy, xx = np.mgrid[0:n, 0:n]
    cx = cy = (n - 1) / 2

    def stamp(x, y, wdt, heat):
        r = int(math.ceil(wdt + 2))
        xi, yi = int(round(x)), int(round(y))
        for dy in range(-r, r + 1):
            for dx in range(-r, r + 1):
                px, py = xi + dx, yi + dy
                if 0 <= px < n and 0 <= py < n:
                    d = math.hypot(px - x, py - y)
                    dark[py, px] = max(dark[py, px], float(smooth(wdt + 1.0, wdt * 0.45, d)))
                    glow[py, px] = max(glow[py, px], float(smooth(wdt * 0.6 + 0.5, 0.0, d)) * heat)

    def stroke(x0, y0, ang, length, width, depth):
        """Faille en ligne brisée : segments droits de 5 à 12 px, cassures franches, ramenée vers sa direction de départ
        (une fissure de sol file droit devant elle, elle ne serpente pas)."""
        x, y, base, done = x0, y0, ang, 0.0
        while done < length:
            seg = min(rng.uniform(5, 12), length - done)
            a = base + rng.normal(0, 0.42)
            for s in range(int(seg / 0.6) + 1):
                f = (done + s * 0.6) / length
                stamp(x + math.cos(a) * s * 0.6, y + math.sin(a) * s * 0.6, max(0.55, width * (1 - f * 0.8)), (1 - f) ** 0.7)
            x += math.cos(a) * seg
            y += math.sin(a) * seg
            done += seg
            base = base * 0.7 + a * 0.3
            f = done / length
            if depth < 2 and f < 0.8 and rng.random() < (0.32 if depth == 0 else 0.18):
                side = rng.choice([-1, 1]) * rng.uniform(0.45, 0.95)
                stroke(x, y, a + side, length * rng.uniform(0.25, 0.45) * (1 - f), width * (1 - f * 0.8) * 0.6, depth + 1)

    k = 11
    for i in range(k):
        ang = 2 * math.pi * (i + rng.uniform(-0.3, 0.3)) / k
        stroke(cx + math.cos(ang) * 10, cy + math.sin(ang) * 10, ang, rng.uniform(85, 122), rng.uniform(2.6, 3.6), 0)
    # sol éclaté au centre : bords des cellules de Voronoi (F2 - F1 petit)
    for j in range(n):
        for i in range(n):
            r = math.hypot(i - cx, j - cy) / (n / 2)
            if r > 0.42:
                continue
            d, _ = noise.voronoi(Vector((i / 18.0, j / 18.0, 0.5)), distance_metric="DISTANCE")
            edge = d[1] - d[0]
            line = float(smooth(0.09, 0.02, edge)) * float(smooth(0.42, 0.18, r))
            dark[j, i] = max(dark[j, i], line * 0.9)
            glow[j, i] = max(glow[j, i], line * float(smooth(0.3, 0.05, r)))
    # creux sombre au centre
    rr = np.hypot(xx - cx, yy - cy) / (n / 2)
    dark = np.maximum(dark, smooth(0.2, 0.0, rr) * 0.75)
    a = np.zeros((n, n, 4), np.float32)
    a[..., 0] = 0.07
    a[..., 1] = 0.05
    a[..., 2] = 0.06
    a[..., 3] = dark
    g = np.zeros((n, n, 4), np.float32)
    g[..., 0] = 1.0
    g[..., 1] = 0.18 + 0.5 * glow ** 2
    g[..., 2] = 0.12 + 0.3 * glow ** 3
    g[..., 3] = glow
    return a, g


def tex_orb(n=64):
    """Lueur ronde et douce (blanc, alpha qui décroît) : teintée dans le jeu (aura noire, énergie rouge)."""
    yy, xx = np.mgrid[0:n, 0:n]
    r = np.hypot(xx - (n - 1) / 2, yy - (n - 1) / 2) / (n / 2)
    a = np.zeros((n, n, 4), np.float32)
    a[..., 0:3] = 1.0
    a[..., 3] = smooth(1.0, 0.0, r) ** 2.2
    return a


def tex_flash(n=64):
    yy, xx = np.mgrid[0:n, 0:n]
    r = np.hypot(xx - (n - 1) / 2, yy - (n - 1) / 2) / (n / 2)
    core = smooth(0.55, 0.0, r)
    halo = smooth(1.0, 0.1, r)
    a = np.zeros((n, n, 4), np.float32)
    a[..., 0] = 1.0
    a[..., 1] = 0.25 + 0.75 * core
    a[..., 2] = 0.3 + 0.7 * core
    a[..., 3] = np.clip(halo ** 2 * 0.8 + core, 0, 1)
    return a


# =========================================================================== 3. logos (16 x 16) et parchemin

ICON_PAL = {
    "k": (10, 10, 14), "X": (52, 52, 62), "x": (106, 106, 120), "R": (232, 30, 42), "r": (122, 10, 16),
    "W": (255, 255, 255), "w": (255, 214, 220), "p": (255, 138, 160), "B": (42, 106, 255), "b": (16, 32, 74),
    "c": (122, 216, 255), "o": (255, 138, 32), "y": (255, 224, 112), "g": (240, 192, 64), "G": (160, 120, 24),
    "P": (232, 211, 160), "q": (196, 168, 112), "Q": (138, 112, 64), "n": (20, 16, 38), "u": (42, 26, 74),
}

GLYPHS = {
    # W : Galaxy Divide — poing qui fend le sol d'une faille verticale
    0: [
        ".......kk.......",
        "......kkkk......",
        "......kRRk......",
        "......kkkk......",
        ".......kk.......",
        ".......WW.......",
        "......wWWw......",
        ".......WW.......",
        "......pWWp......",
        ".......WW.......",
        "......rWWr......",
        ".....r.WW.r.....",
        "....r..Wp..r....",
        "rrrr..pW...rrrrr",
        "RRRRrrW.rrrRRRRR",
        "xxxxxx..xxxxxxxx",
    ],
    # X : Blue Hole — main qui plaque l'ennemi au fond d'un gouffre bleu
    1: [
        "................",
        "......kkkk......",
        ".....kkkkkk.....",
        ".....kRkkRk.....",
        "......kkkk......",
        ".....xxxxxx.....",
        "....xbbbbbbx....",
        "...xbbBBBBbbx...",
        "..xbBBccccBBbx..",
        "..xbBcWWWWcBbx..",
        "..xbBcWkkWcBbx..",
        "..xbBBccccBBbx..",
        "...xbbBBBBbbx...",
        "....xbbbbbbx....",
        ".....xxxxxx.....",
        "................",
    ],
    # C : Infinitum Explosion — rafale de poings enflammés
    2: [
        "................",
        "..o..y....o.....",
        ".oyo.kk..oyo....",
        "..okkkkk..o..y..",
        "...kRkkk.kk.oyo.",
        "...kkkk.kkkk.o..",
        ".y..kk..kRkk....",
        "oyo....o.kkk..o.",
        ".o.kk.oyo.k..oyo",
        "..kkkk.o...y..o.",
        "..kRkk..kk.....y",
        "...kk..kkkk.o...",
        ".o....okRkk.oyo.",
        "oyo..oyokk...o..",
        ".o....o.........",
        "................",
    ],
    # V : Galaxy Impact — poing noir et rouge qui frappe, dôme blanc, sol fendu
    3: [
        "................",
        ".......kk.......",
        "......kkkk......",
        ".....kRkkRk.....",
        ".....kkkkkk.....",
        ".....kkkkkk.....",
        "......kkkk..R...",
        "...R...kk..R....",
        "....R..WW..R....",
        ".....wWWWWw.....",
        "...wWWpWWpWWw...",
        "..wWp......pWw..",
        ".wWp........pWw.",
        ".Wp..........pW.",
        "rRrRrRrRrRrRrRrR",
        ".r..r..r..r..r..",
    ],
}

SCROLL = [
    "................",
    "...QQQQQQQQQQ...",
    "..QqPPPPPPPPqQ..",
    "..QPPPPPPPPPPQ..",
    "...QPPPkkPPPQ...",
    "...QPPkkkkPPQ...",
    "...QPPkRRkPPQ...",
    "...QPPkkkkPPQ...",
    "...QPPPkkPPPQ...",
    "...QPPPPPPPPQ...",
    "...QPPqqqqPPQ...",
    "..QPPPPPPPPPPQ..",
    "..QqPPPPPPPPqQ..",
    "...QQQQRRQQQQ...",
    ".......RR.......",
    "......R..R......",
]


def space_background(seed):
    """Fond « galaxie » : nébuleuse violette sur noir (bruit de Blender), étoiles, coins arrondis."""
    a = np.zeros((16, 16, 4), np.float32)
    for j in range(16):
        for i in range(16):
            n1 = noise.noise(Vector((i / 5.0, j / 5.0, seed * 1.7)))
            r = math.hypot(i - 7.5, j - 7.5) / 8
            neb = max(0.0, n1 * 0.6 + 0.35 - r * 0.25)
            col = np.array([0.04, 0.03, 0.08]) + np.array([0.24, 0.08, 0.34]) * neb
            a[j, i] = (*col, 1.0)
    rng = np.random.default_rng(seed)
    for _ in range(9):
        i, j = rng.integers(0, 16, 2)
        a[j, i, :3] = (0.92, 0.9, 1.0)
    for (i, j) in ((0, 0), (15, 0), (0, 15), (15, 15)):
        a[j, i, 3] = 0.0
    return a


def draw_grid(base, grid):
    a = base.copy()
    for j, row in enumerate(grid):
        assert len(row) == 16, row
        for i, ch in enumerate(row):
            if ch != ".":
                r, g, b = ICON_PAL[ch]
                a[j, i] = (r / 255, g / 255, b / 255, 1.0)
    return a


# =========================================================================== 4. aperçus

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
    sc.view_settings.view_transform = "Standard"
    world = bpy.data.worlds.new("w") if not sc.world else sc.world
    sc.world = world
    world.color = (0.36, 0.52, 0.72)
    sc.render.fps = 20
    sc.frame_start, sc.frame_end = 0, TICKS - 1
    return sc


def camera(name, loc, target, lens=40):
    cd = bpy.data.cameras.new(name)
    cd.lens = lens
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    look_at(cam, target)
    return cam


def ground_plane():
    bpy.ops.mesh.primitive_plane_add(size=8, location=(0, 0, 0))
    pl = bpy.context.active_object
    m = bpy.data.materials.new("ground")
    m.diffuse_color = (0.42, 0.55, 0.3, 1)
    pl.data.materials.append(m)
    return pl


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


def contact_sheet(paths, cols, out):
    imgs = [load_rgba(p) for p in paths]
    h, w = imgs[0].shape[:2]
    rows = (len(imgs) + cols - 1) // cols
    sheet = np.zeros((rows * h, cols * w, 4), np.float32)
    sheet[..., 3] = 1
    for k, im in enumerate(imgs):
        r, c = divmod(k, cols)
        y0 = (rows - 1 - r) * h          # tableau de bas en haut (Blender)
        sheet[y0:y0 + h, c * w:(c + 1) * w] = im
    write_rgba(sheet, out)


def zoom_png(arr, scale, out, bg=(0.15, 0.15, 0.2)):
    big = np.repeat(np.repeat(arr, scale, axis=0), scale, axis=1)
    al = big[..., 3:4]
    comp = big.copy()
    comp[..., :3] = big[..., :3] * al + np.array(bg) * (1 - al)
    comp[..., 3] = 1
    write_rgba(np.flipud(comp), out)


# =========================================================================== 5. effets, à régler dans Blender
# Les effets du Galaxy Impact sont dessinés par le jeu (GalaxyFx.java : impact au sol ; GalaxyCasterFx.java : effets du
# lanceur) ; en voici une copie dans la scène, animée sur la même ligne de temps (GalaxyTimeline), pour les voir et les
# régler à la main. Le joueur reste suspendu au sommet (ici à l'origine) : la zone visée est en bas, devant lui
# (FX["distance"] devant, FX["hauteur"] plus bas), et le sol de la scène y est descendu.
# Chaque objet de la collection « Effets » porte « couleur » et « opacite » en propriétés personnalisées (lues par son
# matériau) ; les tailles et les durées sont des images clés. Ne sont pas copiés ici (procéduraux dans le jeu) : les
# éclairs du Roi (HakiLightningRenderer), les débris cubiques, la poussière, les plaques de terrain.
# Palette : Haki #080508 #650009 #FF142D #FF5151 ; impact #FFFDE5 #FFD34D #FF8500 #B84B00.

RADIUS = 30.0      # rayon du dôme (config galaxyImpactRadius)
FX = {
    "hauteur": 22.0, "distance": 12.0,                                               # galaxyImpactHeight, galaxyImpactDistance
    "dome_hauteur_max": 18.0, "dome_montee": 6.0, "dome_plein": 12.0, "dome_fin": 28.0,   # DOME_MAX_H, _GROW, _HOLD, _END
    "dome_couleur": 0xFFFDE5, "dome_opacite": 0.62, "dome_face": 0.42,
    "lisere_couleur": 0xFFD34D, "lisere_force": 0.9, "lisere_taille": 1.025,
    "interieur_couleur": 0xFF8500, "interieur_force": 0.22,
    "onde_couleur": 0xFFD34D, "onde_fin": 24.0,
    "eclat_couleur": 0xFFD34D, "eclat_coeur": 0xFFFDE5, "eclat_fin": 10.0,
    # anneaux d'onde qui suivent le relief : (retard, vitesse en blocs par tick, rayon maximal en fois le rayon du dôme)
    "anneaux": ((0.0, 3.4, 1.3), (3.0, 2.5, 1.17), (7.0, 1.8, 0.95)),
    "centre_fin": 240.0, "lueur_fin": 45.0, "lueur_couleur": 0xFFC890,               # CRACK_END, GLOW_END
    "fissure_vitesse": 5.0, "fissure_portee": 1.3,                                  # CRACK_SPEED, REACH
    "fissure_couleur": 0x0A0707, "fissure_force": 0.97, "suie_couleur": 0x1C1612, "suie_force": 0.3,
    "faille_couleur": 0xFF8500, "faille_force": 0.85, "faille_fin": 80.0,          # lueur des failles (FISSURE_GLOW_END)
    "poing_voile": 0x080508, "poing_halo": 0xFF142D, "poing_coeur": 0xFF5151,
    "bras_anneaux": ((0.45, 0.32), (0.8, 0.45), (1.15, 0.62), (1.6, 0.95)),          # (position le long du bras, rayon)
    "bras_couleurs": (0xFF142D, 0xFF5151),
    "compression": 0xFFFDE5, "compression2": 0xFFD34D, "compression3": 0xFF142D,
    "gerbe": 0xFFD34D, "gerbe2": 0xFF5151, "gerbe_coeur": 0xFFFDE5,
    "cone_anneaux": 10, "cone_rayon_poing": 0.7, "cone_rayon_sol": 9.0, "cone_or": 0xFFD34D, "cone_blanc": 0xFFFDE5,
}


def lin(c):
    """Couleur 0xRRGGBB (sRVB, comme dans le jeu) -> RVB linéaire de Blender."""
    out = []
    for k in (16, 8, 0):
        s = ((c >> k) & 255) / 255
        out.append(s / 12.92 if s <= 0.04045 else ((s + 0.055) / 1.055) ** 2.4)
    return tuple(out)


def fx_props(ob, couleur=None, opacite=1.0, **extra):
    if couleur is not None:
        ob["couleur"] = lin(couleur)
        ob.id_properties_ui("couleur").update(subtype="COLOR", min=0.0, max=1.0)
    ob["opacite"] = float(opacite)
    ob.id_properties_ui("opacite").update(min=0.0, max=1.0)
    for k, v in extra.items():
        ob[k] = float(v)


def keys(ob, path, pts, interp="LINEAR", easing="AUTO"):
    """Images clés (image, valeur) sur ob.<path> ou ob["prop"], chaque clé vers la suivante en <interp>."""
    for f, v in pts:
        if path.startswith('["'):
            ob[path[2:-2]] = float(v)
        else:
            setattr(ob, path, v)
        ob.keyframe_insert(path, frame=f)
    frames = {round(f, 3) for f, _ in pts}
    for fc in fcurves(ob.animation_data.action):
        if fc.data_path == path:
            for kp in fc.keyframe_points:
                if round(kp.co.x, 3) in frames:
                    kp.interpolation = interp
                    kp.easing = easing


def drive(ob, path, expr, **targets):
    """Pilote ob[path] par une expression ; targets : nom de variable -> (objet, chemin de la propriété)."""
    d = ob.driver_add(path).driver
    d.type = "SCRIPTED"
    for name, (tgt, p) in targets.items():
        v = d.variables.new()
        v.name = name
        v.type = "SINGLE_PROP"
        v.targets[0].id = tgt
        v.targets[0].data_path = p
    d.expression = expr


def fx_material(name, image=None, kind="flat"):
    """Matériau d'effet, sans ombre : couleur = propriété « couleur » de l'objet (x texture), opacité = propriété
    « opacite » (x alpha de la texture). kind : flat, shell (coque du dôme : plus opaque vers ses bords, s'efface depuis le
    sommet avec « effacement »), rim (liseré, seulement sur la silhouette), orb (boule floue), ring (anneau doux),
    front (grandes fissures : visibles jusqu'à la distance « front » du centre)."""
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    N, L = nt.nodes.new, nt.links.new

    def attr(n, kind_="OBJECT"):
        a = N("ShaderNodeAttribute")
        a.attribute_type = kind_
        a.attribute_name = n
        return a

    def math(op, a, b=None):
        n = N("ShaderNodeMath")
        n.operation = op
        for k, x in enumerate((a, b)):
            if x is None:
                continue
            if isinstance(x, (int, float)):
                n.inputs[k].default_value = x
            else:
                L(x, n.inputs[k])
        return n.outputs[0]

    color = attr("couleur").outputs["Color"]
    alpha = attr("opacite").outputs["Fac"]
    if image:
        tex = N("ShaderNodeTexImage")
        tex.image = bpy.data.images.load(image, check_existing=True)
        vm = N("ShaderNodeVectorMath")
        vm.operation = "MULTIPLY"
        L(color, vm.inputs[0])
        L(tex.outputs["Color"], vm.inputs[1])
        color = vm.outputs[0]
        alpha = math("MULTIPLY", alpha, tex.outputs["Alpha"])
    if kind in ("shell", "rim", "orb"):
        lw = N("ShaderNodeLayerWeight")
        lw.inputs["Blend"].default_value = 0.5
        edge = lw.outputs["Facing"]
        e2 = math("MULTIPLY", edge, edge)
        if kind == "shell":     # face + (1 - face) * min(1, bord² * 1,6), face = FX["dome_face"]
            fc = FX["dome_face"]
            alpha = math("MULTIPLY", alpha, math("ADD", fc, math("MULTIPLY", 1.0 - fc, math("MINIMUM", 1.0, math("MULTIPLY", e2, 1.6)))))
        elif kind == "rim":     # min(1, bord⁴ * 3)
            alpha = math("MULTIPLY", alpha, math("MINIMUM", 1.0, math("MULTIPLY", math("MULTIPLY", e2, e2), 3.0)))
        else:
            soft = math("SUBTRACT", 1.0, edge)
            alpha = math("MULTIPLY", alpha, math("MULTIPLY", soft, soft))
    if kind in ("shell", "rim", "ring"):
        sep = N("ShaderNodeSeparateXYZ")
        L(N("ShaderNodeTexCoord").outputs["UV"], sep.inputs[0])
        y = sep.outputs["Y"]
        if kind == "ring":
            alpha = math("MULTIPLY", alpha, math("SINE", math("MULTIPLY", y, math_pi := 3.14159265)))
        else:                   # s'efface depuis le sommet : clamp((1 - effacement) * 1,7 - (1 - v) * 0,7), v = 1 - uv.y
            fade = attr("effacement").outputs["Fac"]
            f = math("SUBTRACT", math("MULTIPLY", math("SUBTRACT", 1.0, fade), 1.7), math("MULTIPLY", y, 0.7))
            alpha = math("MULTIPLY", alpha, math("MAXIMUM", 0.0, math("MINIMUM", 1.0, f)))
    if kind == "front":
        alpha = math("MULTIPLY", alpha, math("LESS_THAN", attr("dist", "GEOMETRY").outputs["Fac"], attr("front").outputs["Fac"]))
    em = N("ShaderNodeEmission")
    L(color, em.inputs["Color"])
    mix = N("ShaderNodeMixShader")
    L(alpha, mix.inputs[0])
    L(N("ShaderNodeBsdfTransparent").outputs[0], mix.inputs[1])
    L(em.outputs[0], mix.inputs[2])
    L(mix.outputs[0], N("ShaderNodeOutputMaterial").inputs["Surface"])
    try:
        m.surface_render_method = "BLENDED"
    except AttributeError:
        m.blend_method = "BLEND"
    return m


def fx_mesh(coll, name, verts, faces, uvs=None, attrs=None, mat=None, parent=None, loc=(0, 0, 0)):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
    if uvs is not None:
        uvl = mesh.uv_layers.new(name="UV")
        for poly in mesh.polygons:
            for li in poly.loop_indices:
                uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    for an, vals in (attrs or {}).items():
        at = mesh.attributes.new(an, "FLOAT", "POINT")
        at.data.foreach_set("value", vals)
    if mat:
        mesh.materials.append(mat)
    ob = bpy.data.objects.new(name, mesh)
    coll.objects.link(ob)
    ob.parent = parent
    ob.location = loc
    return ob


def fx_empty(coll, name, parent=None, loc=(0, 0, 0)):
    ob = bpy.data.objects.new(name, None)
    ob.empty_display_type = "SPHERE"
    ob.empty_display_size = 0.3
    coll.objects.link(ob)
    ob.parent = parent
    ob.location = loc
    return ob


def hemisphere(slices=48, stacks=14):
    """Demi-sphère de rayon et de hauteur 1, comme dans le jeu : u fait le tour (x 3), v du sommet (0) au sol (1)."""
    verts, uvs, faces = [], [], []
    for j in range(stacks + 1):
        v = j / stacks
        phi = v * math.pi / 2
        for i in range(slices + 1):
            u = i / slices
            th = u * 2 * math.pi
            verts.append((math.cos(th) * math.sin(phi), math.sin(th) * math.sin(phi), math.cos(phi)))
            uvs.append((u * 3, 1 - v))
    w = slices + 1
    for j in range(stacks):
        for i in range(slices):
            a = j * w + i
            faces.append((a, a + w, a + w + 1, a + 1))
    return verts, faces, uvs


def ring(r0, r1, n=96):
    verts, uvs, faces = [], [], []
    for i in range(n + 1):
        th = i / n * 2 * math.pi
        for k, rr in enumerate((r0, r1)):
            verts.append((math.cos(th) * rr, math.sin(th) * rr, 0.0))
            uvs.append((i / n * 8, k))
    for i in range(n):
        a = 2 * i
        faces.append((a, a + 2, a + 3, a + 1))
    return verts, faces, uvs


def quad(hw=1.0, hh=1.0):
    return [(-hw, -hh, 0), (hw, -hh, 0), (hw, hh, 0), (-hw, hh, 0)], [(0, 1, 2, 3)], [(0, 0), (1, 0), (1, 1), (0, 1)]


def sphere(coll, name, mat, parent, size):
    import bmesh
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=24, v_segments=12, radius=1.0)
    mesh = bpy.data.meshes.new(name)
    bm.to_mesh(mesh)
    bm.free()
    mesh.shade_smooth()
    mesh.materials.append(mat)
    ob = bpy.data.objects.new(name, mesh)
    coll.objects.link(ob)
    ob.parent = parent
    ob.scale = (size, size, size)
    return ob


def fissure_paths(radius, reach, seed=7):
    """Grandes fissures en étoile (même construction que GalaxyFx.buildFissures) : listes de points (x, y, demi-largeur)."""
    import random
    r = random.Random(seed)
    out = []

    def grow(x, y, base, length, w, depth):
        pts = [(x, y, w)]
        done = 0.0
        while done < length - 0.01:
            seg = min(1.5 + r.random() * 2.2, length - done)
            a = base + r.gauss(0, 1) * 0.38
            x += math.cos(a) * seg
            y += math.sin(a) * seg
            done += seg
            base = base * 0.72 + a * 0.28
            f = done / length
            wf = w * (1 - 0.8 * f)
            pts.append((x, y, wf))
            if depth < 2 and f < 0.8 and r.random() < (0.2 if depth == 0 else 0.1):
                side = (1 if r.random() < 0.5 else -1) * (0.45 + r.random() * 0.5)
                grow(x, y, a + side, (length - done) * (0.35 + 0.35 * r.random()), wf * 0.7, depth + 1)
        out.append(pts)

    spin = r.random() * 2 * math.pi
    k = 10 + r.randrange(3)
    for i in range(k):
        a = spin + (i + (r.random() - 0.5) * 0.5) / k * 2 * math.pi
        start = radius * (0.1 + 0.1 * r.random())
        end = reach * (0.72 + 0.28 * r.random())
        grow(math.cos(a) * start, math.sin(a) * start, a, end - start, 0.52 + 0.26 * r.random(), 0)
    return out


def fissure_strips(paths, widen, z):
    verts, uvs, faces, dist = [], [], [], []
    for pts in paths:
        u = 0.0
        for i, (x, y, w) in enumerate(pts):
            a, b = pts[max(0, i - 1)], pts[min(len(pts) - 1, i + 1)]
            dx, dy = b[0] - a[0], b[1] - a[1]
            ln = math.hypot(dx, dy) or 1.0
            sx, sy = -dy / ln, dx / ln
            if i:
                u += math.hypot(x - pts[i - 1][0], y - pts[i - 1][1]) / 2
            base = len(verts)
            verts += [(x + sx * w * widen, y + sy * w * widen, z), (x - sx * w * widen, y - sy * w * widen, z)]
            uvs += [(u, 1.0), (u, 0.0)]
            dist += [math.hypot(x, y)] * 2
            if i:
                faces.append((base - 2, base, base + 1, base - 1))
    return verts, faces, uvs, dist


def wave(t):
    """Avancement de l'onde de pression (GalaxyTimeline.wave) : 0 au poing, 1 au sol."""
    s = min(1.0, max(0.0, (t - TL["WAVE"]) / (T_IMPACT - TL["WAVE"])))
    return s * s * (1.6 - 0.6 * s)


def build_effects(sc, joints, track_cam):
    """Collection « Effets » : copie des effets du jeu, à régler dans Blender (voir l'en-tête de la section)."""
    coll = bpy.data.collections.new("Effets")
    sc.collection.children.link(coll)
    tex = {n: os.path.join(FX_DIR, n + ".png") for n in ("dome", "crack", "crack_glow", "flash", "orb", "rays", "fissure")}
    I, R = T_IMPACT, RADIUS
    H = min(FX["dome_hauteur_max"], R * 0.6)
    W, REL = TL["WAVE"], T_RELEASE
    # le joueur regarde vers -y (vue 3/4 avant des aperçus) : la zone visée est devant lui, en bas
    center = Vector((0.0, -FX["distance"], -FX["hauteur"]))

    def billboard(ob):
        c = ob.constraints.new("TRACK_TO")
        c.target = track_cam
        c.track_axis = "TRACK_Z"
        c.up_axis = "UP_Y"

    def oriented(ob, axis):
        ob.rotation_mode = "QUATERNION"
        ob.rotation_quaternion = Vector(axis).normalized().to_track_quat("Z", "Y")

    # poing droit (repère du bras) et ses positions aux moments clés
    hand = bpy.data.objects.new("poing", None)
    sc.collection.objects.link(hand)
    hand.parent = joints["right_arm"]
    hand.location = FIST
    hand.empty_display_size = 0.1

    def fist_at(t):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        return hand.matrix_world.translation.copy()

    fist_wave, fist_release = fist_at(W), fist_at(REL)
    sc.frame_set(0)

    # ---- dôme blanc et doré, en partie transparent : monte en DOME_GROW, plein jusqu'à DOME_HOLD, s'efface depuis le sommet
    v, f, uv = hemisphere()
    dome = fx_mesh(coll, "fx_dome", v, f, uv, mat=fx_material("fx_dome", tex["dome"], "shell"), loc=center)
    fx_props(dome, FX["dome_couleur"], 0.0, effacement=0.0)
    keys(dome, "scale", [(I, (0.05 * R, 0.05 * R, 0.05 * H)), (I + FX["dome_montee"], (R, R, H))], "CUBIC", "EASE_OUT")
    keys(dome, '["opacite"]', [(I, 0.0), (I + 1.2, FX["dome_opacite"])])
    keys(dome, '["effacement"]', [(I + FX["dome_plein"], 0.0), (I + FX["dome_fin"], 1.0)])
    for name, col, size, force in (("fx_lisere", FX["lisere_couleur"], FX["lisere_taille"], FX["lisere_force"]),
                                   ("fx_dome_interieur", FX["interieur_couleur"], 0.97, FX["interieur_force"])):
        rim = fx_mesh(coll, name, v, f, uv, mat=fx_material(name, tex["dome"], "rim"), parent=dome)
        rim.scale = (size, size, size)
        fx_props(rim, col, 0.0, effacement=0.0, force=force)
        drive(rim, '["opacite"]', "o * k / %.3f" % FX["dome_opacite"], o=(dome, '["opacite"]'), k=(rim, '["force"]'))
        drive(rim, '["effacement"]', "e", e=(dome, '["effacement"]'))

    # ---- onde dorée au pied du dôme (même rayon que lui)
    v, f, uv = ring(0.92, 1.12)
    foot = fx_mesh(coll, "fx_onde", v, f, uv, mat=fx_material("fx_onde", None, "ring"), loc=center + Vector((0, 0, 0.12)))
    fx_props(foot, FX["onde_couleur"], 0.0)
    cs = foot.constraints.new("COPY_SCALE")
    cs.target = dome
    cs.use_z = False
    keys(foot, '["opacite"]', [(I - 0.5, 0.0), (I, 1.0), (I + FX["onde_fin"], 0.0)])

    # ---- anneaux d'onde blancs et dorés qui s'élargissent (dans le jeu, ils épousent le relief)
    for k, (delay, speed, reach) in enumerate(FX["anneaux"]):
        v, f, uv = ring(0.94, 1.0)
        rg = fx_mesh(coll, f"fx_anneau_{k}", v, f, uv, mat=fx_material(f"fx_anneau_{k}", None, "ring"),
                     loc=center + Vector((0, 0, 0.14 + 0.01 * k)))
        fx_props(rg, FX["eclat_coeur"] if k % 2 == 0 else FX["onde_couleur"], 0.0)
        rmax = R * reach
        t1 = I + delay + rmax / speed
        keys(rg, "scale", [(I + delay, (1.0, 1.0, 1.0)), (t1, (rmax, rmax, 1.0))])
        keys(rg, '["opacite"]', [(I + delay - 0.5, 0.0), (I + delay, 0.95), (t1, 0.0)])

    # ---- éclat blanc et doré au point d'impact
    for name, col, k in (("fx_eclat", FX["eclat_couleur"], 1.0), ("fx_eclat_coeur", FX["eclat_coeur"], 0.55)):
        v, f, uv = quad()
        fl = fx_mesh(coll, name, v, f, uv, mat=fx_material(name, tex["flash"]), loc=center + Vector((0, 0, 1.5 + k * 0.01)))
        billboard(fl)
        fx_props(fl, col, 0.0)
        e = FX["eclat_fin"]
        keys(fl, "scale", [(I, (0.35 * R * k,) * 3), (I + e, ((0.35 + 0.1 * e) * R * k,) * 3)])
        keys(fl, '["opacite"]', [(I - 0.5, 0.0), (I, 1.0), (I + e, 0.0)])

    # ---- centre fendu en étoile (fond sombre + lueur orange), s'ouvre en 5 ticks
    cr = min(R * 0.4, 12.0)
    end = FX["centre_fin"]
    v, f, uv = quad()
    crack = fx_mesh(coll, "fx_centre", v, f, uv, mat=fx_material("fx_centre", tex["crack"]), loc=center + Vector((0, 0, 0.03)))
    fx_props(crack, 0xFFFFFF, 0.0)
    keys(crack, "scale", [(I, (0.25 * cr, 0.25 * cr, 1.0)), (I + 5, (cr, cr, 1.0))], "QUAD", "EASE_OUT")
    keys(crack, '["opacite"]', [(I - 0.5, 0.0), (I, 1.0), (I + end - 60, 1.0), (I + end, 0.0)])
    glow = fx_mesh(coll, "fx_centre_lueur", v, f, uv, mat=fx_material("fx_centre_lueur", tex["crack_glow"]),
                   loc=center + Vector((0, 0, 0.045)))
    fx_props(glow, FX["lueur_couleur"], 0.0)
    cs = glow.constraints.new("COPY_SCALE")
    cs.target = crack
    keys(glow, '["opacite"]', [(I - 0.5, 0.0), (I, 1.0), (I + 12, 1.0), (I + FX["lueur_fin"], 0.0)])

    # ---- grandes fissures : filent du centre à CRACK_SPEED blocs par tick, rougeoient (orange) puis restent noires
    reach = R * FX["fissure_portee"]
    paths = fissure_paths(R, reach)
    t_front = I + (reach - 3.0) / FX["fissure_vitesse"]
    layers = (("fx_fissures", 1.0, 0.05, FX["fissure_couleur"], tex["fissure"], FX["fissure_force"], end),
              ("fx_fissures_suie", 2.4, 0.035, FX["suie_couleur"], tex["fissure"], FX["suie_force"], end),
              ("fx_failles_lueur", 0.8, 0.065, FX["faille_couleur"], None, FX["faille_force"], FX["faille_fin"]))
    for name, widen, z, col, img, force, fin in layers:
        v, f, uv, dist = fissure_strips(paths, widen, z)
        ob = fx_mesh(coll, name, v, f, uv, {"dist": dist}, fx_material(name, img, "front"), loc=center)
        fx_props(ob, col, 0.0, front=0.0)
        keys(ob, '["front"]', [(I, 3.0), (t_front, reach)])
        hold = min(fin - 60, 20.0) if fin < end else fin - 60
        keys(ob, '["opacite"]', [(I - 0.5, 0.0), (I, force), (I + hold, force), (I + fin, 0.0)])

    # ---- énergie sur le poing (voile noir du Haki des Rois, halo rouge, cœur clair) : grossit de APEX à PEAK
    orb = fx_empty(coll, "fx_poing")
    cl = orb.constraints.new("COPY_LOCATION")
    cl.target = hand
    orb["charge"] = 0.0
    orb["visible"] = 1.0
    keys(orb, "scale", [(T_APEX - 2, (0.14,) * 3), (T_PEAK, (0.5,) * 3)])
    keys(orb, '["charge"]', [(T_APEX - 2, 0.0), (T_PEAK, 1.0)])
    keys(orb, '["visible"]', [(0, 0.0), (T_APEX - 2, 1.0), (I + 3, 0.0)], "CONSTANT")
    for name, col, size, force, use_charge in (("fx_poing_voile", FX["poing_voile"], 2.2, 0.7, True),
                                               ("fx_poing_halo", FX["poing_halo"], 1.3, 0.85, False),
                                               ("fx_poing_coeur", FX["poing_coeur"], 0.55, 0.9, False)):
        ob = sphere(coll, name, fx_material(name, None, "orb"), orb, size)
        fx_props(ob, col, 0.0, force=force)
        if use_charge:
            drive(ob, '["opacite"]', "k * c * v", k=(ob, '["force"]'), c=(orb, '["charge"]'), v=(orb, '["visible"]'))
        else:
            drive(ob, '["opacite"]', "k * v", k=(ob, '["force"]'), v=(orb, '["visible"]'))

    # ---- anneaux rouges autour du bras armé (pression maximale), qui tournent ; suivent le bras
    arm = joints["right_arm"]
    arm_scale = arm.matrix_world.to_scale().x or 1.0
    for k, (at, size) in enumerate(FX["bras_anneaux"]):
        v, f, uv = ring(0.7, 1.0, 48)
        rg = fx_mesh(coll, f"fx_bras_anneau_{k}", v, f, uv, mat=fx_material(f"fx_bras_anneau_{k}", None, "ring"), parent=arm,
                     loc=FIST * at)
        oriented(rg, FIST)
        rg.scale = (size / arm_scale,) * 3
        fx_props(rg, FX["bras_couleurs"][k % 2], 0.0)
        keys(rg, '["opacite"]', [(T_PEAK - 2, 0.0), (T_PEAK + 1, 0.9), (REL - 1, 0.9), (REL + 1, 0.0)])

    # ---- libération : anneau de compression autour du poing, gerbe de lumière blanche et dorée
    down = (center - fist_release).normalized()
    for name, col, r0, r1, off, force in (("fx_compression", FX["compression"], 0.4, 7.5, 0.0, 0.95),
                                          ("fx_compression2", FX["compression2"], 0.3, 4.5, 1.2, 0.8),
                                          ("fx_compression3", FX["compression3"], 0.2, 2.6, -0.6, 0.7)):
        v, f, uv = ring(0.75, 1.0)
        rg = fx_mesh(coll, name, v, f, uv, mat=fx_material(name, None, "ring"), loc=fist_release + down * off)
        oriented(rg, down)
        fx_props(rg, col, 0.0)
        keys(rg, "scale", [(REL, (r0,) * 3), (REL + 6, (r1,) * 3)], "CUBIC", "EASE_OUT")
        keys(rg, '["opacite"]', [(REL - 0.5, 0.0), (REL, force), (REL + 6, 0.0)])
    for name, img, col, size, force in (("fx_gerbe", "rays", FX["gerbe"], 1.0, 1.0), ("fx_gerbe2", "rays", FX["gerbe2"], 0.6, 0.9),
                                        ("fx_gerbe_coeur", "orb", FX["gerbe_coeur"], 0.3, 1.0)):
        v, f, uv = quad()
        ob = fx_mesh(coll, name, v, f, uv, mat=fx_material(name, tex[img]), loc=fist_release)
        billboard(ob)
        fx_props(ob, col, 0.0)
        keys(ob, "scale", [(REL, (6.0 * size,) * 3), (REL + 1, (11.0 * size,) * 3)])
        keys(ob, '["opacite"]', [(REL - 0.5, 0.0), (REL, force), (REL + 1, force), (REL + 5, 0.0)])

    # ---- onde de pression : cône d'anneaux (or dehors, blanc dedans) du poing jusqu'au sol
    axis = center - fist_wave
    n = FX["cone_anneaux"]
    rp, rs = FX["cone_rayon_poing"], FX["cone_rayon_sol"]
    for i in range(1, n + 1):
        fi = i / n
        t_in = next((W + s / 20.0 for s in range(0, (I - W) * 20 + 1) if wave(W + s / 20.0) >= fi - 0.03), I)
        r = rp + (rs - rp) * fi
        for name, col, a, b, force in ((f"fx_cone_or_{i}", FX["cone_or"], 0.8, 1.0, 0.9), (f"fx_cone_blanc_{i}", FX["cone_blanc"], 0.62, 0.82, 0.85)):
            v, f, uv = ring(a, b, 48)
            rg = fx_mesh(coll, name, v, f, uv, mat=fx_material(name, None, "ring"), loc=fist_wave + axis * fi)
            oriented(rg, axis)
            rg.scale = (r, r, 1.0)
            fx_props(rg, col, 0.0)
            keys(rg, '["opacite"]', [(t_in - 0.5, 0.0), (t_in, force), (I, force * max(0.15, 1 - (1 - fi) * 1.4)), (I + 4, 0.0)])
    return center


def main():
    sc = setup_scene()
    import glob
    for old in glob.glob(os.path.join(OUT, "galaxy_key_*.png")) + glob.glob(os.path.join(FRAMES, "f_*.png")):
        os.remove(old)

    # ---- textures et logos
    save(tex_dome(), os.path.join(FX_DIR, "dome.png"))
    crack, crack_glow = tex_crack()
    save(crack, os.path.join(FX_DIR, "crack.png"))
    save(crack_glow, os.path.join(FX_DIR, "crack_glow.png"))
    save(tex_flash(), os.path.join(FX_DIR, "flash.png"))
    save(tex_orb(), os.path.join(FX_DIR, "orb.png"))
    rays = tex_rays()
    save(rays, os.path.join(FX_DIR, "rays.png"))
    fissure = tex_fissure()
    save(fissure, os.path.join(FX_DIR, "fissure.png"))
    zoom_png(rays, 2, os.path.join(OUT, "galaxy_rays.png"), bg=(0.05, 0.05, 0.05))
    black = np.concatenate([fissure] * 3, axis=1)   # telle qu'en jeu : teintée en noir, sur l'herbe
    black[..., 0:3] = 0.04
    zoom_png(black, 4, os.path.join(OUT, "galaxy_fissure.png"), bg=(0.45, 0.6, 0.35))
    icons = []
    for k in range(3):   # galaxy_3 (Galaxy Impact) : médaillon 64 x 64 de tools/galaxy/MakeGalaxyIcon.java
        ic = draw_grid(space_background(k + 3), GLYPHS[k])
        save(ic, os.path.join(ICON_DIR, f"galaxy_{k}.png"))
        icons.append(ic)
    scroll = draw_grid(np.zeros((16, 16, 4), np.float32), SCROLL)
    save(scroll, ITEM_TEX)
    zoom_png(np.concatenate(icons + [scroll], axis=1), 12, os.path.join(OUT, "galaxy_logos.png"))
    zoom_png(crack, 2, os.path.join(OUT, "galaxy_crack.png"), bg=(0.45, 0.6, 0.35))
    zoom_png(crack_glow, 2, os.path.join(OUT, "galaxy_crack_glow.png"), bg=(0.05, 0.05, 0.05))
    zoom_png(tex_dome(), 3, os.path.join(OUT, "galaxy_dome.png"))
    print("[galaxy] textures et logos écrits")

    # ---- animation
    skin_path = os.path.join(OUT, "galaxy_preview_skin.png")
    save(preview_skin(), skin_path)
    root, rig, torso, joints = build_rig(skin_path)
    key_rig(rig, torso, joints)
    rows = sample(root, joints)
    write_anim_java(rows)
    print(f"[galaxy] animation : {len(rows)} ticks -> {ANIM_JAVA}")

    # ---- aperçus : planche de l'animation (3/4 avant) et images clés sous deux angles
    ground = ground_plane()
    cam = camera("c_tq", (3.2, -4.4, 2.0), (0, 0, 0.95), lens=40)
    side = camera("c_side", (5.5, 0.4, 1.3), (0, 0, 0.9), lens=40)
    sc.render.resolution_x, sc.render.resolution_y = 360, 360
    frames = []
    for t in range(0, TICKS, 3):
        sc.frame_set(t)
        sc.camera = cam
        p = os.path.join(FRAMES, f"f_{t:03d}.png")
        sc.render.filepath = p
        bpy.ops.render.render(write_still=True)
        frames.append(p)
    contact_sheet(frames, 6, os.path.join(OUT, "galaxy_impact_planche.png"))
    key_paths = []
    for t in (5, T_LAUNCH + 6, T_CONC, T_PEAK + 4, T_STRIKE + 2, T_RELEASE, T_IMPACT + 6, T_DESCENT + 8, T_LAND + 2, TICKS - 1):
        for name, c in (("tq", cam), ("side", side)):
            sc.frame_set(t)
            sc.camera = c
            p = os.path.join(OUT, f"galaxy_key_{t:02d}_{name}.png")
            sc.render.filepath = p
            bpy.ops.render.render(write_still=True)
            key_paths.append(p)
    contact_sheet(key_paths, 2, os.path.join(OUT, "galaxy_impact_cles.png"))

    # ---- effets (collection « Effets ») : le joueur suspendu, le sol de la scène descendu sous lui, vue en matériaux
    center = build_effects(sc, joints, cam)
    ground.location.z = center.z
    ground.scale = (14.0, 14.0, 1.0)
    for scr in bpy.data.screens:
        for area in scr.areas:
            if area.type == "VIEW_3D":
                for sp in area.spaces:
                    if sp.type == "VIEW_3D":
                        sp.clip_end = 2000.0
                        try:   # en arrière-plan (-b), Blender refuse ce mode : dans Blender, touche Z > Material Preview
                            sp.shading.type = "MATERIAL"
                        except TypeError:
                            pass
    sc.frame_set(T_IMPACT + 4)
    print(f"[galaxy] effets : {len(bpy.data.collections['Effets'].objects)} objets")
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "galaxy_impact.blend"))
    print("[galaxy] terminé")


main()
