"""
Sons des techniques d'épéiste : sons ORIGINAUX synthétisés avec numpy (bruit filtré, résonances métalliques, coups
graves), aucun échantillon venu d'ailleurs. Réutilise les outils de tools/sounds/make_galaxy_sounds.py (filtres,
enveloppes, réverbération, encodage OGG par Blender, planche de contrôle) sans le modifier.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_sword_tech_sounds.py
Options, après « -- » : noms des sons à refaire ; --sans-planche.

Produit src/client/resources/assets/minepiece/sounds/sword_tech/<nom>.ogg (événements sword_tech.<nom> déclarés dans
assets/minepiece/sounds.json) et tools/sounds/out/sword_tech_sounds.png (forme d'onde + spectrogramme relus du .ogg) :
  draw          « shiiing » : la lame frotte contre la bouche du fourreau puis tinte
  sheathe       « katchin » : la garde claque contre le fourreau (Iai : la coupe apparaît à ce moment)
  slash         coupe rapide : souffle bref qui siffle et descend
  slash_heavy   coupe lourde à deux mains : souffle grave et déchirure de l'air
  air_blade     lame d'air comprimé lancée : claquement, sifflement qui file
  air_spiral    spirale d'air (Pound Ho) : vrombissement tournant qui s'éloigne
  charge        l'air se comprime autour du sabre : souffle qui enfle, sifflement serré
  ground_split  le sol se fend : craquement sec, grondement qui roule
  flame         flammes : bouffée de feu, crépitements
  clang         parade : choc métallique (partiels inharmoniques), queue brillante
  dash          passage éclair : souffle qui passe
  cut           coupe qui apparaît après coup : déchirure nette, petit souffle
  tornado       tornade tranchante : rugissement de vent soutenu, sifflements
  growl         bête spectrale (lion, tigre, dragon) : grondement grave, souffle rauque
  ultimate      coupe ultime : éclat, déchirure énorme, onde grave, longue queue
  gate          Rashomon : deux coups profonds qui résonnent comme un portail
"""
import math
import os
import shutil
import sys
import tempfile
import zlib

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
GALAXY = os.path.join(HERE, "make_galaxy_sounds.py")
with open(GALAXY, encoding="utf-8") as fh:
    _src = fh.read()
_src = _src[:_src.rstrip().rfind("\nmain()")]   # outils seulement (le script Galaxy n'est pas lancé)
G = {"__file__": GALAXY, "__name__": "galaxy_tools"}
exec(compile(_src, GALAXY, "exec"), G)

SR = G["SR"]
ROOT = G["ROOT"]
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "sounds", "sword_tech")
OUT_DIR = os.path.join(ROOT, "tools", "sounds", "out")
PLANCHE = os.path.join(OUT_DIR, "sword_tech_sounds.png")
G["SOUND_DIR"] = SOUND_DIR
SEED = 2026

samples, times, unit, peak1, ramp, smooth, soft = (G[k] for k in ("samples", "times", "unit", "peak1", "ramp", "smooth", "soft"))
lp_mag, hp_mag, bp_mag, fft_filter, causal, tv_filter = (G[k] for k in ("lp_mag", "hp_mag", "bp_mag", "fft_filter", "causal", "tv_filter"))
wobble, hit_env, boom, add_at, ring, crunch, reverb, echo, finish = (G[k] for k in ("wobble", "hit_env", "boom", "add_at", "ring",
                                                                                  "crunch", "reverb", "echo", "finish"))


def noise_band(rng, n, fc_fn, width):
    return unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc_fn(T), width)))


def glide(T, f0, f1, d, curve=1.0):
    u = np.clip(T / d, 0.0, 1.0) ** curve
    return 2.0 ** (math.log2(f0) + math.log2(f1 / f0) * u)


def metal(rng, partials, tau, start, n, amp=1.0, detune=0.003):
    """Résonance métallique : partiels inharmoniques (f, gain, durée relative)."""
    buf = np.zeros(n)
    for f, g, k in partials:
        r = ring(f * (1.0 + detune * rng.standard_normal()), tau * k, attack=0.0006)
        add_at(buf, amp * g * r, start)
    return buf


BLADE = [(1870.0, 1.0, 1.0), (2960.0, 0.7, 0.8), (4180.0, 0.45, 0.6), (5420.0, 0.25, 0.45), (1120.0, 0.35, 1.2)]


def swoosh(rng, n, t0, d, f0, f1, width=0.5):
    t = times(n)
    x = noise_band(rng, n, lambda T: glide(np.maximum(T - t0, 0), f0, f1, d), width)
    env = smooth(ramp(t, t0, t0 + d * 0.35)) * (1.0 - smooth(ramp(t, t0 + d * 0.35, t0 + d)))
    return x * env


