"""The third part of the Gothic pack: faces of machines. The casing is the plain part (iron, see IRON), what shines or is
painted is the tinted part, so pack.py can give one face the colours of many machines, lit or not."""
from gothic import *
from blocks import *


# ---------------------------------------------------------------- tools
def start(m, seed, bright=1.):
    plate(m, seed); m.c = np.clip(m.c * bright, 0, 1); m.A = np.zeros((S, S), np.float32); return m


def done(m): m.m = np.clip(m.A, 0, 1); return m


def strap(m, seed, d, base, tall, bevel=8.): band(m, seed, d, base, tall, bevel); m.A = m.A * ss(-1, .8, d)


def nail(m, seed, x, y, r, base, tall): stud(m, seed, x, y, r, base, tall); m.A = m.A * ss(0, 1.5, disc(x, y, r * 1.05))


def sink(m, d, depth, w=14, dark=.55, steps=2): m.h += moulding(d, w, depth, steps); m.c *= 1 - dark * ss(2, 34, -d)[..., None]


def shine(m, d, seed, deep=-5., lo=.52, hi=.95, soft=60, v=None, rough=.14, k=1., wave=.07):
    """Lit glass where d < 0, brighter towards its middle."""
    a = 1 - ss(-1.5, 1, d); n = noise(seed, 7, 7, 3); t = lo + (hi - lo) * ss(0, soft, -d) if v is None else v
    t = np.clip(t + wave * n, 0, 1); m.h = mix(m.h, deep + 1.6 * ss(0, 24, -d) + .2 * n, a); m.c = mix(m.c, np.stack([t] * 3, -1), a); m.r = mix(m.r, rough, a); m.A = np.maximum(m.A * (1 - a), a * k)


def hollow(m, d, depth, w=30):
    k = ss(0, w, -d); m.h = m.h * (1 - k) - depth * k; m.c = mix(m.c, rgb(13, 12, 12), ss(0, w * .5, -d)); m.r = mix(m.r, .9, k); m.A = m.A * (1 - k)


def tl(a): return (X - 512) * np.cos(a) + (Y - 512) * np.sin(a), (Y - 512) * np.cos(a) - (X - 512) * np.sin(a)
def sq(cx, cy, w, h, r, t): return abs(box(cx, cy, w, h, r)) - t


# ---------------------------------------------------------------- casings
def m_side(m, seed=2000):
    """Blind tracery on boiler plate."""
    start(m, seed); w = np.minimum.reduce([lancet(338, 470, 812, 128, 1.7), lancet(686, 470, 812, 128, 1.7), foils(512, 268, 84, 4, np.pi / 4)])
    m.h += 2.6 * np.exp(-((w - 13) / 9) ** 2); sink(m, w, 9, 13, .45); i = np.minimum(lancet(338, 560, 770, 62, 1.7), lancet(686, 560, 770, 62, 1.7)); m.h += 4 * ss(0, 14, -i); m.c = np.clip(m.c * (1 + .30 * np.exp(-((i + 5) / 6) ** 2))[..., None], 0, 1)
    strap(m, seed + 3, box(512, 868, 372, 20, 4), -2, 4); [nail(m, seed + x, x, 868, 13, 1, 2.6) for x in (180, 346, 512, 678, 844)]
    return done(m)


def m_top(m, seed=2020):
    start(m, seed); d = np.hypot(X - 512, Y - 512); q = foils(512, 512, 236, 8, np.pi / 8, .30); sink(m, d - 344, 5, 12, .3)
    for i in range(4): p, n = tl(np.pi / 4 + i * np.pi / 2); strap(m, seed + i, np.maximum(abs(n) - 25, np.maximum(300 - p, p - 545)), -2, 4.5)
    strap(m, seed + 7, abs(d - 318) - 27, -2, 5, 10); sink(m, q, 9, 13, .5); strap(m, seed + 8, abs(foils(512, 512, 130, 4, 0, .52)) - 15, -8, 7)
    for i in range(8): nail(m, seed + 20 + i, 512 + 318 * np.cos(i * np.pi / 4), 512 + 318 * np.sin(i * np.pi / 4), 17, 3, 3)
    return done(m)


def m_vent(m, seed=2040):
    """Louvres."""
    start(m, seed); f = box(512, 512, 338, 338, 16); sink(m, f, 8, 12, .3); u = (Y - 174) / 676 * 9; t = u % 1; k = 1 - ss(-3, 1, f + 18)
    ih, ic, ir, _ = hammered(seed + 3, .52); m.h = mix(m.h, -15 + 13 * ss(.08, .86, t) * (1 - ss(.90, 1., t)) + ih, k); m.c = mix(m.c, np.clip(ic * (.12 + 1.0 * ss(.12, .8, t) * (1 - ss(.93, 1, t)))[..., None], 0, 1), k); m.r = mix(m.r, ir, k)
    strap(m, seed + 5, np.maximum(abs(X - 512) - 20, f), -1, 5); strap(m, seed + 6, sq(512, 512, 346, 346, 18, 18), 0, 4.5)
    for x in (166, 512, 858): [nail(m, seed + x + y, x, y, 16, 4, 3) for y in (166, 858)]
    return done(m)


