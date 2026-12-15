"""Sons originaux du Gear 5 (MinePiece), synthétisés de zéro (numpy) puis encodés en OGG Vorbis (ffmpeg).

Aucun échantillon externe : percussions (toms, bongos, claquements), rebonds caoutchouteux, crépitements graves du Haki,
foudre, souffle. Graine fixe : relancer le script redonne exactement les mêmes fichiers.

    python3 tools/sounds/make_gear5_sounds.py

Écrit src/client/resources/assets/minepiece/sounds/gear5/*.ogg
"""
import os
import subprocess
import tempfile
import wave

import numpy as np

SR = 44100
RNG = np.random.default_rng(5150)
OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "client", "resources", "assets", "minepiece", "sounds", "gear5")


def t_axis(dur):
    return np.arange(int(dur * SR)) / SR


def env_exp(t, decay):
    return np.exp(-t / decay)


def lowpass(x, cutoff):
    # filtre passe-bas simple (un pôle), appliqué deux fois
    a = np.exp(-2 * np.pi * cutoff / SR)
    y = np.zeros_like(x)
    for _ in range(2):
        acc = 0.0
        out = np.empty_like(x)
        for i, v in enumerate(x):
            acc = (1 - a) * v + a * acc
            out[i] = acc
        x = out
    return x


def highpass(x, cutoff):
    return x - lowpass(x, cutoff)


def glide(f0, f1, t, curve=1.0):
    u = (t / t[-1]) ** curve if len(t) > 1 else t
    f = f0 * (f1 / f0) ** u
    return 2 * np.pi * np.cumsum(f) / SR


def tom(f0=110.0, f1=60.0, dur=0.7, decay=0.22, click=0.25, body=1.0):
    t = t_axis(dur)
    ph = glide(f0, f1, t, 0.35)
    x = np.sin(ph) * env_exp(t, decay) * body
    x += 0.35 * np.sin(2.01 * ph) * env_exp(t, decay * 0.4)
    n = RNG.standard_normal(len(t)) * env_exp(t, 0.012) * click
    return x + highpass(n, 1800)


def bongo(f=380.0, dur=0.22):
    t = t_axis(dur)
    ph = glide(f * 1.25, f, t, 0.2)
    x = np.sin(ph) * env_exp(t, 0.06) + 0.3 * np.sin(1.5 * ph) * env_exp(t, 0.03)
    return x + 0.2 * highpass(RNG.standard_normal(len(t)), 3000) * env_exp(t, 0.006)


def clap(dur=0.18):
    t = t_axis(dur)
    n = highpass(RNG.standard_normal(len(t)), 1200)
    e = np.zeros_like(t)
    for k in (0.0, 0.011, 0.023):
        e += (t >= k) * np.exp(-np.clip(t - k, 0, None) / 0.012)
    e += (t >= 0.03) * np.exp(-np.clip(t - 0.03, 0, None) / 0.06) * 0.6
    return n * e * 0.6


def shaker(dur=0.09):
    t = t_axis(dur)
    n = highpass(RNG.standard_normal(len(t)), 5000)
    return n * np.sin(np.pi * t / dur) ** 2 * 0.25


def boing(f0, f1, dur, vib=7.0, depth=0.06, decay=None, harm=0.35):
    t = t_axis(dur)
    f = f0 * (f1 / f0) ** (t / dur) * (1 + depth * np.sin(2 * np.pi * vib * t) * np.exp(-t / (dur * 0.6)))
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(ph) + harm * np.sin(2 * ph) + 0.15 * np.sin(3 * ph)
    e = env_exp(t, decay if decay else dur * 0.35)
    att = np.clip(t / 0.004, 0, 1)
    return x * e * att


def noise_burst(dur, decay, lo=None, hi=None):
    t = t_axis(dur)
    n = RNG.standard_normal(len(t))
    if hi:
        n = lowpass(n, hi)
    if lo:
        n = highpass(n, lo)
    return n * env_exp(t, decay)


def mix(length, parts):
    out = np.zeros(int(length * SR))
    for start, sig, gain in parts:
        i = int(start * SR)
        j = min(len(out), i + len(sig))
        if j > i:
            out[i:j] += sig[: j - i] * gain
    return out


def norm(x, peak=0.89):
    m = np.max(np.abs(x))
    if m < 1e-9:
        return x
    x = x / m * peak
    fade = min(len(x), int(0.01 * SR))
    x[-fade:] *= np.linspace(1, 0, fade)
    return x


