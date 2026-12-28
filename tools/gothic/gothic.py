"""Paints the Gothic texture pack: python gothic.py [names...]  -> assets/archaiclib/gothic/<name>_{c,n,m}.jpg
c = colour with the shade of its hollows, 1024; n = normal x, normal y (down), roughness, 512;
m = height, metal (.5), glow (1) or tinted part (.3), alpha, 512. Afterwards run pack.py: it writes which block gets which picture."""
import os, sys
os.environ.setdefault("OMP_NUM_THREADS", "2")
import numpy as np
from PIL import Image, ImageFile
from scipy import ndimage as nd
from scipy.spatial import cKDTree

ImageFile.MAXBLOCK = 1 << 24
S = 1024
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
if __name__ == "__main__": sys.modules["gothic"] = sys.modules["__main__"]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/assets/archaiclib/gothic")
MEANS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "means")
Y, X = np.mgrid[0:S, 0:S].astype(np.float32) + .5
KX, KY = np.meshgrid(np.fft.rfftfreq(S, 1 / S), np.fft.fftfreq(S, 1 / S))


def noise(seed, fx, fy=None, p=3., low=0):
    """Endless noise: detail up to about fx, fy waves per block; std 1."""
    fy = fy or fx
    w = np.random.default_rng(seed).standard_normal((S, S))
    k = np.sqrt((KX / fx) ** 2 + (KY / fy) ** 2)
    a = (1 + k * k) ** (-p / 2) * (np.hypot(KX, KY) > low)
    a[0, 0] = 0
    n = np.fft.irfft2(np.fft.rfft2(w) * a, (S, S))
    return (n / n.std()).astype(np.float32)


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    t = np.asarray(t, np.float32)
    if np.ndim(a) == 1 or np.ndim(b) == 1 or np.ndim(a) == 3 or np.ndim(b) == 3:
        a, b = np.asarray(a, np.float32), np.asarray(b, np.float32)
        t = t[..., None]
    return a + (b - a) * t


def blur(a, s): return nd.gaussian_filter(a, s, mode="wrap")
def at(img, x, y): return nd.map_coordinates(img, [y, x], order=1, mode="grid-wrap")
def rgb(*c): return np.array(c, np.float32) / 255


# Distances to shapes, negative inside, in pixels.
def box(cx, cy, w, h, r=0.):
    a, b = abs(X - cx) - w + r, abs(Y - cy) - h + r
    return np.hypot(np.maximum(a, 0), np.maximum(b, 0)) + np.minimum(np.maximum(a, b), 0) - r


def disc(cx, cy, r): return np.hypot(X - cx, Y - cy) - r


def segment(x0, y0, x1, y1, r):
    dx, dy = x1 - x0, y1 - y0
    t = np.clip(((X - x0) * dx + (Y - y0) * dy) / (dx * dx + dy * dy), 0, 1)
    return np.hypot(X - x0 - dx * t, Y - y0 - dy * t) - r


def lancet(cx, spring, bottom, w, k=2.):
    """Pointed arch, k = radius of its arcs in half widths."""
    r = w * k
    arcs = np.maximum(np.hypot(X - (cx - w + r), Y - spring), np.hypot(X - (cx + w - r), Y - spring)) - r
    return np.maximum(np.where(Y < spring, arcs, abs(X - cx) - w), Y - bottom)


def foils(cx, cy, r, n, turn=0., lobe=.56):
    d = np.full((S, S), 1e9, np.float32)
    for i in range(n):
        a = turn + i * 2 * np.pi / n
        d = np.minimum(d, disc(cx + np.cos(a) * r * (1 - lobe), cy + np.sin(a) * r * (1 - lobe), r * lobe))
    return d


def moulding(d, w, depth, steps=2):
    """Stepped and rounded profile from the edge (d = 0) inwards: 0 outside, -depth inside."""
    h = np.zeros((S, S), np.float32)
    for i in range(steps):
        t = np.clip((-d - i * w) / w, 0, 1)
        h -= depth / steps * (ss(0, .55, t) - .34 * np.sin(np.pi * np.clip((t - .5) * 2, 0, 1)))
    return h


# ---------------------------------------------------------------- materials
class Mat:
    def __init__(self):
        self.h = np.zeros((S, S), np.float32)
        self.c = np.zeros((S, S, 3), np.float32)
        self.r = np.full((S, S), .8, np.float32)
        self.m = np.zeros((S, S), np.float32)


def wood(seed, u, v, dark=0., knots=()):
    """Old oak. u runs along the grain, v across it (pixels, both arrays). Returns relief (-1..0 or so), colour, roughness."""
    lo = at(noise(seed, 2, 3, 4), u, v); mid = at(noise(seed + 1, 3, 14, 3), u, v)
    ring = v / 26. + lo * 1.5 + mid * .28
    heart = np.zeros((S, S), np.float32)
    for (ku, kv, kr) in knots:
        du, dv = (u - ku + S / 2) % S - S / 2, (v - kv + S / 2) % S - S / 2
        d = np.hypot(du * .42, dv) / kr
        ring = ring + np.sign(dv + .01) * 2.1 * np.exp(-d * d * .16) * (1 - np.exp(-d * d * 2))
        inner = 1 - ss(.75, 1.15, d + .08 * mid)
        ring = np.where(inner > 0, mix(ring, d * 4.5, inner), ring)
        heart = np.maximum(heart, inner)
    f = ring - np.floor(ring)
    late = ss(.35, .92, f) * (1 - ss(.94, 1., f))                      # dark late wood, sharp on one side
    fibre = at(noise(seed + 2, 7, 210, 2.4, 20), u, v)
    pores = ss(1.0, 2.1, at(noise(seed + 3, 16, 260, 3, 30), u, v)) * (1 - late * .6)
    long = at(noise(seed + 4, 1.1, 26, 5), u, v)
    crack = (1 - ss(.0, .06, abs(long))) * ss(.7, 1.4, at(noise(seed + 5, 3, 9, 4), u, v))
    h = -.16 * (1 - late) - .16 * pores + .045 * fibre - .85 * crack - .10 * heart + .05 * mid
    base = mix(rgb(103, 81, 61), rgb(58, 42, 31), late * .75)
    base = mix(base, rgb(127, 105, 82), np.clip(.13 + .10 * lo, 0, .4))
    base = base * (1 + .085 * fibre + .06 * mid)[..., None]
    base = mix(base, rgb(34, 21, 13), np.clip(pores * .55 + crack * .9 + heart * .45, 0, 1))
    grey = ss(-.4, 1.8, at(noise(seed + 6, 4, 7, 3), u, v))            # weathered, silvery
    base = mix(base, base.mean(-1, keepdims=True) * rgb(262, 248, 232), grey * .5)
    return h, np.clip(base * (1 - dark), 0, 1), .74 + .10 * (1 - late) - .06 * grey


