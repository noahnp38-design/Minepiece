"""
Sons des Dials (30 événements, espace de noms « minepiece_dials ») : ORIGINAUX, entièrement synthétisés ici avec numpy
(oscillateurs, bruit filtré, enveloppes) ; aucun enregistrement ni échantillon venu d'ailleurs. Graine fixe : relancer
le script redonne les mêmes sons. Outils de synthèse et d'encodage repris de make_blackleg_sounds.py.

Lancer (depuis la racine du projet) :
    "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/sounds/make_dial_sounds.py
    (-- nom1 nom2 : ne refait que ces sons)

Produit :
  src/client/resources/assets/minepiece_dials/sounds/dial/<nom>.ogg   OGG Vorbis mono 44,1 kHz
  src/client/resources/assets/minepiece_dials/sounds.json             événements (DialSounds)
Impact et Reject : chocs graves et SECS (air comprimé), jamais d'explosion ni de tonnerre.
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
SEED = 2026
TARGET = 10.0 ** (-1.0 / 20.0)
BITRATE = 96

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SOUND_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece_dials", "sounds", "dial")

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

def swish(rng, t, t0, dur, f_lo, f_hi, width=0.9):
    """Souffle d'un membre qui fend l'air : bruit passe-bande qui monte puis retombe (effet de passage)."""
    n = len(t)
    u = np.clip((t - t0) / dur, 0.0, 1.0)
    bell = np.sin(np.pi * u) ** 1.6
    x = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, f_lo + (f_hi - f_lo) * np.sin(np.pi * np.clip((T - t0) / dur, 0, 1)), width))
    return unit(x) * bell * (t >= t0)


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

# ----------------------------------------------------------------------------------------------------------------------
# Sons des Dials (coquillages de Skypiea) : coquille qui s'ouvre, air comprimé, chocs secs et graves, souffles
# ----------------------------------------------------------------------------------------------------------------------

def shell_click(rng, t, t0, bright=2400.0, tau=0.012):
    """Petit déclic de coquille (nacre) : clic sec + tintement aigu très court."""
    n = len(t)
    click = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, bright, 0.6))) * hit_env(t, t0, tau, 0.0003)
    tink = np.zeros(n)
    add_at(tink, ring(bright * 1.9, 0.03), t0)
    return peak1(click) + 0.3 * peak1(tink)


def air_hiss(rng, t, t0, dur, center, width=1.0):
    """Air qui sort de la coquille : souffle passe-bande en cloche."""
    n = len(t)
    u = np.clip((t - t0) / dur, 0.0, 1.0)
    env = np.sin(np.pi * u) ** 1.2 * (t >= t0)
    return unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, center, width))) * env


def deep_thump(rng, t, t0, f_hi, f_lo, tau, drive=1.8):
    """Choc grave et sec (pas d'explosion) : sinus qui chute vite, un peu saturé, + claque d'air."""
    n = len(t)
    b = soft(boom(t, t0, f_hi, f_lo, 0.02, tau), drive)
    slap = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 900.0, 0.9))) * hit_env(t, t0, 0.02, 0.0005)
    return peak1(b) + 0.45 * peak1(slap)


def s_shell_open(rng):
    d = 0.35
    t = times(samples(d))
    x = shell_click(rng, t, 0.005) + 0.5 * peak1(air_hiss(rng, t, 0.01, 0.25, 1800.0, 1.2))
    return finish(x, drive=0.6)


def s_empty(rng):
    d = 0.4
    t = times(samples(d))
    x = 0.8 * shell_click(rng, t, 0.005, 1600.0) + 0.35 * peak1(air_hiss(rng, t, 0.02, 0.2, 700.0, 0.8))
    x += 0.5 * shell_click(rng, t, 0.12, 1300.0)
    return finish(x, drive=0.4)


def s_absorb(rng):
    """Énergie aspirée : souffle qui se referme vers l'aigu, petit choc mat à la fin."""
    d = 0.55
    n = samples(d)
    t = times(n)
    sweep = tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 3200.0 - 2600.0 * np.clip(T / 0.4, 0, 1), 0.8))
    env = np.clip(t / 0.35, 0, 1) ** 2 * np.exp(-np.maximum(t - 0.35, 0) / 0.05)
    x = unit(sweep) * env + 0.6 * peak1(deep_thump(rng, t, 0.36, 160.0, 70.0, 0.06, 1.2))
    return finish(x, drive=0.8)


