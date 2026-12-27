"""The second part of the Gothic pack: painters for everything that is not in gothic.py.
Pictures that come in many colours are painted once; pack.py gives them their tints."""
import numpy as np
from PIL import Image, ImageDraw
from gothic import *


# ---------------------------------------------------------------- tools
def cells(seed, n, warp=0., stretch=1., relax=2, wf=6):
    """Endless Voronoi cells: gap to the border, distance to the centre, number, offset from the centre (pixels)."""
    rng = np.random.default_rng(seed)
    k = np.array([1., stretch])
    pts = rng.random((n, 2)) * k
    if relax:
        g = (np.stack(np.meshgrid(np.arange(128), np.arange(128)), -1).reshape(-1, 2) + .5) / 128 * k
        for _ in range(relax):
            i = cKDTree(pts, boxsize=k).query(g)[1]
            d = (g - pts[i] + k / 2) % k - k / 2
            cnt = np.maximum(np.bincount(i, minlength=n), 1)
            pts = (pts + np.stack([np.bincount(i, d[:, j], n) / cnt for j in (0, 1)], -1)) % k * .9999999
    x, y = X, Y
    if warp:
        x, y = X + noise(seed + 1, wf, wf, 3) * warp, Y + noise(seed + 2, wf, wf, 3) * warp
    q = np.stack([(x / S) % 1, (y / S) % 1], -1).reshape(-1, 2) * k
    q = np.minimum(q, k * .9999999)
    d, i = cKDTree(pts, boxsize=k).query(q, k=2, workers=2)
    off = ((q - pts[i[:, 0]] + k / 2) % k - k / 2) * S
    f = lambda a: a.reshape(S, S).astype(np.float32)
    return f((d[:, 1] - d[:, 0]) * S), f(d[:, 0] * S), i[:, 0].reshape(S, S), f(off[:, 0]), f(off[:, 1])


def per(seed, idx, lo=-1., hi=1.): return np.random.default_rng(seed).uniform(lo, hi, idx.max() + 1).astype(np.float32)[idx]


def strokes(seed, n, length, width, angle, spread, taper=True, y0=None, y1=None, curl=.5, wrap_y=True):
    """Blades, straws, needles laid over each other: height 0..1, tone -1..1, cover 0/1."""
    rng = np.random.default_rng(seed)
    h, t = Image.new("F", (S, S), 0.), Image.new("F", (S, S), 0.)
    dh, dt = ImageDraw.Draw(h), ImageDraw.Draw(t)
    for i in range(n):
        z = .15 + .85 * i / n
        x, y = rng.uniform(0, S), rng.uniform(0 if y0 is None else y0, S if y1 is None else y1)
        a, l, c, tone = rng.normal(angle, spread), length * rng.uniform(.55, 1.3), rng.normal(0, curl), rng.uniform(-1, 1)
        pts, w = [(x, y)], width * rng.uniform(.7, 1.25)
        for s in range(5): x, y = x + np.cos(a) * l / 5, y + np.sin(a) * l / 5; a += c / 5; pts.append((x, y))
        xs, ys = [p[0] for p in pts], [p[1] for p in pts]
        for ox in (-S, 0, S):
            if max(xs) + ox < -w or min(xs) + ox > S + w: continue
            for oy in ((-S, 0, S) if wrap_y else (0,)):
                if max(ys) + oy < -w or min(ys) + oy > S + w: continue
                for s in range(5):
                    ww = w * (1 - .8 * (s / 5) ** 1.4) if taper else w
                    p, q = (pts[s][0] + ox, pts[s][1] + oy), (pts[s + 1][0] + ox, pts[s + 1][1] + oy)
                    zz = z - (.10 * s / 5 if taper else 0)
                    dh.line([p, q], fill=zz * .82, width=max(1, round(ww))); dt.line([p, q], fill=tone, width=max(1, round(ww)))
                    if ww > 3: dh.line([p, q], fill=zz, width=max(1, round(ww * .45)))
    h, t = np.asarray(h, np.float32), np.asarray(t, np.float32)
    return blur(h, .8), t, (h > 0).astype(np.float32)


def fine(m, seed, h=.25, c=.07, f=190):
    n = noise(seed, f, f, 2.0, 12)
    m.h += h * n; m.c = np.clip(m.c * (1 + c * n)[..., None], 0, 1)


def moss(m, seed, amount=1.):
    n = noise(seed, 5, 5, 2.4) + .5 * noise(seed + 1, 80, 80, 2)
    low = (blur(m.h, 22) - m.h) / (m.h.std() + 1e-3)
    k = ss(.35, 1.5, n * .8 + low * .55 + amount - 1)
    tuft = noise(seed + 2, 170, 170, 1.6, 20)
    m.c = mix(m.c, np.clip(mix(rgb(54, 66, 30), rgb(98, 106, 52), ss(-1, 1.6, tuft + n * .4)) * 1., 0, 1), k * .92)
    m.h += k * (1.1 + .55 * tuft); m.r = mix(m.r, .95, k)
    return m


def cracks(m, seed, f=4, w=.05, depth=5.):
    n = noise(seed, f, f, 2.7)
    k = (1 - ss(0, w, abs(n))) * ss(-.3, .8, noise(seed + 1, 3, 3, 4))
    m.h -= depth * k; m.c *= 1 - .75 * k[..., None]
    return m


def edges(m, w=12, depth=3., dark=.5):
    """Worn border of one stone or plate that fills the block."""
    e = np.minimum(np.minimum(X, S - X), np.minimum(Y, S - Y)) + noise(77, 22, 22, 2.6) * 1.4
    m.h -= depth * (1 - ss(1, w, e)); m.c *= 1 - dark * (1 - ss(0, w * .8, e))[..., None]
    m.c = np.clip(mix(m.c, m.c * 1.22, np.exp(-((e - w * 1.1) / 5) ** 2) * .6), 0, 1)
    return m


def glow(m, col, k):
    m.c = mix(m.c, np.clip(col, 0, 1), np.clip(k, 0, 1)); m.m = mix(m.m, 1., np.clip(k, 0, 1))


# ---------------------------------------------------------------- stones
def rock(m, seed=500, n=26, tilt=.055, tone=1.):
    """Quarry face: flat breaks at all angles, joints between them."""
    h, c, r = stone(seed, tone)
    gap, d, i, dx, dy = cells(seed + 10, n, 34, 1., 1)
    gap2, _, i2, ex, ey = cells(seed + 13, n * 5, 16, 1., 1, 12)
    f = per(seed + 1, i) * dx * tilt + per(seed + 2, i) * dy * tilt + per(seed + 3, i) * 2.2
    f2 = (per(seed + 4, i2) * ex + per(seed + 5, i2) * ey) * tilt * .8
    m.h = blur(f, 2.5) + blur(f2, 1.5) * .8 + 1.5 * h
    k = (1 - ss(0, 7, gap)) * ss(-.5, .7, noise(seed + 6, 4, 4, 3))
    m.h -= 2.6 * k
    c = c * (1 + .09 * per(seed + 7, i) + .05 * per(seed + 8, i2))[..., None]
    m.c = np.clip(c * (1 - .55 * k[..., None]), 0, 1); m.r = r
    return m


def speckled(m, seed, a, b, dark):
    """Granite, diorite, andesite: crystals of three colours."""
    rock(m, seed, 14, .035)
    g1, _, i, _, _ = cells(seed + 40, 2600, 8, 1., 1, 40)
    t = per(seed + 41, i, 0, 1)
    c = np.where((t < .42)[..., None], rgb(*a), np.where((t < .82)[..., None], rgb(*b), rgb(*dark)))
    c = c * (1 + .10 * per(seed + 42, i))[..., None] * (.72 + .28 * ss(0, 5, g1))[..., None]
    lum = m.c.mean(-1, keepdims=True); m.c = np.clip(blur3(c, .7) * (lum / lum.mean()) ** .8, 0, 1)
    m.h += .35 * per(seed + 43, i); m.r -= .12 * (t > .82)
    return m


def blur3(c, s): return np.stack([blur(c[..., i], s) for i in range(3)], -1)


def cobble(m, seed=520, n=17, mortar=(58, 56, 54), dome=9., stretch=1.2, warp=20, size=1.):
    h, c, r = stone(seed)
    gap, d, i, dx, dy = cells(seed + 10, n, warp, stretch, 3)
    g = gap / size + 4 * noise(seed + 11, 40, 40, 2.6)
    body = ss(7, 60, g) ** .62
    up = ss(5, 15, g)
    m.h = dome * body + up * (per(seed + 1, i) * 1.2 + (per(seed + 2, i) * dx + per(seed + 3, i) * dy) * .018) + 2.2 * h * up + .5 * noise(seed + 12, 120, 120, 2, 9) * (1 - up)
    tone = 1 + .17 * per(seed + 4, i)
    warm = mix(rgb(262, 255, 246), rgb(244, 252, 262), per(seed + 5, i, 0, 1))
    m.c = np.clip(mix(rgb(*mortar) * (1 + .13 * noise(seed + 13, 150, 150, 2, 9))[..., None], c * tone[..., None] * warm * (.62 + .46 * body)[..., None], up), 0, 1)
    m.r = mix(.95, r, up)
    return m


def bricks(m, seed, rows=4, cols=2, base=(126, 74, 56), grout=(92, 86, 78), wob=1., depth=6.):
    """Small bricks in running bond."""
    bh, bw = S / rows, S / cols
    row = np.floor(Y / bh); x = (X + row % 2 * bw / 2) % S; col = np.floor(x / bw)
    idx = (row * cols + col).astype(int)
    e = np.minimum(np.minimum(x % bw, bw - x % bw), np.minimum(Y % bh, bh - Y % bh)) + wob * (2.4 * noise(seed, 9, 9, 3) + 1.5 * noise(seed + 1, 50, 50, 2.5))
    up = ss(9, 20, e); n = noise(seed + 2, 150, 150, 2, 10); lump = noise(seed + 3, 26, 26, 3); chip = ss(1.2, 2.2, noise(seed + 4, 18, 18, 2.6))
    tilt = per(seed + 5, idx) * (x % bw - bw / 2) * .006 + per(seed + 6, idx) * (Y % bh - bh / 2) * .012
    m.h = depth * up + up * (tilt + .5 * lump + .28 * n - 1.6 * chip + .8 * per(seed + 7, idx)) + (1 - up) * .5 * n
    c = rgb(*base) * (1 + .22 * per(seed + 8, idx))[..., None] * mix(rgb(275, 245, 235), rgb(235, 255, 262), per(seed + 9, idx, 0, 1))
    c = c * (1 + .09 * n + .07 * lump)[..., None]
    burnt = ss(.4, 1.6, noise(seed + 10, 6, 9, 2.8) + .7 * per(seed + 11, idx))
    c = mix(c, c * .45, burnt * .6); c = mix(c, c * 1.35, chip * .5)
    m.c = np.clip(mix(rgb(*grout) * (1 + .15 * n)[..., None], c, up) * (1 - .45 * np.exp(-((e - 9) / 5) ** 2))[..., None], 0, 1)
    m.r = mix(.95, .82, up)
    return m