# ----------------------------------------------------------------------------------------------------------------------

def draw(rng):
    d = 1.0
    n = samples(d)
    t = times(n)
    scrape = noise_band(rng, n, lambda T: glide(T, 1500.0, 5200.0, 0.16, 0.8), 0.32)
    scrape *= smooth(ramp(t, 0.0, 0.03)) * (1.0 - smooth(ramp(t, 0.1, 0.2)))
    x = 0.8 * scrape + metal(rng, BLADE, 0.32, 0.15, n, 0.9)
    x += 0.3 * swoosh(rng, n, 0.12, 0.3, 2200.0, 700.0)
    return finish(reverb(rng, x, 0.28, 0.3, bright=6000.0), drive=1.1)


def sheathe(rng):
    d = 0.7
    n = samples(d)
    t = times(n)
    slide = noise_band(rng, n, lambda T: glide(T, 3800.0, 1600.0, 0.12), 0.35) * smooth(ramp(t, 0.0, 0.04)) * (1.0 - smooth(ramp(t, 0.08, 0.13)))
    click = metal(rng, [(2650.0, 1.0, 1.0), (4020.0, 0.8, 0.7), (5600.0, 0.4, 0.5), (1430.0, 0.5, 0.9)], 0.06, 0.13, n, 1.4)
    thunk = soft(boom(t, 0.13, 420.0, 180.0, 0.01, 0.05), 1.5)
    tick = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 3000.0, 0.6))) * hit_env(t, 0.13, 0.004, 0.0002)
    x = 0.35 * slide + click + 0.6 * peak1(thunk) + 0.8 * tick
    return finish(reverb(rng, x, 0.22, 0.25, bright=5000.0), drive=1.3)


def slash(rng):
    d = 0.45
    n = samples(d)
    x = swoosh(rng, n, 0.0, 0.32, 3200.0, 650.0, 0.45) + 0.5 * swoosh(rng, n, 0.02, 0.25, 5200.0, 1800.0, 0.25)
    x += 0.15 * metal(rng, BLADE, 0.08, 0.05, n)
    return finish(x, drive=1.2)


def slash_heavy(rng):
    d = 0.8
    n = samples(d)
    t = times(n)
    x = 1.1 * swoosh(rng, n, 0.0, 0.5, 1400.0, 260.0, 0.7) + 0.5 * swoosh(rng, n, 0.05, 0.4, 3600.0, 900.0, 0.35)
    tear = unit(crunch(rng, 0.35, 1400.0, 0.1, 900.0, 0.9))
    add_at(x, 0.6 * tear, 0.12)
    x += 0.7 * peak1(soft(boom(t, 0.14, 160.0, 55.0, 0.05, 0.18), 1.6))
    return finish(reverb(rng, x, 0.3, 0.2, dark=400.0), drive=1.3)


def air_blade(rng):
    d = 1.1
    n = samples(d)
    t = times(n)
    crack = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1800.0, 1.0))) * hit_env(t, 0.0, 0.025, 0.001)
    whistle = noise_band(rng, n, lambda T: glide(T, 2600.0, 900.0, 1.0, 0.7), 0.12)
    whistle *= smooth(ramp(t, 0.01, 0.08)) * (1.0 - smooth(ramp(t, 0.25, 1.0)))
    body = noise_band(rng, n, lambda T: glide(T, 900.0, 300.0, 1.0), 0.8) * hit_env(t, 0.0, 0.3, 0.02)
    x = 0.9 * crack + 0.7 * whistle + 0.6 * body + 0.5 * peak1(boom(t, 0.0, 190.0, 70.0, 0.03, 0.12))
    return finish(reverb(rng, x, 0.35, 0.25), drive=1.3)


def air_spiral(rng):
    d = 1.5
    n = samples(d)
    t = times(n)
    rate = 9.0 + 14.0 * (1.0 - t / d)
    whirl = 0.55 + 0.45 * np.sin(2.0 * np.pi * np.cumsum(rate) / SR)
    roar = noise_band(rng, n, lambda T: glide(T, 1500.0, 420.0, d, 0.6), 0.55) * whirl
    hiss = noise_band(rng, n, lambda T: glide(T, 4200.0, 1600.0, d), 0.25) * (0.6 + 0.4 * np.roll(whirl, 300))
    env = smooth(ramp(t, 0.0, 0.06)) * (1.0 - smooth(ramp(t, 0.35, d))) ** 1.3
    x = (roar + 0.4 * hiss) * env + 0.6 * peak1(boom(t, 0.0, 150.0, 60.0, 0.04, 0.2))
    return finish(reverb(rng, x, 0.4, 0.25), drive=1.2)


