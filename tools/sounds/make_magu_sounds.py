"""
Sons du Magu Magu no Mi (le magma d'Akainu) : 14 sons ORIGINAUX (16 fichiers), entièrement synthétisés ici avec numpy
(oscillateurs, bruit filtré, enveloppes) ; aucun enregistrement ni échantillon venu d'ailleurs. Graine fixe (SEED) et
une suite aléatoire par son : relancer le script redonne exactement les mêmes sons.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_magu_sounds.py
Options, après « -- » :
    -- jaw_snap meteor_impact   ne refait que ces sons (noms de fichiers, ou « magma_crackle » pour ses 3 variantes)
    -- --sans-planche           ne refait pas la planche PNG

Produit :
  src/client/resources/assets/minepiece/sounds/magu/<nom>.ogg   OGG Vorbis mono 44,1 kHz (seul format lu par Minecraft) :
      volcano_rumble      2,0 s  grondement volcanique profond qui monte (transformation des bras)
      magma_crackle1..3   0,6 s  bulles de magma visqueuses qui éclatent, grésillement
      magma_surge         1,2 s  montée de chaleur, le magma gonfle puis se libère (formation du poing / de la tête)
      eruption_launch     1,5 s  éruption : coup de pression grave, jet rugissant, éclaboussures (Dai Funka, Inugami)
      hound_growl         1,4 s  grognement démoniaque grave et rauque, mêlé de bouillonnement (tête de chien)
      jaw_snap            0,5 s  mâchoire de roche qui claque violemment
      meigo_thrust        0,5 s  avancée fulgurante : air comprimé puis claquement sec
      meigo_impact        1,2 s  impact perforant très grave et giclée de magma qui part devant
      volcanic_explosion  4,0 s  explosion volcanique : boum très grave, bouffées d'éruption, grondement qui roule
      rock_fracture       1,5 s  fracturation de roche (grincement, grandes fissures, éclats)
      debris_fall         2,5 s  débris, cailloux et paquets de magma qui retombent, de plus en plus espacés
      meteor_whistle      2,0 s  sifflement de météore qui descend (effet Doppler) et souffle
      meteor_impact       2,5 s  impact de météore lourd (boum, éclatement de roche, magma projeté)
      sky_launch          0,8 s  poing de magma projeté vers le ciel (bouffée d'éruption, souffle qui monte)
    (événements magu.* déclarés dans assets/minepiece/sounds.json, enregistrés par
     minepiece.noah.ability.magu.MaguSoundEvents)
  tools/sounds/out/magu_sounds.png   planche de contrôle : forme d'onde et spectrogramme (fréquences en échelle log,
                                     25 Hz à 16 kHz) de chaque son, RELUS depuis le .ogg encodé
Et affiche pour chaque son : durée, taille du fichier, crête et niveau moyen (dBFS).

Chaîne : synthèse numpy -> WAV 16 bits mono 44 100 Hz (dossier temporaire hors du dépôt, effacé à la fin) -> bande son
dans le séquenceur de la scène Blender -> bpy.ops.sound.mixdown en OGG / Vorbis (FFmpeg embarqué dans Blender). Si le
mixage échoue, repli sur aud.Sound.write (Audaspace, aussi dans Blender ; perd alors les ~3 dernières ms).
Chaque son : coupe-bas 20 Hz (causal), saturation douce (tanh, jamais d'écrêtage dur), crête ramenée à -1 dBFS, fondus
de quelques millisecondes au début et à la fin. Matière : beaucoup de graves, bulles visqueuses (ton grave qui glisse
vers le haut puis éclate), grésillement doux (aigus coupés vers 6 kHz, toujours bas dans le mélange).
(Structure et outils de base repris de make_galaxy_sounds.py.)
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
SEED = 1956
TARGET = 10.0 ** (-1.0 / 20.0)  # crête finale : -1 dBFS
BITRATE = 96  # kbit/s (mono)

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "sounds", "magu")
OUT_DIR = os.path.join(ROOT, "tools", "sounds", "out")
PLANCHE = os.path.join(OUT_DIR, "magu_sounds.png")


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
# Matière du magma : bulles visqueuses, paquets qui s'écrasent, grésillement, craquements
# ----------------------------------------------------------------------------------------------------------------------

def pop_bank(rng):
    """Bruits filtrés où l'on découpe l'éclatement des bulles et les gouttelettes."""
    return band_bank(rng, (800, 1250, 1900), 0.45, 0.5)


def blub(rng, f0, dur, bank=None, pop=0.5):
    """Bulle de magma visqueuse : ton grave qui glisse vers le haut (la bulle se resserre), timbre épais (harmoniques 2
    et 3), qui enfle puis s'éteint ; puis l'éclatement (bref bruit filtré) et quelques gouttelettes si bank est fourni."""
    m = max(64, int(dur * SR))
    out = np.zeros(m + int(0.05 * SR))
    u = np.arange(m) / SR
    f = f0 * rng.uniform(1.6, 2.8) ** smooth(np.clip(u / dur, 0.0, 1.0))
    ph = 2.0 * np.pi * np.cumsum(f) / SR
    tone = (np.sin(ph) + 0.35 * np.sin(2.0 * ph + 0.6) + 0.12 * np.sin(3.0 * ph + 1.1)) / 1.3
    up = 0.35 * dur
    env = smooth(np.clip(u / up, 0.0, 1.0)) * np.exp(-np.maximum(u - up, 0.0) / (0.3 * dur))
    k = min(m, int(0.003 * SR))
    env[-k:] *= np.linspace(1.0, 0.0, k)
    out[:m] = tone * env
    if bank is not None and pop > 0:
        keys = list(bank)
        tp = rng.uniform(0.5, 0.8) * dur
        add_at(out, pop * peak1(grain(rng, bank[keys[int(rng.integers(len(keys)))]], rng.uniform(0.003, 0.008),
                                      rng.uniform(0.0008, 0.0025))), tp)
        for _ in range(int(rng.integers(0, 4))):  # gouttelettes
            g = grain(rng, bank[keys[int(rng.integers(len(keys)))]], 0.002, rng.uniform(0.0003, 0.0008))
            add_at(out, pop * rng.uniform(0.15, 0.45) * peak1(g), tp + rng.uniform(0.004, 0.035))
    return out


def bubbling(rng, n, rate, rmax, start, end, f0s, durs, bank, pops, amp=None):
    """Bulles visqueuses entre start et end ; rate(tt) : débit (bulles/s, au plus rmax) ; amp(tt) : niveau."""
    buf = np.zeros(n)
    tt = start
    while True:
        tt += rng.exponential(1.0 / rmax)
        if tt > end:
            break
        if rng.random() > rate(tt) / rmax:
            continue
        f0 = math.exp(rng.uniform(math.log(f0s[0]), math.log(f0s[1])))
        a = (amp(tt) if amp else 1.0) * rng.uniform(0.4, 1.0)
        add_at(buf, a * blub(rng, f0, rng.uniform(durs[0], durs[1]), bank, rng.uniform(pops[0], pops[1])), tt)
    return buf


def sizzle(rng, n, density, center=3000.0, width=0.6):
    """Grésillement : impulsions très serrées d'amplitudes très inégales (friture de roche fondue), filtrées en bande et
    coupées au-dessus de 6 kHz. Valeur efficace 1 : on le mélange toujours bas."""
    out = np.zeros(n)
    k = max(2, rng.poisson(density * n / SR))
    np.add.at(out, rng.integers(0, n, k), rng.standard_normal(k) * np.exp(rng.normal(0.0, 0.9, k)))
    out = fft_filter(out, lambda f: bp_mag(f, center, width) * lp_mag(f, 6000.0, 2))
    return unit(out)


def splat(rng, size, bank=None):
    """Paquet de magma qui s'écrase : coup sourd de bruit grave, bulle étouffée, petit grésillement qui s'éteint."""
    m = int(SR * (0.12 + 0.2 * size))
    u = np.arange(m) / SR
    thud = causal(rng.standard_normal(m), "lp", rng.uniform(250.0, 500.0))
    thud = peak1(thud * np.minimum(u / 0.0015, 1.0) * np.exp(-u / (0.008 + 0.02 * size)))
    out = thud.copy()
    add_at(out, 0.6 * peak1(blub(rng, rng.uniform(55.0, 110.0), rng.uniform(0.04, 0.09), bank, rng.uniform(0.2, 0.5))),
           0.002)
    out += 0.06 * sizzle(rng, m, 1500.0, 3200.0) * np.exp(-u / (0.04 + 0.08 * size)) * np.minimum(u / 0.01, 1.0)
    return out


def dark_crack(rng, n, t0, subs=3, cutoff=2500.0):
    """Craquement sombre d'un gros choc : grain de bruit grave-médium et quelques sous-craquements serrés."""
    dark = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: lp_mag(f, cutoff, 2) * hp_mag(f, 150.0, 2)))
    crack = np.zeros(n)
    add_at(crack, grain(rng, dark, 0.01, 0.0025), t0)
    for k in range(subs):
        add_at(crack, rng.uniform(0.3, 0.6) * grain(rng, dark, 0.006, 0.0015),
               t0 + 0.003 + 0.004 * k + rng.uniform(0, 0.002))
    return crack


