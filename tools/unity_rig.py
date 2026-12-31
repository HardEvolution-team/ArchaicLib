"""Unity 2018 prefab or scene hierarchy (AssetRipper YAML) -> .rig for modern.model.UnityRig. Requires NumPy.

A rig keeps the mesh once; clips are bone matrices, so rigid parts (one bone) and skinned meshes go the same way.
Curves are evaluated as Unity does: cubic Hermite with the slopes of the keys, Euler order ZXY.
"""
import gzip, io, json, re, struct
from pathlib import Path
import numpy as np

SIZE = [4, 2, 1, 1, 2, 2, 1, 1, 2, 2, 4, 4]
KEYS = ('Position', 'Rotation', 'Scale')

def vector(s):
    return np.array([float(x.split(':')[1]) for x in s.strip('{}').split(',')])

def matrix(pos, q, scale):
    n = np.linalg.norm(q)
    x, y, z, w = q / n if n else (0, 0, 0, 1)
    m = np.eye(4)
    m[:3, :3] = np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)],
                          [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)],
                          [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]]) * scale
    m[:3, 3] = pos
    return m

def euler(v):
    """Degrees to a quaternion, Unity order: Z, then X, then Y."""
    (sx, sy, sz), (cx, cy, cz) = np.sin(np.radians(v) / 2), np.cos(np.radians(v) / 2)
    return np.array([cy*sx*cz + sy*cx*sz, sy*cx*cz - cy*sx*sz, cy*cx*sz - sy*sx*cz, cy*cx*cz + sy*sx*sz])

def hermite(keys, t):
    times = [k[0] for k in keys]
    if t <= times[0]: return keys[0][1]
    if t >= times[-1]: return keys[-1][1]
    i = int(np.searchsorted(times, t, side='right')) - 1
    (a, va, _, out), (b, vb, slope, _) = keys[i], keys[i+1]
    d = b - a; s = (t - a) / d
    smooth = (2*s**3-3*s*s+1)*va + (s**3-2*s*s+s)*d*np.nan_to_num(out, posinf=0, neginf=0) \
        + (3*s*s-2*s**3)*vb + (s**3-s*s)*d*np.nan_to_num(slope, posinf=0, neginf=0)
    return np.where(np.isfinite(out) & np.isfinite(slope), smooth, va)  # infinite slope: step

class Clip:
    def __init__(self, text):
        self.curves = {}   # (path, key) -> keys
        self.enabled = {}  # path -> keys of m_Enabled
        def section(name):
            m = re.search(r'\n  m_' + name + r': *\n((?:  [- ] .*\n)*)', text)
            return m[1].split('  - curve:')[1:] if m else []
        number = r'(\{[^}]*\}|[-+.\deEInfity]+)'
        def keys(block, read):
            return [(float(t), read(v), read(a), read(b)) for t, v, a, b in
                    re.findall(r'time: (\S+)\s+value: ' + number + r'\s+inSlope: ' + number + r'\s+outSlope: ' + number, block)]
        for name, key in [('PositionCurves', 'Position'), ('RotationCurves', 'Rotation'), ('EulerCurves', 'Euler'), ('ScaleCurves', 'Scale')]:
            for block in section(name):
                k = keys(block, vector)
                if k: self.curves[re.search(r'\n    path: ?(.*)', block)[1].strip(), key] = k
        for block in section('FloatCurves'):
            if re.search(r'attribute: m_Enabled', block):
                self.enabled[re.search(r'\n    path: ?(.*)', block)[1].strip()] = keys(block, float)
        every = list(self.curves.values()) + list(self.enabled.values())
        self.length = max((k[-1][0] for k in every), default=0)
        self.loop = 'm_LoopTime: 1' in text

    def local(self, path, rest, t):
        value = dict(rest)
        for key in KEYS:
            if (path, key) in self.curves: value[key] = hermite(self.curves[path, key], t)
        if (path, 'Euler') in self.curves: value['Rotation'] = euler(hermite(self.curves[path, 'Euler'], t))
        return matrix(*(value[k] for k in KEYS))

