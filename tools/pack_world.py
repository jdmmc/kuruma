"""開発環境のワールドを、サイトで配る zip にまとめる。

    python tools/pack_world.py "runs/1.20.1/forge/saves/いろは坂フルハイト" irohazaka_v1

website/dl/<名前>.zip ができる（中は <名前>/ のフォルダ 1 つ。saves/ に展開すればそのまま開ける）。
元のワールドには書き込まない。

配る側に要らないもの・持ち出したくないものを落とす:
- プレイヤーのデータ（playerdata・stats・advancements、level.dat の Player）。開いた人は初期スポーンから始まる
- session.lock・level.dat_old・エンティティ・POI・ネザーとエンド・コース作成ツールのデータ（course_maker.json）
- level.dat が覚えている MOD の一覧とデータパックの一覧のうち、このワールドに要らないもの
  （作った環境に入っていただけの MOD の名前を配らない。無い MOD の警告も出さない）

ゲーム内に出るワールド名（level.dat の LevelName）も <名前> にする。
ワールドを開いたままだと書きかけのチャンクを拾うので、開いていたら止まる（--force で続ける）。
"""
import argparse
import gzip
import hashlib
import io
import struct
import sys
import zipfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent

# このワールドを開くのに要る MOD（ブロックを持つ Roads と、KurumaMod）。ほかは一覧から落とす
KEEP_MODS = {"minecraft", "forge", "roads", "kurumamod"}
# そのまま入れるフォルダとファイル
KEEP_DIRS = ["region", "data", "datapacks"]
KEEP_FILES = ["icon.png"]


# ---------- 最小の NBT（順序と型を保ち、浮動小数はバイトのまま往復させる） ----------
class Tag:
    __slots__ = ("t", "v", "lt")

    def __init__(self, t, v, lt=0):
        self.t, self.v, self.lt = t, v, lt

    def __getitem__(self, key):
        return self.v[key]


def _read_string(f):
    return f.read(struct.unpack(">H", f.read(2))[0]).decode("utf-8", "surrogatepass")


def _read(f, t):
    if t == 1: return Tag(1, struct.unpack(">b", f.read(1))[0])
    if t == 2: return Tag(2, struct.unpack(">h", f.read(2))[0])
    if t == 3: return Tag(3, struct.unpack(">i", f.read(4))[0])
    if t == 4: return Tag(4, struct.unpack(">q", f.read(8))[0])
    if t == 5: return Tag(5, f.read(4))
    if t == 6: return Tag(6, f.read(8))
    if t == 7: return Tag(7, f.read(struct.unpack(">i", f.read(4))[0]))
    if t == 8: return Tag(8, _read_string(f))
    if t == 9:
        lt = f.read(1)[0]
        return Tag(9, [_read(f, lt) for _ in range(struct.unpack(">i", f.read(4))[0])], lt)
    if t == 10:
        d = {}
        while True:
            tt = f.read(1)[0]
            if tt == 0:
                return Tag(10, d)
            name = _read_string(f)
            d[name] = _read(f, tt)
    if t == 11: return Tag(11, f.read(4 * struct.unpack(">i", f.read(4))[0]))
    if t == 12: return Tag(12, f.read(8 * struct.unpack(">i", f.read(4))[0]))
    raise ValueError(f"知らない NBT の型: {t}")


def _write_string(o, s):
    b = s.encode("utf-8", "surrogatepass")
    o.write(struct.pack(">H", len(b)))
    o.write(b)


