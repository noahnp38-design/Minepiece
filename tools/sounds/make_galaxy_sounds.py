"""
Sons de Galaxy Impact (Galaxy Style de Monkey D. Garp) : 13 sons ORIGINAUX, entièrement synthétisés ici avec numpy
(oscillateurs, bruit filtré, enveloppes) ; aucun enregistrement ni échantillon venu d'ailleurs. Graine fixe (SEED) et une
suite aléatoire par son : relancer le script redonne exactement les mêmes sons.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_galaxy_sounds.py
Options, après « -- » :
    -- impact debris        ne refait que ces sons (noms de fichiers, ou « haki_crackle » pour ses 3 variantes)
    -- --sans-planche       ne refait pas la planche PNG

Produit :
  src/client/resources/assets/minepiece/sounds/galaxy/<nom>.ogg   OGG Vorbis mono 44,1 kHz (seul format lu par Minecraft) :
      prep_rumble    1,6 s  grondement grave qui monte, vibration (sous les pieds, préparation)
      haki_crackle1..3  0,5 s  petits craquements secs et sombres du Haki
      launch_burst   1,2 s  explosion d'air sourde et souffle puissant (décollage)
      rise_wind      1,0 s  sifflement de vitesse qui monte puis retombe (ascension)
      concentrate    2,4 s  basses profondes qui enflent, crépitements de plus en plus serrés
      tension        1,3 s  montée de tension (bruit et tons qui montent), coupée net à la fin
      haki_snap1..2  0,6 s  claquement violent du Haki (transitoire sec, queue grave courte)
      release        1,8 s  la frappe : claquement, explosion de pression, gros impact grave
      wave           0,6 s  onde de pression qui descend (souffle du haut vers le bas, compressé)
      impact         4,5 s  impact au sol massif : boum très grave, onde profonde, grondement qui roule, échos
      rock_fracture  2,0 s  fracturation de roche (craquements graves granuleux, éclats)
      debris         2,5 s  débris et cailloux qui retombent, de plus en plus espacés
      land           0,8 s  atterrissage : choc sourd et petite bouffée de poussière
    (événements galaxy.* déclarés dans assets/minepiece/sounds.json, enregistrés par
     minepiece.noah.ability.galaxy.GalaxySounds)
  tools/sounds/out/galaxy_sounds.png   planche de contrôle : forme d'onde et spectrogramme (fréquences en échelle log,
                                       25 Hz à 16 kHz) de chaque son, RELUS depuis le .ogg encodé
Et affiche pour chaque son : durée, taille du fichier, crête et niveau moyen (dBFS).

Chaîne : synthèse numpy -> WAV 16 bits mono 44 100 Hz (dossier temporaire hors du dépôt, effacé à la fin) -> bande son
dans le séquenceur de la scène Blender -> bpy.ops.sound.mixdown en OGG / Vorbis (FFmpeg embarqué dans Blender). Si le
mixage échoue, repli sur aud.Sound.write (Audaspace, aussi dans Blender ; perd alors les ~3 dernières ms).
Chaque son : coupe-bas 20 Hz (causal), saturation douce (tanh, jamais d'écrêtage dur), crête ramenée à -1 dBFS, fondus
de quelques millisecondes au début et à la fin. Les aigus restent sous ~7 kHz et ne durent jamais.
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
SEED = 1922
TARGET = 10.0 ** (-1.0 / 20.0)  # crête finale : -1 dBFS
BITRATE = 96  # kbit/s (mono)

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "sounds", "galaxy")
OUT_DIR = os.path.join(ROOT, "tools", "sounds", "out")
PLANCHE = os.path.join(OUT_DIR, "galaxy_sounds.png")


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

def crackles(rng, n, events, bright=1.0):
    """events : (temps, amplitude). Clics de bruit filtré, micro-rafales « électriques », brefs bourdonnements d'arc,
    petits coups graves : sec, irrégulier, sombre (aigus coupés vers 4 kHz)."""
    buf = np.zeros(n)
    bank = band_bank(rng, (650, 1000, 1500, 2200), 0.45)
    keys = list(bank)
    for t0, a in events:
        r = rng.random()
        src = bank[keys[int(rng.integers(len(keys)))]]
        if r < 0.5:  # clic simple
            add_at(buf, a * grain(rng, src, rng.uniform(0.002, 0.006), rng.uniform(0.0004, 0.0015)), t0)
        elif r < 0.85:  # micro-rafale : 2 à 5 clics serrés
            tt = t0
            for _ in range(int(rng.integers(2, 6))):
                g = grain(rng, bank[keys[int(rng.integers(len(keys)))]], rng.uniform(0.0015, 0.004),
                          rng.uniform(0.0003, 0.001))
                add_at(buf, a * rng.uniform(0.4, 1.0) * g, tt)
                tt += rng.uniform(0.0012, 0.006)
        else:  # bourdonnement d'arc : train d'impulsions grave, bref, irrégulier
            m = int(rng.uniform(0.014, 0.035) * SR)
            u = np.arange(m) / SR
            f0 = rng.uniform(70.0, 130.0) * (1.0 + 0.08 * np.cumsum(rng.standard_normal(m)) / math.sqrt(m))
            ph = np.cumsum(f0) / SR % 1.0
            pulses = np.exp(-((ph - 0.5) / 0.035) ** 2)
            pulses -= pulses.mean()
            env = np.minimum(u / 0.001, 1.0) * np.exp(-u / rng.uniform(0.006, 0.014))
            jitter = 0.6 + 0.4 * rng.random(m)
            add_at(buf, a * 0.8 * peak1(pulses * env * jitter), t0)
        if rng.random() < 0.45:  # petit coup grave sous le craquement (sombre)
            add_at(buf, a * rng.uniform(0.25, 0.55) * ring(rng.uniform(150.0, 380.0), rng.uniform(0.004, 0.011)), t0)
    return fft_filter(buf, lambda f: lp_mag(f, 4000.0 * bright, 2) * hp_mag(f, 110.0, 2))


def crackle_clusters(rng, start, end, clusters):
    """Grappes irrégulières de craquements entre start et end, la première au début et la plus forte."""
    starts = [start] + sorted(rng.uniform(start + 0.05, end - 0.1, clusters - 1).tolist())
    ev = []
    for ci, c in enumerate(starts):
        level = 1.0 if ci == 0 else rng.uniform(0.45, 0.85)
        tt = c
        for k in range(int(rng.integers(3, 8))):
            if tt > end:
                break
            ev.append((tt, level * rng.uniform(0.35, 1.0) * 0.85 ** k * (1.0 - 0.45 * tt / end)))
            tt += rng.exponential(0.012) + 0.002
    return ev


# ----------------------------------------------------------------------------------------------------------------------
# Les sons
# ----------------------------------------------------------------------------------------------------------------------

def prep_rumble(rng):
    """Grondement grave qui monte : sous-basses qui battent, bruit grave qui roule, vibration de plus en plus forte."""
    d = 1.6
    n = samples(d)
    t = times(n)
    s = t / d
    g = 1.0 + 0.16 * smooth(s)  # le grondement monte un peu en hauteur
    sub = (osc(36.0 * g) + 0.8 * osc(39.0 * g, 1.3)  # battement à 3 Hz
           + 0.5 * osc(54.0 * g, 2.1) + 0.4 * osc(56.5 * g, 0.4))  # battement à 2,5 Hz
    sub = soft(peak1(sub), 2.2)  # harmoniques : le grave s'entend aussi sur de petites enceintes
    rum = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 85.0 * 4.2 ** smooth(np.clip(T / d, 0, 1)), 3))
    rum = unit(rum) * np.clip(1.0 + 0.45 * wobble(rng, n, 5.0), 0.15, None)
    grit = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 650.0, 0.6)))
    grit *= np.clip(wobble(rng, n, 30.0), 0.0, None) ** 2 * s
    trem = 1.0 - (0.12 + 0.38 * s) * (0.5 + 0.5 * osc(8.0 + 8.0 * s))  # vibration de 8 à 16 Hz
    rise = smooth(ramp(t, 0.0, 1.3)) ** 1.3
    fall = 1.0 - smooth(ramp(t, 1.42, d))
    x = (1.0 * unit(sub) + 0.7 * rum + 0.12 * grit) * trem * rise * fall
    return finish(x, drive=1.4)


def haki_crackle(rng):
    """Petits craquements secs et irréguliers, en 3 ou 4 grappes."""
    n = samples(0.5)
    x = crackles(rng, n, crackle_clusters(rng, 0.004, 0.42, int(rng.integers(3, 5))))
    x = reverb(rng, x, 0.07, 0.25, bright=3500.0, dark=500.0)
    return finish(x, drive=1.3)


def launch_burst(rng):
    """Explosion d'air sourde (coup grave + bruit dont la coupure chute) puis souffle puissant qui retombe."""
    d = 1.2
    n = samples(d)
    t = times(n)
    t0 = 0.005
    low = soft(boom(t, t0, 130.0, 46.0, 0.04, 0.2), 1.8)
    sub = unit(causal(rng.standard_normal(n), "lp", 75.0)) * hit_env(t, t0, 0.3, 0.006)  # corps grave (bruit, sans battement)
    ex = tv_filter(rng.standard_normal(n),
                   lambda T, F: lp_mag(F, 170.0 + 2600.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.09), 2))
    ex = unit(ex) * hit_env(t, t0, 0.2, 0.002)
    blast = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 520.0 * (1.0 - 0.35 * np.clip(T / d, 0, 1)), 1.0))
    blast = unit(blast) * hit_env(t, t0 + 0.008, 0.5, 0.035) * np.clip(1.0 + 0.35 * wobble(rng, n, 12.0), 0.2, None)
    x = 0.9 * peak1(low) + 0.4 * peak1(sub) + 0.75 * peak1(ex) + 0.6 * peak1(blast)
    x = reverb(rng, x, 0.3, 0.22, bright=3000.0, dark=350.0)
    x *= 1.0 - smooth(ramp(t, d - 0.25, d))
    return finish(x, drive=1.4)