class Assets:
    """The exported Assets folder with a guid index of the kinds a rig can name."""
    FOLDERS = ['Mesh', 'Material', 'Texture2D', 'Resources', 'AnimationClip', 'AnimatorController']
    def __init__(self, root, cache, flat=False):
        self.root, cache = Path(root), Path(cache)
        if cache.exists(): self.index = json.loads(cache.read_text())
        else:
            self.index = {}
            for folder in ([''] if flat else self.FOLDERS):
                for meta in (self.root/folder).rglob('*.meta'):
                    with meta.open('rb') as src: m = re.search(rb'guid: (\w+)', src.read(200))
                    if m: self.index[m[1].decode()] = str(meta.with_suffix('').relative_to(self.root))
            cache.parent.mkdir(parents=True, exist_ok=True)
            cache.write_text(json.dumps(self.index))
        self.meshes = {}
    def path(self, guid): return self.root/self.index[guid] if guid in self.index else None
    def text(self, guid): return self.path(guid).read_text('utf8')
    def mesh(self, guid):
        if guid not in self.meshes: self.meshes[guid] = Mesh(self.text(guid)) if self.path(guid) else None
        return self.meshes[guid]

class Mesh:
    def __init__(self, s):
        n = self.count = int(re.search(r'm_VertexCount: (\d+)', s)[1])
        raw = bytes.fromhex(re.search(r'_typelessdata: (\w*)', s)[1])
        channels = [list(map(int, r)) for r in re.findall(r'- stream: (\d+)\s+offset: (\d+)\s+format: (\d+)\s+dimension: (\d+)', s)]
        stride = [0] * 16
        for channel in channels: channel[3] &= 15  # Unity 2022: flags in upper nibble
        for st, off, f, d in channels:
            if d: stride[st] = max(stride[st], off + d * SIZE[f])
        def array(i, integer=False):
            if i >= len(channels) or not channels[i][3]: return None
            st, off, f, d = channels[i]
            kind = ('<u4' if f in (10, 11) else '<u2' if f in (8, 9) else 'u1') if integer else {0: '<f4', 1: '<f2'}[f]
            return np.nan_to_num(np.ndarray((n, d), kind, raw, sum((v*n+15) & ~15 for v in stride[:st]) + off, (stride[st], SIZE[f])).astype('f8'))
        self.pos = array(0)[:, :3]
        normal, uv = array(1), array(4)
        self.uv = np.zeros((n, 2)) if uv is None else np.column_stack((uv[:, 0], 1 - uv[:, 1]))
        self.weights, self.ids = np.zeros((n, 4)), np.zeros((n, 4), int)
        w, ids = array(12), array(13, True)
        if w is not None: self.weights[:, :w.shape[1]] = w
        else: self.weights[:, 0] = 1
        if ids is not None: self.ids[:, :ids.shape[1]] = ids
        width = '<u2' if 'm_IndexFormat: 0' in s else '<u4'
        index = np.frombuffer(bytes.fromhex(re.search(r'm_IndexBuffer: (\w*)', s)[1]), width)
        self.parts = []
        for first, count, topology, base in re.findall(r'firstByte: (\d+)\s+indexCount: (\d+)\s+topology: (\d+)\s+baseVertex: (\d+)', s):
            i = int(first) // int(width[2])
            self.parts.append(index[i:i+int(count)].astype(int) + int(base) if topology == '0' else np.zeros(0, int))
        if normal is not None: self.normal = normal[:, :3]
        else:
            self.normal = np.zeros((n, 3))
            for p in self.parts:
                t = p.reshape(-1, 3); face = np.cross(self.pos[t[:, 1]] - self.pos[t[:, 0]], self.pos[t[:, 2]] - self.pos[t[:, 0]])
                for c in range(3): np.add.at(self.normal, t[:, c], face)
        bind = re.search(r'\n  m_BindPose:(.*?)\n  m_BoneNameHashes', s, re.S)
        self.bind = np.array([float(x) for x in re.findall(r'e\d\d: (\S+)', bind[1])]).reshape(-1, 4, 4) if bind else np.zeros((0, 4, 4))