# ---------------------------------------------------------------- fire, glass, wheels
def m_fire(m, seed=2100):
    """Fire box behind a grate; the fire keeps its own colours."""
    start(m, seed, .9); a = lancet(512, 430, 706, 268, 1.35); m.h += 3 * np.exp(-((a - 20) / 14) ** 2); sink(m, a, 14, 14, .6, 3); mouth = a + 40; deep = ss(0, 24, -mouth)
    coal, lump = noise(seed + 9, 26, 26, 3.2), 1 - ss(0, .5, abs(noise(seed + 10, 17, 17, 3))); heap = ss(-40, 80, Y - 640 + 14 * coal + 60 * np.cos((X - 512) / 160) * -1 + 40)
    m.h = m.h * (1 - deep) + (-21 + 15 * heap + (2.6 * coal - 3 * lump) * heap) * deep; up = np.clip((690 - Y) / 440, 0, 1.3)
    fire = np.clip(1.3 - up * 1.2 + .30 * noise(seed + 11, 9, 5, 2.6) + .15 * noise(seed + 12, 26, 13, 2.6) - .9 * (abs(X - 512) / 270) ** 2.2, 0, 1.3) * (1 - .5 * heap); heat = np.clip(np.maximum(fire, np.clip(lump * 1.15 + .22 * coal, 0, 1.2) * heap), .10, 1.25)
    m.c = mix(m.c, np.stack([ss(0, .42, heat), ss(.12, 1.05, heat) ** 1.25 * .93, ss(.55, 1.35, heat) ** 1.6 * .75], -1), deep); m.A = np.maximum(m.A, ss(.3, .6, deep)); m.r = mix(m.r, .7, deep)
    for x in range(332, 720, 90): strap(m, seed + x, np.maximum(abs(X - x) - 10, mouth - 6), -6, 4.5)
    for y in (430, 580): strap(m, seed + y, np.maximum(abs(Y - y) - 10, mouth - 6), -4, 4.5)
    dr = box(512, 852, 270, 60, 10); strap(m, seed + 70, dr, -2, 4.5, 12); h = sq(512, 858, 72, 14, 12, 9); strap(m, seed + 71, h, 3, 5); [nail(m, seed + x, x, 852, 15, 2, 3) for x in (282, 742)]
    return done(m)


def m_tubes(m, xs, seed=2140, r=62):
    """Glass vials in iron collars."""
    start(m, seed); f = box(512, 512, max(abs(x - 512) for x in xs) + r + 62, 344, 40); sink(m, f, 8, 12, .4)
    for i, x in enumerate(xs):
        d = segment(x, 300, x, 724, r); u = np.clip((X - x) / r, -1, 1); b = np.sqrt(1 - u * u); bub = ss(1.5, 2.2, noise(seed + 9 + i, 22, 22, 3)); v = .40 + .42 * b + .14 * np.exp(-((u + .45) / .13) ** 2) + .12 * bub
        m.c *= 1 - .5 * np.exp(-(np.maximum(d, 0) / 14) ** 2)[..., None]; shine(m, d, seed + i, -6, v=v, rough=.08, wave=.05); m.h += 11 * b * (d < 0)
        for y in (262, 512, 762): strap(m, seed + 20 + i * 7 + y, np.maximum(abs(Y - y) - 27, abs(X - x) - r - 15), 4, 5, 9); nail(m, seed + 30 + i + y, x, y, 14, 8, 3)
    return done(m)


def m_fan(m, seed=2180):
    start(m, seed); d = np.hypot(X - 512, Y - 512); a = np.arctan2(Y - 512, X - 512); hole = d - 318; hollow(m, hole, 20, 30); shine(m, d - 300, seed + 1, -19, v=.30 + .55 * ss(320, 60, d), wave=.05)
    f = ((a + d * .0016) / (np.pi / 4)) % 1; blade = np.maximum((abs(f - .40) - .31) * d * np.pi / 4, d - 296); ih, ic, ir, _ = hammered(seed + 2, .40); k = 1 - ss(-1, 1.2, blade); m.h = mix(m.h, -12 + 12 * f + ih, k)
    m.c = mix(m.c, np.clip(ic * (.45 + .95 * f)[..., None], 0, 1), k); m.r = mix(m.r, ir, k); m.A *= 1 - k
    strap(m, seed + 5, abs(d - 338) - 34, 0, 6, 11); strap(m, seed + 6, d - 84, -4, 8, 26); shine(m, d - 34, seed + 7, 5, .6, 1., 26)
    for i in range(12): nail(m, seed + 10 + i, 512 + 338 * np.cos(i * np.pi / 6), 512 + 338 * np.sin(i * np.pi / 6), 15, 5, 3)
    return done(m)


def m_ring(m, seed=2200):
    """Socket for a shaft."""
    start(m, seed); d = np.hypot(X - 512, Y - 512); q = foils(512, 512, 372, 8, np.pi / 8, .26); strap(m, seed + 1, q, -2, 4, 12); strap(m, seed + 2, abs(d - 236) - 46, 2, 7, 16); hollow(m, d - 188, 24, 40)
    strap(m, seed + 3, np.maximum(np.maximum(abs(X - 512), abs(Y - 512)) - 66, d - 82), -16, 9, 14); shine(m, abs(d - 142) - 11, seed + 4, -16, .5, .9, 10)
    for i in range(8): nail(m, seed + 10 + i, 512 + 326 * np.cos(i * np.pi / 4), 512 + 326 * np.sin(i * np.pi / 4), 19, 2, 4)
    return done(m)


