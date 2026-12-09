"""Sons ORIGINAUX du Sanzen Sekai, synthétisés (numpy, aucun enregistrement externe) et écrits en OGG Vorbis mono par le
module audio de Blender (aud).

Lancement : blender -b --factory-startup --python sz_sounds.py -- <dossier de sortie>
(make_sanzen_sekai.py l'appelle avec src/client/resources/assets/minepiece/sounds/sword_tech/sanzen).

Chaque son est fait de couches (souffle filtré, corps grave, partiels métalliques, transitoires) ; la fiche
sword_tech/sanzen_sekai.json les place sur les marqueurs de l'animation (ticks = images Blender / 3) :
  stance      0     mise en garde : souffle retenu, cuir de la poignée, dents sur la tsuka
  whoosh      10-50 moulinet : un passage de lame par tour (hauteur et volume qui montent avec la vitesse)
  vortex      18    tourbillon qui enfle : vent filtré pulsé au rythme des tours, bourdon grave qui monte
  dash        37    départ : appui au sol, éclatement d'air
  step        41 46 50  foulées de la charge
  guard       51    les lames se croisent en garde : claquement d'acier
  slash       52    départ de la coupe : sifflement aigu
  impact      54    triple coupe : trois tranchants décalés + coup sourd
  shockwave   55    onde de pression : grondement et souffle
  ring        57    lames qui vibrent dans la pose finale
  debris      59    débris et graviers qui retombent
"""
import math
import os
import sys

import aud
import numpy as np

SR = 44100
RNG = np.random.default_rng(3000)


def t_axis(dur):
    return np.arange(int(SR * dur)) / SR


def noise(dur, seed=None):
    rng = np.random.default_rng(seed) if seed is not None else RNG
    return rng.standard_normal(int(SR * dur))


def svf(x, fc, q=0.7, mode="band"):
    """Filtre à variables d'état (Chamberlin), fréquence de coupure fc (scalaire ou tableau par échantillon)."""
    fc = np.broadcast_to(np.asarray(fc, dtype=float), x.shape)
    f = 2 * np.sin(np.pi * np.clip(fc, 20, SR / 6) / SR)
    damp = 1.0 / q
    low = band = 0.0
    out = np.empty_like(x)
    for i in range(len(x)):
        high = x[i] - low - damp * band
        band += f[i] * high
        low += f[i] * band
        out[i] = band if mode == "band" else low if mode == "low" else high
    return out


def env_ad(n, attack, decay, shape=2.0):
    """Enveloppe attaque linéaire puis déclin exponentiel (secondes)."""
    t = np.arange(n) / SR
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    d = np.exp(-np.maximum(0, t - attack) / max(decay, 1e-4) * shape)
    return a * d


def bell(n, peak, width):
    """Enveloppe en cloche (peak et width en fraction de la durée)."""
    x = np.linspace(0, 1, n)
    return np.exp(-((x - peak) / width) ** 2)


def place(buf, x, at):
    i = int(at * SR)
    j = min(len(buf), i + len(x))
    if i < len(buf):
        buf[i:j] += x[:j - i]
    return buf


def partials(dur, freqs, decays, amps, seed=0):
    t = t_axis(dur)
    rng = np.random.default_rng(seed)
    out = np.zeros_like(t)
    for f, d, a in zip(freqs, decays, amps):
        out += a * np.sin(2 * np.pi * f * t + rng.uniform(0, 6.28)) * np.exp(-t / d)
    return out


def norm(x, peak=0.9):
    m = np.max(np.abs(x))
    x = x / m * peak if m > 0 else x
    fade = min(len(x), int(0.01 * SR))
    x[-fade:] *= np.linspace(1, 0, fade)
    return x


def write(x, folder, name):
    path = os.path.join(folder, name + ".ogg")
    s = aud.Sound.buffer(norm(x).astype(np.float32).reshape(-1, 1), SR)
    s.write(path, rate=SR, channels=aud.CHANNELS_MONO, format=aud.FORMAT_FLOAT32, container=aud.CONTAINER_OGG,
            codec=aud.CODEC_VORBIS, bitrate=112000)
    return path


# ---------------------------------------------------------------------------------------------------- sons

def whoosh(dur=0.34, lo=500, hi=2600, seed=1):
    n = int(SR * dur)
    shape = bell(n, 0.42, 0.22)
    fc = lo + (hi - lo) * shape
    x = svf(noise(dur, seed), fc, q=2.2) * shape
    x += 0.35 * svf(noise(dur, seed + 1), fc * 2.2, q=6) * shape ** 2   # sifflement de la lame
    return x


def stance():
    dur = 1.1
    t = t_axis(dur)
    breath = svf(noise(dur, 10), 900, q=0.8) * bell(len(t), 0.35, 0.3) * 0.5
    creak = np.zeros_like(t)
    for k, at in enumerate((0.18, 0.26, 0.31, 0.52)):
        c = svf(noise(0.05, 20 + k), 1800 + 400 * k, q=8) * env_ad(int(0.05 * SR), 0.002, 0.02)
        place(creak, c * 0.8, at)
    grip = partials(0.6, [2350, 3720, 5100], [0.05, 0.035, 0.02], [0.25, 0.18, 0.1], 5)
    x = breath + creak
    place(x, grip, 0.55)
    return x