class Tree:
    """Objects of one YAML file."""
    def __init__(self, text):
        self.names, self.nodes, self.of, self.renderers, self.filters, self.active, self.animators = {}, {}, {}, [], {}, {}, {}
        for m in re.finditer(r'--- !u!(1|4|23|33|95|137) &(\d+)\n(.*?)(?=\n--- !u!|\Z)', text, re.S):
            kind, uid, p = m.groups(); p += '\n'
            if kind == '1':
                self.names[uid] = re.search(r'\n  m_Name: ?(.*)', p)[1]
                self.active[uid] = 'm_IsActive: 1' in p
                continue
            obj = re.search(r'm_GameObject: \{fileID: (\d+)', p)
            if not obj: continue
            obj = obj[1]
            if kind == '4':
                self.of[obj] = uid
                self.nodes[uid] = (re.search(r'm_Father: \{fileID: (\d+)', p)[1], obj,
                                   {k: vector(re.search(r'm_Local' + k + r': (\{.*\})', p)[1]) for k in KEYS})
            elif kind == '33': self.filters[obj] = (re.search(r'm_Mesh: .*guid: (\w+)', p) or [0, None])[1]
            elif kind == '95': self.animators[obj] = (re.search(r'm_Controller: .*guid: (\w+)', p) or [0, None])[1]
            else:
                mats = re.findall(r'  - \{.*?(?:guid: (\w+).*)?\}', p.split('m_Materials:')[1].split('\n  m_')[0])
                bones = re.search(r'm_Bones:\n((?:  - \{.*\}\n)*)', p)
                self.renderers.append((obj, 'm_Enabled: 1' in p, mats,
                                       (re.search(r'm_Mesh: .*guid: (\w+)', p) or [0, None])[1] if kind == '137' else None,
                                       re.findall(r'fileID: (\d+)', bones[1]) if bones else []))

    def find(self, path, root):
        """Transform by its path below root."""
        for name in filter(None, path.split('/')):
            root = next(u for u, (parent, obj, _) in self.nodes.items() if parent == root and self.names[obj] == name)
        return root

    def chain(self, uid, root):
        out = []
        while uid != root:
            if uid not in self.nodes: return None
            out.append(uid); uid = self.nodes[uid][0]
        return out[::-1]

    def world(self, uid, root, base, clip=None, t=0, animator=None):
        """Matrix of uid below root. Clip paths start at animator (default root)."""
        animator = animator or root
        m, path = base, '' if animator == root else None
        if path == '' and clip: m = m @ clip.local('', {'Position': np.zeros(3), 'Rotation': np.array([0, 0, 0, 1.]), 'Scale': np.ones(3)}, t) \
            if any((('', k) in clip.curves) for k in (*KEYS, 'Euler')) else m
        for u in self.chain(uid, root):
            _, obj, rest = self.nodes[u]
            if path is not None: path = (path + '/' + self.names[obj]).lstrip('/')
            elif u == animator: path = ''
            m = m @ (clip.local(path, rest, t) if clip and path is not None else matrix(*(rest[k] for k in KEYS)))
        return m

    def shown(self, uid, root):
        return all(self.active[self.nodes[u][1]] for u in self.chain(uid, root))

def material(assets, guid, textures):
    """[texture, colour, emission, mode]: 0 opaque, 1 cutout, 2 blend, 3 add."""
    path = assets.path(guid)
    if not path: return None
    s = path.read_text('utf8')
    def tex(name):
        m = re.search(name + r':\s+m_Texture: \{.*?guid: (\w+)', s)
        return assets.path(m[1]) if m and assets.path(m[1]) else None
    def rgba(name, default):
        m = re.search(r'\n      ' + name + r': (\{.*\})', s)
        return list(vector(m[1])) if m else default
    image = tex('_MainTex')
    shader = int(re.search(r'm_Shader: \{fileID: (-?\d+)', s)[1])
    if shader == 10755: return textures(None), [0, 0, 0, 1.], rgba('_Color', [1] * 4)[:3], 0  # Unlit/Color
    if not image: return None
    mode = int(float((re.search(r'_Mode: (\S+)', s) or [0, 0])[1]))
    if shader in (200, 202, 203):  # Particles/Additive, Alpha Blended: 2 * tint * texture, unlit
        c = np.array(rgba('_TintColor', [.5] * 4)) * 2
        return textures(image), [0, 0, 0, float(min(1, c[3]))], list(c[:3]), 3 if shader == 200 else 2
    lit = '_EMISSION' in (re.search(r'm_ShaderKeywords: ?(.*)', s) or [None, s])[1]
    return textures(image), rgba('_Color', [1] * 4), rgba('_EmissionColor', [0] * 4)[:3] if lit else [0, 0, 0], min(mode, 2)

