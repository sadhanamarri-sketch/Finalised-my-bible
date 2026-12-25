"""Checks every app theme against every scene with its fitted dimming, and prints the lowest contrast.

    python3 check_veils.py SCENES_DIR veils.json          (and "wide" or "upright", as for fit_veils.py)
"""
import json
import os
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
bg, kfile = sys.argv[1], sys.argv[2]
sys.argv = [sys.argv[0], bg, 'none', *sys.argv[3:]]
import fit_veils as vf  # noqa: E402

K = json.load(open(kfile))
THEMES = {  # each theme's ink (onBackground); the quieter text is ink at 80%, the gold as VsColors.onScene sets it
    'classicdark': ('dark', '#EDE8DD'), 'dark': ('dark', '#E8D8C8'),
    'paper': ('light', '#2C221E'), 'sepia': ('light', '#3D312A'), 'light': ('light', '#1F1F1F'),
}
GOLD = {'dark': '#E8C27A', 'light': '#5E4813'}


def lowest(name):
    """A scene's lowest contrast in each theme, on the cards it's shown on."""
    k = K[name[:-5]]
    found = {t: {'ink': 99, 'soft': 99, 'gold': 99} for t in THEMES}
    for each in vf.CARDS[vf.shape]:
        vf.lay_on(each)
        img = vf.card(os.path.join(bg, name))
        for theme, (fam, ink) in THEMES.items():
            f = vf.FAMILIES[fam]
            a = 1 - (1 - f['base']) * (1 - k['kd' if fam == 'dark' else 'kl'])
            out = img * (1 - a[:, None, None]) + f['color'] * a[:, None, None]
            region = out[vf.BAND[0]:vf.BAND[1], vf.X0:vf.X1]
            lb = vf.lum(region)
            for text, (hexc, op) in {'ink': (ink, 1.0), 'soft': (ink, 0.8), 'gold': (GOLD[fam], 1.0)}.items():
                tc = vf.srgb(hexc) * op + region * (1 - op)
                c = float(np.percentile(vf.contrast(vf.lum(tc), lb), 3))
                found[theme][text] = min(found[theme][text], c)
    return found


if __name__ == '__main__':
    with ProcessPoolExecutor() as workers:
        scenes = list(workers.map(lowest, sorted(x for x in os.listdir(bg) if x.endswith('.webp'))))
    print(f'lowest contrast over all {len(K)} scenes (worst 3% of pixels behind the text):')
    for theme in THEMES:
        w = {text: min(s[theme][text] for s in scenes) for text in ('ink', 'soft', 'gold')}
        print(f"  {theme:12s} verse {w['ink']:4.1f}   context lines {w['soft']:4.1f}   reference {w['gold']:4.1f}")