def m_coil(m, seed=2220):
    """Square port: frames one in another with light between them."""
    start(m, seed); sink(m, box(512, 512, 316, 316, 20), 8, 12, .5); strap(m, seed + 1, sq(512, 512, 292, 292, 18, 32), -3, 7, 12)
    shine(m, sq(512, 512, 218, 218, 10, 34), seed + 2, -10, .55, .95, 26); strap(m, seed + 3, sq(512, 512, 152, 152, 8, 30), -6, 8, 12); shine(m, box(512, 512, 112, 112, 6), seed + 4, -11, .50, 1., 70); strap(m, seed + 5, np.maximum(foils(512, 512, 62, 4, np.pi / 4), -foils(512, 512, 30, 4, np.pi / 4)), -7, 6)
    for x in (220, 804): [nail(m, seed + x + y, x, y, 23, 2, 5) for y in (220, 804)]
    return done(m)


def m_check(m, seed=2240):
    """Glow behind a wrought grille."""
    start(m, seed); f = box(512, 512, 292, 292, 12); shine(m, f, seed + 1, -14, .45, 1., 260)
    for i in range(-2, 3): strap(m, seed + 5 + i, np.maximum(abs(X - 512 - i * 104) - 15, f), -8, 6); strap(m, seed + 15 + i, np.maximum(abs(Y - 512 - i * 104) - 15, f), -6, 6)
    for i in range(-2, 3): [nail(m, seed + 30 + i * 5 + j, 512 + i * 104, 512 + j * 104, 17, -1, 3) for j in range(-2, 3)]
    strap(m, seed + 40, sq(512, 512, 312, 312, 14, 32), 0, 6, 11); [nail(m, seed + x + y, x, y, 19, 5, 3) for x in (200, 512, 824) for y in (200, 512, 824) if (x, y) != (512, 512)]
    return done(m)


def m_sign(m, seed=2260):
    """The sign of radiation in enamel."""
    start(m, seed); d = np.hypot(X - 512, Y - 512); a = np.arctan2(Y - 512, X - 512); n = noise(seed + 1, 9, 9, 3); chip = ss(1.6, 2.1, noise(seed + 2, 24, 24, 3)); e = d - 346
    k = (1 - ss(-1.5, 1, e)) * (1 - chip); m.h = mix(m.h, 1.5 + .2 * n, k); m.c = mix(m.c, np.stack([.62 + .05 * n] * 3, -1), k); m.A = k * .30; m.r = mix(m.r, .22, k)
    leaf = np.maximum(np.maximum(d - 296, 104 - d), (abs(((a + np.pi / 2) / (2 * np.pi / 3)) % 1 - .5) - .25) * d * 2 * np.pi / 3); strap(m, seed + 3, np.minimum(leaf, d - 58), 2, 5, 10); strap(m, seed + 4, abs(d - 372) - 30, 0, 6, 11)
    for i in range(12): nail(m, seed + 10 + i, 512 + 372 * np.cos(i * np.pi / 6), 512 + 372 * np.sin(i * np.pi / 6), 15, 5, 3)
    return done(m)


def m_solar(m, seed=2280):
    """Panel of dark glass, leaded like a window: four lancets."""
    start(m, seed, .8); f = box(512, 512, 452, 452, 8); n = noise(seed + 1, 4, 4, 3); gx, gy = X % 256 - 128, Y % 256 - 128; idx = (np.floor(X / 256) + 4 * np.floor(Y / 256)).astype(int)
    v = .50 + .10 * per(seed + 2, idx) + .05 * n + .16 * ss(20, 0, abs((X * .8 + Y * .5) % 256 - 128)) + .06 * ss(3, 1, abs(X % 32 - 16)); k = 1 - ss(-1, 1, f); m.h = mix(m.h, -3 + .15 * n, k); m.c = mix(m.c, np.stack([v] * 3, -1), k); m.A = k * .30; m.r = mix(m.r, .07, k)
    lead = np.minimum(np.minimum(abs(gx), abs(gy)), 1e9); lead = np.minimum(np.minimum(abs(abs(gx) - 128), abs(abs(gy) - 128)) - 8, np.minimum(1e9, abs(foils(512, 512, 250, 4, np.pi / 4, .52)) - 8)); strap(m, seed + 3, np.maximum(lead, f), -2, 4, 6)
    strap(m, seed + 4, -f - 6, 1, 5, 11)
    for x in (256, 512, 768): [nail(m, seed + x + y, x, y, 16, 1, 3) for y in (256, 512, 768)]
    return done(m)


