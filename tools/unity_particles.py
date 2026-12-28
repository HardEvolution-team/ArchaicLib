"""Unity 2018 particle prefabs (AssetRipper YAML) -> numbers for modern.client.UnityParticles. Requires NumPy.

effect() reads every ParticleSystem of a prefab: start values, bursts, rate, sphere or cone, size and colour over the
life, spin, speed limit, collision, sub emitters and mesh particles. Ranges are [least, most].
"""
import re
import numpy as np
from unity_rig import hermite, vector, Tree

NUMBER = r'([-+.\deEInfity]+)'
STEPS = np.linspace(0, 1, 9)

def span(block, name, indent):
    m = re.search(rf'\n {{{indent}}}{name}:\n +serializedVersion: 2\n +minMaxState: (\d)\n +scalar: (\S+)\n +minScalar: (\S+)', '\n' + block)
    if not m: return [0, 0]
    state, high, low = (float(x) for x in m.groups())
    return sorted([low, high]) if state == 3 else [high, high]

def curve(block):
    """Samples the first MinMaxCurve of a block over the life."""
    head = re.search(r'minMaxState: (\d)\n +scalar: (\S+)', block)
    if not head: return [1.] * 9
    state, top = int(head[1]), float(head[2])
    if state in (0, 3): return [top] * 9
    keys = [tuple(map(np.float64, k)) for k in re.findall(rf'time: {NUMBER}\s+value: {NUMBER}\s+inSlope: {NUMBER}\s+outSlope: {NUMBER}', block.split('minCurve:')[0])]
    return [round(float(top * hermite(keys, t)), 4) for t in STEPS] if keys else [top] * 9

def gradient(block):
    g = block.split('maxGradient:')[1]
    keys = [vector(re.search(rf'key{i}: (\{{.*\}})', g)[1]) for i in range(8)]
    times = lambda k, n: [int(re.search(rf'{k}{i}: (\d+)', g)[1]) / 65535 for i in range(n)]
    nc, na = (int(re.search(n + r': (\d+)', g)[1]) for n in ('m_NumColorKeys', 'm_NumAlphaKeys'))
    return [[round(float(np.interp(t, times('ctime', nc), [k[c] for k in keys[:nc]])), 4) for c in range(3)]
            + [round(float(np.interp(t, times('atime', na), [k[3] for k in keys[:na]])), 4)] for t in STEPS]

def mesh_data(mesh):
    """x y z u v nx ny nz of every corner of every triangle."""
    out = []
    for part in mesh.parts:
        for i in part: out += [*mesh.pos[i], *mesh.uv[i], *mesh.normal[i]]
    return [round(float(x), 4) for x in out]

