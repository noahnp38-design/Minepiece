"""Fichiers .blend des effets du Sanzen Sekai et leurs aperçus (EEVEE).

Lancement : blender -b --factory-startup --python sz_fx_blends.py [-- --no-render]

Chaque fichier part de blend/sanzen_sekai_animation.blend (rig, peau et vrais sabres animés) et ajoute la géométrie des
effets IMAGE PAR IMAGE (un objet par image, visible seulement à cette image), calculée avec les mêmes formules que le jeu
(src/client/java/minepiece/noah/client/sword/tech/FxSanzen.java et la traînée de SwordFx) à partir des vraies positions
des lames du rig, et les textures générées par sz_textures.py (src/client/resources/assets/minepiece/textures/fx/sword/sanzen) :
  sword_windmill_trail.blend  traînées des lames (moulinet, charge, coupe) + disques du vortex (images 30-176)
  triple_slash_arc.blend      les trois grands arcs de coupe (images 157-217), valeurs de la fiche sanzen_sekai.json
  wind_pressure_ring.blend    les deux ondes de pression (images 162-200)
  sanzen_impact.blend         éclat d'impact, étincelles (lames croisées 153, impact 162) ; halo du Haki des Rois dans
                              la collection « haki_rois » (cachée au rendu)
  ground_debris.blend         poussière au sol (départ 111, foulées, impact, freinage) et débris projetés
Aperçus : tools/blender/out/sanzen_sekai/fx/<fichier>_<image>.png et planche_<fichier>.png.
Repère du jeu : tick = image / 3 ; (avant, droite, haut) du perso = Blender (-Y, -X, +Z).
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))

import bpy                    # noqa: E402
import numpy as np            # noqa: E402
from mathutils import Vector  # noqa: E402

import sz_rig as R            # noqa: E402
import sz_export as X         # noqa: E402
import sz_render as RD        # noqa: E402
import sword_preview as rs    # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ANIM = os.path.join(HERE, "blend", "sanzen_sekai_animation.blend")
TEX = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures", "fx", "sword", "sanzen")
FICHE = os.path.join(ROOT, "src", "main", "resources", "assets", "minepiece", "sword_tech", "sanzen_sekai.json")
OUT = os.path.join(ROOT, "tools", "blender", "out", "sanzen_sekai", "fx")
SUB = 4   # échantillons de lame par image (le jeu en note un par image rendue)

NORMAL = dict(core=(1, 1, 1), light=(0.81, 0.86, 0.91), glow=(0.56, 0.81, 1.0), steel=(0.27, 0.49, 0.66), night=(0.09, 0.17, 0.28))


def sm(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def fru(f, r, u):
    """(avant, droite, haut) du perso -> Blender."""
    return Vector((-r, -f, u))


# ---------------------------------------------------------------------------------------------------- scène

class Scene:
    def __init__(self):
        bpy.ops.wm.open_mainfile(filepath=ANIM)
        self.sc = bpy.context.scene
        self.arm = bpy.data.objects[R.ARM]
        self.root = {}
        self.samples = []   # (tick, [(garde, pointe) x 3]) Blender, course comprise
        for f in range(0, 211):
            for s in range(SUB):
                sub = s / SUB
                if f == 210 and s:
                    break
                self.sc.frame_set(f, subframe=sub)
                rt = self.arm.matrix_world @ self.arm.pose.bones["root"].head
                if s == 0:
                    self.root[f] = rt.copy()
                D = X.deforms(self.arm)
                bl = X.blades_blender(D)
                self.samples.append(((f + sub) / 3.0, [(R.bl(b) + rt, R.bl(t) + rt) for b, t in bl]))
        self.sc.frame_set(0)
        self.fiche = json.load(open(FICHE, encoding="utf-8"))

    def root_at(self, f):
        f = max(0, min(210, f))
        i = int(math.floor(f))
        a, b = self.root[i], self.root[min(210, i + 1)]
        return a + (b - a) * (f - i)

    def fx(self, type_):
        return [o for o in self.fiche["fx"] if o.get("type") == type_]


# ---------------------------------------------------------------------------------------------------- matériaux, maillages

_MATS = {}


def fx_mat(name):
    """Émission texturée, couleur et alpha par sommet (attribut Col), mélange translucide (comme RenderTypes.eyes)."""
    if name in _MATS:
        return _MATS[name]
    mat = bpy.data.materials.new("fx_" + name)
    mat.use_nodes = True
    nt = mat.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(os.path.join(TEX, name + ".png"), check_existing=True)
    tex.image.alpha_mode = "STRAIGHT"
    col = nt.nodes.new("ShaderNodeVertexColor")
    col.layer_name = "Col"
    mulc = nt.nodes.new("ShaderNodeMix")
    mulc.data_type = "RGBA"
    mulc.blend_type = "MULTIPLY"
    mulc.inputs["Factor"].default_value = 1.0
    sock = lambda socks, ident: next(s for s in socks if s.identifier == ident)   # noqa: E731
    nt.links.new(tex.outputs["Color"], sock(mulc.inputs, "A_Color"))
    nt.links.new(col.outputs["Color"], sock(mulc.inputs, "B_Color"))
    mula = nt.nodes.new("ShaderNodeMath")
    mula.operation = "MULTIPLY"
    nt.links.new(tex.outputs["Alpha"], mula.inputs[0])
    nt.links.new(col.outputs["Alpha"], mula.inputs[1])
    em = nt.nodes.new("ShaderNodeEmission")
    em.inputs["Strength"].default_value = 1.6
    nt.links.new(sock(mulc.outputs, "Result_Color"), em.inputs["Color"])
    tr = nt.nodes.new("ShaderNodeBsdfTransparent")
    mix = nt.nodes.new("ShaderNodeMixShader")
    nt.links.new(mula.outputs[0], mix.inputs[0])
    nt.links.new(tr.outputs[0], mix.inputs[1])
    nt.links.new(em.outputs[0], mix.inputs[2])
    nt.links.new(mix.outputs[0], out.inputs["Surface"])
    if hasattr(mat, "surface_render_method"):
        mat.surface_render_method = "BLENDED"
    else:
        mat.blend_method = "BLEND"
    mat.use_backface_culling = False
    _MATS[name] = mat
    return mat


class Mesh:
    """Quadrilatères (sommets, uv, couleur RGBA) rangés par matériau."""

    def __init__(self):
        self.verts, self.faces, self.uvs, self.cols, self.mats = [], [], [], [], []
        self.names = []

    def quad(self, mat, pts, uvs, cols):
        if mat not in self.names:
            self.names.append(mat)
        i = len(self.verts)
        self.verts += [tuple(p) for p in pts]
        self.faces.append((i, i + 1, i + 2, i + 3))
        self.uvs.append(uvs)
        self.cols.append(cols)
        self.mats.append(self.names.index(mat))

    def build(self, name, coll):
        if not self.faces:
            return None
        me = bpy.data.meshes.new(name)
        me.from_pydata(self.verts, [], self.faces)
        uv = me.uv_layers.new(name="UVMap")
        ca = me.color_attributes.new("Col", "FLOAT_COLOR", "CORNER")
        for fi, poly in enumerate(me.polygons):
            poly.material_index = self.mats[fi]
            for k, li in enumerate(poly.loop_indices):
                uv.data[li].uv = self.uvs[fi][k]
                ca.data[li].color = self.cols[fi][k]
        for n in self.names:
            me.materials.append(fx_mat(n))
        ob = bpy.data.objects.new(name, me)
        coll.objects.link(ob)
        return ob


def show_only(ob, f):
    """Objet visible seulement à l'image f."""
    for fr, hide in ((f - 1, True), (f, False), (f + 1, True)):
        ob.hide_render = hide
        ob.hide_viewport = hide
        ob.keyframe_insert("hide_render", frame=fr)
        ob.keyframe_insert("hide_viewport", frame=fr)
    ob.hide_render = ob.hide_viewport = True


