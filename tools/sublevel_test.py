"""Sub-levels on a dedicated server over RCON: assembled blocks fall, rest, keep their tiles, split, and survive a restart."""
import atexit, gzip, os, re, shutil, socket, struct, subprocess, sys, time
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
S = os.path.join(R, 'run', 'server')
PORT = 25793
PROPS = os.path.join(S, 'server.properties')
old = open(PROPS).read()
atexit.register(lambda: open(PROPS, 'w').write(old))
keys = {'enable-rcon': 'true', 'rcon.port': str(PORT), 'rcon.password': 't', 'server-port': str(PORT - 1), 'level-name': 'sublevel_smoke', 'level-type': 'FLAT'}
lines = [l for l in old.splitlines() if l.split('=')[0] not in keys]
open(PROPS, 'w').write('\n'.join(lines + [f'{k}={v}' for k, v in keys.items()]) + '\n')
shutil.rmtree(os.path.join(S, 'sublevel_smoke'), ignore_errors=True)  # the test world made by this script
bad = 0

def listener():
    m = re.search(rf':{PORT}\s+\S+\s+LISTENING\s+(\d+)', subprocess.run(['netstat', '-ano'], capture_output=True, text=True).stdout)
    return m and m[1]

def start(n):
    if listener(): sys.exit(f'port {PORT} is taken')
    log = open(os.path.join(R, 'run', f'sublevel_server{n}.log'), 'w')
    p = subprocess.Popen([os.path.join(R, 'gradlew.bat'), 'runServer', '--console=plain', '-Pextra_jvm_args=-Darchaiclib.keepEntitiesTicking=true -Darchaiclib.rconOnServerThread=true'], cwd=R, stdout=log, stderr=subprocess.STDOUT)
    end = time.time() + 240
    while time.time() < end:
        try:
            s = socket.create_connection(('127.0.0.1', PORT), 2); s.settimeout(30); break
        except OSError:
            if p.poll() is not None: sys.exit('server did not start')
            time.sleep(.5)
    else: sys.exit('server start timed out')
    def c(t, k=2):
        b = t.encode(); s.sendall(struct.pack('<iii', len(b) + 10, 1, k) + b + b'\0\0')
        n = struct.unpack('<i', s.recv(4))[0]; d = b''
        while len(d) < n: d += s.recv(n - len(d))
        r = d[8:-2].decode('utf8', 'replace')
        if os.environ.get('VERBOSE'): print('  >', t[:60], '|', r.strip()[:200])
        return r
    c('t', 3); atexit.register(lambda: p.poll() is None and stop(p, c))
    return p, c

def stop(p, c):
    try: c('stop')
    except Exception: pass
    try: p.wait(60)
    except subprocess.TimeoutExpired:
        i = listener(); print('note: server did not end after stop, killed'); i and subprocess.run(['taskkill', '/PID', i, '/F'], capture_output=True); p.wait(30)

def check(name, ok, got=''):
    global bad
    bad += not ok
    print('ok  ' if ok else 'FAIL', name, '' if ok else got)

def subs():
    out = []
    for m in re.finditer(r'#\d+ blocks=(\d+) mass=([\d.]+) pos=(\S+) vel=(\S+) up=(\S+) plot=(\S+) sleeping=(\w+)', c('sublevel list')):
        v = lambda s: [float(x) for x in s.split(',')]
        out.append(dict(blocks=int(m[1]), mass=float(m[2]), pos=v(m[3]), vel=v(m[4]), up=v(m[5]), plot=v(m[6]), sleeping=m[7] == 'true'))
    return out

def settle(sec=8):
    time.sleep(sec)
    return subs()

def near(a, b, e=.06): return abs(a - b) <= e

