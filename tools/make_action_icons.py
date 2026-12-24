# -*- coding: utf-8 -*-
"""アクションのラジアルメニュー（Shift）のアイコンを描く。

- textures/gui/action_icons.png … 32px の絵を横に並べた 1 枚。並びは `CarActions.BUILT_IN` と同じ
  （クラクション・ヘッドライト・カメラ・セッティング・降りる・メニュー・レース）

<b>透明の地に白で描く。</b>色はゲームの側が掛ける（ふつうは文字の色、選んでいる枠では黒、使えないときは灰色）ので、
絵に色を付けない。8 倍の大きさで描いてから縮める（縁を滑らかにするため）。

    python tools/make_action_icons.py
"""
import os

from PIL import Image, ImageDraw

OUT = "core/src/main/resources/assets/kurumamod/textures/gui/action_icons.png"
SIZE = 32          # 1 つの大きさ [px]
S = 8              # 描くときの倍率
N = SIZE * S       # 描くときの 1 辺（256）
W = 20             # 線の太さ（256 の升目で）


def line(d, points, width=W):
    """端の丸い折れ線。"""
    d.line(points, fill=255, width=width, joint="curve")
    r = width / 2
    for x, y in (points[0], points[-1]):
        d.ellipse((x - r, y - r, x + r, y + r), fill=255)


def horn(d):
    # ラッパと、出ていく音
    d.polygon([(36, 104), (92, 104), (150, 56), (150, 200), (92, 152), (36, 152)], fill=255)
    d.arc((150 - 44, 128 - 44, 150 + 44, 128 + 44), -42, 42, fill=255, width=18)
    d.arc((150 - 84, 128 - 84, 150 + 84, 128 + 84), -42, 42, fill=255, width=18)


def headlights(d):
    # 右にふくらんだ灯体と、左へ出る光
    d.chord((70, 52, 230, 204), -90, 90, fill=255)
    for y in (76, 128, 180):
        line(d, [(30, y), (112, y)], 18)


def camera(d):
    d.rounded_rectangle((32, 84, 224, 200), radius=20, fill=255)
    d.rounded_rectangle((92, 56, 164, 100), radius=10, fill=255)
    d.ellipse((128 - 40, 142 - 40, 128 + 40, 142 + 40), fill=0)
    d.ellipse((128 - 20, 142 - 20, 128 + 20, 142 + 20), fill=255)


def tuning(d):
    # つまみの付いた 3 本の調整の線
    for y, x in ((68, 164), (128, 92), (188, 176)):
        line(d, [(40, y), (216, y)], 14)
        d.ellipse((x - 30, y - 30, x + 30, y + 30), fill=0)
        d.ellipse((x - 22, y - 22, x + 22, y + 22), fill=255)


def dismount(d):
    # 右が開いた枠から、外へ出る矢印
    line(d, [(140, 44), (48, 44), (48, 212), (140, 212)])
    line(d, [(100, 128), (190, 128)])
    d.polygon([(172, 80), (232, 128), (172, 176)], fill=255)


def menu(d):
    for y in (72, 128, 184):
        line(d, [(48, y), (208, y)], 24)


def race(d):
    # 市松の旗
    line(d, [(56, 40), (56, 220)], 16)
    cell = 36
    left, top = 72, 44
    for row in range(3):
        for col in range(4):
            if (row + col) % 2 == 0:
                d.rectangle((left + col * cell, top + row * cell,
                             left + (col + 1) * cell - 1, top + (row + 1) * cell - 1), fill=255)
    d.rectangle((left, top, left + 4 * cell, top + 3 * cell), outline=255, width=8)


ICONS = [horn, headlights, camera, tuning, dismount, menu, race]


def half_eye(d):
    # 半分だけ開いたリトラ: ふたの線と、その下からのぞく灯体
    line(d, [(36, 92), (220, 92)], 24)
    d.chord((64, 48, 192, 176), 0, 180, fill=255)
    d.rectangle((64, 104, 192, 122), fill=0)
    for x1, x2 in ((84, 68), (128, 128), (172, 188)):
        line(d, [(x1, 196), (x2, 228)], 16)


def narrow_eye(d):
    # ほとんど閉じたリトラ: ふたの線のすぐ下に細い灯体
    line(d, [(36, 112), (220, 112)], 24)
    d.rounded_rectangle((72, 138, 184, 160), radius=11, fill=255)
    for x1, x2 in ((92, 80), (128, 128), (164, 176)):
        line(d, [(x1, 188), (x2, 216)], 16)


def eye_step(d):
    # 開きの段: 下から上へ長くなる 4 本
    for i, half in enumerate((36, 56, 76, 96)):
        y = 204 - i * 50
        line(d, [(128 - half, y), (128 + half, y)], 22)


# 見本パックが輪に足すアクションのアイコン（1 枚に 1 つ。カーパックのアイコンの見本）
EXAMPLE_ICONS = {
    "carpack/example/assets/kurumamod_example_carpack/textures/gui/action_half_eye.png": half_eye,
    "carpack/example/assets/kurumamod_example_carpack/textures/gui/action_narrow_eye.png": narrow_eye,
    "carpack/example/assets/kurumamod_example_carpack/textures/gui/action_eye_step.png": eye_step,
}


def tile_of(draw):
    mask = Image.new("L", (N, N), 0)
    draw(ImageDraw.Draw(mask))
    tile = Image.new("RGBA", (SIZE, SIZE), (255, 255, 255, 255))
    tile.putalpha(mask.resize((SIZE, SIZE), Image.LANCZOS))
    return tile


def main():
    sheet = Image.new("RGBA", (SIZE * len(ICONS), SIZE), (255, 255, 255, 0))
    for i, draw in enumerate(ICONS):
        sheet.paste(tile_of(draw), (i * SIZE, 0))
    sheet.save(OUT)
    print("%s  %dx%d" % (OUT, sheet.width, sheet.height))
    for path, draw in EXAMPLE_ICONS.items():
        os.makedirs(os.path.dirname(path), exist_ok=True)
        tile_of(draw).save(path)
        print(path)


if __name__ == "__main__":
    main()