def collection(name, parent=None):
    c = bpy.data.collections.new(name)
    (parent or bpy.context.scene.collection).children.link(c)
    return c


def rgba(c, a):
    return (c[0], c[1], c[2], max(0.0, min(1.0, a)))


def frame_v(k):
    """Image k (0..3) d'une texture de 4 images empilées (v Blender : 1 = haut de l'image)."""
    k %= 4
    return 1 - (k / 4 + 0.004), 1 - ((k + 1) / 4 - 0.004)


def billboard(m, mat, c, half, cam, color, roll=0.0, uv=(0, 0, 1, 1)):
    d = (cam - c).normalized()
    right = d.cross(Vector((0, 0, 1)))
    if right.length < 1e-6:
        right = Vector((1, 0, 0))
    right.normalize()
    up = right.cross(d).normalized()
    cr, sr = math.cos(roll), math.sin(roll)
    r2, u2 = right * cr + up * sr, -right * sr + up * cr
    u0, v0, u1, v1 = uv
    pts = [c - r2 * half - u2 * half, c + r2 * half - u2 * half, c + r2 * half + u2 * half, c - r2 * half + u2 * half]
    m.quad(mat, pts, [(u0, 1 - v1), (u1, 1 - v1), (u1, 1 - v0), (u0, 1 - v0)], [color] * 4)


