"""
Sons de la Jambe Noire / Diable Jambe (style de combat de Sanji) : 13 sons ORIGINAUX (19 fichiers), entièrement
synthétisés ici avec numpy (oscillateurs, bruit filtré, enveloppes) ; aucun enregistrement ni échantillon venu d'ailleurs.
Graine fixe (SEED) et une suite aléatoire par son : relancer le script redonne exactement les mêmes sons. Outils de
synthèse et d'encodage repris de make_galaxy_sounds.py.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_blackleg_sounds.py
Options, après « -- » :
    -- hit ignite        ne refait que ces sons (noms de fichiers, ou « hit » pour ses variantes)
    -- --sans-planche    ne refait pas la planche PNG

Produit :
  src/client/resources/assets/minepiece/sounds/blackleg/<nom>.ogg   OGG Vorbis mono 44,1 kHz :
      whoosh1..3     0,4 s  coup de pied qui fend l'air
      hit1..2        0,5 s  coup de pied qui porte (choc grave et sec)
      fire_hit1..2   0,8 s  coup de pied enflammé (choc, bouffée de feu, grésillement)
      dash           0,7 s  élan foudroyant (appui au sol, ruée d'air)
      barrage        1,9 s  rafale de l'Extra Hachis (18 coups de plus en plus serrés)
      spin           1,3 s  vrille sur un pied (souffle qui tourne, frottement, étincelles)
      heat           1,5 s  la jambe chauffe (grondement, grésillement qui monte)
      ignite         1,4 s  embrasement (aspiration, whoomph, rugissement, crépitement)
      crackle1..3    0,7 s  crépitement de la jambe en feu
      explosion      2,3 s  déflagration de feu (Flambage Shot en mode Diable)
      slam           1,6 s  cible écrasée au sol (boum, sol qui craque, poussière)
      extinguish     1,3 s  extinction (coup au sol, vapeur qui siffle)
      land           0,6 s  réception
    (événements blackleg.* déclarés dans assets/minepiece/sounds.json, enregistrés par
     minepiece.noah.ability.blackleg.BlackLegSounds)
  tools/sounds/out/blackleg_sounds.png   planche de contrôle (forme d'onde, spectrogramme), relue depuis les .ogg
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
SEED = 1964
TARGET = 10.0 ** (-1.0 / 20.0)  # crête finale : -1 dBFS
BITRATE = 96  # kbit/s (mono)

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "sounds", "blackleg")
OUT_DIR = os.path.join(ROOT, "tools", "sounds", "out")
PLANCHE = os.path.join(OUT_DIR, "blackleg_sounds.png")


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
# Craquements de Haki (communs à haki_crackle et concentrate)
# ----------------------------------------------------------------------------------------------------------------------


# ----------------------------------------------------------------------------------------------------------------------
# Sons de la Jambe Noire
# ----------------------------------------------------------------------------------------------------------------------

def swish(rng, t, t0, dur, f_lo, f_hi, width=0.9):
    """Souffle d'un membre qui fend l'air : bruit passe-bande qui monte puis retombe (effet de passage)."""
    n = len(t)
    u = np.clip((t - t0) / dur, 0.0, 1.0)
    bell = np.sin(np.pi * u) ** 1.6
    x = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, f_lo + (f_hi - f_lo) * np.sin(np.pi * np.clip((T - t0) / dur, 0, 1)), width))
    return unit(x) * bell * (t >= t0)


def whoosh(rng):
    """Coup de pied qui fend l'air : souffle bref qui monte et retombe, un peu de grave pour le poids de la jambe."""
    d = 0.42
    n = samples(d)
    t = times(n)
    dur = rng.uniform(0.2, 0.28)
    x = swish(rng, t, 0.01, dur, rng.uniform(380.0, 520.0), rng.uniform(1700.0, 2300.0))
    body = unit(causal(rng.standard_normal(n), "lp", 260.0)) * np.sin(np.pi * np.clip((t - 0.01) / dur, 0, 1)) ** 2
    x = 1.0 * peak1(x) + 0.35 * peak1(body)
    return finish(x, drive=1.1)