def iron(seed):
    """Black forged iron: hammer marks, a little rust."""
    ham = noise(seed, 26, 26, 5); pit = noise(seed + 1, 150, 150, 2.5, 25); rust = ss(.5, 2.1, noise(seed + 2, 14, 14, 2.2))
    h = .07 * ham - .05 * ss(.9, 2.2, pit)
    c = rgb(66, 65, 68) * (1 + .13 * ham + .10 * pit)[..., None]
    c = mix(c, rgb(104, 55, 28) * (1 + .22 * pit)[..., None], rust * .72)
    return h, np.clip(c, 0, 1), np.clip(.36 + .05 * pit + .4 * rust, .2, .95), .5 * (1 - rust)


def stone(seed, tone=1.):
    big = noise(seed, 5, 5, 3); fine = noise(seed + 1, 190, 190, 2.0, 12); chip = noise(seed + 2, 34, 34, 3.2)
    vein = (1 - ss(0, .035, abs(noise(seed + 3, 5, 5, 2.6)))) * ss(.3, 1.3, noise(seed + 4, 5, 5, 4))
    pit = ss(1.5, 2.6, noise(seed + 5, 90, 90, 3, 20))
    h = .05 * fine + .10 * np.minimum(chip, .4) + .05 * big - .34 * pit - .45 * vein
    c = mix(rgb(107, 105, 104), rgb(122, 117, 109), ss(-1.2, 1.4, big)) * tone
    c = c * (1 + .075 * fine + .07 * chip)[..., None]
    c = mix(c, rgb(40, 38, 38), np.clip(pit * .6 + vein * .7, 0, 1))
    lichen = ss(1.15, 1.9, noise(seed + 6, 22, 22, 2.4)) * ss(0, 1, noise(seed + 7, 4, 4, 4))
    return h, np.clip(mix(c, rgb(128, 131, 104), lichen * .42), 0, 1), .86 + .03 * fine


def put(m, mask, h, c, r, metal=0.):
    m.h = mix(m.h, h, mask); m.c = mix(m.c, c, mask); m.r = mix(m.r, r, mask); m.m = mix(m.m, metal, mask)


def stud(m, seed, cx, cy, r, base, tall):
    """Pyramid headed forged nail with the dent it has made."""
    ih, ic, ir, im = iron(seed)
    a = .12 * np.sin(seed * 7.1); x, y = X - cx, Y - cy
    p, q = abs(x * np.cos(a) + y * np.sin(a)), abs(y * np.cos(a) - x * np.sin(a))
    d = np.maximum(np.maximum(p, q), (p + q) * .76)
    m.h -= tall * .45 * np.exp(-(np.maximum(d - r, 0) / (r * .28)) ** 2) * (d > r - 1)
    m.c *= 1 - .45 * (np.exp(-(np.maximum(d - r, 0) / (r * .5)) ** 2))[..., None]
    top = base + tall * (.35 + .65 * np.clip(1 - d / r, 0, 1) ** .8) + ih * tall * .5
    put(m, 1 - ss(r - 1.2, r + .6, d), top, ic, ir, im)


def band(m, seed, d, base, tall, bevel=7.):
    """A flat iron strap where d < 0."""
    ih, ic, ir, im = iron(seed)
    m.c *= 1 - .5 * np.exp(-(np.maximum(d, 0) / 9) ** 2)[..., None]
    put(m, 1 - ss(-1., .8, d), base + tall * ss(0, bevel, -d) ** .6 + ih * tall * .55, mix(ic, ic * 1.35, np.exp(-((-d - bevel * .7) / 4) ** 2)), ir, im)


# ---------------------------------------------------------------- pictures
def planks(m, seed=10, rows=4, vertical=False, joints=(300, 812, 90, 590), nails=True, knots=True):
    a, b = (Y, X) if vertical else (X, Y)
    n = S // rows
    rng = np.random.default_rng(seed)
    wob = noise(seed + 90, 5, 5, 3) * 1.6 + noise(seed + 91, 40, 40, 2.6) * .7
    for i in range(rows):
        here = (b >= i * n) & (b < (i + 1) * n)
        k = [(rng.uniform(150, 870) + (joints[i % 4] if joints else 0), i * n + n * rng.uniform(.33, .67) + 331 * i, rng.uniform(15, 27))] if knots and i % 4 != 2 else []
        h, c, r = wood(seed + 11 * i, a + 377 * i, b + 331 * i, knots=[(q[0] + 377 * i, q[1], q[2]) for q in k])
        along = (a - joints[i % 4] + S / 2) % S - S / 2 if joints else np.full((S, S), 500.)
        edge = np.minimum(np.minimum(b - i * n, (i + 1) * n - b), abs(along)) + wob
        crown = ss(1.5, 15, edge)
        cup = ((b - (i + .5) * n) / (n / 2)) ** 2                      # boards bend a little with age
        hh = -5.4 * (1 - crown) + 1.25 * h - .8 * cup + rng.uniform(-.7, .2)
        c = c * rng.uniform(.80, 1.10) * mix(rgb(255, 250, 244), rgb(255, 236, 214), rng.uniform())
        c = c * (1 - .80 * (1 - ss(-1, 7, edge)) - .12 * (1 - ss(6, 34, edge)))[..., None]
        worn = np.exp(-((edge - 13) / 5) ** 2)
        c = mix(c, c * 1.28, worn * .6)
        m.h[here], m.c[here], m.r[here] = hh[here], c[here], r[here]
    if nails and joints:
        for i in range(rows):
            for side in (-34, 34):
                for t in (.24, .76):
                    p, q = (joints[i % 4] + side) % S, (i + t) * n
                    stud(m, seed + 200 + i * 4 + side % 7, q if vertical else p, p if vertical else q, 13.5, -.2, 2.6)
    return m