def s_charge(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    f = 420.0 + 500.0 * np.clip(t / 0.5, 0, 1)
    x = osc(f) * np.clip(t / 0.4, 0, 1) * np.exp(-np.maximum(t - 0.45, 0) / 0.05)
    x += 0.4 * peak1(air_hiss(rng, t, 0.0, 0.55, 2500.0, 1.2))
    return finish(x, drive=0.6)


def s_shell_break(rng):
    """Coquille qui casse : craquements de nacre, petits éclats qui tintent."""
    d = 0.8
    n = samples(d)
    t = times(n)
    x = np.zeros(n)
    add_at(x, peak1(crunch(rng, 0.5, 2600.0, 0.06, 900.0)), 0.003)
    for k in range(6):
        add_at(x, 0.25 * peak1(ring(rng.uniform(3000, 5200), 0.04)), 0.01 + rng.uniform(0, 0.25))
    x += 0.5 * peak1(deep_thump(rng, t, 0.0, 220.0, 120.0, 0.04, 1.0))
    return finish(x, drive=1.0)


def s_impact_prep(rng):
    """Garde de l'Impact Dial : coquille qui se tend, souffle comprimé grave."""
    d = 0.5
    t = times(samples(d))
    x = shell_click(rng, t, 0.005, 1900.0) + 0.6 * peak1(air_hiss(rng, t, 0.02, 0.4, 400.0, 0.9))
    return finish(x, drive=0.7)


def s_impact_release(rng):
    """Impact Dial : onde de pression, choc grave et sec, claque d'air comprimé (pas une explosion)."""
    d = 0.9
    n = samples(d)
    t = times(n)
    x = deep_thump(rng, t, 0.004, 130.0, 42.0, 0.11, 2.2)
    x += 0.5 * peak1(swish(rng, t, 0.0, 0.12, 500.0, 2200.0, 0.8))
    x += 0.35 * peak1(unit(causal(rng.standard_normal(n), "lp", 180.0)) * hit_env(t, 0.006, 0.25, 0.002))
    x = x + 0.25 * peak1(reverb(rng, x, 0.35, 1.0, 2500.0, 400.0))
    return finish(x, drive=1.4)


def s_reject_charge(rng):
    """Reject Dial : la coquille se charge, grondement qui monte, sifflement tendu."""
    d = 0.9
    n = samples(d)
    t = times(n)
    f = 60.0 + 50.0 * np.clip(t / 0.7, 0, 1) ** 2
    rumble = soft(osc(f) + 0.5 * osc(f * 2.01), 1.5) * np.clip(t / 0.6, 0, 1)
    whine = osc(900.0 + 1500.0 * np.clip(t / 0.7, 0, 1) ** 2) * np.clip((t - 0.2) / 0.5, 0, 1) ** 2
    x = peak1(rumble) + 0.25 * peak1(whine) + 0.3 * peak1(air_hiss(rng, t, 0.0, 0.85, 1200.0, 1.5))
    x *= np.exp(-np.maximum(t - 0.78, 0) / 0.04)
    return finish(x, drive=1.2)


def s_reject_release(rng):
    """Reject Dial : choc énorme mais SEC (pas de tonnerre) : coup très grave, onde d'air, débris."""
    d = 1.6
    n = samples(d)
    t = times(n)
    x = deep_thump(rng, t, 0.004, 110.0, 30.0, 0.22, 2.8)
    x += 0.55 * peak1(swish(rng, t, 0.0, 0.18, 300.0, 3000.0, 0.9))
    deb = np.zeros(n)
    add_at(deb, peak1(crunch(rng, 0.6, 900.0, 0.25, 500.0)), 0.01)
    x += 0.35 * deb
    x += 0.5 * peak1(unit(causal(rng.standard_normal(n), "lp", 120.0)) * hit_env(t, 0.01, 0.5, 0.003))
    x = x + 0.35 * peak1(reverb(rng, x, 0.8, 1.0, 1800.0, 300.0))
    return finish(x, drive=1.8)


def s_reject_recoil(rng):
    """Contrecoup : coup sourd dans le corps, souffle coupé."""
    d = 0.6
    n = samples(d)
    t = times(n)
    x = deep_thump(rng, t, 0.004, 180.0, 70.0, 0.08, 1.4) + 0.3 * peak1(air_hiss(rng, t, 0.02, 0.3, 600.0, 0.8))
    return finish(x, drive=1.2)


def s_axe_slash(rng):
    """Axe Dial : lame d'air tranchante qui siffle (fine, aiguë)."""
    d = 0.6
    n = samples(d)
    t = times(n)
    x = swish(rng, t, 0.0, 0.3, 1800.0, 6500.0, 0.5)
    x += 0.4 * peak1(osc(np.full(n, 3400.0) - 1400.0 * np.clip(t / 0.4, 0, 1)) * np.exp(-t / 0.15))
    x += 0.5 * shell_click(rng, t, 0.002, 2800.0)
    return finish(x, drive=0.9)


def s_axe_hit(rng):
    d = 0.45
    n = samples(d)
    t = times(n)
    x = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 3800.0, 0.8))) * hit_env(t, 0.002, 0.05, 0.0004)
    x += 0.7 * peak1(deep_thump(rng, t, 0.002, 260.0, 120.0, 0.05, 1.2))
    return finish(x, drive=1.0)


