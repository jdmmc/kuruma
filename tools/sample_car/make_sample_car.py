"""見本パックのサンプルカー（kurumamod_example_carpack:sample。glTF とアニメーションの動作確認も兼ねる。リトラ・シフトレバー・ペダル・ブースト計・付け替えのウイングとオーバーフェンダー）を作り、.blend と .glb とテクスチャを書き出す。

車体はローポリの 3 ドアのファストバック（長いノーズにリトラ。寸法は 180SX 後期の 4 面図から）: 少ない断面を直線でつないで面を張り、
タイヤハウスと室内をブーリアンでくり抜く。屋根とガラスは、同じように張った面を「どの帯か」で屋根・柱・ガラスに分ける。

使い方は 2 通り。どちらも見本パックのフォルダ（carpack/example）を渡すだけで、書き出し先はそこから決まる
（modeling_tools/sample_car.blend、assets/…/models/entity/sample.glb、assets/…/textures/entity/sample.png）:
  - 画面を出さずに: blender --background --factory-startup --python make_sample_car.py -- <見本パックのフォルダ>
    <b>コミットする .blend はこちらで作る</b>（開いている Blender から保存すると、画面の設定と一緒に絶対パスが入ることがある）
  - 開いている Blender の中で: PACK_DIR をグローバルに置いて exec する。元からあるオブジェクトは消さない
    （"Collection" をビューレイヤーから外すだけ）。何度実行してもよい
ガイドの 1 章のとおり先にゲージ（modeling_tools/blender_gauge.py）を置き、車は "sample_car" コレクションに作る。
前は -Y、上は +Z。ワールド原点は地面・前後輪の中間・左右の中央（ガイドのゲージどおり）。車の右は -X。
"""
import bpy, bmesh, os, sys, math
from mathutils import Vector, Matrix

LIVE = "--" not in sys.argv
if LIVE:
    pack = PACK_DIR
    if bpy.context.mode != 'OBJECT':
        bpy.ops.object.mode_set(mode='OBJECT')
    # 作る先を根のコレクションにしておく（外したコレクションが選ばれていると、プリミティブを足せない）
    bpy.context.view_layer.active_layer_collection = bpy.context.view_layer.layer_collection
else:
    pack = sys.argv[sys.argv.index("--") + 1]
    bpy.ops.wm.read_factory_settings(use_empty=True)
blend_path = os.path.join(pack, "modeling_tools", "sample_car.blend")
glb_path = os.path.join(pack, "assets", "kurumamod_example_carpack", "models", "entity", "sample.glb")
png_path = os.path.join(pack, "assets", "kurumamod_example_carpack", "textures", "entity", "sample.png")
# ガイドの 1 章: ゲージを置く（kuruma_gauge コレクション。選択できず、書き出しにも入らない）
# ゲージの寸法は、この車の諸元（タイヤ半径 0.36・トレッド 1.85。どちらも SCALE=1.2 を掛ける前の値で書く）に直して置く
gauge_path = os.path.join(pack, "modeling_tools", "blender_gauge.py")
gauge = open(gauge_path, encoding="utf-8").read()
for before, after in (("BASE_TRACK = 1.6667", "BASE_TRACK = 1.85 / 1.2"), ("BASE_WHEEL_RADIUS = 0.375", "BASE_WHEEL_RADIUS = 0.36 / 1.2")):
    assert before in gauge, before
    gauge = gauge.replace(before, after)
exec(compile(gauge, "blender_gauge.py", "exec"), {"__name__": "gauge"})
scene = bpy.context.scene
scene.render.fps = 24

# 車を入れるコレクション。前に作ったものは消してから作り直す
car = bpy.data.collections.get("sample_car")
if car is not None:
    for old in list(car.objects):
        data = old.data
        bpy.data.objects.remove(old, do_unlink=True)
        if isinstance(data, bpy.types.Mesh) and data.users == 0:
            bpy.data.meshes.remove(data)   # 残すと、作り直したメッシュの名前に .001 が付く
else:
    car = bpy.data.collections.new("sample_car")
    scene.collection.children.link(car)
for blocks, names_ in ((bpy.data.actions, ("PopUp", "Shift", "Accel", "BrakePedal", "ClutchPedal", "Boost")), (bpy.data.images, ("sample_car",)),
                       (bpy.data.materials, ("car_texture",))):
    for name_ in names_:
        if name_ in blocks:
            blocks.remove(blocks[name_])
if LIVE:
    layer = bpy.context.view_layer.layer_collection.children.get("Collection")
    if layer is not None:
        layer.exclude = True   # 最初からある立方体などは消さずに、見えなくするだけ