def snap_transient(rng, n, t0, extra):
    """Transitoire très sec : grain large bande (300 Hz - 6 kHz) suivi de quelques sous-claquements serrés."""
    wide = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: hp_mag(f, 300.0, 2) * lp_mag(f, 6000.0, 2)))
    bank = band_bank(rng, (1600, 2600), 0.8, 0.5)
    buf = np.zeros(n)
    add_at(buf, grain(rng, wide, 0.004, 0.0007), t0)
    tt = t0 + rng.uniform(0.001, 0.0025)
    for _ in range(int(rng.integers(2, 4 + extra))):
        add_at(buf, rng.uniform(0.35, 0.7) * grain(rng, bank[(1600, 2600)[int(rng.integers(2))]], 0.003, 0.0006), tt)
        tt += rng.uniform(0.0015, 0.004)
    return buf


# ----------------------------------------------------------------------------------------------------------------------
# Les sons
# ----------------------------------------------------------------------------------------------------------------------

def volcano_rumble(rng):
    """Grondement volcanique qui monte : sous-basses qui battent, bruit grave dont la coupure s'ouvre, grosses bulles
    lentes de plus en plus nombreuses, frottement de roche, grésillement qui arrive ; pic vers 1,3 s puis s'éteint."""
    d = 2.0
    n = samples(d)
    t = times(n)
    s = t / d
    g = 1.0 + 0.14 * smooth(s)  # le grondement monte un peu en hauteur
    sub = (osc(33.0 * g) + 0.8 * osc(35.5 * g, 1.1)  # battement à 2,5 Hz
           + 0.55 * osc(49.5 * g, 2.0) + 0.35 * osc(52.2 * g, 0.4))  # battement à 2,7 Hz
    sub = soft(peak1(sub), 2.4)
    rum = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 70.0 * 4.5 ** smooth(np.clip(T / 1.5, 0, 1)), 3))
    rum = unit(rum) * np.clip(1.0 + 0.5 * wobble(rng, n, 3.0), 0.15, None)
    grit = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 420.0, 0.6)))
    grit *= np.clip(wobble(rng, n, 25.0), 0.0, None) ** 2 * s
    trem = 1.0 - (0.1 + 0.3 * s) * (0.5 + 0.5 * osc(6.0 + 7.0 * s))
    bed = (1.0 * unit(sub) + 0.75 * rum + 0.15 * grit) * trem
    bank = pop_bank(rng)
    gl = bubbling(rng, n, lambda tt: 2.0 + 12.0 * (tt / d) ** 1.2, 14.0, 0.1, 1.75, (45.0, 120.0), (0.12, 0.28),
                  bank, (0.05, 0.3), amp=lambda tt: 0.4 + 0.6 * tt / d)
    siz = sizzle(rng, n, 500.0, 2800.0) * smooth(ramp(t, 0.6, 1.6))
    rise = smooth(ramp(t, 0.0, 1.25)) ** 1.3
    fall = 1.0 - smooth(ramp(t, 1.5, d))
    x = (peak1(bed) + 0.3 * peak1(gl) + 0.025 * siz) * rise * fall
    x = reverb(rng, x, 0.3, 0.15, bright=2500.0, dark=300.0)
    return finish(x, drive=1.5)