def big_bricks(m, seed=560):
    """Two courses of dressed blocks with a drafted margin."""
    ashlar(m, seed, [(0, 512, [0]), (512, S, [512])])
    x = (X + (Y >= 512) * 512) % S; y = Y % 512
    e = np.minimum(np.minimum(x, S - x), np.minimum(y, 512 - y)) + noise(seed + 60, 16, 16, 3) * 2
    inner = ss(50, 62, e)
    pick = noise(seed + 61, 70, 26, 2.6, 8)
    m.h += inner * (1.8 + .55 * pick) - 1.0 * np.exp(-((e - 48) / 5) ** 2)
    m.c = np.clip(m.c * (1 - .28 * np.exp(-((e - 47) / 6) ** 2) + .05 * inner * pick)[..., None], 0, 1)
    return m


def carved(m, seed=580):
    """A carved boss: quatrefoil window with a rose in it."""
    ashlar(m, seed, [(0, S, [0])], box(512, 512, 440, 440))
    sq = box(512, 512, 430, 430, 10); carve(m, sq, 15, 6, 2)
    q = foils(512, 512, 372, 4, np.pi / 4, .52); a = np.arctan2(Y - 512, X - 512); d = np.hypot(X - 512, Y - 512)
    spand = np.maximum(sq + 48, -(q - 26))
    for sx in (-1, 1):
        for sy in (-1, 1):
            t = foils(512 + sx * 318, 512 + sy * 318, 52, 3, np.arctan2(sy, sx)); m.h += moulding(t, 9, 5, 1); m.c *= 1 - .4 * ss(2, 14, -t)[..., None]
    m.h += np.where(q < 0, moulding(q, 18, 8, 2), 0); m.c *= 1 - .32 * ss(6, 40, -q)[..., None]
    top, tone = np.zeros((S, S), np.float32), np.ones((S, S), np.float32)
    for ring, (rr, pr, tall) in enumerate(((150, 88, 5.), (88, 66, 8.), (36, 40, 10.))):
        for i in range(5):
            t = i * 2 * np.pi / 5 + ring * np.pi / 5 - np.pi / 2; u = np.hypot(X - 512 - rr * np.cos(t), Y - 512 - rr * np.sin(t)) / pr
            p = np.where(u < 1, tall + 4 * np.sqrt(np.clip(1 - u * u, 0, 1)) - 3 * np.exp(-(u / .5) ** 2), 0); k = p > top; tone = np.where(k, 1.12 + .10 * ring - .40 * np.exp(-((u - 1) / .10) ** 2), tone); top = np.maximum(top, p)
    u = d / 34; p = np.where(u < 1, 15 + 4 * np.sqrt(np.clip(1 - u * u, 0, 1)), 0); top = np.maximum(top, p); m.h += top; m.c = np.clip(m.c * tone[..., None], 0, 1)
    return m


def pavement(m, seed=600, n=4):
    """Small worn setts."""
    b = S / n; ix, iy = np.floor(X / b).astype(int), np.floor(Y / b).astype(int); idx = iy * n + ix
    h, c, r = stone(seed)
    e = np.minimum(np.minimum(X % b, b - X % b), np.minimum(Y % b, b - Y % b)) + 2.2 * noise(seed + 1, 12, 12, 3) + 1.2 * noise(seed + 2, 60, 60, 2.5)
    up = ss(6, 13, e); dome = ss(6, 85, e) ** .7
    m.h = up * (3 + 4 * dome + .9 * per(seed + 3, idx) + (per(seed + 4, idx) * (X % b - b / 2) + per(seed + 5, idx) * (Y % b - b / 2)) * .012) + 1.6 * h * up
    m.c = np.clip(mix(rgb(50, 48, 46), c * (1 + .16 * per(seed + 6, idx))[..., None] * (.72 + .33 * dome)[..., None], up), 0, 1); m.r = mix(.95, r - .1 * dome, up)
    return m


def polished(m, seed=620):
    """One polished slab with a fillet cut along its border."""
    h, c, r = stone(seed)
    m.h = .25 * h + .2 * noise(seed + 9, 3, 3, 4); m.c = c * 1.06; m.r = .38 + .25 * (r - .8) + .05 * noise(seed + 8, 30, 30, 3)
    b = abs(box(512, 512, 432, 432, 4)); k = 1 - ss(4, 10, b)
    m.h -= 2.0 * k; m.c *= 1 - .5 * k[..., None]
    return edges(m, 13, 3.2, .55)


def strata(m, seed=640, courses=True):
    """Sandstone: layers of the old sea bed, two courses."""
    x, y = X, Y + noise(seed, 2, 3, 4) * 14 + noise(seed + 1, 8, 12, 3) * 3
    l = at(noise(seed + 2, 1, 16, 3.0, 2), x * .2, y) + .30 * at(noise(seed + 3, 2, 60, 2.4, 10), x * .3, y)
    g = noise(seed + 4, 230, 230, 1.6, 40); hollow = ss(1.1, 2.1, noise(seed + 5, 16, 30, 2.8))
    m.h = 1.2 * l + .4 * g - 2.2 * hollow * ss(.2, 1, noise(seed + 9, 5, 5, 3))
    m.c = np.clip(mix(rgb(186, 160, 112), rgb(214, 192, 146), ss(-1.3, 1.3, l)) * (1 + .055 * g)[..., None] * (1 - .16 * hollow)[..., None], 0, 1); m.r[:] = .92
    if courses:
        x2 = (X + (Y >= 512) * 512) % S; y2 = Y % 512
        e = np.minimum(np.minimum(x2, S - x2), np.minimum(y2, 512 - y2)) + 2 * noise(seed + 6, 14, 14, 3)
        k = 1 - ss(2, 14, e); m.h -= 6 * k; m.c *= 1 - .55 * (1 - ss(1, 10, e))[..., None]
    return m


def niche(m, seed=660):
    """Carved sandstone: three saints' niches without saints."""
    strata(m, seed, False); m.h *= .4
    lights = np.minimum.reduce([lancet(x, 420, 846, 116, 1.8) for x in (190, 512, 834)])
    m.h += moulding(lights, 14, 11, 3); m.c *= 1 - .45 * ss(5, 45, -lights)[..., None]
    for x in (190, 512, 834):
        t = np.maximum(lancet(x, 520, 800, 46, 1.8), -999); m.h += np.where(t < 0, 5 * ss(0, 30, -t), 0); m.c = np.clip(m.c * (1 + .35 * ss(0, 24, -t))[..., None], 0, 1)
    for x in (351, 673): q = foils(x, 180, 56, 3, -np.pi / 2); m.h += moulding(q, 9, 5, 1); m.c *= 1 - .4 * ss(2, 14, -q)[..., None]
    for y in (64, 906, 960): k = np.exp(-((Y - y) / 6) ** 2); m.h -= 2.4 * k; m.c *= 1 - .45 * k[..., None]
    return edges(m, 12, 3.5)


def flutes(m, seed=680, n=6):
    """A clustered pier: shafts side by side."""
    h, c, r = stone(seed)
    u = (X / S * n) % 1 - .5; idx = np.floor(X / S * n).astype(int); big = idx % 2 == 0
    shaft = np.sqrt(np.clip(1 - (u / np.where(big, .46, .34)) ** 2, 0, 1))
    m.h = shaft * np.where(big, 11, 7) + .5 * h; m.c = np.clip(c * 1.1 * (.50 + .58 * shaft ** .7)[..., None], 0, 1); m.r = r - .25
    return m


def flutes_top(m, seed=690):
    h, c, r = stone(seed); d, a = np.hypot(X - 512, Y - 512), np.arctan2(Y - 512, X - 512)
    m.h = .5 * h; m.c = c * 1.08; m.r = r - .3
    lobe = 392 + 46 * abs(np.cos(a * 6)); e = d - lobe; k = 1 - ss(5, 14, abs(e)); m.h -= 5 * ss(0, 14, e) + 1.6 * k
    m.c *= 1 - .45 * (k + .6 * ss(0, 30, e))[..., None].clip(0, 1)
    for rr in (120, 300): k = 1 - ss(4, 10, abs(d - rr)); m.h -= 2 * k; m.c *= 1 - .45 * k[..., None]
    return edges(m, 10, 2)