# --- テクスチャ（4x4 の色見本。UV は面ごとに 1 点へ潰して色の升に置く） ---
CELL, GRID = 8, 4
COLORS = {
    "red": (0.80, 0.08, 0.08), "dark": (0.10, 0.10, 0.11), "white": (1.0, 1.0, 1.0), "silver": (0.62, 0.64, 0.66),
    "yellow": (0.95, 0.70, 0.05), "glass": (0.55, 0.75, 0.85), "seat": (0.25, 0.22, 0.20), "black": (0.02, 0.02, 0.02),
}
names = list(COLORS)
size = CELL * GRID
image = bpy.data.images.new("sample_car", size, size, alpha=True)
pixels = [0.0] * (size * size * 4)
for y in range(size):
    for x in range(size):
        index = (y // CELL) * GRID + x // CELL
        r, g, b = COLORS[names[index]] if index < len(names) else (1.0, 0.0, 1.0)
        pixels[(y * size + x) * 4:(y * size + x) * 4 + 4] = [r, g, b, 1.0]
image.pixels = pixels
image.filepath_raw = png_path
image.file_format = 'PNG'
image.save()
# .blend には相対パスで覚えさせる（絶対パスにすると、保存した人のフォルダ名が .blend に入る）
image.filepath = "//" + os.path.relpath(png_path, os.path.dirname(blend_path)).replace("\\", "/")


def uv_of(color):
    index = names.index(color)
    return ((index % GRID + 0.5) / GRID, (index // GRID + 0.5) / GRID)


material = bpy.data.materials.new("car_texture")
material.use_nodes = True
bsdf = next(node for node in material.node_tree.nodes if node.type == 'BSDF_PRINCIPLED')   # 名前は表示の言語で変わる
bsdf.inputs["Base Color"].default_value = (1, 1, 1, 1)
tex = material.node_tree.nodes.new("ShaderNodeTexImage")
tex.image = image
tex.interpolation = 'Closest'
material.node_tree.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])

BOX_FACES = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (2, 3, 7, 6), (1, 2, 6, 5), (3, 0, 4, 7)]


def box(x, y, z, color):
    """箱 1 つ（頂点・面・色）。x・y・z は (最小, 最大)。"""
    verts = [(x[0], y[0], z[0]), (x[1], y[0], z[0]), (x[1], y[1], z[0]), (x[0], y[1], z[0]),
             (x[0], y[0], z[1]), (x[1], y[0], z[1]), (x[1], y[1], z[1]), (x[0], y[1], z[1])]
    return verts, BOX_FACES, color


def both(x, y, z, color):
    """左右に 1 つずつ。"""
    return [box(x, y, z, color), box((-x[1], -x[0]), y, z, color)]


def quad(points, color):
    return list(points), [(0, 1, 2, 3)], color


def paint(mesh, colors):
    """面ごとの色を UV に書く（colors は面と同じ数の一覧か、全部に塗る 1 色）。"""
    uv = mesh.uv_layers[0] if mesh.uv_layers else mesh.uv_layers.new(name="UVMap")
    for poly in mesh.polygons:
        color = colors if isinstance(colors, str) else colors[poly.index]
        for loop in poly.loop_indices:
            uv.data[loop].uv = uv_of(color)
    if not mesh.materials:
        mesh.materials.append(material)


def soften(mesh, outward=False):
    """なめらかに陰を付ける（35 度より折れた辺は角のまま）。outward なら面の表を外向きに揃える。"""
    if outward:
        bm = bmesh.new()
        bm.from_mesh(mesh)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])
        bm.to_mesh(mesh)
        bm.free()
    for poly in mesh.polygons:
        poly.use_smooth = True
    mesh.set_sharp_from_angle(angle=math.radians(35))


def make(name, pieces, origin=(0, 0, 0), parent=None, smooth=False, outward=False):
    """部品をまとめて 1 つのオブジェクトにする。origin は回す中心（親があれば親から見た位置）。"""
    origin = Vector(origin)
    verts, faces, colors = [], [], []
    for piece_verts, piece_faces, color in pieces:
        base = len(verts)
        verts += [tuple(Vector(v) - origin) for v in piece_verts]
        faces += [tuple(base + i for i in face) for face in piece_faces]
        colors += [color] * len(piece_faces)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    paint(mesh, colors)
    mesh.update()
    if smooth or outward:
        soften(mesh, outward)
    obj = bpy.data.objects.new(name, mesh)
    car.objects.link(obj)
    if parent is not None:
        obj.parent = parent
        obj.location = origin - parent.location
    else:
        obj.location = origin
    return obj


def clamp01(value):
    return max(0.0, min(1.0, value))


