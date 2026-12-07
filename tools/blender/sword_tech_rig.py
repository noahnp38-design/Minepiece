"""Squelette des techniques d'épéiste (Blender / numpy) : mêmes formules que le jeu (SwordPose.technique, TechLimbsModel,
SwordGearLayer), résolution des membres, scène Blender animée et planches.

Repère du modèle (px) : x vers la gauche du perso, y vers le bas, z vers l'arrière, origine au cou. Pour écrire les clés
on passe par des repères lisibles :
  P(avant, droite, haut)  point du repère du BASSIN (suit le bassin animé), origine au cou ;
  D(avant, droite, haut)  direction dans ce même repère (lame, tranchant) ;
  F(avant, droite, haut)  point du SOL (fixe : un pied posé reste posé quand le bassin bouge), haut = 0 au sol.

Une ligne par tick (49 nombres, lue par TechAnim) :
  0-2 bassin décalage (px)  3-5 bassin rotation x y z  6-8 torse (penché, tourné, incliné)  9-11 tête
  12-14 épaule D  15 coude D  16-18 poignet D   19-25 bras G (idem)   26-28 hanche D  29 genou D  30-33 jambe G
  34+5k sabre k : porteur a, porteur b, mélange w, sortie du fourreau f, recul du fourreau p
Signes : bassin/torse x > 0 penche en avant, y > 0 tourne vers la droite, z > 0 incline vers la gauche ; épaule x < 0
lève le bras devant, épaule D z > 0 l'écarte sur le côté (épaule G : z < 0) ; coude > 0 plie l'avant-bras vers l'avant ;
genou > 0 plie la jambe vers l'arrière.
"""
import json
import math
import os

import bpy
import numpy as np
from mathutils import Matrix

import mcentity as me
import sword_gear_common as sg
import sword_preview as rs
import make_sword_anims as msa

SLIDE, RHAND, LHAND, MOUTH, LHAND2 = 0, 1, 2, 3, 4
HIP = np.array([0.0, 12.0, 0.0])
R_SHOULDER, L_SHOULDER = np.array([-5.0, 2.0, 0.0]), np.array([5.0, 2.0, 0.0])
R_HIP, L_HIP = np.array([-1.9, 12.0, 0.0]), np.array([1.9, 12.0, 0.0])
G_R, G_L = sg.hand_origin_local(False), sg.hand_origin_local(True)
GROUND = 24.0
ROW = 49

ANIM_DIR = os.path.join(sg.CLIENT_ASSETS, "sword_tech", "anim")
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "out", "sword_tech")

# sabres de référence : Wado (1er), Sandai Kitetsu (2e), Shusui (3e)
REF = ["wado_ichimonji", "sandai_kitetsu", "shisui"]
AN = [msa.A[s] for s in REF]
PR = [msa.PROFILES[s] for s in REF]


# --------------------------------------------------------------------------- repères d'écriture

def P(f, r, u):
    return np.array([-r, -u, -f], dtype=np.float64)


def D(f, r, u):
    return sg.unit(P(f, r, u))


def F(f, r, u=0.0):
    return np.array([-r, GROUND - u, -f], dtype=np.float64)


def T(v):
    return sg.m4(None, np.asarray(v, dtype=np.float64))


def rot_zyx(x, y, z):
    return sg.rz(z) @ sg.ry(y) @ sg.rx(x)


# --------------------------------------------------------------------------- clés

def EASE(name, x):
    x = min(1.0, max(0.0, x))
    if name == "lin":
        return x
    if name == "in":
        return x * x
    if name == "out":
        return 1 - (1 - x) * (1 - x)
    if name == "fast":      # coupe : part très vite, se pose
        return 1 - (1 - x) ** 3
    if name == "hold":
        return 0.0 if x < 1.0 else 1.0
    return x * x * (3 - 2 * x)


def key(t, ease=None, **kw):
    """Clé d'un membre : ang (épaule/hanche x y z), bend (coude/genou), wrist (x y z), hand (point P, ("grip", k),
    ("koiguchi", k), ("hilt", k, px), ("mouth_grip", k)), blade (D), edge (D), foot (F)."""
    d = dict(kw)
    d["ease"] = ease
    return (t, d)