def line(m, mat, a, b, wa, wb, ca, cb, cam, v0=0.0, v1=1.0):
    d = b - a
    side = d.cross(((a + b) * 0.5) - cam)
    if side.length < 1e-8:
        return
    side.normalize()
    sa, sb = side * (wa / 2), side * (wb / 2)
    m.quad(mat, [a - sa, b - sb, b + sb, a + sa], [(0, v0), (1, v0), (1, v1), (0, v1)], [ca, cb, cb, ca])


# ---------------------------------------------------------------------------------------------------- effets (portage)

def trail_geom(S, m, k, now, start, end, length, wmul, tex):
    pts = [(t, b[k]) for t, b in S.samples if start - 0.01 <= t <= end + 0.5 and 0 <= now - t <= length]
    if len(pts) < 2:
        return
    n = len(pts)
    v0, v1 = frame_v(int(now * 2))
    glow = NORMAL["light"]
    for i in range(n - 1):
        (ta, (ga, pa)), (tb, (gb, pb)) = pts[i], pts[i + 1]
        aa, ab = 1 - (now - ta) / length, 1 - (now - tb) / length
        ba, bb = ga + (pa - ga) * 0.28, gb + (pb - gb) * 0.28
        m.quad(tex, [ba, bb, pb, pa], [(i / (n - 1), v0), ((i + 1) / (n - 1), v0), ((i + 1) / (n - 1), v1), (i / (n - 1), v1)],
               [rgba(glow, aa * 0.85), rgba(glow, ab * 0.85), rgba(glow, ab * 0.85), rgba(glow, aa * 0.85)])


def vortex_geom(S, m, k, now, env):
    hist = [(t, b[k]) for t, b in S.samples if 0 <= now - t <= 3.0][::-1]
    pts, total, prev = [], 0.0, None
    for t, (g, p) in hist:
        d = p - g
        if prev is not None:
            total += prev.angle(d)
        prev = d
        pts.append((t, g, d))
        if total > 2 * math.pi:
            break
    if len(pts) < 4:
        return
    dt = pts[0][0] - pts[-1][0]
    if dt < 0.05:
        return
    omega = total / dt
    inten = env * sm((omega - 0.5) / 1.6)
    if inten < 0.02:
        return
    n = Vector((0, 0, 0))
    for i in range(len(pts) - 1, 0, -1):
        n += pts[i][2].cross(pts[i - 1][2])
    if n.length < 1e-8:
        return
    n.normalize()
    h = sum(d.dot(n) for _, _, d in pts) / len(pts)
    rho = sum((d - n * d.dot(n)).length for _, _, d in pts) / len(pts)
    p1 = (pts[0][2] - n * pts[0][2].dot(n)).normalized()
    p2 = n.cross(p1)
    hub = pts[0][1]

    def cone(th, r, along):
        return hub + p1 * (math.cos(th) * r) + p2 * (math.sin(th) * r) + n * along

    seg = 40
    v0, v1 = frame_v(k + int(now * 3))
    for i in range(seg):
        b0, b1 = i / seg, (i + 1) / seg
        o0, o1 = cone(-b0 * 2 * math.pi, 1.04 * rho, 1.04 * h), cone(-b1 * 2 * math.pi, 1.04 * rho, 1.04 * h)
        i0, i1 = cone(-b0 * 2 * math.pi, 0.16 * rho, 0.16 * h), cone(-b1 * 2 * math.pi, 0.16 * rho, 0.16 * h)
        a0, a1 = inten * 0.85 * (1 - b0 * 0.6), inten * 0.85 * (1 - b1 * 0.6)
        m.quad("rotating_slash", [i0, i1, o1, o0], [(b0, v0), (b1, v0), (b1, v1), (b0, v1)],
               [rgba(NORMAL["light"], a0), rgba(NORMAL["light"], a1), rgba(NORMAL["core"], a1), rgba(NORMAL["core"], a0)])
    scroll = now * 0.07 * (1 if k == 0 else -1)
    for i in range(seg):
        t0, t1 = i / seg * 2 * math.pi, (i + 1) / seg * 2 * math.pi
        o0, o1 = cone(t0, 1.1 * rho, 1.1 * h), cone(t1, 1.1 * rho, 1.1 * h)
        i0, i1 = cone(t0, 0.1 * rho, 0.1 * h), cone(t1, 0.1 * rho, 0.1 * h)
        c = rgba(NORMAL["glow"], inten * 0.42)
        m.quad("windmill_pressure", [i0, i1, o1, o0], [(i / seg + scroll, 1), ((i + 1) / seg + scroll, 1), ((i + 1) / seg + scroll, 0),
                                                       (i / seg + scroll, 0)], [c] * 4)