def curve(points, spread):
    """折れ線を、前後 spread×2 の幅でならした曲線にする（横から見た線・上から見た線に使う）。"""
    def line(y):
        if y <= points[0][0]:
            return points[0][1]
        for (y0, v0), (y1, v1) in zip(points, points[1:]):
            if y <= y1:
                return v0 + (v1 - v0) * (y - y0) / (y1 - y0)
        return points[-1][1]
    return lambda y: sum(line(y + k * spread) for k in (-2, -1, 0, 1, 2)) / 5.0


AXLE = 1.56          # 車軸の前後の位置（ゲージのホイールベース 3.12m）
TIRE = 0.36          # タイヤの半径。<b>ゲージ（0.45）より小さい</b>——実車の比率。諸元の wheel_radius と揃える
TRACK = 1.85         # トレッド。ゲージ（2.0）より狭い。諸元の track_width と揃える

# 寸法は 180SX（後期）の 4 面図から。全長 4520・全幅 1695・全高 1290・ホイールベース 2475 [mm] を、
# ホイールベースがゲージの 3.12m になる倍率（1.26）で写した: 全長 5.70・全幅 2.14・全高 1.63 [m]

# --- 車体の下半分（ボンネット・ドア・トランク）。断面を 10 枚置いて、直線でつなぐ ---
# (前後の位置, 半分の幅, 底, 肩, 上)。低く薄い鼻先からカウルまで上がり続け、肩の線は尻まで少しずつ上がる
SECTIONS = [
    (-2.66, 0.86, 0.30, 0.70, 0.74),
    (-2.52, 0.99, 0.22, 0.76, 0.81),
    (-2.02, 1.06, 0.20, 0.93, 0.97),
    (-AXLE, 1.068, 0.19, 1.02, 1.06),
    (-0.85, 1.068, 0.19, 1.10, 1.14),
    (0.76, 1.068, 0.19, 1.11, 1.15),
    (AXLE, 1.068, 0.20, 1.15, 1.19),
    (2.18, 1.05, 0.24, 1.17, 1.21),
    (2.80, 0.99, 0.30, 1.12, 1.16),
    (2.87, 0.95, 0.33, 1.10, 1.14),
]
NOSE, TAIL = SECTIONS[0][0], SECTIONS[-1][0]
EDGE, CROWN = 0.86, 0.02   # 上の面のふちの位置（幅に対する割合）と、真ん中の盛り上がり


def half_section(w, zb, zs, zt):
    """断面の右半分 6 点: 底の真ん中・底の角・いちばん広いところ・肩・上の面のふち・上の真ん中。"""
    return [(0.0, zb), (0.93 * w, zb), (w, zb + min(0.22, (zs - zb) * 0.5)), (0.985 * w, zs), (EDGE * w, zt), (0.0, zt + CROWN)]


def body_surface(x, y):
    """車体の上の面の高さ（ふたを面に沿わせるのに使う）。"""
    for (y0, w0, _, _, t0), (y1, w1, _, _, t1) in zip(SECTIONS, SECTIONS[1:]):
        if y <= y1:
            t = clamp01((y - y0) / (y1 - y0))
            z0 = t0 + CROWN * (1.0 - min(abs(x) / (EDGE * w0), 1.0))
            z1 = t1 + CROWN * (1.0 - min(abs(x) / (EDGE * w1), 1.0))
            return z0 + (z1 - z0) * t
    return SECTIONS[-1][4]


RING = 10
verts, faces = [], []
for y, w, zb, zs, zt in SECTIONS:
    half = half_section(w, zb, zs, zt)
    verts += [(x, y, z) for x, z in half + [(-x, z) for x, z in reversed(half[1:-1])]]
for i in range(len(SECTIONS) - 1):
    for k in range(RING):
        n = (k + 1) % RING
        faces.append((i * RING + k, (i + 1) * RING + k, (i + 1) * RING + n, i * RING + n))
faces.append(tuple(range(RING)))                                                     # 鼻先のふた
faces.append(tuple((len(SECTIONS) - 1) * RING + k for k in reversed(range(RING))))   # 後ろのふた
body = make("body", [(verts, faces, "red")], outward=True)
for poly in body.data.polygons:
    poly.use_smooth = False   # ローポリ。面を立てる

ARCH_SIDES = 16


def cutter(kind, location, scale):
    """くり抜く形（ブーリアンの相手）。使い終わったら消す。"""
    mesh = bpy.data.meshes.new("cutter")
    bm = bmesh.new()
    if kind == 'WHEEL':   # 軸が左右を向いた 16 角柱
        bmesh.ops.create_cone(bm, cap_ends=True, segments=ARCH_SIDES, radius1=1.0, radius2=1.0, depth=1.0,
                              matrix=Matrix.Rotation(math.radians(90), 4, 'Y'))
    else:
        bmesh.ops.create_cube(bm, size=1.0)
    bm.to_mesh(mesh)
    bm.free()
    obj = bpy.data.objects.new("cutter", mesh)
    obj.location, obj.scale = location, scale
    car.objects.link(obj)
    return obj