def m_press(m, seed=2300):
    """Two toothed jaws with something hot between them."""
    start(m, seed); f = box(512, 470, 336, 270, 26); hollow(m, f, 20, 26); shine(m, box(512, 470, 312, 96), seed + 1, -18, .55, 1., 90); z = abs((X - 512 + 48) % 96 - 48)
    ih, ic, ir, _ = hammered(seed + 2, .50)
    for s in (-1, 1): d = np.maximum(np.maximum((470 + s * (26 + z * 1.05) - Y) * -s * -1, abs(X - 512) - 306), -f * 0 + np.maximum(abs(Y - 470) - 244, f)) if s < 0 else np.maximum(np.maximum(470 + 26 + (48 - z) * 1.05 - Y, abs(X - 512) - 306), np.maximum(abs(Y - 470) - 244, f)); d = d if s > 0 else np.maximum(np.maximum(Y - (470 - 26 - (48 - z) * 1.05), abs(X - 512) - 306), f); strap(m, seed + 5 + s, d, -9, 9, 20)
    for x in (300, 724): strap(m, seed + x, np.maximum(abs(X - x) - 26, f), -1, 6, 12)
    strap(m, seed + 8, sq(512, 470, 348, 282, 30, 26), 0, 6, 10); strap(m, seed + 9, box(512, 862, 330, 34, 14), -2, 4); [nail(m, seed + x, x, 862, 18, 1, 4) for x in (232, 372, 512, 652, 792)]; [nail(m, seed + x + y, x, y, 17, 5, 3) for x in (176, 848) for y in (200, 470, 740)]
    return done(m)


def m_saw(m, seed=2330):
    start(m, seed); d = np.hypot(X - 512, Y - 512); a = np.arctan2(Y - 512, X - 512); hollow(m, d - 350, 16, 24); shine(m, abs(d - 326) - 16, seed + 1, -15, .5, .9, 14); t = (a / (2 * np.pi) * 26) % 1; e = d - (270 + 42 * t)
    ih, ic, ir, _ = hammered(seed + 2, .66); k = 1 - ss(-1, 1, e); swirl = noise(seed + 3, 2, 2, 3) * .02 + .05 * np.cos(a * 2 + 1) + .03 * np.sin(d / 3.1); m.h = mix(m.h, -5 + ih * .5, k); m.c = mix(m.c, np.clip(ic + swirl[..., None], 0, 1), k); m.r = mix(m.r, .22, k); m.A *= 1 - k
    slot = np.minimum.reduce([segment(512 + 120 * np.cos(t0), 512 + 120 * np.sin(t0), 512 + 205 * np.cos(t0 + .5), 512 + 205 * np.sin(t0 + .5), 13) for t0 in np.arange(5) * 2 * np.pi / 5]); hollow(m, slot, 14, 8)
    strap(m, seed + 5, foils(512, 512, 92, 6, 0, .36), -3, 7, 16); nail(m, seed + 6, 512, 512, 32, 5, 5); strap(m, seed + 7, np.maximum(abs(d - 372) - 28, -1e9), 0, 6, 11); [nail(m, seed + 10 + i, 512 + 372 * np.cos(i * np.pi / 4), 512 + 372 * np.sin(i * np.pi / 4), 17, 5, 3) for i in range(8)]
    return done(m)


def m_retort(m, seed=2360):
    """An alchemist's vessel in its niche."""
    start(m, seed); w = lancet(512, 440, 850, 330, 1.35); sink(m, w, 13, 14, .62, 3); pot = np.minimum(np.hypot((X - 512) / 1.12, Y - 640) - 168, np.maximum(abs(X - 512) - 46 - np.clip((Y - 470), 0, 60) * .5, abs(Y - 430) - 130))
    u = np.clip((X - 512) / 190, -1, 1); b = np.sqrt(1 - u * u); full = ss(520, 536, Y + 6 * noise(seed + 2, 5, 5, 3)); v = .24 + .16 * b + full * (.24 + .24 * b) + .22 * np.exp(-((np.hypot(X - 442, Y - 585) - 40) / 13) ** 2) * (X < 460); m.c *= 1 - .5 * np.exp(-(np.maximum(pot, 0) / 18) ** 2)[..., None]
    shine(m, pot, seed + 3, -10, v=v, rough=.06); m.h += 13 * np.sqrt(np.clip(-pot / 168, 0, 1)); strap(m, seed + 4, box(512, 322, 66, 26, 8), 0, 6); strap(m, seed + 5, box(512, 490, 70, 18, 6), 2, 5)
    for x in (322, 702): strap(m, seed + x, np.maximum(segment(x, 850, x, 640, 13), w), -8, 6)
    strap(m, seed + 7, np.maximum(abs(np.hypot((X - 512) / 1.12, Y - 640) - 178) - 11, 700 - Y), -2, 6); strap(m, seed + 8, box(512, 862, 340, 26, 6), -2, 5); [nail(m, seed + x, x, 862, 16, 2, 3) for x in (212, 412, 612, 812)]
    return done(m)


def m_window(m, seed=2390):
    """Three lancets with light behind them."""
    start(m, seed); xs = (276, 512, 748); w = np.minimum.reduce([lancet(x, 420 if x != 512 else 360, 820, 98, 1.8) for x in xs]); m.h += 3 * np.exp(-((w - 16) / 10) ** 2); sink(m, w, 9, 11, .4); shine(m, w + 16, seed + 1, -12, .44, .92, 70, wave=.10)
    for x in xs: strap(m, seed + x, np.maximum(abs(X - x) - 7, w), -9, 5, 6)
    for y in (470, 600, 730): strap(m, seed + y, np.maximum(abs(Y - y) - 7, w), -8, 5, 6)
    for x in (394, 630): q = foils(x, 236, 46, 4, np.pi / 4); sink(m, q, 7, 9, .3); shine(m, q + 8, seed + x, -9, .5, .9, 30)
    strap(m, seed + 7, box(512, 878, 360, 22, 6), -2, 5); [nail(m, seed + x, x, 878, 15, 2, 3) for x in (190, 394, 630, 834)]
    return done(m)