def magma_crackle(rng):
    """Bouillonnement : 3 à 6 bulles visqueuses graves qui éclatent, petits craquements secs, grésillement qui
    retombe, gargouillis grave."""
    d = 0.6
    n = samples(d)
    t = times(n)
    bank = pop_bank(rng)
    bub = np.zeros(n)
    k = int(rng.integers(3, 7))
    starts = [rng.uniform(0.004, 0.03)] + sorted(rng.uniform(0.03, 0.4, k - 1).tolist())
    for i, tb in enumerate(starts):
        a = 1.0 if i == 0 else rng.uniform(0.45, 0.95)
        f0 = math.exp(rng.uniform(math.log(85.0), math.log(260.0)))
        add_at(bub, a * blub(rng, f0, rng.uniform(0.035, 0.11), bank, rng.uniform(0.35, 0.8)), tb)
    cr = np.zeros(n)
    cb = band_bank(rng, (1500, 2400, 3200), 0.45, 0.5)
    keys = list(cb)
    for _ in range(int(rng.integers(8, 20))):
        te = 0.004 + 0.5 * rng.random() ** 1.3
        g = grain(rng, cb[keys[int(rng.integers(len(keys)))]], rng.uniform(0.002, 0.005), rng.uniform(0.0004, 0.0012))
        add_at(cr, rng.uniform(0.15, 0.6) * peak1(g), te)
    siz = sizzle(rng, n, 900.0, 3000.0) * (0.35 + 0.65 * np.exp(-t / 0.22))
    siz *= np.clip(1.0 + 0.5 * wobble(rng, n, 25.0), 0.0, None)
    gurgle = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 200.0, 3)))
    gurgle *= np.clip(wobble(rng, n, 12.0), 0.0, None) ** 2 * np.exp(-t / 0.35)
    x = peak1(bub) + 0.22 * peak1(cr) + 0.045 * siz + 0.25 * peak1(gurgle)
    x = fft_filter(x, lambda f: lp_mag(f, 6500.0, 2))
    x = reverb(rng, x, 0.08, 0.2, bright=3000.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.08, d))
    return finish(x, drive=1.3)


def magma_surge(rng):
    """Le magma gonfle : souffle dont la bande monte (120 -> 900 Hz), ton de pression grave qui monte, bulles de plus en
    plus serrées, grésillement ; au sommet (0,72 s) une grosse bulle qui se libère, puis tout retombe."""
    d = 1.2
    n = samples(d)
    t = times(n)
    tp = 0.72
    up = smooth(ramp(t, 0.0, tp))
    env = np.where(t < tp, up ** 1.6, np.exp(-np.maximum(t - tp, 0.0) / 0.2))

    def fc(T):
        a = smooth(np.clip(T / tp, 0.0, 1.0))
        b = smooth(np.clip((T - tp) / 0.4, 0.0, 1.0))
        return 120.0 * (900.0 / 120.0) ** a * (320.0 / 900.0) ** b

    swell = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 1.0)))
    swell *= np.clip(1.0 + 0.35 * wobble(rng, n, 9.0), 0.2, None)
    g = 1.0 + 0.4 * up
    press = soft(peak1(osc(40.0 * g) + 0.6 * osc(60.5 * g, 1.0) + 0.3 * osc(80.0 * g, 2.0)), 2.0)
    bank = pop_bank(rng)
    bub = bubbling(rng, n, lambda tt: 4.0 + 30.0 * min(tt / tp, 1.0) ** 1.5, 34.0, 0.02, tp, (70.0, 230.0),
                   (0.04, 0.12), bank, (0.2, 0.6), amp=lambda tt: 0.4 + 0.6 * min(tt / tp, 1.0))
    siz = sizzle(rng, n, 1200.0, 3000.0) * up ** 2 * np.exp(-np.maximum(t - tp, 0.0) / 0.25)
    rel = np.zeros(n)
    add_at(rel, peak1(blub(rng, 52.0, 0.26, bank, 0.5)), tp - 0.03)
    gl = soft(boom(t, tp, 95.0, 40.0, 0.05, 0.16, 0.01), 1.5)
    x = env * (0.7 * peak1(swell) + 0.6 * peak1(press)) + 0.35 * peak1(bub) + 0.5 * peak1(rel) + 0.45 * peak1(gl)
    x += 0.04 * siz
    x = reverb(rng, x, 0.2, 0.18, bright=3000.0, dark=400.0)
    x *= 1.0 - smooth(ramp(t, d - 0.2, d))
    return finish(x, drive=1.5)


def eruption_launch(rng):
    """Éruption qui propulse : craquement sombre, coup de pression grave (125 -> 40 Hz) doublé d'un grave de bruit,
    explosion dont la coupure chute, jet rugissant qui retombe, éclaboussures de magma, grésillement."""
    d = 1.5
    n = samples(d)
    t = times(n)
    t0 = 0.005
    dc = dark_crack(rng, n, t0, 2, 3000.0)
    low = soft(boom(t, t0, 125.0, 40.0, 0.05, 0.32), 2.0)
    sub = unit(causal(rng.standard_normal(n), "lp", 70.0)) * hit_env(t, t0, 0.4, 0.006)
    ex = tv_filter(rng.standard_normal(n),
                   lambda T, F: lp_mag(F, 160.0 + 3000.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.08), 2))
    ex = unit(ex) * hit_env(t, t0, 0.22, 0.002)
    jet = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 420.0 * (1.0 - 0.4 * np.clip(T / d, 0, 1)), 0.9))
    jet = unit(jet) * hit_env(t, t0 + 0.01, 0.55, 0.04) * np.clip(1.0 + 0.4 * wobble(rng, n, 14.0), 0.2, None)
    roar = unit(causal(rng.standard_normal(n), "lp", 200.0)) * hit_env(t, t0 + 0.02, 0.65, 0.05)
    roar *= np.clip(1.0 + 0.5 * wobble(rng, n, 5.0), 0.2, None)
    bank = pop_bank(rng)
    spat = np.zeros(n)
    tt = 0.06
    while True:  # éclaboussures : serrées au début, de plus en plus rares
        tt += rng.exponential(1.0 / (4.0 + 30.0 * math.exp(-(tt - 0.06) / 0.25)))
        if tt > 1.15:
            break
        a = (0.25 + 0.75 * math.exp(-(tt - 0.06) / 0.4)) * rng.uniform(0.4, 1.0)
        if rng.random() < 0.5:
            add_at(spat, a * splat(rng, rng.uniform(0.1, 0.5), bank), tt)
        else:
            add_at(spat, a * blub(rng, rng.uniform(80.0, 200.0), rng.uniform(0.03, 0.08), bank, rng.uniform(0.3, 0.7)),
                   tt)
    siz = sizzle(rng, n, 1500.0, 3000.0) * hit_env(t, 0.04, 0.6, 0.05)
    x = (0.4 * peak1(dc) + 0.9 * peak1(low) + 0.4 * peak1(sub) + 0.7 * peak1(ex) + 0.55 * peak1(jet)
         + 0.35 * peak1(roar) + 0.25 * peak1(spat) + 0.035 * siz)
    x = reverb(rng, x, 0.35, 0.22, bright=3000.0, dark=350.0)
    x *= 1.0 - smooth(ramp(t, d - 0.3, d))
    return finish(x, drive=1.5)