def bark(m, seed=40):
    wx, wy = noise(seed, 5, 4, 3) * 20 + noise(seed + 1, 24, 16, 3) * 5, noise(seed + 2, 5, 5, 3) * 26
    rng = np.random.default_rng(seed)
    nx, ny = 10, 3
    pts = [((i + .5 + rng.uniform(-.3, .3)) / nx, (j + (i % 2) * .5 + rng.uniform(-.34, .34)) / ny % 1) for i in range(nx) for j in range(ny)]
    k = .27                                                           # cells are drawn out along the trunk
    pts = np.array(pts) * [1, k]
    q = np.stack([((X + wx) / S) % 1, ((Y + wy) / S % 1) * k], -1).reshape(-1, 2)
    d, idx = cKDTree(pts % [1, k], boxsize=[1, k]).query(q % [1, k * .9999999], k=2, workers=2)
    gap = ((d[:, 1] - d[:, 0]) * S).reshape(S, S).astype(np.float32)
    tone = rng.uniform(-1, 1, len(pts))[idx[:, 0]].reshape(S, S)
    rough = noise(seed + 3, 34, 15, 2.6); fibre = noise(seed + 4, 95, 9, 3, 6); scale = noise(seed + 5, 30, 26, 3.2)
    ridge = ss(0, 44, gap + 5 * rough)
    split = (1 - ss(0, .13, abs(noise(seed + 6, 9, 24, 3.4)))) * ss(-.2, .9, noise(seed + 7, 7, 9, 4)) * ridge
    small = (1 - ss(0, .16, abs(noise(seed + 8, 26, 5, 4)))) * ridge
    m.h = 9.5 * ridge ** .75 + 1.0 * rough * ridge + .60 * fibre + .5 * scale * ridge + 1.1 * tone * ridge - 3.2 * split - 1.6 * small
    c = mix(rgb(52, 36, 25), rgb(112, 95, 77), ridge)
    c = mix(c, rgb(138, 126, 110), ss(.5, 1, ridge) * ss(-.5, 1.6, rough + scale * .5) * .55)
    c = c * (1 + .10 * fibre + .08 * tone + .06 * scale)[..., None]
    c = mix(c, rgb(38, 25, 17), np.clip(split * .75 + small * .4, 0, 1))
    moss = ss(.7, 1.9, noise(seed + 9, 6, 5, 2.4) + .5 * noise(seed + 10, 90, 90, 2)) * ss(.15, .6, ridge)
    mossy = rgb(82, 88, 46) * (1 + .22 * noise(seed + 11, 220, 220, 1.5, 30))[..., None]
    m.c = np.clip(mix(c, mossy, moss * .62), 0, 1)
    m.h += moss * .8
    m.r = .90 - .05 * ridge + .05 * moss
    return m


def log_top(m, seed=60):
    x, y = X - 505, Y - 520
    lo, mid = noise(seed, 3, 3, 4), noise(seed + 1, 12, 12, 3)
    sq = np.maximum(abs(X - 512), abs(Y - 512)); rd = np.hypot(x, y)
    r = mix(rd, (abs(x) ** 5 + abs(y) ** 5 + 1) ** .2, ss(90, 470, rd)) + lo * 10 + mid * 2.4
    ang = np.arctan2(y, x)
    ring = r / 17.5 + .5 * np.sin(r / 61.)
    f = ring - np.floor(ring)
    late = ss(.3, .9, f) * (1 - ss(.93, 1, f))
    fine = noise(seed + 2, 230, 230, 2, 30)
    rays = np.cos(ang * 95 + lo * 2) * ss(30, 160, rd)
    saw = at(noise(seed + 3, 3, 40, 4, 8), X * .9 + Y * .4, Y - X * .4)
    crack = np.zeros((S, S), np.float32)
    rng = np.random.default_rng(seed + 5)
    for i, a in enumerate(np.array([.4, 1.55, 2.5, 3.7, 4.6, 5.6]) + rng.uniform(-.2, .2, 6)):
        da = (ang - a - .10 * lo - .035 * mid + np.pi) % (2 * np.pi) - np.pi
        reach = [430, 250, 400, 300, 445, 210][i]
        wide = [9, 5, 7, 5, 8, 4][i] * np.clip(rd / 160, 0, 1.4) * (1 - ss(reach * .5, reach, rd))
        crack = np.maximum(crack, (1 - ss(.25, 1, abs(da) * rd / np.maximum(wide, .01))) * (abs(da) < 1) * (wide > .3))
    rot = 1 - ss(16, 44, rd + 5 * mid)
    h = 7 - .9 * (1 - late) + .30 * fine + .10 * saw + .10 * rays - 9 * crack - 4.5 * rot
    c = mix(rgb(150, 114, 76), rgb(98, 66, 41), late * .8)
    c = mix(c, rgb(84, 55, 35), (1 - ss(60, 330, rd)) * .55)           # dark heartwood
    c = c * (1 + .06 * fine + .025 * rays + .02 * saw + .06 * lo)[..., None]
    c = mix(c, rgb(26, 16, 11), np.clip(crack * .95 + rot * .7, 0, 1))
    b = bark(Mat(), seed + 20)
    edge = sq + noise(seed + 6, 14, 14, 3) * 5
    rim = ss(449, 457, edge)
    bast = np.exp(-((edge - 446) / 8) ** 2)
    c = mix(c, rgb(58, 34, 22), bast * .85)
    grey = noise(seed + 7, 26, 26, 2.4)
    outer = mix(rgb(60, 44, 32), rgb(116, 100, 82), ss(-1, 1.4, grey)) * (1 + .08 * fine)[..., None]
    m.h = mix(h - 3.5 * bast, 7.6 + 1.7 * grey + .5 * fine - 5 * ss(494, 512, edge), rim)
    m.c = np.clip(mix(c, outer, rim), 0, 1)
    m.r = mix(.80 - .08 * late, .9, rim)
    return m