def m_screen(m, seed=2420):
    """A lit scrying glass above a row of keys."""
    start(m, seed); f = box(512, 392, 338, 226, 30); r = np.random.default_rng(seed); v = .20 + .05 * np.sin(Y / 2.6) + .10 * ss(330, 0, np.hypot(X - 512, (Y - 392) * 1.3))
    for i, y in enumerate(range(222, 570, 46)):
        x = 218.
        while x < 780:
            l = r.uniform(18, 110)
            if r.random() < .72: v = np.maximum(v, .92 * (1 - ss(-1, 3, segment(x, y, min(x + l, 800), y, 7))))
            x += l + 40
    shine(m, f, seed + 1, -9, v=v, rough=.06, wave=.02); strap(m, seed + 2, sq(512, 392, 360, 248, 40, 27), 0, 7, 13); [nail(m, seed + x + y, x, y, 18, 5, 4) for x in (152, 872) for y in (144, 392, 640)]
    sink(m, box(512, 806, 350, 92, 16), 6, 10, .5)
    for j, y in enumerate((772, 840)):
        for i in range(7): x = 212 + i * 100; strap(m, seed + 30 + i + 9 * j, box(x, y, 36, 24, 9), -4, 7, 10)
    shine(m, box(812, 840, 26, 14, 6), seed + 9, 4, .6, .95, 10)
    return done(m)


def m_rose(m, seed=2450):
    """A rose window that fills the face."""
    start(m, seed, .9); d = np.hypot(X - 512, Y - 512); a = np.arctan2(Y - 512, X - 512); shine(m, d - 410, seed + 1, -13, v=.44 + .5 * ss(420, 40, d), wave=.08); L = abs(d - 118) - 13
    for i in range(12): t = i * np.pi / 6; p, n = tl(t); L = np.minimum(L, np.maximum(abs(n) - 9, np.maximum(118 - p, p - 300)))
    for i in range(12): t = (i + .5) * np.pi / 6; L = np.minimum(L, abs(disc(512 + 306 * np.cos(t), 512 + 306 * np.sin(t), 76)) - 9)
    strap(m, seed + 3, np.maximum(L, d - 412), -8, 7, 8); strap(m, seed + 4, abs(d - 424) - 34, 0, 6, 12); strap(m, seed + 5, abs(foils(512, 512, 74, 6, 0, .4)) - 8, -8, 7, 7); [nail(m, seed + 10 + i, 512 + 424 * np.cos(i * np.pi / 8), 512 + 424 * np.sin(i * np.pi / 8), 15, 5, 3) for i in range(16)]
    return done(m)


def m_runes(m, seed=2480):
    """Channels of light cut into a dark plate, joined like a labyrinth."""
    start(m, seed, .8); L = np.minimum(abs(foils(512, 512, 300, 4, 0, .52)), abs(foils(512, 512, 214, 4, np.pi / 4, .52))); L = np.minimum(L, abs(np.hypot(X - 512, Y - 512) - 76))
    for i in range(4):
        p, n = tl(i * np.pi / 2); L = np.minimum(L, np.where(p > 76, np.where(p < 214, abs(n), 1e9), 1e9)); L = np.minimum(L, np.where(p > 300, abs(abs(n) - 0), 1e9)); L = np.minimum(L, np.where(p > 250, np.where(p < 470, abs(abs(n) - 236), 1e9), 1e9))
        p, n = tl(np.pi / 4 + i * np.pi / 2); L = np.minimum(L, np.where((p > 214) & (p < 520), abs(n), 1e9)); L = np.minimum(L, abs(np.hypot(p - 540, n) - 38))
    m.h += 3 * np.exp(-((L - 22) / 9) ** 2); m.c = np.clip(m.c * (1 + .25 * np.exp(-((L - 20) / 7) ** 2))[..., None], 0, 1); shine(m, L - 13, seed + 1, -8, .62, 1., 12); shine(m, np.hypot(X - 512, Y - 512) - 38, seed + 2, -6, .6, 1., 30)
    return done(m)


def m_arrows(m, seed=2510):
    """A hole with a fleur-de-lis on each side."""
    start(m, seed); strap(m, seed + 1, sq(512, 512, 118, 118, 12, 26), -2, 7, 12); hollow(m, box(512, 512, 94, 94, 6), 22, 26); L = np.full((S, S), 1e9, np.float32)
    for i in range(4):
        p, n = tl(i * np.pi / 2); q = p - 196; leaf = np.hypot(np.maximum(abs(n) - 0, 0) / (46 * np.clip(1 - q / 200, .02, 1)), 0) - 1; body = np.maximum(leaf * 40, np.maximum(-q, q - 196)); side = abs(np.hypot(q - 64, abs(n) - 70) - 44) - 13; side = np.maximum(side, abs(n) * -1 + 46); bar = np.maximum(abs(q - 26) - 13, abs(n) - 62); L = np.minimum(L, np.minimum(np.minimum(body, side), bar))
    m.c *= 1 - .45 * np.exp(-(np.maximum(L, 0) / 12) ** 2)[..., None]; shine(m, L, seed + 3, 3, .62, .95, 14)
    return done(m)