def hound_growl(rng):
    """Grognement démoniaque : train d'impulsions glottales très grave (56 Hz) une sur deux affaiblie (sous-harmonique,
    voix « cassée »), hauteur qui monte puis s'effondre, formants de gueule qui s'ouvre et se referme, battement rauque
    vers 30 Hz, souffle râpeux, poitrine à l'octave en dessous, bouillonnement et grondement sous la voix."""
    d = 1.4
    n = samples(d)
    t = times(n)
    contour = 1.0 + 0.2 * smooth(ramp(t, 0.0, 0.4)) - 0.28 * smooth(ramp(t, 0.55, 1.35))
    f0 = 56.0 * contour * (1.0 + 0.025 * wobble(rng, n, 5.0) + 0.012 * wobble(rng, n, 45.0))
    ph = np.cumsum(f0) / SR
    cyc = np.floor(ph).astype(int)
    frac = ph - cyc
    nc = int(cyc[-1]) + 2
    amp_c = np.where(np.arange(nc) % 2 == 0, 1.0, 0.5) * np.exp(rng.normal(0.0, 0.22, nc))
    wid_c = rng.uniform(0.045, 0.085, nc)
    pulse = np.exp(-((frac - 0.5) / wid_c[cyc]) ** 2) * amp_c[cyc]
    pulse -= pulse.mean()

    def mouth(T):  # 0 -> 1 -> 0,3 : la gueule s'ouvre puis se referme
        return smooth(np.clip((T - 0.05) / 0.4, 0, 1)) - 0.7 * smooth(np.clip((T - 0.85) / 0.5, 0, 1))

    def formants(T, F):
        o = 1.0 + 0.35 * mouth(T)
        return ((0.8 * bp_mag(F, 230.0 * o, 0.35) + 1.0 * bp_mag(F, 500.0 * o, 0.3) + 0.55 * bp_mag(F, 950.0 * o, 0.3)
                 + 0.25 * bp_mag(F, 1950.0, 0.3)) * lp_mag(F, 3200.0, 2))

    voice = tv_filter(pulse, formants)
    am = np.clip(1.0 + 0.6 * wobble(rng, n, 30.0), 0.15, None)  # battement rauque
    chest = soft(osc(0.5 * f0) + 0.6 * osc(f0, 0.8), 1.8)
    penv = fft_filter(np.abs(pulse), lambda f: lp_mag(f, 150.0, 2))
    penv = np.clip(penv / (np.max(penv) + 1e-9), 0.0, None)
    breath = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 750.0, 1.0))) * (0.25 + penv)
    env = smooth(ramp(t, 0.0, 0.16)) * (1.0 - smooth(ramp(t, 1.05, 1.38))) * (0.8 + 0.2 * smooth(ramp(t, 0.1, 0.5)))
    v = peak1(env * (1.0 * unit(voice) * am + 0.45 * unit(chest) + 0.3 * unit(breath)))
    v = soft(v, 2.2)  # grain de la voix
    bank = pop_bank(rng)
    bub = bubbling(rng, n, lambda tt: 14.0, 14.0, 0.02, 1.25, (60.0, 150.0), (0.06, 0.16), bank, (0.1, 0.4))
    rum = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 110.0, 3)))
    rum *= np.clip(1.0 + 0.5 * wobble(rng, n, 4.0), 0.15, None) * env
    x = v + 0.3 * peak1(bub) + 0.2 * peak1(rum)
    x = reverb(rng, x, 0.25, 0.2, bright=2500.0, dark=350.0)
    x *= 1.0 - smooth(ramp(t, d - 0.1, d))
    return finish(x, drive=1.5)


def jaw_snap(rng):
    """Mâchoire de roche : bref souffle des crocs qui se ferment, double claquement (haut puis bas) avec résonances de
    pierre inharmoniques, éclatement granuleux, coup grave court, miettes de roche, petit grésillement."""
    d = 0.5
    n = samples(d)
    t = times(n)
    t0 = 0.05
    sw = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 280.0 * 5.0 ** smooth(np.clip(T / t0, 0, 1)), 0.6))
    sw = unit(sw) * smooth(ramp(t, 0.0, t0)) ** 2.5 * (1.0 - smooth(ramp(t, t0, t0 + 0.012)))
    wide = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: hp_mag(f, 250.0, 2) * lp_mag(f, 5000.0, 2)))
    clack = np.zeros(n)
    for dt, a in ((0.0, 1.0), (rng.uniform(0.005, 0.009), 0.75)):
        tc = t0 + dt
        add_at(clack, a * peak1(grain(rng, wide, 0.006, 0.0012)), tc)
        for f, tau, w in ((rng.uniform(380.0, 520.0), 0.022, 0.6), (rng.uniform(720.0, 1050.0), 0.012, 0.5),
                          (rng.uniform(1400.0, 1900.0), 0.006, 0.3)):
            add_at(clack, a * w * ring(f, tau * rng.uniform(0.8, 1.2)), tc)
    cr = np.zeros(n)
    add_at(cr, peak1(crunch(rng, 0.14, 650.0, 0.035, 2600.0)), t0)
    thud = soft(boom(t, t0, 150.0, 52.0, 0.015, 0.05), 1.6)
    rum = unit(causal(rng.standard_normal(n), "lp", 240.0)) * hit_env(t, t0, 0.06, 0.002)
    crumbs = np.zeros(n)
    bank = band_bank(rng, (1100, 2000), 0.5, 0.5)
    for _ in range(int(rng.integers(5, 10))):
        add_at(crumbs, rng.uniform(0.2, 0.8) * grain(rng, bank[(1100, 2000)[int(rng.integers(2))]], 0.004, 0.001),
               t0 + 0.02 + 0.25 * rng.random() ** 1.5)
    siz = sizzle(rng, n, 1200.0, 3000.0) * hit_env(t, t0 + 0.01, 0.15, 0.02)
    x = (0.12 * peak1(sw) + 1.0 * peak1(clack) + 0.6 * peak1(cr) + 0.5 * peak1(thud) + 0.3 * peak1(rum)
         + 0.15 * peak1(crumbs) + 0.03 * siz)
    x = reverb(rng, x, 0.12, 0.18, bright=3000.0, dark=400.0)
    return finish(x, drive=1.3)