ARCH = 0.41          # タイヤハウスの半径（タイヤは 0.36）
TUB_X, TUB_Y, FLOOR = 0.62, (-0.40, 1.05), 0.26      # 室内（タイヤハウスは x=0.66 から外なので、つながらない）
cutters = [cutter('WHEEL', (side * 1.11, ay, TIRE), (0.90, ARCH, ARCH)) for side in (1, -1) for ay in (-AXLE, AXLE)]
cutters.append(cutter('BOX', (0.0, (TUB_Y[0] + TUB_Y[1]) / 2.0, FLOOR + 1.0), (TUB_X * 2.0, TUB_Y[1] - TUB_Y[0], 2.0)))
for other in cutters:
    modifier = body.modifiers.new("cut", 'BOOLEAN')
    modifier.operation, modifier.object, modifier.solver = 'DIFFERENCE', other, 'EXACT'
shell = body.data
body.data = bpy.data.meshes.new_from_object(body.evaluated_get(bpy.context.evaluated_depsgraph_get()))
body.data.name = "body"
body.modifiers.clear()
bpy.data.meshes.remove(shell)
for other in cutters:
    mesh = other.data
    bpy.data.objects.remove(other, do_unlink=True)
    bpy.data.meshes.remove(mesh)
paint(body.data, "red")

# --- 屋根とガラス。断面をつないで、帯ごとに屋根・柱・ガラスへ分ける ---
CABIN_BASE = 1.08                                     # 車体に少し埋める
# (前後の位置, 裾の半分の幅, 屋根のふちの半分の幅, ふちの高さ, 真ん中の高さ)
# 強く寝たフロントガラス → 短い屋根 → 尻まで続く長いリアガラス。屋根は裾よりずっと狭い（横から押し込んだ形）
A = (-0.85, 0.93, 0.88, 1.15, 1.165)                  # フロントガラスの下
B = (-0.12, 0.97, 0.62, 1.555, 1.585)                 # 屋根の前
P = (0.20, 0.97, 0.63, 1.60, 1.626)                   # 屋根のいちばん高いところ
C = (0.76, 0.97, 0.62, 1.555, 1.58)                   # 屋根の後ろ（ここからリアガラス）
D = (2.18, 0.90, 0.80, 1.225, 1.24)                   # リアガラスの下


def between(first, second, y):
    t = (y - first[0]) / (second[0] - first[0])
    return tuple(a + (b - a) * t for a, b in zip(first, second))


CABIN = [A, B, P, C, between(C, D, 1.03), D]          # 0.76〜1.03 はドアの後ろの太い柱
PILLAR = 0.07                                         # 柱と屋根のふちの太さ
cabin = []
for y, gw, rw, ze, zc in CABIN:
    base, edge, centre = Vector((gw, CABIN_BASE)), Vector((rw, ze)), Vector((0.0, zc))
    down = edge + (base - edge) * min(1.0, PILLAR / (base - edge).length)
    inward = edge + (centre - edge) * min(1.0, PILLAR / (centre - edge).length)
    half = [base, down, edge, inward]
    cabin += [(p.x, y, p.y) for p in half] + [(0.0, y, zc)] + [(-p.x, y, p.y) for p in reversed(half)]
ROW = 9
panels = {"body_roof": [], "glass_front": [], "glass_rear": [], "glass_side": []}
for i in range(len(CABIN) - 1):
    for k in range(ROW - 1):
        face = (i * ROW + k, (i + 1) * ROW + k, (i + 1) * ROW + k + 1, i * ROW + k + 1)
        if k in (0, 7):
            name = "body_roof" if i == 3 else "glass_side"
        elif k in (3, 4):
            name = "glass_front" if i == 0 else "body_roof" if i in (1, 2) else "glass_rear"
        else:
            name = "body_roof"                         # 柱と屋根のふち
        panels[name].append(face)
for name, panel in panels.items():
    used = sorted({index for face in panel for index in face})
    remap = {index: new for new, index in enumerate(used)}
    piece = ([cabin[index] for index in used], [tuple(remap[index] for index in face) for face in panel],
             "red" if name == "body_roof" else "glass")
    make(name, [piece])