def effect(assets, text, textures):
    systems, renderers = {}, {}
    tree = Tree(text)
    for kind, uid, b in re.findall(r'--- !u!(198|199) &(\d+)\n(.*?)(?=\n--- !u!|\Z)', text, re.S):
        obj = re.search(r'm_GameObject: \{fileID: (\d+)', b)[1]
        if kind == '198': systems[uid] = (obj, b + '\n')
        else: renderers[obj] = b + '\n'
    order = [u for u in systems if systems[u][0] in renderers]
    top = next((u for u, (f, _, _) in tree.nodes.items() if f == '0'), None)
    out = []
    for uid in order:
        obj, p = systems[uid]; r = renderers[obj]
        def module(name): return re.search(r'\n  ' + name + r':\n((?:    .*\n)+)', p)[1]
        def on(name): return re.match(r'(?:    serializedVersion: \d+\n)?    enabled: 1', module(name)) is not None
        start = module('InitialModule')
        colour = re.search(r'    startColor:\n((?:      .*\n)+)', start)[1]
        low, high = (vector(re.search(k + r': (\{.*\})', colour)[1]) for k in ('minColor', 'maxColor'))
        if 'minMaxState: 2' not in colour: low = high
        # White alone when a particle has no texture; the tint of the old particle shaders counts twice.
        guid = re.search(r'm_Materials:\n  - .*?guid: (\w+)', r)
        path = assets.path(guid[1]) if guid else None
        if path is None: continue
        s = path.read_text('utf8'); shader = int(re.search(r'm_Shader: \{fileID: (-?\d+)', s)[1])
        image = re.search(r'_MainTex:\s+m_Texture: \{.*?guid: (\w+)', s); image = assets.path(image[1]) if image else None
        tint = [1, 1, 1, 1]
        if shader in (200, 202, 203): tint = [2 * float(x) for x in vector(re.search(r'\n      _TintColor: (\{.*\})', s)[1])] if '_TintColor' in s else tint
        if shader in (10750, 10751, 10752): low = high = np.ones(4)  # Unlit/Texture knows no vertex colour
        shape = module('ShapeModule'); value = lambda k, block=shape: float(re.search(r'\n? +' + k + r': (\S+)', block)[1])
        mode = int(re.search(r'm_RenderMode: (\d)', r)[1])
        d = dict(name=tree.names[obj], texture=textures(image), add=shader == 200, lit=shader not in (200, 202, 203),
                 low=[round(float(a * b), 4) for a, b in zip(low, tint)], high=[round(float(a * b), 4) for a, b in zip(high, tint)],
                 delay=span(p, 'startDelay', 2)[1], length=float(re.search(r'lengthInSec: (\S+)', p)[1]), loop='\n  looping: 1' in p,
                 local='\n  moveWithTransform: 0' in p, max=int(re.search(r'maxNumParticles: (\d+)', p)[1]),
                 life=span(start, 'startLifetime', 4), speed=span(start, 'startSpeed', 4), size=span(start, 'startSize', 4),
                 turn=span(start, 'startRotation', 4), gravity=span(start, 'gravityModifier', 4)[1],
                 screen=float(re.search(r'm_MaxParticleSize: (\S+)', r)[1]))
        if on('EmissionModule'):
            e = module('EmissionModule')
            d['rate'] = span(e, 'rateOverTime', 4)[1]
            d['bursts'] = [[float(a), round(float(b))] for a, b in re.findall(r'- serializedVersion: 2\n +time: (\S+)\n +countCurve:\n +serializedVersion: 2\n +minMaxState: \d\n +scalar: (\S+)', e)]
        if on('ShapeModule'):
            d['shape'] = 'cone' if value('type') in (4, 7, 8, 9) else 'sphere'
            d['angle'] = value('angle'); d['radius'] = float(re.search(r'radius:\n +value: (\S+)', shape)[1]); d['chaos'] = value('randomDirectionAmount')
        if on('SizeModule'): d['grow'] = curve(module('SizeModule').split('curve:', 1)[1])
        if on('ColorModule'): d['fade'] = gradient(module('ColorModule'))
        if on('RotationModule'): d['spin'] = span(module('RotationModule'), 'curve', 4)
        if on('ClampVelocityModule'):
            c = module('ClampVelocityModule')
            d['limit'] = curve(c.split('magnitude:', 1)[1]); d['dampen'] = value('dampen', c)
        if on('CollisionModule'):
            c = module('CollisionModule')
            d['bounce'] = span(c, 'm_Bounce', 4)[1]; d['drag'] = span(c, 'm_Dampen', 4)[1]
        if on('SubModule'):
            d['sub'] = [[order.index(e), int(t)] for e, t in re.findall(r'emitter: \{fileID: (\d+)\}\n +type: (\d)', module('SubModule')) if e in order]
        if mode == 4:
            g = re.findall(r'm_Mesh\w*: \{.*guid: (\w+)', r)
            mesh = assets.mesh(g[0]) if g and assets.path(g[0]) else None
            d['mesh'] = mesh_data(mesh) if mesh else 'sphere' if 'fileID: 10207' in r else 'quad'
        if top and tree.of[obj] != top:
            m = tree.world(tree.of[obj], top, np.eye(4)); d['offset'] = [round(float(x), 4) for x in m[:3, 3]]
        out.append(d)
    subs = {i for d in out for i, _ in d.get('sub', [])}
    for i, d in enumerate(out): d['child'] = i in subs
    return out