def ashlar(m, seed, courses, whole=None):
    """Dressed stones: list of (top, bottom, [joints])."""
    h, c, r = stone(seed)
    wob = noise(seed + 30, 9, 9, 3) * 2.2 + noise(seed + 31, 60, 60, 2.4) * .8
    edge = np.full((S, S), 1e9, np.float32); tone = np.zeros((S, S), np.float32)
    rng = np.random.default_rng(seed)
    for top, bottom, cuts in courses:
        row = (Y >= top) & (Y < bottom)
        e = np.minimum(Y - top, bottom - Y)
        cuts = sorted(cuts)
        for j, cut in enumerate(cuts):
            nxt = cuts[(j + 1) % len(cuts)]
            wide = (nxt - cut) % S or S
            u = (X - cut) % S
            inside = row & (u < wide)
            edge = np.where(inside, np.minimum(e, np.minimum(u, wide - u)), edge)
            tone = np.where(inside, rng.uniform(-1, 1), tone)
    if whole is not None:                                              # carved from one piece
        edge = np.maximum(edge, np.clip((16 - whole) * 3, 0, 200)); tone = tone * ss(-10, 20, whole)
    edge = edge + wob
    chisel = noise(seed + 32, 60, 9, 3.5, 6) * ss(16, 40, edge)
    top = ss(3, 17, edge)
    m.h = 6 - 6.5 * (1 - top) + 2.2 * h + .30 * chisel + .5 * tone * top
    c = c * (1 + .10 * tone + .03 * chisel)[..., None]
    m.c = c * (1 - .62 * (1 - ss(1, 10, edge)) - .10 * (1 - ss(10, 46, edge)))[..., None]
    m.r = r
    return edge


def soot(m, amount, seed):
    n = np.clip(amount + .16 * noise(seed, 7, 9, 2.6) * (amount > .02), 0, 1)
    m.c = mix(m.c, m.c * .18 + rgb(7, 6, 6), n * .92)
    m.r = mix(m.r, .95, n)


def carve(m, d, w, depth, steps=2):
    """Cuts a moulded recess where d < 0; returns how deep the floor is."""
    p = moulding(d, w, depth, steps)
    m.h = m.h * (1 - .7 * ss(0, 6, -d)) + p + 6 * .7 * ss(0, 6, -d) * .5
    groove = np.exp(-((d - 7) / 3.2) ** 2)
    m.h -= 1.4 * groove
    m.c *= 1 - .40 * groove[..., None] - .30 * (1 - ss(0, w * steps * 1.6, abs(d + w * steps)))[..., None]


def furnace_side(m, seed=100):
    big = lancet(512, 474, 838, 316, 1.4)
    ashlar(m, seed, [(0, 178, [0, 610]), (178, 862, [0]), (862, S, [0, 380])], big)
    carve(m, big, 20, 9, 2)
    inside = big + 40
    # Tracery: two lights and a quatrefoil, the bars between them stand proud.
    holes = np.minimum(np.minimum(lancet(374, 620, 786, 100, 1.7), lancet(650, 620, 786, 100, 1.7)), foils(512, 334, 116, 4, np.pi / 4))
    for cx in (374, 650):
        holes = np.where(holes < 0, np.maximum(holes, -np.minimum(disc(cx - 106, 606, 27), disc(cx + 106, 606, 27))), holes)
    lit = np.maximum(holes, inside)
    m.h += np.where(inside < 0, moulding(lit, 15, 10.5, 2), 0)
    m.c *= 1 - .42 * ss(4, 30, -lit)[..., None]
    soot(m, .22 * ss(300, 0, Y) + .30 * ss(6, 34, -lit), seed + 50)
    return m


def furnace_top(m, seed=130):
    ring = disc(512, 512, 408)
    ashlar(m, seed, [(0, 512, [0, 512]), (512, S, [0, 512])], ring)
    carve(m, ring, 16, 6, 2)
    d = np.hypot(X - 512, Y - 512); a = np.arctan2(Y - 512, X - 512)
    petals = np.full((S, S), 1e9, np.float32)
    for i in range(8):
        t = i * np.pi / 4 + np.pi / 8
        px, py = (X - 512) * np.cos(t) + (Y - 512) * np.sin(t), -(X - 512) * np.sin(t) + (Y - 512) * np.cos(t)
        w = 86 * np.clip((px - 118) / 150, 0, 1) ** .75
        end = np.hypot(np.maximum(px - 268, 0), py) - 86
        petals = np.minimum(petals, np.where(px > 268, end, np.maximum(abs(py) - w, 118 - px)))
    hole = np.minimum(petals, foils(512, 512, 82, 4, 0))
    pit = ss(0, 10, -hole)
    m.h = m.h - 15 * pit
    soot(m, np.clip(.22 * (1 - ss(300, 520, d)) + .95 * pit, 0, 1), seed + 50)
    web = np.maximum(-(hole - 9), ring + 40)
    band(m, seed + 60, np.maximum(-(hole + 1), hole - 13), 1.5, 3.4, 6)
    for i in range(8):
        t = i * np.pi / 4
        stud(m, seed + 70 + i, 512 + np.cos(t) * 330, 512 + np.sin(t) * 330, 17, 1.5, 3.4)
    for x in (72, 952):
        for y in (72, 952): stud(m, seed + 80 + x % 7 + y % 5, x, y, 20, 6, 3.4)
    return m


