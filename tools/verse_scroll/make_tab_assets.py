"""Writes the photos' data for a Tab into the Telugu app: each one's measured dimming on a Tab held upright.

    python3 make_tab_assets.py UPRIGHT_VEILS_JSON TELUGU_ASSETS_DIR

UPRIGHT_VEILS_JSON comes from fit_veils.py ("upright"). TELUGU_ASSETS_DIR is
telugu/src/main/assets/verse_scroll.
"""
import json
import os
import sys

upright_path, out_dir = sys.argv[1:3]
here = os.path.dirname(os.path.abspath(__file__))
rows = [line.rstrip('\n').split('\t') for line in open(os.path.join(here, 'photos.tsv'), encoding='utf-8')
        if line.strip() and not line.startswith('#')]
kinds = {f"{kind}-{photo.split('-')[0]}": kind for kind, photo in rows}
veils = json.load(open(upright_path))
upright = [{'id': sid, 'kd': veils[sid]['kd'], 'kl': veils[sid]['kl'], 'kind': kind} for sid, kind in kinds.items()]
os.makedirs(out_dir, exist_ok=True)
with open(os.path.join(out_dir, 'tab.json'), 'w') as f:
    json.dump({'upright': upright}, f, separators=(',', ':'))
print(len(kinds), 'photos for a Tab')