def kick_thud(rng, t, t0, f_hi=150.0, f_lo=58.0, tau=0.07):
    """Choc du pied sur un corps : coup grave court, gifle médium, petit craquement."""
    n = len(t)
    thud = soft(boom(t, t0, f_hi, f_lo, 0.018, tau), 1.6)
    slap = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1300.0, 0.9))) * hit_env(t, t0, 0.018, 0.0006)
    knock = unit(causal(rng.standard_normal(n), "lp", 520.0)) * hit_env(t, t0, 0.035, 0.0008)
    return 1.0 * peak1(thud) + 0.55 * peak1(slap) + 0.4 * peak1(knock)


def hit(rng):
    """Coup de pied qui porte (sans feu) : choc grave et sec, gifle d'air comprimé."""
    d = 0.5
    n = samples(d)
    t = times(n)
    x = kick_thud(rng, t, 0.004, rng.uniform(140.0, 170.0), rng.uniform(52.0, 64.0))
    x += 0.35 * peak1(swish(rng, t, 0.0, 0.08, 600.0, 2600.0, 0.7))
    x = reverb(rng, x, 0.12, 0.1, bright=3500.0, dark=500.0)
    return finish(x, drive=1.4)


def fire_burst(rng, t, t0, tau, cutoff=2400.0):
    """Bouffée de feu (« whoomph ») : bruit grave dont la coupure retombe, roulement irrégulier."""
    n = len(t)
    x = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 250.0 + cutoff * np.exp(-np.maximum(T - t0, 0.0) / (0.6 * tau)), 2)
                  * hp_mag(F, 70.0, 2))
    wob = np.clip(1.0 + 0.45 * wobble(rng, n, 14.0), 0.2, None)
    return unit(x) * hit_env(t, t0, tau, 0.02) * wob


def sizzle(rng, t, t0, tau, center=3200.0):
    """Grésillement : bruit aigu granuleux qui s'éteint."""
    n = len(t)
    x = np.zeros(n)
    bank = band_bank(rng, (center * 0.7, center, center * 1.3), 0.4, 0.5)
    keys = list(bank)
    k = int(tau * 260)
    for _ in range(k):
        tt = t0 + rng.exponential(tau * 0.8)
        add_at(x, rng.uniform(0.2, 1.0) * grain(rng, bank[keys[int(rng.integers(len(keys)))]], 0.004, rng.uniform(0.0005, 0.0018)), tt)
    hiss = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, center, 0.6))) * hit_env(t, t0, tau * 0.6, 0.01) * 0.25
    return x + hiss


def pops(rng, t, t0, t1, count, center=1500.0):
    """Petits éclats de bois / braises qui pètent."""
    n = len(t)
    x = np.zeros(n)
    bank = band_bank(rng, (center * 0.6, center, center * 1.6), 0.5, 0.5)
    keys = list(bank)
    for _ in range(count):
        tt = rng.uniform(t0, t1)
        g = grain(rng, bank[keys[int(rng.integers(len(keys)))]], rng.uniform(0.002, 0.006), rng.uniform(0.0006, 0.002))
        add_at(x, rng.uniform(0.3, 1.0) * g, tt)
        if rng.random() < 0.3:
            add_at(x, 0.4 * ring(rng.uniform(300.0, 700.0), rng.uniform(0.003, 0.008)), tt)
    return x


def fire_hit(rng):
    """Coup de pied enflammé : choc grave, bouffée de feu qui roule, grésillement et quelques braises."""
    d = 0.8
    n = samples(d)
    t = times(n)
    t0 = 0.004
    x = 1.0 * peak1(kick_thud(rng, t, t0, rng.uniform(130.0, 160.0), rng.uniform(46.0, 56.0), 0.09))
    x += 0.8 * peak1(fire_burst(rng, t, t0 + 0.006, 0.22))
    x += 0.22 * peak1(sizzle(rng, t, t0 + 0.02, 0.3))
    x += 0.25 * peak1(pops(rng, t, 0.05, 0.6, 9))
    x = reverb(rng, x, 0.16, 0.14, bright=3000.0, dark=450.0)
    return finish(x, drive=1.5)


