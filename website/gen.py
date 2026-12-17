"""KurumaMod の紹介サイトを書き出す。全ページのヘッダー・フッター・言語切り替えを揃えるため。

使い方: python website/gen.py
書き出し先はこのスクリプトのあるフォルダ（website/）。カーパック作成ガイドは
website/guide-src/PACK_CREATE_GUIDE.html を読む（ガイドはサイトにだけ置く。見本パックには入れない）。どちらも引数で差し替えられる（gen.py <出力> <ガイド>）。
英語が既定。日本語は <span data-l="ja"> で並べて持ち、site.js が切り替える。
"""
import hashlib
import html
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE

CF = "https://www.curseforge.com/minecraft/mc-mods/kuruma"
MR = "https://modrinth.com/mod/kuruma"

# ボタンの中のロゴ（Simple Icons）。色は文字色に合わせる
ICON_CHECK = '<svg class="check" viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>'
ICON_CF = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M18.326 9.2145S23.2261 8.4418 24 6.1882h-7.5066V4.4H0l2.0318 2.3576V9.173s5.1267-.2665 7.1098 1.2372c2.7146 2.516-3.053 5.917-3.053 5.917L5.0995 19.6c1.5465-1.4726 4.494-3.3775 9.8983-3.2857-2.0565.65-4.1245 1.6651-5.7344 3.2857h10.9248l-1.0288-3.2726s-7.918-4.6688-.8336-7.1127z"/></svg>'
ICON_MR = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12.252.004a11.78 11.768 0 0 0-8.92 3.73 11 10.999 0 0 0-2.17 3.11 11.37 11.359 0 0 0-1.16 5.169c0 1.42.17 2.5.6 3.77.24.759.77 1.899 1.17 2.529a12.3 12.298 0 0 0 8.85 5.639c.44.05 2.54.07 2.76.02.2-.04.22.1-.26-1.7l-.36-1.37-1.01-.06a8.5 8.489 0 0 1-5.18-1.8 5.34 5.34 0 0 1-1.3-1.26c0-.05.34-.28.74-.5a37.572 37.545 0 0 1 2.88-1.629c.03 0 .5.45 1.06.98l1 .97 2.07-.43 2.06-.43 1.47-1.47c.8-.8 1.48-1.5 1.48-1.52 0-.09-.42-1.63-.46-1.7-.04-.06-.2-.03-1.02.18-.53.13-1.2.3-1.45.4l-.48.15-.53.53-.53.53-.93.1-.93.07-.52-.5a2.7 2.7 0 0 1-.96-1.7l-.13-.6.43-.57c.68-.9.68-.9 1.46-1.1.4-.1.65-.2.83-.33.13-.099.65-.579 1.14-1.069l.9-.9-.7-.7-.7-.7-1.95.54c-1.07.3-1.96.53-1.97.53-.03 0-2.23 2.48-2.63 2.97l-.29.35.28 1.03c.16.56.3 1.16.31 1.34l.03.3-.34.23c-.37.23-2.22 1.3-2.84 1.63-.36.2-.37.2-.44.1-.08-.1-.23-.6-.32-1.03-.18-.86-.17-2.75.02-3.73a8.84 8.839 0 0 1 7.9-6.93c.43-.03.77-.08.78-.1.06-.17.5-2.999.47-3.039-.01-.02-.1-.02-.2-.03Zm3.68.67c-.2 0-.3.1-.37.38-.06.23-.46 2.42-.46 2.52 0 .04.1.11.22.16a8.51 8.499 0 0 1 2.99 2 8.38 8.379 0 0 1 2.16 3.449 6.9 6.9 0 0 1 .4 2.8c0 1.07 0 1.27-.1 1.73a9.37 9.369 0 0 1-1.76 3.769c-.32.4-.98 1.06-1.37 1.38-.38.32-1.54 1.1-1.7 1.14-.1.03-.1.06-.07.26.03.18.64 2.56.7 2.78l.06.06a12.07 12.058 0 0 0 7.27-9.4c.13-.77.13-2.58 0-3.4a11.96 11.948 0 0 0-5.73-8.578c-.7-.42-2.05-1.06-2.25-1.06Z"/></svg>'
CF_BASIC = "https://www.curseforge.com/minecraft/mc-mods/kurumabasiccarpack"
MR_BASIC = "https://modrinth.com/mod/kurumabasiccarpack"
CF_EXAMPLE = "https://www.curseforge.com/minecraft/mc-mods/kurumaexamplecarpack"
# コミュニティのカーパック（トップの「車を追加する」に載せる）
CF_DREAM_DRIFT = "https://www.curseforge.com/minecraft/mc-mods/dream-drift-pack"
GUIDE = "guide.html"
DISCORD = "https://discord.gg/q3YNqaveRd"
X = "https://x.com/kurumamod"
# 寄付の窓口。MOD は無料のままで、寄付は任意（特典は付けない）。ロゴは Simple Icons の Ko-fi
KOFI = "https://ko-fi.com/jdmmc"
# Ko-fi の公式のボタン（Widget_2）。id と色は Ko-fi の管理画面が出したコードのまま
KOFI_ID = "B6Q52B1A8T"
KOFI_COLOR = "#72a4f2"
ICON_KOFI = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M11.351 2.715c-2.7 0-4.986.025-6.83.26C2.078 3.285 0 5.154 0 8.61c0 3.506.182 6.13 1.585 8.493 1.584 2.701 4.233 4.182 7.662 4.182h.83c4.209 0 6.494-2.234 7.637-4a9.5 9.5 0 0 0 1.091-2.338C21.792 14.688 24 12.22 24 9.208v-.415c0-3.247-2.13-5.507-5.792-5.87-1.558-.156-2.65-.208-6.857-.208m0 1.947c4.208 0 5.09.052 6.571.182 2.624.311 4.13 1.584 4.13 4v.39c0 2.156-1.792 3.844-3.87 3.844h-.935l-.156.649c-.208 1.013-.597 1.818-1.039 2.546-.909 1.428-2.545 3.064-5.922 3.064h-.805c-2.571 0-4.831-.883-6.078-3.195-1.09-2-1.298-4.155-1.298-7.506 0-2.181.857-3.402 3.012-3.714 1.533-.233 3.559-.26 6.39-.26m6.547 2.287c-.416 0-.65.234-.65.546v2.935c0 .311.234.545.65.545 1.324 0 2.051-.754 2.051-2s-.727-2.026-2.052-2.026m-10.39.182c-1.818 0-3.013 1.48-3.013 3.142 0 1.533.858 2.857 1.949 3.897.727.701 1.87 1.429 2.649 1.896a1.47 1.47 0 0 0 1.507 0c.78-.467 1.922-1.195 2.623-1.896 1.117-1.039 1.974-2.364 1.974-3.897 0-1.662-1.247-3.142-3.039-3.142-1.065 0-1.792.545-2.338 1.298-.493-.753-1.246-1.298-2.312-1.298"/></svg>'
# 公開先。OGP の画像とページの URL は絶対 URL でないと X や Discord が読めない
SITE = "https://kuruma.jdm-mc.com/"
DEFAULT_DESC = "A driving mod for Minecraft with real car physics: suspension, weight transfer, tyre grip, engine and gearbox. Minecraft 1.20.1, 1.21.1 and 26.3 on Forge, NeoForge and Fabric."


def T(en, ja=None):
    """英日を並べる。ja を省くか同じなら 1 つだけ。"""
    if ja is None or ja == en:
        return en
    return f'<span data-l="en">{en}</span><span data-l="ja">{ja}</span>'


def ALT(en, ja):
    return f'alt="{en}" data-alt-ja="{ja}"'


def SHOT(name, alt, note, top=32, align=None, whole=False):
    """スクリーンショットを差し込む。img/<name>.jpg があれば出し、<name>-ja.jpg もあれば言語で切り替える。
    <b>まだ無ければプレースホルダー</b>（点線の枠に、置くファイル名と写すもの）。撮って置けば、作り直すだけで入れ替わる。
    枠（.media）は 16:10 で、16:9 のスクリーンショットは左右が切れる。画面の端に見せたいものがあるときは
    align に "right" か "left" を渡して、そちらの端に寄せる（object-position）。
    両端とも見せたい画面（左右いっぱいに中身がある GUI）は whole=True で、枠を 16:9 にして切らない。"""
    style = f'margin-top:{top}px' + (';aspect-ratio:16/9' if whole else '')
    pos = f' style="object-position:{align} center"' if align else ''
    en = HERE / "img" / f"{name}.jpg"
    ja = HERE / "img" / f"{name}-ja.jpg"
    if en.exists():
        if ja.exists():
            body = T(f'<img src="img/{name}.jpg" alt="{alt[0]}"{pos}>', f'<img src="img/{name}-ja.jpg" alt="{alt[1]}"{pos}>')
        else:
            body = f'<img src="img/{name}.jpg" {ALT(*alt)}{pos}>'
        return f'<div class="media" style="{style}">{body}</div>'
    return (f'<div class="media" style="{style};aspect-ratio:16/9;display:flex;align-items:center;justify-content:center;'
            f'border:2px dashed #b9bec6;border-radius:12px;background:#f3f4f6;color:#6b7280;text-align:center;padding:24px">'
            f'<div><div style="font:600 15px/1.4 monospace">img/{name}.jpg</div>'
            f'<div style="margin-top:6px;font-size:14px">{T(*note)}</div></div></div>')


HEAD = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
{meta}
<script>
// 描く前に言語を決める（英語が既定。?lang=ja か前回の選択で日本語）
(function () {{
  var lang = 'en';
  try {{ lang = localStorage.getItem('kuruma-lang') || lang; }} catch (e) {{}}
  var q = /[?&]lang=(en|ja)/.exec(location.search);
  if (q) lang = q[1];
  document.documentElement.setAttribute('data-lang', lang);
  document.documentElement.lang = lang;
}})();
</script>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Archivo:wdth,wght@62..125,300..800&family=Noto+Sans+JP:wght@300;400;500;700&display=swap">
<link rel="stylesheet" href="style.css">
<link rel="stylesheet" href="pages.css">
<link rel="stylesheet" href="guide.css">
<link rel="stylesheet" href="play.css">
</head>
<body data-title-en="{title}" data-title-ja="{title_ja}">
"""

HEADER = f"""<header class="bar">
  <div class="wrap">
    <nav class="menu" aria-label="Main">
      <button class="menu-btn" type="button" aria-expanded="false" aria-controls="menu-links" aria-label="Menu / メニュー"><span></span></button>
      <div class="menu-links" id="menu-links">
        <a href="index.html">{T("Home", "トップ")}</a>
        <a href="features.html">{T("Features", "特徴")}</a>
        <a href="race.html">{T("Racing", "レース")}</a>
        <a href="shaders.html">{T("Shaders", "シェーダー")}</a>
        <a href="play.html">{T("How to play", "遊び方")}</a>
        <a href="guide.html">{T("Car Pack Guide", "作成ガイド")}</a>
      </div>
    </nav>
    <a class="wordmark" href="index.html" aria-label="KurumaMod">KURUMA</a>
    <div class="tools">
      <button class="lang" type="button" id="lang-toggle" aria-label="Switch language / 言語を切り替え">
        <svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c2.6 2.6 3.9 5.6 3.9 9s-1.3 6.4-3.9 9c-2.6-2.6-3.9-5.6-3.9-9s1.3-6.4 3.9-9z"/></svg>
        <span class="lang-t" data-l="en">日本語</span><span class="lang-t" data-l="ja">English</span>
      </button>
      <a class="dl" href="download.html" aria-label="Download / ダウンロード"><svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg><span class="dl-t">{T("Download", "ダウンロード")}</span></a>
    </div>
  </div>
</header>
"""

FOOTER = f"""<footer>
  <div class="wrap">
    <a class="wordmark" href="index.html">KURUMA</a>
    <div class="cols">
      <div><h4>KurumaMod</h4><ul><li><a href="index.html">{T("Home", "トップ")}</a></li><li><a href="download.html">{T("Download", "ダウンロード")}</a></li><li><a href="features.html">{T("Features", "特徴")}</a></li><li><a href="race.html">{T("Racing", "レース")}</a></li><li><a href="shaders.html">{T("Shaders", "シェーダー")}</a></li><li><a href="play.html">{T("Player Guide", "プレイヤーガイド")}</a></li></ul></div>
      <div><h4>{T("Car Pack Guide", "作成ガイド")}</h4><ul><li><a href="guide.html">{T("Overview", "はじめに")}</a></li><li><a href="guide-prep.html">{T("Setup", "準備")}</a></li><li><a href="guide-car.html">{T("Car", "車")}</a></li><li><a href="guide-parts.html">{T("Parts", "パーツ")}</a></li><li><a href="guide-wheel.html">{T("Wheel", "ホイール")}</a></li><li><a href="guide-tire.html">{T("Tyre", "タイヤ")}</a></li><li><a href="guide-ship.html">{T("Shipping", "配布")}</a></li></ul></div>
      <div><h4>{T("Download", "ダウンロード")}</h4><ul><li><a href="download.html">{T("KurumaMod jars", "KurumaMod の jar")}</a></li><li><a href="{CF}">CurseForge</a></li><li><a href="{MR}">Modrinth</a></li><li><a href="{CF_BASIC}">Basic Car Pack</a></li><li><a href="{CF_EXAMPLE}">Example Car Pack</a></li></ul></div>
      <div><h4>{T("Community", "コミュニティ")}</h4><ul><li><a href="{DISCORD}">Discord</a></li><li><a href="{X}">X @kurumamod</a></li><li><a href="{KOFI}">{T("Support on Ko-fi", "Ko-fi で支援する")}</a></li></ul></div>
    </div>
    <div class="legal">
      <p>{T("KurumaMod is a free Minecraft mod licensed under GPL-3.0-only. Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.",
            "KurumaMod は GPL-3.0-only の無料の Minecraft MOD です。Minecraft 公式の製品ではなく、Mojang・Microsoft の承認を受けたものでも、関係するものでもありません。")}</p>
      <p>{T("Car names refer to the in-game models. This site is not affiliated with any car manufacturer.",
            "車名はゲーム内の車種名です。このサイトは自動車メーカーとは関係ありません。")}</p>
    </div>
  </div>
