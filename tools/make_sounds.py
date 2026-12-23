# -*- coding: utf-8 -*-
"""衝突音を合成し、低回転用の排気音と、繰り返しの目立たないスキール音を作る。

- crash.ogg       … 金属がひしゃげる一撃。広帯域のノイズ＋減衰する金属の倍音
- roadnoise.ogg   … タイヤと路面の音。800〜1000Hz に山のある広帯域の雑音と、低いゴロゴロ
- wind.ogg        … 風切り音。1kHz より上が主役の空気の流れの雑音
- exhaust_high.ogg … exhaust.ogg を 1 オクターブ上へ縮めたもの（レブ側を伸ばすため）
- slip.ogg        … 合成したスキール音の伸ばし（キィー）。狭い帯域の雑音 2 本がさまよう音
- slip_chatter.ogg … 同じ音の刻み（キキキキ）。滑り始めだけ鳴らす
- race_light.ogg  … スタート信号が 1 つ点く音。低い短音
- race_start.ogg  … 消灯＝号砲。1 オクターブ上を長めに
- race_split.ogg  … チェックポイント通過。ごく短い高音
- race_finish.ogg … ゴール。上がっていく 3 音
- turbo.ogg       … ターボの過給音（ヒュイーン）。鋭い共鳴の笛の音
- blowoff.ogg     … ブローオフバルブ（プシュッ）。sample/blowoff.mp3（生成 AI）から取り込む。
                    合成版（blowoff()）は候補として残してある
- horn.ogg        … クラクション（プッ）。高低 2 つのホーンを合成して重ねる

Minecraft の制約に合わせて **48kHz モノラルの OGG Vorbis** で書く
（ステレオだと 3D 定位が掛からない）。
"""
import sys

import numpy as np
import soundfile as sf

SR = 48000
OUT = "core/src/main/resources/assets/kurumamod/sounds/"
SAMPLE = "sample/"


def write_ogg(name, data, chunk_seconds=1.0):
    """OGG Vorbis で書き出す。**1 回で全部渡さず、刻んで書くこと。**

    `sf.write` に長い配列を一度に渡すと、<b>libsndfile の中でスタックが溢れて
    Python ごと落ちる</b>（Windows fatal exception: stack overflow。終了コード 127 だけが
    返り、例外もトレースバックも出ないので原因が分かりにくい）。実測では 48kHz モノラルで
    <b>10 秒までは通り、11 秒で落ちる</b>。既存の音がどれも数秒だったので表に出ていなかった。

    `SoundFile` を開いて 1 秒ずつ書けば 25 秒でも問題ない。長さに依らずこちらを通す。
    """
    data = np.asarray(data, dtype=np.float32)
    step = max(1, int(SR * chunk_seconds))
    with sf.SoundFile(OUT + name, "w", samplerate=SR, channels=1,
                      format="OGG", subtype="VORBIS") as out:
        for i in range(0, len(data), step):
            out.write(data[i:i + step])
    return len(data) / SR


def crash():
    dur = 0.85
    n = int(SR * dur)
    t = np.arange(n) / SR
    rng = np.random.default_rng(20260807)

    # 広帯域のノイズ。立ち上がり 2ms、減衰 0.18s。板金がひしゃげる音の芯
    noise = rng.standard_normal(n)
    # 軽く低域寄りにする（1 次のローパスを 2 回）
    for _ in range(2):
        a = 0.35
        filtered = np.empty_like(noise)
        acc = 0.0
        for i in range(n):
            acc = a * noise[i] + (1 - a) * acc
            filtered[i] = acc
        noise = filtered
    noise /= np.max(np.abs(noise))
    attack = np.clip(t / 0.002, 0, 1)
    body = noise * attack * np.exp(-t / 0.18)

    # 金属の倍音。減衰の速さを変えて重ねると「カン」ではなく「ガシャン」になる
    partials = [(147.0, 0.55, 0.9), (311.0, 0.40, 0.6), (622.0, 0.28, 0.45),
                (1043.0, 0.18, 0.3), (1867.0, 0.12, 0.2)]
    ring = np.zeros(n)
    for freq, decay, amp in partials:
        phase = rng.uniform(0, 2 * np.pi)
        ring += amp * np.sin(2 * np.pi * freq * t + phase) * np.exp(-t / decay)
    ring *= attack
    ring /= np.max(np.abs(ring))

    # ガラスが散る細かい成分。少し遅れて始める
    glass = rng.standard_normal(n) * np.exp(-np.maximum(t - 0.03, 0) / 0.25)
    glass *= np.sin(2 * np.pi * 5200 * t) * 0.15
    glass[t < 0.03] = 0.0

    mix = 0.75 * body + 0.5 * ring + 0.35 * glass
    mix /= np.max(np.abs(mix)) * 1.05
    # 末尾を落として切れ目を消す
    tail = int(SR * 0.05)
    mix[-tail:] *= np.linspace(1, 0, tail)
    write_ogg("crash.ogg", mix)
    return dur