def window_env(o, age):
    fr, to, fade = o["from"], o["to"], o.get("fade", 2)
    if age < fr or age > to + fade:
        return 0.0
    peak = o.get("peak", fr + 4)
    return sm((age - fr) / max(0.5, peak - fr)) * (1 - sm((age - to) / fade))


def arc_geom(S, m, o, f):
    born = o["tick"] + o.get("delay", 0)
    age = f / 3.0 - born
    if age < 0:
        return
    grow, hold, life = o.get("grow", 4), o.get("hold", 6), o.get("life", 18)
    head = sm(age / grow)
    fade = 1 - sm((age - grow - hold) / max(1.0, life - grow - hold))
    if fade <= 0 or head <= 0.001:
        return
    follow = o.get("follow", 0)
    rt = S.root_at(min(f, (born + follow) * 3))
    c = rt + fru(o.get("forward", 0), o.get("side", 0), o.get("height", 0))
    nn = fru(*o["normal"]).normalized()
    s = fru(*o["start"])
    s = (s - nn * s.dot(nn)).normalized()
    t = nn.cross(s).normalized()
    radius, width, th0, sweep = o.get("radius", 3.4), o.get("width", 0.9), o.get("from", 0), o.get("sweep", 180)
    n = max(4, int(math.ceil(56 * head)))
    burst = 1 + 0.3 * (1 - sm((age - grow) / 3.0))
    outer, inner, up, down, al = [], [], [], [], []
    for i in range(n + 1):
        u = head * i / n
        th = math.radians(th0 + sweep * u)
        d = s * math.cos(th) + t * math.sin(th)
        prof = max(0.0, math.sin(math.pi * u)) ** 0.45
        w = width * prof * burst
        p = c + d * radius
        outer.append(p)
        inner.append(c + d * (radius - w))
        up.append(p + nn * (w * 0.22) - d * (w * 0.1))
        down.append(p - nn * (w * 0.22) - d * (w * 0.1))
        al.append(fade * (0.6 + 0.4 * sm(1 - (head - u) * 1.4)))
    v0, v1 = frame_v(int(age * 1.5))
    L, G = NORMAL["light"], NORMAL["glow"]
    for i in range(n):
        u0, u1 = i / n, (i + 1) / n
        m.quad("triple_slash", [outer[i], outer[i + 1], inner[i + 1], inner[i]], [(u0, v0), (u1, v0), (u1, v1), (u0, v1)],
               [rgba(L, al[i]), rgba(L, al[i + 1]), rgba(L, al[i + 1] * 0.4), rgba(L, al[i] * 0.4)])
        m.quad("triple_slash", [up[i], up[i + 1], down[i + 1], down[i]], [(u0, v0), (u1, v0), (u1, v0 + (v1 - v0) * 0.25), (u0, v0 + (v1 - v0) * 0.25)],
               [rgba(G, al[i] * 0.7)] * 2 + [rgba(G, al[i + 1] * 0.7)] * 2)