def vortex():
    dur = 1.75
    t = t_axis(dur)
    n = len(t)
    prog = t / dur
    fc = 260 + 1300 * prog ** 1.6
    wind = svf(noise(dur, 30), fc, q=1.4)
    rate = 3.0 + 6.0 * prog ** 1.3                    # tours par seconde (comme l'animation)
    phase = 2 * np.pi * np.cumsum(rate) / SR
    puls = 0.55 + 0.45 * np.abs(np.sin(phase))
    hum_f = 55 + 60 * prog
    hum = np.sin(2 * np.pi * np.cumsum(hum_f) / SR) * 0.35 + np.sin(4 * np.pi * np.cumsum(hum_f) / SR) * 0.12
    amp = np.clip(prog / 0.15, 0, 1) * (0.35 + 0.65 * prog) * (1 - np.clip((prog - 0.93) / 0.07, 0, 1))
    return (wind * puls + hum) * amp


def dash():
    dur = 0.9
    t = t_axis(dur)
    f = 85 * np.exp(-t / 0.08) + 45
    thump = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.12)
    burst = svf(noise(dur, 40), 1400, q=0.7, mode="low") * env_ad(len(t), 0.004, 0.09)
    air = whoosh(0.7, 300, 1800, 41)
    x = thump * 1.0 + burst * 0.7
    place(x, air * 0.8, 0.02)
    return x


def step(seed=50):
    dur = 0.3
    t = t_axis(dur)
    f = 60 * np.exp(-t / 0.05) + 40
    thud = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.07)
    crunch = svf(noise(dur, seed), 2600, q=0.9, mode="high") * env_ad(len(t), 0.002, 0.05) * 0.4
    return thud + crunch


def guard():
    dur = 1.0
    click = svf(noise(0.02, 60), 5000, q=1.0, mode="high") * env_ad(int(0.02 * SR), 0.0005, 0.004)
    metal = partials(dur, [1840, 2975, 4410, 5230, 7350, 2990], [0.25, 0.18, 0.12, 0.09, 0.05, 0.22],
                     [0.6, 0.45, 0.35, 0.25, 0.15, 0.3], 61)
    x = metal
    place(x, click * 1.2, 0.0)
    return x


def slash():
    dur = 0.32
    n = int(SR * dur)
    shape = bell(n, 0.3, 0.16)
    fc = 1500 + 4800 * shape
    x = svf(noise(dur, 70), fc, q=3.0) * shape
    x += 0.4 * svf(noise(dur, 71), fc * 1.6, q=9) * shape ** 3
    return x


def impact():
    dur = 1.7
    t = t_axis(dur)
    x = np.zeros_like(t)
    for k, (at, lo, hi) in enumerate(((0.0, 1200, 4200), (0.045, 1500, 5200), (0.09, 900, 3300))):
        place(x, whoosh(0.16, lo, hi, 80 + k) * 0.9, at)
    boom_t = t_axis(1.5)
    f = 70 * np.exp(-boom_t / 0.1) + 38
    boom = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-boom_t / 0.35)
    body = svf(noise(1.5, 85), 260, q=0.7, mode="low") * np.exp(-boom_t / 0.4)
    shimmer = partials(1.2, [2120, 3380, 4760, 6100], [0.3, 0.22, 0.15, 0.1], [0.25, 0.2, 0.14, 0.08], 86)
    place(x, boom * 1.1 + body * 0.9, 0.06)
    place(x, shimmer * 0.6, 0.1)
    return x


def shockwave():
    dur = 2.2
    t = t_axis(dur)
    rumble = svf(noise(dur, 90), 120, q=0.7, mode="low") * np.exp(-t / 0.7) * 1.4
    blast_fc = 700 * np.exp(-t / 0.5) + 180
    blast = svf(noise(dur, 91), blast_fc, q=1.0) * env_ad(len(t), 0.03, 0.45)
    return rumble + blast


def ring():
    dur = 2.6
    t = t_axis(dur)
    x = partials(dur, [1210, 1216.5, 1985, 3215, 4870], [1.1, 1.0, 0.8, 0.5, 0.3], [0.5, 0.45, 0.35, 0.2, 0.1], 100)
    return x * np.clip(t / 0.01, 0, 1)


def debris():
    dur = 1.9
    t = t_axis(dur)
    x = svf(noise(dur, 110), 150, q=0.7, mode="low") * np.exp(-t / 0.6) * 0.6
    rng = np.random.default_rng(111)
    for k in range(46):
        at = (rng.random() ** 1.8) * (dur - 0.1)
        c = svf(noise(0.06, 120 + k), rng.uniform(700, 3500), q=4) * env_ad(int(0.06 * SR), 0.001, 0.015)
        place(x, c * rng.uniform(0.2, 0.7) * (1 - at / dur), at)
    return x


def build_all(folder):
    os.makedirs(folder, exist_ok=True)
    sounds = {
        "stance": stance(), "whoosh": whoosh(), "vortex": vortex(), "dash": dash(), "step": step(), "guard": guard(),
        "slash": slash(), "impact": impact(), "shockwave": shockwave(), "ring": ring(), "debris": debris(),
    }
    return [write(x, folder, name) for name, x in sounds.items()]


if __name__ == "__main__":
    out = sys.argv[sys.argv.index("--") + 1] if "--" in sys.argv else os.path.join(os.path.dirname(__file__), "sounds")
    for p in build_all(out):
        print("son", p)