def m_cells(m, seed=2540):
    """Four accumulators in an iron cross."""
    start(m, seed, .75)
    for x in (268, 756):
        for y in (268, 756):
            a, c = abs(X - x), abs(Y - y); d = np.maximum(np.maximum(a, c), (a + c) * .72) - 164; t = np.maximum(np.maximum(a, c), (a + c) * .72) / 164; f = np.floor((np.arctan2(Y - y, X - x) + np.pi / 8) / (np.pi / 4)); v = np.where(t < .5, .84, .56 + .14 * np.sin(f * 1.9 + 1) + .30 * np.exp(-((t - .53) / .02) ** 2))
            shine(m, d, seed + x + y, -7, v=v, wave=.03); m.h += 9 * np.clip((1 - t) / .5, 0, 1) * (d < 0); strap(m, seed + x + 2 * y, abs(d - 16) - 18, -2, 7, 10)
    strap(m, seed + 5, np.minimum(np.maximum(abs(X - 512) - 40, -1e9), abs(Y - 512) - 40), 0, 6, 12); strap(m, seed + 6, (abs(X - 512) + abs(Y - 512)) * .707 - 104, 3, 7, 16); shine(m, np.hypot(X - 512, Y - 512) - 48, seed + 7, 7, .7, 1., 34); [nail(m, seed + i, *p, 20, 5, 4) for i, p in enumerate(((512, 90), (512, 934), (90, 512), (934, 512)))]
    return done(m)


def m_core(m, seed=2570):
    """A cut stone held by four claws."""
    start(m, seed); a, c = abs(X - 512), abs(Y - 512); o = np.maximum(np.maximum(a, c), (a + c) * .74); t = o / 268; f = np.floor((np.arctan2(Y - 512, X - 512) + np.pi / 8) / (np.pi / 4)); st = np.where(t > .76, .5, 0.)
    v = np.where(t < .52, .80 + .05 * np.sin((X + Y) / 60), .58 + .15 * np.sin(f * 1.9 + st * 5) + .24 * (np.exp(-((t - .52) / .013) ** 2) + np.exp(-((t - .76) / .013) ** 2))); strap(m, seed + 1, o - 330, -2, 5, 14); shine(m, o - 268, seed + 2, -4, v=v, wave=.03); m.h += 13 * np.clip((1 - t) / .48, 0, 1) * (o < 268)
    for i in range(4): p, n = tl(i * np.pi / 2); strap(m, seed + 5 + i, np.maximum(abs(n) - 40 + np.clip(330 - p, 0, 200) * .16, np.maximum(222 - p, p - 470)), 3, 8, 14); nail(m, seed + 10 + i, 512 + 372 * np.cos(i * np.pi / 2), 512 + 372 * np.sin(i * np.pi / 2), 20, 9, 4)
    return done(m)


def m_node(m, seed=2600, many=False):
    """Electrodes: one in the middle, or five."""
    start(m, seed); pts = [(512, 512, 1.)] if not many else [(512, 512, .72), *[(x, y, .72) for x in (262, 762) for y in (262, 762)]]; d = np.hypot(X - 512, Y - 512)
    if many: strap(m, seed + 1, np.maximum(np.minimum(abs(X - Y), abs(X + Y - S)) * .707 - 24, box(512, 512, 330, 330)), -2, 5)
    else:
        for i in range(4): p, n = tl(i * np.pi / 2); strap(m, seed + i, np.minimum(np.maximum(abs(n) - 30, np.maximum(150 - p, p - 400)), np.hypot(p - 372, abs(n) - 34) - 34), -2, 5, 11); nail(m, seed + 9 + i, 512 + 330 * np.cos(i * np.pi / 2), 512 + 330 * np.sin(i * np.pi / 2), 18, 3, 3)
    for i, (x, y, s) in enumerate(pts):
        r = np.hypot(X - x, Y - y) / s; strap(m, seed + 20 + i, r * s - 178 * s, -1, 6, 12); strap(m, seed + 30 + i, abs(r - 140) * s - 20 * s, 3, 6, 10); hollow(m, (r - 122) * s, 6, 16); shine(m, (r - 100) * s, seed + 40 + i, -2, .55, 1., 70 * s); m.h += 12 * np.sqrt(np.clip(1 - (r / 100) ** 2, 0, 1))
    return done(m)


# ---------------------------------------------------------------- furniture
def drawer(m, cells_, seed=2700):
    """Chest of drawers: boards with a moulding, an iron ring under each middle."""
    planks(m, seed, 4, joints=None, nails=False, knots=False); m.c *= .72; h, c, r = wood(seed + 60, X, Y + 90); fr = np.full((S, S), 1e9, np.float32)
    for (x, y, w, hh) in cells_: fr = np.minimum(fr, box(x, y, w, hh, 4))
    put(m, (fr > 0).astype(np.float32), 3.5 + h, c * .92, r); m.h -= 6 * np.exp(-((fr + 4) / 5) ** 2); m.c *= 1 - .65 * np.exp(-((fr + 3) / 8) ** 2)[..., None]
    p = np.exp(-((fr + 34) / 9) ** 2); m.h += 3 * p - 2 * np.exp(-((fr + 54) / 5) ** 2); m.c = np.clip(m.c * (1 + .28 * p - .35 * np.exp(-((fr + 54) / 6) ** 2))[..., None], 0, 1)
    for i, (x, y, w, hh) in enumerate(cells_):
        z = 1. if hh > 300 else .72; yy = y + hh - 70 * z; band(m, seed + 5 + i, foils(x, yy, 40 * z, 4, np.pi / 4), 1, 3); band(m, seed + 9 + i, np.maximum(abs(np.hypot(X - x, Y - yy - 6) - 27 * z) - 6 * z, -(Y - yy + 4)), 4, 4, 5)
    [stud(m, seed + x + y, x, y, 15, 4, 3) for x in (30, 994) for y in (30, 512, 994)]
    return m