def wave_geom(S, m, o, f):
    born = o["tick"] + o.get("delay", 0)
    life = o.get("life", 12)
    age = f / 3.0 - born
    if age < 0 or age > life + 1:
        return
    tt = age / life
    out = 1 - (1 - min(1, tt)) ** 2
    r1 = o.get("radius", 6) * (0.08 + 0.92 * out)
    r0 = max(0.0, r1 - o.get("thick", 1.2) * (1 - 0.5 * tt))
    al = 1 - sm((tt - 0.2) / 0.8)
    if al <= 0:
        return
    rt = S.root_at(o["tick"] * 3)
    c = rt + fru(o.get("forward", 0), o.get("side", 0), o.get("height", 0))
    nn = fru(*o.get("normal", (0, 0, 1))).normalized()
    ax = fru(1, 0, 0) if abs(nn.z) > 0.9 else Vector((0, 0, 1))
    ax = (ax - nn * ax.dot(nn)).normalized()
    bx = nn.cross(ax).normalized()
    seg = 48
    for i in range(seg):
        a0, a1 = 2 * math.pi * i / seg, 2 * math.pi * (i + 1) / seg
        d0, d1 = ax * math.cos(a0) + bx * math.sin(a0), ax * math.cos(a1) + bx * math.sin(a1)
        m.quad("air_compression", [c + d0 * r1, c + d1 * r1, c + d1 * r0, c + d0 * r0],
               [(4 * i / seg, 1), (4 * (i + 1) / seg, 1), (4 * (i + 1) / seg, 0), (4 * i / seg, 0)],
               [rgba(NORMAL["core"], al)] * 2 + [rgba(NORMAL["glow"], al * 0.5)] * 2)


def sparks_geom(S, m, o, f, cam, seed):
    born = o["tick"] + o.get("delay", 0)
    age = f / 3.0 - born
    life = o.get("life", 9)
    if age < 0 or age > life + 2:
        return
    rng = np.random.default_rng(seed)
    rt = S.root_at(o["tick"] * 3)
    c = rt + fru(o.get("forward", 0), o.get("side", 0), o.get("height", 0))
    fwd = fru(1, 0, 0)
    for i in range(int(o.get("count", 16))):
        d = Vector((rng.random() - 0.5, rng.random() - 0.5, rng.random() * 0.8 - 0.15)).normalized()
        d = (d + fwd * 0.5).normalized() * (o.get("speed", 0.35) * (0.4 + 0.9 * rng.random()))
        li = life * (0.5 + 0.5 * rng.random())
        if age > li:
            continue

        def pos(tm):
            drag = (1 - math.exp(-0.25 * tm)) / 0.25
            return c + d * drag + Vector((0, 0, -0.03 * tm * tm))

        k = age / li
        a = 1 - sm(k)
        hot = tuple(NORMAL["core"][j] * (1 - k) + NORMAL["glow"][j] * k for j in range(3))
        line(m, "metallic_sparks", pos(max(0, age - 0.7)), pos(age), 0.05, 0.07, rgba(NORMAL["glow"], 0), rgba(hot, a), cam)


