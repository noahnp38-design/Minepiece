"""
Sons de l'Ope Ope no Mi (Trafalgar Law) : 10 sons ORIGINAUX, entièrement synthétisés ici avec numpy (oscillateurs, bruit
filtré, enveloppes) ; aucun enregistrement ni échantillon venu d'ailleurs. Graine fixe (SEED) et une suite aléatoire par
son : relancer le script redonne exactement les mêmes sons.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_ope_sounds.py
Options, après « -- » :
    -- shambles gamma_pierce    ne refait que ces sons
    -- --sans-planche           ne refait pas la planche PNG

Produit :
  src/client/resources/assets/minepiece/sounds/ope/<nom>.ogg   OGG Vorbis mono 44,1 kHz (seul format lu par Minecraft) :
      room_open      1,6 s  le dôme s'ouvre : souffle grave qui gonfle, nappe cristalline, onde qui s'étend
      room_set       0,6 s  la ROOM se fige : coup sourd et tintement de verre
      room_close     0,9 s  le dôme se referme : souffle qui redescend, petit « pop »
      shambles       0,5 s  échange de places : déclic, zap qui descend puis remonte, deux souffles croisés
      takt_lift      1,2 s  soulèvement : grondement qui monte, cailloux qui s'entrechoquent
      takt_throw     0,7 s  lancer : coup sourd et souffle rapide
      counter_shock  1,0 s  décharge électrique : claquement, bourdonnement, crépitements
      gamma_charge   0,6 s  la lame verte se forme : sifflement d'énergie qui monte
      gamma_pierce   1,1 s  la lame traverse : « shwing », coup sourd, résonance d'énergie
      amputate       0,45 s coupe (clic gauche dans la ROOM) : « shing » clair, tintement, note cristalline
    (événements ope.* déclarés dans assets/minepiece/sounds.json, enregistrés par
     minepiece.noah.ability.ope.OpeSounds)
  tools/sounds/out/ope_sounds.png   planche de contrôle : forme d'onde et spectrogramme de chaque son, RELUS depuis le .ogg

Chaîne, outils de base, encodage et planche repris de make_magu_sounds.py.
"""
import math
import os
import shutil
import sys
import tempfile
import wave
import zlib

import bpy
import numpy as np

SR = 44100
SEED = 2010
TARGET = 10.0 ** (-1.0 / 20.0)  # crête finale : -1 dBFS
BITRATE = 96  # kbit/s (mono)

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "sounds", "ope")
OUT_DIR = os.path.join(ROOT, "tools", "sounds", "out")
PLANCHE = os.path.join(OUT_DIR, "ope_sounds.png")

# ----------------------------------------------------------------------------------------------------------------------
# Outils de base
# ----------------------------------------------------------------------------------------------------------------------

