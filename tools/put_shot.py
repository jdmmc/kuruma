"""最後に撮ったスクリーンショットを、サイトの画像（website/img/<名前>.jpg）にする。

python tools/put_shot.py <名前> [スクリーンショットのフォルダ]
16:9 に中央で切り、1600x900 の jpg にする。フォルダを省くと、runs/ の下のすべての screenshots から最新の 1 枚を選ぶ。
"""
import sys
from pathlib import Path

from PIL import Image

root = Path(__file__).resolve().parent.parent
# 版とローダーで撮る場所が違うので、フォルダを省いたら全部の開発環境から探す
pngs = Path(sys.argv[2]).glob("*.png") if len(sys.argv) > 2 else (root / "runs").glob("*/*/screenshots/*.png")
latest = max(pngs, key=lambda p: p.stat().st_mtime)
image = Image.open(latest).convert("RGB")
w, h = image.size
if abs(w / h - 16 / 9) > 0.01:
    nw, nh = min(w, int(h * 16 / 9)), min(h, int(w * 9 / 16))
    left, top = (w - nw) // 2, (h - nh) // 2
    image = image.crop((left, top, left + nw, top + nh))
out = root / "website" / "img" / (sys.argv[1] + ".jpg")
image.resize((1600, 900), Image.LANCZOS).save(out, quality=86, optimize=True)
print(latest.name, "->", out.name, f"({w}x{h})")