def rise_wind(rng):
    """Sifflement de vitesse : bruit passe-bande qui monte (260 -> 1750 Hz) puis retombe (620 Hz), effet de passage."""
    d = 1.0
    n = samples(d)
    t = times(n)

    def fc(T):
        up = smooth(np.clip(T / 0.5, 0.0, 1.0))
        down = smooth(np.clip((T - 0.5) / 0.5, 0.0, 1.0))
        return 2.0 ** (math.log2(260.0) + math.log2(1750.0 / 260.0) * up - math.log2(1750.0 / 620.0) * down)

    whistle = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 0.16)))
    air = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 0.75 * fc(T), 0.9)))
    body = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 220.0, 2)))
    env = smooth(ramp(t, 0.0, 0.47)) ** 1.5 * (1.0 - smooth(ramp(t, 0.52, 0.99))) ** 1.4
    turb = np.clip(1.0 + 0.3 * wobble(rng, n, 8.0), 0.3, None)
    x = (0.55 * whistle + 1.0 * air + 0.45 * body) * env * turb
    return finish(x, drive=1.2)


def concentrate(rng):
    """Basses profondes qui enflent et pulsent de plus en plus vite ; crépitements de plus en plus serrés par-dessus."""
    d = 2.4
    n = samples(d)
    t = times(n)
    s = t / d
    f0 = 38.0 * (1.0 + 0.07 * s)
    drone = osc(f0) + 0.7 * osc(f0 * 1.5 * 1.012, 0.7) + 0.45 * osc(f0 * 2.0, 1.9) + 0.5 * osc(f0 * 1.025, 2.6)
    drone = soft(peak1(drone), 2.5) * (1.0 - (0.1 + 0.3 * s) * (0.5 + 0.5 * osc(3.0 + 5.0 * s)))
    rum = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 100.0 * 3.0 ** np.clip(T / d, 0, 1), 3))
    rum = unit(rum) * np.clip(1.0 + 0.4 * wobble(rng, n, 4.0), 0.2, None)
    press = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 380.0 * 2.0 ** np.clip(T / d, 0, 1), 0.5)))
    swell = smooth(ramp(t, 0.0, 2.25)) ** 1.5
    bed = peak1(swell * (1.0 * unit(drone) + 0.55 * rum + 0.12 * press * s))
    ev = []
    tt = 0.12
    while True:  # processus de Poisson dont le débit monte (4 -> 38 craquements/s)
        tt += rng.exponential(1.0 / 38.0)
        if tt > 2.28:
            break
        u = tt / d
        if rng.random() < (4.0 + 34.0 * u ** 1.5) / 38.0:
            ev.append((tt, (0.3 + 0.7 * u) * rng.uniform(0.3, 1.0)))
    cr = peak1(crackles(rng, n, ev, bright=0.9))
    x = bed + 0.45 * cr * (0.5 + 0.5 * s)
    x *= 1.0 - smooth(ramp(t, 2.28, d))
    return finish(x, drive=1.5)