def track(keys, t):
    """Clés (tick, valeur[, ease]) : valeurs nombres ou tuples, interpolées (douce par défaut)."""
    def parts(k):
        return k[0], k[1], (k[2] if len(k) > 2 else None)
    if t <= keys[0][0]:
        return keys[0][1]
    for k0, k1 in zip(keys, keys[1:]):
        t0, v0, _e0 = parts(k0)
        t1, v1, e1 = parts(k1)
        if t0 <= t <= t1:
            x = EASE(e1, (t - t0) / max(1e-9, t1 - t0))
            if isinstance(v0, tuple):
                return tuple(a + (b - a) * x for a, b in zip(v0, v1))
            return v0 + (v1 - v0) * x
    return keys[-1][1]


def around(keys, t):
    """Clés qui encadrent t : (k0, k1, avancement adouci)."""
    if t <= keys[0][0]:
        return keys[0], keys[0], 0.0
    for k0, k1 in zip(keys, keys[1:]):
        if k0[0] <= t <= k1[0]:
            return k0, k1, EASE(k1[1].get("ease"), (t - k0[0]) / max(1e-9, k1[0] - k0[0]))
    return keys[-1], keys[-1], 0.0


# --------------------------------------------------------------------------- chaîne cinématique

def root_matrix(c):
    return T(c[0:3]) @ T(HIP) @ sg.m4(sg.ry(c[4]) @ sg.rx(c[3]) @ sg.rz(c[5])) @ T(-HIP)


def arm_chain(B, left, p):
    """Bras : pièce du haut, pièce du bas (après le coude), repère de la main (poignet compris)."""
    A = B @ sg.part_matrix(L_SHOULDER if left else R_SHOULDER, p[0:3])
    E = A @ T((0, 4, 0)) @ sg.m4(sg.rx(-p[3])) @ T((0, -4, 0))
    G = G_L if left else G_R
    H = E @ T(G) @ sg.m4(rot_zyx(p[4], p[5], p[6])) @ T(-G)
    return A, E, H


def hand_point(E, left):
    return sg.apply(E, G_L if left else G_R)


def leg_chain(R, left, p):
    Lm = R @ sg.part_matrix(L_HIP if left else R_HIP, p[0:3])
    K = Lm @ T((0, 6, 0)) @ sg.m4(sg.rx(p[3])) @ T((0, -6, 0))
    return Lm, K


def foot_point(K):
    return sg.apply(K, (0, 12, 0))


def carrier(c, ctx, k, f, S):
    a = AN[k]
    if c == SLIDE:
        return msa.slide_matrix(S, a, f)
    if c == RHAND:
        return ctx["rhand"] @ sg.hand_matrix(a, False)
    if c == LHAND:
        return ctx["lhand"] @ sg.hand_matrix(a, True)
    if c == LHAND2:
        return ctx["lhand"] @ sg.m4(sg.ry(msa.LHAND2_ROT_Y), msa.LHAND2_OFF) @ sg.hand_matrix(a, True)
    if c == MOUTH:
        return ctx["head"] @ sg.mouth_matrix(a, np.array(msa.BELT["mouth"]["anchor"]))
    raise ValueError(c)


def axis_of(M, v):
    return sg.unit(M[:3, :3] @ v)


# --------------------------------------------------------------------------- résolution

def lm(resid, x0, iters=50):
    x = np.array(x0, dtype=np.float64)
    n = len(x)
    for _ in range(iters):
        r = resid(x)
        J = np.zeros((len(r), n))
        for j in range(n):
            d = np.zeros(n)
            d[j] = 1e-4
            J[:, j] = (resid(x + d) - r) / 1e-4
        step = np.linalg.solve(J.T @ J + 2e-3 * np.eye(n), -J.T @ r)
        x = x + np.clip(step, -0.35, 0.35)
        if np.linalg.norm(step) < 1e-6:
            break
    return x


def bound(v, lo, hi, w):
    return w * (lo - v) if v < lo else (w * (v - hi) if v > hi else 0.0)


ARM_REST = np.array([-0.3142, 0, 0, 0.15, 0, 0, 0])
LEG_REST = np.array([0, 0, 0, 0.0])