def dash(rng):
    """Élan foudroyant : appui sourd au sol, puis ruée d'air qui monte vite (déplacement)."""
    d = 0.7
    n = samples(d)
    t = times(n)
    push = soft(boom(t, 0.004, 120.0, 45.0, 0.02, 0.05), 1.4)
    grit = unit(causal(rng.standard_normal(n), "lp", 900.0)) * hit_env(t, 0.004, 0.03, 0.001)
    rush = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 300.0 + 2600.0 * smooth(np.clip(T / 0.35, 0, 1)), 0.8))
    rush = unit(rush) * np.clip(t / 0.05, 0, 1) * np.exp(-np.maximum(t - 0.25, 0.0) / 0.12)
    x = 0.9 * peak1(push) + 0.35 * peak1(grit) + 0.8 * peak1(rush)
    return finish(x, drive=1.2)


def barrage(rng):
    """Rafale de coups de pied (Extra Hachis) : 18 coups serrés qui fendent l'air et frappent, de plus en plus vite et
    forts, sur 1,8 s."""
    d = 1.9
    n = samples(d)
    t = times(n)
    x = np.zeros(n)
    times_ = []
    tt = 0.03
    k = 0
    while tt < 1.72:
        times_.append(tt)
        k += 1
        tt += 0.115 - 0.03 * min(1.0, tt / 1.2) + rng.uniform(-0.012, 0.012)
    for i, t0 in enumerate(times_):
        a = 0.55 + 0.45 * min(1.0, t0 / 1.4)
        sw = swish(rng, t, max(0.0, t0 - 0.04), 0.07, rng.uniform(500.0, 700.0), rng.uniform(1800.0, 2800.0), 0.7)
        x += a * 0.5 * peak1(sw)
        if i % 2 == 0:
            x += a * 0.8 * peak1(kick_thud(rng, t, t0 + 0.012, rng.uniform(150.0, 190.0), rng.uniform(60.0, 75.0), 0.045))
        else:
            x += a * 0.45 * peak1(unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1100.0, 0.8))) * hit_env(t, t0 + 0.01, 0.012, 0.0005))
    x = reverb(rng, x, 0.12, 0.12, bright=3500.0, dark=500.0)
    return finish(x, drive=1.4)


def spin(rng):
    """Vrille sur un pied : souffle qui tourne (modulation de plus en plus rapide) et frottement du pied au sol."""
    d = 1.3
    n = samples(d)
    t = times(n)
    rate = 3.0 + 9.0 * smooth(np.clip(t / 0.9, 0, 1))
    ph = np.cumsum(rate) / SR
    trem = 0.5 + 0.5 * np.sin(2 * np.pi * ph)
    air = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 700.0 + 900.0 * np.clip(T / 1.0, 0, 1), 0.7))
    air = unit(air) * (0.35 + 0.65 * trem) * np.clip(t / 0.15, 0, 1) * np.clip((d - t) / 0.2, 0, 1)
    scrape = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 2400.0, 0.5))) * (0.3 + 0.7 * trem ** 3)
    scrape *= np.clip(t / 0.3, 0, 1) * np.clip((d - 0.1 - t) / 0.3, 0, 1)
    sparks = pops(rng, t, 0.2, 1.1, 40, 3200.0)
    x = 1.0 * peak1(air) + 0.3 * peak1(scrape) + 0.25 * peak1(sparks)
    return finish(x, drive=1.1)


def heat(rng):
    """La jambe chauffe : grondement grave qui enfle, grésillement qui monte, petits craquements de plus en plus serrés."""
    d = 1.5
    n = samples(d)
    t = times(n)
    rise = smooth(np.clip(t / 1.4, 0, 1))
    rumble = unit(causal(rng.standard_normal(n), "lp", 160.0)) * (0.2 + 0.8 * rise) * np.clip(1.0 + 0.3 * wobble(rng, n, 6.0), 0.3, None)
    tone = osc(55.0 + 30.0 * rise) * rise * 0.6
    hiss = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 1800.0 + 1800.0 * np.clip(T / 1.4, 0, 1), 0.5))
    hiss = unit(hiss) * rise ** 1.5
    cr = pops(rng, t, 0.3, 1.45, 30, 1800.0) * rise
    x = 0.9 * peak1(rumble) + 0.4 * peak1(tone) + 0.35 * peak1(hiss) + 0.3 * peak1(cr)
    return finish(x, drive=1.2, fade_out=0.05)