def charge(rng):
    d = 1.2
    n = samples(d)
    t = times(n)
    swell = smooth(ramp(t, 0.0, d - 0.08)) ** 1.6 * (1.0 - smooth(ramp(t, d - 0.08, d)))
    air = noise_band(rng, n, lambda T: glide(T, 300.0, 1400.0, d), 0.7)
    tone = noise_band(rng, n, lambda T: glide(T, 700.0, 3000.0, d, 1.4), 0.08)
    flutter = np.clip(1.0 + 0.35 * wobble(rng, n, 18.0), 0.2, None)
    x = (air * flutter + 0.6 * tone) * swell
    return finish(x, drive=1.1)


def ground_split(rng):
    d = 1.8
    n = samples(d)
    t = times(n)
    crack = unit(crunch(rng, 0.6, 900.0, 0.18, 2200.0, 1.0))
    x = np.zeros(n)
    add_at(x, 1.0 * crack, 0.0)
    x += 1.0 * peak1(soft(boom(t, 0.0, 120.0, 38.0, 0.06, 0.45), 1.8))
    rumble = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 160.0, 2))) * hit_env(t, 0.02, 0.6, 0.05)
    x += 0.6 * rumble * np.clip(1.0 + 0.4 * wobble(rng, n, 6.0), 0.2, None)
    for k in range(10):
        add_at(x, 0.3 * unit(crunch(rng, 0.08, 1500.0 + 900 * rng.random(), 0.03, 1500.0)), 0.15 + 0.12 * k + 0.05 * rng.random())
    return finish(reverb(rng, x, 0.6, 0.3, dark=300.0), drive=1.5)


def flame(rng):
    d = 1.1
    n = samples(d)
    t = times(n)
    whoosh = noise_band(rng, n, lambda T: glide(T, 500.0, 1100.0, 0.25), 1.1) * hit_env(t, 0.0, 0.4, 0.05)
    roar = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 380.0, 2))) * hit_env(t, 0.03, 0.5, 0.08)
    x = 0.9 * whoosh + 0.6 * roar * np.clip(1.0 + 0.5 * wobble(rng, n, 14.0), 0.1, None)
    for _ in range(40):
        add_at(x, 0.25 * unit(crunch(rng, 0.012, 2600.0, 0.004, 4000.0, 0.6)), rng.random() * (d - 0.1))
    return finish(reverb(rng, x, 0.3, 0.2), drive=1.3)


def clang(rng):
    d = 1.3
    n = samples(d)
    t = times(n)
    hit = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 2400.0, 1.2))) * hit_env(t, 0.0, 0.01, 0.0003)
    parts = [(1320.0, 1.0, 1.0), (2085.0, 0.8, 0.85), (2930.0, 0.7, 0.7), (3710.0, 0.45, 0.55), (4860.0, 0.3, 0.4), (870.0, 0.4, 1.2)]
    x = hit + metal(rng, parts, 0.45, 0.0, n, 1.2)
    x += 0.4 * peak1(boom(t, 0.0, 300.0, 140.0, 0.01, 0.06))
    return finish(reverb(rng, x, 0.5, 0.35, bright=6500.0), drive=1.2)


def dash(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    x = noise_band(rng, n, lambda T: 2.0 ** (math.log2(500.0) + 2.2 * np.sin(np.pi * np.clip(T / d, 0, 1))), 0.7)
    x *= np.sin(np.pi * np.clip(t / d, 0, 1)) ** 2
    return finish(x, drive=1.1)


def cut(rng):
    d = 0.7
    n = samples(d)
    t = times(n)
    tear = noise_band(rng, n, lambda T: glide(T, 4500.0, 1200.0, 0.12), 0.4) * hit_env(t, 0.0, 0.08, 0.001)
    x = tear + 0.4 * metal(rng, BLADE, 0.12, 0.0, n) + 0.5 * peak1(boom(t, 0.0, 240.0, 90.0, 0.02, 0.1))
    x += 0.4 * swoosh(rng, n, 0.04, 0.4, 1800.0, 500.0)
    return finish(reverb(rng, x, 0.3, 0.3), drive=1.3)


def tornado(rng):
    d = 2.2
    n = samples(d)
    t = times(n)
    env = smooth(ramp(t, 0.0, 0.25)) * (1.0 - smooth(ramp(t, 1.5, d)))
    roar = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 420.0, 1.1))) * np.clip(1.0 + 0.45 * wobble(rng, n, 5.0), 0.2, None)
    howl = noise_band(rng, n, lambda T: 700.0 * 2.0 ** (0.5 * np.sin(2 * np.pi * 1.6 * T)), 0.12)
    hiss = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 3500.0, 0.6))) * np.clip(1.0 + 0.6 * wobble(rng, n, 20.0), 0.1, None)
    x = (roar + 0.45 * howl + 0.3 * hiss) * env
    return finish(reverb(rng, x, 0.5, 0.25), drive=1.3)