p, c = start(1)
c('save-all'); time.sleep(.5)
d = gzip.open(os.path.join(S, 'sublevel_smoke', 'level.dat')).read()
X, Z = [struct.unpack('>i', d[d.index(b'\x03\0\x06Spawn' + k) + 9:][:4])[0] for k in (b'X', b'Z')]
c('gamerule doTileDrops true')
# a plate of stone falls 16 blocks onto flat ground (surface at y=4)
c(f'fill {X+0} 20 {Z+0} {X+2} 20 {Z+2} stone')
r = c(f'sublevel assemble {X+0} 20 {Z+0}')
check('plate assembled', 'Assembled 9 blocks, mass 18.000' in r, r)
check('the blocks left the world', 'Successfully found' in c(f'testforblock {X+1} 20 {Z+1} air'))
s = settle()
check('one sub-level', len(s) == 1, s)
if s:
    check('it rests on the ground', near(s[0]['pos'][1], 4.5), s[0])
    check('it lies flat', s[0]['up'][1] > .999, s[0])
    check('it is still', max(map(abs, s[0]['vel'])) < .05, s[0])
    check('it sleeps', s[0]['sleeping'], s[0])
    cx, cy, cz = (int(v // 1) for v in s[0]['plot'])
    # a block on top in the plot: heavier, centre of mass higher
    c(f'setblock {cx} {cy + 1} {cz} planks')
    s2 = settle(3)
    check('a block added in the plot counts', s2[0]['blocks'] == 10 and near(s2[0]['mass'], 18.5, .001), s2)
    check('the centre of mass moved up', s2[0]['plot'][1] > s[0]['plot'][1], s2)
    check('the body did not jump', near(s2[0]['pos'][1] - s2[0]['plot'][1], s[0]['pos'][1] - s[0]['plot'][1]), s2)
    c('sublevel push 0 0 8 0')
    time.sleep(.3)
    check('a push lifts it', subs()[0]['pos'][1] > 5)
    s3 = settle()
    check('and it comes down again', s3[0]['pos'][1] < 6.6 and max(map(abs, s3[0]['vel'])) < .1, s3)
check('removed', 'Removed 1' in c('sublevel remove all'))
check('nothing left', subs() == [])

# two stones joined by a third fall apart when the middle one is taken
c(f'fill {X+10} 6 {Z+0} {X+12} 6 {Z+0} stone')
c(f'sublevel assemble {X+10} 6 {Z+0}')
s = settle(5)
if s:
    cx, cy, cz = (int(v // 1) for v in s[0]['plot'])
    c(f'setblock {cx} {cy} {cz} air')
    s = settle(3)
    check('it split in two', sorted(x['blocks'] for x in s) == [1, 1], s)
    check('the halves stay two blocks apart', len(s) == 2 and near(abs(s[0]['pos'][0] - s[1]['pos'][0]), 2, .2), s)
c('sublevel remove all')

# a chest keeps what is in it and nothing drops
c(f'setblock {X} 6 {Z+10} chest 0 replace ' + '{Items:[{Slot:3b,id:"minecraft:diamond",Count:5b,Damage:0s}]}')
c(f'sublevel assemble {X+0} 6 {Z+10}')
s = settle(4)
check('chest assembled', len(s) == 1, s)
if s:
    cx, cy, cz = (int(v // 1) for v in s[0]['plot'])
    r = c(f'blockdata {cx} {cy} {cz} {{}}')
    check('the chest still holds the diamonds', 'minecraft:diamond' in r, r)
    check('nothing dropped', not c('testfor @e[type=item]').startswith('Found'), c('testfor @e[type=item]'))
c('sublevel remove all')

# a slab is half as high; one body rests on another
c(f'setblock {X+0} 8 {Z+20} stone_slab')
c(f'sublevel assemble {X+0} 8 {Z+20}')
s = settle(5)
check('a slab rests at a quarter block', len(s) == 1 and near(s[0]['pos'][1], 4.25), s)
c('sublevel remove all')
c(f'fill {X+20} 8 {Z+0} {X+22} 8 {Z+2} stone')
c(f'sublevel assemble {X+20} 8 {Z+0}')
time.sleep(3)
c(f'setblock {X+21} 9 {Z+1} stone')
c(f'sublevel assemble {X+21} 9 {Z+1}')
s = settle()
check('one body rests on another', len(s) == 2 and near(s[1]['pos'][1], 5.5, .12), s)

# ground taken from under a resting body
c('sublevel remove all')
c(f'fill {X+30} 8 {Z+0} {X+30} 8 {Z+0} stone')
c(f'setblock {X+30} 10 {Z+0} stone')
c(f'sublevel assemble {X+30} 10 {Z+0}')
s = settle(5)
check('it rests on a floating block', len(s) == 1 and near(s[0]['pos'][1], 9.5), s)
c(f'setblock {X+30} 8 {Z+0} air')
s = settle(5)
check('and falls when that block goes', len(s) == 1 and near(s[0]['pos'][1], 4.5), s)
before = subs()
stop(p, c)

p, c = start(2)
s = settle(3)
check('it is there after a restart', len(s) == len(before) == 1 and s[0]['blocks'] == before[0]['blocks'] and all(near(a, b) for a, b in zip(s[0]['pos'], before[0]['pos'])), (before, s))
stop(p, c)
print('FAILED', bad) if bad else print('ALL PASSED')
sys.exit(bad and 1)