def exhaust_high(octaves=-1.0):
    """排気音を 1 オクターブ上へ。長さは半分になる。

    ピッチの倍率には 0.5〜2.0 の壁があるので、音源が 1 つだとレブの伸びが足りない。
    **伸ばすのは上側**であって下側ではない——1 オクターブ下の音源を足すと、
    アイドルが元音源の 4 分の 1 の音程になって<b>聞こえなくなる</b>（実際にそうなった）。
    アイドルは音源 1 枚だった頃と同じ高さに置いたまま、レブ側だけを継ぎ足す。
    元がループ済みなら、伸縮してもループのままなのでつなぎ直しは要らない。
    """
    data, sr = sf.read(OUT + "exhaust.ogg", dtype="float64", always_2d=False)
    ratio = 2.0 ** octaves
    n = int(len(data) * ratio)
    src = np.arange(n) / ratio
    # 端をまたぐ補間はループの先頭へ回り込ませる（継ぎ目を作らない）
    i0 = np.floor(src).astype(int)
    frac = src - i0
    out = data[i0 % len(data)] * (1 - frac) + data[(i0 + 1) % len(data)] * frac
    assert sr == SR, sr
    return write_ogg("exhaust_high.ogg", out)


def read_loop(src, pitch):
    """ループ音を可変ピッチで読む。末尾は先頭へ回り込む。"""
    phase = np.cumsum(pitch)
    idx = phase % len(src)
    i0 = np.floor(idx).astype(np.int64)
    frac = idx - i0
    return src[i0] * (1 - frac) + src[(i0 + 1) % len(src)] * frac


#: スキール音の耳で感じる大きさ（loudness()）。素材から作っていた頃の slip.ogg の平均に揃えてある。
SLIP_LOUDNESS = 0.1968


def shaped_noise(n, shape, rng):
    """長さ n でちょうど周期的な雑音を、周波数の関数 shape(f) の形に染める。"""
    spec = np.fft.rfft(rng.standard_normal(n))
    f = np.maximum(np.fft.rfftfreq(n, 1 / SR), 1e-3)
    x = np.fft.irfft(spec * shape(f), n)
    return x / np.std(x)


def octave_bump(f, center, width):
    """対数の周波数で center を頂点にした山（width はオクターブ）。"""
    return np.exp(-0.5 * (np.log2(f / center) / width) ** 2)


def roadnoise(name="roadnoise.ogg", seconds=4.0, seed=61, target_db=-25.0):
    """タイヤと路面の音。

    <b>以前の素材は 0.20 秒しかなく</b>、ループすると 1 秒に 5 回同じ音が戻ってきて「ブーン」と
    周期が聞こえた。4 秒の周期的な雑音で作り直す。

    形は測定に合わせる: タイヤと路面の音は 800〜1000Hz に山のある広帯域の音
    （TRL・IOA のトラックのタイヤで 800Hz、カタールの車載測定で速度によらず 1000Hz）。
    低い側に路面の凹凸が車体を揺する 140Hz あたりのゴロゴロを薄く足す。
    大きさが速さで変わるのはコード側（速度 10 倍で 30dB）。
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    tire = shaped_noise(n, lambda f: octave_bump(f, 900.0, 0.9)
                        + 0.45 * octave_bump(f, 140.0, 0.8) * (f / 40.0) ** 2 / (1 + (f / 40.0) ** 2), rng)
    tire *= 10 ** (target_db / 20) / loudness(tire)
    return write_ogg(name, tire)


def wind(name="wind.ogg", seconds=4.0, seed=67, target_db=-26.0):
    """風切り音。

    以前の素材も 0.20 秒で、しかも重心 109Hz と低音ばかりだった。1kHz より上は空気の流れの音が
    主役（Chalmers のタイヤ騒音の資料）なので、200Hz から上を立ち上げて 1kHz を頂点に広く取り、
    車体が煽られる低い揺れを薄く足す。大きさが速さで変わるのはコード側（空力音なので速さの 6 乗）。
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    # 上は 3.5kHz で落とす。落とさないと重心が 3.6kHz まで上がり、「ゴォー」ではなく「サー」になった
    air = shaped_noise(n, lambda f: ((f / 200.0) ** 2 / (1 + (f / 200.0) ** 2) * octave_bump(f, 1000.0, 1.3)
                                     + 0.25 * octave_bump(f, 70.0, 0.7)) / (1 + (f / 3500.0) ** 2), rng)
    air *= 10 ** (target_db / 20) / loudness(air)
    return write_ogg(name, air)


def periodic_noise(n, lo, hi, rng):
    """長さ n でちょうど周期的な帯域雑音。標準偏差 1 に揃えて返す。

    FFT で帯域を切って戻すので、<b>先頭と末尾が必ず繋がる</b>（クロスフェード要らず）。
    ループ素材の揺らぎや雑音はこれで作ると、継ぎ目が原理的に出ない。
    """
    spec = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    x = np.fft.irfft(spec, n)
    return x / np.std(x)


def resonator(x, freq, q):
    """中心周波数が時間で動く 2 次の共振。白色雑音を通すと、さまよう「鳴き」になる。

    係数がサンプルごとに変わるので 1 サンプルずつ回す（3 秒で 1 秒ほど）。標準偏差 1 に揃えて返す。
    """
    y = np.zeros_like(x)
    y1 = y2 = 0.0
    for i in range(len(x)):
        w = 2 * np.pi * freq[i] / SR
        r = 1 - w / (2 * q)
        y0 = (1 - r) * x[i] + 2 * r * np.cos(w) * y1 - r * r * y2
        y[i] = y0
        y2 = y1
        y1 = y0
    return y / np.std(y)


