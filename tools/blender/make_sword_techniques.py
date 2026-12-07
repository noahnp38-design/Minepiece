"""Techniques d'épéiste : une animation du corps par technique (bassin, torse, tête, épaules, coudes, poignets, hanches,
genoux) et le trajet des vrais sabres (fourreaux de la ceinture, mains, bouche).

Lancer depuis la racine du projet :
  blender -b --factory-startup --python tools/blender/make_sword_techniques.py -- [--no-render] [--only id1,id2]

Les clés de chaque technique sont écrites ici (fichiers techs_ittoryu.py, techs_nitoryu.py, techs_santoryu.py) avec
les repères de sword_tech_rig.py (P, D, F) ; les mains qui doivent tomber sur une poignée, une bouche de fourreau ou la
poignée tenue par l'autre main, et les pieds qui restent au sol, sont résolus à chaque tick (cinématique inverse).

Produit :
  src/client/resources/assets/minepiece/sword_tech/anim/<id>.json   tables lues par le jeu (TechAnim)
  tools/blender/out/sword_tech/<id>.blend                           scène animée (perso, ceinture, fourreaux, sabres)
  tools/blender/out/sword_tech/<id>_planche.png                     images clés (3 vues)
"""
import os
import sys

import bpy

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import sword_tech_rig as rig  # noqa: E402
import techs_ittoryu  # noqa: E402

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS
ONLY = None
if "--only" in ARGS:
    ONLY = set(ARGS[ARGS.index("--only") + 1].split(","))

STYLES = [techs_ittoryu]
for extra in ("techs_nitoryu", "techs_santoryu"):
    if os.path.exists(os.path.join(HERE, extra + ".py")):
        STYLES.append(__import__(extra))


def main():
    os.makedirs(rig.OUT, exist_ok=True)
    for mod in STYLES:
        for anim in mod.ANIMS():
            if ONLY and anim.id not in ONLY:
                continue
            anim.solve()
            path = anim.write()
            print("   écrit", os.path.relpath(path, rig.sg.ROOT), " iai_from", anim.iai_from)
            sc = rig.build_scene(anim)
            bpy.ops.wm.save_as_mainfile(filepath=os.path.join(rig.OUT, anim.id + ".blend"))
            if RENDER:
                out, picks = rig.render_sheet(anim, sc)
                print("   planche", os.path.relpath(out, rig.sg.ROOT), "ticks", picks)


main()