def samples(d):
    """Nombre d'échantillons pour d secondes, arrondi à 10 ms (une image du séquenceur à 100 i/s)."""
    return int(round(d * 100)) * (SR // 100)


def times(n):
    return np.arange(n) / SR


def rms(x):
    return float(np.sqrt(np.mean(x * x))) + 1e-12


def unit(x):
    """Ramené à une valeur efficace de 1."""
    return x / rms(x)


def peak1(x):
    """Ramené à une crête de 1."""
    p = float(np.max(np.abs(x)))
    return x / p if p > 0 else x


def ramp(t, a, b):
    return np.clip((t - a) / (b - a), 0.0, 1.0)


def smooth(u):
    return u * u * (3.0 - 2.0 * u)


def soft(x, drive):
    """Saturation douce (tanh) : arrondit les crêtes et ajoute des harmoniques, sans écrêtage dur."""
    return np.tanh(drive * x) / np.tanh(drive)


def osc(freq, phase=0.0):
    """Sinus de fréquence variable (tableau de Hz, un par échantillon)."""
    return np.sin(2.0 * np.pi * np.cumsum(freq) / SR + phase)


def lp_mag(f, fc, order=2):
    return 1.0 / np.sqrt(1.0 + (f / fc) ** (2 * order))


def hp_mag(f, fc, order=2):
    return 1.0 / np.sqrt(1.0 + (fc / np.maximum(f, 1e-3)) ** (2 * order))


def bp_mag(f, fc, width):
    """Passe-bande en cloche sur l'échelle des octaves (width : écart type en octaves)."""
    return np.exp(-0.5 * (np.log2(np.maximum(f, 1.0) / fc) / width) ** 2)


def fft_filter(x, mag):
    """Filtre fixe à phase nulle (mag : fonction des fréquences en Hz)."""
    n = len(x)
    nfft = 1 << int(math.ceil(math.log2(n + SR // 2)))
    f = np.fft.rfftfreq(nfft, 1.0 / SR)
    return np.fft.irfft(np.fft.rfft(x, nfft) * mag(f), nfft)[:n]


def convolve(x, h):
    nfft = 1 << int(math.ceil(math.log2(len(x) + len(h) - 1)))
    return np.fft.irfft(np.fft.rfft(x, nfft) * np.fft.rfft(h, nfft), nfft)[:len(x)]


def biquad_ir(kind, f0, q=0.7071):
    """Réponse impulsionnelle d'un biquad (formules RBJ) : sert aux filtres causaux (aucun pré-écho avant une attaque)."""
    w = 2.0 * math.pi * f0 / SR
    cw, sw = math.cos(w), math.sin(w)
    al = sw / (2.0 * q)
    if kind == "lp":
        b = [(1 - cw) / 2, 1 - cw, (1 - cw) / 2]
    elif kind == "hp":
        b = [(1 + cw) / 2, -(1 + cw), (1 + cw) / 2]
    else:
        b = [al, 0.0, -al]
    a0 = 1.0 + al
    b = [c / a0 for c in b]
    a1, a2 = -2.0 * cw / a0, (1.0 - al) / a0
    length = int(SR * min(1.5, 12.0 * q / (math.pi * f0) + 0.02))
    h = np.zeros(length)
    x1 = x2 = y1 = y2 = 0.0
    for i in range(length):
        x0 = 1.0 if i == 0 else 0.0
        y0 = b[0] * x0 + b[1] * x1 + b[2] * x2 - a1 * y1 - a2 * y2
        h[i] = y0
        x2, x1, y2, y1 = x1, x0, y1, y0
    return h


def causal(x, kind, f0, q=0.7071):
    return convolve(x, biquad_ir(kind, f0, q))


def tv_filter(x, gain, nfft=2048, hop=256):
    """Filtre qui change dans le temps : gain(T, F) (T en s, colonne ; F en Hz, ligne), appliqué par trames (STFT)."""
    n = len(x)
    half = nfft // 2
    win = 0.5 - 0.5 * np.cos(2.0 * np.pi * np.arange(nfft) / nfft)
    xp = np.concatenate([np.zeros(half), x, np.zeros(nfft)])
    frames = (len(xp) - nfft) // hop + 1
    idx = np.arange(nfft)[None, :] + hop * np.arange(frames)[:, None]
    spec = np.fft.rfft(xp[idx] * win, axis=1)
    T = (np.arange(frames) * hop / SR)[:, None]
    F = np.fft.rfftfreq(nfft, 1.0 / SR)[None, :]
    spec *= gain(T, F)
    fr = np.fft.irfft(spec, nfft, axis=1) * win
    y = np.zeros(len(xp))
    wsum = np.zeros(len(xp))
    w2 = win * win
    for i in range(frames):
        y[i * hop:i * hop + nfft] += fr[i]
        wsum[i * hop:i * hop + nfft] += w2
    return (y / np.maximum(wsum, 1e-6))[half:half + n]


def wobble(rng, n, rate):
    """Modulation lente aléatoire (écart type 1), variations autour de « rate » Hz."""
    w = fft_filter(rng.standard_normal(n + SR), lambda f: lp_mag(f, rate, 2))[SR // 2:SR // 2 + n]
    return w / (np.std(w) + 1e-12)


def hit_env(t, t0, tau, attack=0.001):
    """Enveloppe de choc : nulle avant t0, montée en cosinus (attack), puis décroissance exponentielle (tau)."""
    u = t - t0
    a = 0.5 - 0.5 * np.cos(np.pi * np.clip(u / attack, 0.0, 1.0))
    return np.where(u < 0, 0.0, a * np.exp(-np.maximum(u - attack, 0.0) / tau))


def boom(t, t0, f_hi, f_lo, sweep, tau, attack=0.0015, phase=0.0):
    """Coup grave : sinus qui glisse de f_hi à f_lo (constante sweep) et s'éteint (tau)."""
    u = np.maximum(t - t0, 0.0)
    f = np.where(t >= t0, f_lo + (f_hi - f_lo) * np.exp(-u / sweep), 0.0)
    return osc(f, phase) * hit_env(t, t0, tau, attack)


def add_at(buf, sig, t0):
    i = int(round(t0 * SR))
    if i < 0 or i >= len(buf):
        return
    m = min(len(sig), len(buf) - i)
    buf[i:i + m] += sig[:m]


def band_bank(rng, centers, width, seconds=1.0):
    """Réserves de bruit filtré (une par bande) où l'on découpe des grains."""
    return {c: unit(fft_filter(rng.standard_normal(int(SR * seconds)), lambda f, c=c: bp_mag(f, c, width)))
            for c in centers}


def grain(rng, src, length, tau, attack=0.0002):
    """Grain de bruit très bref (clic, craquement) découpé dans src."""
    m = max(16, int(length * SR))
    start = int(rng.integers(0, len(src) - m))
    u = np.arange(m) / SR
    env = np.minimum(u / attack, 1.0) * np.exp(-u / tau)
    k = min(m, int(0.0006 * SR))
    env[-k:] *= np.linspace(1.0, 0.0, k)
    return src[start:start + m] * env


def ring(f, tau, attack=0.0003):
    """Résonance amortie (pierre qui tinte, coup sourd)."""
    m = int(SR * tau * 7.0)
    u = np.arange(m) / SR
    return np.sin(2.0 * np.pi * f * u) * np.exp(-u / tau) * np.minimum(u / attack, 1.0)


def crunch(rng, length, center, tau, density, width=0.7):
    """Bruit granuleux : impulsions serrées d'amplitudes très inégales, filtrées autour de center (roche qui casse)."""
    m = max(32, int(length * SR))
    out = np.zeros(m)
    k = max(2, rng.poisson(density * length))
    pos = rng.integers(0, m, k)
    np.add.at(out, pos, rng.standard_normal(k) * np.exp(rng.normal(0.0, 0.8, k)))
    out = fft_filter(out, lambda f: bp_mag(f, center, width))
    u = np.arange(m) / SR
    env = np.minimum(u / 0.0004, 1.0) * np.exp(-u / tau)
    j = min(m, int(0.002 * SR))
    env[-j:] *= np.linspace(1.0, 0.0, j)
    return out * env


def reverb(rng, x, tau, wet, bright=5000.0, dark=600.0, predelay=0.012):
    """Réverbération synthétique : convolution par un bruit qui décroît et s'assombrit (espace large, sans écho net)."""
    m = int(SR * min(tau * 5.0, 4.0))
    u = np.arange(m) / SR
    ir = rng.standard_normal(m) * np.exp(-u / tau)
    ir = tv_filter(ir, lambda T, F: lp_mag(F, dark + (bright - dark) * np.exp(-T / (0.5 * tau)), 2))
    ir *= np.minimum(u / 0.004, 1.0)
    ir = np.concatenate([np.zeros(int(predelay * SR)), ir])
    w = convolve(x, ir / math.sqrt(float(np.sum(ir * ir))))
    return x + wet * w * (rms(x) / rms(w))


def echo(x, taps):
    """Copies retardées, atténuées et assombries : taps = (retard s, gain, coupure passe-bas Hz)."""
    y = x.copy()
    for d, g, fc in taps:
        k = int(d * SR)
        if k >= len(x):
            continue
        s = np.zeros_like(x)
        s[k:] = x[:len(x) - k]
        y += g * fft_filter(s, lambda f, fc=fc: lp_mag(f, fc, 2))
    return y


def finish(x, drive=1.2, fade_in=0.003, fade_out=0.012):
    """Coupe-bas 20 Hz, saturation douce, fondus (sans clic), crête à -1 dBFS. Le fondu de sortie s'achève 256
    échantillons (6 ms) avant la fin, suivis de silence : certains décodeurs (Audaspace, par exemple) lâchent les 128
    derniers échantillons des sons courts, alors que le fichier déclare bien la longueur exacte."""
    x = causal(x, "hp", 20.0)
    x = peak1(x)
    if drive > 0:
        x = soft(x, drive)
    n = len(x)
    fi, fo, pad = int(fade_in * SR), int(fade_out * SR), 256
    x[:fi] *= 0.5 - 0.5 * np.cos(np.pi * np.arange(fi) / fi)
    x[n - pad - fo:n - pad] *= 0.5 + 0.5 * np.cos(np.pi * np.arange(1, fo + 1) / fo)
    x[n - pad:] = 0.0
    return x * (TARGET / float(np.max(np.abs(x))))



# ----------------------------------------------------------------------------------------------------------------------
# Matière de l'Ope Ope : nappe cristalline (la ROOM), souffles, zaps, électricité, énergie verte
# ----------------------------------------------------------------------------------------------------------------------

def shimmer(rng, t, base, spread=0.004):
    """Nappe cristalline : partiels inharmoniques un peu désaccordés deux à deux (battements lents)."""
    x = np.zeros_like(t)
    for k, r in enumerate((1.0, 1.5, 2.0, 2.997, 4.01)):
        for det in (-spread, spread):
            f = base * r * (1.0 + det + 0.002 * rng.standard_normal())
            x += np.sin(2.0 * np.pi * f * t + rng.uniform(0.0, 2.0 * np.pi)) / (k + 1)
    return x


def sweep_noise(rng, n, f0, f1, dur, width=0.6, t0=0.0):
    """Bruit dont la bande passe glisse de f0 à f1 (en échelle log) entre t0 et t0 + dur."""
    return tv_filter(rng.standard_normal(n),
                     lambda T, F: bp_mag(F, f0 * (f1 / f0) ** np.clip((T - t0) / dur, 0.0, 1.0), width))


def saw(freq, harmonics=14):
    """Dent de scie à bande limitée (somme d'harmoniques), fréquence variable."""
    ph = 2.0 * np.pi * np.cumsum(freq) / SR
    return sum(np.sin(k * ph) / k for k in range(1, harmonics + 1))


def bell(f, tau):
    """Tintement de verre : partiels inharmoniques qui s'éteignent de plus en plus vite."""
    out = ring(f, tau)
    for r, g, k in ((2.76, 0.5, 0.5), (5.40, 0.25, 0.3), (8.93, 0.12, 0.2)):
        p = ring(f * r, tau * k)
        out[:len(p)] += g * p
    return out


def room_open(rng):
    d = 1.6
    n = samples(d)
    t = times(n)
    f = 46.0 + 32.0 * smooth(ramp(t, 0.0, 0.9))
    hum = osc(f) + 0.5 * osc(2.0 * f, 0.3) + 0.22 * osc(3.01 * f, 1.1)
    hum *= smooth(ramp(t, 0.0, 0.22)) * (1.0 - 0.6 * smooth(ramp(t, 0.55, d)))
    hum *= 1.0 + 0.12 * wobble(rng, n, 3.0)
    wh = sweep_noise(rng, n, 220.0, 2600.0, 0.9)
    wh *= smooth(ramp(t, 0.02, 0.32)) * np.exp(-np.maximum(t - 0.45, 0.0) / 0.35)
    sh = shimmer(rng, t, 523.0) * smooth(ramp(t, 0.12, 0.6)) * np.exp(-np.maximum(t - 0.65, 0.0) / 0.45)
    th = boom(t, 0.0, 130.0, 45.0, 0.05, 0.3, attack=0.006)
    x = 0.9 * unit(hum) + 0.45 * unit(wh) + 0.2 * unit(sh) + 1.6 * th
    x = reverb(rng, x, 0.55, 0.35, bright=6500.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.25, d))
    return finish(x, drive=1.3, fade_in=0.004)


def room_set(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    x = 1.1 * boom(t, 0.0, 170.0, 60.0, 0.03, 0.12, attack=0.002)
    b = np.zeros(n)
    add_at(b, bell(1180.0, 0.16), 0.004)
    add_at(b, 0.6 * bell(1770.0, 0.11), 0.012)
    x += 0.35 * peak1(b)
    sh = shimmer(rng, t, 784.0) * hit_env(t, 0.0, 0.18, 0.01)
    x += 0.08 * unit(sh)
    x = reverb(rng, x, 0.35, 0.3, bright=7000.0, dark=700.0)
    x *= 1.0 - smooth(ramp(t, d - 0.12, d))
    return finish(x, drive=1.15)


def room_close(rng):
    d = 0.9
    n = samples(d)
    t = times(n)
    f = 80.0 - 38.0 * smooth(ramp(t, 0.0, 0.7))
    hum = (osc(f) + 0.45 * osc(2.0 * f, 0.5)) * smooth(ramp(t, 0.0, 0.08)) * np.exp(-t / 0.4)
    wh = sweep_noise(rng, n, 2400.0, 200.0, 0.6)
    wh *= smooth(ramp(t, 0.0, 0.1)) * np.exp(-np.maximum(t - 0.2, 0.0) / 0.2)
    sh = shimmer(rng, t, 659.0) * np.exp(-t / 0.22)
    pop = boom(t, 0.62, 320.0, 90.0, 0.012, 0.05, attack=0.001)
    x = 0.8 * unit(hum) + 0.45 * unit(wh) + 0.18 * unit(sh) + 0.9 * pop
    x = reverb(rng, x, 0.4, 0.3, bright=5000.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.15, d))
    return finish(x, drive=1.2)


def shambles(rng):
    d = 0.5
    n = samples(d)
    t = times(n)
    bank = band_bank(rng, (3500.0, 6000.0), 0.4, 0.5)
    x = np.zeros(n)
    add_at(x, 0.9 * peak1(grain(rng, bank[3500.0], 0.01, 0.002)), 0.0)
    add_at(x, 0.5 * peak1(grain(rng, bank[6000.0], 0.008, 0.0015)), 0.13)
    f = np.where(t < 0.12, 1900.0 * (300.0 / 1900.0) ** np.clip(t / 0.09, 0.0, 1.0),
                 300.0 * (1700.0 / 300.0) ** np.clip((t - 0.12) / 0.1, 0.0, 1.0))
    zap = (osc(f) + 0.4 * osc(2.0 * f, 0.7)) * (hit_env(t, 0.0, 0.07, 0.002) + hit_env(t, 0.12, 0.1, 0.004))
    s1 = sweep_noise(rng, n, 600.0, 4500.0, 0.14) * hit_env(t, 0.0, 0.08, 0.01)
    s2 = sweep_noise(rng, n, 4500.0, 600.0, 0.14, t0=0.1) * hit_env(t, 0.1, 0.1, 0.01)
    th = boom(t, 0.11, 140.0, 55.0, 0.02, 0.08)
    x += 0.35 * peak1(zap) + 0.3 * peak1(s1) + 0.3 * peak1(s2) + 0.6 * th
    x = reverb(rng, x, 0.18, 0.25, bright=7000.0, dark=900.0)
    x *= 1.0 - smooth(ramp(t, d - 0.1, d))
    return finish(x, drive=1.2, fade_in=0.001)


def takt_lift(rng):
    d = 1.2
    n = samples(d)
    t = times(n)
    rum = fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 140.0, 3))
    rum *= smooth(ramp(t, 0.0, 0.5)) * (1.0 + 0.3 * wobble(rng, n, 6.0))
    f = 90.0 + 140.0 * smooth(ramp(t, 0.05, 0.9))
    tone = (osc(f) + 0.5 * osc(2.0 * f, 0.2) + 0.25 * osc(3.0 * f, 0.9)) * smooth(ramp(t, 0.05, 0.4))
    rat = np.zeros(n)
    for _ in range(26):
        t0 = 0.05 + 0.85 * rng.random() ** 1.6
        add_at(rat, rng.uniform(0.3, 1.0) * crunch(rng, 0.05, rng.uniform(900.0, 2600.0), 0.012, 900.0), t0)
    sh = shimmer(rng, t, 698.0) * smooth(ramp(t, 0.2, 0.8))
    x = 0.8 * unit(rum) + 0.5 * unit(tone) + 0.55 * peak1(rat) + 0.12 * unit(sh)
    x = reverb(rng, x, 0.35, 0.3, bright=5000.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.3, d))
    return finish(x, drive=1.3, fade_in=0.01)


def takt_throw(rng):
    d = 0.7
    n = samples(d)
    t = times(n)
    wh = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(
        F, np.where(T < 0.12, 350.0 * (2000.0 / 350.0) ** np.clip(T / 0.12, 0.0, 1.0),
                    2000.0 * (500.0 / 2000.0) ** np.clip((T - 0.12) / 0.4, 0.0, 1.0)), 0.55))
    wh *= smooth(ramp(t, 0.0, 0.1)) * np.exp(-np.maximum(t - 0.14, 0.0) / 0.15)
    th = boom(t, 0.01, 110.0, 42.0, 0.03, 0.14, attack=0.003)
    x = 0.7 * peak1(wh) + 1.0 * th
    x = reverb(rng, x, 0.2, 0.2, bright=5000.0, dark=600.0)
    x *= 1.0 - smooth(ramp(t, d - 0.15, d))
    return finish(x, drive=1.3)


