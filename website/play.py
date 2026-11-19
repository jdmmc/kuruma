"""プレイヤーガイド（play.html と play-*.html）を書き出す。gen.py が最後に build() を呼ぶ。

もう遊んでいる人に、機能の説明と操作方法を伝えるページ。宣伝のページ（トップ・特徴・レース）と、
パック制作者向けの作成ガイドとは読む人が違う。

<b>書くのは play_text.py</b>（章と、章の中の機能）。ここは型どおりに並べるだけ:
  1 機能 = 見出しと 1 行 → 開き方 → 手順 → 表 → 覚えておくこと → 関連
どの部品も省ける。画面写真は img/<名前>.jpg があれば出し、無ければ点線の枠（撮るファイル名と写すもの）。
スタイルは play.css。
"""
from pathlib import Path

import play_text

HERE = Path(__file__).resolve().parent


def build(page, T):
    """全ページを書き出す。page と T は gen.py のもの。"""
    chapters = play_text.CHAPTERS
    written = [c for c in chapters if c.get("units")]

    def key(label):
        return f'<span class="pkey">{label}</span>'

    def keys(text):
        """「G」「Ctrl+L」「W / S」をキーの札にする。"""
        return "".join(key(part) for part in text.split(" / "))

    def inline(pair):
        """文の中の [[G]] をキーの札にする。"""
        import re
        return T(*(re.sub(r"\[\[(.+?)\]\]", lambda m: key(m.group(1)), text) for text in pair))

    def shot(spec, wide=False):
        if spec is None:
            return ""
        name, note = spec
        cls = "pshot wide" if wide else "pshot"
        ja = HERE / "img" / f"{name}-ja.jpg"
        if (HERE / "img" / f"{name}.jpg").exists():
            if ja.exists():
                return f'<div class="{cls}">{T(f"""<img src="img/{name}.jpg" alt="{note[0]}">""", f"""<img src="img/{name}-ja.jpg" alt="{note[1]}">""")}</div>'
            return f'<div class="{cls}"><img src="img/{name}.jpg" alt="{note[0]}" data-alt-ja="{note[1]}"></div>'
        return f'<div class="{cls} todo"><div><b>img/{name}.jpg</b>{T(*note)}</div></div>'

    def tabs(current):
        cur = ' aria-current="page"'
        out = f'<a href="play.html"{cur if current is None else ""}>{T("Home", "入口")}</a>'
        for chapter in written:
            out += f'<a href="{chapter["file"]}"{cur if chapter is current else ""}>{T(*chapter["tab"])}</a>'
        return out

    def hero(crumb, title, sub, current):
        tail = "" if crumb is None else " / " + T(*crumb)
        return f"""
<section class="ghero">
  <div class="wrap">
    <div class="crumb"><a href="index.html">KurumaMod</a> / <a href="play.html">{T("Player Guide", "プレイヤーガイド")}</a>{tail}</div>
    <h1>{T(*title)}</h1>
    <p>{T(*sub)}</p>
  </div>
</section>
<div class="gtabs-bar"><div class="wrap"><nav class="gtabs" aria-label="Player guide chapters">{tabs(current)}</nav></div></div>
"""

    def unit(u):
        out = f'<section class="punit" id="{u["id"]}"><h2>{T(*u["title"])}</h2><p class="pwhat">{inline(u["what"])}</p>'
        for text in u.get("text", []):
            out += f'<p class="ptext">{inline(text)}</p>'
        if u.get("open"):
            path = []
            for kind, value in u["open"]:
                path.append(keys(value) if kind == "key" else f'<span class="pwhere">{T(*value)}</span>')
            cond = f'<span class="pcond">{T(*u["cond"])}</span>' if u.get("cond") else ""
            out += (f'<h3>{T("HOW TO OPEN", "開き方")}</h3><div class="popen">'
                    + '<span class="parrow">›</span>'.join(path) + cond + '</div>')
        if u.get("steps"):
            out += f'<h3>{T("STEPS", "手順")}</h3><ol class="phow">'
            for step in u["steps"]:
                sub = f'<span class="psub">{inline(step["sub"])}</span>' if step.get("sub") else ""
                picture = shot(step.get("shot"))
                out += f'<li{"" if picture else " class=" + chr(34) + "noshot" + chr(34)}><p>{inline(step["text"])}{sub}</p>{picture}</li>'
            out += "</ol>"
        if u.get("shot"):
            out += shot(u["shot"], wide=True)
        for table in u.get("tables", []):
            head = "".join(f"<th>{T(*h)}</th>" for h in table["head"])
            rows = ""
            for row in table["rows"]:
                cells = "".join((f"<th>{inline(c)}</th>" if i == 0 else f"<td>{inline(c)}</td>") for i, c in enumerate(row))
                rows += f"<tr>{cells}</tr>"
            out += (f'<h3>{T(*table["title"])}</h3><div class="ptable-wrap"><table class="ptable">'
                    f"<thead><tr>{head}</tr></thead><tbody>{rows}</tbody></table></div>")
            if table.get("note"):
                out += f'<p class="ptext" style="margin-top:10px;font-size:14px;color:var(--grey)">{inline(table["note"])}</p>'
        if u.get("facts"):
            out += f'<h3>{T("GOOD TO KNOW", "覚えておくこと")}</h3><div class="pfacts">'
            out += "".join(f"<div><b>{inline(h)}</b>{inline(b)}</div>" for h, b in u["facts"])
            out += "</div>"
        if u.get("related"):
            out += f'<h3>{T("RELATED", "関連")}</h3><div class="prelated">'
            out += "".join(f'<a href="{href}">{T(*label)}</a>' for href, label in u["related"])
            out += "</div>"
        return out + "</section>"

    def intro(chapter):
        # 章の冒頭: この章で何ができるかを、写真と一言・行き先つきの一覧で見せる
        it = chapter.get("intro")
        if not it:
            return ""
        out = '<section class="pintro">' + shot(it["shot"], wide=True) if it.get("shot") else '<section class="pintro">'
        out += f'<p class="plead">{inline(it["lead"])}</p><ul class="pcan">'
        for anchor, head, body in it["points"]:
            out += f'<li><a href="#{anchor}"><b>{T(*head)}</b><span>{inline(body)}</span></a></li>'
        return out + "</ul></section>"

    # ---- 章のページ
    for index, chapter in enumerate(written):
        toc = "".join(f'<li><a href="#{u["id"]}">{T(*u["title"])}</a></li>' for u in chapter["units"])
        before = written[index - 1] if index > 0 else None
        after = written[index + 1] if index + 1 < len(written) else None
        pager = '<nav class="ppager">'
        pager += (f'<a href="{before["file"]}"><small>{T("Previous chapter", "前の章")}</small>← {T(*before["tab"])}</a>'
                  if before else f'<a href="play.html"><small>{T("Player Guide", "プレイヤーガイド")}</small>← {T("Home", "入口")}</a>')
        pager += (f'<a href="{after["file"]}" style="text-align:right"><small>{T("Next chapter", "次の章")}</small>{T(*after["tab"])} →</a>'
                  if after else "<span></span>")
        pager += "</nav>"
        body = hero(chapter["tab"], chapter["title"], chapter["sub"], chapter) + f"""
<div class="wrap play">
  <aside class="ptoc">
    <h4>{T("In this chapter", "この章")}</h4>
    <ol>{toc}</ol>
    <h4>{T("Looking for a key?", "キーを探すなら")}</h4>
    <ol><li><a href="play.html#keys">{T("Key cheat sheet", "キーの早見表")}</a></li></ol>
  </aside>
  <main class="pmain">
    {intro(chapter)}
    {"".join(unit(u) for u in chapter["units"])}
    {pager}
  </main>
</div>
"""
        page(chapter["file"], f'{chapter["title"][0]} | Player Guide | KurumaMod',
             f'{chapter["title"][1]} | プレイヤーガイド | KurumaMod', body, desc=chapter["sub"][0])

    # ---- 入口
    cards = ""
    for number, chapter in enumerate(chapters, start=1):
        inner = (f'<span class="pnum">{T(f"Chapter {number}", f"{number} 章")}</span><b>{T(*chapter["tab"])}</b>'
                 f'<p>{T(*chapter["sub"])}</p>')
        if chapter.get("units"):
            cards += f'<a href="{chapter["file"]}">{inner}</a>'
        else:
            cards += f'<div class="soon">{inner}<p>{T("Coming soon", "準備中")}</p></div>'
    key_rows = "".join(f'<div>{keys(k)}<span>{T(*d)}</span></div>' for k, d in play_text.KEYS)
    screens = "".join(f"<tr><th>{keys(k)}</th><td>{T(*name)}</td><td>{T(*what)}</td></tr>"
                      for k, name, what in play_text.SCREENS)
    home = hero(None, ("Player Guide", "プレイヤーガイド"),
                ("What each feature does and how to use it, for people who are already driving.",
                 "もう走っている人のための、機能の説明と操作のしかた。"), None) + f"""
<div class="wrap phome">
  <section>
    <h2>{T("Chapters", "章")}</h2>
    <p class="plead">{T("Each chapter lists its features on the left.", "どの章も、左にその章の機能が並びます。")}</p>
    <div class="pchapters">{cards}</div>
  </section>
  <section id="keys">
    <h2>{T("Key cheat sheet", "キーの早見表")}</h2>
    <p class="plead">{T("These are the defaults. Change them under Options → Controls → Key Binds → KurumaMod.",
                         "初期設定のキーです。変えるときは、設定 → 操作設定 → キー割り当て → KurumaMod から。")}</p>
    <div class="pkeys">{key_rows}</div>
  </section>
  <section id="screens">
    <h2>{T("Which key opens what", "どのキーで何が開くか")}</h2>
    <p class="plead">{T("Every screen opens over the game, without pausing it.", "どの画面も、ゲームを止めずに走っている画面の上に開きます。")}</p>
    <div class="ptable-wrap"><table class="ptable"><thead><tr><th>{T("Key", "キー")}</th><th>{T("Screen", "画面")}</th><th>{T("What you do there", "できること")}</th></tr></thead><tbody>{screens}</tbody></table></div>
  </section>
</div>
"""
    page("play.html", "Player Guide | KurumaMod", "プレイヤーガイド | KurumaMod", home,
         desc="How to use KurumaMod: driving, setup, parts and looks, lights and camera, controllers and racing.")
    print(f"play ok ({len(written)} chapters, {sum(len(c['units']) for c in written)} features)")