def write(path, assets, tree, root, base, clips, textures, keep=None, anchors=(), extent=None, resolve=None):
    """clips: [(name, Clip or None, speed, animator uid or None)]. Clip None: rest pose, one frame.
    keep(uid) picks renderers. anchors: transforms added as bones without a mesh. Returns a summary."""
    mats, bones, matkey = [], [], {}
    V, N, U, W, B, parts, count, shown = [], [], [], [], [], [], 0, []
    for obj, enabled, guids, skinmesh, skinbones in tree.renderers:
        uid = tree.of.get(obj)
        if uid is None or tree.chain(uid, root) is None or not (keep(uid) if keep else enabled and tree.shown(uid, root)): continue
        mesh = assets.mesh(skinmesh or tree.filters.get(obj))
        if not mesh: continue
        first = len(bones)
        if skinbones and len(mesh.bind) == len(skinbones): bones += list(zip(skinbones, mesh.bind)); ids = mesh.ids + first
        else: bones.append((uid, np.eye(4))); ids = np.full((mesh.count, 4), first)
        weights = mesh.weights if skinbones else np.eye(4)[[0] * mesh.count]
        used = False
        for i, tri in enumerate(mesh.parts):
            guid = guids[min(i, len(guids) - 1)] if guids else ''
            if guid not in matkey:
                m = (resolve or material)(assets, guid, textures) if guid else None
                matkey[guid] = -1 if m is None else len(mats)
                if m: mats.append(m)
            if matkey[guid] >= 0 and len(tri): parts.append((matkey[guid], tri + count)); used = True
        if not used: continue
        V.append(mesh.pos); N.append(mesh.normal); U.append(mesh.uv); W.append(weights); B.append(ids); count += mesh.count
        shown.append((first, len(bones), uid))
    if not count: return None
    names = [''] * len(bones)
    for name, uid in anchors: bones.append((uid, np.eye(4))); names.append(name)
    V, N, U, W, B = map(np.concatenate, (V, N, U, W, B))
    N = N / np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
    W = W / np.maximum(W.sum(1, keepdims=True), 1e-9)
    def pose(clip, t, animator):
        cache = {}
        out = []
        for uid, bind in bones:
            if uid not in cache: cache[uid] = tree.world(uid, root, base, clip, t, animator)
            out.append(cache[uid] @ bind)
        for a, b, uid in shown:
            path = '/'.join(tree.names[tree.nodes[u][1]] for u in tree.chain(uid, animator or root) or [])
            if clip and path in clip.enabled and hermite(clip.enabled[path], t) < .5: out[a:b] = [np.zeros((4, 4))] * (b - a)
        return np.array(out)[:, :3, :]
    f = io.BytesIO()
    def text(s): b = s.encode(); f.write(struct.pack('>H', len(b)) + b)
    f.write(b'URIG' + struct.pack('>i', len(mats)))
    for tex, colour, emission, mode in mats: text(tex); f.write(struct.pack('>7fi', *colour, *emission, mode))
    f.write(struct.pack('>i', len(bones)))
    for n in names: text(n)
    f.write(struct.pack('>i', count) + np.column_stack((V, N, U, W)).astype('>f4').tobytes() + B.astype('>i2').tobytes())
    f.write(struct.pack('>i', len(parts)))
    for mat, tri in parts: f.write(struct.pack('>ii', mat, len(tri)) + tri.astype('>i4').tobytes())
    f.write(struct.pack('>i', len(clips)))
    summary = {}
    for name, clip, speed, animator in clips:
        length = clip.length if clip else 0
        n = max(2, round(length * (60 if length < 2 else 30)) + 1) if length else 1
        frames = np.array([pose(clip, t, animator) for t in np.linspace(0, length, n)])
        if not np.isfinite(frames).all(): raise ValueError(f'{path} {name}')
        duration = length / max(.01, speed)
        text(name); f.write(struct.pack('>fii', duration, int(bool(clip and clip.loop)), n) + frames.astype('>f4').tobytes())
        skin = np.einsum('nk,nkij,nj->ni', W, frames[0][B], np.column_stack((V, np.ones(count))))
        summary[name] = [round(duration, 3), [round(float(x), 3) for x in (*skin.min(0), *skin.max(0))]]
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    Path(path).write_bytes(gzip.compress(f.getvalue(), 9, mtime=0))
    return dict(vertices=count, bones=len(bones), clips=summary)