def looped(process, n, *signals):
    """周期的な入力を 2 周ぶん通して、2 周目だけを返す。

    共振フィルタは直前の状態を持つので、1 周だけ通すと<b>頭だけ立ち上がりの過渡が入り</b>、
    末尾と先頭が繋がらない。2 周目は 1 周目の末尾から続いているので、そこだけ取れば
    ループの継ぎ目がちょうど繋がる（この共振の減衰は 10ms ほどなので 1 周で十分落ち着く）。
    """
    return process(*(np.tile(sig, 2) for sig in signals))[n:]


def flatten_loop(data, window):
    """ループ素材を `flatten()` する。3 周並べて真ん中を取る。

    そのまま均すと、端では窓がはみ出して（反射で埋める）補正が狂い、継ぎ目で音量が段になる。
    """
    n = len(data)
    return flatten(np.tile(data, 3), window)[n:2 * n]


def squeal(name, seconds=3.0, center=1380.0, chatter_hz=0.0, seed=3, target=SLIP_LOUDNESS, peak=0.90,
           gain=1.0, rough=0.0, rough_hz=7.0, upper=0.65, third=0.30, hiss=0.0, lowpass=0.0):
    """スキール音を合成する。{chatter_hz} が 0 なら伸ばした「キィー」、正なら「キキキキ」の刻み。

    <b>狭い帯域の雑音 2 本（{center}Hz とその倍）が、ゆっくり・細かくさまよう音</b>で作る。
    発振器は使わない。聞き比べで決めたときは 1150Hz で、「もう少し高く」で 2 割上げた。

    <b>籠らせないこと。</b>最初は 2 本の帯だけで 6kHz より上を削っていたので、4kHz より上が
    全体の -31dB しかなく籠って聞こえた。削るのをやめ、上の帯を 0.45 → {upper}、3 倍の帯
    （{third}）を足して -13dB まで持ち上げてある（音色の重心 1973 → 2783Hz）。ゴムの擦れ
    （{hiss}、4〜10kHz の雑音）まで足すと鋭すぎた（聞き比べで不採用）。

    - <b>素材（sample/slip.mp3）はやめた。</b>エネルギーのほとんどが 1.2〜1.5kHz の帯に
      広く散っていて（スペクトルの平坦さ 0.36）芯が無く、「シュイン」に聞こえた
    - <b>きれいな倍音を重ねるのも駄目だった。</b>基音 1250Hz ＋整数倍の倍音 6 本で作ったら、
      電子音の「ピー」（高周波音）になった。本物の鳴きは音程の芯があっても細かく暴れている
    - 3 案を聞き比べて、この「共鳴する雑音」がいちばん近いと決まった（他はザラついた
      発振器、素材を均して芯を立てたもの）。帯の鋭さ Q=30 と、中心の揺れ（ゆっくり ±4%・
      細かく ±1.5%）がこの音の性格

    <b>「キキキキキィー！」は 1 本のループに焼き込めない。</b>ループなので、焼き込むと
    「キキキキキィーキキキキキィー」と繰り返す。刻みと伸ばしを別の音源にして、
    `CarSound` が<b>滑り始めだけ刻みを鳴らし、0.6 秒ほどで伸ばしへ移す</b>。

    ループの継ぎ目は作り方で消している:

    - 揺れと入力の雑音は `periodic_noise()`（ループ長で周期的）
    - 共振は `looped()` で 2 周通して 2 周目を取る
    - 刻みの数はループ内の整数に合わせる（1 回ごとの間隔は ±15% ばらつかせる）
    - 伸ばしは `flatten_loop()` で強弱を均す（波打たせない。素材を使っていた頃に
      「ワンワン」と波打った反省）。刻みは強弱そのものが中身なので均さない
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    # 中心周波数のさまよい。ゆっくり（±4% 程度）と細かく（±1.5% 程度）
    wander = 1 + 0.04 * periodic_noise(n, 0.3, 3, rng) / 2.5         + 0.015 * periodic_noise(n, 15, 60, rng) / 2.5
    env = np.ones(n)
    if chatter_hz:
        # 刻みの位相。間隔をばらつかせたうえで、総数をループ内の整数に合わせる
        rate = chatter_hz * (1 + 0.15 * periodic_noise(n, 2, 12, rng) / 2.5)
        rate *= round(rate.sum() / SR) / (rate.sum() / SR)
        frac = (np.cumsum(rate) / SR) % 1.0
        # 「キ」1 回＝鋭く立ち上がって減衰。谷でも少し残す（完全に切ると電子音の「ピピピ」になる）
        pulse = np.minimum(frac / 0.05, 1.0) * np.exp(-frac / 0.28)
        env = 0.15 + 0.85 * pulse
        # 1 回ごとに少しだけ下がる音程。「キ」の子音らしさはここから出る
        wander = wander * (1 + 0.05 * (np.exp(-frac / 0.22) - 0.5))

    low = looped(lambda x, f: resonator(x, f, 30), n,
                 periodic_noise(n, 20, 20000, rng), center * wander)
    high = looped(lambda x, f: resonator(x, f, 30), n,
                  periodic_noise(n, 20, 20000, rng), 2 * center * wander)
    out = low + upper * high
    if third:
        out = out + third * looped(lambda x, f: resonator(x, f, 30), n,
                                   periodic_noise(n, 20, 20000, rng), 3 * center * wander)
    if hiss:
        # ゴムが路面を擦るシャーという成分（4〜10kHz）。鳴きの帯だけだと籠って聞こえる
        out = out + hiss * periodic_noise(n, 4000, 10000, rng)
    out = out * env
    if lowpass:
        # 高いところを落とす。周波数領域で掛けるのでループのまま
        spec = np.fft.rfft(out)
        spec *= 1 / np.sqrt(1 + (np.fft.rfftfreq(n, 1 / SR) / lowpass) ** 4)
        out = np.fft.irfft(spec, n)
    if not chatter_hz:
        out = flatten_loop(out, 0.05)
        if rough:
            # 鳴き続けている間も、不規則に引っかかる（スティックスリップ）。1 回ごとの深さも
            # 間隔もばらつかせる。<b>均した後に掛ける</b>——先に掛けると flatten が消してしまう
            rate = rough_hz * (1 + 0.30 * periodic_noise(n, 1, 8, rng) / 2.5)
            rate *= round(rate.sum() / SR) / (rate.sum() / SR)
            frac = (np.cumsum(rate) / SR) % 1.0
            depth = rough * np.clip(0.6 + 0.4 * periodic_noise(n, 0.5, 4, rng) / 2.5, 0, 1)
            out = out * (1 - depth * (1 - np.exp(-frac / 0.35)))
    out *= target / loudness(out)
    if gain != 1.0:
        # 大きくするぶんは、なだらかに頭を抑えて稼ぐ（割らずに平均を上げる）。
        # 雑音の音なので、抑えたときの歪みはゴムのザラつきとして聞こえる
        out = peak * np.tanh(out * gain / peak)
    ceiling = np.max(np.abs(out))
    if ceiling > peak:
        out *= peak / ceiling                  # 割れないための保険（刻みは山が高いので通る）
    write_ogg(name, out)
    return seconds


def crossfade_loop(data, fade_seconds):
    """末尾を先頭へクロスフェードしてループにする。**切ってから掛ける**こと。"""
    fade = int(SR * fade_seconds)
    out = data.copy()
    ramp = np.linspace(0.0, 1.0, fade)
    out[-fade:] = out[-fade:] * (1 - ramp) + out[:fade] * ramp
    return out


def rms_envelope(data, window):
    """滑る窓の RMS。窓の長さぶんの二乗和を累積和で出すので長さに依らず速い。"""
    w = max(1, int(SR * window))
    pad = w // 2
    padded = np.pad(data ** 2, (pad, w - pad), mode="reflect")
    acc = np.concatenate(([0.0], np.cumsum(padded)))
    return np.sqrt(np.maximum(acc[w:w + len(data)] - acc[:len(data)], 0.0) / w)


def a_weighting(freq):
    """A 特性の重み。人の耳の感度に合わせて、低域と超高域を落として測るための係数。"""
    f2 = np.maximum(freq, 1e-6) ** 2
    num = (12194.0 ** 2) * f2 * f2
    den = ((f2 + 20.6 ** 2) * np.sqrt((f2 + 107.7 ** 2) * (f2 + 737.9 ** 2))
           * (f2 + 12194.0 ** 2))
    return num / den / 0.7943282347            # 1kHz でちょうど 1 になるよう揃える


def loudness(data):
    """A 特性で重みを付けた RMS。<b>耳で感じる大きさの物差し。</b>

    <b>ピークで揃えても、RMS で揃えても、聞いた大きさは揃わない。</b>実測（どちらも
    ピーク 0.8 に正規化したもの）:

    ============= ====== ======= ========
    音            ピーク RMS     A-RMS
    ============= ====== ======= ========
    gravel.ogg    0.82   0.2233  -22.4 dB
    sand.ogg      0.80   0.1632  -16.4 dB
    ============= ====== ======= ========

    <b>RMS では砂のほうが小さいのに、耳では 6dB 大きい。</b>砂は成分が 7.7kHz あたりに
    寄っていて（砂利は 4.0kHz）、そこが耳のいちばん敏感なところだから。素材ごとに
    音色が違う以上、揃えるならここで揃えるしかない。
    """
    n = len(data)
    spec = np.abs(np.fft.rfft(data)) / n
    weight = a_weighting(np.fft.rfftfreq(n, 1 / SR))
    weighted = spec * weight
    # 片側スペクトルなので中身を 2 倍する（DC と Nyquist は 1 本しかないのでそのまま）
    return float(np.sqrt(2 * np.sum(weighted[1:-1] ** 2)
                         + weighted[0] ** 2 + weighted[-1] ** 2))


def flatten(data, window=0.25, floor=0.35):
    """滑る窓の RMS で割って振幅を平らにする。

    <b>窓を短くしすぎないこと。</b>「ゆっくりしたうねりだけを取り除く」ための処理なので、
    窓が石の当たる間隔より短くなると<b>一粒ごとの立ち上がりまで潰して</b>、砂利がただの
    ホワイトノイズになる。実測の膝は 0.25 秒（`import_loop` の表）。

    `floor` は「静かなところを無理に持ち上げない」ための下限で、RMS の中央値に対する割合。
    これが無いと、素材に残った無音がフルゲインまで増幅されて<b>そこだけノイズの塊になる</b>。
    """
    env = rms_envelope(data, window)
    return data / np.maximum(env, np.median(env) * floor)


def import_loop(src, name, window=0.25, trim=0.15, floor=0.35, fade=0.25, peak=0.85):
    """外で作ったループ素材（ElevenLabs など）を、そのまま鳴らせる形へ均して書き出す。

    コード側が音量を 0 から 1 まで動かすので、**素材の音量は最初から最後まで
    一定でなければならない**。素材の中で強弱が動くと、こちらの envelope と
    二重に掛かって「鳴っているのに揺れる」音になる。生成 AI にいくら
    「constant intensity」と書いても必ず多少は波打つので、**最後は測って均す**。

    やること:

    1. **モノラルに落とす**（ステレオだと 3D 定位が掛からない）
    2. 前後を {trim} 秒切る。生成物の頭と尻には必ずフェードが付いている
    3. **滑る窓の RMS で割って振幅を平らにする**
    4. 末尾を先頭へクロスフェードしてループにする

    <b>窓（{window}）を短くしすぎないこと。</b>これは「ゆっくりした音量のうねりだけを
    取り除く」ための処理で、窓が石の当たる間隔より短くなると<b>一粒ごとの立ち上がりまで
    潰して</b>、砂利がただのホワイトノイズになる。0.2〜0.4 秒あたりが、うねりは取れて
    粒は残る範囲。

    {floor} は「静かなところを無理に持ち上げない」ための下限で、全体の RMS の中央値に
    対する割合。これが無いと、素材に残った無音がフルゲインまで増幅されて<b>そこだけ
    ノイズの塊になる</b>。

    合成した「うねる砂利音」（振幅の幅 14.4dB）で実測した効き:

    ====== ============= ==================================
    窓     うねりの残り  粒立ち（5ms 窓の 95%/50%）
    ====== ============= ==================================
    処理前  14.4 dB       2.33
    0.005s  1.7 dB        1.10  ← 粒が潰れてただのノイズ
    0.020s  1.6 dB        1.48
    0.100s  1.7 dB        1.76
    0.250s  1.7 dB        1.84  ← 既定。ここが膝
    0.400s  2.4 dB        1.86  ← 窓が長すぎてうねりが取り切れない
    ====== ============= ==================================
    """
    data, sr = sf.read(src, dtype="float64", always_2d=True)
    mono = data.mean(axis=1)

    if sr != SR:
        # 直線補間で 48kHz へ。素材はノイズ質なので折り返しは聞こえない
        n = int(len(mono) * SR / sr)
        pos = np.arange(n) * (len(mono) - 1) / (n - 1)
        i0 = np.floor(pos).astype(np.int64)
        frac = pos - i0
        mono = mono[i0] * (1 - frac) + mono[np.minimum(i0 + 1, len(mono) - 1)] * frac

    cut = int(SR * trim)
    if len(mono) > 2 * cut + SR:
        mono = mono[cut:len(mono) - cut]

    mono = flatten(mono, window, floor)

    mono = crossfade_loop(mono, fade)
    mono /= np.max(np.abs(mono)) / peak
    write_ogg(name, mono)
    return len(mono) / SR


#: 未舗装の路面音を揃える大きさ（A 特性の RMS）。ロードノイズ（-22.1dB）と同じあたり。
#: <b>これらは走っている間ずっと鳴る</b>ので、一瞬だけ鳴るスキール音（-14.1dB）より
#: ずっと下でよい。
LOOSE_LOUDNESS = 0.0757


def expand_loop(src, name, laps=7, trim=0.12, window=0.25, depth=0.18,
                target=LOOSE_LOUDNESS, peak=0.90):
    """短い素材を、繰り返しの見えない長さのループへ伸ばす（砂利・砂の路面音）。

    素材（ElevenLabs 生成）は <b>1.50 秒</b>しかない。そのままループにすると
    <b>0.67Hz の周期</b>ができ、砂利区間を走っている間ずっと「ウォンウォン」と
    同じ 1.5 秒が戻ってくる。7 倍へ伸ばして中でゆっくり音程を揺らし、
    同じ場所が二度と来ないようにする。

    <b>振幅は揺らさない。</b>スキール音を素材から作っていた頃は音量の LFO も掛けて
    繰り返しを隠していたが、それが「ワンワン」と波打つ原因だった。音量はコード側が動かすので、素材の中で
    強弱が動くと二重に掛かって「鳴っているのに揺れる」音になる。周期を崩すのは
    音程の揺らぎだけに任せ、最後に `flatten()` で振幅を平らに均す。

    長さは芯のちょうど {laps} 倍。読み進めた総量が芯の長さの整数倍に収まるので、
    <b>クロスフェードで誤魔化さずに継ぎ目が消える</b>。

    揺らぎの深さ {depth} と長さ {laps} の効き（芯の長さぶんずらしたときの似かた。
    1.00 が「同じ音がそのまま戻る」、0 に近いほど別物）:

    ======= ===== ======= =======
    深さ    laps  砂利    砂
    ======= ===== ======= =======
    0.00    7     0.676   0.815
    0.10    7     0.222   0.272
    0.18    7     0.126   0.111   ← 既定
    0.28    7     0.044   0.090
    0.18    11    0.143   0.219
    ======= ===== ======= =======

    <b>長くしても良くならない。</b>揺らぎはファイル全体でちょうど 1・2・3 周する
    ように掛けてあるので、{laps} を増やすと<b>1 周ぶんの揺れ幅が薄まって</b>かえって
    似てくる（11 倍のほうが悪い）。伸ばしたいなら深さも一緒に上げること。

    深さ 0.28 まで上げると数字はさらに下がるが、<b>関係ないずらしかたでの似かたまで
    上がってくる</b>（-0.066 → +0.010）——全体がのっぺりして、どこを切っても同じ音に
    近づいている合図なので、そこまでは上げない。
    """
    data, sr = sf.read(src, dtype="float64", always_2d=True)
    assert sr == SR, sr
    mono = data.mean(axis=1)

    # 生成物の頭には必ずフェードが付いている（実測でこの素材は頭 0.1 秒が中央値の 65%）
    cut = int(SR * trim)
    core = flatten(mono[cut:len(mono) - cut], window)
    core = crossfade_loop(core, 0.05)

    n = len(core) * laps
    t = np.arange(n) / SR
    seconds = n / SR

    def lfo(cycles, weights, phases):
        """ループ長のちょうど整数分の 1 の周期で揺らす。揺らぎ自体が継ぎ目を作らない。"""
        return sum(w * np.sin(2 * np.pi * c * t / seconds + p)
                   for c, w, p in zip(cycles, weights, phases))

    pitch = 1.0 + depth * lfo([1, 2, 3], [0.55, 0.30, 0.15], [0.0, 2.1, 4.7])
    # 読み進めた総量を芯の長さの整数倍へ合わせる。ここが合えば末尾と先頭が繋がる
    pitch *= n / pitch.sum()

    out = flatten(read_loop(core, pitch), window)
    # ピークではなく耳で感じる大きさで揃える。ピークで揃えると、
    # 明るい素材（砂）が暗い素材（砂利）より 6dB 大きく聞こえる（loudness() の表）
    out *= target / loudness(out)
    ceiling = np.max(np.abs(out))
    if ceiling > peak:
        out *= peak / ceiling                  # 割れないための保険。ふつうは通らない
    return write_ogg(name, out)


def tone(name, freq, seconds, partials=(1.0, 0.35, 0.12), decay=None, peak=0.85):
    """減衰する短音。**立ち上がりと終わりを必ず落とすこと**——矩形に切るとプチッと鳴る。

    倍音を少しだけ足してあるのは、正弦波 1 本だとエンジン音に埋もれて聞こえないため。
    """
    n = int(SR * seconds)
    t = np.arange(n) / SR
    wave = sum(amp * np.sin(2 * np.pi * freq * (i + 1) * t)
               for i, amp in enumerate(partials))
    # 立ち上がり 4ms。ここを 0 にするとクリックノイズが乗る
    attack = np.clip(t / 0.004, 0, 1)
    env = attack * np.exp(-t / (decay if decay else seconds / 2.5))
    # 末尾も 0 へ落とす。減衰の途中で切ると、そこがまたクリックになる
    tail = int(SR * 0.01)
    env[-tail:] *= np.linspace(1, 0, tail)
    out = wave * env
    out /= np.max(np.abs(out)) / peak
    write_ogg(name, out)
    return seconds


def fanfare(name="race_finish.ogg", freqs=(587.33, 740.00, 880.00),
            gap=0.16, seconds=1.25, peak=0.85):
    """上がっていく 3 音。ゴールの合図。

    <b>区間の通過音と同じ音にしてはいけない</b>——「もう 1 周あるのか終わったのか」が
    耳で区別できなくなる。上がる音形は終わりの合図として読み取りやすい。
    """
    n = int(SR * seconds)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for i, freq in enumerate(freqs):
        start = int(SR * gap * i)
        m = n - start
        tt = np.arange(m) / SR
        # 最後の音だけ長く残す。途中の音は次の音に譲る
        decay = 0.45 if i == len(freqs) - 1 else 0.13
        wave = np.sin(2 * np.pi * freq * tt) + 0.30 * np.sin(2 * np.pi * freq * 2 * tt)
        env = np.clip(tt / 0.004, 0, 1) * np.exp(-tt / decay)
        out[start:] += wave * env
    tail = int(SR * 0.02)
    out[-tail:] *= np.linspace(1, 0, tail)
    out /= np.max(np.abs(out)) / peak
    write_ogg(name, out)
    return seconds


#: ブローオフの耳で感じる大きさ（loudness()）。衝突音（0.086）と同じくらい——はっきり聞こえる一撃
BLOWOFF_LOUDNESS = 0.084


def import_oneshot(src, name, target=BLOWOFF_LOUDNESS, onset_db=-20.0, pre=0.005, fade_in=0.003,
                   end_db=-45.0, fade_share=0.35, peak=0.90):
    """外で作った<b>1 回だけ鳴る音</b>を取り込む。ループ音は `import_loop()`。

    生成 AI の素材は、そのままだと使いにくいことが多い（`sample/blowoff.mp3` で実測）:

    - <b>頭に無音やかすかな雑音が付いている。</b>0.48 秒ぶん -32〜-57dB の前置きがあり、
      そのまま鳴らすとアクセルを抜いてから半拍遅れて聞こえる。<b>最初に {onset_db}dB
      （いちばん大きいところ基準）を越えたところ</b>の {pre} 秒前から使う
    - <b>尻が切れている。</b>ファイルの終わりでもまだ -30dB あり、そのまま鳴らすと
      最後にプツッと切れる。<b>後ろの {fade_share} ぶんを 0 まで落とす</b>（cos の形で。
      直線だと落とし始めが折れて聞こえる）。{end_db}dB より小さい末尾は先に捨てる
    - ステレオでも左右がほぼ同じ。<b>Minecraft はステレオに 3D 定位を掛けない</b>ので
      モノラルに落とす
    - 頭は {fade_in} 秒だけ立ち上げる（立ち上がりの鋭さは残しつつ、プチッを消す）

    大きさは A 特性の RMS（`loudness()`）で揃える。ピークで揃えると音色で聞こえ方が変わる。
    """
    data, sr = sf.read(src, always_2d=True)
    mono = data.mean(axis=1)
    if sr != SR:
        # 線形補間で揃える（ワンショットの効果音なので十分）
        t = np.arange(int(len(mono) * SR / sr)) / SR
        mono = np.interp(t, np.arange(len(mono)) / sr, mono)

    win = int(SR * 0.01)
    frames = len(mono) // win
    env = np.array([np.sqrt(np.mean(mono[i * win:(i + 1) * win] ** 2)) for i in range(frames)])
    env_db = 20 * np.log10(env / (env.max() + 1e-12) + 1e-9)
    onset = int(np.argmax(env_db > onset_db)) * win
    start = max(0, onset - int(SR * pre))
    loud = np.where(env_db > end_db)[0]
    end = min(len(mono), (int(loud[-1]) + 1) * win)
    out = mono[start:end].copy()

    n_in = max(1, int(SR * fade_in))
    out[:n_in] *= np.linspace(0.0, 1.0, n_in)
    n_out = int(len(out) * fade_share)
    out[-n_out:] *= 0.5 * (1 + np.cos(np.linspace(0.0, np.pi, n_out)))

    out *= target / loudness(out)
    ceiling = np.max(np.abs(out))
    if ceiling > peak:
        out *= peak / ceiling
    write_ogg(name, out)
    return start / SR, end / SR, len(out) / SR


#: ターボの過給音の耳で感じる大きさ。走っている間ずっと鳴る音なので、スキール音より控えめに
TURBO_LOUDNESS = 0.11


def turbo(name="turbo.ogg", seconds=2.0, center=2900.0, seed=41):
    """ターボの過給音（ヒュイーン）のループ。

    <b>コンプレッサーの翼が空気を切る笛の音</b>で、音程の芯がはっきりある。スキール音
    （`squeal()`）と同じ「共鳴する雑音」で作るが、帯をずっと鋭くし（Q=90）、さまよいも
    小さくする（±0.6%）。鳴きは暴れるが、回っている翼の音はほとんど揺れない。

    - 基音 {center}Hz と、その 2 倍（翼の枚数ぶんの倍音）を少し
    - 吸気のシャーという息（3〜10kHz の雑音）をごく薄く。無いと電子音の「ピー」になる
    - 音程と音量は `CarSound` がブーストで動かす（ピッチ 0.55〜1.7 倍）。素材は平らにしておく
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    wander = 1 + 0.006 * periodic_noise(n, 0.5, 4, rng) / 2.5
    whistle = looped(lambda x, f: resonator(x, f, 90), n,
                     periodic_noise(n, 20, 20000, rng), center * wander)
    second = looped(lambda x, f: resonator(x, f, 90), n,
                    periodic_noise(n, 20, 20000, rng), 2 * center * wander)
    breath = periodic_noise(n, 3000, 10000, rng)
    out = whistle + 0.30 * second + 0.18 * breath
    out = flatten_loop(out, 0.05)
    out *= TURBO_LOUDNESS / loudness(out)
    ceiling = np.max(np.abs(out))
    if ceiling > 0.85:
        out *= 0.85 / ceiling
    write_ogg(name, out)
    return seconds