def _write(o, tag):
    t, v = tag.t, tag.v
    if t == 1: o.write(struct.pack(">b", v))
    elif t == 2: o.write(struct.pack(">h", v))
    elif t == 3: o.write(struct.pack(">i", v))
    elif t == 4: o.write(struct.pack(">q", v))
    elif t in (5, 6): o.write(v)
    elif t == 7: o.write(struct.pack(">i", len(v))); o.write(v)
    elif t == 8: _write_string(o, v)
    elif t == 9:
        o.write(bytes([tag.lt])); o.write(struct.pack(">i", len(v)))
        for x in v:
            _write(o, x)
    elif t == 10:
        for k, x in v.items():
            o.write(bytes([x.t])); _write_string(o, k); _write(o, x)
        o.write(b"\0")
    elif t == 11: o.write(struct.pack(">i", len(v) // 4)); o.write(v)
    elif t == 12: o.write(struct.pack(">i", len(v) // 8)); o.write(v)


def nbt_bytes(name, root):
    o = io.BytesIO()
    o.write(bytes([root.t])); _write_string(o, name); _write(o, root)
    return o.getvalue()


# ---------- level.dat ----------
def level_dat(path, level_name):
    """配る用に直した level.dat（gzip のバイト列）と、落としたものの覚え書き。"""
    plain = gzip.open(path).read()
    f = io.BytesIO(plain)
    t = f.read(1)[0]
    name = _read_string(f)
    root = _read(f, t)
    if nbt_bytes(name, root) != plain:
        sys.exit("level.dat を読んで書き戻すと元と一致しない。この道具の NBT の読み書きを確かめること")

    data = root["Data"]
    notes = [f"ワールド名: {data['LevelName'].v} → {level_name}"]
    data["LevelName"].v = level_name
    if "Player" in data.v:
        del data.v["Player"]
        notes.append("プレイヤーのデータを落とした（初期スポーン "
                     f"{data['SpawnX'].v}, {data['SpawnY'].v}, {data['SpawnZ'].v} から始まる）")

    packs = data["DataPacks"]["Enabled"]
    dropped = [p.v for p in packs.v if p.v.startswith("mod:") and p.v[4:] not in KEEP_MODS]
    packs.v = [p for p in packs.v if p.v not in dropped]
    mods = root["fml"]["LoadingModList"] if "fml" in root.v else None
    if mods is not None:
        gone = [m["ModId"].v for m in mods.v if m["ModId"].v not in KEEP_MODS]
        mods.v = [m for m in mods.v if m["ModId"].v in KEEP_MODS]
        notes.append("MOD の一覧から落とした: " + (", ".join(gone) or "なし"))
        notes.append("残した MOD: " + ", ".join(f"{m['ModId'].v} {m['ModVersion'].v}" for m in mods.v))
        # レジストリの覚え書きに、残す MOD 以外の名前が残っていないこと
        for reg, body in root["fml"]["Registries"].v.items():
            stray = sorted({e["K"].v.split(":")[0] for e in body["ids"].v} - KEEP_MODS)
            if stray:
                sys.exit(f"レジストリ {reg} に、配らない MOD の名前が残っている: {stray}")

    out = io.BytesIO()
    with gzip.GzipFile(fileobj=out, mode="wb", mtime=0) as g:
        g.write(nbt_bytes(name, root))
    return out.getvalue(), notes


def is_open(world):
    """Minecraft がワールドを開いている間は session.lock を握っている。"""
    lock = world / "session.lock"
    if not lock.exists():
        return False
    try:
        import msvcrt
        with open(lock, "r+b") as f:
            msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
            msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)
        return False
    except OSError:
        return True
    except ImportError:
        return False


def main():
    ap = argparse.ArgumentParser(description="開発環境のワールドを、サイトで配る zip にまとめる")
    ap.add_argument("world", help="元のワールドのフォルダ")
    ap.add_argument("name", help="配るときの名前（フォルダ名・zip の名前・ゲーム内のワールド名）")
    ap.add_argument("--force", action="store_true", help="ワールドが開かれていても続ける")
    args = ap.parse_args()

    world = Path(args.world)
    if not (world / "level.dat").exists():
        sys.exit(f"{world} に level.dat が無い")
    if is_open(world):
        if not args.force:
            sys.exit("ワールドが開かれている。Minecraft でワールドを閉じてからやり直すこと（--force で続ける）")
        print("注意: ワールドが開かれたまま。書きかけのチャンクを拾うかもしれない")

    level, notes = level_dat(world / "level.dat", args.name)
    out = REPO / "website/dl" / f"{args.name}.zip"
    out.parent.mkdir(exist_ok=True)
    count = 0
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        z.writestr(f"{args.name}/level.dat", level)
        for rel in KEEP_FILES:
            if (world / rel).exists():
                z.write(world / rel, f"{args.name}/{rel}")
        for d in KEEP_DIRS:
            for p in sorted((world / d).rglob("*")):
                # 中身の無いリージョン（0 バイト）は入れない
                if p.is_file() and p.stat().st_size > 0:
                    z.write(p, f"{args.name}/{p.relative_to(world).as_posix()}")
                    count += 1

    for n in notes:
        print(n)
    data = out.read_bytes()
    print(f"{out.relative_to(REPO).as_posix()}: {count + 2} ファイル、{len(data) / 1048576:.1f} MB、SHA-256 {hashlib.sha256(data).hexdigest()}")


if __name__ == "__main__":
    main()