# --- 室内とこまごましたもの（ふつうの車体として描かれる） ---
DASH = 1.165
inside = []
inside.append(box((-TUB_X + 0.01, TUB_X - 0.01), (TUB_Y[0] + 0.01, TUB_Y[1] - 0.01), (FLOOR + 0.005, FLOOR + 0.015), "dark"))  # 床
inside.append(box((-0.66, 0.66), (-0.78, TUB_Y[0] + 0.02), (1.08, DASH), "dark"))    # ダッシュボード
inside += both((0.16, 0.58), (0.05, 0.65), (FLOOR + 0.005, 0.44), "seat")            # 座面
inside += both((0.16, 0.58), (0.65, 0.77), (FLOOR + 0.005, 1.20), "seat")            # 背もたれ
inside += both((1.00, 1.28), (-0.56, -0.48), (1.12, 1.26), "dark")                   # ドアミラーの殻
inside.append(box((-0.17, 0.17), (0.00, 0.03), (1.41, 1.53), "dark"))                # ルームミラーの殻
inside.append(box((-0.09, 0.09), (TUB_Y[0] + 0.02, 0.45), (FLOOR + 0.005, 0.50), "dark"))  # センターコンソール
inside.append(box((-0.27, 0.27), (TAIL, TAIL + 0.015), (0.82, 1.04), "dark"))        # 尾灯のあいだの飾り板
make("interior", inside)

# --- ミラー（鏡の面は後ろ＝+Y 向き。左は +X、右は -X） ---
make("mirror_left", [quad([(1.26, -0.475, 1.13), (1.03, -0.475, 1.13), (1.03, -0.475, 1.25), (1.26, -0.475, 1.25)], "silver")])
make("mirror_right", [quad([(-1.03, -0.475, 1.13), (-1.26, -0.475, 1.13), (-1.26, -0.475, 1.25), (-1.03, -0.475, 1.25)], "silver")])
make("mirror_rear", [quad([(0.16, 0.035, 1.42), (-0.16, 0.035, 1.42), (-0.16, 0.035, 1.52), (0.16, 0.035, 1.52)], "silver")])

# --- ハンドル（3 本スポーク。運転席は右＝-X。コラムは水平から 25 度） ---
# <b>回る部分（リム・スポーク・ボス）だけを steering_wheel にして、薄く作る</b>（回る軸は「いちばん薄い向き」から読まれる）。
# コラムは別のオブジェクト（名前を steering で始めない。始めるとハンドルとして回ってしまう）
STEER = Matrix.Translation((-0.39, -0.22, 0.98)) @ Matrix.Rotation(math.radians(-65), 4, 'X')   # 円の面は手元では XY、軸は Z
RIM, GRIP = 0.18, 0.016      # リムの半径と、握るところの太さ（半分）


def turned(matrix, verts, faces, color):
    return [tuple(matrix @ Vector(v)) for v in verts], faces, color


def prism(sides, radius, z, color):
    """正多角形の柱（軸は Z）。"""
    verts = [(radius * math.cos(2.0 * math.pi * k / sides), radius * math.sin(2.0 * math.pi * k / sides), h)
             for h in z for k in range(sides)]
    faces = [tuple(reversed(range(sides))), tuple(range(sides, 2 * sides))]
    faces += [(k, (k + 1) % sides, sides + (k + 1) % sides, sides + k) for k in range(sides)]
    return verts, faces, color


steering = []
# リム: 12 角形の輪。断面はひし形
AROUND, ACROSS = 12, 4
ring_verts = [((RIM + GRIP * math.cos(2.0 * math.pi * j / ACROSS)) * math.cos(2.0 * math.pi * i / AROUND),
               (RIM + GRIP * math.cos(2.0 * math.pi * j / ACROSS)) * math.sin(2.0 * math.pi * i / AROUND),
               GRIP * math.sin(2.0 * math.pi * j / ACROSS)) for i in range(AROUND) for j in range(ACROSS)]
ring_faces = [(i * ACROSS + j, ((i + 1) % AROUND) * ACROSS + j, ((i + 1) % AROUND) * ACROSS + (j + 1) % ACROSS, i * ACROSS + (j + 1) % ACROSS)
              for i in range(AROUND) for j in range(ACROSS)]
steering.append(turned(STEER, ring_verts, ring_faces, "black"))
# スポーク: 左右と下の 3 本（手元の +Y が、傾けたあとの下＝6 時）
for degrees in (0, 180, 90):
    spoke = box((0.045, RIM - 0.008), (-0.018, 0.018), (-0.006, 0.006), "silver")
    steering.append(turned(STEER @ Matrix.Rotation(math.radians(degrees), 4, 'Z'), *spoke))
# ボス（ホーンのふた）。リムより厚くしない
steering.append(turned(STEER, *prism(8, 0.055, (-0.014, 0.014), "dark")))
wheel = make("steering_wheel", steering, outward=True)
for poly in wheel.data.polygons:
    poly.use_smooth = False