def write(name, x):
    os.makedirs(OUT, exist_ok=True)
    x = norm(x)
    pcm = (np.clip(x, -1, 1) * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        path = tmp.name
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    dst = os.path.join(OUT, name + ".ogg")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-c:a", "libvorbis", "-q:a", "5", dst], check=True)
    os.remove(path)
    print("écrit", dst, "%.2f s" % (len(x) / SR))


# ---------------------------------------------------------------- percussions
def drum():
    return mix(1.0, [(0, tom(120, 58, 1.0, 0.3, 0.3, 1.2), 1.0), (0, tom(240, 150, 0.4, 0.08, 0.0), 0.25)])


def drums():
    """Les tambours de la libération : phrase joyeuse qui accélère (4,2 s), calée sur les impulsions à 0/1/2/3/4 s."""
    parts = []
    # grosses frappes sur les impulsions
    for k, s in enumerate([0.0, 1.0, 2.0, 3.0, 4.0]):
        parts.append((s, tom(115 - k * 4, 55, 0.9, 0.28, 0.3, 1.3), 1.0))
    # motif qui accélère : dum-dum ta, puis de plus en plus vite
    t = 0.18
    gap = 0.34
    i = 0
    while t < 4.05:
        f = [300, 380, 330, 440, 360, 500][i % 6]
        parts.append((t, bongo(f), 0.55 + 0.25 * (i % 2)))
        if i % 3 == 2:
            parts.append((t, clap(), 0.5))
        if i % 2 == 0:
            parts.append((t + gap * 0.5, shaker(), 0.6))
        t += gap
        gap = max(0.095, gap * 0.93)
        i += 1
    # roulement final et tom aigu de joie
    for k in range(10):
        parts.append((3.55 + k * 0.045, bongo(420 + 20 * k, 0.15), 0.4))
    return mix(4.9, parts)


def drums_slow():
    parts = []
    s = 0.0
    gap = 0.45
    for k in range(6):
        parts.append((s, tom(90 - 6 * k, 48, 0.9, 0.3, 0.15, 1.0), 1.0 - 0.12 * k))
        s += gap
        gap *= 1.25
    return mix(3.6, parts)


def heartbeat():
    return mix(0.9, [(0.0, tom(70, 42, 0.4, 0.09, 0.05, 1.2), 1.0), (0.2, tom(62, 40, 0.5, 0.12, 0.03, 1.0), 0.8)])


def laugh():
    # « rire » des tambours : petits rebonds qui sautillent, sans voix
    parts = []
    for k in range(7):
        parts.append((k * 0.13, boing(520 - k * 25, 640 - k * 20, 0.14, 11, 0.12, 0.05, 0.25), 0.7))
        parts.append((k * 0.13, bongo(400 + 30 * (k % 3), 0.12), 0.35))
    return mix(1.2, parts)


# ---------------------------------------------------------------- caoutchouc
def step():
    return boing(240, 380, 0.2, 9, 0.05, 0.06, 0.3) * 0.8 + mix(0.2, [(0, noise_burst(0.05, 0.01, 200, 1200), 0.2)])


def step_quick():
    return boing(330, 520, 0.12, 13, 0.06, 0.035, 0.25)


def jump():
    return boing(170, 820, 0.5, 9, 0.08, 0.2, 0.4) + mix(0.5, [(0, noise_burst(0.3, 0.08, 400, 4000), 0.15)])


def landing():
    t = t_axis(0.9)
    low = np.sin(glide(78, 40, t, 0.5)) * env_exp(t, 0.25)
    return mix(0.9, [(0, low, 1.0), (0.02, boing(180, 120, 0.5, 6, 0.1, 0.16, 0.5), 0.55),
                     (0, noise_burst(0.3, 0.04, 80, 900), 0.35)])


def stretch():
    t = t_axis(0.7)
    f = 160 + 420 * (t / t[-1]) ** 1.6
    ph = 2 * np.pi * np.cumsum(f) / SR
    creak = np.sin(ph + 2.5 * np.sin(2 * np.pi * 37 * t)) * (0.6 + 0.4 * np.sin(2 * np.pi * 23 * t))
    return creak * np.clip(t / 0.05, 0, 1) * np.exp(-np.clip(t - 0.55, 0, None) / 0.05)


def rubber_hit():
    return mix(0.45, [(0, noise_burst(0.08, 0.012, 300, 5000), 0.7), (0.005, boing(220, 150, 0.4, 8, 0.1, 0.1, 0.5), 0.9)])


def decompress():
    t = t_axis(1.1)
    sweep = lowpass(RNG.standard_normal(len(t)), 2500) * np.exp(-t / 0.25)
    thump = np.sin(glide(90, 38, t, 0.4)) * env_exp(t, 0.3)
    return mix(1.1, [(0, sweep, 0.6), (0, thump, 1.0), (0.04, boing(300, 140, 0.6, 5, 0.08, 0.2), 0.4)])


# ---------------------------------------------------------------- Haki, foudre
def haki():
    t = t_axis(1.3)
    x = np.zeros_like(t)
    for _ in range(26):
        s = RNG.uniform(0, 1.15)
        i = int(s * SR)
        n = int(RNG.uniform(0.01, 0.05) * SR)
        burst = RNG.standard_normal(n) * np.exp(-np.arange(n) / (n * 0.3))
        x[i:i + n] += burst[: len(x) - i] * RNG.uniform(0.4, 1.0)
    rumble = lowpass(RNG.standard_normal(len(t)), 120) * 3.0
    return lowpass(x, 900) * 2.0 + rumble * np.sin(np.pi * t / t[-1])


def kaminari():
    t = t_axis(1.5)
    x = np.zeros_like(t)
    for _ in range(60):
        s = RNG.uniform(0, 1.4)
        i = int(s * SR)
        n = int(RNG.uniform(0.002, 0.015) * SR)
        x[i:i + n] += highpass(RNG.standard_normal(n), 2000)[: len(x) - i] * RNG.uniform(0.3, 1.0)
    hum = np.sin(2 * np.pi * 110 * t + 3 * np.sin(2 * np.pi * 7 * t)) * 0.25
    return (x + hum) * np.clip(t / 0.3, 0, 1)


def thunder():
    t = t_axis(2.4)
    crack = highpass(RNG.standard_normal(len(t)), 1500) * np.exp(-t / 0.05)
    rumble = lowpass(RNG.standard_normal(len(t)), 160) * np.exp(-t / 0.7) * 4.0
    return crack + rumble


# ---------------------------------------------------------------- techniques
def gigant_step():
    t = t_axis(1.3)
    low = np.sin(glide(55, 30, t, 0.5)) * env_exp(t, 0.4)
    return mix(1.3, [(0, low, 1.0), (0, noise_burst(0.5, 0.08, 40, 500), 0.6), (0.03, boing(120, 80, 0.8, 4, 0.1, 0.3), 0.45)])


def gigant_grow():
    t = t_axis(1.7)
    f = 70 + 160 * (t / t[-1]) ** 0.7
    ph = 2 * np.pi * np.cumsum(f) / SR
    tone = (np.sin(ph) + 0.5 * np.sin(2 * ph)) * (1 + 0.3 * np.sin(2 * np.pi * 5 * t))
    air = lowpass(RNG.standard_normal(len(t)), 900)
    e = np.clip(t / 0.2, 0, 1) * np.exp(-np.clip(t - 1.4, 0, None) / 0.1)
    return (tone * 0.7 + air * 0.5) * e


def gatling():
    parts = []
    for k in range(8):
        parts.append((k * 0.05, mix(0.1, [(0, noise_burst(0.05, 0.008, 300, 4000), 0.6), (0, tom(180, 120, 0.08, 0.02, 0.1), 0.6)]), 1.0))
    return mix(0.45, parts)


def bajrang_charge():
    t = t_axis(2.6)
    rumble = lowpass(RNG.standard_normal(len(t)), 90) * 4.0
    tone = np.sin(glide(40, 85, t, 1.2)) * 0.6
    e = np.clip(t / 1.0, 0, 1)
    return mix(2.6, [(0, (rumble + tone) * e, 1.0), (0, haki()[: int(1.3 * SR)], 0.4), (1.2, haki()[: int(1.3 * SR)], 0.5)])


def bajrang_impact():
    t = t_axis(3.2)
    boom = np.sin(glide(60, 24, t, 0.4)) * env_exp(t, 0.8)
    crack = noise_burst(3.2, 0.25, 30, 3000)
    return mix(3.2, [(0, boom, 1.0), (0, crack, 0.8), (0.05, thunder(), 0.5), (0.1, boing(110, 60, 1.2, 3, 0.1, 0.5), 0.3)])


def breath():
    t = t_axis(2.2)
    n = lowpass(highpass(RNG.standard_normal(len(t)), 300), 2200)
    e = np.zeros_like(t)
    for s, d, g in [(0.0, 0.55, 0.8), (0.7, 0.45, 1.0), (1.3, 0.5, 0.7)]:
        u = np.clip((t - s) / d, 0, 1)
        e += np.sin(np.pi * u) ** 2 * g * ((t >= s) & (t <= s + d))
    return n * e


def whoosh():
    t = t_axis(0.7)
    n = RNG.standard_normal(len(t))
    lo = lowpass(n, 600)
    hi = lowpass(n, 2400)
    u = t / t[-1]
    return (lo * (1 - u) + hi * u) * np.sin(np.pi * u) ** 1.5


SOUNDS = {
    "drum": drum, "drums": drums, "drums_slow": drums_slow, "heartbeat": heartbeat, "laugh": laugh,
    "step": step, "step_quick": step_quick, "jump": jump, "landing": landing, "stretch": stretch,
    "rubber_hit": rubber_hit, "decompress": decompress, "haki": haki, "kaminari": kaminari, "thunder": thunder,
    "gigant_step": gigant_step, "gigant_grow": gigant_grow, "gatling": gatling, "bajrang_charge": bajrang_charge,
    "bajrang_impact": bajrang_impact, "breath": breath, "whoosh": whoosh,
}

if __name__ == "__main__":
    for name, fn in SOUNDS.items():
        write(name, fn())