def tension(rng):
    """Accord grave qui monte (+1,2 octave, de plus en plus vite), vibrato et trémolo qui s'emballent, souffle qui
    monte ; le tout enfle jusqu'à la fin et s'arrête NET (fondu de 4 ms seulement)."""
    d = 1.3
    n = samples(d)
    t = times(n)
    s = t / d
    g = 2.0 ** (1.2 * s ** 1.5)
    vib = 1.0 + (0.003 + 0.01 * s) * osc(5.0 + 7.0 * s)
    tone = np.zeros(n)
    for base, ph in ((98.0, 0.0), (147.0 * 1.003, 1.1), (196.0 * 0.997, 2.3)):
        f = base * g * vib
        for k in range(1, 7):
            tone += lp_mag(f * k, 2200.0, 2) / k ** 1.4 * osc(f * k, ph * k)
    trem = 1.0 - (0.05 + 0.4 * s ** 2) * (0.5 + 0.5 * osc(6.0 + 14.0 * s ** 1.5))
    hiss = unit(tv_filter(rng.standard_normal(n),
                          lambda T, F: bp_mag(F, 350.0 * 6.0 ** np.clip(T / d, 0, 1) ** 1.3, 0.7)))
    low = unit(osc(55.0 * (1.0 + 0.3 * s)) + 0.5 * osc(110.0 * (1.0 + 0.3 * s), 0.6))
    amp = 0.06 + 0.94 * s ** 2.4
    x = amp * (0.8 * unit(tone) * trem + 0.55 * hiss * (0.3 + 0.7 * s) + 0.5 * low)
    return finish(x, drive=1.3, fade_out=0.004)


