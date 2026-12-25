"""Downloads Verse Scroll's background photos (photos.tsv) from Unsplash and makes them ready to ship.

    python3 fetch_photos.py OUT_DIR [CACHE_DIR] [wide]

Each photo is fetched from Unsplash's image service already cropped to a 1080x2340 phone screen around
its busiest part ("entropy" crop), kept in CACHE_DIR (if given) so it's only downloaded once, then
scaled to 900x1950, softened a touch and saved as WebP in OUT_DIR as <kind>-<first part of its id>.webp,
the name the app knows it by. Behind the veil and the verse the smaller size doesn't show, and it keeps
the 107 photos to about 12 MB.

With "wide", for a Tab held sideways (the Telugu app's): cropped to 1920x1200 and kept at that size, as
the phone's cut to that shape is a blurred strip of it. About 17 MB. Give each its own CACHE_DIR.
"""
import io
import os
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor

from PIL import Image, ImageFilter

QUALITY = 66
SOFTEN = 0.5

args = [a for a in sys.argv[1:] if a != 'wide']
wide = len(args) < len(sys.argv) - 1
FETCH = (1920, 1200) if wide else (1080, 2340)
SHIP = (1920, 1200) if wide else (900, 1950)
out_dir = args[0]
cache_dir = args[1] if len(args) > 1 else None
for d in (out_dir, cache_dir):
    if d:
        os.makedirs(d, exist_ok=True)
here = os.path.dirname(os.path.abspath(__file__))
rows = [line.rstrip('\n').split('\t') for line in open(os.path.join(here, 'photos.tsv'), encoding='utf-8')
        if line.strip() and not line.startswith('#')]


def make(row):
    kind, photo = row
    name = f"{kind}-{photo.split('-')[0]}"
    cached = os.path.join(cache_dir, name + '.jpg') if cache_dir else None
    if cached and os.path.exists(cached):
        data = open(cached, 'rb').read()
    else:
        url = (f'https://images.unsplash.com/photo-{photo}'
               f'?w={FETCH[0]}&h={FETCH[1]}&fit=crop&crop=entropy&q=92&fm=jpg')
        with urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'verse-scroll-assets'})) as r:
            data = r.read()
        if cached:
            open(cached, 'wb').write(data)
    im = Image.open(io.BytesIO(data)).convert('RGB')
    if im.size != SHIP:
        im = im.resize(SHIP, Image.LANCZOS)
    im = im.filter(ImageFilter.GaussianBlur(SOFTEN))
    path = os.path.join(out_dir, name + '.webp')
    im.save(path, 'WEBP', quality=QUALITY, method=6)
    return os.path.getsize(path)


with ThreadPoolExecutor(4) as workers:
    sizes = list(workers.map(make, rows))
print(len(rows), 'photos in', out_dir, f'({sum(sizes) / 1e6:.1f} MB)')
