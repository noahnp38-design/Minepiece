"""Jambe Noire : texture 16 x 16 du parchemin d'apprentissage (même parchemin que celui du Galaxy Style, emblème :
jambe noire et flammes de la palette Diable Jambe, ruban rouge feu).

Lancer : "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/blackleg/make_blackleg_scroll.py
"""
import os

import bpy
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "..", "..", "src", "client", "resources", "assets", "minepiece", "textures", "item",
                   "black_leg_style_scroll.png")
PAL = {"A": 0x8A7040, "B": 0xC4A870, "C": 0xE8D3A0, "K": 0x141010, "F": 0xFF7900, "G": 0xFFC928, "R": 0xFF3100,
       "D": 0x9C1400}
ART = [
    "................",
    "...AAAAAAAAAA...",
    "..ABCCCCCCCCBA..",
    "..ACCCCCCCCCCA..",
    "...ACCKKCRCCA...",
    "...ACCKKCFRCA...",
    "...ACCKKCGFCA...",
    "...ACCKKKKKCA...",
    "...ACCKKKKKFA...",
    "...ACCCCCCGCA...",
    "...ACCBBBBCCA...",
    "..ACCCCCCCCCCA..",
    "..ABCCCCCCCCBA..",
    "...AAAARRAAAA...",
    ".......RD.......",
    "......R..D......",
]
img = np.zeros((16, 16, 4), dtype=np.float32)
for y, row in enumerate(ART):
    for x, ch in enumerate(row):
        if ch in PAL:
            c = PAL[ch]
            img[y, x] = ((c >> 16 & 255) / 255, (c >> 8 & 255) / 255, (c & 255) / 255, 1.0)
im = bpy.data.images.new("scroll", 16, 16, alpha=True)
im.pixels.foreach_set(np.ascontiguousarray(np.flipud(img)).ravel())
im.filepath_raw = os.path.abspath(OUT)
im.file_format = "PNG"
im.save()
print("écrit", os.path.abspath(OUT))