def snap_transient(rng, n, t0, extra):
    """Transitoire très sec : grain large bande (300 Hz - 7 kHz) suivi de quelques sous-claquements serrés."""
    wide = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: hp_mag(f, 300.0, 2) * lp_mag(f, 7000.0, 2)))
    bank = band_bank(rng, (1800, 3000), 0.8, 0.5)
    buf = np.zeros(n)
    add_at(buf, grain(rng, wide, 0.004, 0.0007), t0)
    tt = t0 + rng.uniform(0.001, 0.0025)
    for _ in range(int(rng.integers(2, 4 + extra))):
        add_at(buf, rng.uniform(0.35, 0.7) * grain(rng, bank[(1800, 3000)[int(rng.integers(2))]], 0.003, 0.0006), tt)
        tt += rng.uniform(0.0015, 0.004)
    return buf


def haki_snap(rng):
    """Claquement violent : transitoire très sec, gifle de bruit médium, queue grave courte (170 -> 52 Hz)."""
    d = 0.6
    n = samples(d)
    t = times(n)
    t0 = 0.004
    j = lambda: rng.uniform(0.9, 1.1)
    crack = snap_transient(rng, n, t0, 0)
    slap = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1100.0 * j(), 0.9))) * hit_env(t, t0, 0.007, 0.0005)
    tail = soft(boom(t, t0 + 0.001, 170.0 * j(), 52.0 * j(), 0.025, 0.075 * j()), 1.6)
    rumble = unit(causal(rng.standard_normal(n), "lp", 260.0)) * hit_env(t, t0, 0.08, 0.002)
    x = 1.0 * peak1(crack) + 0.5 * peak1(slap) + 0.7 * peak1(tail) + 0.3 * peak1(rumble)
    x = reverb(rng, x, 0.12, 0.18, bright=3000.0, dark=400.0)
    return finish(x, drive=1.2)