def dust_geom(S, m, o, f, cam, seed):
    born = o["tick"] + o.get("delay", 0)
    life = o.get("life", 16)
    age = f / 3.0 - born
    if age < 0 or age > life + 1:
        return
    rng = np.random.default_rng(seed)
    rt = S.root_at(o["tick"] * 3)
    c = rt + fru(o.get("forward", 0), o.get("side", 0), 0)
    c.z = 0.0
    tt = age / life
    al = 0.75 * sm(age / 1.5) * (1 - sm((tt - 0.3) / 0.7))
    if al <= 0.01:
        return
    for i in range(int(o.get("count", 8))):
        ang, dist0 = rng.random() * 2 * math.pi, o.get("radius", 0.8) * (0.2 + 0.8 * rng.random())
        size, cell, sp = 0.6 + 0.8 * rng.random(), int(rng.integers(4)), 0.04 + 0.06 * rng.random()
        dist = dist0 + sp * age * (1 - 0.5 * tt)
        at = c + Vector((math.cos(ang) * dist, math.sin(ang) * dist, 0.25 + o.get("rise", 0.02) * age))
        half = o.get("size", 0.9) * size * (0.5 + 0.6 * sm(tt * 1.5)) * 0.5
        u = (cell % 2) * 0.5
        v = (cell // 2) * 0.5
        billboard(m, "ground_dust", at, half, cam, (0.93, 0.89, 0.82, al), ang, (u + 0.004, v + 0.004, u + 0.496, v + 0.496))


def flash_geom(S, m, o, f, cam):
    born = o["tick"] + o.get("delay", 0)
    life = o.get("life", 5)
    age = f / 3.0 - born
    if age < 0 or age > life:
        return
    al = 1 - sm(age / life)
    s = o.get("size", 2.5) * (0.55 + 0.45 * sm(age / 1.2)) * 0.5
    c = S.root_at(o["tick"] * 3) + fru(o.get("forward", 0), o.get("side", 0), o.get("height", 0))
    billboard(m, "impact_flash", c, s, cam, rgba(NORMAL["core"], al), 0.4)
    billboard(m, "impact_flash", c, s * 1.6, cam, rgba(NORMAL["light"], al * 0.5), 1.1)


def glow_geom(S, m, o, f, cam):
    born = o["tick"] + o.get("delay", 0)
    life = o.get("life", 8)
    age = f / 3.0 - born
    if age < 0 or age > life:
        return
    al = sm(age / 0.8) * (1 - sm(age / life)) * (0.75 + 0.25 * math.sin(age * 5))
    if "sword" in o:
        tip = min(S.samples, key=lambda q: abs(q[0] - f / 3.0))[1][int(o["sword"])][1]
        c = tip
    else:
        c = S.root_at(o["tick"] * 3) + fru(o.get("forward", 0), o.get("side", 0), o.get("height", 0))
    billboard(m, "haki_lightning_glow", c, o.get("size", 1.2) * (0.8 + 0.3 * age / life) * 0.5, cam, (1, 1, 1, al), age * 0.9)


def debris_keys(S, coll, o, seed):
    """Débris (petits blocs) projetés par l'impact : position et rotation clés à chaque image (gravité, rebond amorti)."""
    rng = np.random.default_rng(seed)
    mat = bpy.data.materials.new("debris_terre")
    mat.use_nodes = True
    mat.node_tree.nodes["Principled BSDF"].inputs["Base Color"].default_value = (0.36, 0.29, 0.2, 1)
    c0 = S.root_at(o["tick"] * 3) + fru(o.get("forward", 0), o.get("side", 0), 0)
    for i in range(int(o.get("count", 8))):
        bpy.ops.mesh.primitive_cube_add(size=2 * (0.07 + 0.09 * rng.random()) * o.get("size", 1.0))   # comme FxParticles (demi-côté)
        ob = bpy.context.active_object
        ob.name = "debris_%02d" % i
        for c in ob.users_collection:
            c.objects.unlink(ob)
        coll.objects.link(ob)
        ob.data.materials.append(mat)
        ang = rng.random() * 2 * math.pi
        r0 = o.get("radius", 1.2) * rng.random()
        v = Vector((math.cos(ang), math.sin(ang), 0)) * o.get("speed", 0.15) * (0.6 + 0.8 * rng.random()) + Vector((0, 0, 0.25 + 0.2 * rng.random()))
        spin = Vector(rng.normal(size=3)) * 0.3
        p = c0 + Vector((math.cos(ang) * r0, math.sin(ang) * r0, 0.1))
        vel = v.copy()
        born = int(o["tick"] * 3)
        ob.scale = (0, 0, 0)
        ob.keyframe_insert("scale", frame=born - 1)
        ob.scale = (1, 1, 1)
        for fr in range(born, born + 75):
            ob.location = p
            ob.rotation_euler = (spin * (fr - born)).to_tuple()
            ob.keyframe_insert("location", frame=fr)
            ob.keyframe_insert("rotation_euler", frame=fr)
            if fr == born:
                ob.keyframe_insert("scale", frame=fr)
            dt = 1 / 3.0
            vel.z -= 0.08 * dt
            p = p + vel * dt
            if p.z < 0.06:
                p.z = 0.06
                vel = Vector((vel.x * 0.5, vel.y * 0.5, -vel.z * 0.3))


# ---------------------------------------------------------------------------------------------------- fichiers

def setup_render(sc):
    engines = [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items]
    sc.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in engines else "BLENDER_EEVEE"
    sc.render.film_transparent = False
    world = sc.world or bpy.data.worlds.new("monde")
    sc.world = world
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs["Color"].default_value = (0.42, 0.56, 0.72, 1)
    world.node_tree.nodes["Background"].inputs["Strength"].default_value = 0.9
    if "soleil_fx" not in bpy.data.objects:
        ld = bpy.data.lights.new("soleil_fx", "SUN")
        ld.energy = 3.0
        lo = bpy.data.objects.new("soleil_fx", ld)
        sc.collection.objects.link(lo)
        lo.rotation_euler = (math.radians(50), 0, math.radians(30))
    sc.view_settings.view_transform = "Standard"


def preview_cam(S, name, rel_pos, rel_tgt, f, lens=24):
    rt = S.root_at(f)
    cd = bpy.data.cameras.new(name)
    cd.lens = lens
    cam = bpy.data.objects.new(name, cd)
    S.sc.collection.objects.link(cam)
    cam.location = rt + fru(*rel_pos)
    rs.look_at(cam, rt + fru(*rel_tgt))
    return cam


def build(S, name, frames, make, cams, picks, render=True):
    """make(mesh, f, cam_pos) remplit la géométrie de l'image f ; cams : {image: caméra}."""
    coll = collection("fx_" + name)
    for f in frames:
        cam = cams[min(cams, key=lambda k: abs(k - f))]
        m = Mesh()
        make(m, f, cam.location.copy())
        ob = m.build("%s_%03d" % (name, f), coll)
        if ob is not None:
            show_only(ob, f)
    return coll


def wide_ground():
    """Sol des aperçus élargi (40 x 40) : la course de 12 blocs ne sort plus du damier."""
    g = bpy.data.objects.get("sol_sanzen")
    if g is None or g.get("large"):
        return
    sx, sy = 40.0 / g.scale.x, 40.0 / g.scale.y
    g.scale = (40, 40, 1)
    for d in g.data.uv_layers[0].data:
        d.uv.x *= sx
        d.uv.y *= sy
    g["large"] = True


def save_and_render(S, name, cams, picks, render):
    RD.ground()
    wide_ground()
    setup_render(S.sc)
    path = os.path.join(HERE, "blend", name + ".blend")
    S.sc.frame_set(picks[0])
    bpy.ops.wm.save_as_mainfile(filepath=path, compress=True)
    shots = []
    if render:
        os.makedirs(OUT, exist_ok=True)
        for f in picks:
            S.sc.frame_set(f)
            cam = cams[min(cams, key=lambda k: abs(k - f))]
            p = os.path.join(OUT, "%s_%03d.png" % (name, f))
            rs.render(S.sc, cam, p, 640, 360)
            shots.append(p)
        rs.sheet(shots, os.path.join(OUT, "planche_%s.png" % name))
    print("fichier", path, "aperçus", len(shots))
    return path


def windmill(render):
    S = Scene()
    trails = S.fx("trail")
    vort = S.fx("sz_vortex")[0]
    cams = {60: preview_cam(S, "cam_face", (2.6, -1.2, 1.5), (0.4, 0, 1.2), 60), 100: preview_cam(S, "cam_moulinet", (2.4, 1.7, 1.5), (0.3, 0, 1.2), 100),
            135: preview_cam(S, "cam_course", (1.5, 3.4, 1.4), (0.5, 0, 1.0), 135),
            163: preview_cam(S, "cam_coupe", (3.0, -2.0, 1.4), (0.6, 0, 1.0), 163)}

    def make(m, f, cam):
        now = f / 3.0
        for o in trails:
            if not (o["from"] - 0.01 <= now <= o["to"] + o.get("length", 3.5)):
                continue
            tex = o.get("texture", "sanzen/sword_trail_white").split("/")[-1]
            trail_geom(S, m, int(o.get("sword", 0)), now, o["from"], o["to"], o.get("length", 3.5), o.get("width", 1.0), tex)
        env = window_env(vort, now)
        if env > 0.01:
            for k in vort.get("swords", [0, 1]):
                vortex_geom(S, m, k, now, env)

    build(S, "sword_windmill_trail", range(30, 177), make, cams, None)
    return save_and_render(S, "sword_windmill_trail", cams, [60, 90, 100, 112, 130, 160], render)


def arcs(render):
    S = Scene()
    arcs_ = S.fx("sz_arc")
    cams = {175: preview_cam(S, "cam_arcs", (-3.5, -6.5, 3.6), (1.0, 0, 1.1), 165, lens=20)}

    def make(m, f, cam):
        for o in arcs_:
            arc_geom(S, m, o, f)

    build(S, "triple_slash_arc", range(156, 220), make, cams, None)
    return save_and_render(S, "triple_slash_arc", cams, [159, 162, 165, 170, 180, 200], render)


def rings(render):
    S = Scene()
    waves = S.fx("sz_wave")
    cams = {175: preview_cam(S, "cam_onde", (-1.0, -8.0, 3.2), (1.5, 0, 0.8), 165, lens=18)}

    def make(m, f, cam):
        for o in waves:
            wave_geom(S, m, o, f)

    build(S, "wind_pressure_ring", range(161, 202), make, cams, None)
    return save_and_render(S, "wind_pressure_ring", cams, [163, 166, 170, 176, 184], render)


def impact(render):
    S = Scene()
    flashes, sparks, glows = S.fx("sz_flash"), S.fx("sz_sparks"), S.fx("sz_glow")
    cams = {163: preview_cam(S, "cam_impact", (4.6, -2.4, 1.6), (1.6, 0, 1.0), 162, lens=28)}

    def make(m, f, cam):
        for o in flashes:
            flash_geom(S, m, o, f, cam)
        for j, o in enumerate(sparks):
            sparks_geom(S, m, o, f, cam, 900 + j)

    build(S, "sanzen_impact", range(150, 200), make, cams, None)
    king = collection("haki_rois")

    def make_king(m, f, cam):
        for o in glows:
            glow_geom(S, m, o, f, cam)

    for f in range(88, 200):
        m = Mesh()
        make_king(m, f, cams[163].location.copy())
        ob = m.build("haki_rois_%03d" % f, king)
        if ob is not None:
            show_only(ob, f)
    vl = S.sc.view_layers[0]
    vl.layer_collection.children["haki_rois"].exclude = True
    return save_and_render(S, "sanzen_impact", cams, [153, 161, 162, 163, 165, 170], render)


def debris(render):
    S = Scene()
    dusts = S.fx("sz_dust")
    cams = {113: preview_cam(S, "cam_depart", (1.6, 3.6, 1.2), (0.6, 0, 0.5), 113, lens=22),
            126: preview_cam(S, "cam_poussiere", (1.0, 4.0, 1.2), (1.0, 0, 0.4), 126, lens=22),
            152: preview_cam(S, "cam_arrivee", (1.0, 4.0, 1.2), (1.0, 0, 0.4), 152, lens=22),
            172: preview_cam(S, "cam_debris", (-2.5, -5.5, 1.8), (1.5, 0, 0.4), 165, lens=22)}

    def make(m, f, cam):
        for j, o in enumerate(dusts):
            dust_geom(S, m, o, f, cam, 700 + j)

    build(S, "ground_debris", range(110, 236), make, cams, None)
    coll = collection("debris")
    for j, o in enumerate(S.fx("debris")):
        if o.get("tick", 0) >= 50:
            debris_keys(S, coll, o, 500 + j)
    S.sc.frame_end = 235
    return save_and_render(S, "ground_debris", cams, [113, 126, 152, 166, 176, 190], render)


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    render = "--no-render" not in argv
    only = [a for a in argv if not a.startswith("--")]
    jobs = {"sword_windmill_trail": windmill, "triple_slash_arc": arcs, "wind_pressure_ring": rings, "sanzen_impact": impact,
            "ground_debris": debris}
    for name, fn in jobs.items():
        if only and name not in only:
            continue
        fn(render)


if __name__ == "__main__":
    main()