def counter_shock(rng):
    d = 1.0
    n = samples(d)
    t = times(n)
    crack = causal(rng.standard_normal(n), "hp", 900.0) * hit_env(t, 0.0, 0.01, 0.0003)
    crack += 0.6 * fft_filter(np.concatenate([crunch(rng, 0.08, 3200.0, 0.02, 9000.0, 1.0), np.zeros(n)])[:n],
                              lambda f: np.ones_like(f))
    th = boom(t, 0.0, 150.0, 45.0, 0.025, 0.2, attack=0.002)
    f = 112.0 * (1.0 + 0.04 * wobble(rng, n, 25.0))
    gate = 0.6 + 0.4 * np.clip(wobble(rng, n, 30.0), -1.0, 1.0)
    buzz = fft_filter(saw(f), lambda fr: lp_mag(fr, 3500.0, 2)) * gate * hit_env(t, 0.005, 0.3, 0.01)
    bank = band_bank(rng, (1800.0, 3000.0, 5000.0), 0.5, 0.5)
    cr = np.zeros(n)
    for _ in range(40):
        t0 = 0.02 + 0.7 * rng.random() ** 2.0
        c = (1800.0, 3000.0, 5000.0)[int(rng.integers(0, 3))]
        add_at(cr, rng.uniform(0.2, 1.0) * grain(rng, bank[c], 0.006, 0.0015) * math.exp(-t0 / 0.35), t0)
    x = 0.8 * peak1(crack) + 1.0 * th + 0.35 * peak1(buzz) + 0.5 * peak1(cr)
    x = reverb(rng, x, 0.25, 0.25, bright=7000.0, dark=800.0)
    x *= 1.0 - smooth(ramp(t, d - 0.15, d))
    return finish(x, drive=1.4, fade_in=0.0005)