def release(rng):
    """La frappe : claquement brutal, explosion de pression (coupure qui chute de 4,6 kHz à 160 Hz), gros coup grave
    saturé (110 -> 38 Hz) doublé d'un grave de bruit (sans battement), souffle qui retombe, réverbération d'espace
    ouvert."""
    d = 1.8
    n = samples(d)
    t = times(n)
    t0 = 0.004
    crack = snap_transient(rng, n, t0, 2)
    ex = tv_filter(rng.standard_normal(n),
                   lambda T, F: lp_mag(F, 160.0 + 4500.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.07), 2))
    ex = unit(ex) * hit_env(t, t0, 0.28, 0.0015)
    whump = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 260.0, 0.8))) * hit_env(t, t0 + 0.004, 0.18, 0.006)
    low = soft(boom(t, t0, 110.0, 38.0, 0.06, 0.42), 2.2)
    sub = unit(causal(rng.standard_normal(n), "lp", 70.0)) * hit_env(t, t0 + 0.002, 0.55, 0.008)
    air = tv_filter(rng.standard_normal(n),
                    lambda T, F: lp_mag(F, 280.0 + 1400.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.35), 2))
    air = unit(air) * hit_env(t, t0 + 0.01, 0.55, 0.03) * np.clip(1.0 + 0.3 * wobble(rng, n, 10.0), 0.2, None)
    x = (0.9 * peak1(crack) + 0.7 * peak1(ex) + 0.35 * peak1(whump) + 0.9 * peak1(low) + 0.45 * peak1(sub)
         + 0.3 * peak1(air))
    x = reverb(rng, x, 0.6, 0.3, bright=3500.0, dark=300.0)
    x *= 1.0 - smooth(ramp(t, d - 0.35, d))
    return finish(x, drive=1.4)


def wave_(rng):
    """Onde de pression qui descend : souffle dont la bande glisse de 2,6 kHz à 150 Hz, ton de pression grave
    (105 -> 42 Hz), le tout fortement compressé (dense, écrasé)."""
    d = 0.6
    n = samples(d)
    t = times(n)

    def fc(T):
        return 2600.0 * (150.0 / 2600.0) ** smooth(np.clip(T / 0.56, 0.0, 1.0))

    sweep = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 0.55)))
    broad = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 0.8 * fc(T), 1.3)))
    env = smooth(ramp(t, 0.0, 0.07)) * (1.0 - smooth(ramp(t, 0.32, 0.6))) ** 1.2
    nz = peak1((0.8 * sweep + 0.6 * broad) * env * np.clip(1.0 + 0.2 * wobble(rng, n, 18.0), 0.3, None))
    press = osc(105.0 * (42.0 / 105.0) ** smooth(ramp(t, 0.0, 0.5)))
    press *= smooth(ramp(t, 0.02, 0.2)) * (1.0 - smooth(ramp(t, 0.3, 0.55)))
    x = soft(peak1(nz + 0.3 * press), 2.0)  # compression
    return finish(x, drive=1.0)


def impact(rng):
    """Impact au sol massif : craquement sombre, boum très grave saturé (82 -> 31 Hz), souffle d'explosion, seconde
    poussée profonde, grondement qui roule, éboulis ; échos lointains (copies retardées, atténuées, assombries) et
    grande réverbération."""
    d = 4.5
    n = samples(d)
    t = times(n)
    t0 = 0.005
    dark = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: lp_mag(f, 2500.0, 2) * hp_mag(f, 150.0, 2)))
    crack = np.zeros(n)
    add_at(crack, grain(rng, dark, 0.01, 0.0025), t0)
    for k in range(3):
        add_at(crack, rng.uniform(0.3, 0.6) * grain(rng, dark, 0.006, 0.0015), t0 + 0.003 + 0.004 * k + rng.uniform(0, 0.002))
    low = soft(peak1(boom(t, t0, 82.0, 31.0, 0.13, 0.95, 0.003) + 0.6 * boom(t, t0, 140.0, 52.0, 0.04, 0.32)), 2.8)
    blast = tv_filter(rng.standard_normal(n),
                      lambda T, F: lp_mag(F, 110.0 + 3200.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.08), 2))
    blast = unit(blast) * hit_env(t, t0, 0.42, 0.002)
    deep = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 110.0, 0.9))) * hit_env(t, t0 + 0.05, 0.6, 0.05)
    roll = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 90.0 + 160.0 * np.exp(-T / 1.2), 3))
    roll = unit(roll) * np.clip(1.0 + 0.55 * wobble(rng, n, 3.5), 0.1, None)
    roll *= smooth(ramp(t, 0.02, 0.35)) * np.exp(-np.maximum(t - 0.35, 0.0) / 1.5)
    crumble = np.zeros(n)
    add_at(crumble, crunch(rng, d - 0.03, 500.0, 0.9, 900.0, 0.9), 0.03)
    early = 0.6 * peak1(crack) + 1.0 * peak1(low) + 0.55 * peak1(blast) + 0.4 * peak1(deep)
    early = echo(early, [(0.31, 0.42, 900.0), (0.68, 0.28, 650.0), (1.12, 0.18, 450.0), (1.66, 0.11, 320.0),
                         (2.3, 0.06, 250.0)])
    x = early + 0.5 * peak1(roll) + 0.15 * peak1(crumble)
    x = reverb(rng, x, 1.1, 0.35, bright=2500.0, dark=250.0, predelay=0.02)
    x *= 1.0 - smooth(ramp(t, 3.6, d))
    return finish(x, drive=1.8)