def growl(rng):
    d = 1.3
    n = samples(d)
    t = times(n)
    f0 = 62.0 + 10.0 * wobble(rng, n, 3.0)
    pulses = np.maximum(0.0, np.sin(2.0 * np.pi * np.cumsum(f0) / SR)) ** 6
    rasp = pulses * unit(rng.standard_normal(n))
    voice = fft_filter(rasp, lambda f: 1.2 * bp_mag(f, 300.0, 0.6) + 0.8 * bp_mag(f, 780.0, 0.4) + 0.4 * bp_mag(f, 1900.0, 0.35))
    env = smooth(ramp(t, 0.0, 0.18)) * (1.0 - smooth(ramp(t, 0.6, d)))
    breath = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1200.0, 0.9))) * env * 0.25
    x = unit(voice) * env + breath
    return finish(reverb(rng, x, 0.45, 0.35, dark=500.0), drive=1.6)


def ultimate(rng):
    d = 2.8
    n = samples(d)
    t = times(n)
    flash = noise_band(rng, n, lambda T: glide(T, 6000.0, 1500.0, 0.2), 0.5) * hit_env(t, 0.0, 0.12, 0.001)
    x = 1.0 * flash + 1.0 * metal(rng, BLADE, 0.6, 0.0, n, 0.7)
    x += 1.1 * peak1(soft(boom(t, 0.02, 110.0, 32.0, 0.1, 0.9), 2.0))
    wave = noise_band(rng, n, lambda T: glide(T, 1200.0, 160.0, 1.2), 1.0) * hit_env(t, 0.03, 0.7, 0.03)
    x += 0.8 * wave
    x = echo(x, [(0.33, 0.35, 1800.0), (0.71, 0.2, 900.0)])
    return finish(reverb(rng, x, 0.9, 0.35, dark=280.0), drive=1.6)


def gate(rng):
    d = 2.2
    n = samples(d)
    t = times(n)
    x = np.zeros(n)
    for t0 in (0.0, 0.16):
        x += 0.9 * peak1(soft(boom(t, t0, 140.0, 45.0, 0.05, 0.5), 1.8))
        x += 0.6 * metal(rng, [(410.0, 1.0, 1.0), (655.0, 0.7, 0.8), (980.0, 0.5, 0.6), (1530.0, 0.3, 0.5)], 0.7, t0, n)
        x += 0.5 * swoosh(rng, n, t0, 0.25, 2400.0, 500.0)
    return finish(reverb(rng, x, 0.9, 0.4, dark=300.0), drive=1.4)


SOUNDS = [("draw", draw), ("sheathe", sheathe), ("slash", slash), ("slash_heavy", slash_heavy), ("air_blade", air_blade),
          ("air_spiral", air_spiral), ("charge", charge), ("ground_split", ground_split), ("flame", flame), ("clang", clang),
          ("dash", dash), ("cut", cut), ("tornado", tornado), ("growl", growl), ("ultimate", ultimate), ("gate", gate)]


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    with_png = "--sans-planche" not in argv
    wanted = [a for a in argv if not a.startswith("--")]
    todo = [(nm, fn) for nm, fn in SOUNDS if not wanted or nm in wanted]
    os.makedirs(SOUND_DIR, exist_ok=True)
    tmp = tempfile.mkdtemp(prefix="sword_sounds_")
    items = []
    try:
        print("\nTechniques d'épéiste : %d son(s) -> %s" % (len(todo), SOUND_DIR))
        for name, fn in todo:
            rng = np.random.default_rng([SEED, zlib.crc32(name.encode("utf-8"))])
            x = fn(rng)
            ogg, dec, method = G["encode"](x, name, tmp)
            dur = len(dec) / SR
            size = os.path.getsize(ogg)
            pk = 20.0 * math.log10(max(float(np.max(np.abs(dec))), 1e-9))
            lv = 20.0 * math.log10(G["rms"](dec))
            print("  %-13s %5.2f s %6.1f Ko crête %+5.1f dB moyenne %+5.1f dB  %s" % (name, dur, size / 1024.0, pk, lv, method))
            items.append((name, dec, "%.2f s   %.1f Ko   crête %+.1f dBFS   moyenne %+.1f dBFS" % (dur, size / 1024.0, pk, lv)))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    if with_png and items:
        os.makedirs(OUT_DIR, exist_ok=True)
        G["planche"](items, PLANCHE)
        print("Planche : %s" % PLANCHE)


main()