def furnace_front(m, lit, seed=160):
    arch = lancet(512, 480, 842, 292, 1.35)
    door = box(512, 931, 232, 46, 8)
    ashlar(m, seed, [(0, 268, [512]), (268, 560, [512]), (560, 858, [512]), (858, S, [512])],
           np.minimum.reduce([arch - np.where(Y < 480, 78, 0), door - 14, disc(118, 150, 82), disc(906, 150, 82)]))
    # Voussoirs: joints of the arch point to its springing.
    a = np.arctan2(480 - Y, abs(X - 512) + 60)
    joints = abs(((a / .235) % 1) - .5) * .235 * np.hypot(X - 512, Y - 480)
    ringed = (arch > 0) & (arch < 78) & (Y < 480)
    rim = np.minimum(abs(arch - 78), np.where(ringed, .235 * np.hypot(X - 512, Y - 480) / 2 - joints, 1e9))
    m.h += np.where((arch > 0) & (arch < 84), 1.8 * ss(84, 72, arch), 0) - np.where((arch > -5) & (Y < 496) & (arch < 90), 3.8 * (1 - ss(1, 7, rim)), 0)
    m.c *= 1 - np.where((arch > -5) & (Y < 496) & (arch < 90), .5 * (1 - ss(1, 8, rim)), 0)[..., None]
    for cx in (118, 906):
        q = foils(cx, 150, 62, 4, np.pi / 4)
        carve(m, disc(cx, 150, 78), 8, 3, 1)
        m.h += moulding(q, 11, 6, 1); m.c *= 1 - .45 * ss(2, 16, -q)[..., None]
    carve(m, arch, 21, 15, 3)
    mouth = arch + 63
    deep = ss(0, 26, -mouth)
    floor = 760
    coal = noise(seed + 9, 26, 26, 3.2); lump = 1 - ss(0, .5, abs(noise(seed + 10, 17, 17, 3)))
    heap = ss(-40, 90, Y - floor + 70 * np.cos((X - 512) / 170) * -1 + 60 + 14 * coal)
    back = -21 * deep + 17 * heap * deep + (2.6 * coal - 3.5 * lump) * heap * deep
    m.h = m.h * (1 - deep) + back
    cc = rgb(26, 24, 25) * (1 + .3 * coal)[..., None]
    m.c = mix(m.c, cc, deep); m.r = mix(m.r, .9, deep)
    if lit:
        fx, fy = noise(seed + 11, 9, 5, 2.6), noise(seed + 12, 26, 13, 2.6)
        up = np.clip((floor + 40 - Y) / 470, 0, 1.3)
        fire = np.clip(1.3 - up * 1.25 + .30 * fx + .15 * fy - .9 * (abs(X - 512) / 300) ** 2.2, 0, 1.3) * (1 - .55 * heap)
        ember = np.clip(lump * 1.15 + .22 * coal, 0, 1.2) * heap
        heat = np.clip(np.maximum(fire, ember), 0, 1.25) * deep
        col = np.stack([ss(0, .42, heat), ss(.12, 1.05, heat) ** 1.25 * .93, ss(.55, 1.35, heat) ** 1.6 * .75], -1)
        m.c = mix(m.c, col, ss(.03, .22, heat)); m.m = np.where(deep > .4, ss(.05, .30, heat), m.m)
    # Portcullis.
    for x in range(312, 760, 80):
        bar = np.maximum(abs(X - x) - 9, mouth - 6)
        band(m, seed + 20 + x, bar, -6, 4.5, 8)
    for y in (430, 566, 702):
        band(m, seed + 30 + y, np.maximum(abs(Y - y) - 9, mouth - 6), -3.4, 3.6, 8)
        for x in range(312, 760, 80):
            if arch[y, x] < -70: stud(m, seed + x + y, x, y, 13, .2, 2.2)
    # Ash door.
    carve(m, door - 12, 10, 4, 1)
    band(m, seed + 70, door, 1.5, 3, 10)
    slits = np.minimum.reduce([lancet(x, 925, 950, 11, 2) for x in range(362, 663, 50)])
    m.h -= 9 * ss(0, 6, -slits); dark = ss(0, 5, -slits)
    m.c = mix(m.c, np.stack([ss(985, 905, Y) * 0 + .95, .22 + .45 * ss(925, 958, Y), .03 + .16 * ss(935, 960, Y)], -1) if lit else rgb(12, 11, 11), dark); m.m = mix(m.m, .95 if lit else 0., dark)
    for x in (300, 724): stud(m, seed + x, x, 931, 15, 4, 2.6)
    soot(m, np.where(arch > -63, .75 * ss(150, 0, np.maximum(arch, 0)) * ss(620, 200, Y) * ss(8, 40, arch + 63), 0) * (m.m < .1), seed + 50)
    if lit:                                                            # the warm rim of the mouth
        near = np.exp(-np.maximum(mouth, 0) / 30) * (mouth > -4) * (m.m < .45)
        m.c = mix(m.c, m.c * rgb(330, 215, 140), near * .6)
    return m


def corners(m, seed, base, size=190, w=46):
    for sx in (0, 1):
        for sy in (0, 1):
            x, y = (X if sx == 0 else S - X), (Y if sy == 0 else S - Y)
            arm = np.minimum(np.maximum(y - w, x - size), np.maximum(x - w, y - size))
            tip = np.minimum(np.maximum(abs(y - w / 2) + abs(x - size) * .8 - 34, 0 * x - 1), np.maximum(abs(x - w / 2) + abs(y - size) * .8 - 34, 0 * x - 1))
            curl = np.hypot(x - w, y - w) - 40
            band(m, seed + sx + 2 * sy, np.minimum(np.minimum(arm, tip), curl), base, 3.0, 8)
            for p, q in ((26, 26), (size - 50, 24), (24, size - 50)):
                stud(m, seed + 9 + p + q, p if sx == 0 else S - p, q if sy == 0 else S - q, 12, base + 2.4, 2.4)