class Anim:
    """Une technique : clés du corps et des sabres, résolues tick par tick."""

    def __init__(self, tid, dur, n_swords, keys, iai_from=0, notes=""):
        self.id, self.dur, self.n, self.keys, self.iai_from, self.notes = tid, dur, n_swords, keys, iai_from, notes

    # -- sabres
    def sword(self, k, t):
        ks = self.keys.get("swords", {}).get(k)
        if not ks:
            default = {0: (SLIDE, RHAND, 1.0, 1.0, 0.0), 1: (SLIDE, LHAND, 1.0, 1.0, 0.0), 2: (SLIDE, MOUTH, 1.0, 1.0, 0.0)}
            return default[k] if k < self.n else (SLIDE, SLIDE, 0.0, 0.0, 0.0)
        a, b, w, f, p = msa.sword_state(ks, t)
        return a, b, w, f, p

    def solve(self):
        S0 = [msa.sheath_of("katana", k, AN[k], PR[k]) for k in range(3)]
        prev = {"R": ARM_REST.copy(), "L": ARM_REST.copy() * np.array([1, 1, 1, 1, 1, 1, 1]),
                "RL": LEG_REST.copy(), "LL": LEG_REST.copy()}
        self.rows, self.frames, self.worst = [], [], 0.0
        for i in range(self.dur + 1):
            t = float(i)
            ks = self.keys
            c = np.array(track(ks.get("root", [(0, (0, 0, 0, 0, 0, 0))]), t), dtype=np.float64)
            # bassin écrit en (avant, droite, haut) px + rotations : converti dans le repère du modèle
            off = P(c[0], c[1], c[2])
            croot = np.concatenate([off, c[3:6]])
            R = root_matrix(croot)
            tor = track(ks.get("torso", [(0, (0, 0, 0))]), t)
            B = R @ msa.torso_matrix(*tor)
            hd = track(ks.get("head", [(0, (0, 0, 0))]), t)
            head = sg.m4(rot_zyx(*hd), sg.apply(B, (0, 0, 0)))
            sw = {k: self.sword(k, t) for k in range(self.n)}
            S = [R @ msa.pulled(S0[k], AN[k], sw[k][4] if k in sw else 0.0) for k in range(3)]
            ctx = {"root": R, "torso": B, "head": head}

            def resolve(spec, left):
                if spec is None:
                    return None
                if isinstance(spec, np.ndarray):
                    return sg.apply(R, spec)
                kind, k = spec[0], spec[1]
                a = AN[k]
                f = sw[k][3] if k in sw else 0.0
                if kind == "grip":
                    return sg.apply(msa.slide_matrix(S[k], a, f), a["grip"])
                if kind == "koiguchi":
                    return sg.apply(S[k], a["O"] + np.array([0.6, -0.9, -0.9]))
                if kind == "hilt":
                    M = ctx["sword"][k]
                    return sg.apply(M, a["grip"] - (spec[2] / a["scale"]) * a["eA"])
                if kind == "rwrist":   # main gauche serrée sur l'avant-bras droit, près du poignet
                    return sg.apply(ctx["rlower"], np.array([-1.0, 7.5, 1.6]))
                if kind == "mouth_grip":
                    return sg.apply(carrier(MOUTH, ctx, k, 1.0, S[k]), a["grip"])
                raise ValueError(kind)

            def held_by(left, t_):
                for k in range(self.n):
                    a_, b_, w_, _f, _p = sw[k]
                    cur = b_ if w_ >= 0.5 else a_
                    if cur in ((LHAND, LHAND2) if left else (RHAND,)):
                        return k, cur
                return None, None

            def solve_arm(name, left):
                keys = ks.get(name)
                if not keys:
                    p = ARM_REST.copy()
                    if left:
                        p[2] = -p[2]
                    return p
                k0, k1, x = around(keys, t)
                d0, d1 = k0[1], k1[1]
                h = prev["L" if left else "R"].copy()
                for nm, sl in (("ang", slice(0, 3)), ("bend", slice(3, 4)), ("wrist", slice(4, 7))):
                    v0, v1 = d0.get(nm), d1.get(nm)
                    if v0 is None and v1 is None:
                        continue
                    v0 = np.atleast_1d(np.array(v0 if v0 is not None else v1, dtype=np.float64))
                    v1 = np.atleast_1d(np.array(v1 if v1 is not None else v0, dtype=np.float64))
                    h[sl] = v0 + (v1 - v0) * x
                Bm = ctx["torso"]
                sk, sc = held_by(left, t)
                tgt_spec = (d0.get("hand") is not None) or (d1.get("hand") is not None)
                blade_spec = (d0.get("blade") is not None) or (d1.get("blade") is not None)
                edge_spec = (d0.get("edge") is not None) or (d1.get("edge") is not None)
                if not (tgt_spec or blade_spec or edge_spec):
                    return h
                sh = sg.apply(Bm, L_SHOULDER if left else R_SHOULDER)

                def fk_point(d):
                    hp = h.copy()
                    for nm, sl in (("ang", slice(0, 3)), ("bend", slice(3, 4)), ("wrist", slice(4, 7))):
                        if d.get(nm) is not None:
                            hp[sl] = np.atleast_1d(np.array(d[nm], dtype=np.float64))
                    return hp

                def sword_dirs(p):
                    if sk is None:
                        return None, None
                    _A, _E, Hh = arm_chain(Bm, left, p)
                    cx = dict(ctx)
                    cx["lhand" if left else "rhand"] = Hh
                    M = carrier(sc, cx, sk, 1.0, S[sk])
                    return axis_of(M, AN[sk]["eA"]), axis_of(M, AN[sk]["eU"])

                target = None
                if tgt_spec:
                    p0 = resolve(d0.get("hand"), left) if d0.get("hand") is not None else hand_point(arm_chain(Bm, left, fk_point(d0))[1], left)
                    p1 = resolve(d1.get("hand"), left) if d1.get("hand") is not None else hand_point(arm_chain(Bm, left, fk_point(d1))[1], left)
                    if d1.get("path") == "line":
                        target = p0 + (p1 - p0) * x
                    else:
                        u0, u1 = p0 - sh, p1 - sh
                        r0, r1 = np.linalg.norm(u0), np.linalg.norm(u1)
                        u0, u1 = u0 / r0, u1 / r1
                        om = math.acos(max(-1.0, min(1.0, float(np.dot(u0, u1)))))
                        u = u0 + (u1 - u0) * x if om < 1e-4 else (math.sin((1 - x) * om) * u0 + math.sin(x * om) * u1) / math.sin(om)
                        target = sh + u * (r0 + (r1 - r0) * x)

                def dir_target(nm, idx):
                    v0, v1 = d0.get(nm), d1.get(nm)
                    if v0 is None and v1 is None:
                        return None
                    def fk_dir(d):
                        dd = sword_dirs(fk_point(d))
                        return None if dd[0] is None else dd[idx]
                    a0 = (R[:3, :3] @ v0) if v0 is not None else fk_dir(d0)
                    a1 = (R[:3, :3] @ v1) if v1 is not None else fk_dir(d1)
                    if a0 is None or a1 is None:
                        return None
                    a0, a1 = sg.unit(a0), sg.unit(a1)
                    om = math.acos(max(-1.0, min(1.0, float(np.dot(a0, a1)))))
                    if om < 1e-4:
                        return a0
                    if om > math.pi - 1e-3:   # demi-tour : passe par la direction de la clé suivante tournée
                        a1 = sg.unit(a1 + 1e-2 * np.cross(a0, [0, 1, 0]))
                        om = math.acos(max(-1.0, min(1.0, float(np.dot(a0, a1)))))
                    return sg.unit((math.sin((1 - x) * om) * a0 + math.sin(x * om) * a1) / math.sin(om))

                bt = dir_target("blade", 0) if sk is not None else None
                et = dir_target("edge", 1) if sk is not None else None

                def resid(p):
                    out = []
                    _A, E, _H = arm_chain(Bm, left, p)
                    if target is not None:
                        out += list(hand_point(E, left) - target)
                    if bt is not None or et is not None:
                        b_, e_ = sword_dirs(p)
                        if bt is not None:
                            out += list(9.0 * (b_ - bt))
                        if et is not None:
                            out += list(3.0 * (e_ - et))
                    out += list(0.22 * (p[0:3] - h[0:3]))
                    out += [0.35 * (p[3] - h[3])]
                    out += list(np.array([0.5, 0.3, 0.6]) * (p[4:7] - h[4:7]))
                    out += [bound(p[3], 0.0, 2.5, 6.0), bound(p[4], -1.3, 1.3, 4.0), bound(p[5], -1.7, 1.7, 4.0),
                            bound(p[6], -0.8, 0.8, 4.0)]
                    return np.array(out)

                # coude jamais tout à fait tendu au départ (sinon la longueur du bras ne varie pas au 1er ordre)
                start = prev["L" if left else "R"].copy()
                start[3] = max(start[3], 0.25)
                p = lm(resid, start)
                if target is not None:
                    err = float(np.linalg.norm(hand_point(arm_chain(Bm, left, p)[1], left) - target))
                    self.worst = max(self.worst, err)
                    if err > 1.0:
                        print("   %s tick %d main %s : cible à %.2f px" % (self.id, i, "G" if left else "D", err))
                if bt is not None:
                    b_, _e = sword_dirs(p)
                    ang = math.degrees(math.acos(max(-1, min(1, float(np.dot(b_, bt))))))
                    if ang > 20:
                        print("   %s tick %d lame %s : %.0f° de la direction voulue" % (self.id, i, "G" if left else "D", ang))
                return p

            def solve_leg(name, left):
                keys = ks.get(name)
                if not keys:
                    return LEG_REST.copy()
                k0, k1, x = around(keys, t)
                d0, d1 = k0[1], k1[1]
                h = prev["LL" if left else "RL"].copy()
                for nm, sl in (("ang", slice(0, 3)), ("bend", slice(3, 4))):
                    v0, v1 = d0.get(nm), d1.get(nm)
                    if v0 is None and v1 is None:
                        continue
                    v0 = np.atleast_1d(np.array(v0 if v0 is not None else v1, dtype=np.float64))
                    v1 = np.atleast_1d(np.array(v1 if v1 is not None else v0, dtype=np.float64))
                    h[sl] = v0 + (v1 - v0) * x
                f0, f1 = d0.get("foot"), d1.get("foot")
                if f0 is None and f1 is None:
                    return h

                def fk_foot(d):
                    hp = h.copy()
                    for nm, sl in (("ang", slice(0, 3)), ("bend", slice(3, 4))):
                        if d.get(nm) is not None:
                            hp[sl] = np.atleast_1d(np.array(d[nm], dtype=np.float64))
                    return foot_point(leg_chain(R, left, hp)[1])
                a0 = f0 if f0 is not None else fk_foot(d0)
                a1 = f1 if f1 is not None else fk_foot(d1)
                target = a0 + (a1 - a0) * x
                # pied levé entre deux appuis (pas) : petite courbe
                if f0 is not None and f1 is not None and d1.get("step"):
                    target = target + np.array([0, -d1["step"] * math.sin(math.pi * x), 0])

                def resid(p):
                    _L, K = leg_chain(R, left, p)
                    out = list(foot_point(K) - target)
                    out += list(0.25 * (p[0:3] - h[0:3])) + [0.3 * (p[3] - h[3])]
                    out += [bound(p[3], 0.0, 2.6, 6.0)]
                    return np.array(out)
                start = prev["LL" if left else "RL"].copy()
                start[3] = max(start[3], 0.35)
                p = lm(resid, start)
                err = float(np.linalg.norm(foot_point(leg_chain(R, left, p)[1]) - target))
                if err > 1.0:
                    print("   %s tick %d pied %s : cible à %.2f px" % (self.id, i, "G" if left else "D", err))
                return p

            # bras droit d'abord (le gauche peut venir sur la poignée du sabre de la main droite)
            ctx["sword"] = {}
            pr = solve_arm("rarm", False)
            A_r, E_r, H_r = arm_chain(B, False, pr)
            ctx["rhand"] = H_r
            ctx["rlower"] = E_r
            ctx["lhand"] = arm_chain(B, True, prev["L"])[2]
            for k in range(self.n):
                a_, b_, w_, f_, _p = sw[k]
                if RHAND in (a_, b_):
                    Ma, Mb = carrier(a_, ctx, k, f_, S[k]), carrier(b_, ctx, k, f_, S[k])
                    ctx["sword"][k] = msa.blend_pose(Ma, Mb, w_, msa.pivot_of(b_, AN[k]))
            pl = solve_arm("larm", True)
            A_l, E_l, H_l = arm_chain(B, True, pl)
            ctx["lhand"] = H_l
            plr, pll = solve_leg("rleg", False), solve_leg("lleg", True)
            prev.update({"R": pr, "L": pl, "RL": plr, "LL": pll})
            poses = {}
            for k in range(self.n):
                a_, b_, w_, f_, _p = sw[k]
                Ma, Mb = carrier(a_, ctx, k, f_, S[k]), carrier(b_, ctx, k, f_, S[k])
                poses[k] = msa.blend_pose(Ma, Mb, w_, msa.pivot_of(b_, AN[k]))
            Lr, Kr = leg_chain(R, False, plr)
            Ll, Kl = leg_chain(R, True, pll)
            row = list(croot) + list(tor) + list(hd) + list(pr) + list(pl) + list(plr) + list(pll)
            for k in range(3):
                row += list(sw[k]) if k in sw else [SLIDE, SLIDE, 0.0, 0.0, 0.0]
            assert len(row) == ROW, len(row)
            self.rows.append(row)
            self.frames.append({"R": R, "B": B, "head": head, "arm_r": (A_r, E_r), "arm_l": (A_l, E_l),
                                "leg_r": (Lr, Kr), "leg_l": (Ll, Kl), "poses": poses, "S": S, "tip": {
                                    k: sg.apply(poses[k], AN[k]["O"] + AN[k]["blade_len"] * AN[k]["eA"]) for k in poses}})
        print("%-22s %3d ticks  écart main max %.2f px" % (self.id, self.dur, self.worst))
        return self

    def write(self):
        os.makedirs(ANIM_DIR, exist_ok=True)
        path = os.path.join(ANIM_DIR, self.id + ".json")
        with open(path, "w", encoding="utf-8") as fh:
            fh.write('{"_doc": "GÉNÉRÉ par tools/blender/make_sword_techniques.py (%s) : une ligne par tick, voir TechAnim.",\n'
                     % self.notes.replace('"', "'"))
            fh.write(' "iai_from": %d,\n "rows": [\n' % self.iai_from)
            lines = ["  [" + ",".join(msa.fmt(v) for v in r) + "]" for r in self.rows]
            fh.write(",\n".join(lines) + "\n ]}\n")
        return path