def rock_fracture(rng):
    """Fracturation de roche : grandes fissures (coup grave + craquement granuleux + claquement), petites fractures de
    plus en plus rares, éclats brefs, grincement grave de fond."""
    d = 2.0
    n = samples(d)
    t = times(n)
    buf = np.zeros(n)
    snap = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: bp_mag(f, 1500.0, 0.8)))
    mains = [0.006] + sorted(rng.uniform(0.07, 0.95, int(rng.integers(3, 5))).tolist())
    for i, tm in enumerate(mains):
        a = 1.0 if i == 0 else rng.uniform(0.45, 0.8) * (1.0 - 0.4 * tm)
        add_at(buf, a * 0.8 * ring(rng.uniform(70.0, 130.0), rng.uniform(0.035, 0.07)), tm)
        add_at(buf, a * peak1(crunch(rng, rng.uniform(0.06, 0.16), rng.uniform(250.0, 600.0), rng.uniform(0.03, 0.06),
                                     1500.0)), tm)
        add_at(buf, a * 0.6 * peak1(grain(rng, snap, 0.004, 0.0009)), tm)
    tt = 0.01
    while True:  # petites fractures, de plus en plus rares
        tt += rng.exponential(1.0 / (3.0 + 55.0 * math.exp(-tt / 0.45)))
        if tt > 1.85:
            break
        a = rng.uniform(0.15, 0.55) * (0.3 + 0.7 * math.exp(-tt / 0.7))
        c = math.exp(rng.uniform(math.log(250.0), math.log(1600.0)))
        add_at(buf, a * peak1(crunch(rng, rng.uniform(0.004, 0.02), c, rng.uniform(0.003, 0.009), 4000.0)), tt)
    for _ in range(int(rng.integers(14, 22))):  # éclats
        te = 0.01 + 1.2 * rng.random() ** 1.6
        add_at(buf, rng.uniform(0.08, 0.25) * peak1(ring(rng.uniform(2000.0, 3400.0), rng.uniform(0.002, 0.005))), te)
    groan = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 160.0, 3)))
    groan *= (0.5 + 0.5 * np.clip(wobble(rng, n, 40.0), 0.0, None)) * hit_env(t, 0.006, 0.55, 0.01)
    x = buf + 0.25 * peak1(groan)
    x = fft_filter(x, lambda f: lp_mag(f, 6500.0, 2))
    x = reverb(rng, x, 0.35, 0.22, bright=3000.0, dark=400.0)
    x *= 1.0 - smooth(ramp(t, d - 0.3, d))
    return finish(x, drive=1.4)