def gamma_charge(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    f = 220.0 * (4.0 ** smooth(ramp(t, 0.0, 0.5)))
    tone = osc(f) + 0.45 * osc(2.0 * f, 0.4) + 0.2 * osc(3.0 * f, 1.3)
    tone *= 1.0 + 0.25 * np.sin(2.0 * np.pi * 18.0 * t)
    hiss = sweep_noise(rng, n, 1500.0, 5000.0, 0.5, 0.5)
    env = smooth(ramp(t, 0.0, 0.45)) * (1.0 - smooth(ramp(t, 0.5, d)))
    x = (0.6 * unit(tone) + 0.25 * unit(hiss)) * env
    x = reverb(rng, x, 0.2, 0.25, bright=7000.0, dark=900.0)
    return finish(x, drive=1.2, fade_in=0.01)


def gamma_pierce(rng):
    d = 1.1
    n = samples(d)
    t = times(n)
    sw = sweep_noise(rng, n, 6500.0, 1400.0, 0.09, 0.45) * hit_env(t, 0.0, 0.05, 0.004)
    th = boom(t, 0.03, 120.0, 40.0, 0.03, 0.22, attack=0.003)
    vib = 1.0 + 0.008 * np.sin(2.0 * np.pi * 6.0 * t)
    en = np.zeros(n)
    for r, g in ((1.0, 1.0), (2.0, 0.5), (3.0, 0.3), (4.02, 0.15)):
        en += g * (osc(330.0 * r * vib * 1.003) + osc(330.0 * r * vib * 0.997, 0.8))
    en *= hit_env(t, 0.03, 0.4, 0.02) * (1.0 + 0.2 * np.sin(2.0 * np.pi * 9.0 * t))
    grum = fft_filter(saw(np.full(n, 70.0), 6), lambda fr: lp_mag(fr, 400.0, 2)) * hit_env(t, 0.03, 0.25, 0.01)
    x = 0.6 * peak1(sw) + 1.0 * th + 0.35 * peak1(en) + 0.25 * peak1(grum)
    x = reverb(rng, x, 0.35, 0.3, bright=6500.0, dark=700.0)
    x *= 1.0 - smooth(ramp(t, d - 0.2, d))
    return finish(x, drive=1.3, fade_in=0.0005)


def amputate(rng):
    """Amputate (clic gauche dans la ROOM) : « shing » bref et clair, tintement métallique, la note cristalline de la
    ROOM qui résonne à peine."""
    d = 0.45
    n = samples(d)
    t = times(n)
    sw = sweep_noise(rng, n, 9000.0, 2200.0, 0.07, 0.5) * hit_env(t, 0.0, 0.05, 0.002)
    wh = sweep_noise(rng, n, 1800.0, 600.0, 0.12, 0.8) * hit_env(t, 0.0, 0.09, 0.008)
    sh = shimmer(rng, t, 1320.0, 0.003) * hit_env(t, 0.01, 0.16, 0.01)
    x = np.zeros(n)
    add_at(x, 0.5 * peak1(bell(2350.0, 0.09)), 0.004)
    x += 0.7 * peak1(sw) + 0.35 * peak1(wh) + 0.22 * peak1(sh)
    x = reverb(rng, x, 0.15, 0.22, bright=8000.0, dark=1200.0)
    x *= 1.0 - smooth(ramp(t, d - 0.08, d))
    return finish(x, drive=1.15, fade_in=0.0005)


SOUNDS = [
    ("room_open", room_open),
    ("room_set", room_set),
    ("room_close", room_close),
    ("shambles", shambles),
    ("takt_lift", takt_lift),
    ("takt_throw", takt_throw),
    ("counter_shock", counter_shock),
    ("gamma_charge", gamma_charge),
    ("gamma_pierce", gamma_pierce),
    ("amputate", amputate),
]

# ----------------------------------------------------------------------------------------------------------------------
# Encodage OGG Vorbis (Blender) et vérification
# ----------------------------------------------------------------------------------------------------------------------

def write_wav(path, x):
    pcm = np.clip(np.round(x * 32767.0), -32768, 32767).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


def encode_mixdown(wav_path, ogg_path, n):
    """WAV -> bande son du séquenceur -> mixage OGG/Vorbis mono 44,1 kHz (FFmpeg de Blender)."""
    scene = bpy.context.scene
    scene.render.fps = 100
    scene.render.fps_base = 1.0
    se = scene.sequence_editor or scene.sequence_editor_create()
    for s in list(se.strips):
        se.strips.remove(s)
    strip = se.strips.new_sound(os.path.basename(wav_path), wav_path, 1, 1)
    snd = strip.sound
    scene.frame_start = 1
    scene.frame_end = n // (SR // 100)
    try:
        res = bpy.ops.sound.mixdown(filepath=ogg_path, check_existing=False, relative_path=False, container="OGG",
                                    codec="VORBIS", format="S16", mixrate=SR, channels="MONO", bitrate=BITRATE)
    finally:
        se.strips.remove(strip)
        bpy.data.sounds.remove(snd)
    if "FINISHED" not in res:
        raise RuntimeError("mixdown : %s" % res)


def encode_aud(x, ogg_path):
    """Repli : écriture directe par Audaspace."""
    import aud
    snd = aud.Sound.buffer(x.astype(np.float32).reshape(-1, 1), SR)
    snd.write(ogg_path, SR, aud.CHANNELS_MONO, aud.FORMAT_S16, aud.CONTAINER_OGG, aud.CODEC_VORBIS, BITRATE * 1000, 4096)


def decode(ogg_path):
    import aud
    data = np.asarray(aud.Sound(ogg_path).data(), dtype=np.float64)
    return data[:, 0] if data.ndim == 2 else data


def is_vorbis(path):
    with open(path, "rb") as f:
        head = f.read(256)
    return head[:4] == b"OggS" and b"vorbis" in head


_CRC_TABLE = []


def ogg_crc(data):
    """CRC des pages Ogg (polynôme 0x04C11DB7, sans réflexion, départ à 0)."""
    if not _CRC_TABLE:
        for i in range(256):
            r = i << 24
            for _ in range(8):
                r = ((r << 1) ^ 0x04C11DB7) if r & 0x80000000 else (r << 1)
            _CRC_TABLE.append(r & 0xFFFFFFFF)
    crc = 0
    for b in data:
        crc = ((crc << 8) & 0xFFFFFFFF) ^ _CRC_TABLE[((crc >> 24) ^ b) & 0xFF]
    return crc


def fix_serial(path, serial):
    """FFmpeg tire au hasard le numéro de flux Ogg : on le remplace par un numéro fixe (et on recalcule le CRC de chaque
    page), pour que le fichier soit identique octet pour octet d'un lancement à l'autre (le son l'est déjà). Ne touche à
    rien si la structure ou un CRC d'origine ne correspond pas à ce qui est attendu."""
    with open(path, "rb") as f:
        data = bytearray(f.read())
    pages = []
    i = 0
    while i < len(data):
        if data[i:i + 4] != b"OggS" or i + 27 > len(data):
            return False
        nseg = data[i + 26]
        size = 27 + nseg + sum(data[i + 27:i + 27 + nseg])
        page = bytearray(data[i:i + size])
        stored = int.from_bytes(page[22:26], "little")
        page[22:26] = b"\0\0\0\0"
        if ogg_crc(page) != stored:
            return False
        pages.append((i, size))
        i += size
    for i, size in pages:
        data[i + 14:i + 18] = serial.to_bytes(4, "little")
        data[i + 22:i + 26] = b"\0\0\0\0"
        data[i + 22:i + 26] = ogg_crc(data[i:i + size]).to_bytes(4, "little")
    with open(path, "wb") as f:
        f.write(data)
    return True


def encode(x, name, tmp):
    """Encode et relit ; si le décodage dépasse 0 dBFS (dépassement du codec), baisse un peu et recommence."""
    ogg = os.path.join(SOUND_DIR, name + ".ogg")
    method = "mixdown"
    for _ in range(4):
        wav = os.path.join(tmp, name + ".wav")
        write_wav(wav, x)
        try:
            encode_mixdown(wav, ogg, len(x))
            method = "mixdown"
        except Exception as e:  # noqa: BLE001
            print("  ! mixage Blender impossible pour %s (%s) : repli sur aud.Sound.write" % (name, e))
            encode_aud(x, ogg)
            method = "aud"
        if not is_vorbis(ogg):
            raise RuntimeError("%s : le fichier produit n'est pas un OGG Vorbis" % ogg)
        if not fix_serial(ogg, zlib.crc32(("ope/" + name).encode("utf-8")) & 0x7FFFFFFF):
            print("  ! %s : numéro de flux Ogg laissé tel quel (fichier non identique d'un lancement à l'autre)" % name)
        dec = decode(ogg)
        if float(np.max(np.abs(dec))) < 0.995:
            return ogg, dec, method
        x = x * 0.95
    return ogg, dec, method


# ----------------------------------------------------------------------------------------------------------------------
# Planche de contrôle (forme d'onde + spectrogramme)
# ----------------------------------------------------------------------------------------------------------------------

# palette « ROOM » : noir, bleu nuit, bleu, cyan, blanc froid
CMAP = np.array([[0.0, 0.00, 0.00, 0.02], [0.2, 0.03, 0.08, 0.25], [0.4, 0.06, 0.30, 0.60],
                 [0.6, 0.20, 0.70, 0.90], [0.8, 0.60, 0.92, 1.00], [1.0, 0.95, 1.00, 1.00]])
F_LO, F_HI = 25.0, 16000.0


def colormap(v):
    v = np.clip(v, 0.0, 1.0)
    return np.stack([np.interp(v, CMAP[:, 0], CMAP[:, c]) for c in (1, 2, 3)], axis=-1)


def stft_mag(x, nfft, hop):
    win = 0.5 - 0.5 * np.cos(2.0 * np.pi * np.arange(nfft) / nfft)
    xp = np.concatenate([np.zeros(nfft // 2), x, np.zeros(nfft)])
    frames = (len(xp) - nfft) // hop + 1
    idx = np.arange(nfft)[None, :] + hop * np.arange(frames)[:, None]
    return np.abs(np.fft.rfft(xp[idx] * win, axis=1)) / (np.sum(win) / 2.0)


def spectrogram(x, w, h):
    """Image (h, w, 3) : temps en colonnes, fréquences en lignes (log, aigus en haut), -75..0 dB (relatif au son)."""
    hop = 128
    fine = stft_mag(x, 4096, hop)  # graves : bonne résolution en fréquence
    sharp = stft_mag(x, 1024, hop)  # médiums / aigus : bonne résolution en temps
    ref = max(float(fine.max()), float(sharp.max()), 1e-9)
    freqs = F_LO * (F_HI / F_LO) ** (1.0 - np.arange(h) / (h - 1.0))
    cols = np.clip(np.round(((np.arange(w) + 0.5) / w * len(x)) / hop).astype(int), 0, fine.shape[0] - 1)
    img = np.zeros((h, w))
    for mag, nfft, rows in ((fine, 4096, freqs < 250.0), (sharp, 1024, freqs >= 250.0)):
        if not rows.any():
            continue
        b = freqs[rows] * nfft / SR
        b0 = np.clip(np.floor(b).astype(int), 0, mag.shape[1] - 2)
        fr = (b - b0)[:, None]
        m = mag[cols][:, b0].T * (1 - fr) + mag[cols][:, b0 + 1].T * fr
        img[rows] = m
    db = 20.0 * np.log10(np.maximum(img, 1e-12) / ref)
    return colormap((db + 75.0) / 75.0)


def planche(items, path):
    import blf
    import imbuf
    cols_n, lm, pw, th, wh, sh, gap = 2, 52, 610, 24, 64, 128, 22
    cw = lm + pw + 22
    ch = th + wh + 4 + sh + gap
    rows_n = (len(items) + cols_n - 1) // cols_n
    W, H = cols_n * cw, 44 + rows_n * ch
    img = np.zeros((H, W, 3))
    img[:] = (0.07, 0.08, 0.1)
    texts = [(14, 26, 15, "Ope Ope no Mi : sons synthétisés (relus depuis les .ogg) - forme d'onde, spectrogramme "
                           "25 Hz - 16 kHz (log), -75..0 dB ; traits : 0,1 s / 0,5 s", (0.95, 0.92, 0.9))]
    for i, (name, x, info) in enumerate(items):
        x0 = (i % cols_n) * cw + lm
        y0 = 44 + (i // cols_n) * ch
        dur = len(x) / SR
        texts.append((x0, y0 + 17, 14, name, (0.6, 0.88, 1.0)))
        texts.append((x0 + 180, y0 + 17, 12, info, (0.85, 0.8, 0.8)))
        # forme d'onde : min/max par colonne, valeur efficace par-dessus
        wy = y0 + th
        img[wy:wy + wh, x0:x0 + pw] = (0.15, 0.13, 0.12)
        edges = np.linspace(0, len(x), pw + 1).astype(int)
        mx = np.maximum.reduceat(x, edges[:-1])
        mn = np.minimum.reduceat(x, edges[:-1])
        rm = np.sqrt(np.add.reduceat(x * x, edges[:-1]) / np.maximum(np.diff(edges), 1))
        yy = np.arange(wh)[:, None]
        to_row = lambda v: (0.5 - 0.5 * v) * (wh - 1)
        band = (yy >= np.floor(to_row(mx))[None, :]) & (yy <= np.ceil(to_row(mn))[None, :])
        core = (yy >= np.floor(to_row(rm))[None, :]) & (yy <= np.ceil(to_row(-rm))[None, :])
        panel = img[wy:wy + wh, x0:x0 + pw]
        panel[band] = (0.2, 0.6, 0.95)
        panel[core] = (0.7, 0.92, 1.0)
        panel[wh // 2] = np.maximum(panel[wh // 2], 0.3)
        # spectrogramme
        sy = wy + wh + 4
        img[sy:sy + sh, x0:x0 + pw] = spectrogram(x, pw, sh)
        for f, lab in ((50.0, "50"), (100.0, "100"), (1000.0, "1k"), (10000.0, "10k")):
            r = int(round((1.0 - math.log(f / F_LO) / math.log(F_HI / F_LO)) * (sh - 1)))
            img[sy + r, x0:x0 + pw:3] = img[sy + r, x0:x0 + pw:3] * 0.4 + 0.5
            img[sy + r, x0 - 5:x0] = 0.6
            texts.append((x0 - 34, sy + r + 4, 10, lab, (0.75, 0.7, 0.7)))
        # repères de temps
        for k in range(1, int(dur * 10) + 1):
            c = x0 + int(round(k * 0.1 / dur * pw))
            if c >= x0 + pw:
                break
            strong = k % 5 == 0
            for top, hgt in ((wy, wh), (sy, sh)):
                seg = img[top:top + hgt, c]
                seg[:] = seg * (0.45 if strong else 0.75) + (0.55 if strong else 0.25)
            if strong:
                texts.append((c - 10, sy + sh + 14, 10, ("%.1f s" % (k / 10)).replace(".", ","), (0.75, 0.7, 0.7)))
    rgba = np.concatenate([img[::-1], np.ones((H, W, 1))], axis=2)
    ib = imbuf.new((W, H))
    with ib.with_buffer(write=True) as buf:
        np.asarray(buf)[...] = np.clip(np.round(rgba * 255.0), 0, 255).astype(np.uint8)
    try:
        fid = 0
        with blf.bind_imbuf(fid, ib):
            for x_, y_, size, text, col in texts:
                blf.size(fid, size)
                blf.color(fid, col[0], col[1], col[2], 1.0)
                blf.position(fid, x_, H - y_, 0)
                blf.draw_buffer(fid, text)
    except Exception as e:  # noqa: BLE001
        print("  ! textes de la planche impossibles (%s)" % e)
    ib.file_type = "PNG"
    imbuf.write(ib, filepath=path)


# ----------------------------------------------------------------------------------------------------------------------

def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    with_png = "--sans-planche" not in argv
    wanted = [a for a in argv if not a.startswith("--")]
    todo = [(nm, fn) for nm, fn in SOUNDS
            if not wanted or nm in wanted or nm.rstrip("0123456789") in wanted]
    if not todo:
        print("Aucun son ne correspond à %s. Noms : %s" % (wanted, ", ".join(nm for nm, _ in SOUNDS)))
        return
    os.makedirs(SOUND_DIR, exist_ok=True)
    tmp = tempfile.mkdtemp(prefix="ope_sounds_")
    items = []
    try:
        print("\nOpe Ope no Mi : %d son(s) -> %s" % (len(todo), SOUND_DIR))
        print("  %-19s %8s %9s %9s %9s  %s" % ("son", "durée", "taille", "crête", "moyenne", "encodage"))
        for name, fn in todo:
            rng = np.random.default_rng([SEED, zlib.crc32(name.encode("utf-8"))])
            x = fn(rng)
            ogg, dec, method = encode(x, name, tmp)
            dur = len(dec) / SR
            size = os.path.getsize(ogg)
            pk = 20.0 * math.log10(max(float(np.max(np.abs(dec))), 1e-9))
            lv = 20.0 * math.log10(rms(dec))
            print("  %-19s %7.2f s %6.1f Ko %+6.1f dB %+6.1f dB  %s" % (name, dur, size / 1024.0, pk, lv, method))
            items.append((name, dec, "%.2f s   %.1f Ko   crête %+.1f dBFS   moyenne %+.1f dBFS"
                          % (dur, size / 1024.0, pk, lv)))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    if with_png:
        os.makedirs(OUT_DIR, exist_ok=True)
        planche(items, PLANCHE)
        print("Planche : %s" % PLANCHE)


main()