def coffer(m, seed=2730):
    """Front of an iron bound chest."""
    planks(m, seed, 4, joints=None, nails=False); f = box(512, 512, 446, 446); band(m, seed + 1, -f, 2, 4, 11); g = np.exp(-((Y - 380) / 7) ** 2); m.h -= 6 * g; m.c *= 1 - .7 * g[..., None]
    for x in (256, 768): band(m, seed + x, np.maximum(abs(X - x) - 38, f), 1, 4, 9); [stud(m, seed + x + y, x, y, 17, 5, 3) for y in (160, 300, 470, 640, 820)]
    band(m, seed + 5, np.minimum(box(512, 400, 92, 74, 10), foils(512, 480, 82, 3, np.pi / 2)), 3, 5, 12); key = np.minimum(disc(512, 420, 17), np.maximum(abs(X - 512) - 8, box(512, 448, 12, 30))); m.h -= 7 * ss(0, 5, -key); m.c = mix(m.c, rgb(8, 8, 8), ss(-1, 3, -key)); [stud(m, seed + x, x, 356, 12, 8, 3) for x in (446, 578)]; [stud(m, seed + x + y, x, y, 19, 6, 3) for x in (34, 512, 990) for y in (34, 990)]
    return m


def tapped(m, seed=2760):
    """Bark of a rubber tree with a cut; the resin is the tinted part."""
    shingle(m, 1120); e = np.hypot((X - 512) / 116, (Y - 512) / 190) + .05 * noise(seed, 9, 9, 3); rim = np.exp(-((e - 1.08) / .10) ** 2); m.h += 5 * rim; m.c = np.clip(mix(m.c, rgb(126, 88, 54), rim * .7), 0, 1); k = ss(1.0, .84, e); n = noise(seed + 1, 9, 5, 3); m.h = mix(m.h, 2 + 5 * ss(1, .3, e) + n, k)
    v = .55 + .30 * ss(1, .2, e) + .06 * n + .25 * np.exp(-(np.hypot(X - 476, Y - 440) / 26) ** 2); m.c = np.clip(mix(m.c, np.stack([v] * 3, -1), k), 0, 1); m.r = mix(m.r, .10, k); m.m = k * .3
    return m


def glazed(m, seed=2790):
    """One quarter of a rosette: four of these tiles make it whole."""
    e = np.minimum(np.minimum(X, S - X), np.minimum(Y, S - Y)); d, a = np.hypot(X - S, Y - S), np.arctan2(S - Y, S - X); n = noise(seed, 5, 5, 3); cr = 1 - ss(0, .03, abs(noise(seed + 1, 12, 12, 2.6))); up = ss(4, 14, e + noise(seed + 2, 16, 16, 3))
    pat = np.minimum.reduce([abs(d - 880) - 34, abs(d - 300) - 26, disc(150, 150, 74)]); pet = np.full((S, S), 1e9, np.float32)
    for i in range(3): t = np.pi / 12 + i * np.pi / 6; p, q = (S - X) * np.cos(t) + (S - Y) * np.sin(t), -(S - X) * np.sin(t) + (S - Y) * np.cos(t); w = 104 * np.clip(np.sin(np.pi * np.clip((p - 350) / 470, 0, 1)), 0, 1) ** .8; pet = np.minimum(pet, np.where((p > 350) & (p < 820), abs(q) - w, 1e9))
    pat = np.minimum(pat, np.maximum(pet, -(pet + 46))); pat = np.minimum(pat, pet + 74); pat = np.minimum(pat, disc(S, S, 150)); k = (1 - ss(-2, 2, pat)) * up; v = .56 + .04 * n; m.h = 4 * up + 1.2 * k + .3 * n - .3 * cr; m.c = np.clip(np.stack([v] * 3, -1) * (1 - .10 * cr)[..., None] * (1 - .25 * np.exp(-((pat - 3) / 4) ** 2))[..., None], 0, 1); m.c = mix(rgb(60, 56, 52), m.c, up); m.m = k * .3; m.r = mix(.9, .14, up)
    return m