def porous(m, seed=700, n=210, tone=(206, 204, 150), deep=7., glassy=0.):
    """End stone, sponge: round hollows of all sizes."""
    m.h = .9 * noise(seed, 14, 14, 3); m.c = np.ones((S, S, 3), np.float32) * rgb(*tone); m.r[:] = .92
    for j, (k, rad) in enumerate(((n // 6, 62), (n // 2, 34), (n * 2, 15))):
        gap, d, i, dx, dy = cells(seed + 10 * j + 3, k, 6, 1., 1)
        q = d / (rad * per(seed + j, i, .45, 1.15)); pit = np.clip(1 - q * q, 0, 1); lip = np.exp(-((q - 1.08) / .16) ** 2)
        m.h += (rad / 62) ** .7 * (-deep * pit ** .6 + 1.3 * lip); m.c *= (1 - .42 * pit ** .7 + .07 * lip)[..., None]
    fine(m, seed + 60, .3, .06); m.c *= (1 + .05 * noise(seed + 61, 5, 5, 3))[..., None]; m.c = np.clip(m.c, 0, 1)
    return m


def glassrock(m, seed=720, base=(30, 24, 42), n=30):
    """Obsidian, coal: shell shaped breaks, glossy."""
    gap, d, i, dx, dy = cells(seed, n, 40, 1., 1); g2, d2, i2, ex, ey = cells(seed + 5, n * 6, 14, 1., 1, 14)
    m.h = blur((per(seed + 1, i) * dx + per(seed + 2, i) * dy) * .07 + per(seed + 3, i) * 3, 2) + blur((per(seed + 4, i2) * ex + per(seed + 6, i2) * ey) * .06, 1.2)
    m.h += .35 * np.sin(d / 7.5 + per(seed + 7, i) * 3) * ss(0, 40, gap)
    k = 1 - ss(0, 6, gap); m.h -= 1.4 * k
    m.c = np.clip(rgb(*base) * (1 + .30 * per(seed + 8, i) + .22 * per(seed + 9, i2))[..., None] * (1 + .5 * np.exp(-((gap - 6) / 5) ** 2))[..., None], 0, 1)
    m.r = .20 + .10 * per(seed + 10, i2, 0, 1) + .25 * k
    return m


def grit(m, seed=740, n=230, sizes=(1., 1.)):
    """Gravel."""
    cobble(m, seed, n, (52, 47, 43), 9., 1., 4, .42); h, d, i, _, _ = cells(seed + 10, n, 4, 1., 3)
    t = per(seed + 50, i, 0, 1)
    c = np.where((t < .35)[..., None], rgb(118, 108, 100), np.where((t < .7)[..., None], rgb(136, 131, 128), np.where((t < .88)[..., None], rgb(98, 82, 72), rgb(164, 156, 146))))
    lum = m.c.mean(-1, keepdims=True); m.c = np.clip(c * (lum / .40) ** .9, 0, 1)
    return m


def soil(m, seed=760, pebbles=28, tone=(98, 68, 46), clod=1.):
    a, b, f = noise(seed, 9, 9, 2.8), noise(seed + 1, 34, 34, 2.8), noise(seed + 2, 170, 170, 1.9, 14)
    gap, d, i, dx, dy = cells(seed + 3, 150, 22, 1., 1, 14)
    lump = ss(0, 34, gap + 6 * b) ** .7
    m.h = clod * (4.2 * lump + 1.2 * per(seed + 4, i) * lump) + 1.2 * a + .9 * b + .55 * f
    c = mix(rgb(*tone) * .52, rgb(*tone) * 1.12, np.clip(lump * .8 + .12 * b, 0, 1)) * (1 + .13 * f + .08 * per(seed + 5, i) + .05 * a)[..., None]
    m.c = np.clip(c, 0, 1); m.r[:] = .95
    if pebbles:
        g, d, i, dx, dy = cells(seed + 20, pebbles, 12, 1., 2)
        q = np.hypot(dx * per(seed + 21, i, .75, 1.25), dy * per(seed + 22, i, .8, 1.35)) / per(seed + 23, i, 18, 46) + .06 * noise(seed + 24, 30, 30, 3)
        k = 1 - ss(.93, 1.0, q); m.h = mix(m.h - 1.6 * np.exp(-(np.maximum(q - 1, 0) / .25) ** 2), 4.2 + 4 * np.sqrt(np.clip(1 - q * q, 0, 1)) + .3 * f, k)
        m.c = mix(m.c * (1 - .4 * np.exp(-(np.maximum(q - 1, 0) / .2) ** 2))[..., None], rgb(126, 118, 108) * (1 + .18 * per(seed + 25, i) + .08 * f)[..., None] * (.70 + .35 * np.sqrt(np.clip(1 - q * q, 0, 1)))[..., None], k); m.r = mix(m.r, .8, k)
    hh, t, k = strokes(seed + 40, 60, 170, 5, 0, 3, True, curl=1.8)                # fine roots
    m.h = mix(m.h, m.h + 1.6, k); m.c = np.clip(mix(m.c, rgb(128, 102, 74) * (1 + .15 * t)[..., None], k * .75), 0, 1)
    return m


def grass(m, seed=780):
    soil(m, seed, 0, (60, 52, 34)); m.h *= .35
    h, t, k = strokes(seed + 1, 7600, 88, 8.5, -np.pi / 2, 1.0, curl=1.1)
    m.h = mix(m.h - 3, 2 + 10 * h, k); g = .20 + .46 * h + .08 * t + .04 * noise(seed + 2, 5, 5, 3)
    m.c = np.clip(mix(m.c * .5, np.stack([g, g * 1.0, g * .92], -1), k), 0, 1); m.r[:] = .82; m.m = .3 * np.ones((S, S), np.float32)
    return m


def fringe(m, seed=800, long=205):
    """Side of a block with something growing over its edge; the growth is the tinted part."""
    soil(m, 760)
    cover = np.zeros((S, S), np.float32); hh = cover.copy(); tt = cover.copy()
    for j, (n, y1, l) in enumerate(((620, 40, long * .8), (520, 90, long * .55), (900, 40, long * .36))):
        h, t, k = strokes(seed + j, n, l, 11, np.pi / 2, .16, True, -60, y1, .35, False)
        hh = mix(hh, .2 * j + .6 * h, k); tt = mix(tt, t, k); cover = np.maximum(cover, k)
    cover = np.maximum(cover, ss(52, 38, Y)); hh = np.where((cover > 0) & (hh == 0), .5, hh)
    m.c *= 1 - .5 * (ss(0, 1, blur(cover, 16) * 1.6) * (1 - cover))[..., None]
    m.h = mix(m.h, 8 + 6 * hh, cover); g = .20 + .44 * hh + .09 * tt
    m.c = np.clip(mix(m.c, np.stack([g, g, g * .92], -1), cover), 0, 1); m.r = mix(m.r, .82, cover); m.m = cover * .3
    return m


def litter(m, seed=820):
    """Podzol: needles, twigs and rotten leaves."""
    soil(m, seed, 8, (74, 50, 32)); h, t, k = strokes(seed + 1, 3800, 95, 5.5, 0, 3, False, curl=.3)
    w = noise(seed + 2, 6, 6, 3)
    m.h = mix(m.h * .6, 3 + 8 * h, k); m.c = np.clip(mix(m.c * .7, mix(rgb(84, 54, 28), rgb(138, 92, 46), np.clip(.4 + .35 * t + .15 * w, 0, 1)) * (.5 + .6 * h)[..., None], k), 0, 1)
    return m


def threads(m, seed=840):
    """Mycelium."""
    soil(m, seed, 0, (92, 78, 84)); h, t, k = strokes(seed + 1, 2600, 60, 4, 0, 3, True, curl=2.4)
    m.h = mix(m.h * .7, 2.5 + 6 * h, k); m.c = np.clip(mix(m.c * .8, rgb(142, 124, 142) * (.55 + .5 * h + .14 * t)[..., None], k), 0, 1)
    g, d, i, _, _ = cells(seed + 5, 70, 4); q = d / per(seed + 6, i, 7, 20); cap = np.clip(1 - q * q, 0, 1) ** .5
    m.h += 6 * cap; m.c = np.clip(mix(m.c, rgb(176, 160, 170) * (.6 + .45 * cap)[..., None], (q < 1).astype(np.float32)), 0, 1)
    return m


def path(m, seed=860):
    soil(m, seed, 40, (128, 100, 64), .45); m.h = np.minimum(m.h, np.percentile(m.h, 62)) + .2 * m.h
    return m


def furrows(m, seed=870):
    soil(m, seed, 10, (92, 62, 42)); u = (Y / S * 4 + .012 * noise(seed + 1, 5, 5, 3)) % 1; r = .5 - .5 * np.cos(u * 2 * np.pi)
    m.h = m.h * .55 + 13 * r; m.c = np.clip(m.c * (.50 + .62 * r)[..., None], 0, 1)
    return m


def dunes(m, seed=880):
    w = noise(seed, 3, 4, 3.4); u = Y / S * 13 + 1.5 * w + .10 * noise(seed + 1, 12, 12, 3)
    f = u - np.floor(u); r = np.where(f < .7, ss(0, .7, f), 1 - ss(.7, 1, f)); g = noise(seed + 2, 330, 330, 1.2, 70)
    r = r * ss(-1.6, .6, noise(seed + 3, 4, 4, 3))
    m.h = 3.6 * r + .9 * w + .42 * g; m.r[:] = .93
    m.c = np.clip(mix(rgb(188, 170, 124), rgb(216, 200, 156), r) * (1 + .075 * g + .03 * w)[..., None], 0, 1)
    sp = ss(2.1, 2.6, noise(seed + 4, 240, 240, 1.6, 50)); m.c = mix(m.c, rgb(110, 92, 66), sp * .6)
    return m


def loam(m, seed=900):
    """Clay, dried and cracked."""
    gap, d, i, dx, dy = cells(seed, 22, 15, 1., 1, 9); up = ss(2, 13, gap + 2 * noise(seed + 3, 50, 50, 2.6))
    m.h = 5 * up + up * (per(seed + 4, i) + (dx * dx + dy * dy) * 5e-5) + .5 * noise(seed + 5, 20, 20, 3) + .14 * noise(seed + 6, 200, 200, 2, 20)
    m.c = np.clip(mix(rgb(88, 92, 102), rgb(154, 160, 172), up) * (1 + .05 * per(seed + 7, i) + .04 * noise(seed + 8, 30, 30, 2.6))[..., None], 0, 1); m.r = .80 * np.ones((S, S), np.float32)
    return m


def souls(m, seed=920):
    """Soul sand: faces that sink and rise."""
    dunes(m, seed); m.h *= .55; m.c = np.clip(m.c * rgb(122, 104, 100) * .95, 0, 1); rng = np.random.default_rng(seed)
    for (x, y, s, a) in ((250, 270, 1.15, .15), (745, 235, .95, -.25), (500, 690, 1.35, .05), (880, 700, .8, .35), (130, 760, .85, -.2)):
        dx, dy = (X - x + 512) % S - 512, (Y - y + 512) % S - 512
        u, v = (dx * np.cos(a) + dy * np.sin(a)) / s, (dy * np.cos(a) - dx * np.sin(a)) / s
        u = u + 3 * noise(seed + 9, 12, 12, 3); face = np.hypot(u / 118, v / 150); k = ss(1.0, .55, face)
        m.h += 6 * k
        for ex in (-46, 46): e = np.hypot((u - ex) / 27, (v + 30) / (33)); p = ss(1.15, .3, e); m.h -= 11 * p; m.c *= 1 - .72 * p[..., None]
        p = ss(1.15, .2, np.hypot(u / 30, (v - 72) / 52)); m.h -= 11 * p; m.c *= 1 - .75 * p[..., None]
        p = ss(1.1, .3, np.hypot(u / 11, (v - 5) / 15)); m.h -= 3 * p; m.c *= 1 - .4 * p[..., None]
    return m


def flesh(m, seed=940):
    """Netherrack: scabbed, veined, wet in the cracks."""
    a, b = noise(seed, 13, 13, 2.8), noise(seed + 1, 60, 60, 2.4, 6); gap, d, i, _, _ = cells(seed + 2, 80, 17, 1., 1, 10); up = ss(0, 44, gap + 4 * b) ** .6
    m.h = 6.5 * up + 1.1 * a * up + .8 * b + 1.2 * per(seed + 3, i) * up
    c = mix(rgb(48, 14, 14), rgb(122, 50, 46), up) * (1 + .12 * b + .10 * per(seed + 4, i))[..., None]
    pale = ss(.6, 1.9, a + .5 * b); m.c = np.clip(mix(c, rgb(150, 92, 82), pale * .4), 0, 1); m.r = .62 + .28 * up
    return m


def warts(m, seed=950):
    m.c[:] = 1
    gap, d, i, dx, dy = cells(seed, 95, 10, 1., 2); r = per(seed + 1, i, 42, 64); q = d / r; k = np.sqrt(np.clip(1 - q * q, 0, 1))
    n = noise(seed + 2, 90, 90, 2, 8); m.h = 11 * k + .4 * n
    m.c = np.clip(mix(rgb(44, 6, 8), rgb(142, 22, 22) * (1 + .18 * per(seed + 3, i) + .08 * n)[..., None], k ** .7), 0, 1); m.r = .5 * np.ones((S, S), np.float32)
    p = np.exp(-(np.hypot(dx + 9, dy + 9) / 9) ** 2); m.c = np.clip(mix(m.c, rgb(208, 112, 86), p * .6), 0, 1)
    return m


def drift(m, seed=960):
    a, b, g = noise(seed, 4, 4, 3.4), noise(seed + 1, 22, 22, 3), noise(seed + 2, 330, 330, 1.2, 90)
    m.h = 2.6 * a + .8 * b + .35 * g; m.r = .70 * np.ones((S, S), np.float32)
    m.c = np.clip(rgb(224, 232, 242) * (1 + .03 * a + .02 * b + .025 * g)[..., None], 0, 1)
    return m


def frozen(m, seed=970):
    glassrock(m, seed, (134, 168, 214), 14); m.h *= .5
    for j in range(3):
        n = noise(seed + 30 + j, 3 + 2 * j, 3 + 2 * j, 2.5); k = np.exp(-(n / .035) ** 2) * ss(-.4, .8, noise(seed + 40 + j, 3, 3, 4)); m.h -= 1.4 * k; m.c = np.clip(mix(m.c, rgb(218, 232, 246), k * .75), 0, 1)
    m.r = .14 + .1 * ss(-1, 1, noise(seed + 50, 12, 12, 3))
    return m


# ---------------------------------------------------------------- ores: the mineral is the tinted part
def ore(m, seed, kind, host="stone"):
    if host == "stone": rock(m, 500)
    elif host == "nether": flesh(m, 940)
    else: porous(m, 700)
    m.h *= 5 / m.h.std() * .45
    rng = np.random.default_rng(seed); spots = [(190, 205, 1.), (640, 150, 1.15), (865, 395, .8), (395, 480, 1.2), (720, 660, 1.1), (160, 745, .95), (455, 880, .85), (930, 885, .7)]
    d = np.full((S, S), 9., np.float32)
    for x, y, s in spots:
        dx, dy = (X - x - rng.uniform(-35, 35) + 512) % S - 512, (Y - y - rng.uniform(-35, 35) + 512) % S - 512; a = rng.uniform(-.5, .5)
        u, v = dx * np.cos(a) + dy * np.sin(a), dy * np.cos(a) - dx * np.sin(a); d = np.minimum(d, np.hypot(u / (138 * s), v / (92 * s)))
    d = d + .16 * noise(seed + 1, 11, 11, 3)
    if kind == "metal":       # rounded nuggets in a rusty bed
        gap, r, i, dx, dy = cells(seed + 2, 330, 10, 1., 2); inside = per(seed + 3, i, .72, 1.1) > at(d, X - dx, Y - dy)
        k = inside * ss(2, 6, gap); dome = ss(0, 30, gap) ** .55
        top = 5.5 + 7 * dome + .35 * noise(seed + 4, 90, 90, 2.3, 8); tone = .60 * (1 + .14 * per(seed + 5, i)) * (.62 + .45 * dome); rough, metal = .34, .5
    elif kind == "gem":       # cut faces growing out of the rock
        gap, r, i, dx, dy = cells(seed + 2, 190, 4, 1., 1); inside = per(seed + 3, i, .70, 1.05) > at(d, X - dx, Y - dy)
        a = np.arctan2(dy, dx); side = np.floor((a + per(seed + 6, i) * 3) / (np.pi / 3)); size = per(seed + 7, i, .8, 1.3)
        k = inside * ss(1, 4, gap); tip = np.clip(gap / 34, 0, 1)
        shade = np.sin(side * 2.4 + per(seed + 8, i) * 5)
        top = 6 + 12 * tip * size; tone = .52 + .16 * shade + .22 * ss(.75, 1, tip) + .20 * np.exp(-((gap - 4) / 3) ** 2); rough, metal = .14, .3
    else:                     # dust: grains and thin veins
        gap, r, i, dx, dy = cells(seed + 2, 900, 8, 1., 1, 12); inside = per(seed + 3, i, .35, 1.25) > at(d, X - dx, Y - dy)
        k = inside * ss(1, 4, gap); dome = ss(0, 15, gap) ** .6; top = 5 + 5 * dome; tone = .58 * (1 + .25 * per(seed + 5, i)) * (.6 + .5 * dome); rough, metal = .42, .3
    k = blur(k.astype(np.float32), .7); bed = blur(k, 9) * (1 - k)
    m.h -= 5 * bed; m.c *= 1 - .62 * np.clip(bed * 1.7, 0, 1)[..., None]
    m.h = mix(m.h, top, k); m.c = np.clip(mix(m.c, np.stack([tone] * 3, -1), k), 0, 1); m.r = mix(m.r, rough, k); m.m = k * metal
    return m


# ---------------------------------------------------------------- metal
def hammered(seed, bright=.60):
    h, c, r, k = iron(seed); g = c.mean(-1); g = g / g.mean()
    rust = ss(.9, 2.2, noise(seed + 2, 14, 14, 2.2))
    return h, np.clip(np.stack([bright * g ** .6 * (1 - .35 * rust)] * 3, -1), 0, 1), np.clip(r * .8, .2, .9), .5 * (1 - .5 * rust)


def ingots(m, seed=1000):
    """Block of metal: a frame with nails around a plate with an embossed quatrefoil."""
    m.h, m.c, m.r, m.m = hammered(seed); m.h = m.h * 2
    fr = box(512, 512, 408, 408, 6); m.h += moulding(fr, 14, 5.5, 2); k = np.exp(-((fr + 4) / 7) ** 2); m.c *= 1 - .45 * k[..., None]
    m.c *= 1 - .22 * ss(0, 30, -fr)[..., None]
    q = foils(512, 512, 286, 4, 0, .52); ring = abs(q) - 17; m.h += 4.5 * ss(1, -15, ring); m.c *= (1 + .30 * ss(2, -10, ring) - .38 * np.exp(-((ring - 5) / 6) ** 2))[..., None]
    dia = (abs(X - 512) + abs(Y - 512)) * .707 - 108; m.h += np.where(dia < 0, 6 * np.clip(-dia / 108, 0, 1) ** .8 + 1.5, 0); m.c *= (1 + .22 * (dia < 0) - .45 * np.exp(-((dia - 4) / 6) ** 2))[..., None]
    for sx in (-1, 1):
        for sy in (-1, 1): t = segment(512 + sx * 215, 512 + sy * 215, 512 + sx * 385, 512 + sy * 385, 13); m.h += 3.5 * ss(1, -11, t); m.c *= (1 + .2 * ss(1, -9, t) - .3 * np.exp(-((t - 5) / 5) ** 2))[..., None]
    for t in (52, 282, 512, 742, 972):
        for (x, y) in ((t, 52), (t, 972), (52, t), (972, t)):
            d = np.hypot(X - x, Y - y) / 25; b = np.sqrt(np.clip(1 - d * d, 0, 1)); m.h = np.maximum(m.h, np.where(d < 1, 1 + 6 * b, -99)); m.c *= (1 + .18 * b - .40 * np.exp(-((d - 1.12) / .13) ** 2))[..., None]
    m.c = np.clip(m.c, 0, 1)
    return edges(m, 10, 3, .5)


def plate(m, seed=1020):
    """Boiler plate for machines: lap seams and rivets, nothing else."""
    m.h, m.c, m.r, m.m = hammered(seed, .56); m.h *= 2.2
    fr = box(512, 512, 420, 420, 34); m.h -= 4.5 * ss(0, 11, -fr); m.c *= (1 - .42 * np.exp(-((fr + 3) / 8) ** 2) - .06 * ss(0, 20, -fr))[..., None]
    for t in np.linspace(48, 976, 9):
        for (x, y) in ((t, 48), (t, 976), (48, t), (976, t)):
            d = np.hypot(X - x, Y - y) / 17; b = np.sqrt(np.clip(1 - d * d, 0, 1)); m.h = np.maximum(m.h, np.where(d < 1, 1 + 4.6 * b, -99)); m.c *= (1 + .16 * b - .36 * np.exp(-((d - 1.15) / .16) ** 2))[..., None]
    st = ss(.3, 1.8, at(noise(seed + 5, 30, 1.5, 3), X, Y)) * ss(-.6, 1.2, noise(seed + 6, 5, 3, 3)); m.c = np.clip(m.c * (1 - .30 * st)[..., None], 0, 1); m.r = np.clip(m.r + .25 * st, 0, 1)
    return edges(m, 9, 3, .5)


def jewels(m, seed=1040):
    """Block of gems: cut stones set in an iron net."""
    n = 2; b = S / n; x, y = X % b - b / 2, Y % b - b / 2; idx = (np.floor(X / b) + n * np.floor(Y / b)).astype(int)
    a, c = abs(x), abs(y); d = np.maximum(np.maximum(a, c), (a + c) * .74)                # octagon
    R = 214; t = d / R; tableau = .52
    slope = np.clip((1 - t) / (1 - tableau), 0, 1); m.h = 13 * slope ** .85
    face = np.floor((np.arctan2(y, x) + np.pi / 8) / (np.pi / 4)); star = np.where(t > (tableau + 1) / 2, .5, 0.)
    tone = .56 + .15 * np.sin(face * 1.9 + idx * 1.3 + star * 5) + .05 * noise(seed, 5, 5, 3); tone = np.where(t < tableau, .66 + .10 * np.sin((x + y) / 60 + idx), tone)
    for e in (tableau, (tableau + 1) / 2): tone = tone + .26 * np.exp(-((t - e) / .013) ** 2)
    rad = abs(((np.arctan2(y, x) + np.pi / 8) / (np.pi / 4)) % 1); tone = tone + .16 * np.exp(-(np.minimum(rad, 1 - rad) * d / 5) ** 2) * (t > tableau)
    incl = np.exp(-(noise(seed + 1, 5, 5, 2.6) / .05) ** 2) * .10; m.c = np.clip(np.stack([tone + incl] * 3, -1), 0, 1); m.r[:] = .10; m.m[:] = .3
    ih, ic, ir, im = iron(seed + 5); net = ss(R + 1, R + 5, d); m.h = mix(m.h, 5.5 * ss(R, R + 22, d) + ih * 2, net); k = net
    m.c = mix(m.c, ic * (.7 + .5 * ss(R, R + 20, d))[..., None], k); m.r = mix(m.r, ir, k); m.m = mix(m.m, 0., k)
    for x0 in (0, 512, 1024):
        for y0 in (0, 512, 1024): q = np.hypot(X - x0, Y - y0) / 40; z = np.sqrt(np.clip(1 - q * q, 0, 1)); m.h = np.where(q < 1, 6 + 6 * z, m.h); m.c = np.clip(m.c * (1 + .35 * z)[..., None], 0, 1)
    return m


# ---------------------------------------------------------------- wood and cloth
def birch(m, seed=1100):
    a, b = noise(seed, 5, 14, 3), noise(seed + 1, 30, 120, 2.2, 8); m.h = 3 + .5 * a + .35 * b
    c = mix(rgb(196, 188, 174), rgb(226, 220, 208), ss(-1.2, 1.2, a)) * (1 + .035 * b)[..., None]
    rng = np.random.default_rng(seed); k = np.zeros((S, S), np.float32)
    for i in range(58):
        x, y, w, h = rng.uniform(0, S), rng.uniform(0, S), rng.uniform(26, 150), rng.uniform(3, 9)
        dx, dy = (X - x + 512) % S - 512, (Y - y + 512) % S - 512; k = np.maximum(k, ss(1.1, .6, np.hypot(dx / w, (dy + .0009 * dx * dx) / h)))
    for x, y, s in ((300, 260, 1.), (760, 700, 1.2)):                       # scars of branches
        dx, dy = X - x + 8 * a, Y - y; q = np.hypot(dx / 62, dy / 40) / s; k = np.maximum(k, ss(1.1, .75, q)); br = np.exp(-((dy + .55 * abs(dx) * -1 + 62 * s) / 12) ** 2) * (abs(dx) < 120 * s); k = np.maximum(k, br * .9)
    peel = ss(1.0, 1.5, noise(seed + 5, 3, 9, 3)); c = mix(c, rgb(190, 150, 116) * (1 + .05 * b)[..., None], peel * .7); m.h -= 1.6 * peel
    m.h -= 4 * k; m.c = np.clip(mix(c, rgb(42, 36, 32) * (1 + .2 * b)[..., None], k * .92), 0, 1); m.r = .78 + .14 * k
    return m


def shingle(m, seed=1120):
    """Bark of spruce, jungle and dark oak: long plates between deep furrows."""
    wx = noise(seed, 3, 4, 3) * 16; gap, d, i, dx, dy = cells(seed + 1, 46, 0, .16, 1)
    x = (X + wx) / S * 7; f = abs((x + .16 * noise(seed + 3, 3, 3, 3)) % 1 - .5) * 2; r = ss(.0, .75, 1 - f)
    fibre, sc = noise(seed + 4, 110, 8, 2.8, 6), noise(seed + 5, 12, 30, 2.8); cut = (1 - ss(0, .12, abs(noise(seed + 6, 5, 20, 3)))) * r
    m.h = 12 * r ** .7 + 1.1 * fibre + 1.0 * sc * r - 3 * cut
    m.c = np.clip(mix(rgb(34, 24, 17), rgb(98, 74, 52), r) * (1 + .13 * fibre + .09 * sc)[..., None] * (1 - .5 * cut)[..., None], 0, 1); m.r = .92 * np.ones((S, S), np.float32)
    return m


def weave(m, seed=1140, n=26):
    """Heavy cloth."""
    u, v = X / S * n + .10 * noise(seed, 6, 6, 3), Y / S * n + .10 * noise(seed + 1, 6, 6, 3)
    a, b = abs(np.sin(u * np.pi)), abs(np.sin(v * np.pi)); over = (np.floor(u) + np.floor(v)) % 2 == 0
    h = np.where(over, b ** .5 * (.45 + .55 * a), a ** .5 * (.45 + .55 * b))
    f = noise(seed + 2, 260, 60, 1.6, 30) * over + noise(seed + 3, 60, 260, 1.6, 30) * ~over; fold = noise(seed + 4, 3, 3, 4)
    m.h = 5 * h + .5 * f + 1.6 * fold; g = .34 + .40 * h + .03 * f + .02 * fold; m.c = np.clip(np.stack([g] * 3, -1), 0, 1); m.r[:] = .97
    return m


def plaster(m, seed=1160):
    a, b, g = noise(seed, 5, 5, 3), at(noise(seed + 1, 3, 44, 2.6, 6), X * .9 + Y * .35, Y * .9 - X * .35), noise(seed + 2, 260, 260, 1.5, 40)
    m.h = .8 * a + .5 * b + .22 * g; k = .55 * (1 + .04 * a + .03 * b + .03 * g); m.c = np.clip(np.stack([k] * 3, -1), 0, 1); m.r[:] = .78
    cracks(m, seed + 5, 2, .018, 1.6)
    return m


def tiles(m, seed=1180):
    """Encaustic floor tiles, two by two, with a pressed quarter circle each: together they make a ring."""
    x, y = X % 512, Y % 512; ix, iy = np.floor(X / 512), np.floor(Y / 512); idx = (ix + 2 * iy).astype(int)
    e = np.minimum(np.minimum(x, 512 - x), np.minimum(y, 512 - y)) + noise(seed, 16, 16, 3) * 1.4; up = ss(6, 17, e)
    d = np.hypot(X - 512, Y - 512); pat = np.minimum(abs(d - 330) - 26, foils(512, 512, 200, 4, np.pi / 4, .5))
    for cx in (0, 1024):
        for cy in (0, 1024): pat = np.minimum(pat, foils(cx, cy, 150, 4, 0, .52))
    n = noise(seed + 1, 160, 160, 2, 12); m.h = 5 * up - 1.7 * ss(0, 7, -pat) * up + .22 * n + .6 * noise(seed + 2, 4, 4, 3) + .7 * per(seed + 3, idx) * up
    g = .50 * (1 + .10 * per(seed + 4, idx) + .05 * n + .04 * noise(seed + 5, 9, 9, 2.8)) * (1 - .30 * ss(-1, 5, -pat)); g = mix(.24, g, up); m.c = np.clip(np.stack([g] * 3, -1), 0, 1); m.r = mix(.95, .42 + .06 * n, up)
    return m


def straw(m, seed=1200, bands=True):
    h, t, k = strokes(seed, 4200, 420, 8, np.pi / 2, .07, False, curl=.1); m.h = 9 * h
    m.c = np.clip(mix(rgb(120, 88, 30), rgb(206, 170, 78), np.clip(.35 + .5 * h + .22 * t, 0, 1)), 0, 1); m.r[:] = .85
    if bands:
        for y in (240, 784): m.h -= 5 * np.exp(-((Y - y) / 60) ** 2); band(m, seed + y, abs(Y - y) - 32, 5, 4, 8); [stud(m, seed + y + x, x, y, 17, 9, 3) for x in (128, 512, 896)]
    return m


def straw_top(m, seed=1220):
    d, a = np.hypot(X - 512, Y - 512), np.arctan2(Y - 512, X - 512); sp = d / 46 + a / (2 * np.pi) + .12 * noise(seed, 8, 8, 3); f = abs(sp % 1 - .5) * 2
    st = at(noise(seed + 1, 3, 190, 2, 12), a * 300, d * 1.); m.h = 6 * (1 - f) ** .6 + 1.2 * st; m.c = np.clip(mix(rgb(120, 90, 34), rgb(210, 176, 86), np.clip(.25 + .6 * (1 - f) + .12 * st, 0, 1)), 0, 1); m.r[:] = .88
    fr = box(512, 512, 462, 462); band(m, seed + 5, -fr, 6, 3, 9); [stud(m, seed + x + y, x, y, 17, 9, 3) for x in (26, 512, 998) for y in (26, 512, 998)]
    return m


def books(m, seed=1240):
    """Two shelves of a monastery library."""
    planks(m, seed, 4, joints=None, nails=False, knots=False); m.h -= 12; m.c *= .16; rng = np.random.default_rng(seed)
    dye = [(96, 28, 24), (42, 52, 38), (34, 38, 62), (88, 60, 34), (60, 32, 46), (112, 88, 56), (30, 28, 30), (70, 44, 26), (118, 104, 82)]
    lt, lf = noise(seed + 1, 70, 40, 2.6), noise(seed + 2, 200, 200, 2, 20)
    for top, bot in ((70, 478), (582, 990)):
        x = 44.
        while x < 960:
            w = min(rng.uniform(46, 96), 982 - x); hh = rng.uniform(270, 372); tilt = 0.
            if w < 30: break
            u = (X - x - w / 2) / (w / 2 - 1.5); here = (abs(u) < 1) & (Y > bot - hh) & (Y < bot); r = np.sqrt(np.clip(1 - u * u, 0, 1)); c = rgb(*dye[rng.integers(len(dye))]) * rng.uniform(.8, 1.25)
            y = (Y - (bot - hh)) / hh; b = np.zeros((S, S), np.float32)
            for t in ((.14, .32, .68, .86) if rng.random() < .7 else (.2, .5, .8)): b = np.maximum(b, np.exp(-((y - t) / .018) ** 2))
            deep = rng.uniform(-2.5, .5); h = deep + 7 * r ** .7 + 1.8 * b * r + .30 * lt
            col = c * ((.42 + .62 * r) * (1 + .13 * lt + .07 * lf))[..., None]; gold = np.zeros((S, S), np.float32)
            if rng.random() < .75:
                for t in (.11, .17, .83, .89): gold = np.maximum(gold, (abs(y - t) < .0055).astype(np.float32))
                q = foils(x + w / 2, bot - hh * .5, w * .24, 4, rng.choice([0, np.pi / 4])); gold = np.maximum(gold, ss(1, -1, abs(q) - 2.6)); 
            col = mix(col, rgb(186, 142, 62) * (.6 + .5 * r)[..., None], gold * .9); edge = np.exp(-((y - 0) * hh / 7) ** 2); col = mix(col, rgb(150, 134, 104), edge * .35)
            put(m, here.astype(np.float32), h, np.clip(col, 0, 1), .55 + .1 * lt, gold * .45); x += w
    h, c, r = wood(seed + 60, X, Y + 90); h2, c2, r2 = wood(seed + 70, Y, X + 50)
    shelf = np.minimum(np.minimum(box(512, 26, 512, 28), box(512, 1000, 512, 26)), box(512, 528, 512, 38)); post = np.minimum(box(18, 512, 22, 512), box(1006, 512, 22, 512))
    for d, hh, cc in ((post, h2, c2), (shelf, h, c)):
        m.c *= 1 - .6 * np.exp(-(np.maximum(d, 0) / 22) ** 2)[..., None]; k = 1 - ss(-1, 1, d); put(m, k, 5 + 3 * ss(0, 12, -d) + 1.2 * hh, cc * (.62 + .45 * ss(0, 12, -d))[..., None], r)
    for x in (128, 384, 640, 896): t = foils(x, 528, 24, 4, np.pi / 4); m.h -= 3 * ss(0, 6, -t); m.c *= 1 - .5 * ss(0, 6, -t)[..., None]
    return m


def soundbox(m, seed=1260):
    panel(m, seed); q = foils(512, 540, 300, 8, np.pi / 8, .30); arcs = np.minimum(abs(q) - 20, abs(foils(512, 540, 150, 4, 0, .52)) - 15)
    h, c, r = wood(seed + 80, X, Y + 300, .02); hole = foils(512, 540, 135, 4, 0, .52); m.h -= 7 * ss(0, 10, -hole); m.c *= 1 - .8 * ss(0, 14, -hole)[..., None]
    for i in range(8): a = i * np.pi / 4; arcs = np.minimum(arcs, segment(512 + np.cos(a) * 150, 540 + np.sin(a) * 150, 512 + np.cos(a) * 262, 540 + np.sin(a) * 262, 13))
    m.c *= 1 - .4 * np.exp(-(np.maximum(arcs, 0) / 12) ** 2)[..., None]; put(m, 1 - ss(-1, 1, arcs), -3 + 5 * ss(0, 12, -arcs) + h, c * (.7 + .4 * ss(0, 12, -arcs))[..., None], r)
    for x in (120, 904):
        for y in (150, 930): stud(m, seed + x + y, x, y, 18, 2, 3)
    return m


def jukebox_top(m, seed=1280):
    table_top(m, seed) if False else planks(m, seed, 4, joints=None, nails=False)
    d = np.hypot(X - 512, Y - 512); band(m, seed + 1, abs(d - 330) - 22, 1, 3, 7); slot = box(512, 512, 250, 26, 20); band(m, seed + 2, slot - 26, 1, 3, 8); m.h -= 12 * ss(0, 8, -slot); m.c *= 1 - .93 * ss(-1, 8, -slot)[..., None]
    for i in range(8): stud(m, seed + 5 + i, 512 + 330 * np.cos(i * np.pi / 4), 512 + 330 * np.sin(i * np.pi / 4), 17, 3, 3)
    corners(m, seed + 30, 1.4)
    return m


def door(m, lower, seed=1300):
    """Half of a church door: strap hinges, nails, a barred lancet window above."""
    planks(m, seed, 4, vertical=True, joints=None, nails=False, knots=not lower); rim = np.minimum(X, S - X); rim = np.minimum(rim, S - Y if lower else Y)
    h, c, r = wood(seed + 60, Y, X + 50); e = rim - 74; put(m, (e < 0).astype(np.float32), 1.6 + h, c, r); k = np.exp(-(e / 6) ** 2); m.h -= 3 * k; m.c *= 1 - .6 * k[..., None]
    y = 700 if lower else 780
    strap = np.minimum(np.maximum(abs(Y - y) - (34 - (X - 60) * .018), X - 830), foils(858, y, 66, 3, 0)); strap = np.maximum(strap, 30 - X); band(m, seed + 1, strap, 1.6, 3.8, 9)
    for i, x in enumerate((90, 270, 450, 630, 800)): stud(m, seed + 3 + i, x, y, 16, 5, 2.8)
    for x in (230, 794):
        for yy in ((160, 420, 930) if lower else (960,)): stud(m, seed + x + yy, x, yy, 15, 0, 3)
    if not lower:
        w = lancet(512, 330, 610, 190, 1.7); band(m, seed + 20, np.maximum(w - 30, -w), 2, 3.4, 9); k = ss(0, 6, -w); m.h -= 11 * k; m.c = mix(m.c, rgb(70, 58, 34) * (1 + .3 * noise(seed + 21, 9, 9, 2.6))[..., None], k); m.r = mix(m.r, .2, k)
        for x in (417, 512, 607): band(m, seed + x, np.maximum(abs(X - x) - 9, w), -2, 4, 7)
        for yy in (260, 400, 530): band(m, seed + yy, np.maximum(abs(Y - yy) - 9, w), -1.4, 4, 7)
    else:
        band(m, seed + 30, box(880, 130, 52, 110, 12), 2, 3, 8); q = abs(np.hypot(X - 880, Y - 150) - 44) - 11; band(m, seed + 31, q, 5, 5, 9); stud(m, seed + 32, 880, 96, 20, 5, 4)
    return m


def hatch(m, seed=1320):
    planks(m, seed, 4, joints=None, nails=False); fr = box(512, 512, 440, 440); band(m, seed + 1, -fr, .8, 3.4, 9)
    for x in (300, 724): band(m, seed + x, np.maximum(abs(X - x) - 32, fr), .8, 3.4, 8); [stud(m, seed + x + y, x, y, 16, 4, 3) for y in (40, 256, 512, 768, 984)]
    q = abs(np.hypot(X - 512, Y - 560) - 74) - 14; band(m, seed + 31, q, 3, 5, 9); stud(m, seed + 32, 512, 486, 22, 3, 5)
    return m


def staves(m, seed=1340):
    """Powder keg."""
    planks(m, seed, 6, vertical=True, joints=None, nails=False, knots=False); u = (X / S * 6) % 1 - .5; m.h += 5 * np.sqrt(np.clip(1 - (u * 1.9) ** 2, 0, 1))
    m.c = np.clip(m.c * rgb(300, 150, 120) * (.7 + .4 * np.sqrt(np.clip(1 - (u * 1.9) ** 2, 0, 1)))[..., None], 0, 1)
    for y in (90, 330, 694, 934): band(m, seed + y, abs(Y - y) - 30, 5, 3.6, 8); [stud(m, seed + y + x, x, y, 15, 8, 3) for x in (85, 427, 768)]
    lab = box(512, 512, 400, 126, 8); n = noise(seed + 5, 6, 6, 2.6); put(m, 1 - ss(-1, 1, lab + 5 * noise(seed + 6, 12, 12, 2.6)), 7 + .3 * n, rgb(176, 156, 116) * (1 + .09 * n)[..., None], .9)
    ink = 1e9 * np.ones((S, S), np.float32)
    for (x0, y0, x1, y1) in ((215, 440, 365, 440), (290, 440, 290, 590), (440, 590, 440, 440), (440, 440, 584, 590), (584, 590, 584, 440), (660, 440, 810, 440), (735, 440, 735, 590)): ink = np.minimum(ink, segment(x0, y0, x1, y1, 13))
    for (x, y) in ((290, 592), (440, 592), (584, 438), (735, 592)): ink = np.minimum(ink, np.maximum(abs(X - x) - 30, abs(Y - y) - 6))
    m.c = mix(m.c, rgb(38, 22, 18), ss(2, -1, ink)); m.h -= .5 * ss(2, -1, ink)
    return m


def keg_top(m, seed=1360, fuse=True):
    planks(m, seed, 6, joints=None, nails=False, knots=False); m.c = np.clip(m.c * rgb(290, 160, 125) * .9, 0, 1); d = np.hypot(X - 512, Y - 512); band(m, seed + 1, 430 - d, 2, 4, 10)
    [stud(m, seed + i, 512 + 480 * np.cos(i * np.pi / 6 + .26), 512 + 480 * np.sin(i * np.pi / 6 + .26), 17, 5, 3) for i in range(12)]
    if fuse:
        band(m, seed + 2, abs(d - 88) - 24, 2, 4, 9); k = ss(62, 52, d); m.h -= 6 * k; m.c *= 1 - .85 * k[..., None]; f = segment(512, 512, 640, 330, 13); r = np.sqrt(np.clip(-f / 13, 0, 1)); tw = np.sin((X + Y) / 5)
        put(m, 1 - ss(-1, 1, f), 7 + 6 * r + tw, rgb(150, 130, 96) * (.6 + .4 * r + .08 * tw)[..., None], .9)
    return m


# ---------------------------------------------------------------- machines of stone and light
def spout(m, kind, seed=1400):
    """Dispenser: a round mouth with iron teeth; dropper: a lancet slit."""
    ashlar(m, seed, [(0, 256, [0, 512]), (256, 768, [512]), (768, S, [0, 512])], box(512, 512, 330, 330)); w = foils(512, 512, 300, 6, 0, .36) if kind else lancet(512, 440, 760, 210, 1.6)
    carve(m, w, 17, 10, 3); hole = np.hypot(X - 512, Y - 512) - 150 if kind else lancet(512, 460, 720, 92, 1.7); band(m, seed + 5, np.maximum(hole - 40, -hole), -3, 5, 10); k = ss(0, 22, -hole); m.h = m.h * (1 - k) - 18 * k; m.c = mix(m.c, rgb(10, 9, 9), k); m.m *= 1 - k
    if kind:
        for i in range(8): a = i * np.pi / 4 + np.pi / 8; px, py = (X - 512) * np.cos(a) + (Y - 512) * np.sin(a), -(X - 512) * np.sin(a) + (Y - 512) * np.cos(a); t = np.maximum(abs(py) - (px - 78) * .30, px - 158); band(m, seed + 9 + i, np.maximum(t, 78 - px), -5, 6, 10)
    for x in (70, 954):
        for y in (70, 954): stud(m, seed + x + y, x, y, 22, 5, 4)
    return m


def piston_face(m, seed=1420, slime=False):
    planks(m, seed, 4, joints=None, nails=False); fr = box(512, 512, 430, 430); band(m, seed + 1, -fr, 1, 3.6, 9)
    band(m, seed + 2, np.maximum(np.minimum(abs(X - Y), abs(X + Y - S)) * .707 - 24, fr), 1, 3.4, 8); d = np.hypot(X - 512, Y - 512); band(m, seed + 3, d - 100, 2, 5, 14); stud(m, seed + 4, 512, 512, 44, 6, 6)
    [stud(m, seed + x + y, x, y, 18, 4, 3) for x in (46, 512, 978) for y in (46, 512, 978) if (x, y) != (512, 512)]
    if slime:
        n = noise(seed + 9, 5, 5, 3) + .3 * noise(seed + 10, 22, 22, 3); k = ss(420, 330, d + 60 * n); m.h = mix(m.h, np.maximum(m.h, 7 + 2.2 * n), k); m.c = np.clip(mix(m.c, rgb(92, 138, 62) * (1 + .12 * n)[..., None], k * .78), 0, 1); m.r = mix(m.r, .12, k); m.m *= 1 - k
    return m


def piston_side(m, seed=1440):
    ashlar(m, seed, [(256, 640, [0, 512]), (640, S, [256, 768])]); h, c, r = wood(seed + 60, X, Y + 90); k = (Y < 256).astype(np.float32); put(m, k, 7 + 1.3 * h, c, r); e = np.minimum(Y, abs(256 - Y)); q = (1 - ss(1, 9, e)) * (Y < 270); m.h -= 4 * q; m.c *= 1 - .6 * q[..., None]
    band(m, seed + 1, abs(Y - 128) - 30, 7.5, 3.4, 8); [stud(m, seed + x, x, 128, 17, 10.5, 3) for x in (90, 370, 654, 934)]
    a = np.minimum.reduce([lancet(x, 620, 890, 78, 1.8) for x in (256, 512, 768)]); carve(m, a, 11, 8, 2)
    return m


def lantern(m, lit, seed=1460):
    """Redstone lamp: iron tracery over red glass."""
    gap, d, i, dx, dy = cells(seed, 60, 6, 1., 2); m.h = -6 + 1.6 * ss(0, 40, gap) + .5 * per(seed + 1, i); g = rgb(74, 22, 12) * (1 + .35 * per(seed + 2, i) + .5 * ss(0, 40, gap))[..., None]; m.c = np.clip(g, 0, 1); m.r[:] = .12
    r = np.hypot(X - 512, Y - 512)
    if lit: t = ss(640, 60, r) * .8 + .22 * per(seed + 2, i) + .18 * ss(0, 40, gap); glow(m, np.stack([.62 + .55 * t, .20 + .62 * t, .04 + .40 * t * t], -1), np.ones((S, S), np.float32))
    a = np.minimum(abs(foils(512, 512, 330, 4, np.pi / 4, .52)) - 17, abs(foils(512, 512, 150, 4, 0, .5)) - 13)
    for k in range(4): t = k * np.pi / 2; a = np.minimum(a, segment(512 + 150 * np.cos(t), 512 + 150 * np.sin(t), 512 + 440 * np.cos(t), 512 + 440 * np.sin(t), 15))
    band(m, seed + 5, a, -1, 6, 11); fr = box(512, 512, 432, 432, 20); band(m, seed + 6, -fr, 1, 6, 14); [stud(m, seed + x + y, x, y, 22, 6, 4) for x in (46, 512, 978) for y in (46, 512, 978) if (x, y) != (512, 512)]
    return m


def sealamp(m, seed=1480):
    lantern(m, True, seed); k = m.m > .75; l = m.c.mean(-1); m.c = np.where(k[..., None], np.clip(np.stack([.30 + .62 * l, .52 + .50 * l, .56 + .48 * l], -1), 0, 1), m.c * rgb(170, 235, 235))
    return m


def crystals(m, seed=1500):
    """Glowstone."""
    gap, d, i, dx, dy = cells(seed, 48, 14, 1., 1); g2, _, i2, ex, ey = cells(seed + 5, 220, 6, 1., 1)
    m.h = 9 * ss(0, 60, gap) ** .7 + blur((per(seed + 1, i) * dx + per(seed + 2, i) * dy) * .05, 1.5) + blur((per(seed + 3, i2) * ex + per(seed + 4, i2) * ey) * .05, 1); t = np.clip(.35 + .30 * per(seed + 6, i) + .20 * per(seed + 7, i2) + .35 * ss(0, 46, gap), 0, 1.1)
    m.r[:] = .3; glow(m, np.stack([.42 + .58 * t, .22 + .62 * t, .06 + .50 * t ** 2], -1), np.ones((S, S), np.float32)); k = 1 - ss(2, 10, gap); m.c = mix(m.c, rgb(70, 46, 28), k); m.m *= 1 - k
    return m


def embers(m, seed=1520):
    """Magma: a crust that floats on fire."""
    glassrock(m, seed, (52, 30, 24), 26); m.r[:] = .85; gap, d, i, _, _ = cells(seed, 26, 40, 1., 1); g = gap + 5 * noise(seed + 30, 40, 40, 2.6); m.h += 6 * ss(4, 24, g); t = ss(26, 2, g); k = ss(17, 6, g)
    m.c = np.clip(m.c + rgb(120, 30, 4) * (np.exp(-np.maximum(g - 12, 0) / 16) * .7)[..., None], 0, 1); glow(m, np.stack([.75 + .3 * t, .16 + .62 * t ** 2, .02 + .22 * t ** 4], -1), k)
    return m


def gourd(m, seed=1540, face=0):
    """Pumpkin side; 1 = carved face, 2 = with a candle in it."""
    n, f = noise(seed, 5, 3, 3), noise(seed + 1, 90, 40, 2.2, 8); u = X / S * 5 + .10 * n; r = abs(np.sin(u * np.pi)); wart = ss(1.5, 2.4, noise(seed + 2, 40, 40, 3))
    m.h = 11 * r ** .55 + .35 * f + 1.2 * wart; m.c = np.clip(mix(rgb(112, 50, 14), rgb(198, 110, 36), r ** .6) * (1 + .05 * f + .06 * n)[..., None] * (1 - .12 * wart)[..., None], 0, 1); m.r = .55 * np.ones((S, S), np.float32)
    if face:
        ey = [np.maximum(lancet(x, 330, 440, 88, 1.5), -(Y - 455 - (x - 512) * (X - x) * .0022) * 1. - 999) for x in (300, 724)]; nose = foils(512, 520, 44, 3, -np.pi / 2)
        mouth = np.maximum(np.hypot((X - 512) / 1.0, (Y - 520) / .92) - 372, 640 + .00055 * (X - 512) ** 2 * -1 + 60 - Y); teeth = np.minimum.reduce([lancet(x, 0 + 760, 1024, 26, 2) for x in range(232, 820, 112)]); up = np.minimum.reduce([np.maximum(abs(X - x) - (800 - Y) * .28, Y - 800) for x in range(288, 780, 112)])
        d = np.minimum(np.minimum(np.minimum(*ey), nose), np.maximum(mouth, -np.minimum(teeth, up))); k = ss(0, 8, -d); rim = np.exp(-((d - 2) / 9) ** 2); m.c = np.clip(mix(m.c, rgb(222, 170, 92), rim * .6), 0, 1)
        m.h = mix(m.h, -9., ss(0, 26, -d)); m.c = mix(m.c, rgb(20, 11, 5), k)
        if face == 2: t = ss(620, 60, np.hypot(X - 512, Y - 690)); glow(m, np.stack([.85 + .15 * t, .34 + .55 * t, .04 + .42 * t ** 2], -1), k)
    return m


def gourd_top(m, seed=1560):
    d, a = np.hypot(X - 512, Y - 512), np.arctan2(Y - 512, X - 512); r = abs(np.sin(a * 5 + .2 * noise(seed, 4, 4, 3))); f = noise(seed + 1, 80, 80, 2.2, 8); m.h = 10 * r ** .5 * ss(40, 330, d) - 7 * np.exp(-(d / 150) ** 2) + .35 * f
    m.c = np.clip(mix(rgb(112, 50, 14), rgb(196, 110, 36), mix(1., r ** .6, ss(40, 330, d))) * (1 + .06 * f)[..., None], 0, 1); m.r[:] = .55; st = 72 + 13 * np.cos(a * 5); k = ss(st, st - 9, d); m.h = mix(m.h, 9 + 2 * np.cos(a * 10) - 4 * ss(40, 0, d), k); m.c = np.clip(mix(m.c, rgb(98, 92, 50) * (1 + .2 * np.cos(a * 10) + .1 * f)[..., None], k), 0, 1)
    return m


# ---------------------------------------------------------------- see-through pictures: they have an alpha and no relief under the shader
def window(m, coloured, seed=1600):
    """Leaded glass: two lancets under a rose. The glass itself is the tinted part."""
    n = noise(seed, 5, 5, 3); m.h = .5 * n; m.r[:] = .1; gap, d, i, _, _ = cells(seed + 1, 34, 0, 1., 3)
    g = .62 + .13 * per(seed + 2, i) + .04 * n; m.c = np.clip(np.stack([g] * 3, -1), 0, 1); a = np.full((S, S), .60 if coloured else 0., np.float32) + (.10 * per(seed + 3, i) if coloured else 0); m.m[:] = .3
    lead = np.minimum(abs(box(512, 512, 490, 490)) - 16, box(512, 512, 505, 505) * -1)
    if coloured: lead = np.minimum(lead, gap - 7)
    for x in (270, 754): lead = np.minimum(lead, abs(lancet(x, 560, 1010, 226, 1.35)) - 9)
    lead = np.minimum(lead, abs(foils(512, 215, 150, 4, 0, .52)) - 9)
    if not coloured: lead = np.minimum(lead, np.maximum(np.minimum(abs((X + Y) % 256 - 128), abs((X - Y) % 256 - 128)) * .707 - 4.5, np.minimum(lancet(270, 560, 1010, 226, 1.35), lancet(754, 560, 1010, 226, 1.35))))
    ih, ic, ir, im = iron(seed + 5); k = 1 - ss(-1, 1.5, lead); m.h = mix(m.h, 3 + 5 * ss(0, 9, -lead), k); m.c = mix(m.c, ic * (.7 + .7 * ss(0, 8, -lead))[..., None], k); m.m = mix(m.m, 0., k); m.r = mix(m.r, ir, k); m.a = np.maximum(a, k)
    return m


def foliage(m, seed=1620, leaf=(46, 25), n=520, serr=0.):
    rng = np.random.default_rng(seed); h = np.zeros((S, S), np.float32); g = np.full((S, S), .16, np.float32); a = np.zeros((S, S), np.float32)
    for i in range(n):
        x, y, t, z = rng.uniform(0, S), rng.uniform(0, S), rng.uniform(0, 6.28), i / n; l, w = leaf[0] * rng.uniform(.75, 1.25), leaf[1] * rng.uniform(.8, 1.2); R = int(l + 4)
        xs, ys = np.arange(int(x) - R, int(x) + R) , np.arange(int(y) - R, int(y) + R); u0, v0 = np.meshgrid(xs + .5 - x, ys + .5 - y); u, v = u0 * np.cos(t) + v0 * np.sin(t), v0 * np.cos(t) - u0 * np.sin(t)
        q = u / l; wide = w * (1 - q * q) ** .8 * (1 - .35 * q) if False else w * np.clip(1 - q * q, 0, 1) ** .8 * (1 - .35 * q) * (1 + serr * np.sin(u * .55)); k = (abs(v) < wide) & (abs(q) < 1)
        if not k.any(): continue
        ix = np.ix_(ys % S, xs % S); vein = np.exp(-(v / 1.6) ** 2) + .5 * np.exp(-(((u - abs(v) * .8) % 11 - 5.5) / 1.3) ** 2); tone = (.30 + .42 * z) * rng.uniform(.82, 1.16) * (1 - .16 * vein + .10 * np.sign(v))
        hh = 12 * z + 2.5 * (1 - (v / np.maximum(wide, 1)) ** 2) - 1.0 * vein; H, G, A = h[ix], g[ix], a[ix]; H[k], G[k], A[k] = hh[k], tone[k], 1; h[ix], g[ix], a[ix] = H, G, A
    m.h, m.a = h, a; m.c = np.clip(np.stack([g, g, g * .9], -1), 0, 1); m.r[:] = .6; m.m[:] = .3
    return m


def ladder(m, seed=1640):
    h, c, r = wood(seed, Y, X + 50); h2, c2, r2 = wood(seed + 7, X, Y + 90); m.a = np.zeros((S, S), np.float32)
    for y in (128, 384, 640, 896): d = box(512, y, 420, 38, 10); k = 1 - ss(-1, 1, d); put(m, k, 4 * ss(0, 26, -d) + h2, c2 * (.6 + .5 * ss(0, 22, -d))[..., None], r2); m.a = np.maximum(m.a, k)
    for x in (160, 864): d = abs(X - x) - 58; k = 1 - ss(-1, 1, d); put(m, k, 5 + 5 * ss(0, 30, -d) + h, c * (.6 + .5 * ss(0, 24, -d))[..., None], r); m.a = np.maximum(m.a, k); [stud(m, seed + x + y, x, y, 22, 10, 4) for y in (128, 384, 640, 896)]
    return m


# name: painter, depth of the relief in blocks, endless
MORE = {
    "stone": (lambda m: rock(m), .05, 1), "cobble": (lambda m: cobble(m), .085, 1), "cobble_mossy": (lambda m: moss(cobble(m, 520), 540), .085, 1),
    "stonebrick": (lambda m: big_bricks(m), .06, 1), "stonebrick_mossy": (lambda m: moss(big_bricks(m), 570), .06, 1), "stonebrick_cracked": (lambda m: cracks(cracks(big_bricks(m), 572, 3, .06, 7), 574, 6, .04, 4), .07, 1),
    "carved": (lambda m: carved(m), .085, 0), "pavement": (lambda m: pavement(m), .06, 1), "polished": (lambda m: polished(m), .02, 1),
    "granite": (lambda m: speckled(m, 610, (150, 100, 84), (172, 128, 110), (84, 60, 54)), .04, 1), "diorite": (lambda m: speckled(m, 612, (186, 184, 182), (150, 150, 152), (78, 78, 82)), .04, 1), "andesite": (lambda m: speckled(m, 614, (126, 128, 126), (108, 110, 110), (152, 154, 148)), .04, 1),
    "bricks": (lambda m: bricks(m, 630), .05, 1), "bricks_grey": (lambda m: bricks(m, 638, base=(122, 114, 106), grout=(70, 67, 63)), .05, 1), "bricks_dark": (lambda m: bricks(m, 634, base=(62, 34, 40), grout=(24, 14, 17)), .06, 1),
    "sandstone": (lambda m: strata(m), .045, 1), "sandstone_carved": (lambda m: niche(m), .08, 0), "sandstone_bottom": (lambda m: strata(m, 648, False), .03, 1), "flutes": (lambda m: flutes(m), .09, 1), "flutes_top": (lambda m: flutes_top(m), .04, 0),
    "endstone": (lambda m: porous(m), .07, 1), "sponge": (lambda m: porous(m, 710, 420, (188, 178, 74), 9.), .09, 1), "obsidian": (lambda m: glassrock(m), .06, 1), "coalblock": (lambda m: glassrock(m, 730, (30, 29, 31), 60), .07, 1),
    "gravel": (lambda m: grit(m), .06, 1), "dirt": (lambda m: soil(m), .05, 1), "coarse": (lambda m: soil(m, 770, 70), .06, 1), "grass": (lambda m: grass(m), .07, 1), "grass_side": (lambda m: fringe(m), .07, 0), "podzol": (lambda m: litter(m), .06, 1), "mycelium": (lambda m: threads(m), .06, 1),
    "path": (lambda m: path(m), .03, 1), "farmland": (lambda m: furrows(m), .10, 1), "sand": (lambda m: dunes(m), .03, 1), "clay": (lambda m: loam(m), .035, 1), "soulsand": (lambda m: souls(m), .10, 1),
    "netherrack": (lambda m: flesh(m), .07, 1), "warts": (lambda m: warts(m), .09, 1), "snow": (lambda m: drift(m), .03, 1), "ice": (lambda m: frozen(m), .03, 1),
    "ore_metal": (lambda m: ore(m, 800, "metal"), .07, 1), "ore_gem": (lambda m: ore(m, 820, "gem"), .08, 1), "ore_dust": (lambda m: ore(m, 840, "dust"), .06, 1), "ore_nether": (lambda m: ore(m, 860, "gem", "nether"), .08, 1), "ore_end": (lambda m: ore(m, 880, "gem", "end"), .08, 1),
    "metal": (lambda m: ingots(m), .06, 0), "plate": (lambda m: plate(m), .035, 0), "jewels": (lambda m: jewels(m), .08, 0),
    "planks_b": (lambda m: planks(m, 1050, 4, False, (640, 130, 880, 380)), .04, 1), "planks_c": (lambda m: planks(m, 1070, 4, False, (90, 700, 420, 940), True, False), .035, 1), "birch": (lambda m: birch(m), .035, 1), "bark_b": (lambda m: shingle(m), .085, 1),
    "wool": (lambda m: weave(m), .03, 1), "plaster": (lambda m: plaster(m), .012, 1), "tiles": (lambda m: tiles(m), .03, 0), "hay_side": (lambda m: straw(m), .06, 0), "hay_top": (lambda m: straw_top(m), .06, 0), "bookshelf": (lambda m: books(m), .11, 0),
    "noteblock": (lambda m: soundbox(m), .07, 0), "jukebox_top": (lambda m: jukebox_top(m), .05, 0), "door_low": (lambda m: door(m, True), .04, 0), "door_up": (lambda m: door(m, False), .04, 0), "trapdoor": (lambda m: hatch(m), .04, 0),
    "tnt_side": (lambda m: staves(m), .06, 0), "tnt_top": (lambda m: keg_top(m), .05, 0), "tnt_bottom": (lambda m: keg_top(m, 1370, False), .04, 0),
    "dispenser": (lambda m: spout(m, True), .12, 0), "dropper": (lambda m: spout(m, False), .12, 0), "piston_top": (lambda m: piston_face(m), .045, 0), "piston_sticky": (lambda m: piston_face(m, 1420, True), .05, 0), "piston_side": (lambda m: piston_side(m), .07, 0),
    "lamp_off": (lambda m: lantern(m, False), .07, 0), "lamp_on": (lambda m: lantern(m, True), .07, 0), "sea_lantern": (lambda m: sealamp(m), .07, 0), "glowstone": (lambda m: crystals(m), .07, 1), "magma": (lambda m: embers(m), .06, 1),
    "pumpkin_side": (lambda m: gourd(m), .07, 0), "pumpkin_face": (lambda m: gourd(m, 1540, 1), .11, 0), "pumpkin_lit": (lambda m: gourd(m, 1540, 2), .11, 0), "pumpkin_top": (lambda m: gourd_top(m), .08, 0),
    "stained_glass": (lambda m: window(m, True), 0, 0), "glass": (lambda m: window(m, False), 0, 0), "leaves": (lambda m: foliage(m), 0, 1), "leaves_small": (lambda m: foliage(m, 1630, (30, 13), 1300), 0, 1), "leaves_needle": (lambda m: foliage(m, 1635, (58, 5.5), 1900), 0, 1), "ladder": (lambda m: ladder(m), 0, 0),
}