def table_top(m, seed=200):
    planks(m, seed, 4, joints=None, nails=False)
    h, c, r = wood(seed + 60, X, Y + 90, .16); h2, c2, r2 = wood(seed + 70, Y, X + 50, .16)
    side = abs(X - 512) > abs(Y - 512)
    fr = box(512, 512, 432, 432) > 0
    put(m, fr.astype(np.float32), np.where(side, h2, h) * 1.2 + 1.2, np.where(side[..., None], c2, c), np.where(side, r2, r))
    e = np.minimum(abs(box(512, 512, 432, 432)), np.where(fr, abs(abs(X - 512) - abs(Y - 512)) * .7, 1e9))
    m.h -= 3.4 * (1 - ss(1, 8, e)); m.c *= 1 - .7 * (1 - ss(1, 8, e))[..., None]
    # Work marks before the inlay.
    rng = np.random.default_rng(seed)
    for i in range(34):
        x, y, t, l = rng.uniform(140, 880), rng.uniform(140, 880), rng.normal(.6, .5), rng.uniform(30, 130)
        d = segment(x, y, x + np.cos(t) * l, y + np.sin(t) * l, .6)
        k = np.exp(-(np.maximum(d, 0) / 1.5) ** 2) * .8
        m.h -= 1.5 * k; m.c = mix(m.c, rgb(46, 30, 20), k * .55)
    burn = np.exp(-((np.hypot(X - 700, Y - 330) + 10 * noise(seed + 5, 12) - 62) / 12) ** 2)
    m.c = mix(m.c, rgb(30, 19, 13), burn * .5)
    # Three by three grid of iron inlay with a quatrefoil in every field.
    grid = np.full((S, S), 1e9, np.float32)
    for t in (212, 412, 612, 812):
        grid = np.minimum(grid, np.minimum(box(t, 512, 7, 307), box(512, t, 307, 7)))
    for i in range(3):
        for j in range(3):
            q = foils(312 + i * 200, 312 + j * 200, 66, 4, np.pi / 4)
            if i == j == 1: q = np.minimum(abs(foils(512, 512, 84, 8, 0, .34)) - 3, disc(512, 512, 26))
            else: q = abs(q) - 4.5
            m.h -= 1.6 * np.exp(-((q - 3) / 3.5) ** 2)
            m.c *= 1 - .45 * np.exp(-((q - 2) / 4) ** 2)[..., None]
            grid = np.minimum(grid, q) if i == j == 1 else grid
    band(m, seed + 80, grid, -.6, 1.9, 4)
    for x in (212, 412, 612, 812):
        for y in (212, 412, 612, 812): stud(m, seed + x + y, x, y, 17, 0., 2.6)
    corners(m, seed + 300, 1.4)
    return m


def panel(m, seed):
    """Oak frame with a sunken board of upright planks."""
    planks(m, seed, 4, vertical=True, joints=None, nails=False, knots=False)
    m.h -= 5.5; m.c *= .74
    inner = box(512, 540, 422, 372)
    rails = inner > 0
    h, c, r = wood(seed + 60, X, Y + 90); h2, c2, r2 = wood(seed + 70, Y, X + 50)
    post = abs(X - 512) > 422
    put(m, rails.astype(np.float32), np.where(post, h2, h) * 1.2 + 1.4, np.where(post[..., None], c2, c), np.where(post, r2, r))
    e = np.where(rails, np.minimum(inner, np.where((Y < 168) | (Y > 912), abs(abs(X - 512) - 422), 1e9)), 1e9)
    e = np.minimum(e, np.minimum(np.minimum(X, S - X), np.minimum(Y, S - Y)) + 2)
    m.h -= 4 * (1 - ss(1, 13, e)); m.c *= 1 - .5 * (1 - ss(1, 9, e))[..., None]
    m.c *= 1 - .45 * (np.exp(np.minimum(inner, 0) / 26) * (inner <= 0))[..., None]
    for x in (45, 979):
        for y in (84, 968):
            d = disc(x, y, 14); m.h += 1.3 * ss(1, 8, -d); m.c = mix(m.c, m.c * .62, np.exp(-(d / 3) ** 2))   # oak pegs


def arcade(m, seed, centres, w, spring, bottom, high, r3):
    """Carved tracery that stands on the board; the lights stay open."""
    h, c, r = wood(seed, Y, X + 170, .02)
    lights = np.minimum.reduce([lancet(x, spring, bottom, w, 1.9) for x in centres])
    step = centres[1] - centres[0]
    for x in centres:
        cusp = np.minimum(disc(x - w * 1.02, spring - 12, w * .20), disc(x + w * 1.02, spring - 12, w * .20))
        lights = np.where(lights < 0, np.maximum(lights, -cusp), lights)
    for x in list(centres[:-1]):
        lights = np.minimum(lights, foils(x + step / 2, high, r3, 3, -np.pi / 2))
    for x in (centres[0] - step / 2 + w * .30, centres[-1] + step / 2 - w * .30):
        lights = np.minimum(lights, foils(x, high, r3 * .8, 3, -np.pi / 2))
    body = np.maximum(-lights, box(512, 540, 421, 371))
    prof = ss(0, 13, lights) + .28 * np.exp(-((lights - 20) / 5) ** 2) - .30 * np.exp(-((lights - 29) / 4) ** 2)
    mask = 1 - ss(-1.2, .8, body)
    m.c *= 1 - .45 * (np.exp(np.minimum(lights, 0) / 22) * (lights <= 0) * (box(512, 540, 422, 372) < 0))[..., None]
    put(m, mask, -4.5 + 5.6 * prof + 1.1 * h, c * (.62 + .42 * ss(0, 14, lights) + .20 * np.exp(-((lights - 14) / 5) ** 2))[..., None], r)