def ignite(rng):
    """Embrasement : aspiration brève, « whoomph » de gaz qui s'enflamme, rugissement qui retombe en crépitement."""
    d = 1.4
    n = samples(d)
    t = times(n)
    t0 = 0.09
    suck = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 900.0 + 1500.0 * np.clip(T / t0, 0, 1), 0.6))
    suck = unit(suck) * np.clip(t / t0, 0, 1) ** 2 * (t < t0 + 0.01)
    whoomph = soft(boom(t, t0, 110.0, 40.0, 0.05, 0.18, 0.01), 1.8)
    roar = fire_burst(rng, t, t0, 0.55, 3200.0)
    cr = pops(rng, t, t0 + 0.1, 1.3, 26, 1600.0)
    sz = sizzle(rng, t, t0 + 0.05, 0.7, 3400.0)
    x = 0.35 * peak1(suck) + 0.9 * peak1(whoomph) + 1.0 * peak1(roar) + 0.3 * peak1(cr) + 0.2 * peak1(sz)
    x = reverb(rng, x, 0.25, 0.18, bright=3000.0, dark=400.0)
    return finish(x, drive=1.6)


def crackle(rng):
    """Crépitement de la jambe en feu : souffle de flamme doux, éclats irréguliers."""
    d = 0.7
    n = samples(d)
    t = times(n)
    flame = unit(tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 900.0, 2) * hp_mag(F, 90.0, 2)))
    flame *= np.clip(1.0 + 0.5 * wobble(rng, n, 10.0), 0.2, None) * np.clip(t / 0.05, 0, 1) * np.clip((d - t) / 0.15, 0, 1)
    cr = pops(rng, t, 0.02, 0.65, int(rng.integers(10, 18)), rng.uniform(1300.0, 2000.0))
    x = 0.5 * peak1(flame) + 1.0 * peak1(cr)
    return finish(x, drive=1.1)


def explosion(rng):
    """Déflagration de feu (Flambage Shot en mode Diable) : coup très grave, boule de feu qui rugit, débris, crépitement."""
    d = 2.3
    n = samples(d)
    t = times(n)
    t0 = 0.004
    boom1 = soft(boom(t, t0, 95.0, 32.0, 0.05, 0.35, 0.002), 2.0)
    crack = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1400.0, 1.0))) * hit_env(t, t0, 0.03, 0.0006)
    ball = fire_burst(rng, t, t0 + 0.01, 0.9, 3600.0)
    deb = np.zeros(n)
    for _ in range(18):
        tt = t0 + 0.15 + rng.exponential(0.35)
        add_at(deb, rng.uniform(0.2, 0.8) * crunch(rng, 0.05, rng.uniform(600.0, 1600.0), 0.02, 900.0), tt)
    cr = pops(rng, t, 0.4, 2.1, 40, 1500.0) * np.exp(-np.maximum(t - 0.4, 0.0) / 0.9)
    x = 1.0 * peak1(boom1) + 0.45 * peak1(crack) + 0.9 * peak1(ball) + 0.25 * peak1(deb) + 0.25 * peak1(cr)
    x = reverb(rng, x, 0.5, 0.22, bright=2600.0, dark=350.0)
    return finish(x, drive=1.8, fade_out=0.08)