def flame_noise(rng, n, cutoff=2200.0):
    base = unit(causal(rng.standard_normal(n), "lp", cutoff))
    return base * (1.0 + 0.4 * wobble(rng, n, 7.0))


def s_flame_start(rng):
    """Flame Dial : whoomph d'allumage, rugissement court."""
    d = 0.7
    n = samples(d)
    t = times(n)
    env = np.clip(t / 0.05, 0, 1) * np.exp(-np.maximum(t - 0.08, 0) / 0.25)
    x = flame_noise(rng, n, 1800.0) * env + 0.5 * peak1(boom(t, 0.0, 120.0, 60.0, 0.05, 0.15))
    return finish(x, drive=1.3)


def s_flame_loop(rng):
    """Jet de flammes continu (1 s, joué en boucle par tranches)."""
    d = 1.0
    n = samples(d)
    t = times(n)
    x = flame_noise(rng, n, 2600.0) * (0.85 + 0.15 * np.sin(2 * np.pi * 3.0 * t))
    pops = np.zeros(n)
    for k in range(14):
        t0 = rng.uniform(0, 0.95)
        pops += 0.4 * peak1(unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 2200.0, 0.8))) * hit_env(t, t0, 0.008, 0.0003))
    x = peak1(x) + 0.3 * pops
    return finish(x, drive=1.1, fade_in=0.02, fade_out=0.03)


def s_flame_end(rng):
    d = 0.5
    n = samples(d)
    t = times(n)
    x = flame_noise(rng, n, 1500.0) * np.exp(-t / 0.12) + 0.4 * shell_click(rng, t, 0.2, 1500.0)
    return finish(x, drive=0.9)