def meigo_thrust(rng):
    """Avancée fulgurante : souffle qui monte très vite (220 Hz -> 1,3 kHz) et ton d'air comprimé (70 -> 160 Hz), puis
    claquement sec, coup grave court, bouffée d'air qui retombe."""
    d = 0.5
    n = samples(d)
    t = times(n)
    tc = 0.085
    whoosh = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 220.0 * 6.0 ** smooth(np.clip(T / tc, 0, 1)), 0.6))
    whoosh = unit(whoosh) * smooth(ramp(t, 0.0, tc)) ** 2.2 * (1.0 - smooth(ramp(t, tc, tc + 0.015)))
    press = osc(70.0 * (160.0 / 70.0) ** smooth(ramp(t, 0.0, tc)))
    press *= smooth(ramp(t, 0.01, tc)) ** 2 * (1.0 - smooth(ramp(t, tc, tc + 0.02)))
    crack = snap_transient(rng, n, tc, 1)
    thump = soft(boom(t, tc, 170.0, 58.0, 0.015, 0.045), 1.6)
    air = tv_filter(rng.standard_normal(n),
                    lambda T, F: lp_mag(F, 300.0 + 2500.0 * np.exp(-np.maximum(T - tc, 0.0) / 0.05), 2))
    air = unit(air) * hit_env(t, tc, 0.11, 0.002)
    siz = sizzle(rng, n, 900.0, 2800.0) * hit_env(t, tc + 0.01, 0.12, 0.02)
    x = (0.45 * peak1(whoosh) + 0.22 * peak1(press) + 1.0 * peak1(crack) + 0.5 * peak1(thump) + 0.5 * peak1(air)
         + 0.025 * siz)
    x = reverb(rng, x, 0.1, 0.15, bright=3000.0, dark=400.0)
    return finish(x, drive=1.2)


def meigo_impact(rng):
    """Impact perforant : claquement, coup très grave saturé (95 -> 32 Hz), poussée médium, explosion brève ; puis la
    giclée : jet de magma qui part devant (bande qui descend de 2,2 kHz à 420 Hz et s'éloigne), paquets qui s'écrasent
    de plus en plus loin, grésillement."""
    d = 1.2
    n = samples(d)
    t = times(n)
    t0 = 0.004
    crack = snap_transient(rng, n, t0, 1)
    dc = dark_crack(rng, n, t0)
    low = soft(peak1(boom(t, t0, 95.0, 32.0, 0.07, 0.48, 0.002) + 0.5 * boom(t, t0, 165.0, 55.0, 0.025, 0.14)), 2.6)
    punch = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 210.0, 0.7))) * hit_env(t, t0 + 0.002, 0.06, 0.003)
    ex = tv_filter(rng.standard_normal(n),
                   lambda T, F: lp_mag(F, 150.0 + 3500.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.05), 2))
    ex = unit(ex) * hit_env(t, t0, 0.18, 0.0015)

    def fc(T):
        return 2200.0 * (420.0 / 2200.0) ** smooth(np.clip((T - 0.02) / 0.4, 0.0, 1.0))

    spray = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 0.7)))
    spray *= hit_env(t, t0 + 0.015, 0.14, 0.012) * np.clip(1.0 + 0.4 * wobble(rng, n, 40.0), 0.2, None)
    bank = pop_bank(rng)
    splats = np.zeros(n)
    tt = 0.03
    while True:
        tt += rng.exponential(1.0 / (6.0 + 60.0 * math.exp(-(tt - 0.03) / 0.12)))
        if tt > 0.75:
            break
        a = (0.3 + 0.7 * math.exp(-(tt - 0.03) / 0.25)) * rng.uniform(0.4, 1.0)
        add_at(splats, a * splat(rng, rng.uniform(0.1, 0.6), bank), tt)
    siz = sizzle(rng, n, 1500.0, 3000.0) * hit_env(t, 0.03, 0.45, 0.05)
    x = (0.55 * peak1(crack) + 0.45 * peak1(dc) + 1.0 * peak1(low) + 0.4 * peak1(punch) + 0.6 * peak1(ex)
         + 0.4 * peak1(spray) + 0.3 * peak1(splats) + 0.04 * siz)
    x = reverb(rng, x, 0.4, 0.25, bright=3000.0, dark=320.0)
    x *= 1.0 - smooth(ramp(t, d - 0.3, d))
    return finish(x, drive=1.6)