def slam(rng):
    """La cible écrasée au sol : boum grave, sol qui craque, poussière et gravillons."""
    d = 1.6
    n = samples(d)
    t = times(n)
    t0 = 0.004
    b = soft(boom(t, t0, 110.0, 38.0, 0.03, 0.22, 0.0015), 1.9)
    cr = crunch(rng, 0.25, 900.0, 0.08, 6000.0)
    cr_full = np.zeros(n)
    add_at(cr_full, cr, t0)
    dust = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 900.0, 1.1) * lp_mag(F, 700.0 + 2600.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.2), 2))
    dust = unit(dust) * hit_env(t, t0 + 0.02, 0.4, 0.04)
    gravel = np.zeros(n)
    bank = band_bank(rng, (1400, 2400, 3200), 0.5, 0.5)
    for _ in range(26):
        add_at(gravel, rng.uniform(0.2, 1.0) * grain(rng, bank[(1400, 2400, 3200)[int(rng.integers(3))]], 0.004, 0.0012),
               t0 + 0.1 + rng.exponential(0.3))
    x = 1.0 * peak1(b) + 0.5 * peak1(cr_full) + 0.45 * peak1(dust) + 0.2 * peak1(gravel)
    x = reverb(rng, x, 0.35, 0.18, bright=2800.0, dark=380.0)
    return finish(x, drive=1.6, fade_out=0.06)


def extinguish(rng):
    """Extinction : la jambe frappe le sol, sifflement de vapeur qui s'éteint, petite bouffée."""
    d = 1.3
    n = samples(d)
    t = times(n)
    t0 = 0.004
    tap = soft(boom(t, t0, 130.0, 55.0, 0.02, 0.05), 1.3)
    steam = tv_filter(rng.standard_normal(n), lambda T, F: hp_mag(F, 2200.0, 2) * lp_mag(F, 7000.0 - 3000.0 * np.clip(T / 1.2, 0, 1), 2))
    steam = unit(steam) * hit_env(t, t0 + 0.02, 0.45, 0.03) * np.clip(1.0 + 0.25 * wobble(rng, n, 9.0), 0.4, None)
    puff = fire_burst(rng, t, t0 + 0.01, 0.25, 1200.0)
    x = 0.7 * peak1(tap) + 0.7 * peak1(steam) + 0.4 * peak1(puff)
    return finish(x, drive=1.1, fade_out=0.06)


def land(rng):
    """Réception : choc sourd très court, frottement des pieds, petite bouffée de poussière."""
    d = 0.6
    n = samples(d)
    t = times(n)
    t0 = 0.004
    thud = soft(boom(t, t0, 115.0, 50.0, 0.02, 0.05), 1.5)
    knock = unit(causal(rng.standard_normal(n), "lp", 420.0)) * hit_env(t, t0, 0.035, 0.001)
    puff = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 1100.0, 1.0)
                     * lp_mag(F, 900.0 + 2400.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.1), 2))
    puff = unit(puff) * hit_env(t, t0 + 0.01, 0.13, 0.02)
    x = 1.0 * peak1(thud) + 0.4 * peak1(knock) + 0.45 * peak1(puff)
    x = reverb(rng, x, 0.12, 0.1, bright=3000.0, dark=400.0)
    return finish(x, drive=1.2)