def debris(rng):
    """Débris qui retombent : impacts courts (gros, moyens, petits cailloux), serrés au début puis de plus en plus
    espacés, avec rebonds ; filet de poussière et de sable discret."""
    d = 2.5
    n = samples(d)
    t = times(n)
    buf = np.zeros(n)
    bank = band_bank(rng, (450, 1200, 2600), 0.5)

    def hit(kind, a, te):
        if kind == 0:  # gros bloc : coup sourd
            s = ring(rng.uniform(110.0, 240.0), rng.uniform(0.02, 0.035))
            s[:int(0.03 * SR)] += 0.6 * peak1(grain(rng, bank[450], 0.03, 0.012))[:min(len(s), int(0.03 * SR))]
        elif kind == 1:  # pierre moyenne : toc (surtout du bruit ; deux résonances brèves et inharmoniques, pas de note)
            s = peak1(grain(rng, bank[1200], 0.02, 0.005))
            for f, w in ((rng.uniform(450.0, 1100.0), 0.45), (rng.uniform(1300.0, 2100.0), 0.25)):
                r = w * ring(f, rng.uniform(0.003, 0.007))
                m = min(len(s), len(r))
                s[:m] += r[:m]
        else:  # petit caillou : tic
            s = peak1(grain(rng, bank[2600], 0.008, 0.0015))
            r = 0.3 * ring(rng.uniform(1600.0, 3000.0), rng.uniform(0.0015, 0.003))
            m = min(len(s), len(r))
            s[:m] += r[:m]
        add_at(buf, a * peak1(s), te)

    tt = 0.005
    first = True
    while True:  # débit qui décroît : 45 -> 2,5 impacts/s
        if not first:
            tt += rng.exponential(1.0 / (2.5 + 42.0 * math.exp(-tt / 0.55)))
        if tt > 2.25:
            break
        size = rng.random()
        kind = 0 if (first or size < 0.12 and tt < 1.2) else (1 if size < 0.5 else 2)
        first = False
        a = (0.3 + 0.7 * math.exp(-tt / 0.9)) * min(1.6, math.exp(rng.normal(0.0, 0.35))) * (1.0, 0.75, 0.5)[kind]
        hit(kind, a, tt)
        tb = tt
        while rng.random() < 0.3 and tb < 2.3:  # rebonds
            tb += rng.uniform(0.05, 0.16)
            a *= rng.uniform(0.35, 0.6)
            hit(kind, a, tb)
    dust = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1500.0, 1.1)))
    dust *= np.clip(wobble(rng, n, 60.0), 0.0, None) ** 2 * smooth(ramp(t, 0.0, 0.05)) * np.exp(-t / 0.9)
    x = peak1(buf) + 0.06 * peak1(dust)
    x = fft_filter(x, lambda f: lp_mag(f, 7000.0, 2))
    x = reverb(rng, x, 0.28, 0.12, bright=3000.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.25, d))
    return finish(x, drive=1.3)


def land(rng):
    """Atterrissage : choc sourd (105 -> 46 Hz, très court), bruit grave du choc, petite bouffée de poussière qui
    s'assombrit, quelques graviers."""
    d = 0.8
    n = samples(d)
    t = times(n)
    t0 = 0.004
    thud = soft(boom(t, t0, 105.0, 46.0, 0.02, 0.06), 1.5)
    knock = unit(causal(rng.standard_normal(n), "lp", 380.0)) * hit_env(t, t0, 0.04, 0.001)
    puff = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 1000.0, 1.1)
                     * lp_mag(F, 900.0 + 2400.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.12), 2))
    puff = unit(puff) * hit_env(t, t0 + 0.012, 0.19, 0.03) * np.clip(1.0 + 0.3 * wobble(rng, n, 20.0), 0.3, None)
    gravel = np.zeros(n)
    bank = band_bank(rng, (1400, 2400), 0.5, 0.5)
    for _ in range(int(rng.integers(6, 11))):
        add_at(gravel, rng.uniform(0.3, 1.0) * grain(rng, bank[(1400, 2400)[int(rng.integers(2))]], 0.004, 0.001),
               t0 + rng.uniform(0.005, 0.14))
    x = 1.0 * peak1(thud) + 0.45 * peak1(knock) + 0.5 * peak1(puff) + 0.2 * peak1(gravel)
    x = reverb(rng, x, 0.14, 0.12, bright=3000.0, dark=400.0)
    return finish(x, drive=1.2)


SOUNDS = [
    ("prep_rumble", prep_rumble),
    ("haki_crackle1", haki_crackle),
    ("haki_crackle2", haki_crackle),
    ("haki_crackle3", haki_crackle),
    ("launch_burst", launch_burst),
    ("rise_wind", rise_wind),
    ("concentrate", concentrate),
    ("tension", tension),
    ("haki_snap1", haki_snap),
    ("haki_snap2", haki_snap),
    ("release", release),
    ("wave", wave_),
    ("impact", impact),
    ("rock_fracture", rock_fracture),
    ("debris", debris),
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
    texts = [(14, 26, 15, "Galaxy Impact : sons synthétisés (relus depuis les .ogg) - forme d'onde, spectrogramme "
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
    tmp = tempfile.mkdtemp(prefix="galaxy_sounds_")
    items = []
    try:
        print("\nGalaxy Impact : %d son(s) -> %s" % (len(todo), SOUND_DIR))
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