# コラム: ボスの裏からダッシュボードへ、軸に沿って伸びる筒
make("column", [turned(STEER, *prism(6, 0.035, (-0.24, -0.014), "dark"))])

# --- ブースト計（ダッシュボードの上の後付けメーター。針がブーストに合わせて振れる） ---
# 向きを持たせた空のオブジェクト boost_mount を置き、針をその子にする。針は自分の Z（メーターの軸）まわりに回すだけでよい。
# 文字盤は運転者から見て、手元の -Y が上・-X が右
METER_AT = Vector((-0.12, -0.50, DASH + 0.06))
METER = Matrix.Translation(METER_AT) @ Matrix.Rotation(math.radians(-80), 4, 'X')
make("boost_gauge", [turned(METER, *prism(12, 0.050, (-0.020, 0.020), "black")),            # 筒
                     turned(METER, *prism(12, 0.043, (0.020, 0.021), "white")),             # 文字盤
                     box((METER_AT.x - 0.012, METER_AT.x + 0.012), (METER_AT.y - 0.012, METER_AT.y + 0.012),
                         (DASH - 0.005, METER_AT.z), "black")])                             # 脚
mount = bpy.data.objects.new("boost_mount", None)
mount.empty_display_size = 0.05
mount.matrix_world = METER
car.objects.link(mount)
# 針。ブースト 0 で 7 時を指す（手元では +X と +Y のあいだ）
needle = make("boost_needle", [turned(Matrix.Rotation(math.radians(45), 4, 'Z'),
                                      *box((-0.008, 0.040), (-0.004, 0.004), (0.0, 0.004), "red"))])
needle.parent = mount
needle.location = (0.0, 0.0, 0.022)
needle.rotation_mode = 'XYZ'

# --- 尾灯・バックランプ（後ろの面に 2cm 浮かせて貼る。飾り板をはさんで左右に尾灯、その内側にバックランプ） ---
make("light_tail", both((0.41, 0.92), (TAIL, TAIL + 0.02), (0.82, 1.04), "white"))
make("light_reverse", both((0.28, 0.39), (TAIL, TAIL + 0.02), (0.86, 1.00), "white"))

# --- リトラクタブルヘッドライト（空のオブジェクト popup を蝶番に置き、ふたとレンズをその子にする） ---
LID_X, LID_Y, LID_UP = (0.50, 0.83), (-2.45, -2.07), 0.012
LID_MID = (LID_X[0] + LID_X[1]) / 2.0
HINGE = Vector((0.0, LID_Y[1], body_surface(LID_MID, LID_Y[1]) + LID_UP))
popup = bpy.data.objects.new("popup", None)
popup.empty_display_size = 0.3
popup.location = HINGE
car.objects.link(popup)
OPEN = 42.0   # 開く角度 [度]


def lid(side):
    """ふた。ボンネットの面に沿わせた薄い板（閉じた姿）。"""
    cells = 1
    grid = [(side * (LID_X[0] + (LID_X[1] - LID_X[0]) * i / cells), LID_Y[0] + (LID_Y[1] - LID_Y[0]) * j / cells)
            for j in range(cells + 1) for i in range(cells + 1)]
    top = [(x, y, body_surface(x, y) + LID_UP) for x, y in grid]
    under = [(x, y, body_surface(x, y) - LID_UP) for x, y in grid]
    row, lower = cells + 1, (cells + 1) ** 2
    faces = []
    for j in range(cells):
        for i in range(cells):
            a, b, c, d = j * row + i, j * row + i + 1, (j + 1) * row + i + 1, (j + 1) * row + i
            faces += [(a, b, c, d), (lower + a, lower + d, lower + c, lower + b)]
    for i in range(cells):
        for a, b in ((i, i + 1), (cells * row + i + 1, cells * row + i), ((i + 1) * row, i * row), (i * row + cells, (i + 1) * row + cells)):
            faces.append((a, b, lower + b, lower + a))
    if side < 0:
        # 左右を反転させた側は面の表裏も反転する。巻き方を戻さないと法線が下を向き、ゲームの中で真っ黒になる
        faces = [tuple(reversed(face)) for face in faces]
    return top + under, faces, "red"


def closed(pieces):
    """「開いた姿」で作った形を、蝶番のまわりに閉じた姿へ倒す（モデルは閉じた姿で持ち、クリップが開く）。"""
    turn = Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(OPEN), 4, 'X') @ Matrix.Translation(-HINGE)
    return [([tuple(turn @ Vector(v)) for v in verts], faces, color) for verts, faces, color in pieces]