def volcanic_explosion(rng):
    """Explosion volcanique : craquement sombre, boum très grave saturé (78 -> 28 Hz), souffle dont la coupure chute,
    poussée profonde, puis des bouffées d'éruption de plus en plus faibles (le cratère qui « tousse »), grondement qui
    roule, éboulis, magma qui retombe et grésille ; échos lointains et grande réverbération."""
    d = 4.0
    n = samples(d)
    t = times(n)
    t0 = 0.005
    dc = dark_crack(rng, n, t0, 3, 2500.0)
    low = soft(peak1(boom(t, t0, 78.0, 28.0, 0.14, 1.0, 0.003) + 0.6 * boom(t, t0, 135.0, 48.0, 0.045, 0.3)), 2.8)
    blast = tv_filter(rng.standard_normal(n),
                      lambda T, F: lp_mag(F, 110.0 + 3000.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.09), 2))
    blast = unit(blast) * hit_env(t, t0, 0.45, 0.002)
    deep = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 100.0, 0.9))) * hit_env(t, t0 + 0.05, 0.7, 0.05)
    chuffs = np.zeros(n)
    for tc, a in ((0.42, 0.5), (0.86, 0.34), (1.38, 0.2), (1.95, 0.11)):
        tc += rng.uniform(-0.04, 0.04)
        c = soft(boom(t, tc, 100.0, 38.0, 0.05, 0.22, 0.004), 1.8)
        nz = unit(causal(rng.standard_normal(n), "lp", 380.0)) * hit_env(t, tc, 0.12, 0.006)
        chuffs += a * (0.9 * c + 0.5 * peak1(nz))
    roll = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 85.0 + 170.0 * np.exp(-T / 1.3), 3))
    roll = unit(roll) * np.clip(1.0 + 0.55 * wobble(rng, n, 3.5), 0.1, None)
    roll *= smooth(ramp(t, 0.02, 0.4)) * np.exp(-np.maximum(t - 0.4, 0.0) / 1.6)
    crumble = np.zeros(n)
    add_at(crumble, crunch(rng, d - 0.03, 450.0, 1.0, 700.0, 0.9), 0.03)
    bank = pop_bank(rng)
    spl = np.zeros(n)
    tt = 0.15
    while True:  # magma qui retombe
        tt += rng.exponential(1.0 / (2.0 + 25.0 * math.exp(-(tt - 0.15) / 0.6)))
        if tt > 2.6:
            break
        a = (0.25 + 0.75 * math.exp(-(tt - 0.15) / 0.9)) * rng.uniform(0.4, 1.0)
        add_at(spl, a * splat(rng, rng.uniform(0.2, 1.0), bank), tt)
    siz = sizzle(rng, n, 1500.0, 2800.0) * hit_env(t, 0.08, 1.4, 0.15)
    early = 0.55 * peak1(dc) + 1.0 * peak1(low) + 0.55 * peak1(blast) + 0.4 * peak1(deep) + 0.5 * peak1(chuffs)
    early = echo(early, [(0.33, 0.4, 850.0), (0.72, 0.26, 600.0), (1.18, 0.16, 420.0), (1.75, 0.1, 300.0),
                         (2.4, 0.05, 240.0)])
    x = early + 0.5 * peak1(roll) + 0.13 * peak1(crumble) + 0.15 * peak1(spl) + 0.03 * siz
    x = reverb(rng, x, 1.1, 0.35, bright=2400.0, dark=240.0, predelay=0.02)
    x *= 1.0 - smooth(ramp(t, 3.2, d))
    return finish(x, drive=1.8)


def rock_fracture(rng):
    """Fracturation de roche : grandes fissures (coup grave + craquement granuleux + claquement), grincements de roche
    sous tension (glissements saccadés), petites fractures de plus en plus rares, éclats, grondement grave de fond."""
    d = 1.5
    n = samples(d)
    t = times(n)
    buf = np.zeros(n)
    snap = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: bp_mag(f, 1300.0, 0.8)))
    mains = [0.006] + sorted(rng.uniform(0.06, 0.7, int(rng.integers(2, 5))).tolist())
    for i, tm in enumerate(mains):
        a = 1.0 if i == 0 else rng.uniform(0.45, 0.8) * (1.0 - 0.4 * tm)
        add_at(buf, a * 0.85 * ring(rng.uniform(60.0, 115.0), rng.uniform(0.04, 0.075)), tm)
        add_at(buf, a * peak1(crunch(rng, rng.uniform(0.06, 0.16), rng.uniform(220.0, 550.0), rng.uniform(0.03, 0.06),
                                     1500.0)), tm)
        add_at(buf, a * 0.55 * peak1(grain(rng, snap, 0.004, 0.0009)), tm)
    creak_src = unit(fft_filter(rng.standard_normal(SR // 2), lambda f: bp_mag(f, 380.0, 0.5)))
    for _ in range(int(rng.integers(2, 4))):  # grincements : glissements saccadés (30 à 70 coups/s)
        tc = rng.uniform(0.12, 1.1)
        rate = rng.uniform(30.0, 70.0)
        length = rng.uniform(0.06, 0.15)
        a = rng.uniform(0.2, 0.4)
        tt = tc
        while tt < tc + length:
            add_at(buf, a * rng.uniform(0.4, 1.0) * peak1(grain(rng, creak_src, 0.006, 0.0018)), tt)
            tt += rng.uniform(0.7, 1.3) / rate
    tt = 0.01
    while True:  # petites fractures, de plus en plus rares
        tt += rng.exponential(1.0 / (3.0 + 50.0 * math.exp(-tt / 0.35)))
        if tt > 1.35:
            break
        a = rng.uniform(0.15, 0.5) * (0.3 + 0.7 * math.exp(-tt / 0.6))
        c = math.exp(rng.uniform(math.log(250.0), math.log(1500.0)))
        add_at(buf, a * peak1(crunch(rng, rng.uniform(0.004, 0.02), c, rng.uniform(0.003, 0.009), 4000.0)), tt)
    for _ in range(int(rng.integers(10, 17))):  # éclats
        te = 0.01 + 1.0 * rng.random() ** 1.6
        add_at(buf, rng.uniform(0.08, 0.22) * peak1(ring(rng.uniform(1800.0, 3000.0), rng.uniform(0.002, 0.005))), te)
    groan = unit(fft_filter(rng.standard_normal(n), lambda f: lp_mag(f, 140.0, 3)))
    groan *= (0.5 + 0.5 * np.clip(wobble(rng, n, 35.0), 0.0, None)) * hit_env(t, 0.006, 0.5, 0.01)
    x = buf + 0.28 * peak1(groan)
    x = fft_filter(x, lambda f: lp_mag(f, 6000.0, 2))
    x = reverb(rng, x, 0.35, 0.22, bright=3000.0, dark=400.0)
    x *= 1.0 - smooth(ramp(t, d - 0.25, d))
    return finish(x, drive=1.4)


def debris_fall(rng):
    """Débris qui retombent (le premier après 0,12 s : le temps de la retombée) : blocs, pierres, cailloux et paquets
    de magma qui s'écrasent en grésillant ; serrés au début puis de plus en plus espacés, avec rebonds ; poussière."""
    d = 2.5
    n = samples(d)
    t = times(n)
    buf = np.zeros(n)
    bank = band_bank(rng, (450, 1200, 2400), 0.5)
    pops = pop_bank(rng)

    def hit(kind, a, te):
        if kind == 0:  # gros bloc : coup sourd
            s = ring(rng.uniform(100.0, 220.0), rng.uniform(0.02, 0.035))
            m = min(len(s), int(0.03 * SR))
            s[:m] += 0.6 * peak1(grain(rng, bank[450], 0.03, 0.012))[:m]
        elif kind == 1:  # pierre moyenne : toc (surtout du bruit, deux résonances brèves et inharmoniques)
            s = peak1(grain(rng, bank[1200], 0.02, 0.005))
            for f, w in ((rng.uniform(450.0, 1000.0), 0.45), (rng.uniform(1300.0, 2000.0), 0.25)):
                r = w * ring(f, rng.uniform(0.003, 0.007))
                m = min(len(s), len(r))
                s[:m] += r[:m]
        elif kind == 2:  # petit caillou : tic
            s = peak1(grain(rng, bank[2400], 0.008, 0.0015))
            r = 0.3 * ring(rng.uniform(1500.0, 2800.0), rng.uniform(0.0015, 0.003))
            m = min(len(s), len(r))
            s[:m] += r[:m]
        else:  # paquet de magma
            s = splat(rng, rng.uniform(0.2, 0.7), pops)
        add_at(buf, a * peak1(s), te)

    tt = 0.12
    first = True
    while True:  # débit qui décroît : 42 -> 2,5 impacts/s
        if not first:
            tt += rng.exponential(1.0 / (2.5 + 40.0 * math.exp(-(tt - 0.12) / 0.5)))
        if tt > 2.25:
            break
        size = rng.random()
        if first or (size < 0.12 and tt < 1.2):
            kind = 0
        elif size < 0.27:
            kind = 3
        elif size < 0.6:
            kind = 1
        else:
            kind = 2
        first = False
        a = (0.3 + 0.7 * math.exp(-(tt - 0.12) / 0.9)) * min(1.6, math.exp(rng.normal(0.0, 0.35))) \
            * (1.0, 0.75, 0.5, 0.7)[kind]
        hit(kind, a, tt)
        tb = tt
        while kind != 3 and rng.random() < 0.3 and tb < 2.3:  # rebonds (pas pour le magma, qui colle)
            tb += rng.uniform(0.05, 0.16)
            a *= rng.uniform(0.35, 0.6)
            hit(kind, a, tb)
    dust = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 1400.0, 1.1)))
    dust *= np.clip(wobble(rng, n, 60.0), 0.0, None) ** 2 * smooth(ramp(t, 0.1, 0.2)) * np.exp(-np.maximum(t - 0.1, 0) / 0.9)
    x = peak1(buf) + 0.05 * peak1(dust)
    x = fft_filter(x, lambda f: lp_mag(f, 6500.0, 2))
    x = reverb(rng, x, 0.28, 0.12, bright=3000.0, dark=500.0)
    x *= 1.0 - smooth(ramp(t, d - 0.25, d))
    return finish(x, drive=1.3)