def altar(m, seed=2820):
    """Top of the enchanting table: a crimson cloth with a golden rose on obsidian."""
    glassrock(m, 720); f = box(512, 512, 366, 366, 6); o = Mat(); weave(o, seed, 40); k = 1 - ss(-1, 1, f + 3 * noise(seed + 1, 20, 20, 3)); m.c *= 1 - .5 * np.exp(-(np.maximum(f, 0) / 14) ** 2)[..., None]; m.h = mix(m.h, 5 + o.h * .5, k); m.c = mix(m.c, o.c * rgb(236, 40, 36) * 1.1, k); m.r = mix(m.r, .95, k); d = np.hypot(X - 512, Y - 512)
    g = np.minimum.reduce([abs(f + 34) - 9, abs(d - 250) - 9, abs(foils(512, 512, 214, 8, np.pi / 8, .3)) - 8, abs(foils(512, 512, 110, 4, 0, .52)) - 8]); q = 1 - ss(-1, 1, g); th = .5 + .5 * np.sin((X + Y) / 4); m.h = mix(m.h, 8 + th, q); m.c = np.clip(mix(m.c, rgb(206, 156, 66) * (.7 + .4 * th)[..., None], q), 0, 1); m.r = mix(m.r, .4, q)
    for x in (92, 932):
        for y in (92, 932): c0 = (abs(X - x) + abs(Y - y)) * .75; z = 1 - ss(56, 59, c0); band(m, seed + x + y, abs(c0 - 66) - 10, 3, 5); m.h = mix(m.h, 6 + 8 * np.clip(1 - c0 / 58, 0, 1), z); m.c = np.clip(mix(m.c, rgb(70, 196, 190) * (.7 + .3 * np.sign(X - x) * np.sign(Y - y))[..., None], z), 0, 1); m.r = mix(m.r, .08, z)
    m.m *= 0
    return m


def truss(m, timber, seed=2850):
    """Scaffold: a braced frame that one can look through."""
    m.a = np.zeros((S, S), np.float32); br = np.minimum(abs(X - Y), abs(X + Y - S)) * .707 - (40 if timber else 26); fr = -box(512, 512, 512 - (92 if timber else 62), 512 - (92 if timber else 62))
    for i, d in enumerate((br, fr)):
        if timber: h, c, r = wood(seed + 7 * i, X if i else (X + Y) * .707, Y + 90 if i else (Y - X) * .707); k = 1 - ss(-1, 1, d); m.c *= 1 - .5 * np.exp(-(np.maximum(d, 0) / 14) ** 2)[..., None]; put(m, k, 3 * i + 4 * ss(0, 16, -d) + h, c * (.6 + .5 * ss(0, 18, -d))[..., None], r)
        else: ih, ic, ir, im = hammered(seed + 7 * i); k = 1 - ss(-1, 1, d); m.c *= 1 - .5 * np.exp(-(np.maximum(d, 0) / 14) ** 2)[..., None]; put(m, k, 3 * i + 4 * ss(0, 14, -d) + ih, ic * (.6 + .5 * ss(0, 14, -d))[..., None], ir, .5)
        m.a = np.maximum(m.a, k)
    for p in ((512, 512), (46, 46), (978, 46), (46, 978), (978, 978)): (stud if not timber else stud)(m, seed + p[0], *p, 30, 8, 5)
    if timber: m.m *= 0
    return m


IRON = set("m_side m_top m_vent m_fire m_tube m_tubes m_tubes3 m_fan m_ring m_coil m_check m_sign m_solar m_press m_saw m_retort m_window m_screen m_rose m_runes m_arrows m_cells m_core m_node m_nodes".split())
MACHINES = {
    "m_side": (lambda m: m_side(m), .05, 0), "m_top": (lambda m: m_top(m), .05, 0), "m_vent": (lambda m: m_vent(m), .07, 0), "m_fire": (lambda m: m_fire(m), .11, 0),
    "m_tube": (lambda m: m_tubes(m, [512], 2140, 74), .08, 0), "m_tubes": (lambda m: m_tubes(m, [380, 644], 2150, 66), .08, 0), "m_tubes3": (lambda m: m_tubes(m, [272, 512, 752], 2160, 74), .08, 0),
    "m_fan": (lambda m: m_fan(m), .10, 0), "m_ring": (lambda m: m_ring(m), .11, 0), "m_coil": (lambda m: m_coil(m), .08, 0), "m_check": (lambda m: m_check(m), .08, 0), "m_sign": (lambda m: m_sign(m), .05, 0), "m_solar": (lambda m: m_solar(m), .035, 0),
    "m_press": (lambda m: m_press(m), .10, 0), "m_saw": (lambda m: m_saw(m), .08, 0), "m_retort": (lambda m: m_retort(m), .10, 0), "m_window": (lambda m: m_window(m), .08, 0), "m_screen": (lambda m: m_screen(m), .07, 0), "m_rose": (lambda m: m_rose(m), .08, 0),
    "m_runes": (lambda m: m_runes(m), .05, 0), "m_arrows": (lambda m: m_arrows(m), .09, 0), "m_cells": (lambda m: m_cells(m), .08, 0), "m_core": (lambda m: m_core(m), .09, 0), "m_node": (lambda m: m_node(m), .08, 0), "m_nodes": (lambda m: m_node(m, 2620, True), .08, 0),
    "drawer1": (lambda m: drawer(m, [(512, 512, 448, 448)]), .05, 0), "drawer2": (lambda m: drawer(m, [(512, 272, 448, 208), (512, 752, 448, 208)], 2710), .05, 0), "drawer4": (lambda m: drawer(m, [(x, y, 208, 208) for x in (272, 752) for y in (272, 752)], 2720), .05, 0),
    "coffer": (lambda m: coffer(m), .06, 0), "bark_tap": (lambda m: tapped(m), .085, 0), "glazed": (lambda m: glazed(m), .02, 0), "altar": (lambda m: altar(m), .05, 0), "truss": (lambda m: truss(m, False), 0, 0), "truss_wood": (lambda m: truss(m, True), 0, 0),
}