def blowoff(name="blowoff.ogg", seconds=0.9, seed=43, peak=0.85):
    """ブローオフバルブ（プシュッ）。アクセルを抜いた瞬間に 1 回。

    溜まった過給圧が一気に抜ける<b>空気の音</b>なので、音程の芯は無い（雑音だけ）。
    抜け始めがいちばん明るく、圧が下がるにつれて暗く・小さくなる:

    - 立ち上がり 6ms。遅いと「プシュ」ではなく「フゥー」になる
    - 明るい帯（4〜12kHz）は 0.10 秒で落ち、中の帯（1.2〜5kHz）は 0.30 秒かけて落ちる。
      明るいほうが先に消えるので、抜けていくにつれて音が暗くなる
    - 抜け始めだけ、弁が震える細かい揺れ（約 90Hz）をわずかに乗せる
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    t = np.arange(n) / SR
    attack = np.minimum(t / 0.006, 1.0)
    bright = periodic_noise(n, 4000, 12000, rng) * np.exp(-t / 0.10)
    body = periodic_noise(n, 1200, 5000, rng) * np.exp(-t / 0.30)
    flutter = 1 + 0.25 * np.sin(2 * np.pi * 90 * t) * np.exp(-t / 0.08)
    out = (0.8 * bright + body) * attack * flutter
    # 終わりは必ず 0 へ（切れ目でプチッと鳴らさない）
    tail = int(SR * 0.08)
    out[-tail:] *= np.linspace(1.0, 0.0, tail)
    out *= peak / np.max(np.abs(out))
    write_ogg(name, out)
    return seconds


#: クラクションの耳で感じる大きさ。<b>車の音の中でいちばん大きい</b>（スキール音が 0.2 前後）。
#: 人に気づかせるための音なので、排気音やスキールに埋もれてはいけない
HORN_LOUDNESS = 0.22


def horn(name="horn.ogg", seconds=0.55, low=410.0, high=510.0, seed=47, peak=0.92):
    """クラクション（プッ）。鳴らした瞬間に 1 回。

    乗用車のホーンは<b>高低 2 つの渦巻きホーンを同時に鳴らす</b>（日本車は低 400Hz・高 500Hz 前後。
    長 3 度ほど離してあり、1 つだけだと原付のような「ビー」になる）。電磁石で叩かれる振動板の音なので
    正弦波からは遠く、倍音がびっしり並ぶ:

    - 基音の整数倍を 12kHz まで並べ、<b>2〜3.5kHz を持ち上げる</b>（渦巻きの管の響き。耳のいちばん敏感な帯で、
      ホーンが遠くまで通るのはここが強いから）。6kHz より上は落とす
    - 振動板が接点に当たる歪みを tanh で作る。ホーンごとに掛けてから足す（別々の 2 つが鳴っているので）
    - 鳴り始めの 10ms ほどは音程が 3% 低い（振動板が動き出すまで）。無いと電子ブザーの「ピ」になる
    - 音程をごくわずかに揺らす（±0.2%・6Hz 前後。2 つで違う速さ）。揃いすぎるとオルガンになる
    - 立ち上がり 8ms、終わりは 70ms かけて 0 へ（ボタンを離すと振動板はすぐ止まる）
    """
    rng = np.random.default_rng(seed)
    n = int(SR * seconds)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for base, amp, wobble in ((low, 1.0, 5.3), (high, 0.9, 6.7)):
        freq = base * (1 - 0.03 * np.exp(-t / 0.012))
        freq *= 1 + 0.002 * np.sin(2 * np.pi * wobble * t + rng.uniform(0, 2 * np.pi))
        phase = 2 * np.pi * np.cumsum(freq) / SR
        voice = np.zeros(n)
        for k in range(1, int(12000 / base) + 1):
            f = k * base
            # 管の響き（2.8kHz を中心に 0.7 オクターブ）と、上の落ち方
            formant = 1 + 3.0 * np.exp(-(np.log2(f / 2800.0) ** 2) / (2 * 0.7 ** 2))
            gain = k ** -0.7 * formant / (1 + (f / 6000.0) ** 2)
            voice += gain * np.sin(k * phase + rng.uniform(0, 2 * np.pi))
        voice = np.tanh(1.8 * voice / np.max(np.abs(voice)))
        out += amp * voice
    attack = np.minimum(t / 0.008, 1.0)
    tail = int(SR * 0.07)
    release = np.ones(n)
    release[-tail:] = 0.5 * (1 + np.cos(np.linspace(0.0, np.pi, tail)))
    out *= attack * release
    out *= HORN_LOUDNESS / loudness(out)
    ceiling = np.max(np.abs(out))
    if ceiling > peak:
        out *= peak / ceiling
    write_ogg(name, out)
    return seconds


if __name__ == "__main__":
    # 外で作った素材を取り込むとき:
    #   python tools/make_sounds.py import sample/gravel_scrub.mp3 gravel_scrub.ogg
    # ターボの音だけ作る（素材の要る他の音を作り直さない）:
    #   python tools/make_sounds.py turbo
    # ロードノイズと風切り音だけ作る:
    #   python tools/make_sounds.py road
    if len(sys.argv) > 1 and sys.argv[1] == "turbo":
        print("turbo.ogg        %.2fs" % turbo())
        # ブローオフは素材から（生成 AI で作ったもの）。合成版は blowoff() に残してある
        print("blowoff.ogg      from %.2fs to %.2fs (%.2fs)" % import_oneshot(SAMPLE + "blowoff.mp3", "blowoff.ogg"))
        sys.exit(0)
    # クラクションだけ作る:
    #   python tools/make_sounds.py horn
    if len(sys.argv) > 1 and sys.argv[1] == "horn":
        print("horn.ogg         %.2fs" % horn())
        sys.exit(0)
    if len(sys.argv) > 1 and sys.argv[1] == "road":
        print("roadnoise.ogg    %.2fs" % roadnoise())
        print("wind.ogg         %.2fs" % wind())
        sys.exit(0)
    if len(sys.argv) > 1 and sys.argv[1] == "import":
        src, name = sys.argv[2], sys.argv[3]
        print("%-16s %.2fs" % (name, import_loop(src, name)))
        sys.exit(0)

    print("crash.ogg        %.2fs" % crash())
    print("horn.ogg         %.2fs" % horn())
    print("roadnoise.ogg    %.2fs" % roadnoise())
    print("wind.ogg         %.2fs" % wind())
    print("exhaust_high.ogg %.2fs" % exhaust_high())
    print("slip.ogg         %.2fs" % squeal("slip.ogg"))
    print("slip_chatter.ogg %.2fs" % squeal("slip_chatter.ogg", chatter_hz=14.0, seed=11))
    # スタート信号。点灯は低く短く、号砲はその 1 オクターブ上を長く。
    # <b>同じ高さにしてはいけない</b>——「あと 1 つ」と「消えた」が耳で区別できなくなる
    print("race_light.ogg   %.2fs" % tone("race_light.ogg", 440.0, 0.22, decay=0.09))
    print("race_start.ogg   %.2fs" % tone("race_start.ogg", 880.0, 0.75, decay=0.30))
    # 通過音は運転の邪魔をしない長さに。ピッチはコード側でベストとの差に応じて振る
    print("race_split.ogg   %.2fs" % tone("race_split.ogg", 1320.0, 0.10,
                                          partials=(1.0, 0.20), decay=0.035, peak=0.7))
    print("race_finish.ogg  %.2fs" % fanfare())
    # 未舗装の路面音。スキール音の代わりに鳴る。素材が 1.5 秒しかないので伸ばす
    print("gravel.ogg       %.2fs" % expand_loop(SAMPLE + "gravel.mp3", "gravel.ogg"))
    print("sand.ogg         %.2fs" % expand_loop(SAMPLE + "sand.mp3", "sand.ogg"))