def meteor_whistle(rng):
    """Météore qui tombe : sifflement étroit qui descend lentement (1,4 kHz -> 950 Hz) en se rapprochant (de plus en
    plus fort), puis chute rapide (Doppler, -> 380 Hz) au passage vers 0,9 s ; souffle large, rugissement grave de roche
    en feu, crépitement ; la traîne s'éteint jusqu'à 2 s."""
    d = 2.0
    n = samples(d)
    t = times(n)

    def fc(T):
        a = smooth(np.clip(T / 0.88, 0.0, 1.0))
        b = smooth(np.clip((T - 0.82) / 0.33, 0.0, 1.0))
        c = np.clip((T - 1.15) / 0.85, 0.0, 1.0)
        return 1400.0 * (950.0 / 1400.0) ** a * (380.0 / 950.0) ** b * (300.0 / 380.0) ** c

    whistle = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 0.07)))
    tone = osc(fc(t) * (1.0 + 0.004 * wobble(rng, n, 6.0)))
    air = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 0.55 * fc(T), 0.9)))
    roar = unit(causal(rng.standard_normal(n), "lp", 220.0)) * np.clip(1.0 + 0.5 * wobble(rng, n, 6.0), 0.15, None)
    burn = sizzle(rng, n, 300.0, 2200.0, 0.8)
    tp = 0.92
    app = smooth(ramp(t, 0.0, tp)) ** 2.0
    w_env = (0.06 + 0.94 * app) * np.exp(-np.maximum(t - tp, 0.0) / 0.3)
    a_env = (0.05 + 0.95 * app) * np.exp(-np.maximum(t - tp, 0.0) / 0.55)
    r_env = smooth(ramp(t, 0.1, tp)) ** 1.5 * np.exp(-np.maximum(t - tp, 0.0) / 0.4)
    x = w_env * (0.55 * peak1(whistle) + 0.1 * tone) + 0.7 * a_env * peak1(air) + r_env * (0.5 * peak1(roar) + 0.025 * burn)
    x *= 1.0 - smooth(ramp(t, d - 0.3, d))
    return finish(x, drive=1.2)


def meteor_impact(rng):
    """Impact de météore : craquement sombre, boum grave saturé (92 -> 33 Hz), souffle d'explosion, roche qui éclate,
    magma projeté qui s'écrase, cailloux qui retombent, grondement court ; échos et réverbération."""
    d = 2.5
    n = samples(d)
    t = times(n)
    t0 = 0.005
    dc = dark_crack(rng, n, t0, 3, 2800.0)
    low = soft(peak1(boom(t, t0, 92.0, 33.0, 0.08, 0.6, 0.002) + 0.6 * boom(t, t0, 150.0, 55.0, 0.03, 0.2)), 2.6)
    blast = tv_filter(rng.standard_normal(n),
                      lambda T, F: lp_mag(F, 130.0 + 3600.0 * np.exp(-np.maximum(T - t0, 0.0) / 0.07), 2))
    blast = unit(blast) * hit_env(t, t0, 0.32, 0.002)
    cr = np.zeros(n)
    add_at(cr, peak1(crunch(rng, 0.45, 600.0, 0.12, 2500.0, 0.8)), t0)
    roll = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 100.0 + 150.0 * np.exp(-T / 0.8), 3))
    roll = unit(roll) * np.clip(1.0 + 0.5 * wobble(rng, n, 4.0), 0.1, None)
    roll *= smooth(ramp(t, 0.02, 0.25)) * np.exp(-np.maximum(t - 0.25, 0.0) / 0.8)
    bank = pop_bank(rng)
    spl = np.zeros(n)
    tt = 0.02
    while True:
        tt += rng.exponential(1.0 / (5.0 + 50.0 * math.exp(-(tt - 0.02) / 0.15)))
        if tt > 0.9:
            break
        a = (0.3 + 0.7 * math.exp(-(tt - 0.02) / 0.3)) * rng.uniform(0.4, 1.0)
        add_at(spl, a * splat(rng, rng.uniform(0.1, 0.7), bank), tt)
    peb = np.zeros(n)
    pb = band_bank(rng, (1300, 2300), 0.5, 0.5)
    for _ in range(int(rng.integers(8, 16))):
        te = 0.15 + 1.5 * rng.random() ** 1.8
        g = peak1(grain(rng, pb[(1300, 2300)[int(rng.integers(2))]], 0.008, 0.0015))
        r = 0.3 * ring(rng.uniform(1200.0, 2600.0), rng.uniform(0.0015, 0.003))
        g[:min(len(g), len(r))] += r[:min(len(g), len(r))]
        add_at(peb, rng.uniform(0.3, 1.0) * (1.0 - 0.5 * (te - 0.15) / 1.5) * g, te)
    siz = sizzle(rng, n, 1500.0, 3000.0) * hit_env(t, 0.05, 0.8, 0.1)
    early = 0.6 * peak1(dc) + 1.0 * peak1(low) + 0.55 * peak1(blast) + 0.3 * peak1(cr)
    early = echo(early, [(0.27, 0.3, 800.0), (0.6, 0.16, 550.0), (1.0, 0.08, 380.0)])
    x = early + 0.35 * peak1(roll) + 0.2 * peak1(spl) + 0.08 * peak1(peb) + 0.035 * siz
    x = reverb(rng, x, 0.7, 0.3, bright=2600.0, dark=260.0, predelay=0.018)
    x *= 1.0 - smooth(ramp(t, d - 0.5, d))
    return finish(x, drive=1.7)


