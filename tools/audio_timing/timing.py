"""Verse timings for a recorded chapter.

espeak reads the chapter's heading and verses (one call, an exact silent gap after each) at the
narrator's pace, and a little slower and faster; each reading is matched to the recording by its
sound (MFCC features every 20 ms, dynamic time warping in a band around the straight line from
start to end); each verse's start is moved onto the narrator's nearest pause, and the three
readings vote. Each verse ends where the pause before the next one begins. refine.py then chooses
among nearby pauses by verse length where the readings disagreed.
"""
import os, re, ctypes, subprocess
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
SR = 16000
STEP = 0.020          # seconds per feature frame
GAP = 1.5             # espeak's gap after each text, in seconds
KEEP_GAP = 0.25       # what's kept of it in the reading that's matched

lib = ctypes.CDLL(os.path.join(HERE, 'libdtw2.so'))
_ip = ctypes.POINTER(ctypes.c_int)
_fp = ctypes.POINTER(ctypes.c_float)
lib.dtw_path.argtypes = [_fp, ctypes.c_int, _fp, ctypes.c_int, ctypes.c_int, _ip, _ip, _ip, _ip, _ip]
lib.dtw_path.restype = ctypes.c_int
lib.dtw_path_p1.argtypes = [_fp, ctypes.c_int, _fp, ctypes.c_int, ctypes.c_int, _ip, _ip, ctypes.c_int, ctypes.c_double,
                            _ip, _ip, _ip, _ip, ctypes.POINTER(ctypes.c_double)]
lib.dtw_path_p1.restype = ctypes.c_int


# ---- audio ----

def decode(data_or_path, start=None, dur=None):
    """A recording (a path, or an MP3's bytes) as 16 kHz mono floats."""
    cmd = ['ffmpeg', '-hide_banner', '-loglevel', 'error', '-nostdin']
    if start is not None: cmd += ['-ss', f'{start:.3f}']
    cmd += ['-i', 'pipe:0' if isinstance(data_or_path, (bytes, bytearray)) else data_or_path]
    if dur is not None: cmd += ['-t', f'{dur:.3f}']
    cmd += ['-ac', '1', '-ar', str(SR), '-f', 's16le', 'pipe:1']
    raw = subprocess.run(cmd, check=True, capture_output=True,
                         input=data_or_path if isinstance(data_or_path, (bytes, bytearray)) else None).stdout
    return np.frombuffer(raw, dtype=np.int16).astype(np.float32) / 32768


def digital_silences(x, thr=-70.0, min_len=0.05):
    """Stretches of digital silence (start s, end s), where files were joined end to end."""
    n = len(x) // 160
    db = np.empty(n, np.float32)
    for s in range(0, n, 200000):
        e = min(n, s + 200000)
        db[s:e] = 20 * np.log10(np.sqrt(np.mean(x[s * 160:e * 160].reshape(e - s, 160) ** 2, axis=1)) + 1e-9)
    q = np.concatenate(([0], (db < thr).astype(np.int8), [0]))
    d = np.diff(q)
    return [(a / 100, b / 100) for a, b in zip(np.where(d == 1)[0], np.where(d == -1)[0]) if (b - a) / 100 >= min_len]


def envelope(x, sr=SR):
    """Loudness in dB every 10 ms, smoothed over 50 ms."""
    hop = sr // 100
    n = len(x) // hop
    out = np.empty(n, np.float32)
    for s in range(0, n, 200000):
        e = min(n, s + 200000)
        seg = x[s * hop:e * hop].reshape(e - s, hop)
        out[s:e] = 20 * np.log10(np.sqrt(np.mean(seg.astype(np.float32) ** 2, axis=1)) + 1e-9)
    return np.convolve(out, np.ones(5) / 5, 'same')