</footer>
<script src="site.js"></script>
</body>
</html>
"""


# Google アナリティクス（GA4）。本番のホストで開いたときだけ読み込む。
# 手元でファイルを開いたときや localhost で確認しているときに計測が混ざらないよう、
# gtag.js そのものをホスト名を見てから差し込む（タグを書かないビルドを分けると、上げ忘れが起きる）
GA_ID = "G-4NCQ47HCMC"
GA_HOST = "kuruma.jdm-mc.com"
GA_TAG = f"""<!-- Google tag (gtag.js)。本番（{GA_HOST}）でだけ読み込む -->
<script>
if (location.hostname === '{GA_HOST}') {{
  var ga = document.createElement('script');
  ga.async = true;
  ga.src = 'https://www.googletagmanager.com/gtag/js?id={GA_ID}';
  document.head.appendChild(ga);
  window.dataLayer = window.dataLayer || [];
  function gtag(){{dataLayer.push(arguments);}}
  gtag('js', new Date());
  gtag('config', '{GA_ID}');
}}
</script>"""

# トップページの紹介動画
YOUTUBE_ID = "JU7b6dO_U5s"


def youtube(video_id):
    # youtube-nocookie.com は再生するまで Cookie を置かない。loading="lazy" で、
    # スクロールして近づくまでプレイヤーを読み込まない（ページの表示を遅くしない）
    return (f'<iframe src="https://www.youtube-nocookie.com/embed/{video_id}" title="KurumaMod" loading="lazy" '
            'allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share" '
            'referrerpolicy="strict-origin-when-cross-origin" allowfullscreen></iframe>')


# 書き出したページの URL。最後に sitemap.xml へ並べる
PAGES = []


def external_links(html_text):
    """外部サイトへのリンクを新しいタブで開く（サイトの中のリンクはそのまま）。"""
    def link(m):
        tag = m.group(0)
        if 'target=' in tag or m.group(1).startswith(SITE):
            return tag
        return tag[:-1] + ' target="_blank" rel="noopener">'
    return re.sub(r'<a\s[^>]*href="(https?://[^"]*)"[^>]*>', link, html_text)


def fit_labels(html):
    """スマホで縦に積む表（table.compare.fit）の各セルへ、列の見出しを data-en / data-ja で持たせる。"""
    def table(m):
        body = m.group(0)
        heads = []
        for th in re.findall(r'<th scope="col">(.*?)</th>', body):
            pair = re.findall(r'<span data-l="(?:en|ja)">(.*?)</span>', th)
            heads.append((pair[0], pair[1]) if len(pair) == 2 else (th, th))

        def row(r):
            index = 0

            def cell(c):
                nonlocal index
                index += 1
                if 'colspan' in c.group(1) or index >= len(heads):
                    return c.group(0)
                en, ja = heads[index]
                return f'<td data-en="{en}" data-ja="{ja}"{c.group(1)}>'
            return re.sub(r'<td([^>]*)>', cell, r.group(0))
        return re.sub(r'<tr>.*?</tr>', row, body, flags=re.S)
    return re.sub(r'<table class="compare fit">.*?</table>', table, html, flags=re.S)


def stamped(text):
    """CSS と JS の URL に中身のハッシュを付ける。直したのにブラウザーが古いファイルを使い続けるのを防ぐ。"""
    def stamp(m):
        return f'{m.group(0)}?v={hashlib.sha256((HERE / m.group(0)).read_bytes()).hexdigest()[:8]}'
    return re.sub(r'(?<=")(?:style|pages|guide|play)\.css(?=")|(?<=")site\.js(?=")', stamp, text)


def page(name, title, title_ja, body, desc=DEFAULT_DESC, image="img/ogp.jpg"):
    body = fit_labels(body)
    url = SITE + ("" if name == "index.html" else name)
    PAGES.append(url)
    meta = "\n".join([
        GA_TAG,
        f'<meta name="description" content="{html.escape(desc)}">',
        '<link rel="icon" href="favicon.ico" sizes="any">',
        '<link rel="icon" href="img/favicon.png" type="image/png">',
        '<link rel="apple-touch-icon" href="img/apple-touch-icon.png">',
        f'<link rel="canonical" href="{url}">',
        '<meta property="og:type" content="website">',
        '<meta property="og:site_name" content="KurumaMod">',
        f'<meta property="og:title" content="{html.escape(title)}">',
        f'<meta property="og:description" content="{html.escape(desc)}">',
        f'<meta property="og:url" content="{url}">',
        f'<meta property="og:image" content="{SITE + image}">',
        '<meta name="twitter:card" content="summary_large_image">',
        '<meta name="twitter:site" content="@kurumamod">',
    ])
    (OUT / name).write_text(stamped(HEAD.format(title=title, title_ja=title_ja, meta=meta) + external_links(HEADER + body + DL_MODAL + FOOTER)), encoding="utf-8")


def visual(m):
    if m.get("img"):
        return f'<img src="img/{m["img"]}" {ALT(*m["alt"])}>'
    return f'<div class="plate"><span>{m["plate"]}</span></div>'


def figs(items, light=False):
    cls = "figures light" if light else "figures"
    out = []
    for v, u, l in items:
        unit = f"<small>{u}</small>" if u else ""
        out.append(f"<div><b>{v}{unit}</b><span>{T(*l)}</span></div>")
    return f'<div class="{cls}">{"".join(out)}</div>'


# 公式サイトで直接配る jar。リリースのたびに、公開した jar（CurseForge・Modrinth へ上げたものと同じファイル）を
# website/dl/ に置き、RELEASE を上げて作り直す。jar は git に入れない（.gitignore）。大きさと SHA-256 は
# dl/files.json に書き残すので、jar が手元に無いマシンでも同じページを作り直せる
RELEASE = "2.3.0"
DL = HERE / "dl"
ICON_DL = '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg>'


def dl_listing():
    """dl/ にある jar の大きさと SHA-256 を files.json へ足し、全体を返す。"""
    DL.mkdir(exist_ok=True)
    listing_file = DL / "files.json"
    listing = json.loads(listing_file.read_text(encoding="utf-8")) if listing_file.exists() else {}
    for jar in sorted(DL.glob("*.jar")):
        data = jar.read_bytes()
        listing[jar.name] = {"size": len(data), "sha256": hashlib.sha256(data).hexdigest()}
    listing_file.write_text(json.dumps(listing, indent="\t", sort_keys=True) + "\n", encoding="utf-8", newline="\n")
    return listing


DL_FILES = dl_listing()
DL_SHOWN = []


# 配る jar の一覧（ローダー、Minecraft の版、表に出すローダー名、要るローダーの版）。表とダウンロードのモーダルが使う
DL_BUILDS = [
    ("forge", "1.20.1", "Forge", "47.4.22 or later", "47.4.22 以上"),
    ("neoforge", "1.21.1", "NeoForge", "21.1 or later", "21.1 以上"),
    ("fabric", "1.21.1", "Fabric", "Loader 0.16.14 or later + Fabric API", "Loader 0.16.14 以上 + Fabric API"),
    ("forge", "26.3", "Forge", "66.1.5 or later", "66.1.5 以上"),
    ("neoforge", "26.3", "NeoForge", "26.3.0.101 or later", "26.3.0.101 以上"),
    ("fabric", "26.3", "Fabric", "Loader 0.20.1 or later + Fabric API", "Loader 0.20.1 以上 + Fabric API"),
]


def dl_name(loader, mc):
    name = f"kurumamod-{loader}-{mc}-{RELEASE}.jar"
    if name not in DL_FILES:
        sys.exit(f"{name} が website/dl/ にも dl/files.json にも無い。公開した jar を website/dl/ に置くこと")
    return name


def dl_size(name):
    return f"{DL_FILES[name]['size'] / 1048576:.1f} MB"


def dl_jar(loader, mc):
    """ダウンロードの表の 1 マス。jar へのリンクと、要るローダーの版・ファイルの大きさ。押すとその版とローダーを選んだ状態でモーダルが開く（site.js）。"""
    need_en, need_ja = next(b[3:] for b in DL_BUILDS if b[:2] == (loader, mc))
    name = dl_name(loader, mc)
    DL_SHOWN.append(name)
    return (f'<a class="dl-jar" href="dl/{name}" download data-dl-mc="{mc}" data-dl-loader="{loader}">{ICON_DL}{T("Download", "ダウンロード")}</a>'
            f'<small class="ver">{T(need_en, need_ja)} · {dl_size(name)}</small>')


def dl_modal():
    """ダウンロードのモーダル。#download へのリンクを押すと site.js が開く（スクリプトが無ければ表へ飛ぶだけ）。"""
    builds = [{"mc": mc, "loader": loader, "label": label, "file": dl_name(loader, mc), "size": dl_size(dl_name(loader, mc)),
               "en": en, "ja": ja} for loader, mc, label, en, ja in DL_BUILDS]
    return f"""<dialog class="dl-modal" id="dl-modal" aria-labelledby="dl-modal-title" data-builds="{html.escape(json.dumps(builds, ensure_ascii=False))}">
  <form method="dialog"><button class="x" aria-label="Close / 閉じる"></button></form>
  <div class="eyebrow">KurumaMod {RELEASE}</div>
  <h2 id="dl-modal-title">{T("Download", "ダウンロード")}</h2>
  <label><span>Minecraft</span><select id="dl-mc" autofocus></select></label>
  <label><span>{T("Mod loader", "MOD ローダー")}</span><select id="dl-loader"></select></label>
  <p class="need" id="dl-need"></p>
  <a class="btn" id="dl-go" href="download.html#download">{ICON_DL}{T("Direct download", "直接ダウンロード")}</a>
  <div class="or">{T("or", "または")}</div>
  <a class="btn outline" href="{CF}" target="_blank" rel="noopener" data-via="curseforge">{ICON_CF}{T("Download on CurseForge", "CurseForge でダウンロード")}</a>
  <a class="btn outline" href="{MR}" target="_blank" rel="noopener" data-via="modrinth">{ICON_MR}{T("Download on Modrinth", "Modrinth でダウンロード")}</a>
</dialog>
"""


# 別 MOD の KurumaMod Controller Feedback Add-on。いまはこのサイトでだけ配る（addons/feedback/gradle.properties の feedback_version）
ADDON_RELEASE = "1.0.0"


def dl_addon():
    """ダウンロードのページの、アドオンの欄。1 つの jar が Forge 1.20.1・NeoForge 1.21.1・Fabric 1.21.1 で動く。"""
    name = f"kurumamod-controller-feedback-addon-{ADDON_RELEASE}.jar"
    if name not in DL_FILES:
        sys.exit(f"{name} が website/dl/ にも dl/files.json にも無い。公開した jar を website/dl/ に置くこと")
    return f"""<h3 class="sub-title" id="addon" style="margin-top:56px;font-size:24px;font-weight:500">{T("Rumble and force feedback on 1.20.1 and 1.21.1", "1.20.1・1.21.1 の振動とフォースフィードバック")}</h3>
    <p class="lead">{T("Gamepad rumble and steering wheel force feedback on 1.20.1 and 1.21.1 need the <b>KurumaMod Controller Feedback Add-on</b>. Put it in mods/ next to KurumaMod. One jar works on Forge, NeoForge and Fabric. On 26.3 you do not need it: rumble and force feedback are built in.", "1.20.1 と 1.21.1 でパッドの振動とハンコンのフォースフィードバックを使うには、<b>KurumaMod Controller Feedback Add-on</b> が必要です。KurumaMod と一緒に mods に入れてください。1 つの jar で Forge・NeoForge・Fabric のどれでも動きます。26.3 では不要です（最初から使えます）。")}</p>
    <div class="cta-row"><a class="btn" href="dl/{name}" download>{ICON_DL}{T(f"Download the add-on {ADDON_RELEASE}", f"アドオン {ADDON_RELEASE} をダウンロード")}</a></div>
    <p class="lead"><small>{T("Bundles SDL3 (zlib license)", "SDL3 を同梱（zlib ライセンス）")} · {dl_size(name)} · SHA-256 <code style="word-break:break-all">{DL_FILES[name]['sha256']}</code></small></p>"""


DL_MODAL = dl_modal()


def dl_sums():
    """表に出した jar の SHA-256。落としたファイルが本物かを確かめたい人向け。"""
    rows = "".join(f"<li><b>{name}</b><code>{DL_FILES[name]['sha256']}</code></li>" for name in DL_SHOWN)
    return f'<details class="sums"><summary>{T("SHA-256 checksums", "SHA-256 チェックサム")}</summary><ul>{rows}</ul></details>'


def dl_buttons(m, light=False):
    first = "btn light arrow" if light else "btn arrow"
    second = "btn outline on-dark" if light else "btn outline"
    if m["pack"] == "core":
        return (f'<a class="{first}" href="{CF}">{ICON_CF}{T("Download on CurseForge", "CurseForge でダウンロード")}</a>'
                f'<a class="{second}" href="{MR}">{ICON_MR}Modrinth</a>')
    return (f'<a class="{first}" href="{CF_BASIC}">{ICON_CF}{T("Get the Basic Car Pack", "Basic Car Pack を入手")}</a>'
            f'<a class="{second}" href="{MR_BASIC}">{ICON_MR}Modrinth</a>')