def table_side(m, seed=240):
    panel(m, seed)
    arcade(m, seed + 100, [231, 512, 793], 104, 480, 870, 262, 58)
    for i, x in enumerate((150, 512, 874)): stud(m, seed + i, x, 84, 19, 2, 3.4)
    return m


def table_front(m, seed=280):
    panel(m, seed)
    arcade(m, seed + 100, [301, 723], 176, 560, 872, 272, 66)
    # A hammer and a pair of tongs hang in the niches.
    h, c, r = wood(seed + 130, Y, X, -.12)
    handle = segment(301, 520, 301, 826, 14)
    m.c *= 1 - .5 * np.exp(-(np.maximum(segment(311, 530, 311, 830, 16), 0) / 12) ** 2)[..., None]
    put(m, 1 - ss(-1, .8, handle), -3 + 4.2 * np.sqrt(np.clip(-handle / 14, 0, 1)) + h * .7, c * rgb(275, 245, 205), r - .15)
    head = np.minimum(box(301, 520, 82, 31, 6), np.maximum(box(392, 520, 34, 40), abs(Y - 520) - (426 - X) * .9))
    band(m, seed + 140, head, -1.5, 5, 11)
    band(m, seed + 141, box(301, 566, 17, 8, 3), 1, 1.6, 4)
    for s in (-1, 1):
        arm = np.minimum(segment(723 + s * 44, 838, 723 + s * 8, 610, 9), segment(723 + s * 8, 610, 723 - s * 40, 545, 11))
        jaw = segment(723 - s * 40, 545, 723 - s * 7, 470, 11)
        band(m, seed + 150 + s, np.minimum(arm, jaw), -2 + s * .8, 3.6, 8)
    stud(m, seed + 160, 723, 612, 20, 1.8, 2.6)
    # Lock plate on the rail.
    plate = np.minimum(box(512, 84, 62, 42, 6), disc(512, 84, 54))
    band(m, seed + 170, plate, 2, 2.6, 7)
    key = np.minimum(disc(512, 74, 11), np.maximum(abs(X - 512) - 5, box(512, 92, 8, 20)))
    m.h -= 6 * ss(0, 4, -key); m.c = mix(m.c, rgb(10, 9, 9), ss(-1, 3, -key))
    for x in (150, 380, 644, 874): stud(m, seed + x, x, 84, 17, 2, 3.2)
    return m


def torch(m, seed=320):
    """The vanilla place of the torch: a column 128 wide from 384 down. The rest repeats, so mipmaps stay clean."""
    u = (X - 448) % 128
    h, c, r = wood(seed, Y, X, .10)
    round1 = np.sqrt(np.clip(1 - ((u - 64) / 70) ** 2, 0, 1))
    m.h = 3 * round1 + 1.4 * h; m.c = c * (.55 + .45 * round1)[..., None]; m.r = r
    char = ss(650, 420, Y + 26 * noise(seed + 1, 12))
    m.c = mix(m.c, rgb(20, 16, 15) * (1 + .25 * noise(seed + 2, 90, 60, 2))[..., None], char)
    for y in (576, 760, 968): band(m, seed + y, abs(Y - y) - 23, 2.4, 2.6, 6)
    for y in (576, 760, 968): stud(m, seed + y + 1, 512, y, 14, 4.6, 2.)
    t = ss(520, 400, Y + 14 * noise(seed + 3, 24))
    coal = ss(-.3, 1.2, noise(seed + 4, 26, 26, 3))
    hot = np.stack([.75 + .25 * coal, .20 + .62 * coal ** 1.3, .03 + .33 * coal ** 2.5], -1)
    m.c = mix(m.c, hot * np.stack([ss(0, .5, t), t ** 2, t ** 3], -1), ss(0, .35, t)); m.m = mix(m.m, 1., t)
    return m


def iron_plate(m, seed=350):
    m.h, m.c, m.r, m.m = iron(seed)
    m.h = m.h * 3; m.c *= 1.05
    return m


# ---------------------------------------------------------------- output
#        painter, depth of the relief in 1/1024 of a block (one unit of h), repeats at its edges
ALL = {
    "log_oak": lambda: bark(Mat()), "log_oak_top": lambda: log_top(Mat()), "planks_oak": lambda: planks(Mat()),
    "furnace_side": lambda: furnace_side(Mat()), "furnace_top": lambda: furnace_top(Mat()),
    "furnace_front_off": lambda: furnace_front(Mat(), False), "furnace_front_on": lambda: furnace_front(Mat(), True),
    "crafting_table_top": lambda: table_top(Mat()), "crafting_table_side": lambda: table_side(Mat()),
    "crafting_table_front": lambda: table_front(Mat()), "torch_on": lambda: torch(Mat()), "gothic_iron": lambda: iron_plate(Mat()),
}
ENDLESS = {"log_oak", "planks_oak", "gothic_iron", "torch_on"}
# Nothing but fine grain: half the size is enough for the colour.
SOFT = set("sand snow grass grass_side mycelium path dirt coarse podzol wool endstone sponge netherrack farmland soulsand clay plaster hay_side hay_top".split())
# Depth of the whole relief in blocks.
DEPTH = {"log_oak": .075, "log_oak_top": .045, "planks_oak": .040, "furnace_side": .10, "furnace_top": .09, "furnace_front_off": .13,
         "furnace_front_on": .13, "crafting_table_top": .045, "crafting_table_side": .06, "crafting_table_front": .06, "torch_on": .03, "gothic_iron": .02}