# 開いたときの、ふたの前のふちの位置（ここからレンズを真下へ下げる。開いた姿でレンズが真正面を向く）
edge = Vector((0.0, LID_Y[0], body_surface(LID_MID, LID_Y[0]) - LID_UP))
edge = HINGE + Matrix.Rotation(math.radians(-OPEN), 3, 'X') @ (edge - HINGE)


def wedge(x, color):
    """ライトの箱。横から見て三角（前の面は垂直、上はふたの裏に沿う）。開いた姿での形。"""
    profile = [(edge.y + 0.02, edge.z - 0.20), (edge.y + 0.02, edge.z - 0.005), (HINGE.y - 0.03, HINGE.z - 0.03)]   # (y, z): 前の下・前の上・後ろ
    verts = [(x[0], y, z) for y, z in profile] + [(x[1], y, z) for y, z in profile]
    return verts, [(0, 1, 2), (3, 5, 4), (0, 3, 4, 1), (1, 4, 5, 2), (2, 5, 3, 0)], color


make("popup_lid", [lid(1), lid(-1)] + closed([wedge((LID_X[0] + 0.02, LID_X[1] - 0.02), "black"),
                                               wedge((-LID_X[1] + 0.02, -LID_X[0] - 0.02), "black")]),
     origin=HINGE, parent=popup)
make("light_head", closed(both((LID_X[0] + 0.05, LID_X[1] - 0.05), (edge.y, edge.y + 0.02), (edge.z - 0.185, edge.z - 0.02), "white")),
     origin=HINGE, parent=popup)
# 光の出る位置と向き（矢印の Empty。名前は beam_head で始める）。開いた姿でレンズの真ん中から水平に真正面（-Y）を向くように置き、
# 閉じた姿へ倒してふたの子にする。ふたと一緒に動くので、開いている途中は光が振り上がり、半目なら下を照らす
for index, side in enumerate((1, -1)):
    beam = bpy.data.objects.new("beam_head" if index == 0 else "beam_head.001", None)
    beam.empty_display_type = 'SINGLE_ARROW'
    beam.empty_display_size = 0.3
    at = Vector((side * LID_MID, edge.y, edge.z - 0.10))
    turn = Matrix.Translation(HINGE) @ Matrix.Rotation(math.radians(OPEN), 4, 'X') @ Matrix.Translation(-HINGE)
    beam.parent = popup
    beam.location = (turn @ at) - HINGE
    # 矢印は Empty のローカル +Z。X まわりに 90 度で -Y（前）を向く。そこへ閉じた姿のぶん（OPEN）を足す
    beam.rotation_mode = 'XYZ'
    beam.rotation_euler = (math.radians(90.0 + OPEN), 0.0, 0.0)
    car.objects.link(beam)
popup.rotation_mode = 'XYZ'

# --- 付け替える部品（リアウイング。両端の脚で立つ、車幅いっぱいの板） ---
wing = both((0.90, 0.98), (2.50, 2.78), (1.10, 1.32), "red")
wing.append(box((-1.00, 1.00), (2.45, 2.82), (1.32, 1.36), "red"))
make("part_rear_wing-sample_wing", wing)

# --- 付け替える部品（オーバーフェンダー。タイヤハウスのふちに沿って外へ張り出す） ---
flare = []
STEPS = ARCH_SIDES // 2   # タイヤハウスの角柱と角を合わせる
for side in (1, -1):
    for ay in (-AXLE, AXLE):
        for i in range(STEPS):
            ring = []
            for radius in (ARCH + 0.004, ARCH + 0.10):
                for a in (math.pi * i / STEPS, math.pi * (i + 1) / STEPS):
                    for x in (0.99, 1.14):
                        ring.append((side * x, ay + radius * math.cos(a), TIRE + radius * math.sin(a)))
            # 箱と同じ並び（下の 4 点・上の 4 点）へ直す
            a0x0, a0x1, a1x0, a1x1, b0x0, b0x1, b1x0, b1x1 = ring
            flare.append(([a0x0, a0x1, a1x1, a1x0, b0x0, b0x1, b1x1, b1x0], BOX_FACES, "dark"))
make("part_fender-sample_fender", flare, outward=True)
for poly in bpy.data.objects["part_fender-sample_fender"].data.polygons:
    poly.use_smooth = False

# --- シフトレバー（センターコンソールの上。段に合わせて H 型に倒れる） ---
PIVOT = (0.0, 0.10, 0.50)
shifter = make("shifter", [box((-0.015, 0.015), (0.085, 0.115), (0.50, 0.70), "silver"),
                           box((-0.035, 0.035), (0.065, 0.135), (0.70, 0.77), "black")], origin=PIVOT)
shifter.rotation_mode = 'XYZ'