def sky_launch(rng):
    """Poing de magma lancé vers le ciel : bouffée d'éruption grave (115 -> 52 Hz) et éclat de bruit, souffle dont la
    bande monte (260 Hz -> 1,3 kHz) et qui s'éloigne, quelques bulles qui éclatent, grésillement bref."""
    d = 0.8
    n = samples(d)
    t = times(n)
    t0 = 0.004
    chuff = soft(boom(t, t0, 115.0, 52.0, 0.03, 0.09), 1.6)
    burst = unit(causal(rng.standard_normal(n), "lp", 900.0)) * hit_env(t, t0, 0.045, 0.002)

    def fc(T):
        return 260.0 * 5.0 ** smooth(np.clip(T / 0.5, 0.0, 1.0))

    wh = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, fc(T), 0.5)))
    air = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 0.7 * fc(T), 1.2)))
    env = smooth(ramp(t, 0.0, 0.05)) * np.exp(-np.maximum(t - 0.07, 0.0) / 0.2)
    turb = np.clip(1.0 + 0.3 * wobble(rng, n, 12.0), 0.3, None)
    bank = pop_bank(rng)
    spat = np.zeros(n)
    for _ in range(int(rng.integers(4, 8))):
        add_at(spat, rng.uniform(0.3, 1.0) * blub(rng, rng.uniform(90.0, 220.0), rng.uniform(0.03, 0.07), bank,
                                                  rng.uniform(0.3, 0.7)), 0.01 + 0.25 * rng.random() ** 1.5)
    siz = sizzle(rng, n, 1200.0, 3000.0) * hit_env(t, 0.02, 0.22, 0.02)
    x = (0.75 * peak1(chuff) + 0.4 * peak1(burst) + env * turb * (0.6 * peak1(wh) + 0.45 * peak1(air))
         + 0.2 * peak1(spat) + 0.03 * siz)
    x = reverb(rng, x, 0.15, 0.15, bright=3000.0, dark=400.0)
    x *= 1.0 - smooth(ramp(t, d - 0.15, d))
    return finish(x, drive=1.3)


SOUNDS = [
    ("volcano_rumble", volcano_rumble),
    ("magma_crackle1", magma_crackle),
    ("magma_crackle2", magma_crackle),
    ("magma_crackle3", magma_crackle),
    ("magma_surge", magma_surge),
    ("eruption_launch", eruption_launch),
    ("hound_growl", hound_growl),
    ("jaw_snap", jaw_snap),
    ("meigo_thrust", meigo_thrust),
    ("meigo_impact", meigo_impact),
    ("volcanic_explosion", volcanic_explosion),
    ("rock_fracture", rock_fracture),
    ("debris_fall", debris_fall),
    ("meteor_whistle", meteor_whistle),
    ("meteor_impact", meteor_impact),
    ("sky_launch", sky_launch),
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
        if not fix_serial(ogg, zlib.crc32(("magu/" + name).encode("utf-8")) & 0x7FFFFFFF):
            print("  ! %s : numéro de flux Ogg laissé tel quel (fichier non identique d'un lancement à l'autre)" % name)
        dec = decode(ogg)
        if float(np.max(np.abs(dec))) < 0.995:
            return ogg, dec, method
        x = x * 0.95
    return ogg, dec, method


# ----------------------------------------------------------------------------------------------------------------------
# Planche de contrôle (forme d'onde + spectrogramme)
# ----------------------------------------------------------------------------------------------------------------------

# palette « magma » : noir, rouge sombre, orange, jaune, blanc chaud
CMAP = np.array([[0.0, 0.00, 0.00, 0.02], [0.2, 0.25, 0.03, 0.05], [0.4, 0.55, 0.07, 0.04],
                 [0.6, 0.85, 0.28, 0.05], [0.8, 0.99, 0.62, 0.15], [1.0, 1.00, 0.95, 0.70]])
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
    img[:] = (0.09, 0.085, 0.08)
    texts = [(14, 26, 15, "Magu Magu no Mi : sons synthétisés (relus depuis les .ogg) - forme d'onde, spectrogramme "
                           "25 Hz - 16 kHz (log), -75..0 dB ; traits : 0,1 s / 0,5 s", (0.95, 0.92, 0.9))]
    for i, (name, x, info) in enumerate(items):
        x0 = (i % cols_n) * cw + lm
        y0 = 44 + (i // cols_n) * ch
        dur = len(x) / SR
        texts.append((x0, y0 + 17, 14, name, (1.0, 0.7, 0.35)))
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
        panel[band] = (0.95, 0.4, 0.12)
        panel[core] = (1.0, 0.8, 0.45)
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
    tmp = tempfile.mkdtemp(prefix="magu_sounds_")
    items = []
    try:
        print("\nMagu Magu no Mi : %d son(s) -> %s" % (len(todo), SOUND_DIR))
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