def finish(name, m):
    depth, endless = depth_of(name)
    wrap = "wrap" if endless else "nearest"
    g = lambda a, s: nd.gaussian_filter(a, s, mode=wrap)
    lo, hi = np.percentile(m.h, .15), np.percentile(m.h, 99.9)
    h = np.clip((m.h - lo) / max(hi - lo, 1e-6), 0, 1)
    px = h * (depth or .03) * S                                        # height in pixels: normals match the real depth
    grad = lambda ax: (np.roll(px, -1, ax) - np.roll(px, 1, ax)) / 2 if wrap == "wrap" else np.gradient(px, axis=ax)
    dx, dy = grad(1), grad(0)
    q = 1 / np.sqrt(dx * dx + dy * dy + 1)
    ao = np.ones((S, S), np.float32)
    for s, k in ((3, .10), (9, .055), (26, .028), (60, .013)):         # hollows of every size
        ao *= 1 / (1 + k * np.maximum(g(px, s) - px, 0))
    metal = np.clip(m.m, 0, 1)
    ao = mix(ao, 1., ss(.7, .85, metal))
    c = np.clip(m.c, 0, 1) * (.45 + .55 * ao)[..., None]
    half = lambda a: np.clip(a, 0, 1).reshape(S // 2, 2, S // 2, 2).mean((1, 3))
    def save(suffix, img, q, sub):
        Image.fromarray((img * 255 + .5).astype(np.uint8)).save(os.path.join(OUT, f"{name}_{suffix}.jpg"), quality=q, subsampling=sub, optimize=True, progressive=True)
    if len(c) == S and (depth == 0 or name in SOFT): c = np.clip(c, 0, 1).reshape(S // 2, 2, S // 2, 2, 3).mean((1, 3))
    save("c", c, 74 if len(c) < S else 62, 2)
    save("n", np.stack([half(.5 - dx * q * .5), half(.5 - dy * q * .5), half(m.r)], -1), 58, 0)
    save("m", np.stack([half(h), half(metal), half(getattr(m, "a", np.ones((S, S), np.float32)))], -1), 72, 0)
    np.save(os.path.join(MEANS, name), means(c, metal if len(c) == S else half(metal)))


def means(c, metal):
    """Average colour of the plain and of the tinted part, sRGB: pack.py turns wanted colours into factors with them."""
    k = ss(.05, .25, metal); lin = c ** 2.2
    f = lambda w: ((lin * w[..., None]).sum((0, 1)) / max(w.sum(), 1)) ** (1 / 2.2)
    return np.stack([f(1 - k), f(k), [k.mean()] * 3])


def depth_of(name):
    if name in DEPTH: return DEPTH[name], name in ENDLESS
    from machines import MACHINES, MORE
    return (MORE | MACHINES)[name][1], bool((MORE | MACHINES)[name][2])


def flame(frames=16, n=256):
    """Strip of frames, light on black: the alpha is made from the brightness when it is loaded."""
    rng = np.random.default_rng(7)
    def field(fx, fy, ft, p):
        kt, ky, kx = np.meshgrid(np.fft.fftfreq(frames, 1 / frames), np.fft.fftfreq(n, 1 / n), np.fft.rfftfreq(n, 1 / n), indexing="ij")
        a = (1 + (kx / fx) ** 2 + (ky / fy) ** 2 + (kt / ft) ** 2) ** (-p / 2); a[0, 0, 0] = 0
        f = np.fft.irfftn(np.fft.rfftn(rng.standard_normal((frames, n, n))) * a, (frames, n, n)); return (f / f.std()).astype(np.float32)
    A, B = field(3, 2.5, 1.6, 4), field(9, 5, 2.5, 3.4)
    y, x = np.mgrid[0:n, 0:n].astype(np.float32) / n
    out = []
    for i in range(frames):
        roll = lambda f, s: np.roll(f[i], -int(round(i * n * s / frames)), 0)
        a, b = roll(A, 1), roll(B, 2)
        up = 1 - y
        sway = (.050 * a + .022 * b) * up ** .9 * 1.5
        w = .30 * np.clip(up * 7, 0, 1) ** .5 * np.clip(1 - up / .97, 0, 1) ** .72 * (1 + .16 * a)
        d = 1 - abs(x - .5 + sway) / np.maximum(w, 1e-3)
        heat = np.clip(d * 1.5 + .16 * b - .12 * up, 0, 1.6) * (d > -.4)
        core = np.exp(-((x - .5 + sway * .6) / .085) ** 2) * np.exp(-((up - .07) / .10) ** 2)          # cooler, bluish root
        r, g, bl = ss(0, .22, heat), ss(.06, .95, heat) ** 1.15 * .95, ss(.55, 1.45, heat) ** 1.4 * .82
        c = np.stack([r, g, bl], -1)
        c = c * (1 - np.array([.35, .5, .1]) * core[..., None]) + core[..., None] * np.array([.0, .02, .20]) * (heat > .1)[..., None]
        out.append(np.clip(c, 0, 1))
    Image.fromarray((np.concatenate(out) * 255 + .5).astype(np.uint8)).save(os.path.join(OUT, "gothic_flame_c.jpg"), quality=90, subsampling=0, optimize=True)


def work(name):
    if name == "flame": flame()
    elif name in ALL: finish(name, ALL[name]())
    else:
        from machines import MACHINES, MORE
        finish(name, (MORE | MACHINES)[name][0](Mat()))
    return name


if __name__ == "__main__":
    from machines import MACHINES, MORE
    os.makedirs(OUT, exist_ok=True); os.makedirs(MEANS, exist_ok=True)
    from concurrent.futures import ProcessPoolExecutor, as_completed
    with ProcessPoolExecutor(int(os.environ.get("JOBS", 6))) as pool:
        jobs = {pool.submit(work, n): n for n in sys.argv[1:] or [*ALL, "flame", *MORE, *MACHINES]}
        for j in as_completed(jobs):
            try: print(j.result(), flush=True)
            except Exception as e: print("FAILED", jobs[j], repr(e), flush=True)
