"""python preview.py out.jpg names...: how the pictures look lit from the upper left."""
import sys, os, numpy as np
from PIL import Image
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../src/main/resources/assets/archaiclib/gothic")
def load(n, s): return np.asarray(Image.open(f"{D}/{n}_{s}.jpg"), np.float32) / 255
out = []
for n in sys.argv[2:]:
    c, nm, m = load(n, "c"), load(n, "n"), load(n, "m")
    x, y = nm[..., 0] * 2 - 1, nm[..., 1] * 2 - 1
    z = np.sqrt(np.clip(1 - x * x - y * y, .02, 1)); l = np.array([-.45, -.6, .66])
    d = np.clip(x * l[0] + y * l[1] + z * l[2], 0, 1); hz = l + [0, 0, 1]; hz /= np.linalg.norm(hz)
    sp = np.clip(x * hz[0] + y * hz[1] + z * hz[2], 0, 1) ** 40 * (1 - m[..., 1]) * .5
    glow = nm[..., 2] > .75
    lit = (c ** 2.2 * (d * 1.35 + .22)[..., None] * m[..., 2:3] + sp[..., None])
    out.append((np.clip(np.where(glow[..., None], c ** 2.2 * 1.2, lit), 0, 1) ** (1 / 2.2) * 255).astype(np.uint8))
k = int(np.ceil(len(out) / 2)) if len(out) > 3 else len(out)
while len(out) % k: out.append(out[-1] * 0)
Image.fromarray(np.concatenate([np.concatenate(out[i:i + k], 1) for i in range(0, len(out), k)])).resize((k * 640, len(out) // k * 640), 3).save(sys.argv[1], quality=90)