SOUNDS = [
    ("whoosh1", whoosh),
    ("whoosh2", whoosh),
    ("whoosh3", whoosh),
    ("hit1", hit),
    ("hit2", hit),
    ("fire_hit1", fire_hit),
    ("fire_hit2", fire_hit),
    ("dash", dash),
    ("barrage", barrage),
    ("spin", spin),
    ("heat", heat),
    ("ignite", ignite),
    ("crackle1", crackle),
    ("crackle2", crackle),
    ("crackle3", crackle),
    ("explosion", explosion),
    ("slam", slam),
    ("extinguish", extinguish),
    ("land", land),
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
        if not fix_serial(ogg, zlib.crc32(name.encode("utf-8")) & 0x7FFFFFFF):
            print("  ! %s : numéro de flux Ogg laissé tel quel (fichier non identique d'un lancement à l'autre)" % name)
        dec = decode(ogg)
        if float(np.max(np.abs(dec))) < 0.995:
            return ogg, dec, method
        x = x * 0.95
    return ogg, dec, method


# ----------------------------------------------------------------------------------------------------------------------
# Planche de contrôle (forme d'onde + spectrogramme)
# ----------------------------------------------------------------------------------------------------------------------

CMAP = np.array([[0.0, 0.00, 0.00, 0.02], [0.2, 0.16, 0.04, 0.33], [0.4, 0.45, 0.12, 0.50],
                 [0.6, 0.78, 0.22, 0.45], [0.8, 0.98, 0.55, 0.38], [1.0, 0.99, 0.98, 0.75]])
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
    img[:] = (0.09, 0.09, 0.105)
    texts = [(14, 26, 15, "Jambe Noire : sons synthétisés (relus depuis les .ogg) - forme d'onde, spectrogramme "
                           "25 Hz - 16 kHz (log), -75..0 dB ; traits : 0,1 s / 0,5 s", (0.92, 0.92, 0.95))]
    for i, (name, x, info) in enumerate(items):
        x0 = (i % cols_n) * cw + lm
        y0 = 44 + (i // cols_n) * ch
        dur = len(x) / SR
        texts.append((x0, y0 + 17, 14, name, (1.0, 0.82, 0.45)))
        texts.append((x0 + 150, y0 + 17, 12, info, (0.8, 0.8, 0.85)))
        # forme d'onde : min/max par colonne, valeur efficace par-dessus
        wy = y0 + th
        img[wy:wy + wh, x0:x0 + pw] = (0.13, 0.13, 0.155)
        edges = np.linspace(0, len(x), pw + 1).astype(int)
        mx = np.maximum.reduceat(x, edges[:-1])
        mn = np.minimum.reduceat(x, edges[:-1])
        rm = np.sqrt(np.add.reduceat(x * x, edges[:-1]) / np.maximum(np.diff(edges), 1))
        yy = np.arange(wh)[:, None]
        to_row = lambda v: (0.5 - 0.5 * v) * (wh - 1)
        band = (yy >= np.floor(to_row(mx))[None, :]) & (yy <= np.ceil(to_row(mn))[None, :])
        core = (yy >= np.floor(to_row(rm))[None, :]) & (yy <= np.ceil(to_row(-rm))[None, :])
        panel = img[wy:wy + wh, x0:x0 + pw]
        panel[band] = (0.95, 0.55, 0.25)
        panel[core] = (1.0, 0.85, 0.6)
        panel[wh // 2] = np.maximum(panel[wh // 2], 0.3)
        # spectrogramme
        sy = wy + wh + 4
        img[sy:sy + sh, x0:x0 + pw] = spectrogram(x, pw, sh)
        for f, lab in ((50.0, "50"), (100.0, "100"), (1000.0, "1k"), (10000.0, "10k")):
            r = int(round((1.0 - math.log(f / F_LO) / math.log(F_HI / F_LO)) * (sh - 1)))
            img[sy + r, x0:x0 + pw:3] = img[sy + r, x0:x0 + pw:3] * 0.4 + 0.5
            img[sy + r, x0 - 5:x0] = 0.6
            texts.append((x0 - 34, sy + r + 4, 10, lab, (0.7, 0.7, 0.75)))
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
                texts.append((c - 10, sy + sh + 14, 10, ("%.1f s" % (k / 10)).replace(".", ","), (0.7, 0.7, 0.75)))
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
    tmp = tempfile.mkdtemp(prefix="blackleg_sounds_")
    items = []
    try:
        print("\nJambe Noire : %d son(s) -> %s" % (len(todo), SOUND_DIR))
        print("  %-15s %8s %9s %9s %9s  %s" % ("son", "durée", "taille", "crête", "moyenne", "encodage"))
        for name, fn in todo:
            rng = np.random.default_rng([SEED, zlib.crc32(name.encode("utf-8"))])
            x = fn(rng)
            ogg, dec, method = encode(x, name, tmp)
            dur = len(dec) / SR
            size = os.path.getsize(ogg)
            pk = 20.0 * math.log10(max(float(np.max(np.abs(dec))), 1e-9))
            lv = 20.0 * math.log10(rms(dec))
            print("  %-15s %7.2f s %6.1f Ko %+6.1f dB %+6.1f dB  %s" % (name, dur, size / 1024.0, pk, lv, method))
            items.append((name, dec, "%.2f s   %.1f Ko   crête %+.1f dBFS   moyenne %+.1f dBFS"
                          % (dur, size / 1024.0, pk, lv)))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    if with_png:
        os.makedirs(OUT_DIR, exist_ok=True)
        planche(items, PLANCHE)
        print("Planche : %s" % PLANCHE)


main()
