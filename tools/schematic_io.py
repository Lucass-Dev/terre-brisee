"""Lecture et écriture des schémas .nbt vanilla et des fichiers de données."""
import gzip
import io
import json
import re
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/resources'
D = ROOT / 'data/terres_brisees'
NS = 'terres_brisees'


def tb(n): return f'{NS}:{n}'
def mc(n): return n if ':' in n else f'minecraft:{n}'


def rd(p): return json.loads((D / (p + '.json')).read_text(encoding='utf-8'))


def dump(d):
    s = json.dumps(d, indent=2, ensure_ascii=False)
    # Keep short numeric lists on one line.
    s = re.sub(r'\[\s*(-?[\d.]+(?:,\s*-?[\d.]+)*)\s*\]', lambda m: '[' + re.sub(r'\s+', ' ', m.group(1)) + ']', s)
    s = re.sub(r'\[\s*((?:\[[-\d., ]+\],\s*)*\[[-\d., ]+\])\s*\]', lambda m: '[' + re.sub(r'\],\s*', '], ', m.group(1)) + ']', s)
    return s + '\n'


def wr(p, d):
    f = D / (p + '.json')
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(dump(d), encoding='utf-8')


def lang(entries):
    for name in ('fr_fr', 'en_us'):
        f = ROOT / f'assets/{NS}/lang/{name}.json'
        d = json.loads(f.read_text(encoding='utf-8'))
        d.update(entries)
        f.write_text(json.dumps(d, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


# ------------------------------------------------------------------ NBT

def read_nbt(path):
    b = gzip.decompress((D / 'structure' / (path + '.nbt')).read_bytes())
    pos = [0]

    def take(n):
        v = b[pos[0]:pos[0] + n]
        pos[0] += n
        return v

    def num(fmt): return struct.unpack(fmt, take(struct.calcsize(fmt)))[0]
    def string(): return take(num('>H')).decode()

    def payload(t):
        if t == 1: return num('>b')
        if t == 2: return num('>h')
        if t == 3: return num('>i')
        if t == 4: return num('>q')
        if t == 5: return num('>f')
        if t == 6: return num('>d')
        if t == 8: return string()
        if t == 9:
            et, n = num('>b'), num('>i')
            return [payload(et) for _ in range(n)]
        if t == 10:
            out = {}
            while True:
                ct = num('>b')
                if ct == 0: return out
                k = string()
                out[k] = payload(ct)
        raise ValueError(t)

    num('>b'); string()
    root = payload(10)
    pal = [(p['Name'], tuple(sorted(p.get('Properties', {}).items()))) for p in root['palette']]
    return tuple(root['size']), {tuple(e['pos']): pal[e['state']] for e in root['blocks']}


def _s(v):
    b = v.encode()
    return struct.pack('>H', len(b)) + b


def _n(t, name, p): return bytes([t]) + _s(name) + p
def _i(v): return struct.pack('>i', v)
def _c(e): return b''.join(e) + b'\0'
def _l(t, items): return bytes([t if items else 0]) + _i(len(items)) + b''.join(items)


def write_nbt(path, blocks, size):
    pal, idx, ent = [], {}, []
    for (x, y, z), k in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2])):
        assert 0 <= x < size[0] and 0 <= y < size[1] and 0 <= z < size[2], (path, x, y, z)
        if k not in idx:
            idx[k] = len(pal)
            pal.append(k)
        ent.append(_c([_n(9, 'pos', _l(3, [_i(x), _i(y), _i(z)])), _n(3, 'state', _i(idx[k]))]))
    pl = []
    for n, props in pal:
        e = [_n(8, 'Name', _s(n))]
        if props:
            e.append(_n(10, 'Properties', _c([_n(8, a, _s(b)) for a, b in props])))
        pl.append(_c(e))
    root = _n(10, '', _c([_n(3, 'DataVersion', _i(4790)), _n(9, 'size', _l(3, [_i(v) for v in size])),
                          _n(9, 'palette', _l(10, pl)), _n(9, 'blocks', _l(10, ent)), _n(9, 'entities', _l(10, []))]))
    buf = io.BytesIO()
    with gzip.GzipFile(fileobj=buf, mode='wb', mtime=0) as f:
        f.write(root)
    out = D / 'structure' / (path + '.nbt')
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(buf.getvalue())


def regions(points):
    pts = set(points)
    rows = {}
    for x, y, z in pts:
        rows.setdefault((y, z), []).append(x)

    def spans(vs):
        vs = sorted(vs)
        a = b = vs[0]
        for v in vs[1:]:
            if v == b + 1:
                b = v
                continue
            yield a, b
            a = b = v
        yield a, b

    runs = {}
    for (y, z), xs in rows.items():
        for a, b in spans(xs):
            runs.setdefault((y, a, b), []).append(z)
    flat = {}
    for (y, a, b), zs in runs.items():
        for c, d in spans(zs):
            flat.setdefault((a, b, c, d), []).append(y)
    out = [[a, e, c, b, f, d] for (a, b, c, d), ys in flat.items() for e, f in spans(ys)]
    return sorted(out, key=lambda r: (r[1], r[0], r[2]))


class Build:
    """A growing schematic. Blocks already placed are kept unless explicitly replaced."""

    def __init__(self, size, blocks=None, offset=(0, 0, 0)):
        self.size = size
        self.b = {}
        for (x, y, z), v in (blocks or {}).items():
            self.b[(x + offset[0], y + offset[1], z + offset[2])] = v
        self.added = []

    def put(self, x, y, z, name, force=False, **props):
        p = (x, y, z)
        if not (0 <= x < self.size[0] and 0 <= y < self.size[1] and 0 <= z < self.size[2]):
            raise ValueError(f'hors emprise {p} {name}')
        if p in self.b and not force:
            return False
        self.b[p] = (mc(name), tuple(sorted(props.items())))
        self.added.append(p)
        return True

    def box(self, x0, y0, z0, x1, y1, z1, name, **kw):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for y in range(min(y0, y1), max(y0, y1) + 1):
                for z in range(min(z0, z1), max(z0, z1) + 1):
                    self.put(x, y, z, name, **kw)

    def ring(self, x0, z0, x1, z1, y0, y1, name, **kw):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.put(x, y, z0, name, **kw)
                self.put(x, y, z1, name, **kw)
            for z in range(z0 + 1, z1):
                self.put(x0, y, z, name, **kw)
                self.put(x1, y, z, name, **kw)

    def top(self, x, z):
        ys = [y for (a, y, c) in self.b if a == x and c == z]
        return max(ys) if ys else -1

    def take(self):
        out = list(dict.fromkeys(self.added))
        self.added = []
        return out