# --- ペダル（運転席の足元。上の端を軸に吊ってあり、踏むと下の端が前へ動く） ---
PEDAL_REST = 20.0   # 踏んでいないときの傾き [度]（下の端が運転者のほうへ出ている）


def pedal(name, x):
    pivot = Vector((x, TUB_Y[0] + 0.03, FLOOR + 0.30))
    turn = Matrix.Translation(pivot) @ Matrix.Rotation(math.radians(PEDAL_REST), 4, 'X') @ Matrix.Translation(-pivot)
    verts, faces, color = box((x - 0.035, x + 0.035), (pivot.y - 0.008, pivot.y + 0.008), (FLOOR + 0.10, FLOOR + 0.30), "silver")
    obj = make(name, [([tuple(turn @ Vector(v)) for v in verts], faces, color)], origin=pivot)
    obj.rotation_mode = 'XYZ'
    return obj


accel_pedal = pedal("pedal_accel", -0.52)    # 運転席は右（-X）。アクセルはいちばん右
brake_pedal = pedal("pedal_brake", -0.39)
clutch_pedal = pedal("pedal_clutch", -0.26)


def animate(obj, name, axis, degrees, first, last, linear):
    """回転のキーを 2 つ打って、アクションに名前を付ける（この名前を車の JSON の clip に書く）。"""
    edit = bpy.context.preferences.edit
    before = edit.keyframe_new_interpolation_type
    edit.keyframe_new_interpolation_type = 'LINEAR' if linear else 'BEZIER'
    rotation = [0.0, 0.0, 0.0]
    obj.rotation_euler = rotation
    obj.keyframe_insert("rotation_euler", frame=first)
    rotation[axis] = math.radians(degrees)
    obj.rotation_euler = rotation
    obj.keyframe_insert("rotation_euler", frame=last)
    obj.animation_data.action.name = name
    edit.keyframe_new_interpolation_type = before   # 開いている Blender の設定を変えたままにしない


animate(popup, "PopUp", 0, -OPEN, 0, 12, False)     # 閉 → 開（0.5 秒）
animate(accel_pedal, "Accel", 0, -PEDAL_REST, 0, 6, True)        # 離している → 踏み切る（板が垂直になる）
animate(brake_pedal, "BrakePedal", 0, -PEDAL_REST, 0, 6, True)
animate(clutch_pedal, "ClutchPedal", 0, -PEDAL_REST, 0, 6, True)
animate(needle, "Boost", 2, -270, 0, 12, True)      # 7 時 → 時計回りに 5 時まで

# シフトレバー。段の値（R=-1・N=0・1〜5）の順に 4 フレームおきに姿勢を置く。車の JSON の range [-1, 5] が
# クリップの頭から尻に当たるので、段がそのままキーの位置に来る。X の正で前へ、Y の正で左へ倒れる
FORE, SIDE = 12.0, 10.0
GATE = [(-FORE, -SIDE), (0.0, 0.0), (FORE, SIDE), (-FORE, SIDE), (FORE, 0.0), (-FORE, 0.0), (FORE, -SIDE)]   # R・N・1・2・3・4・5
for step, (fore, side) in enumerate(GATE):
    shifter.rotation_euler = (math.radians(fore), math.radians(side), 0.0)
    shifter.keyframe_insert("rotation_euler", frame=step * 4)
shifter.animation_data.action.name = "Shift"
scene.frame_start, scene.frame_end = 0, 24
scene.frame_set(0)

# 車だけを選んで書き出す（ゲージや元からあるオブジェクトを入れない）
bpy.ops.object.select_all(action='DESELECT')
for obj in car.objects:
    obj.select_set(True)
bpy.context.view_layer.objects.active = car.objects["body"]
# ファイルブラウザが覚えているフォルダ（既定はその人のドキュメント）を消す。残すと絶対パスが .blend に入る
for screen in bpy.data.screens:
    for area in screen.areas:
        for space in area.spaces:
            if space.type == 'FILE_BROWSER' and space.params is not None:
                space.params.directory = b"/" * 1000   # 先に長い文字で埋める（短い文字を入れるだけだと、後ろに前の中身が残る）
                space.params.directory = b"//"
bpy.ops.wm.save_as_mainfile(filepath=blend_path)
bpy.ops.export_scene.gltf(filepath=glb_path, export_format='GLB', export_image_format='NONE', use_selection=True)
result = {"blender": bpy.app.version_string, "objects": sorted(o.name for o in car.objects),
          "faces": {o.name: len(o.data.polygons) for o in car.objects if o.type == 'MESH'},
          "actions": sorted(a.name for a in bpy.data.actions), "glb": glb_path, "blend": blend_path}
print("書き出しました", glb_path)