def quiet_stretches(env, drop=12.0, min_len=0.12):
    """The quiet stretches (start s, end s): at least [drop] dB below the loud parts within 3 s."""
    n = len(env)
    if n == 0: return []
    loud = np.array([np.percentile(env[max(0, i - 300):i + 300], 80) for i in range(0, n, 50)])
    loud = np.repeat(loud, 50)[:n]
    q = env < loud - drop
    out, i = [], 0
    while i < n:
        if q[i]:
            j = i
            while j < n and q[j]: j += 1
            if (j - i) / 100 >= min_len: out.append((i / 100, j / 100))
            i = j
        else: i += 1
    return out


def snap_near(t, stretches, within=0.8):
    """The end of the quiet stretch [t] is in, else of the nearest within [within] s (where speech
    starts again), less 80 ms; else [t]. Returns (time, how far it moved or None)."""
    best = None
    for a, b in stretches:
        if b < t - within: continue
        if a > t + within: break
        d = 0.0 if a <= t <= b else min(abs(t - a), abs(t - b))
        if best is None or d < best[0]: best = (d, b)
    if best is None: return t, None
    s = max(0.0, best[1] - 0.08)
    return s, abs(s - t)


# ---- features ----

_banks = {}

def _bank(sr, nfft, nfilt=26):
    key = (sr, nfft)
    if key not in _banks:
        mel = lambda f: 2595 * np.log10(1 + f / 700)
        imel = lambda m: 700 * (10 ** (m / 2595) - 1)
        hz = imel(np.linspace(mel(60), mel(7600), nfilt + 2))
        freqs = np.arange(nfft // 2 + 1) * sr / nfft
        fb = np.zeros((nfilt, nfft // 2 + 1), np.float32)
        for k in range(1, nfilt + 1):
            l, c, r = hz[k - 1], hz[k], hz[k + 1]
            fb[k - 1] = np.clip(np.minimum((freqs - l) / (c - l), (r - freqs) / (r - c)), 0, None)
        _banks[key] = fb
    return _banks[key]

DCT = np.cos(np.pi / 26 * (np.arange(26)[None, :] + 0.5) * np.arange(13)[:, None]).astype(np.float32)

SILENT = -2.0         # every coefficient of a silent frame, when silence is marked (mfcc's [silence])

def mfcc(x, sr=SR, normalise=True, silence=None):
    """12 cepstral coefficients every 20 ms (32 ms windows), normalised over the whole signal. With
    [silence] (a level, RMS), frames quieter than that are all one point (SILENT), away from speech,
    normalised over the rest: silence then matches silence and nothing else."""
    win, hop = round(0.032 * sr), round(STEP * sr)
    nfft = 1 << (win - 1).bit_length()
    fb = _bank(sr, nfft)
    x = np.append(x[:1], x[1:] - 0.97 * x[:-1]).astype(np.float32)
    n = 1 + (len(x) - win) // hop if len(x) >= win else 0
    out = np.empty((n, 12), np.float32)
    w = np.hamming(win).astype(np.float32)
    for s in range(0, n, 4096):
        e = min(n, s + 4096)
        idx = np.arange(win)[None, :] + hop * np.arange(s, e)[:, None]
        pw = np.abs(np.fft.rfft(x[idx] * w, nfft)) ** 2 / nfft
        out[s:e] = (np.log(pw @ fb.T + 1e-10) @ DCT.T)[:, 1:]
    if silence is None or n == 0:
        return (out - out.mean(0)) / (out.std(0) + 1e-8) if normalise else out
    raw = np.asarray(x, np.float32)
    level = np.array([np.sqrt(np.mean(raw[hop * i:hop * i + win] ** 2)) for i in range(n)])
    quiet = level < silence
    voiced = out[~quiet] if (~quiet).sum() > 10 else out
    out = (out - voiced.mean(0)) / (voiced.std(0) + 1e-8)
    out[quiet] = SILENT
    return out


# ---- espeak ----

def _escape(t):
    return t.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')

def synth(texts, voice, rate, keep=None):
    """[texts] read by espeak; returns the reading (22050 Hz floats, each long gap cut down to
    KEEP_GAP, or what [keep] gives for the text before it, with a little noise in it) and where each
    text starts in it, in seconds."""
    ssml = '<speak>' + ''.join(_escape(t) + f'<break time="{int(GAP * 1000)}ms"/>' for t in texts) + '</speak>'
    out = subprocess.run(['espeak-ng', '-m', '-v', voice, '-s', str(rate), '--stdout', '--stdin'],
                         input=ssml.encode('utf-8'), check=True, capture_output=True).stdout
    k = out.find(b'data')
    sr = int.from_bytes(out[24:28], 'little')
    x = np.frombuffer(out[k + 8:len(out) - ((len(out) - k - 8) % 2)], dtype=np.int16)
    # The gaps: runs of exact zeros at least 80% of GAP long.
    z = np.concatenate(([0], (x == 0).astype(np.int8), [0]))
    d = np.diff(z)
    starts, ends = np.where(d == 1)[0], np.where(d == -1)[0]
    gaps = [(s, e) for s, e in zip(starts, ends) if e - s >= 0.8 * GAP * sr]
    if len(gaps) != len(texts):
        raise RuntimeError(f'espeak gave {len(gaps)} gaps for {len(texts)} texts')
    pieces, at, offsets, prev = [], 0, [], 0
    rng = np.random.default_rng(0)
    for i, (s, e) in enumerate(gaps):
        seg = x[prev:s].astype(np.float32) / 32768
        offsets.append(at / sr)
        pieces.append(seg)
        kept = int((keep[i] if keep is not None else KEEP_GAP) * sr)
        pieces.append(rng.normal(0, 3e-4, kept).astype(np.float32))
        at += len(seg) + kept
        prev = e
    return np.concatenate(pieces), offsets, sr


# ---- matching ----

def _path(A, B, lo, hi):
    n, m = len(A), len(B)
    pi = np.empty(n + m, np.int32); pj = np.empty(n + m, np.int32); edge = ctypes.c_int(0)
    A = np.ascontiguousarray(A, np.float32); B = np.ascontiguousarray(B, np.float32)
    lo = np.ascontiguousarray(lo, np.int32); hi = np.ascontiguousarray(hi, np.int32)
    L = lib.dtw_path(A.ctypes.data_as(_fp), n, B.ctypes.data_as(_fp), m, A.shape[1],
                     lo.ctypes.data_as(_ip), hi.ctypes.data_as(_ip), pi.ctypes.data_as(_ip), pj.ctypes.data_as(_ip), ctypes.byref(edge))
    if L < 0: raise MemoryError('dtw')
    return pi[:L][::-1], pj[:L][::-1], edge.value

def match_diag(A, B, width_s=None):
    """For each frame of B (the reading), the first frame of A (the recording) matched to it, and how
    many cells of the path ran along its band's edge. Matched within a band around the straight line
    from start to end, [width_s] seconds either side (by default a fifth of the recording, between
    40 s and 90 s), or over the whole grid when that's small."""
    n, m = len(A), len(B)
    if n * m <= 60_000_000:
        lo, hi = np.zeros(n, np.int64), np.full(n, m - 1, np.int64)
    else:
        w = int((width_s if width_s else min(90.0, max(40.0, 0.2 * n * STEP))) / STEP)
        centre = np.arange(n) * (m - 1) / max(1, n - 1)
        lo = np.clip(np.floor(centre - w), 0, m - 1).astype(np.int64)
        hi = np.clip(np.ceil(centre + w), 0, m - 1).astype(np.int64)
        lo[0] = 0; hi[-1] = m - 1
    pi, pj, edge = _path(A, B, lo, hi)
    first = np.full(m, -1, np.int64)
    order = np.unique(pj, return_index=True)
    first[order[0]] = pi[order[1]]
    for j in range(1, m):
        if first[j] < 0: first[j] = first[j - 1]
    return first, edge


def _pool(F, k):
    """Features [k] frames together (their mean)."""
    n = len(F) // k * k
    return F[:n].reshape(-1, k, F.shape[1]).mean(1) if n else F[:1].copy()

def _tidy_band(lo, hi, m):
    """A band dtw_path and dtw_path_p1 can use: both edges non-decreasing, each row's start no further than
    the row before reaches."""
    lo = np.clip(lo, 0, m - 1).astype(np.int64); hi = np.clip(hi, 0, m - 1).astype(np.int64)
    lo = np.minimum.accumulate(lo[::-1])[::-1]
    hi = np.maximum(np.maximum.accumulate(hi), lo)
    lo[1:] = np.minimum(lo[1:], hi[:-1] + 1)
    lo[0] = 0
    return lo, hi

def _steady_path(A, B, lo, hi, begin_rows, skip):
    n, m = len(A), len(B)
    pi = np.empty(n + m, np.int32); pj = np.empty(n + m, np.int32)
    edge, end, cost = ctypes.c_int(0), ctypes.c_int(-1), ctypes.c_double(0)
    A = np.ascontiguousarray(A, np.float32); B = np.ascontiguousarray(B, np.float32)
    lo = np.ascontiguousarray(lo, np.int32); hi = np.ascontiguousarray(hi, np.int32)
    L = lib.dtw_path_p1(A.ctypes.data_as(_fp), n, B.ctypes.data_as(_fp), m, A.shape[1], lo.ctypes.data_as(_ip),
                        hi.ctypes.data_as(_ip), int(begin_rows), float(skip), pi.ctypes.data_as(_ip),
                        pj.ctypes.data_as(_ip), ctypes.byref(edge), ctypes.byref(end), ctypes.byref(cost))
    if L == -1: raise MemoryError('dtw')
    if L < 0: raise ValueError('the reading has no match in the recording')
    return pi[:L][::-1], pj[:L][::-1], edge.value, end.value, cost.value

def match_within(A, B, begin_s, expected_s, coarse=5, near_s=6.0, max_cells=300_000_000):
    """For a recording's features [A] holding a reading [B] (both every STEP seconds) that starts in
    its first [begin_s] seconds and ends anywhere after: for each frame of B, the first frame of A
    matched to it; the frame of A the reading ends in; how many cells of the fine path ran along its
    band's edge; and the rough match's cost for its length. Matched roughly first, [coarse] frames
    together, with the reading's pace kept between half and twice the recording's (dtw_path_p1), over
    the whole grid (or, when that's too big, in a band around the line at the pace [expected_s] gives,
    a quarter of it or 90 s either side), each frame of the recording left out costing what two frames
    picked at random do; then finely (match_diag's steps), within [near_s] seconds of the rough path,
    from where it starts to where it ends."""
    n, m = len(A), len(B)
    k = coarse
    Ac, Bc = _pool(A, k), _pool(B, k)
    nc, mc = len(Ac), len(Bc)
    begin_c = min(nc - 1, int(begin_s / (STEP * k)))
    if nc * mc <= max_cells:
        lo, hi = np.zeros(nc, np.int64), np.full(nc, mc - 1, np.int64)
    else:
        rows = np.arange(nc)
        slope = (mc - 1) / max(1.0, expected_s / (STEP * k))
        w = max(90.0, 0.25 * expected_s) / (STEP * k) * slope
        centre = (rows - begin_c / 2) * slope
        lo, hi = np.floor(centre - w), np.ceil(centre + w)
        lo[:begin_c + 1] = 0
    lo, hi = _tidy_band(lo, hi, mc)
    rng = np.random.default_rng(0)
    skip = float(np.median(np.linalg.norm(Ac[rng.integers(0, nc, 4000)] - Bc[rng.integers(0, mc, 4000)], axis=1)))
    pic, pjc, _, end_c, cost = _steady_path(Ac, Bc, lo, hi, begin_c, skip)
    start_c = int(pic[0])
    jmin = np.full(nc, mc, np.int64); jmax = np.full(nc, -1, np.int64)
    np.minimum.at(jmin, pic, pjc); np.maximum.at(jmax, pic, pjc)
    W = int(near_s / STEP)
    r0, r1 = start_c * k, min(n, (end_c + 1) * k)
    ic = np.clip(np.arange(r0, r1) // k, start_c, end_c)
    lo_f, hi_f = _tidy_band(jmin[ic] * k - W, (jmax[ic] + 1) * k - 1 + W, m)
    hi_f[-1] = m - 1
    pi, pj, edge = _path(A[r0:r1], B, lo_f, hi_f)
    first = np.full(m, -1, np.int64)
    order = np.unique(pj, return_index=True)
    first[order[0]] = pi[order[1]] + r0
    for j in range(1, m):
        if first[j] < 0: first[j] = first[j - 1]
    return first, r1 - 1, edge, cost


def time_chapter(real, texts, voice, quiet, offset=0.0, spread=(0.88, 1.0, 1.12), base=160):
    """Verse timings for a chapter's recording [real] (16 kHz floats), whose reading is [texts]: a
    heading, then each verse. [quiet]: the recording's quiet stretches (in seconds from [offset],
    where [real] starts in the file). espeak reads at the narrator's pace, and a little slower and
    faster. Returns ([start, end] per verse in file seconds, metrics)."""
    A = mfcc(real)
    syn, starts, ssr = synth(texts, voice, base)
    pace = min(max(base * (len(syn) / ssr) / (len(real) / SR), 80 / spread[0]), 400)
    rates = [int(round(pace * k)) for k in spread]
    votes, raws, edges = [], [], 0
    for rate in rates:
        syn, starts, ssr = synth(texts, voice, rate)
        B = mfcc(syn, ssr)
        first, edge = match_diag(A, B)
        edges += edge
        raw = [offset + first[min(int(s / STEP), len(first) - 1)] * STEP for s in starts]
        raws.append(raw)
        votes.append([snap_near(t, quiet)[0] for t in raw])
    votes, raws = np.array(votes), np.array(raws)
    starts = np.median(votes, axis=0)
    raw = np.median(raws, axis=0)
    end_of_real = offset + len(real) / SR
    verses = []
    for k in range(1, len(texts)):
        s = float(starts[k])
        if k + 1 < len(texts):
            nxt = float(starts[k + 1])
            before = [a for a, b in quiet if b - 0.1 <= nxt + 0.001 and b >= nxt - 0.1]
            e = before[0] + 0.05 if before and before[0] + 0.05 > s else nxt
        else:
            e = end_of_real
        verses.append([round(s, 2), round(e, 2)])
    # How sure: the rough-and-fine match's own verse starts landing in pauses, the readings agreeing.
    inside = sum(1 for t in raw[1:] if any(a - 0.25 <= t <= b + 0.25 for a, b in quiet if a <= t + 1 and b >= t - 1))
    spread = votes.max(0) - votes.min(0)
    unsure = [k for k in range(1, len(texts)) if spread[k] > 0.3]
    lengths = np.array([len(re.sub(r'\s+', '', t)) for t in texts[1:]], float)
    durs = np.array([e - s for s, e in verses])
    corr = float(np.corrcoef(durs[:-1], lengths[:-1])[0, 1]) if len(durs) >= 6 else None
    metrics = {'on_pause': round(inside / max(1, len(texts) - 1), 3), 'unsure': unsure, 'edge': edges, 'rates': rates,
               'corr': None if corr is None or np.isnan(corr) else round(corr, 3),
               'heading': round(float(starts[0]), 2)}
    return verses, metrics


def time_group(real, chapters, voice, quiet, offset=0.0, spread=(0.88, 1.0, 1.12), base=160, begin_s=None,
               expected=None, heading_pauses=None, silence=None, interlude=None):
    """Verse timings for a recording [real] of one or more chapters read one after another, with no
    join between them ([chapters]: each chapter's texts, its heading first). Matched as one reading,
    then split at the headings. Returns, per chapter, (start, end, [[start, end] per verse], metrics)
    in file seconds. With [begin_s], the reading is found inside the recording (match_within): it
    starts somewhere in its first [begin_s] seconds and may end before it does, [expected] seconds
    long by a guess. [heading_pauses]: (before, after) seconds of quiet the reading keeps around each
    heading, as long as the narrator's, so that headings meet headings. [silence]: mfcc's, for a
    narrator whose pauses are silent. A chapter whose heading is None has none read (a narrator who
    doesn't say "Chapter two"): its 'heading' is where its first verse starts, and the reading keeps
    [interlude] seconds of quiet before it (or heading_pauses' first) for the music between chapters."""
    texts = [t for ch in chapters for t in ch if t is not None]
    keep = None
    if heading_pauses:
        keep = []
        for c, ch in enumerate(chapters):
            nxt = chapters[c + 1] if c + 1 < len(chapters) else None
            if ch[0] is not None: keep.append(heading_pauses[1])
            keep += [KEEP_GAP] * (len(ch) - 2)
            keep.append(KEEP_GAP if nxt is None else heading_pauses[0] if nxt[0] is not None or interlude is None else interlude)
    A = mfcc(real, silence=silence)
    syn, _, ssr = synth(texts, voice, base, keep)
    length = expected if expected else len(real) / SR
    pace = min(max(base * (len(syn) / ssr) / length, 80 / spread[0]), 400)
    rates = [int(round(pace * k)) for k in spread]
    votes, raws, edges, ends, costs = [], [], 0, [], []
    for rate in rates:
        syn, starts, ssr = synth(texts, voice, rate, keep)
        B = mfcc(syn, ssr, silence=silence)
        if begin_s is None:
            first, edge = match_diag(A, B)
        else:
            first, end, edge, cost = match_within(A, B, begin_s, length)
            ends.append(end * STEP); costs.append(cost)
        edges += edge
        raw = [offset + first[min(int(s / STEP), len(first) - 1)] * STEP for s in starts]
        raws.append(raw)
        votes.append([snap_near(t, quiet)[0] for t in raw])
    votes, raws = np.array(votes), np.array(raws)
    starts = np.median(votes, axis=0)
    raw = np.median(raws, axis=0)
    spread_ = votes.max(0) - votes.min(0)
    end_of_real = offset + (float(np.median(ends)) if ends else len(real) / SR)

    def end_before(k):
        """Where text k ends: where the pause before the next text begins (or the recording ends)."""
        if k + 1 >= len(texts): return end_of_real
        nxt = float(starts[k + 1])
        before = [a for a, b in quiet if b - 0.1 <= nxt + 0.001 and b >= nxt - 0.1]
        return before[0] + 0.05 if before and before[0] + 0.05 > starts[k] else nxt

    out, at = [], 0
    for c, ch in enumerate(chapters):
        read = ch[0] is not None                   # its heading is read
        h, n = at, len(ch) if read else len(ch) - 1  # where its heading (or first verse) is in texts, how many
        idx = range(h + 1, h + n) if read else range(h, h + n)
        v1 = idx[0]
        verses = [[round(float(starts[k]), 2), round(end_before(k), 2)] for k in idx]
        inside = sum(1 for k in idx if any(a - 0.25 <= raw[k] <= b + 0.25 for a, b in quiet if a <= raw[k] + 1 and b >= raw[k] - 1))
        lengths = np.array([len(re.sub(r'\s+', '', texts[k])) for k in idx], float)
        durs = np.array([e - s for s, e in verses])
        corr = float(np.corrcoef(durs[:-1], lengths[:-1])[0, 1]) if len(durs) >= 6 else None
        metrics = {'on_pause': round(inside / max(1, len(idx)), 3), 'unsure': [k - v1 + 1 for k in idx if spread_[k] > 0.3],
                   'edge': edges, 'rates': rates, 'group': len(chapters),
                   'corr': None if corr is None or np.isnan(corr) else round(corr, 3),
                   'heading': round(float(starts[h]), 2),
                   'cost': round(float(np.median(costs)), 3) if costs else None,
                   'votes': [[round(float(v), 2) for v in votes[:, k]] for k in idx]}
        start = offset if c == 0 and begin_s is None else round(float(starts[h]) - 0.15, 2)
        end = round(end_before(h + n - 1), 2) if c + 1 < len(chapters) else round(end_of_real, 2)
        out.append((start, end, verses, metrics))
        at += n
    return out