def s_flame_absorb(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    x = tv_filter(rng.standard_normal(n), lambda T, F: lp_mag(F, 3000.0 - 2400.0 * np.clip(T / 0.45, 0, 1))) * np.clip(t / 0.3, 0, 1) * np.exp(-np.maximum(t - 0.4, 0) / 0.05)
    x = unit(x) + 0.5 * shell_click(rng, t, 0.42, 1700.0)
    return finish(x, drive=0.9)


def s_flash_charge(rng):
    d = 0.3
    n = samples(d)
    t = times(n)
    x = osc(1500.0 + 4000.0 * np.clip(t / 0.25, 0, 1)) * np.clip(t / 0.25, 0, 1) ** 2
    return finish(x * 0.6 + 0.2 * air_hiss(rng, t, 0, 0.28, 5000.0, 1.0), drive=0.4)


def s_flash(rng):
    """Flash Dial : déclic lumineux, éclat aigu et bref (sans détonation)."""
    d = 0.6
    n = samples(d)
    t = times(n)
    x = shell_click(rng, t, 0.002, 4200.0, 0.006)
    x += 0.6 * peak1(unit(fft_filter(rng.standard_normal(n), lambda f: hp_mag(f, 4000.0))) * hit_env(t, 0.004, 0.12, 0.001))
    x += 0.3 * peak1(osc(np.full(n, 2637.0)) * np.exp(-t / 0.2))
    return finish(x, drive=0.5)


def s_breath_gust(rng):
    """Breath Dial : rafale de vent."""
    d = 0.9
    n = samples(d)
    t = times(n)
    x = swish(rng, t, 0.0, 0.7, 250.0, 1400.0, 1.2) + 0.4 * peak1(unit(causal(rng.standard_normal(n), "lp", 300.0)) * np.sin(np.pi * np.clip(t / 0.8, 0, 1)))
    return finish(x, drive=0.8)


def s_breath_propel(rng):
    d = 0.7
    n = samples(d)
    t = times(n)
    x = swish(rng, t, 0.0, 0.45, 180.0, 1100.0, 1.2) + 0.5 * peak1(deep_thump(rng, t, 0.0, 120.0, 60.0, 0.06, 1.0))
    return finish(x, drive=0.9)


def s_jet_dash(rng):
    """Jet Dial : poussée de jet, souffle puissant qui file, petit sifflement."""
    d = 0.8
    n = samples(d)
    t = times(n)
    env = np.clip(t / 0.02, 0, 1) * np.exp(-np.maximum(t - 0.25, 0) / 0.2)
    roar = unit(tv_filter(rng.standard_normal(n), lambda T, F: bp_mag(F, 900.0 + 1600.0 * np.exp(-T / 0.3), 1.4))) * env
    x = roar + 0.5 * peak1(deep_thump(rng, t, 0.0, 140.0, 60.0, 0.05, 1.3)) + 0.2 * peak1(osc(np.full(n, 1900.0) - 600 * t) * env)
    return finish(x, drive=1.1)


def s_milky_release(rng):
    """Milky Dial : nuage qui jaillit, souffle doux et cotonneux."""
    d = 1.0
    n = samples(d)
    t = times(n)
    x = unit(causal(rng.standard_normal(n), "lp", 900.0)) * np.sin(np.pi * np.clip(t / 0.9, 0, 1)) ** 0.8
    x += 0.3 * peak1(air_hiss(rng, t, 0.0, 0.8, 1500.0, 1.5)) + 0.4 * shell_click(rng, t, 0.0, 1700.0)
    return finish(x, drive=0.5)


def s_cloud_vanish(rng):
    d = 0.6
    n = samples(d)
    t = times(n)
    x = unit(causal(rng.standard_normal(n), "lp", 1200.0)) * np.exp(-t / 0.18) * np.clip(t / 0.03, 0, 1)
    return finish(x, drive=0.3)


def s_heat_cook(rng):
    """Heat Dial : grésillement de cuisson, vapeur."""
    d = 1.0
    n = samples(d)
    t = times(n)
    x = unit(fft_filter(rng.standard_normal(n), lambda f: bp_mag(f, 3500.0, 1.0))) * (0.6 + 0.4 * wobble(rng, n, 9.0)) * np.sin(np.pi * np.clip(t / 0.95, 0, 1))
    x += 0.4 * shell_click(rng, t, 0.0, 1700.0)
    return finish(x, drive=0.6)


def s_heat_aura(rng):
    d = 1.0
    n = samples(d)
    t = times(n)
    x = unit(causal(rng.standard_normal(n), "lp", 500.0)) * np.sin(np.pi * np.clip(t / 0.95, 0, 1)) + 0.3 * peak1(osc(np.full(n, 110.0)) * np.sin(np.pi * np.clip(t / 0.95, 0, 1)))
    return finish(x, drive=0.7)


def s_lamp_on(rng):
    d = 0.4
    n = samples(d)
    t = times(n)
    x = shell_click(rng, t, 0.003, 2100.0) + 0.35 * peak1(osc(np.full(n, 1318.5)) * np.exp(-t / 0.15) * (t > 0.01))
    return finish(x, drive=0.4)


def s_lamp_off(rng):
    d = 0.35
    n = samples(d)
    t = times(n)
    x = shell_click(rng, t, 0.003, 1500.0) + 0.3 * peak1(osc(np.full(n, 880.0)) * np.exp(-t / 0.08) * (t > 0.01))
    return finish(x, drive=0.4)


def s_tone_record(rng):
    """Tone Dial : la coquille écoute (deux notes montantes)."""
    d = 0.5
    n = samples(d)
    t = times(n)
    x = osc(np.full(n, 784.0)) * hit_env(t, 0.0, 0.12, 0.004) + osc(np.full(n, 1175.0)) * hit_env(t, 0.15, 0.2, 0.004)
    return finish(x + 0.3 * shell_click(rng, t, 0.0), drive=0.3)


def s_tone_stop(rng):
    d = 0.5
    n = samples(d)
    t = times(n)
    x = osc(np.full(n, 1175.0)) * hit_env(t, 0.0, 0.12, 0.004) + osc(np.full(n, 784.0)) * hit_env(t, 0.15, 0.2, 0.004)
    return finish(x + 0.3 * shell_click(rng, t, 0.3), drive=0.3)


def s_vision_capture(rng):
    """Vision Dial : déclic d'obturateur en nacre."""
    d = 0.4
    t = times(samples(d))
    x = shell_click(rng, t, 0.003, 3000.0, 0.008) + 0.8 * shell_click(rng, t, 0.07, 2200.0, 0.01)
    return finish(x, drive=0.4)


SOUNDS = [
    ("shell_open", s_shell_open), ("empty", s_empty), ("absorb", s_absorb), ("charge", s_charge), ("shell_break", s_shell_break),
    ("impact_prep", s_impact_prep), ("impact_release", s_impact_release), ("reject_charge", s_reject_charge),
    ("reject_release", s_reject_release), ("reject_recoil", s_reject_recoil), ("axe_slash", s_axe_slash), ("axe_hit", s_axe_hit),
    ("flame_start", s_flame_start), ("flame_loop", s_flame_loop), ("flame_end", s_flame_end), ("flame_absorb", s_flame_absorb),
    ("flash_charge", s_flash_charge), ("flash", s_flash), ("breath_gust", s_breath_gust), ("breath_propel", s_breath_propel),
    ("jet_dash", s_jet_dash), ("milky_release", s_milky_release), ("cloud_vanish", s_cloud_vanish), ("heat_cook", s_heat_cook),
    ("heat_aura", s_heat_aura), ("lamp_on", s_lamp_on), ("lamp_off", s_lamp_off), ("tone_record", s_tone_record),
    ("tone_stop", s_tone_stop), ("vision_capture", s_vision_capture),
]


def write_sounds_json():
    data = {}
    for name, _ in SOUNDS:
        data[name] = {"subtitle": "subtitles.minepiece_dials." + name, "sounds": ["minepiece_dials:dial/" + name]}
    path = os.path.join(os.path.dirname(SOUND_DIR), "..", "sounds.json")
    import json
    with open(os.path.normpath(path), "w", encoding="utf-8") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
    print("sounds.json :", os.path.normpath(path))


def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    wanted = [a for a in argv if not a.startswith("--")]
    todo = [(nm, fn) for nm, fn in SOUNDS if not wanted or nm in wanted]
    os.makedirs(SOUND_DIR, exist_ok=True)
    tmp = tempfile.mkdtemp(prefix="dial_sounds_")
    try:
        print("\nDials : %d son(s) -> %s" % (len(todo), SOUND_DIR))
        for name, fn in todo:
            rng = np.random.default_rng([SEED, zlib.crc32(name.encode("utf-8"))])
            x = fn(rng)
            ogg, dec, method = encode(x, name, tmp)
            print("  %-16s %5.2f s %6.1f Ko  %s" % (name, len(dec) / SR, os.path.getsize(ogg) / 1024.0, method))
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    write_sounds_json()


main()
