"""The last step: each verse's start chosen among the narrator's pauses near it, by what the matching
found (held tightly where its runs agreed), how long the pause is (a verse usually follows a longer
one), and whether each verse then takes about as long as its text says."""
import re
import numpy as np


def refine(starts, unsure, lengths, quiet, end, sure_sd=0.35, unsure_sd=4.0, reach=8.0, pause_weight=2.0, head=None,
           votes=None, vote_weight=1.5):
    """[starts]: each verse's start (s) from the matching; [unsure]: indexes whose runs disagreed;
    [lengths]: each verse's letters; [quiet]: (start, end) quiet stretches in the same seconds;
    [end]: where the last verse ends; [head]: (where the chapter's spoken heading starts, how long it
    takes: heading_factor times its length as espeak says it), which keeps verse 1 from starting
    inside the heading; [votes]: each verse's start as each run placed it, so a start most of them
    agree on counts for more ([vote_weight] when all do). Returns the chosen starts."""
    n = len(starts)
    if n < 3 and head is None:
        return list(starts)
    starts = np.asarray(starts, float)
    L = np.asarray(lengths, float)
    durs = np.diff(np.append(starts, end))
    # The narrator's pace in this chapter, from the verses that look right.
    ok = [k for k in range(n) if k not in unsure and durs[k] > 0.3]
    pace = float(np.median(durs[ok] / np.maximum(L[ok], 1))) if len(ok) >= 3 else float(np.median(durs / np.maximum(L, 1)))
    mu = pace * L
    # Verses too short or long for their text count as unsure, and so do their neighbours' starts.
    doubt = set(unsure)
    for k in range(n):
        if durs[k] < 0.35 * mu[k] or durs[k] > 2.8 * mu[k] + 2:
            doubt.update({k, k + 1})
    if head is not None:
        h, gap = head
        if starts[0] - h < 0.75 * gap:
            doubt.add(0)
    onsets = np.array([b - 0.08 for a, b in quiet], float)
    plen = np.array([b - a for a, b in quiet], float)
    cands, scores = [], []
    for k in range(n):
        sd = unsure_sd if k in doubt else sure_sd
        w = reach if k in doubt else 1.2
        pick = np.where(np.abs(onsets - starts[k]) <= w)[0]
        c = [starts[k]] + [onsets[i] for i in pick]
        p = [0.0] + [plen[i] for i in pick]
        if k == 0 and head is not None:
            c.append(h + gap); p.append(0.0)
        if votes is not None:
            c += list(votes[k]); p += [0.0] * len(votes[k])
        c = np.array(c); p = np.array(p)
        cands.append(c)
        score = -(c - starts[k]) ** 2 / (2 * sd ** 2) + pause_weight * np.log1p(p)
        if votes is not None:
            agree = np.array([sum(1 for v in votes[k] if abs(v - x) <= 0.15) for x in c], float)
            score = score + vote_weight * agree / len(votes[k])
        if k == 0 and head is not None:
            # verse 1 comes no sooner after the heading's start than the heading takes (it can come
            # later: a psalm's title is read after its heading)
            d = c - h
            score = score - np.where(d < gap, (d - gap) ** 2 / (2 * (0.2 * gap + 0.6) ** 2), 0.0)
            score[d < min(1.0, 0.4 * gap)] = -1e9
        scores.append(score)
    # Best path: each start after the one before, verses as long as their text.
    best = [scores[0]]
    back = []
    for k in range(1, n):
        d = cands[k][:, None] - cands[k - 1][None, :]
        sd = 0.2 * mu[k - 1] + 0.6
        trans = -(d - mu[k - 1]) ** 2 / (2 * sd ** 2)
        trans[d < 0.4] = -1e9
        tot = best[-1][None, :] + trans
        j = np.argmax(tot, axis=1)
        best.append(scores[k] + tot[np.arange(len(j)), j])
        back.append(j)
    i = int(np.argmax(best[-1]))
    out = [0.0] * n
    for k in range(n - 1, -1, -1):
        out[k] = float(cands[k][i])
        if k > 0:
            i = int(back[k - 1][i])
    return out


def heading_factor(gaps, lengths, fallback=None):
    """How much longer than espeak a narrator takes over a book's chapter headings, with the pause
    after them: the median, over its chapters, of the matching's [gaps] (heading to verse 1) against
    the headings' [lengths] as espeak says them, so the few where the matching put verse 1 on a pause
    inside the heading don't count. With fewer than three chapters to go by, [fallback]."""
    ratios = [g / n for g, n in zip(gaps, lengths) if g >= 1.0 and n > 0]
    return float(np.median(ratios)) if len(ratios) >= 3 or fallback is None else fallback


def short_words(starts, quiet, word=0.45, ratio=1.3, more=0.25):
    """A verse start beside a short word that stands alone between two pauses ("So | Naomi returned",
    "of me. | But if ye"), on the shorter pause: moved to the longer one's end, which is where a narrator
    pauses between verses. Verse 1 stays. Returns the starts and the verses (1-based) moved."""
    out, moved = list(starts), []
    for k in range(1, len(starts)):
        s = starts[k]
        i = min(range(len(quiet)), key=lambda j: abs(quiet[j][1] - 0.08 - s), default=None)
        if i is None or abs(quiet[i][1] - 0.08 - s) > 0.05: continue
        a, b = quiet[i]
        best, longest = None, 0.0
        if i > 0:              # the word starts this verse
            pa, pb = quiet[i - 1]
            if a - pb <= word and pb - pa >= ratio * (b - a) and (pb - pa) - (b - a) >= more:
                best, longest = pb - 0.08, pb - pa
        if i + 1 < len(quiet):  # the word ends the verse before
            na, nb = quiet[i + 1]
            if na - b <= word and nb - na >= ratio * (b - a) and (nb - na) - (b - a) >= more and nb - na > longest:
                best = nb - 0.08
        if best is not None and best > out[k - 1] + 0.5 and (k + 1 == len(starts) or best < starts[k + 1] - 0.5):
            out[k] = round(best, 2)
            moved.append(k + 1)
    return out, moved


def letters(text):
    return len(re.sub(r'\s+', '', text))