# --------------------------------------------------------------------------- scène Blender

LIMBS = {  # nom : (pivot du haut, cube du haut (origine, taille), uv, uv2, cube du bas, uv bas, uv2 bas)
    "right_arm": ((-3, -2, -2), (4, 6, 4), (40, 16), (40, 32), (-3, -1, -2), (4, 7, 4), (40, 21), (40, 37)),
    "left_arm": ((-1, -2, -2), (4, 6, 4), (32, 48), (48, 48), (-1, -1, -2), (4, 7, 4), (32, 53), (48, 53)),
    "right_leg": ((-2, 0, -2), (4, 6, 4), (0, 16), (0, 32), (-2, -1, -2), (4, 7, 4), (0, 21), (0, 37)),
    "left_leg": ((-2, 0, -2), (4, 6, 4), (16, 48), (0, 48), (-2, -1, -2), (4, 7, 4), (16, 53), (0, 53)),
}


def build_scene(anim):
    sc = rs.setup_scene()
    objs = {}
    for pname, _pivot, origin, size, uv, uv2 in msa.PLAYER[:2]:
        o = msa.part_object(pname, origin, size, uv, uv2)
        o.rotation_mode = "QUATERNION"
        objs[pname] = o
    for lname, (o0, s0, uv0, uv20, o1, s1, uv1, uv21) in LIMBS.items():
        for half, (org, size, uv, uv2) in (("up", (o0, s0, uv0, uv20)), ("lo", (o1, s1, uv1, uv21))):
            o = msa.part_object(lname + "_" + half, org, size, uv, uv2)
            o.rotation_mode = "QUATERNION"
            objs[lname + "_" + half] = o
    import make_sword_gear as gear
    belt_tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", "sword_belt.png")
    root, cubes = gear.belt_parts(msa.BELT["belt"])
    me.pack(cubes, 64)
    belt = me.build_blender(root, 64, 16, belt_tex, "belt")
    belt.rotation_mode = "QUATERNION"
    base_belt = belt.matrix_world.copy()
    saya, swords = {}, {}
    for k in range(anim.n):
        sid = REF[k]
        q = os.path.join(sg.CLIENT_ASSETS, "models", "sword", sid + "_scabbard.quads")
        tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", sid + "_scabbard.png")
        saya[k] = msa.faces_object("saya_%d" % k, msa.read_quads(q), tex)
        saya[k].rotation_mode = "QUATERNION"
        swords[k] = msa.item_object(sid)
        swords[k].rotation_mode = "QUATERNION"
    for i, fr in enumerate(anim.frames):
        msa.key_matrix(objs["body"], fr["B"], i)
        msa.key_matrix(objs["head"], fr["head"], i)
        for lname, (Au, Al) in (("right_arm", fr["arm_r"]), ("left_arm", fr["arm_l"])):
            msa.key_matrix(objs[lname + "_up"], Au, i)
            msa.key_matrix(objs[lname + "_lo"], Al @ T((0, 4, 0)), i)
        for lname, (Lu, Ll) in (("right_leg", fr["leg_r"]), ("left_leg", fr["leg_l"])):
            msa.key_matrix(objs[lname + "_up"], Lu, i)
            msa.key_matrix(objs[lname + "_lo"], Ll @ T((0, 6, 0)), i)
        belt.matrix_world = msa.to_bl(fr["R"]) @ msa.to_bl(np.eye(4)).inverted() @ base_belt
        belt.keyframe_insert("location", frame=i)
        belt.keyframe_insert("rotation_quaternion", frame=i)
        for k, M in fr["poses"].items():
            msa.key_matrix(swords[k], M, i)
        for k, o in saya.items():
            msa.key_matrix(o, fr["S"][k], i)
    sc.frame_start, sc.frame_end = 0, len(anim.frames) - 1
    sc.render.fps = 20
    # sol (repère : une dalle sous les pieds)
    bpy.ops.mesh.primitive_plane_add(size=6, location=(0, 0, 0))
    floor = bpy.context.active_object
    mat = bpy.data.materials.new("sol")
    mat.diffuse_color = (0.42, 0.40, 0.36, 1)
    floor.data.materials.append(mat)
    return sc


