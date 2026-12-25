"""Writes the photos' data for a Tab into the Telugu app: the photos cut wide, for a Tab held sideways, and each
photo's measured dimming there and on a Tab held upright (which shows the phone's own photos).

    python3 make_tab_assets.py WIDE_PHOTOS_DIR WIDE_VEILS_JSON UPRIGHT_VEILS_JSON TELUGU_ASSETS_DIR

WIDE_PHOTOS_DIR comes from fetch_photos.py ("wide") and the two others from fit_veils.py ("wide", "upright").
TELUGU_ASSETS_DIR is telugu/src/main/assets/verse_scroll.
"""
import json
import os
import shutil
import sys

photos_dir, wide_path, upright_path, out_dir = sys.argv[1:5]
here = os.path.dirname(os.path.abspath(__file__))
rows = [line.rstrip('\n').split('\t') for line in open(os.path.join(here, 'photos.tsv'), encoding='utf-8')
        if line.strip() and not line.startswith('#')]
kinds = {f"{kind}-{photo.split('-')[0]}": kind for kind, photo in rows}


def catalog(path):
    veils = json.load(open(path))
    return [{'id': sid, 'kd': veils[sid]['kd'], 'kl': veils[sid]['kl'], 'kind': kind} for sid, kind in kinds.items()]


wide_out = os.path.join(out_dir, 'wide')
os.makedirs(wide_out, exist_ok=True)
for sid in kinds:
    shutil.copyfile(os.path.join(photos_dir, sid + '.webp'), os.path.join(wide_out, sid + '.webp'))
# Anything else in there is from an earlier set.
for name in os.listdir(wide_out):
    if name[:-5] not in kinds:
        os.remove(os.path.join(wide_out, name))
with open(os.path.join(out_dir, 'tab.json'), 'w') as f:
    json.dump({'wide': catalog(wide_path), 'upright': catalog(upright_path)}, f, separators=(',', ':'))
print(len(kinds), 'photos for a Tab')