# 性能は KurumaMod の物理コアで測った値（平坦な舗装路・初期セッティング・パーツ無し・全開）
MODELS = {
    "s15": dict(
        file="s15.html", name="Sports Coupe", maker=("Sports Coupe", "スポーツクーペ"), pack="core",
        kind=("Sports coupe · AWD", "スポーツクーペ・4WD"), filters="sport awd",
        source=("Included with KurumaMod", "KurumaMod に標準搭載"),
        img="car-coupe.jpg", alt=("Blue Sports Coupe parked on a track", "コースに止まる青いスポーツクーペ"),
        hero="car-coupe.jpg", hero_alt=("Blue Sports Coupe parked on a track", "コースに止まる青いスポーツクーペ"),
        photo="drift.jpg", photo_alt=("Sports Coupe drifting", "ドリフトするスポーツクーペ"),
        catch=("The car you start with. And the most honest one.", "最初の 1 台は、いちばん素直な 1 台。"),
        intro=("Install KurumaMod and it's there, on six-spoke wheels. A 56% front weight bias and an even all-wheel-drive split make it turn in cleanly right up to the limit, and tell you clearly when you go past it. Cruise in automatic, or shift for yourself in manual.",
               "KurumaMod を入れたその日から乗れる標準車。6 本スポークのホイールを履いています。前 56% の荷重配分と前後等分の 4WD で、限界まで素直に曲がり、限界を越えればそれがはっきり伝わります。AT でのんびり流しても、MT で自分で回しても。"),
        figs=[("281", "PS", ("Max power", "最高出力")), ("5.0", "s", ("0-100 km/h", "0-100 km/h")), ("255", "km/h", ("Top speed", "最高速度")), ("1,200", "kg", ("Weight", "車両重量"))],
        perf=[("5.01", "s", ("0-100 km/h", "0-100 km/h")), ("13.15", "s", ("0-400 m", "0-400 m")), ("255", "km/h", ("Top speed", "最高速度")), ("4.27", "kg/PS", ("Power-to-weight", "パワーウエイトレシオ"))],
        tq=350, rt=4200, rp=6676, red=7000,
        engine=("Naturally aspirated. Peak torque at 4,200 rpm, power building to 6,680 rpm, and a limiter at 7,000. The automatic shifts where the next gear starts pulling harder, so at full throttle it holds each gear almost to the redline.",
                "自然吸気。最大トルクは 4,200rpm、出力は 6,680rpm まで伸び、7,000rpm で吹け止まります。AT は次の段のほうが強く押せる回転数で変速するので、全開ならレブの手前まできれいに引っ張ります。"),
        front=56, layout=("AWD (50 : 50)", "4WD（前後 50 : 50）"),
        chassis=("The weight sits slightly forward, so setup changes do what you expect: stiffen the front anti-roll bar for understeer, the rear for oversteer.",
                 "重心は少し前寄り。だからセッティングが素直に効きます。前のスタビを固めればアンダー、後ろを固めればオーバーへ。"),
        facts=[(("Wheelbase", "ホイールベース"), "3.15 m"), (("Track", "トレッド"), "1.90 m"), (("Suspension travel", "サスペンションストローク"), "30 cm"),
               (("Tyre diameter", "タイヤ外径"), "80 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "2,500 / 1,500 N/m"), (("Max steering angle", "最大切れ角"), "35°")],
        chassis_img="hud.jpg", chassis_alt=("Sports Coupe with gauges on screen", "回転計と速度計を表示して走るスポーツクーペ"),
        parts=[
            (("Aero", "エアロ"), ("GT wing / duck tail", "GT ウイング／ダックテール"), ("The wing makes real downforce, and you set its angle on the parts screen.", "ウイングは本当にダウンフォースを生みます。角度は換装画面で調整。"), ("Also shifts the aero balance", "前後バランスも変わる"), ""),
            (("Exhaust", "マフラー"), ("Stock / twin", "純正／2 本出し"), ("Changes the exhaust note, with a slider for how deep it sounds. Everyone nearby hears the same note.", "排気音が変わります。音の太さはスライダーで。周りの人にも同じ音で聞こえます。"), ("Effect on performance", "性能への影響"), "0"),
            (("Turbo", "タービン"), ("Stock / big turbo", "純正／ビッグタービン"), ("Boost builds with throttle and revs, adding torque on top.", "踏み込みと回転に合わせて過給が立ち上がり、トルクが上乗せされます。"), ("0-160 km/h", "0-160 km/h"), "11.3 → 8.0 s"),
            (("Tyres", "タイヤ"), ("Dirt / off-road", "ダート／オフロード"), ("Tyres for loose ground. They stop and turn better on dirt and sand.", "未舗装で強いタイヤ。土や砂の上でよく止まり、よく曲がります。"), ("Max lateral G on sand", "砂の上の最大横 G"), "0.48 → 0.68"),
        ],
        parts_img="camber.jpg", parts_alt=("Wheels with negative camber", "キャンバーを付けたホイール"),
        specs=[
            (("Dimensions and weight", "寸法・重量"), [(("Wheelbase", "ホイールベース"), "3.15 m"), (("Track", "トレッド"), "1.90 m"), (("Weight", "車両重量"), "1,200 kg"), (("Weight distribution F : R", "前後重量配分"), "56 : 44"), (("Drag area (CdA)", "空気抵抗（CdA）"), "0.78 m²")]),
            (("Engine", "エンジン"), [(("Max power", "最高出力"), "281 PS / 6,680 rpm"), (("Max torque", "最大トルク"), "350 N·m / 4,200 rpm"), (("Idle", "アイドル回転数"), "800 rpm"), (("Rev limit", "レブリミット"), "7,000 rpm"), (("Forced induction", "過給"), T("None (turbo available)", "なし（タービン装着可）"))]),
            (("Drivetrain", "駆動系"), [(("Layout", "駆動方式"), T("AWD (50 : 50)", "4WD（前後 50 : 50）")), (("Gearbox", "変速機"), T("5-speed, auto or manual", "5 速 AT／MT 切替")), (("1st / 5th", "1 速／5 速"), "4.20 / 0.85"), (("Final drive", "最終減速比"), "4.37"), (("Differential", "デフ"), T("Open", "オープン"))]),
            (("Chassis", "足まわり"), [(("Suspension travel", "サスペンションストローク"), "30 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "2,500 / 1,500 N/m"), (("Tyre diameter", "タイヤ外径"), "80 cm"), (("Max steering angle", "最大切れ角"), "35°"), (("ABS / TCS", "ABS／TCS"), T("Standard", "標準装備"))]),
            (("Performance", "性能"), [(("0-100 km/h", "0-100 km/h"), "5.01 s"), (("0-400 m", "0-400 m"), "13.15 s"), (("Top speed", "最高速度"), "255 km/h"), (("Power-to-weight", "パワーウエイトレシオ"), "4.27 kg/PS")]),
        ],
    ),
    "911": dict(
        file="911.html", name="Rear-Engine Sports Car", maker=("Rear-Engine Sports Car", "リアエンジン スポーツ"), pack="basic",
        kind=("Rear-engined · RWD", "リアエンジン・後輪駆動"), filters="sport",
        source=("Basic Car Pack", "Basic Car Pack"),
        img="car-rr.jpg", alt=("Yellow rear-engine sports car on a track with skid marks", "タイヤ痕の残るコースに止まる黄色いリアエンジン スポーツ"),
        hero="car-rr.jpg", hero_alt=("Yellow rear-engine sports car on a track with skid marks", "タイヤ痕の残るコースに止まる黄色いリアエンジン スポーツ"),
        catch=("The weight is at the back. You drive it with your right foot.", "重さは後ろに。操るのは右足で。"),
        intro=("The engine sits behind the rear axle, so 60% of the weight is on the rear tyres. Get on the throttle and it digs in and launches hard; lift and the tail starts to come round. A stiffer front anti-roll bar keeps it calmer at the limit.",
               "エンジンを後軸より後ろに積んだ RR。荷重の 60% が後輪に掛かるので、踏めば強く蹴り出し、抜けば尻が回り込みます。前のスタビを厚くして、限界での巻き込みは和らげてあります。"),
        figs=[("335", "PS", ("Max power", "最高出力")), ("5.3", "s", ("0-100 km/h", "0-100 km/h")), ("276", "km/h", ("Top speed", "最高速度")), ("40:60", "", ("Weight distribution", "前後重量配分"))],
        perf=[("5.25", "s", ("0-100 km/h", "0-100 km/h")), ("13.27", "s", ("0-400 m", "0-400 m")), ("276", "km/h", ("Top speed", "最高速度")), ("4.33", "kg/PS", ("Power-to-weight", "パワーウエイトレシオ"))],
        tq=420, rt=4400, rp=6500, red=7400,
        engine=("A high-revving engine in the spirit of a flat six: peak torque at 4,400 rpm, peak power at 6,500, and it pulls to 7,400. Low and slippery, it has the highest top speed of the three.",
                "水平対向 6 気筒をイメージした、高回転まで回るエンジン。4,400rpm で最大トルク、6,500rpm で最高出力、7,400rpm まで回ります。背が低く空気抵抗が小さいので、最高速は 3 台でいちばん伸びます。"),
        front=40, layout=("RWD", "RR（後輪駆動）"),
        chassis_plate="RR",
        chassis=("With the weight at the back, the rear tyres get loaded under acceleration and it puts power down well. Lift mid-corner, though, and the tail wants to step out. The front anti-roll bar is three times the rear to keep that in check.",
                 "後ろが重いぶん、加速では後輪に荷重が乗ってよく蹴ります。その代わり、コーナーでアクセルを抜けば尻が出やすい。前のスタビを後ろの 3 倍にして、それを抑えています。"),
        facts=[(("Wheelbase", "ホイールベース"), "3.13 m"), (("Track", "トレッド"), "2.00 m"), (("Suspension travel", "サスペンションストローク"), "30 cm"),
               (("Tyre diameter", "タイヤ外径"), "90 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "4,500 / 1,500 N/m"), (("Max steering angle", "最大切れ角"), "35°")],
        parts=[
            (("Turbo", "タービン"), ("Stock / big turbo", "純正／ビッグタービン"), ("Boost comes in with the revs. The big turbo adds up to 70% more torque at the top end.", "回転が上がるほど過給が立ち上がります。ビッグタービンは高回転で最大 1.7 倍のトルク。"), ("Torque gain", "トルクの上乗せ"), "×1.7"),
            (("Intake", "吸気"), ("Blow-off valve", "ブローオフバルブ"), ("With a turbo fitted, it vents when you lift or shift up.", "タービン装着時に。アクセルを抜いた瞬間とシフトアップで鳴ります。"), ("Effect on performance", "性能への影響"), "0"),
            (("Tyres", "タイヤ"), ("Dirt", "ダート"), ("Grips on dirt and gravel; gives up a little on tarmac.", "土と砂利で強いタイヤ。舗装では少しグリップが落ちます。"), ("Grip on gravel", "砂利でのグリップ"), "×1.25"),
            (("Tyres", "タイヤ"), ("Off-road", "オフロード"), ("Best on sand and snow. On tarmac, the steering responds a little slower.", "砂と雪でいちばん強いタイヤ。舗装では舵の効き始めが鈍くなります。"), ("Grip on snow", "雪でのグリップ"), "×1.25"),
        ],
        specs=[
            (("Dimensions and weight", "寸法・重量"), [(("Wheelbase", "ホイールベース"), "3.13 m"), (("Track", "トレッド"), "2.00 m"), (("Weight", "車両重量"), "1,450 kg"), (("Weight distribution F : R", "前後重量配分"), "40 : 60"), (("Drag area (CdA)", "空気抵抗（CdA）"), "0.72 m²")]),
            (("Engine", "エンジン"), [(("Max power", "最高出力"), "335 PS / 6,500 rpm"), (("Max torque", "最大トルク"), "420 N·m / 4,400 rpm"), (("Idle", "アイドル回転数"), "800 rpm"), (("Rev limit", "レブリミット"), "7,400 rpm"), (("Forced induction", "過給"), T("None (turbo available)", "なし（タービン装着可）"))]),
            (("Drivetrain", "駆動系"), [(("Layout", "駆動方式"), T("RWD, rear engine", "RR（後輪駆動）")), (("Gearbox", "変速機"), T("5-speed, auto or manual", "5 速 AT／MT 切替")), (("1st / 5th", "1 速／5 速"), "4.20 / 0.85"), (("Final drive", "最終減速比"), "4.92"), (("Differential", "デフ"), T("Open", "オープン"))]),
            (("Chassis", "足まわり"), [(("Suspension travel", "サスペンションストローク"), "30 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "4,500 / 1,500 N/m"), (("Tyre diameter", "タイヤ外径"), "90 cm"), (("Max steering angle", "最大切れ角"), "35°"), (("ABS / TCS", "ABS／TCS"), T("Standard", "標準装備"))]),
            (("Performance", "性能"), [(("0-100 km/h", "0-100 km/h"), "5.25 s"), (("0-400 m", "0-400 m"), "13.27 s"), (("Top speed", "最高速度"), "276 km/h"), (("Power-to-weight", "パワーウエイトレシオ"), "4.33 kg/PS")]),
        ],
    ),
    "prado": dict(
        file="prado.html", name="4WD Off-Roader", maker=("4WD Off-Roader", "クロカン 4WD"), pack="basic",
        kind=("Off-road 4x4", "クロスカントリー 4WD"), filters="awd",
        source=("Basic Car Pack", "Basic Car Pack"),
        img="car-4wd.jpg", alt=("Silver 4WD Off-Roader on a track", "コースに止まる銀色のクロカン 4WD"),
        hero="car-4wd.jpg", hero_alt=("Silver 4WD Off-Roader on a track", "コースに止まる銀色のクロカン 4WD"),
        photo="offroad.jpg", photo_alt=("4WD Off-Roader climbing a rocky trail", "山道の段差を登るクロカン 4WD"),
        catch=("Where the road ends, it keeps going.", "道が終わっても、走りは終わらない。"),
        intro=("A heavy, tall, proper 4x4. Low-rev torque shoves 2,100 kg forward. It won't keep up with the Sports Coupe, but it climbs gravel and ledges without a second thought, and nothing else here can do that.",
               "重くて背が高い本格 4WD。2,100kg の車体を、低い回転から太いトルクで押し出します。速さではスポーツクーペに敵いませんが、砂利も段差も気にせず登っていく頼もしさは、この 1 台だけのものです。"),
        figs=[("453", "N·m", ("Max torque", "最大トルク")), ("9.9", "s", ("0-100 km/h", "0-100 km/h")), ("2,100", "kg", ("Weight", "車両重量")), ("64", "cm", ("Ride height", "車高"))],
        perf=[("9.89", "s", ("0-100 km/h", "0-100 km/h")), ("17.07", "s", ("0-400 m", "0-400 m")), ("147", "km/h", ("Top speed", "最高速度")), ("10.5", "kg/PS", ("Power-to-weight", "パワーウエイトレシオ"))],
        tq=452.58, rt=2400, rp=3632.5, red=4600,
        engine=("Like a diesel: thick torque low down, and done by 4,600 rpm. Its 453 N·m at 2,400 rpm beats the Sports Coupe. The boxy body has 3.5 times the drag, so top speed settles at 147 km/h.",
                "ディーゼルのように低回転で太く、4,600rpm で頭打ちになるエンジン。最大トルクは 2,400rpm でスポーツクーペを上回る 453N·m。箱形の車体は空気抵抗がスポーツクーペの 3.5 倍あり、最高速は 147km/h で釣り合います。"),
        front=54, layout=("AWD (50 : 50)", "4WD（前後 50 : 50）"),
        chassis=("60 cm of soft suspension travel and a solid rear axle. When one wheel climbs a ledge the whole rear axle tilts, so the diagonal wheel stays on the ground. The tall body rolls and shifts its weight more, so the front anti-roll bar is stiffer and it trades eagerness for stability. Steering lock is 32°, less than a road car.",
                 "60cm のストロークを持つ柔らかい足と、後ろのリジッドアクスル。片輪が段に乗ると後ろの車軸ごと傾くので、対角の輪が地面から離れにくい。背が高いぶんロールも荷重移動も大きく出るので、前のスタビを厚くして、曲がりやすさより安定を取っています。切れ角は乗用車より浅い 32°。"),
        facts=[(("Wheelbase", "ホイールベース"), "3.00 m"), (("Track", "トレッド"), "1.90 m"), (("Suspension travel", "サスペンションストローク"), "60 cm"),
               (("Tyre diameter", "タイヤ外径"), "92 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "5,500 / 2,600 N/m"), (("Max steering angle", "最大切れ角"), "32°")],
        chassis_img="gravel.jpg", chassis_alt=("A car leaving a smoke trail on loose ground", "未舗装路に煙の跡を残して走る車"),
        parts=[
            (("Tyres", "タイヤ"), ("Off-road", "オフロード"), ("Best on sand and snow. This is where the off-roader comes alive.", "砂と雪でいちばん強いタイヤ。この車の本領が出ます。"), ("Grip on sand", "砂でのグリップ"), "×1.35"),
            (("Tyres", "タイヤ"), ("Dirt", "ダート"), ("Grips on dirt and gravel, for when you want to go fast on forest tracks.", "土と砂利で強いタイヤ。林道を速く走りたいときに。"), ("Grip on dirt", "土でのグリップ"), "×1.20"),
            (("Turbo", "タービン"), ("Stock turbo", "純正タービン"), ("Boost arrives early, for more pull on hills.", "低回転から過給が立ち上がり、坂道でも余裕が出ます。"), ("Torque gain", "トルクの上乗せ"), "×1.35"),
            (("Intake", "吸気"), ("Blow-off valve", "ブローオフバルブ"), ("With a turbo fitted, it vents when you lift off.", "タービン装着時に。アクセルを抜いた瞬間に鳴ります。"), ("Effect on performance", "性能への影響"), "0"),
        ],
        specs=[
            (("Dimensions and weight", "寸法・重量"), [(("Wheelbase", "ホイールベース"), "3.00 m"), (("Track", "トレッド"), "1.90 m"), (("Weight", "車両重量"), "2,100 kg"), (("Weight distribution F : R", "前後重量配分"), "54 : 46"), (("Drag area (CdA)", "空気抵抗（CdA）"), "2.74 m²")]),
            (("Engine", "エンジン"), [(("Max power", "最高出力"), "200 PS / 3,630 rpm"), (("Max torque", "最大トルク"), "453 N·m / 2,400 rpm"), (("Idle", "アイドル回転数"), "800 rpm"), (("Rev limit", "レブリミット"), "4,600 rpm"), (("Forced induction", "過給"), T("None (turbo available)", "なし（タービン装着可）"))]),
            (("Drivetrain", "駆動系"), [(("Layout", "駆動方式"), T("AWD (50 : 50)", "4WD（前後 50 : 50）")), (("Gearbox", "変速機"), T("5-speed, auto or manual", "5 速 AT／MT 切替")), (("1st / 5th", "1 速／5 速"), "4.20 / 0.85"), (("Final drive", "最終減速比"), "5.03"), (("Differential", "デフ"), T("Open", "オープン"))]),
            (("Chassis", "足まわり"), [(("Suspension F / R", "サス形式 前／後"), T("Independent / solid axle", "独立／リジッドアクスル")), (("Suspension travel", "サスペンションストローク"), "60 cm"), (("Anti-roll bars F / R", "スタビライザー 前／後"), "5,500 / 2,600 N/m"), (("Tyre diameter", "タイヤ外径"), "92 cm"), (("Max steering angle", "最大切れ角"), "32°"), (("Rolling resistance", "転がり抵抗"), T("1.3× the Sports Coupe", "スポーツクーペの 1.3 倍"))]),
            (("Performance", "性能"), [(("0-100 km/h", "0-100 km/h"), "9.89 s"), (("0-400 m", "0-400 m"), "17.07 s"), (("Top speed", "最高速度"), "147 km/h"), (("Power-to-weight", "パワーウエイトレシオ"), "10.5 kg/PS")]),
        ],
    ),
}

MEASURED = ("Figures are calculated with KurumaMod's own physics.",
            "性能は KurumaMod の物理演算で計算しています。")


# ---------- トップ ----------
def model_card(m):
    tag = "<b>NEW</b>" if m.get("new") else ""
    dl = "".join(f"<div><dt>{T(*l)}</dt><dd>{v} {u}</dd></div>" for v, u, l in m["figs"][:3])
    return f"""<article class="model" data-kind="{m["filters"]}">
        <div class="shot">{visual(m)}</div>
        <div class="txt">
          <div class="tag">{tag}<span>{T(*m["kind"])}</span></div>
          <h3 class="latin">{m["name"]}</h3>
          <dl>{dl}</dl>
          <div class="price">{T(*m["source"])}</div>
        </div>
      </article>"""


def tile(cls, anchor, img, alt, small, h, p):
    return f"""<a class="tile {cls}" href="features.html#{anchor}">
        <img src="img/{img}" {ALT(*alt)}>
        <div class="in"><small>{T(*small)}</small><h3>{h}</h3><p>{T(*p)}</p></div>
      </a>"""


NEWS = [
    (("Minimap", "ミニマップ"), ("A round map around your car that draws only the roads. Move and resize it from the H menu.", "車のまわりの道路だけを描く丸い地図。H のメニューから動かして、大きさも変えられます。")),
    (("Sport preset", "スポーツのプリセット"), ("More grip and a sharper turn-in, with the driving aids left on.", "グリップが上がり、よく曲がります。運転の補助はそのままです。")),
    (("Steadier force feedback", "落ち着いたフォースフィードバック"), ("The wheel answers your hands every frame, with new damper and limit build-up sliders.", "ハンドルが毎フレーム手の動きに応えます。ダンパーと限界の重さのスライダーも増えました。")),
    (("Hand over hand", "ハンドルの持ち替え"), ("The driver steers hand over hand and reaches for the gear lever on every shift.", "運転者がハンドルを持ち替えて回し、変速のたびにシフトレバーへ手を伸ばします。")),
    (("Car render distance", "車の描画距離"), ("Choose how far away cars are drawn, and turn off the simplified far models for recording.", "どこまで遠くの車を描くかを決められます。撮影のときは遠くの車の軽量化を切れます。")),
    (("Java only", "Java だけの MOD に"), ("KurumaMod contains no native library. On 1.20.1 and 1.21.1, rumble and force feedback come from a separate add-on.", "KurumaMod はネイティブライブラリを含みません。1.20.1 と 1.21.1 の振動とフォースフィードバックは別のアドオンで使えます。")),
]
def pack_card(href, img, alt, small, h, p, go):
    """画像付きのカーパックのカード（トップの「車を追加する」）。h と go は T() 済みか、そのままの文字列。"""
    return f"""<a class="pack pic" href="{href}">
        <div class="shot"><img src="img/{img}" {ALT(*alt)} loading="lazy"></div>
        <div class="txt"><small>{T(*small)}</small><h3>{h}</h3><p>{T(*p)}</p><span class="go">{go}</span></div>
      </a>"""


news = "".join(f"<div><dt>{T(*h)}</dt><dd>{T(*d)}</dd></div>" for h, d in NEWS)
cards = "".join(model_card(m) for m in MODELS.values())
key_l = '<span class="key">L</span>'

page("index.html", "KurumaMod", "KurumaMod", f"""
<section class="hero" style="padding:0">
  <img src="img/eyecatch.jpg" {ALT("Sports Coupe on track by day and night", "昼と夜のサーキットを走るスポーツクーペ")}>
  <div class="copy">
    <div class="wrap">
      <div class="kicker">{T("A driving mod for Minecraft · 1.20.1 / 1.21.1 / 26.3", "Minecraft のドライブ MOD · 1.20.1 / 1.21.1 / 26.3")}</div>
      <h1 class="brand" aria-label="KurumaMod">KURUMA</h1>
      <p>{T("Real driving, even in Minecraft.", "Minecraftでも、本格的なドライビングを。")}</p>
      <div class="cta">
        <a class="btn light arrow" href="download.html">{T("Download", "ダウンロード")}</a>
      </div>
    </div>
  </div>
</section>

<div class="badges">
  <div class="wrap">
    <div><b>{T("Shader ready", "シェーダー対応")}</b><span>{T("Compatible with Iris and Oculus", "Iris・Oculus 互換")}</span></div>
    <div><b>{T("Multiplayer", "マルチプレイ")}</b><span>{T("Race your friends", "友だちとレース")}</span></div>
    <div><b>{T("Wheel and gamepad", "ハンコン・パッド")}</b><span>{T("Fully analog input", "フルアナログ入力")}</span></div>
    <div><b>{T("Free and open source", "無料・オープンソース")}</b><span>GPL-3.0</span></div>
  </div>
</div>

<section id="video">
  <div class="wrap">
    <div class="eyebrow">{T("Video", "動画")}</div>
    <h2 class="title">{T("Watch it drive.", "走りをみてみよう。")}</h2>
    <div class="video">{youtube(YOUTUBE_ID)}</div>
  </div>
</section>

<section class="dark">
  <div class="wrap">
    <div class="split">
      <div>
        <div class="eyebrow">{T("What KurumaMod offers", "KurumaModが提供すること")}</div>
        <h2 class="title">{T("A carefully crafted driving experience.", "運転体験を作りこみました。")}</h2>
        <p>{T("Suspension, weight transfer, tyre grip, engine and gearbox, and the differential are all carefully modelled. Turn in too hard and the tyres slip. Shift the weight and the rear steps out. Physics like a real car, for a driving experience like a real car.",
              "サスペンション、荷重移動、タイヤのグリップ、エンジンとギア、デフをしっかり作りこんでいます。急ハンドルでスリップしたり、荷重移動でリアを滑らせたり。実車さながらの物理演算で、実車さながらのドライビング体験を提供します。")}</p>
        <div class="cta-row"><a class="btn light arrow" href="features.html">{T("See all features", "特徴をすべて見る")}</a></div>
      </div>
      <div class="media"><img src="img/drift.jpg" {ALT("Sports Coupe drifting", "ドリフトするスポーツクーペ")}></div>
    </div>
    {figs([("80", "Hz", ("Physics updates per second", "物理の計算回数（毎秒）")), ("40+", "", ("Setup options", "セッティング項目")), ("6", "", ("Road surfaces", "路面の種類")), ("3", "", ("Minecraft versions", "対応する Minecraft のバージョン"))])}
  </div>
</section>

<section class="mist" id="features">
  <div class="wrap">
    <h2 class="title">{T("Experience the car's physics.", "車の物理挙動を体験してください。")}</h2>
    <p class="lead">{T("Get in and feel how it moves for yourself.", "車の動きを、実際に乗って体感してください。")}</p>
    <div class="tiles">
      {tile("wide", "physics", "hud.jpg", ("Sports Coupe with gauges on screen", "回転計と速度計を表示して走るスポーツクーペ"), ("Physics", "物理演算"), T("You feel the tyres' limit in your hands.", "タイヤの限界が、手に伝わる。"), ("Turn in or accelerate too hard, and you can tell the tyres have let go.", "急ハンドル急加速で、タイヤが滑ったことが分かります。"))}
      {tile("two", "lighting", "eyecatch.jpg", ("Headlights on a night track", "夜のサーキットをヘッドライトで照らして走る"), ("Lighting", "ライティング"), key_l + T("Headlights that light the road", "路面を照らすヘッドライト"), ("The headlights light up the trees and the road. Compatible with shader packs.", "ヘッドライトが木々や路面を照らします。シェーダーパック互換。"))}
      {tile("third", "surface", "gravel.jpg", ("A car leaving a smoke trail on loose ground", "未舗装路に煙の跡を残して走る車"), ("Surfaces", "路面"), T("Surface grip", "路面のグリップ"), ("Every surface drives completely differently.", "路面ごとにまったく違う走り。"))}
      {tile("third", "custom", "camber.jpg", ("Wheels with negative camber", "キャンバーを付けたホイール"), ("Customise", "カスタマイズ"), T("Custom parts", "カスタムパーツ"), ("Aero, wings, turbos and more. They change performance, not just looks.", "エアロ、ウイング、ターボなど。見た目だけでなく、性能にも影響します。"))}
      {tile("two", "racing", "race-hud.jpg", ("A race in progress with the standings and lap clock", "順位表とタイムが出ているレース中の画面"), ("Racing", "レース"), T("Host real races", "本格レースを開催"), ("Race your friends for real in multiplayer, with time attack too.", "マルチプレイでフレンドと本格レース、タイムアタックにも対応。"))}
    </div>
  </div>
</section>

<section id="cars">
  <div class="wrap">
    <h2 class="title">{T("Cars included", "収録車種")}</h2>
    <p class="lead">{T("The Sports Coupe comes with KurumaMod. You can add more cars by installing car packs, which are provided as separate mods.", "スポーツクーペはKurumaModに同梱されています。別のMODとして提供されるカーパックを導入することで、車種を増やすことが出来ます。")}</p>
    <div class="models">{cards}</div>
    <p class="note">{T(*MEASURED)}</p>
  </div>
</section>

<section class="mist" id="start">
  <div class="wrap">
    <div class="eyebrow">{T("Get started", "はじめかた")}</div>
    <h2 class="title">{T("Start driving in three steps!", "3 ステップで走り始めよう！")}</h2>
    <ol class="steps three">
      <li><h3>{T("Download", "ダウンロードする")}</h3><p>{T("Download the mod from this site, CurseForge or Modrinth.", "当サイト / CurseForge / Modrinth からMODをダウンロード。")}</p><div class="cta-row"><a class="btn arrow" href="download.html">{T("Download", "ダウンロード")}</a></div></li>
      <li><h3>{T("Put it in the mods folder", "modsフォルダに入れる")}</h3><p>{T("Add the Basic Car Pack too if you want the rear-engine sports car and the off-roader.", "リアエンジン スポーツとクロカン 4WD に乗るなら、Basic Car Pack も一緒に。")}</p></li>
      <li><h3>{T("Place a car and start driving!", "車を置いて、走り始めよう！")}</h3><p>{T("Take a car from the KurumaMod creative tab, right-click the ground to place it, then right-click the car to get in.", "クリエイティブの KurumaMod タブから車を取り、地面を右クリックで置いて、車を右クリックで乗ることが出来ます。")}</p></li>
    </ol>
  </div>
</section>

<section>
  <div class="wrap">
    <h2 class="title">{T("Add more cars", "車を追加する")}</h2>
    <p class="lead">{T("A car pack is a single jar. Put it in mods/ and the cars are there.", "カーパックは jar ひとつ。mods に入れるだけで車が増えます。")}</p>
    <div class="packs four">
      {pack_card(CF_BASIC, "offroad.jpg", ("The off-roader from the Basic Car Pack climbing a steep road", "急な坂を登る Basic Car Pack のクロカン 4WD"), ("Official", "公式"), "Basic Car Pack", ("Adds a rear-engine sports car and a 4WD off-roader.", "リアエンジンのスポーツカーとクロカン 4WD を追加します。"), "CurseForge")}
      {pack_card("download.html#carpacks", "play-tab.jpg", ("The KurumaMod creative tab with cars from several car packs", "カーパックの車が並んだ KurumaMod のクリエイティブタブ"), ("Community", "コミュニティ"), T("Community car packs", "コミュニティのカーパック"), ("Car packs made by players.", "プレイヤーが作ったカーパック。"), T("See car packs", "カーパックを見る"))}
      {pack_card(GUIDE, "guide-2.jpg", ("A car model open in Blender", "Blender で開いた車のモデル"), ("Create", "作る"), T("Car pack guide", "カーパック作成ガイド"), ("Build your own car in Blender. No coding, and no Blender experience needed.", "Blender で自分の車を作る。コードは不要、Blender 未経験でも大丈夫。"), T("Read the guide", "ガイドを読む"))}
      {pack_card(CF_EXAMPLE, "car-yes-adjust.jpg", ("The sample car from the Example Car Pack, seen from the side", "横から見た Example Car Pack のサンプルの車"), ("Template", "ひな型"), "Example Car Pack", ("A sample car and wheels to copy as your starting point. No credit required.", "土台にできるサンプルの車とホイール。クレジット表記も不要です。"), "CurseForge")}
    </div>
  </div>
</section>

<section class="mist" id="news">
  <div class="wrap">
    <div class="split" style="align-items:start">
      <div>
        <div class="eyebrow">{T("What's new", "新着")}</div>
        <h2 class="title">KurumaMod 2.3.0</h2>
        <p>{T("A minimap that shows only the roads, a Sport preset for more grip, and steadier force feedback.", "道路だけを映すミニマップ、グリップを上げるスポーツのプリセット、落ち着いたフォースフィードバック。")}</p>
        <div class="cta-row"><a class="btn arrow" href="download.html">{T("Download", "ダウンロード")}</a></div>
      </div>
      <dl class="news-list">{news}</dl>
    </div>
  </div>
</section>

<section class="dark cta-band">
  <div class="wrap">
    <div>
      <h2 class="title">{T("Join the community", "コミュニティに参加")}</h2>
      <p class="lead">{T("Share setups, show off your builds, and hear about new cars first.", "セッティングを共有したり、作った車を見せ合ったり。新しい車の情報もいち早く。")}</p>
    </div>
    <a href="{DISCORD}" target="_blank" rel="noopener" style="display:block;flex:0 1 560px">{T('<img src="img/cta-discord-en.png" alt="Join the KurumaMod Discord" style="display:block;width:100%;height:auto;border-radius:12px">', '<img src="img/cta-discord-ja.png" alt="KurumaMod の Discord に参加" style="display:block;width:100%;height:auto;border-radius:12px">')}</a>
  </div>
</section>
""")


# ---------- 特徴 ----------
def feature(id_, cls, rev, img, alt, eyebrow, title, text, link=None):
    """link は (href, (英語, 日本語)) で、本文の下にボタンを置く（詳しいページがある項目）"""
    rev_cls = " rev" if rev else ""
    cta = (f'\n        <div class="cta-row"><a class="btn arrow" href="{link[0]}">{T(*link[1])}</a></div>'
           if link else "")
    return f"""<section class="{cls}" id="{id_}">
  <div class="wrap">
    <div class="split{rev_cls}">
      <div>
        <div class="eyebrow">{T(*eyebrow)}</div>
        <h2 class="title">{title}</h2>
        <p>{T(*text)}</p>{cta}
      </div>
      <div class="media"><img src="img/{img}" {ALT(*alt)}></div>
    </div>
  </div>
</section>
"""


KEYS = [
    ("W / S", ("Throttle / brake", "アクセル／ブレーキ")),
    ("A / D", ("Steer", "ステアリング")),
    ("Space", ("Handbrake", "サイドブレーキ")),
    ("R / F", ("Shift up / down (manual)", "シフトアップ／ダウン（MT）")),
    ("Shift", ("Get out", "降りる")),
    ("G", ("Setup, presets and parts", "セッティング・プリセット・パーツ")),
    ("H", ("Mod menu (display and camera)", "MOD メニュー（表示とカメラ）")),
    ("V", ("Camera mode", "カメラモード")),
    ("PgUp / PgDn", ("Camera distance", "カメラの距離")),
    ("L", ("Headlights", "ヘッドライト")),
    ("Ctrl+L", ("Headlight settings", "ヘッドライトの調整")),
    ("K", ("Race: join, host, race info", "レース（参加・主催・レースの画面）")),
    ("J", ("Controller setup", "コントローラ設定")),
]


def keys_html():
    out = []
    for ks, d in KEYS:
        caps = "".join(f'<span class="key">{k}</span>' for k in ks.split(" / "))
        out.append(f'<div>{caps}<span class="desc">{T(*d)}</span></div>')
    return "".join(out)


SURF = [(("Tarmac", "舗装"), "1.00", "5.34", "19.2"), (("Dirt, grass", "土・草"), "0.75", "5.89", "23.4"), (("Gravel", "砂利"), "0.65", "6.03", "27.1"),
        (("Sand", "砂"), "0.55", "7.24", "28.1"), (("Snow", "雪"), "0.45", "7.45", "36.0"), (("Ice", "氷"), "0.15", "21.11", "112.1")]
surf_rows = "".join(f"<tr><th>{T(*n)}</th><td>{g}</td><td>{a} s</td><td>{b} m</td></tr>" for n, g, a, b in SURF)
key_g = '<span class="key" style="border-color:var(--black)">G</span>'

page("features.html", "Features | KurumaMod", "特徴 | KurumaMod", f"""
<section class="hero page" style="padding:0">
  <img src="img/hud.jpg" {ALT("Sports Coupe on a race track with gauges", "回転計と速度計を表示してサーキットを走るスポーツクーペ")}>
  <div class="copy">
    <div class="wrap">
      <div class="crumb"><a href="index.html">KurumaMod</a> / {T("Features", "特徴")}</div>
      <h1>Features</h1>
      <p>{T("A tour of Kuruma's features.", "Kurumaの機能を紹介。")}</p>
    </div>
  </div>
</section>

<div class="subnav">
  <div class="wrap">
    <span class="name">Features</span>
    <nav aria-label="On this page">
      <a href="#physics">{T("Physics", "物理演算")}</a>
      <a href="#setup">{T("Setup", "セッティング")}</a>
      <a href="#lighting">{T("Headlights", "ヘッドライト")}</a>
      <a href="#surface">{T("Surfaces", "路面と天候")}</a>
      <a href="#custom">{T("Customise", "カスタマイズ")}</a>
      <a href="#racing">{T("Racing", "レース")}</a>
      <a href="#offroad">{T("Off-road", "オフロード")}</a>
      <a href="#controls">{T("Controls", "操作")}</a>
    </nav>
    <a class="btn" href="download.html">{T("Download", "ダウンロード")}</a>
  </div>
</div>

<section id="physics">
  <div class="wrap">
    <div class="eyebrow">{T("Physics", "物理演算")}</div>
    <h2 class="title">{T("Drives like the real thing.", "実車のような走り。")}</h2>
    <p class="lead">{T("In real life, a car can't turn at full speed. Kuruma is true to real life. Brake properly, scrub off the speed, and you'll sweep through the corner. Dive in too fast, and you and the wall are going to become good friends.",
                       "現実ではスピードを出したまま車は曲がれません。Kurumaは現実に忠実です。しっかりブレーキをかけて速度を落とせば、コーナーを駆け抜けることができます。もし、速度超過でコーナーに突っ込めば、壁とお友達になることでしょう。")}</p>
    {figs([("80", "Hz", ("Physics rate (4 steps per tick)", "物理の計算（1 ティックを 4 分割）")), ("2.2", "°/G", ("Body roll of the Sports Coupe", "スポーツクーペのロール")), ("0.93", "G", ("Max lateral G on tarmac", "舗装での最大横 G")), ("6", "", ("Road surfaces", "路面の種類"))], light=True)}
    <div class="split" style="margin-top:clamp(56px,8vw,112px)">
      <div>
        <h3 class="title" style="font-size:clamp(24px,2.6vw,34px)">{T("Control the slide.", "滑りをコントロール。")}</h3>
        <p>{T("Even when the rear slides, you can catch it with opposite lock. On keyboard and gamepad, the steering is corrected for you automatically. On a steering wheel, force feedback (FFB) brings the same self-aligning torque as a real car back through the rim.",
              "リアが滑っても、カウンターを当てて立て直せます。キーボードとゲームパッドでは、自動補正がかかります。ハンコンなら、フォースフィードバック（FFB）で実車と同じセルフアライニングトルクがハンドルに返ってきます。")}</p>
      </div>
      <div class="media"><img src="img/drift.jpg" {ALT("Sports Coupe drifting", "ドリフトするスポーツクーペ")}></div>
    </div>
  </div>
</section>

{feature("setup", "mist", True, "custom.jpg", ("The setup screen", "セッティング画面"), ("Setup", "セッティング"), key_g + T("Tune as you drive.", "走りながらセッティング。"),
         ("Press G to fine-tune the car's setup. Springs, anti-roll bars, tyres, torque curve, gear ratios, LSD, brakes, weight distribution and downforce: move a slider and the car's behaviour changes that instant. Start from the Drift or Off-road preset, then refine a setup of your own.",
          "Gキーで車の細かなセッティングが可能です。バネ、スタビ、タイヤ、トルクカーブ、ギア比、LSD、ブレーキ、重量配分、ダウンフォース。スライダーを動かせば、その瞬間から挙動が変化します。ドリフト／オフロードのプリセットから始めて、自分のセッティングを突き詰めてみましょう。"))}
{feature("lighting", "dark", False, "eyecatch.jpg", ("Sports Coupe by day and night", "昼と夜のサーキットを走るスポーツクーペ"), ("Headlights", "ヘッドライト"), key_l + T("Night driving.", "夜のドライブ。"),
         ("Press L to switch on the headlights. On a night drive they light up the trees and the road. They are compatible with shader packs (Iris / Oculus) too.",
          "Lキーでヘッドライトを点灯できます。夜のドライビングでは、木々や路面を照らすことが出来ます。シェーダーパック（Iris / Oculus）とも互換性があります。"))}

<section id="surface">
  <div class="wrap">
    <div class="split rev">
      <div>
        <div class="eyebrow">{T("Surfaces and weather", "路面と天候")}</div>
        <h2 class="title">{T("Change the surface, change how it drives.", "路面が変われば、走りも変わる。")}</h2>
        <p>{T("Grip changes with the surface: tarmac, dirt, gravel, sand, snow and ice. When it rains, the road gets slippery.",
              "舗装・土・砂利・砂・雪・氷といった路面の種類ごとに、グリップ力が変化します。雨が降れば、滑りやすくなります。")}</p>
      </div>
      <div class="media"><img src="img/gravel.jpg" {ALT("A car leaving a smoke trail on loose ground", "未舗装路に煙の跡を残して走る車")}></div>
    </div>
    <div class="compare-wrap">
      <table class="compare">
        <thead><tr><th scope="col">{T("Surface", "路面")}</th><th scope="col">{T("Grip", "グリップ")}</th><th scope="col">0-100 km/h</th><th scope="col">{T("Braking from 72 km/h", "72km/h からの制動距離")}</th></tr></thead>
        <tbody>{surf_rows}</tbody>
      </table>
    </div>
    <p class="note">{T("Measured with the mod's reference car (AWD, 350 N·m).", "MOD の基準車（4WD・350N·m）で測った値です。")}</p>
  </div>
</section>

{feature("custom", "mist", False, "camber.jpg", ("Wheels with negative camber", "キャンバーを付けたホイール"), ("Customise", "カスタマイズ"), T("Make it yours.", "自分らしくカスタムしよう。"),
         ("You can fit custom parts: aero parts, a turbo, different wheels and more. Parts such as wings and turbos really do change how the car performs.",
          "カスタムパーツが装着できます。エアロパーツ・ターボ・ホイール換装などができ、ウイングやターボなどは実際に性能に影響を与えます。"))}
{feature("racing", "", True, "race-hud.jpg", ("A race in progress with the standings and lap clock", "順位表とタイムが出ているレース中の画面"), ("Racing", "レース"), T("Chase every last bit of speed.", "速さを突き詰めよう。"),
         ("Set up a course in your world, then hold a proper race or chase the fastest lap in time attack! Set a regulation, and it comes down to driving skill alone.",
          "ワールド上にコースを設定して、本格的なレースを開いたり、タイムアタックで最速タイムを目指そう！レギュレーションを設定すれば、ドライビングスキルだけで勝負できます。"),
         link=("race.html", ("More about racing", "レースについて詳しく")))}
{feature("offroad", "mist", False, "offroad.jpg", ("4WD Off-Roader climbing a rocky trail", "山道の段差を登るクロカン 4WD"), ("Off-road", "オフロード"), T("Go off-road in the mountains.", "山でオフロードを体験しよう。"),
         ("The Off-road preset is a setup for getting across ground that isn't flat. Bumpy tracks are no trouble at all. Push on where there is no road, and a road is what you leave behind.",
          "オフロードプリセットは、平らでない道を走破するためのセッティングです。ガタガタ道もおてのもの。道なき道を進めば、そこは道になる。"))}

<section class="dark" id="controls">
  <div class="wrap">
    <div class="eyebrow">{T("Controls", "操作")}</div>
    <h2 class="title">{T("Keyboard, wheel or gamepad.", "キーボードでも、ハンコンでも。")}</h2>
    <p class="lead">{T("Throttle, brake, steering and handbrake are all fully analog. Plug in a gamepad or a steering wheel, set it up with the J key, and drive in the style you like.",
                       "アクセル・ブレーキ・ステアリング・サイドブレーキはすべてアナログ対応です。ゲームパッドやハンコンを接続して、Jキーで設定すれば、お好みのスタイルでドライビングを体験できます。")}</p>
    <div class="keys">{keys_html()}</div>
  </div>
</section>
""")


# ---------- ダウンロード（以前の start.html） ----------
guide_en = f'Follow the <a href="{GUIDE}">car pack guide</a> and start from the <a href="{CF_EXAMPLE}">Example Car Pack</a>. No coding, and no credit required.'
guide_ja = f'<a href="{GUIDE}">カーパック作成ガイド</a>を見ながら、<a href="{CF_EXAMPLE}">Example Car Pack</a> をひな型に。コードは不要、クレジット表記も不要です。'

page("shaders.html", "Shader packs | KurumaMod", "シェーダーパック | KurumaMod", f"""
<section class="hero page shade" style="padding:0">
  <img src="img/eyecatch.jpg" {ALT("A car on a night track with its headlights on", "夜のコースをヘッドライトで照らす車")}>
  <div class="copy">
    <div class="wrap">
      <div class="crumb"><a href="index.html">KurumaMod</a> / {T("Shaders", "シェーダー")}</div>
      <h1>Shaders</h1>
      <p>{T("Built to look great and stay smooth with shader packs.", "シェーダーパックで走るために作りました。")}</p>
    </div>
  </div>
</section>

<section>
  <div class="wrap">
    <div class="eyebrow">{T("Made for shader packs", "シェーダーのために")}</div>
    <h2 class="title">{T("Beautiful, and still smooth.", "きれいなまま、軽く走れる。")}</h2>
    <p class="lead">{T("KurumaMod is built so you can keep your shader pack on, even on a full grid.", "KurumaMod は、車がたくさん並ぶレースでもシェーダーを切らずに走れるように作っています。")}</p>
    <div class="packs">
      <div class="pack static"><small>{T("Performance", "軽さ")}</small><h3>{T("Up to 7x lighter", "最大 約 7 倍軽く")}</h3><p>{T("Optimised rendering keeps things comfortable even with a lot of cars on screen. Go racing with friends and keep your pack on.", "最適化処理により、車がたくさん並んでも快適に走れるようになりました。友達とのレースでも、シェーダーを入れたまま楽しめます。")}</p></div>
      <div class="pack static"><small>{T("Shadows", "影")}</small><h3>{T("Shadows that look right", "自然な影")}</h3><p>{T("The body and tyres cast clean shadows on the road, following the sun and moon.", "車体とタイヤの影が、太陽や月の向きに合わせて路面にきれいに落ちます。")}</p></div>
      <div class="pack static"><small>{T("Light and smoke", "光と煙")}</small><h3>{T("Part of the scene", "景色に溶け込む")}</h3><p>{T("Headlights, tyre smoke and skid marks sit naturally in the pack's light and colour.", "ヘッドライト、タイヤの煙、タイヤ痕が、パックの光や色合いに自然に馴染みます。")}</p></div>
    </div>
  </div>
</section>

<section class="mist">
  <div class="wrap">
    <div class="eyebrow">{T("Tested combinations", "確かめた組み合わせ")}</div>
    <h2 class="title">{T("What we have run.", "実際に動かした組み合わせ。")}</h2>
    <p class="lead">{T("Only what we ran ourselves is listed. Other versions and packs may work, but we have not checked them.", "手元で動かしたものだけを載せています。ほかのバージョンやパックでも動くかもしれませんが、確かめていません。")}</p>
    <div class="compare-wrap">
      <table class="compare fit">
        <thead><tr><th scope="col">{T("Minecraft / loader", "Minecraft / ローダー")}</th><th scope="col">{T("Shader mod", "シェーダー MOD")}</th><th scope="col">{T("With", "一緒に入れた MOD")}</th><th scope="col">{T("Packs tried", "試したパック")}</th></tr></thead>
        <tbody>
          <tr><th scope="row">1.20.1 Forge</th><td>Oculus 1.8.0</td><td>Embeddium 0.3.31</td><td>Complementary Unbound r5.9.2</td></tr>
          <tr><th scope="row">1.21.1 NeoForge</th><td>Iris 1.8.12</td><td>Sodium 0.6.13</td><td>Complementary Unbound r5.9.3</td></tr>
          <tr><th scope="row">1.21.1 Fabric</th><td>Iris 1.8.8</td><td>Sodium 0.6.13</td><td>Complementary Unbound r5.9.3</td></tr>
          <tr><th scope="row">26.3 Fabric</th><td>Iris 1.11.7</td><td>Sodium 0.9.2</td><td>Complementary Unbound r5.9.3</td></tr>
          <tr><th scope="row">26.3 NeoForge</th><td colspan="3">{T("Shaders cannot be used yet because Iris and Sodium do not support this version.", "今は Iris / Sodium が対応していないため、シェーダーを使用できません。")}</td></tr>
          <tr><th scope="row">26.3 Forge</th><td colspan="3">{T("Shaders cannot be used yet because Iris and Sodium do not support this version.", "今は Iris / Sodium が対応していないため、シェーダーを使用できません。")}</td></tr>
        </tbody>
      </table>
    </div>
    <p class="lead">{T("OptiFine has not been tested.", "OptiFine は確かめていません。")}</p>
  </div>
</section>

<section>
  <div class="wrap">
    <div class="eyebrow">{T("Feature by feature", "機能ごとの違い")}</div>
    <h2 class="title">{T("What changes with a pack.", "シェーダーで変わるところ。")}</h2>
    <div class="compare-wrap">
      <table class="compare fit">
        <thead><tr><th scope="col">{T("Feature", "機能")}</th><th scope="col">{T("Without a pack", "シェーダーなし")}</th><th scope="col">{T("With a pack", "シェーダーあり")}</th></tr></thead>
        <tbody>
          <tr><th scope="row">{T("Car shadow", "車の影")}</th><td>{T("Soft shadow under the car", "車の下の丸い影")}</td><td>{T("Real shadows from the sun and moon", "太陽と月の光で落ちる影")}</td></tr>
          <tr><th scope="row">{T("Headlights", "ヘッドライト")}</th><td>{T("Yes", "対応")}</td><td>{T("Yes", "対応")}</td></tr>
          <tr><th scope="row">{T("Tyre smoke", "タイヤの煙")}</th><td>{T("Yes", "対応")}</td><td>{T("Yes", "対応")}</td></tr>
          <tr><th scope="row">{T("Skid marks", "タイヤ痕")}</th><td>{T("Yes", "対応")}</td><td>{T("Yes", "対応")}</td></tr>
          <tr><th scope="row">{T("Mirrors", "ミラー")}</th><td>{T("Live reflection", "景色が映る")}</td><td>{T("Not supported", "非対応")}</td></tr>
          <tr><th scope="row">{T("Lighter car rendering", "車の軽量描画")}</th><td>{T("Yes", "対応")}</td><td>{T("Yes (Oculus and Iris compatible)", "対応（Oculus互換・Iris互換）")}</td></tr>
        </tbody>
      </table>
    </div>
    <p class="lead">{T("If a pack blends the headlights badly, adjust them with Ctrl+L. On Minecraft 26.3, <strong>use the OpenGL graphics backend</strong> with shader packs.", "パックによってヘッドライトの合成が崩れるときは、Ctrl＋L で調整してください。Minecraft 26.3 でシェーダーパックを使うときは、<strong>描画を OpenGL にしてください。</strong>")}</p>
  </div>
</section>
""", desc="KurumaMod is built for shader packs: cars stay smooth, and light, shadows and smoke blend into the pack.")

RACE_RULES = [
    (("Base traits", "車の素性"),
     ("Locks the settings that only make a car faster when changed (size, tyre traits, drag and so on) to the car's stock values.",
      "変えると車がただ速くなるだけの項目（車の大きさ、タイヤの性質、空気抵抗など）を、車種の決まった値に固定できます。")),
    (("Max power", "最高出力の上限"),
     ("Peak power in PS, including turbo and parts.",
      "車の最高出力（PS）。ターボやパーツの分も含みます。")),
    (("Min weight", "車重の下限"),
     ("Car weight in kg.", "車重（kg）。")),
    (("Min power-to-weight", "パワーウエイトレシオの下限"),
     ("Weight ÷ power (kg/PS). Lower is quicker.",
      "車重 ÷ 最高出力（kg/PS）。小さいほど速い車です。")),
    (("Max grip", "グリップの上限"),
     ("Tyre grip, including tyre parts.", "タイヤのグリップ。タイヤのパーツの分も含みます。")),
    (("Max downforce", "ダウンフォースの上限"),
     ("Downforce at 200 km/h, including aero parts.",
      "200 km/h でのダウンフォース。空力パーツの分も含みます。")),
    (("Drivetrain", "駆動方式"), ("Which of FF, FR and 4WD may race.", "FF・FR・4WD のどれで出られるか。")),
    (("Forced induction", "過給機"), ("Whether a turbo may be fitted.", "ターボを付けてよいか。")),
    (("Driving aids", "運転補助"), ("Whether TCS and ABS are allowed.", "TCS と ABS を使ってよいか。")),
]
race_rules = "".join(f"<tr><th scope=\"row\">{T(*n)}</th><td>{T(*d)}</td></tr>" for n, d in RACE_RULES)

page("race.html", "Racing | KurumaMod", "レース | KurumaMod", f"""
<section class="hero page" style="padding:0">
  <img src="img/race-hud.jpg" {ALT("A race in progress with the standings and lap clock", "順位表とタイムが出ているレース中の画面")}>
  <div class="copy">
    <div class="wrap">
      <div class="crumb"><a href="index.html">KurumaMod</a> / {T("Racing", "レース")}</div>
      <h1>Racing</h1>
      <p>{T("Host and join with one key. Set a regulation, line up, and go.", "主催も参加も、キー 1 つで。レギュレーションを決めて、並んで、スタート。")}</p>
    </div>
  </div>
</section>

<div class="subnav">
  <div class="wrap">
    <span class="name">Racing</span>
    <nav aria-label="On this page">
      <a href="#flow">{T("How it works", "レースの流れ")}</a>
      <a href="#regulation">{T("Regulation", "レギュレーション")}</a>
      <a href="#setup">{T("Setup limits", "セッティングの制限")}</a>
      <a href="#hud">{T("On track", "走行中")}</a>
      <a href="#timeattack">{T("Time attack", "タイムアタック")}</a>
    </nav>
    <a class="btn" href="download.html">{T("Download", "ダウンロード")}</a>
  </div>
</div>

<section id="flow">
  <div class="wrap">
    <div class="eyebrow">{T("How it works", "レースの流れ")}</div>
    <h2 class="title">{T("Set up a course and hold a race.", "コースを設定して、レースを開催しよう。")}</h2>
    <p class="lead">{T("Build a course once, then open and run races from the K screen.", "コースを作れば、あとは K の画面からレースを開いて走れます。")}</p>
    <ol class="steps">
      <li><h3>{T("Build a course", "コースを作る")}</h3><p>{T("Place a start line and checkpoints anywhere in your world.", "ワールドのどこにでも、スタートラインとチェックポイントを置けます。")}</p></li>
      <li><h3>{T("Open a race", "レースを開く")}</h3><p>{T("Choose the track, laps and regulation.", "トラック・周回・レギュレーションを決めて開きます。")}</p></li>
      <li><h3>{T("Join", "参加する")}</h3><p>{T("Everyone in the world gets an invite and joins from K.", "ワールドの全員に案内が届き、K から参加できます。")}</p></li>
      <li><h3>{T("Start", "スタート")}</h3><p>{T("Start lights, then everyone goes on GO.", "スタートシグナルが消えたら、一斉にスタート。")}</p></li>
    </ol>
    {SHOT("race-invite", ("The race invite at the right edge while driving", "走行中に右端に出た参加の案内"),
          ("Driving with the race invite or the ENTERED panel at the right edge", "走行中、右端に参加の案内か ENTERED の欄が出ているところ"),
          align="right")}
  </div>
</section>

<section class="mist" id="regulation">
  <div class="wrap">
    <div class="eyebrow">{T("Regulation", "レギュレーション")}</div>
    <h2 class="title">{T("Same rules. Pure driving.", "同じ条件で、腕を競おう。")}</h2>
    <p class="lead">{T("Even out the cars with limits on power, weight, grip and more.", "出力・車重・グリップなどの条件で、車の性能をそろえます。")}</p>
    <div class="compare-wrap">
      <table class="compare fit">
        <thead><tr><th scope="col">{T("Rule", "条件")}</th><th scope="col">{T("What it measures", "何を測るか")}</th></tr></thead>
        <tbody>{race_rules}</tbody>
      </table>
    </div>
    {SHOT("race-host", ("The host screen with the regulation and each entrant's check", "決まりと参加者の判定が並ぶ主催者画面"),
          ("Host screen: regulation on the left, entrants with blue OK and red breaches on the right", "主催者画面。左に決まり、右に参加者と判定（適合は青、違反は赤）"),
          whole=True)}
    <div class="packs">
      <div class="pack static"><small>{T("Check", "判定")}</small><h3>{T("Blue OK, red breach", "青が適合、赤が違反")}</h3><p>{T("Every entrant's car is checked automatically.", "参加者全員の車を自動で判定します。")}</p></div>
      <div class="pack static"><small>{T("At the start", "スタート")}</small><h3>{T("Breach means spectating", "違反なら観戦")}</h3><p>{T("Cars outside the rules watch instead of racing.", "条件を外れた車は観戦に回ります。")}</p></div>
      <div class="pack static"><small>{T("Classes", "クラス")}</small><h3>{T("Saved on the server", "サーバーに保存")}</h3><p>{T("Save your favourite rules as named classes for races and time attack.", "よく使う条件をクラスとして保存し、レースにもタイムアタックにも使えます。")}</p></div>
    </div>
  </div>
</section>

<section id="setup">
  <div class="wrap">
    <div class="eyebrow">{T("Setup limits", "セッティングの制限")}</div>
    <h2 class="title">{T("G knows the rules.", "G 画面もレギュレーションに従います。")}</h2>
    <p class="lead">{T("In a race or a class, the setup screen only lets you tune within the rules.", "レース中もクラスで走るときも、セッティング画面は条件の範囲内でしか動かせません。")}</p>
    {SHOT("race-setup", ("The setup screen with hatched out-of-range areas", "範囲外が斜線になったセッティング画面"),
          ("Setup screen (G): out-of-range parts hatched in orange, breaching items and tab in red", "セッティング画面（G）。範囲外が橙の斜線、違反の項目とタブが赤"),
          whole=True)}
  </div>
</section>

<section class="mist" id="hud">
  <div class="wrap">
    <div class="eyebrow">{T("On track", "走行中")}</div>
    <h2 class="title">{T("Graphics like a real racing game.", "本格的なレーシングゲームのような画面。")}</h2>
    {SHOT("race-hud", ("A race in progress with the tower, clock and checkpoint delta", "順位の塔・時計・チェックポイントの差が出ているレース中の画面"),
          ("Mid-race with other cars: tower top left, clock and CLASS top right, checkpoint delta top centre", "ほかの車もいるレース中。左上に順位の塔、右上に時計と CLASS、上の真ん中にチェックポイントの差"),
          whole=True)}
    <div class="packs">
      <div class="pack static"><small>{T("Top left", "左上")}</small><h3>{T("The tower", "順位表")}</h3><p>{T("Everyone's position and gap to the leader, live.", "全員の順位とトップとの差をリアルタイムで。")}</p></div>
      <div class="pack static"><small>{T("Top right", "右上")}</small><h3>{T("Your clock", "ラップタイム")}</h3><p>{T("Lap time and your gap to your best.", "ラップタイムと、自己ベストとの差。")}</p></div>
      <div class="pack static"><small>{T("Top centre", "上の真ん中")}</small><h3>{T("Call-outs", "通知")}</h3><p>{T("Checkpoint deltas, personal bests and the final lap.", "チェックポイントの差、自己ベスト更新、ファイナルラップ。")}</p></div>
    </div>
    {SHOT("race-results", ("The results after the finish", "ゴール後のリザルト"),
          ("Results after the finish (a retired row makes it even better)", "ゴール後のリザルト（リタイアの行があるとなお良い）"))}
  </div>
</section>

<section id="timeattack">
  <div class="wrap">
    <div class="eyebrow">{T("Time attack", "タイムアタック")}</div>
    <h2 class="title">{T("Just drive across the line.", "スタートラインを越えるだけ。")}</h2>
    <p class="lead">{T("Cross a start line and timing begins. Sector times, your gap to your best, and your best lap as a ghost.", "スタートラインを越えれば計測開始。区間タイム、自己ベストとの差、ベストの走りをゴーストで。")}</p>
    {SHOT("race-ghost", ("Time attack beside your ghost", "ゴーストと並んで走るタイムアタック"),
          ("Time attack beside the ghost: sector tower top left, CLASS and BEST top right", "ゴーストと並んで走るタイムアタック。左上に区間の塔、右上に CLASS と BEST"),
          whole=True)}
    <dl class="news-list wide">
      <div><dt>{T("Run in a class", "クラスで走る")}</dt><dd>{T("Pick a class with K and set laps against drivers in the same class.", "K でクラスを選べば、同じクラスの車どうしでタイムを競えます。")}</dd></div>
      <div><dt>{T("Records and rankings", "記録とランキング")}</dt><dd>{T("Rankings for each class and for no class on every track, right on the K screen.", "トラックごとに、クラスなしとクラス別のランキングを K の画面で。")}</dd></div>
    </dl>
    {SHOT("race-timeattack", ("The time attack screen with classes and rankings", "クラスとランキングが並ぶタイムアタックの画面"),
          ("K, Time attack tab: class dropdown on the left, no-class and class rankings on the right (your row highlighted)", "K のタイムアタックのタブ。左にクラスのドロップダウン、右にクラスなしとクラスのランキング（自分の行が光っている）"),
          whole=True)}
  </div>
</section>


<section class="dark cta-band">
  <div class="wrap">
    <div>
      <h2 class="title">{T("Looking for people to race?", "一緒に走る仲間を探すなら。")}</h2>
      <p class="lead">{T("Find races and share regulations on Discord.", "Discord でレースの告知やレギュレーションを共有できます。")}</p>
    </div>
    <div class="acts"><a class="btn light arrow" href="{DISCORD}">Discord</a></div>
  </div>
</section>
""", desc="Host and join races with one key. Set a regulation for power, weight, grip and more, and race with broadcast-style graphics.", image="img/race-hud.jpg")

page("thanks.html", "Thank you for downloading | KurumaMod", "ダウンロードありがとうございます | KurumaMod", f"""
<section class="dark thanks">
  <div class="wrap">
    <svg class="done" viewBox="0 0 64 64" width="72" height="72" aria-hidden="true"><circle cx="32" cy="32" r="30"/><path d="M19 33.5l9 9L46 24"/></svg>
    <div class="eyebrow">KurumaMod {RELEASE}</div>
    <h1>{T("Thank you for downloading.", "ダウンロードありがとうございます。")}</h1>
    <p class="lead" id="thanks-file" data-files="{html.escape(json.dumps([dl_name(b[0], b[1]) for b in DL_BUILDS]))}">{T("Your download should start in a moment.", "まもなくダウンロードが始まります。")} <code id="thanks-name"></code></p>
    <p class="lead" id="thanks-via" data-curseforge="{CF}" data-modrinth="{MR}">{T('The <b></b> page has opened in a new tab. Download KurumaMod there.', '<b></b> のページを新しいタブで開きました。そちらでダウンロードしてください。')}</p>
    <div class="cta-row">
      <a class="btn light" id="thanks-retry" href="download.html#download" data-table>{ICON_DL}{T("Download again", "もう一度ダウンロード")}</a>
      <a class="btn light arrow" id="thanks-open" href="download.html#download" target="_blank" rel="noopener">{T("Open the page again", "ページをもう一度開く")}</a>
    </div>
  </div>
</section>

<section class="support">
  <div class="wrap">
    <div>
      <div class="kofi-logo">{ICON_KOFI}<span>Ko-fi</span></div>
      <h2 class="title">{T("Enjoying the drive? Buy me a coffee.", "気に入ったら、コーヒーを 1 杯。")}</h2>
      <p class="lead">{T("KurumaMod is free, and it stays free. If you like it, a small tip on Ko-fi helps keep development going. It is entirely optional, and supporters get the same mod as everyone else.", "KurumaMod は無料で、これからも無料です。気に入ってもらえたら、Ko-fi からの少しの支援が開発を続ける力になります。支援は任意で、支援してもしなくても MOD の中身は同じです。")}</p>
      <div class="kofi-button">
        <script src="https://storage.ko-fi.com/cdn/widget/Widget_2.js"></script>
        <span data-l="en"><script>kofiwidget2.init('Support me on Ko-fi', '{KOFI_COLOR}', '{KOFI_ID}');kofiwidget2.draw();</script></span>
        <span data-l="ja"><script>kofiwidget2.init('Ko-fi で支援する', '{KOFI_COLOR}', '{KOFI_ID}');kofiwidget2.draw();</script></span>
        <noscript><a class="btn" href="{KOFI}">{ICON_KOFI}Support me on Ko-fi</a></noscript>
      </div>
    </div>
    <iframe class="kofi-panel" id="kofiframe" src="{KOFI}/?hidefeed=true&amp;widget=true&amp;embed=true&amp;preview=true" height="640" title="Ko-fi: jdmmc" loading="lazy"></iframe>
  </div>
</section>

<section class="mist">
  <div class="wrap">
    <div class="eyebrow">{T("Next", "このあと")}</div>
    <h2 class="title">{T("Three steps to the driver's seat.", "あと 3 ステップで、運転席へ。")}</h2>
    <ol class="steps three">
      <li><h3>{T("Put it in mods/", "mods に入れる")}</h3><p>{T("Drop the jar into the mods folder of your Minecraft instance. Fabric also needs Fabric API.", "落とした jar を、Minecraft の mods フォルダーに入れます。Fabric は Fabric API も必要です。")}</p></li>
      <li><h3>{T("Add a car pack", "カーパックを足す")}</h3><p>{T("Add the Basic Car Pack too if you want the rear-engine sports car and the off-roader.", "リアエンジン スポーツとクロカン 4WD に乗るなら、Basic Car Pack も一緒に。")}</p></li>
      <li><h3>{T("Place a car and get in", "車を置いて、乗る")}</h3><p>{T("Take a car from the KurumaMod creative tab, right-click the ground to place it, then right-click the car.", "クリエイティブの KurumaMod タブから車を取り、地面を右クリックで置いて、車を右クリックで乗ります。")}</p></li>
    </ol>
  </div>
</section>

<section>
  <div class="wrap">
    <div class="eyebrow">{T("While it downloads", "待っているあいだに")}</div>
    <h2 class="title">{T("Get more out of it.", "もっと楽しむ。")}</h2>
    <div class="packs">
      <a class="pack" href="download.html#carpacks"><small>{T("Car packs", "カーパック")}</small><h3>{T("Add more cars", "車を増やす")}</h3><p>{T("The Basic Car Pack adds a rear-engine sports car and a 4WD off-roader. One jar works on every version.", "Basic Car Pack でリアエンジンのスポーツカーとクロカン 4WD が増えます。1 つの jar でどのバージョンでも動きます。")}</p><span class="go">{T("See car packs", "カーパックを見る")}</span></a>
      <a class="pack" href="play.html"><small>{T("How to play", "遊び方")}</small><h3>{T("Learn the controls", "操作を覚える")}</h3><p>{T("Driving, tuning, part swaps, races and time attack, explained page by page.", "運転、セッティング、パーツの換装、レースとタイムアタックを、ページごとに説明しています。")}</p><span class="go">{T("Open the guide", "遊び方を開く")}</span></a>
      <a class="pack" href="{DISCORD}"><small>{T("Community", "コミュニティ")}</small><h3>Discord</h3><p>{T("Ask questions, share your cars and courses, and hear about new releases first.", "質問、作った車やコースの共有、新しいバージョンのお知らせはこちらで。")}</p><span class="go">{T("Join the Discord", "Discord に参加する")}</span></a>
    </div>
  </div>
</section>

""", desc="Thank you for downloading KurumaMod.")
PAGES.pop()  # お礼のページは検索に載せない（sitemap から外す）

page("download.html", "Download | KurumaMod", "ダウンロード | KurumaMod", f"""
<section class="dark thanks dl-head">
  <div class="wrap">
    <div class="crumb"><a href="index.html">KurumaMod</a> / {T("Download", "ダウンロード")}</div>
    <h1>{T("Download", "ダウンロード")}</h1>
    <p class="lead">{T("Free, with no ads and no account. Pick your Minecraft version and mod loader, and you are driving in four steps.", "無料、広告なし、登録なし。Minecraft のバージョンと MOD ローダーを選べば、4 ステップで走り出せます。")}</p>
    <dl class="dl-facts">
      <div><dt>Minecraft</dt><dd>1.20.1 / 1.21.1 / 26.3</dd></div>
      <div><dt>{T("Mod loader", "MOD ローダー")}</dt><dd>Forge / NeoForge / Fabric</dd></div>
      <div><dt>{T("Latest version", "最新バージョン")}</dt><dd>{RELEASE}</dd></div>
      <div><dt>{T("License", "ライセンス")}</dt><dd>GPL-3.0</dd></div>
    </dl>
  </div>
</section>

<section class="mist" id="download">
  <div class="wrap">
    <div class="eyebrow">{T("Download", "ダウンロード")}</div>
    <h2 class="title">{T("Pick your loader.", "ローダーを選ぶ。")}</h2>
    <p class="lead">{T(f"KurumaMod {RELEASE}. Pick your Minecraft version and loader, then download straight from this site, CurseForge or Modrinth. Forge and NeoForge need no other mods; Fabric needs Fabric API.", f"KurumaMod {RELEASE}。Minecraft のバージョンとローダーを選んで、このサイトから直接、または CurseForge・Modrinth からダウンロードできます。Forge と NeoForge は前提 MOD がいりません。Fabric は Fabric API が必要です。")}</p>
    <div class="compare-wrap">
      <table class="compare icons">
        <thead><tr><th scope="col">Minecraft</th><th scope="col">Forge</th><th scope="col">NeoForge</th><th scope="col">Fabric</th></tr></thead>
        <tbody>
          <tr><th scope="row">1.20.1</th><td>{dl_jar("forge", "1.20.1")}</td><td>—</td><td>—</td></tr>
          <tr><th scope="row">1.21.1</th><td>—</td><td>{dl_jar("neoforge", "1.21.1")}</td><td>{dl_jar("fabric", "1.21.1")}</td></tr>
          <tr><th scope="row">26.3</th><td>{dl_jar("forge", "26.3")}</td><td>{dl_jar("neoforge", "26.3")}</td><td>{dl_jar("fabric", "26.3")}</td></tr>
        </tbody>
      </table>
    </div>
    {dl_sums()}
    {dl_addon()}
    <p class="lead">{T("Using shader packs? See the", "シェーダーパックを使う方は")} <a href="shaders.html">{T("shader pack page", "シェーダーのページ")}</a>{T(".", "へ。")}</p>
  </div>
</section>

<section id="carpacks">
  <div class="wrap">
    <div class="eyebrow">{T("Car packs", "カーパック")}</div>
    <h2 class="title">{T("Add car packs.", "カーパックを追加する。")}</h2>
    <p class="lead">{T("One car pack jar works on every version and loader.", "カーパックは 1 つの jar で、どのバージョン・どのローダーでも動きます。")}</p>
    <div class="compare-wrap">
      <table class="compare icons">
        <thead><tr><th scope="col">{T("Car pack", "カーパック")}</th><th scope="col">Forge</th><th scope="col">NeoForge</th><th scope="col">Fabric</th></tr></thead>
        <tbody>
          <tr><th scope="row">Basic Car Pack</th><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.20.1 / 26.3</small></td><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.21.1 / 26.3</small></td><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.21.1 / 26.3</small></td></tr>
          <tr><th scope="row">Example Car Pack</th><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.20.1 / 26.3</small></td><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.21.1 / 26.3</small></td><td>{ICON_CHECK}{T("Supported", "対応")}<small class="ver">1.21.1 / 26.3</small></td></tr>
        </tbody>
      </table>
    </div>
    <div class="cta-row">
      <a class="btn outline" href="{CF_BASIC}" target="_blank" rel="noopener">{ICON_CF}Basic Car Pack</a>
      <a class="btn outline" href="{CF_EXAMPLE}" target="_blank" rel="noopener">{ICON_CF}Example Car Pack</a>
    </div>
    <h3 class="sub-title" style="margin-top:56px;font-size:24px;font-weight:500">{T("Community car packs", "コミュニティのカーパック")}</h3>
    <p class="lead">{T("Car packs made by players. Check each page for supported versions.", "プレイヤーが作ったカーパックです。対応するバージョンは、それぞれのページで確かめてください。")}</p>
    <div class="packs" style="margin-top:24px">
      <a class="pack" href="{CF_DREAM_DRIFT}" target="_blank" rel="noopener"><small>{T("By LexusIS300", "作者 LexusIS300")}</small><h3>Dream Drift Pack</h3><p>{T("Adds a sports sedan, with bumpers, spoilers and exhausts to swap.", "スポーツセダンを追加。バンパー、スポイラー、マフラーを換装できます。")}</p><span class="go">CurseForge</span></a>
    </div>
  </div>
</section>

<section class="mist" id="install">
  <div class="wrap">
    <div class="eyebrow">{T("Install", "インストール")}</div>
    <h2 class="title">{T("Four steps to the driver's seat.", "4 ステップで、運転席へ。")}</h2>
    <ol class="steps">
      <li><h3>{T("Put KurumaMod in mods/", "KurumaMod を mods に入れる")}</h3><p>{T("Add the Basic Car Pack too if you want the rear-engine sports car and the off-roader.", "リアエンジン スポーツとクロカン 4WD に乗るなら、Basic Car Pack も一緒に。")}</p></li>
      <li><h3>{T("Open the KurumaMod tab", "KurumaMod タブを開く")}</h3><p>{T("Each car has its own item in the creative inventory.", "クリエイティブインベントリに、車種ごとのアイテムが並びます。")}</p></li>
      <li><h3>{T("Place it and get in", "置いて、乗る")}</h3><p>{T("Right-click the ground to place it, then right-click the car to get in.", "地面を右クリックで置き、車を右クリックで乗ります。")}</p></li>
      <li><h3>{T("Drive!", "走る！")}</h3><p>{T("Seats two, and whoever gets in first drives. Shift + attack picks the car up with its setup.", "2 人乗りで、先に乗った方が運転。Shift ＋ 殴るで、セッティングごと回収できます。")}</p></li>
    </ol>
  </div>
</section>

<section class="dark" id="controls">
  <div class="wrap">
    <div class="eyebrow">{T("Controls", "操作")}</div>
    <h2 class="title">{T("The keys you need.", "覚えるキーはこれだけ。")}</h2>
    <div class="keys">{keys_html()}</div>
  </div>
</section>

<section id="racing">
  <div class="wrap">
    <div class="split" style="align-items:start">
      <div>
        <div class="eyebrow">{T("Racing", "レース")}</div>
        <h2 class="title">{T("Racing: the basics", "レースの基本")}</h2>
        <p class="lead">{T("Server settings are in config/kurumamod-common.toml (abandoned car cleanup, car-to-car collisions).", "サーバーの設定は config/kurumamod-common.toml にあります（放置車両の削除、車同士の当たり判定）。")}</p>
      </div>
      <dl class="news-list">
        <div><dt>{T("Build a course (OP)", "コースを作る（OP）")}</dt><dd>{T("Mark both ends of each line with <code>/kuruma-admin point</code>. Face the racing direction and run <code>/kuruma-admin course create &lt;name&gt;</code>, then add checkpoints in order with <code>/kuruma-admin course checkpoint &lt;name&gt;</code>.",
                                                                     "各ラインの両端を <code>/kuruma-admin point</code> で指定し、走る向きを向いて <code>/kuruma-admin course create &lt;名前&gt;</code>。続けてチェックポイントを通る順に <code>/kuruma-admin course checkpoint &lt;名前&gt;</code>。")}</dd></div>
        <div><dt>{T("Time attack", "タイムアタック")}</dt><dd>{T("Drive across a start line for a warm-up lap. Timing starts the next time you cross it. Pick a class with K if you like.", "スタートラインを越えるとウォームアップの 1 周、次に越えたところから計測。クラスで走るなら K で選びます。")}</dd></div>
        <div><dt>{T("Race", "レース")}</dt><dd>{T("Press K and open a race from the Host a race tab. Others press K when the invite appears and press Join. The host presses Start. <a href='race.html'>How racing works</a>",
                                                   "K の「レースを開く」のタブでレースを開く → 参加の案内が出たら参加者も K を押して「参加する」 → 主催者が「スタート」。<a href='race.html'>レースの詳しい説明</a>")}</dd></div>
        <div><dt>{T("Records", "記録")}</dt><dd>{T("Press K. The Time attack tab shows the rankings for each track.", "K のタイムアタックのタブで、トラックごとのランキングを見られます。")}</dd></div>
      </dl>
    </div>
  </div>
</section>

<section class="mist" id="faq">
  <div class="wrap">
    <div class="eyebrow">{T("Videos, modpacks and license", "動画・モッドパック・ライセンス")}</div>
    <h2 class="title">{T("Go ahead and share it.", "どんどん使ってください。")}</h2>
    <dl class="news-list wide">
      <div><dt>{T("Videos and streams", "動画・配信")}</dt><dd>{T("Feel free. Just put a link to the mod page in the description. No need to ask.", "ご自由にどうぞ。概要欄に MOD のページへのリンクを貼ってもらえれば、許可は不要です。")}</dd></div>
      <div><dt>{T("Modpacks", "モッドパック")}</dt><dd>{T("Welcome. Please add it as a CurseForge / Modrinth dependency instead of bundling the jar, so players always get the latest version.", "歓迎です。jar を同梱するより CurseForge／Modrinth の依存として追加してもらえると、いつも最新バージョンが届きます。")}</dd></div>
      <div><dt>{T("License", "ライセンス")}</dt><dd>{T("Free software under the GNU General Public License v3.0 only (GPL-3.0-only).", "GNU General Public License v3.0 only（GPL-3.0-only）のフリーソフトウェアです。")}</dd></div>
      <div><dt>{T("Make your own cars", "自分の車を作る")}</dt><dd>{T(guide_en, guide_ja)}</dd></div>
    </dl>
  </div>
</section>

<section class="dark cta-band">
  <div class="wrap">
    <div>
      <h2 class="title">{T("Questions? Ask on Discord.", "困ったら Discord へ。")}</h2>
      <p class="lead">{T("Bug reports, setups and new car packs all land there first.", "不具合の報告も、セッティングの共有も、新しいカーパックの話題も、まずはここで。")}</p>
    </div>
    <div class="acts"><a class="btn light arrow" href="{DISCORD}">Discord</a></div>
  </div>
</section>
""")

print("ok")


# ---------- カーパック作成ガイド ----------
# guide-src/PACK_CREATE_GUIDE.html を正として、章をページごとに振り分けてサイトの見た目で書き出す。
# ガイドを直したら、こちらは作り直すだけでよい。
import base64

GUIDE_SRC = Path(sys.argv[2]) if len(sys.argv) > 2 else HERE / "guide-src" / "PACK_CREATE_GUIDE.html"
GPAGES = [
    ("home", "guide.html", ("Home", "入口")),
    ("prep", "guide-prep.html", ("Setup", "準備")),
    ("car", "guide-car.html", ("Car", "車")),
    ("parts", "guide-parts.html", ("Parts", "パーツ")),
    ("wheel", "guide-wheel.html", ("Wheel", "ホイール")),
    ("tire", "guide-tire.html", ("Tyre", "タイヤ")),
    ("ship", "guide-ship.html", ("Shipping", "配布")),
]
GFILE = {k: f for k, f, _ in GPAGES}
GTITLE = {
    "home": (("Car Pack Guide", "カーパック作成ガイド"), ("From a mesh in Blender to a car you can drive in Minecraft. No Java, and no Blender experience needed.", "Blender で作った車を、Minecraft の中で走らせるまで。Java も Blender の経験も要りません。")),
    "prep": (("Get set up", "制作の準備"), ("Copy the example pack and set up your own car pack folder.", "見本のパックをコピーして、自分のカーパックフォルダを用意する。")),
    "car": (("Make a car", "車を作る"), ("Body model, lights, glass and mirrors, file layout and JSON, sounds, and the spec.", "車体のモデル、灯火・ガラス・ミラー、置き場所と JSON、音、諸元（走り）。")),
    "wheel": (("Make a wheel", "ホイールを作る"), ("The wheel model, and turning it into a part players can pick.", "ホイールのモデルと、換装画面で選べる部品にする方法。")),
    "tire": (("Make a tyre", "タイヤを作る"), ("The tyre model, and tyres that change grip on each surface.", "タイヤのモデルと、路面ごとのグリップが変わるタイヤの部品。")),
    "parts": (("Make parts", "パーツを作る"), ("Body parts such as aero and fenders, exhausts, and turbos and blow-off valves.", "エアロやフェンダーなどの外装パーツ、マフラー、ターボとブローオフバルブ。")),
    "ship": (("Ship it", "配布する"), ("Pack your car pack folder into a jar and share it, and fix what does not work.", "カーパックフォルダを jar に固めて配る。うまく動かないときの直しかた。")),
}


def build_guide():
    if not GUIDE_SRC.exists():
        print(f"ガイドが見つからないので飛ばします: {GUIDE_SRC}")
        return
    src = GUIDE_SRC.read_text(encoding="utf-8")

    # 埋め込みの画像はファイルへ出す（ページごとに 900KB を抱えないため）
    count = [0]

    def unembed(mo):
        count[0] += 1
        ext = "png" if mo.group(1) == "png" else "jpg"
        name = f"img/guide-{count[0]}.{ext}"
        (OUT / name).write_bytes(base64.b64decode(mo.group(2)))
        return f'src="{name}" loading="lazy"'
    src = re.sub(r'src="data:image/(png|jpeg);base64,([A-Za-z0-9+/=\s]+)"', unembed, src)

    sections = re.findall(r'<section id="([^"]+)" data-guide="([^"]+)">(.*?)</section>', src, re.S)
    sec_pages = {sid: pages.split() for sid, pages, _ in sections}
    # 章の中の見出しの id も、その章のページへ結びつける
    id_pages = dict(sec_pages)
    for sid, pages, body in sections:
        for inner in re.findall(r'\bid="([^"]+)"', body):
            id_pages.setdefault(inner, pages.split())

    # 目次。章のリンクの組と、まとまり（<div class="toc-grp">「作る」「調整」など）の開き・閉じを順に拾う
    toc = []
    nav = re.search(r'<nav class="toc">(.*?)</nav>', src, re.S).group(1)
    grp_open = False
    for mo in re.finditer(r'<a href="#([^"]+)" data-guide="([^"]+)" class="ja">(.*?)</a><a href="#\1" data-guide="\2" class="en">(.*?)</a>'
                          r'|<div class="toc-grp" data-guide="([^"]+)"><span class="ja">(.*?)</span><span class="en">(.*?)</span>'
                          r'|</div>', nav):
        if mo.group(1):
            toc.append(("a", mo.group(1), mo.group(2).split(), mo.group(3), mo.group(4)))
        elif mo.group(5):
            toc.append(("open", None, mo.group(5).split(), mo.group(6), mo.group(7)))
            grp_open = True
        elif grp_open:
            toc.append(("close", None, [], None, None))
            grp_open = False
    foot = re.search(r"<footer>(.*?)</footer>", src, re.S).group(1)

    def relink(html, page):
        def fix(mo):
            target = mo.group(1)
            if target in GFILE:
                return f'href="{GFILE[target]}"'
            pages = id_pages.get(target)
            if not pages or page in pages:
                return mo.group(0)
            return f'href="{GFILE[pages[0]]}#{target}"'
        return re.sub(r'href="#([^"]+)"', fix, html)

    def tabs_for(page):
        cur = ' aria-current="page"'
        return "".join(f'<a href="{f}"{cur if k == page else ""}>{T(*label)}</a>' for k, f, label in GPAGES)

    for key, file, label in GPAGES:
        (title, sub) = GTITLE[key]
        body_secs = "".join(
            f'<section class="gsec" id="{sid}">{relink(body, key)}</section>'
            for sid, pages, body in sections if key in pages.split())
        if key == "home":
            side = ""
            layout_cls = "glayout solo"
        else:
            items = ""
            inside = False
            for kind, sid, pages, ja, en in toc:
                if kind == "close":
                    if inside:
                        items += "</div>"
                    inside = False
                elif key not in pages:
                    continue
                elif kind == "open":
                    items += f'<div class="ggrp"><div class="gt">{T(en, ja)}</div>'
                    inside = True
                else:
                    items += f'<a href="#{sid}">{T(en, ja)}</a>'
            side = f'<nav class="gtoc" aria-label="Contents"><div class="tt">{T("Contents", "目次")}</div>{items}</nav>'
            layout_cls = "glayout"
            body_secs += f'<div class="gfoot">{relink(foot, key)}</div>'
        extra = ""
        if key == "home":
            extra = f"""
<section class="mist">
  <div class="wrap">
    <h2 class="title">{T("Start from the example", "見本から始める")}</h2>
    <p class="lead">{T("The Example Car Pack has a sample car and two wheels. Copy it, rename it, and make it yours. No credit required.", "Example Car Pack には、サンプルの車とホイールが 2 つ入っています。コピーして名前を変えれば、あなたのパックの土台になります。クレジット表記は不要です。")}</p>
    <div class="cta-row"><a class="btn arrow" href="{CF_EXAMPLE}">{ICON_CF}{T("Example Car Pack on CurseForge", "Example Car Pack（CurseForge）")}</a><a class="btn outline" href="{DISCORD}">{T("Ask on Discord", "Discord で質問する")}</a></div>
  </div>
</section>"""
        body = f"""
<section class="ghero">
  <div class="wrap">
    <div class="crumb"><a href="index.html">KurumaMod</a> / {T("Car Pack Guide", "カーパック作成ガイド")}{"" if key == "home" else " / " + T(*label)}</div>
    <h1>{T(*title)}</h1>
    <p>{T(*sub)}</p>
  </div>
</section>
<div class="gtabs-bar"><div class="wrap"><nav class="gtabs" aria-label="Guide pages">{tabs_for(key)}</nav></div></div>

<div class="wrap {layout_cls}">
  {side}
  <div class="gdoc">{body_secs}</div>
</div>
{extra}
"""
        en_title = ("Car Pack Guide" if key == "home" else f"{title[0]} | Car Pack Guide") + " | KurumaMod"
        ja_title = ("カーパック作成ガイド" if key == "home" else f"{title[1]} | カーパック作成ガイド") + " | KurumaMod"
        page(file, en_title, ja_title, body, desc=sub[0])
    print(f"guide ok ({len(sections)} sections, {count[0]} images)")


build_guide()


# ---------- プレイヤーガイド ----------
# もう遊んでいる人向けの、機能の説明と操作方法。型は play.py、文は play_text.py、スタイルは play.css
sys.path.insert(0, str(HERE))
import play

play.build(page, T)


# サイトマップ。page() で書き出したページをそのまま並べるので、ページを足せば自動で載る。
# 英語と日本語は同じ URL（site.js が切り替える）なので、言語ごとの URL は持たない。
# lastmod は書かない——作り直すたびに全ページの日付が今日になり、かえって当てにならなくなる
# 以前の URL。外に貼られたリンクが切れないよう、新しいページへ送るだけのページを残す（sitemap には載せない）
(OUT / "start.html").write_text(f"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Download | KurumaMod</title>
<meta name="robots" content="noindex">
<link rel="canonical" href="{SITE}download.html">
<meta http-equiv="refresh" content="0; url=download.html">
<script>location.replace('download.html' + location.hash);</script>
</head>
<body><a href="download.html">Download KurumaMod</a></body>
</html>
""", encoding="utf-8")


def write_sitemap():
    # 順番に意味は無いが、読んだときに分かりやすいようトップを先頭に
    ordered = sorted(PAGES, key=lambda u: u != SITE)
    urls = "".join(f"  <url><loc>{html.escape(u)}</loc></url>\n" for u in ordered)
    (OUT / "sitemap.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        f"{urls}</urlset>\n", encoding="utf-8")
    # 検索エンジンがサイトマップを見つけられるよう、robots.txt から指す
    (OUT / "robots.txt").write_text(f"User-agent: *\nAllow: /\n\nSitemap: {SITE}sitemap.xml\n", encoding="utf-8")
    print(f"sitemap ok ({len(PAGES)} pages)")


write_sitemap()