def render_sheet(anim, sc, picks=None):
    n = len(anim.frames)
    picks = picks or sorted(set(int(round(x)) for x in np.linspace(0, n - 1, 8)))
    views = [("face_gauche", (2.6, -2.9, 1.7)), ("droite", (-3.6, -0.4, 1.2)), ("dessus", (0.6, -1.2, 4.4))]
    paths = []
    fdir = os.path.join(OUT, "frames")
    os.makedirs(fdir, exist_ok=True)
    for vname, loc in views:
        cam = rs.camera("cam_" + vname, loc, (0, -0.2, 0.9), ortho=3.4)
        row = []
        for fr in picks:
            sc.frame_set(fr)
            p = os.path.join(fdir, "%s_%s_%02d.png" % (anim.id, vname, fr))
            rs.render(sc, cam, p, 300, 360)
            row.append(p)
        rp = os.path.join(fdir, "%s_%s.png" % (anim.id, vname))
        rs.sheet(row, rp)
        paths.append(rp)
    imgs = [rs.load_rgba(p) for p in paths]
    W = max(a.shape[1] for a in imgs)
    stack = np.concatenate([np.pad(a, ((0, 0), (0, W - a.shape[1]), (0, 0))) for a in imgs[::-1]], axis=0)
    out = os.path.join(OUT, "%s_planche.png" % anim.id)
    rs.write_rgba(stack, out)
    return out, picks
