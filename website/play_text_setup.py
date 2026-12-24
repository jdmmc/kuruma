"""プレイヤーガイドの 3 章（セッティング）の文。play_text.py が取り込む。

書いてある挙動と数値は、コードと docs/ で確かめたもの（2026-11-18）。項目の名前は lang（ja_jp・en_us）のとおり、
初期の値は本体の車（スポーツクーペ）のもの。書き方の決まりは play_text.py の冒頭。
"""


def _rows(items):
    """(英語名, 日本語名, 初期, 英語の効き方, 日本語の効き方) の並びを、表の行にする。"""
    return [((en, ja), (default, default), (how_en, how_ja)) for en, ja, default, how_en, how_ja in items]


_HEAD = [("Setting", "項目"), ("Default", "初期"), ("What it does", "動かすとどうなるか")]

SETUP = [
    {
        "id": "screen",
        "title": ("The Setup screen", "画面の見方"),
        "what": ("Press [[G]] in the car to change how it drives. Changes apply at once, and you can keep driving.",
                 "車に乗って [[G]] を押すと、走りを変える画面が開きます。変えるとすぐ効き、開いたまま運転できます。"),
        "open": [("key", "G")],
        "cond": ("While in the car", "車に乗っているとき"),
        "shot": ("play-mt", ("The Setup screen: tabs at the bottom, one row per setting", "セッティングの画面。下にタブ、1 行に 1 項目")),
        "tables": [{
            "title": ("WHAT IS ON THE SCREEN", "画面にあるもの"),
            "head": [("Part", "場所"), ("What it is", "中身")],
            "rows": [
                (("Tabs at the bottom", "下のタブ"), ("Eleven groups of settings. The chosen tab is yellow.", "項目の 11 の区切り。選んでいるタブは黄色")),
                (("Each row", "1 行"), ("The name, a slider with the value, and an R button", "項目の名前、値の入ったスライダー、R のボタン")),
                (("Text next to the value", "値の横の補足"), ("What the value works out to, such as horsepower or top speed", "その値から決まる数字（馬力・最高速など）")),
                (("Top right", "右上"), ("Presets, Parts and Reset All", "「プリセット」「パーツ」「すべて既定値に戻す」")),
            ],
        }, {
            "title": ("MOUSE", "マウスの操作"),
            "head": [("Action", "操作"), ("What it does", "すること")],
            "rows": [
                (("Hover a setting's name", "項目の名前にカーソルを乗せる"), ("Shows an explanation of that setting", "その項目の解説が出る")),
                (("Scroll over the rows", "行の上でホイール"), ("Scrolls the list", "一覧を送る")),
                (("Scroll over the tabs", "タブの上でホイール"), ("Scrolls the tabs", "タブを送る")),
                (("Scroll elsewhere", "それ以外でホイール"), ("Zooms the camera", "カメラを寄せる・引く")),
                (("Drag empty space", "何も無い所をドラッグ"), ("Turns the camera around the car", "車のまわりを回る")),
            ],
        }],
        "facts": [
            (("Yellow means changed", "黄色は変えた項目"), ("A setting you have changed shows its name in yellow.", "初期から変えた項目は、名前が黄色になります。")),
            (("R goes back to this car", "R はその車の値へ戻す"), ("R returns one setting to the value this car model comes with.", "R は、その項目を、乗っている車種の元の値へ戻します。")),
            (("Reset All resets parts too", "「すべて戻す」はパーツも戻す"), ("Reset All also refits the stock parts and clears wheel camber, offset and width.", "「すべて既定値に戻す」は、パーツも純正に戻し、ホイールのキャンバー・オフセット・太さも消します。")),
            (("Saved with the car", "車ごとに覚える"), ("Each car keeps its own setup, and keeps it when you pick the car up with Shift + hit.", "セッティングは車 1 台ごとです。Shift ＋ 殴るで回収しても残ります。")),
            (("Passengers can look", "助手席は見るだけ"), ("A passenger sees the driver's setup but cannot change it.", "助手席では、運転している人のセッティングを見られますが、変えられません。")),
        ],
        "related": [("#presets", ("Presets", "プリセット")), ("play-parts.html#screen", ("The Parts screen", "パーツの画面"))],
    },
    {
        "id": "hints",
        "title": ("Reading the hints", "補足の読み方"),
        "what": ("The text next to a value tells you what that value does to the car. Use it to see whether a change mattered.",
                 "値の横の補足は、その値が車に何をもたらすかを示します。変えた効果があったかを、ここで確かめられます。"),
        "tables": [{
            "title": ("EXAMPLES", "補足の例"),
            "head": [("Row", "行"), ("Hint", "補足に出るもの"), ("How to use it", "使い方")],
            "rows": [
                (("Peak torque", "最大トルク"), ("Horsepower", "馬力"), ("The power the engine actually makes", "エンジンが実際に出す出力")),
                (("1st gear ratio", "1速のギア比"), ("“Grip-limited” or “engine-limited”", "「グリップ律速」か「エンジン律速」"), ("Grip-limited: more torque will not make it faster off the line. Engine-limited: more grip will not.", "グリップ律速なら、トルクを上げても出だしは速くならない。エンジン律速なら、グリップを上げても変わらない")),
                (("Top gear ratio", "最高段のギア比"), ("Speed at the redline", "レブまで回したときの速度"), ("The highest speed the gearing allows", "ギアが許す最高速")),
                (("Redline, Forward gears", "レブリミット、前進の段数"), ("Shift points", "変速する回転数"), ("Where an automatic shifts up and down", "AT が上げる・下げる回転数")),
                (("Tyre radius", "タイヤ半径"), ("Ride height, final drive, step it can climb", "車高、終減速、登れる段差"), ("How high the car sits and what it can climb", "車の高さと、越えられる段差")),
                (("Grip", "グリップ"), ("Braking and handbrake strength", "ブレーキとサイドの効き"), ("Both follow from grip", "どちらもグリップから決まる")),
                (("Drag area", "空気抵抗"), ("Deceleration at 100 km/h", "100km/h での減速"), ("How hard the air holds the car back", "空気が車を押し戻す強さ")),
                (("Downforce", "ダウンフォース"), ("Kilograms at 200 km/h", "200km/h での kg"), ("Includes the parts you have fitted", "付けている部品のぶんも含む")),
            ],
        }],
        "facts": [
            (("Parts are included", "部品のぶんも入る"), ("Hints count the turbo, tyres and aero parts fitted to the car.", "補足の数字には、付けているターボ・タイヤ・空力部品の効果も入っています。")),
            (("Units follow your choice", "単位は設定に従う"), ("Speeds show in km/h or mph, as set in the [[H]] menu.", "速度は、[[H]] のメニューで選んだ km/h か mph で出ます。")),
        ],
    },
    {
        "id": "suspension",
        "title": ("Suspension and dampers", "サスペンションとダンパー"),
        "what": ("How soft the car rides, how much it leans, and how it copes with bumps.",
                 "乗り心地の硬さ、車の傾き方、段差のいなし方を決めます。"),
        "open": [("key", "G"), ("where", ("Susp and Damp", "「サス」「ダンパー」"))],
        "tables": [{
            "title": ("SUSPENSION", "「サス」"),
            "head": _HEAD,
            "rows": _rows([
                ("Travel", "ストローク", "30 cm", "Longer is softer and soaks up bumps and landings. Shorter is stiffer and sharper.", "長いほど柔らかく、段差や着地を吸収する。短いほど硬くキビキビ"),
                ("Spring sag", "沈み込み率（バネの硬さ）", "39%", "Higher is softer and follows dips in the road. Lower is stiffer and rides higher.", "大きいほど柔らかく、路面の凹みを追う。小さいほど硬く、車高が上がる"),
                ("Body clearance", "ボディの地上高", "25 cm", "Higher scrapes less. From 80 cm the car climbs a one-block step. The look does not change.", "上げると腹を擦りにくい。80cm 以上で 1 ブロックの段も登れる。見た目は変わらない"),
                ("Front anti-roll bar", "フロント スタビライザー", "2500", "Stronger leans less and pushes wide (understeer)", "強いほど傾きが減り、曲がりにくくなる（アンダー）"),
                ("Rear anti-roll bar", "リア スタビライザー", "1500", "Stronger makes the rear slide first (oversteer)", "強いほど後輪が先に滑る（オーバー）"),
                ("Front axle", "前のサス形式", "Independent", "A solid axle keeps the wheels down on rocks but leans more in corners", "リジッドは岩場で輪が浮きにくいが、コーナーで大きく傾く"),
                ("Rear axle", "後ろのサス形式", "Independent", "A solid axle keeps the opposite wheel down. Rear only gives a little understeer.", "リジッドは対角の輪が浮きにくい。後ろだけだと少しアンダー"),
                ("Front roll centre", "フロント ロールセンター", "40%", "Higher leans less, towards understeer", "高いほど傾きが減り、アンダー寄り"),
                ("Rear roll centre", "リア ロールセンター", "40%", "Higher leans less, towards oversteer", "高いほど傾きが減り、オーバー寄り"),
            ]),
        }, {
            "title": ("DAMPERS", "「ダンパー」"),
            "head": _HEAD,
            "rows": _rows([
                ("Front bump damping", "フロント 縮み側減衰", "0.45", "Stronger slows the dive under braking, and feels harsher over bumps", "強いほどブレーキでの沈みがゆっくりになり、突き上げは硬い"),
                ("Front rebound damping", "フロント 伸び側減衰", "0.45", "Stronger settles the bounce sooner. Too strong and the tyre is slow to come back down.", "強いほど揺り返しがすぐ収まる。強すぎるとタイヤが戻るのが遅れる"),
                ("Rear bump damping", "リア 縮み側減衰", "0.45", "Stronger slows the squat under power, and feels harsher over bumps", "強いほど加速での沈みがゆっくりになり、突き上げは硬い"),
                ("Rear rebound damping", "リア 伸び側減衰", "0.45", "Stronger settles the bounce sooner. Too strong and the rear tyres are slow to come back.", "強いほど揺り返しが収まる。強すぎると後輪の戻りが遅れる"),
            ]),
        }],
        "facts": [
            (("Springs set themselves", "バネは自動で決まる"), ("There is no spring rate to set. It follows from travel, sag and the car's mass.", "バネの硬さを直接決める項目はありません。ストローク・沈み込み率・車重から決まります。")),
        ],
    },
    {
        "id": "geometry",
        "title": ("Steering geometry", "ステアリング ジオメトリ"),
        "what": ("Fine adjustments to how the wheels point and lean. Leave them alone until the rest of the car feels right.",
                 "タイヤの向きと傾きの細かい調整です。ほかの項目で車がまとまってから触ります。"),
        "open": [("key", "G"), ("where", ("Geometry", "「ジオメトリ」"))],
        "tables": [{
            "title": ("GEOMETRY", "「ジオメトリ」"),
            "head": _HEAD,
            "rows": _rows([
                ("Ackermann", "アッカーマン率", "50%", "Higher turns tighter at low speed", "大きいほど低速の小回りが利く"),
                ("Front toe", "フロント トー", "0°", "Toe-in steadies the car in a straight line. Toe-out sharpens the turn-in.", "インは直進が落ち着く。アウトは切り始めが鋭い"),
                ("Rear toe", "リア トー", "0°", "Toe-in keeps the rear from stepping out at the limit", "トーインで、限界でお尻が出にくい"),
                ("Front roll steer", "フロント ロールステア", "0.05", "Plus leans towards understeer, minus towards oversteer", "プラスでアンダー寄り、マイナスでオーバー寄り"),
                ("Rear roll steer", "リア ロールステア", "0.08", "Plus is stable, minus is nervous", "プラスで安定、マイナスで不安定"),
                ("Front compliance steer", "フロント コンプライアンスステア", "0.50", "Plus gives gentle understeer at the limit", "プラスで、限界で穏やかなアンダー"),
                ("Rear compliance steer", "リア コンプライアンスステア", "0.20", "Plus settles the car in fast corners", "プラスで、高速コーナーで落ち着く"),
                ("Caster", "キャスター", "6°", "More leans the front tyres into the turn as you steer, for grip in tight corners. Also sets how strongly a wheel centres (FFB).", "大きいほど、切ったときに前輪が曲がる側へ傾き、小さく回るコーナーで食う。ハンコンの戻る力（FFB）もこれで決まる"),
                ("Front camber", "フロント キャンバー", "−1°", "−1 to −2° grips best. More lean costs grip. Down to −30° for a stance look.", "−1〜−2° がいちばん食う。寝かせるほど落ちる。鬼キャンの −30° まで"),
                ("Rear camber", "リア キャンバー", "−1°", "More negative grips the rear harder and leans towards understeer", "マイナスにするほど後ろが食い、アンダー寄り"),
            ]),
        }],
        "facts": [
            (("The wheels lean as set", "タイヤは設定どおりに傾く"), ("Camber and caster also change how the wheels look: they lean by the set camber, with the body roll and, at the front, as you steer.", "キャンバーとキャスターは見た目にも出ます。タイヤは設定したキャンバーで傾き、ロールに合わせて、前輪は切るほどさらに傾きます。")),
            (("Stance costs grip", "鬼キャンは遅い"), ("At −10° the car corners at about 0.73 G instead of 0.93 G. Past −20° it is about 0.49 G and braking is longer. It still drives straight.", "−10° で曲がる力は 0.93G から 0.73G ほど、−20° より先は 0.49G ほどに落ち、ブレーキも伸びます。まっすぐは走れます。")),
        ],
    },
    {
        "id": "tire-body",
        "title": ("Tyres and chassis", "タイヤと車体"),
        "what": ("Grip, how the tyres let go, and the weight and size of the car.",
                 "グリップ、タイヤの滑り方、車の重さと寸法を決めます。"),
        "open": [("key", "G"), ("where", ("Tire and Body", "「タイヤ」「車体」"))],
        "tables": [{
            "title": ("TYRES", "「タイヤ」"),
            "head": _HEAD,
            "rows": _rows([
                ("Grip", "グリップ", "1.00", "Higher corners faster and stops shorter. The brakes and handbrake follow it.", "上げるほど速く曲がれてよく止まる。ブレーキとサイドの効きもここから決まる"),
                ("Grip loss when sliding", "滑ったときのグリップ低下", "0%", "At 0 the grip stays when sliding. Higher makes a slide harder to catch.", "0 なら滑ってもグリップが残る。大きいほど、一度滑ると戻しにくい"),
                ("Tyre load sensitivity", "タイヤの荷重感度", "15%", "Higher makes weight transfer and the anti-roll bars matter more", "大きいほど、荷重移動とスタビの配分が曲がり方に効く"),
                ("Lateral slip stiffness", "横すべり剛性", "12.0", "Higher responds sharply, lower is lazier. The grip limit does not change.", "高いほど反応が鋭く、低いほどおっとり。グリップの上限は変わらない"),
                ("Longitudinal slip stiffness", "縦すべり剛性", "18.0", "Lower spins and locks the wheels more easily", "低いほど、ホイールスピンやロックが起きやすい"),
                ("Tyre radius", "タイヤ半径", "40 cm", "Bigger lifts the car and climbs higher steps. Gearing follows, so speed does not change.", "大きくすると車高が上がり、高い段差を越えられる。ギア比は自動で合うので、加速と最高速は変わらない"),
            ]),
        }, {
            "title": ("CHASSIS", "「車体」"),
            "head": _HEAD,
            "rows": _rows([
                ("Mass", "車重", "1200 kg", "Heavier is slower to speed up, stop and turn", "重いほど、加速もブレーキも鈍く、向きを変えにくい"),
                ("Weight distribution", "前後の荷重配分", "56% front", "Front-heavy is stable and understeers. Rear-heavy pushes hard out of corners and swings its tail.", "前が重いと安定してアンダー寄り。後ろが重いと加速でよく蹴り、お尻が振られやすい"),
                ("Wheelbase", "ホイールベース", "3.15 m", "Longer is steadier at speed, shorter turns tighter", "長いほど高速で安定し、短いほど小回りが利く"),
                ("Front track width", "フロント トレッド", "1.90 m", "Wider leans less and is harder to roll over", "広いほど傾きにくく、横転しにくい"),
                ("Rear track width", "リア トレッド", "1.90 m", "The same, for the rear", "同じ（後ろ）"),
            ]),
        }],
        "facts": [
            (("Only the wheels move", "動くのはタイヤだけ"), ("Wheelbase, track and tyre radius move and resize the wheels. The body stays as it is, so big changes leave the wheels outside the arches.", "ホイールベース・トレッド・タイヤ半径で動くのは、タイヤの位置と大きさだけです。車体は変わらないので、大きく変えるとタイヤがフェンダーからはみ出します。")),
            (("Front and rear track are linked", "前後のトレッドは連動"), ("The lock between the two rows keeps them moving together. Open it to set them apart.", "2 行の間の鍵が閉じている間は、一緒に動きます。鍵を開けると別々に決められます。")),
            (("Tyre parts are separate", "タイヤの部品は別"), ("Which tyres are fitted is chosen on the Parts screen.", "どのタイヤを履くかは、パーツの画面で選びます。")),
        ],
        "related": [("play-parts.html#tires", ("Tyres", "タイヤ"))],
    },
    {
        "id": "engine",
        "title": ("Engine and gearbox", "エンジンと変速機"),
        "what": ("How much power the engine makes and where, and how the gears use it.",
                 "エンジンがどの回転でどれだけ力を出すかと、ギアの組み方を決めます。"),
        "open": [("key", "G"), ("where", ("Engine and Gears", "「エンジン」「変速」"))],
        "tables": [{
            "title": ("ENGINE", "「エンジン」"),
            "head": _HEAD,
            "rows": _rows([
                ("Peak torque", "最大トルク", "350 N·m", "More accelerates harder", "大きいほど加速が鋭い"),
                ("Peak torque rpm", "最大トルク回転数", "4200", "Lower pulls from low revs. Higher needs revs to make power.", "低いほど低回転から力強く、高いほど回すと力が出る"),
                ("Peak power rpm", "最高出力回転数", "6676", "Further above the peak torque rpm, the engine holds its power to higher revs", "最大トルク回転数から離すほど、高回転まで力が落ちにくい"),
                ("Idle rpm", "アイドル回転数", "800", "Higher pulls away a little harder", "上げると出だしが少し力強い"),
                ("Redline", "レブリミット", "7000", "Higher stretches each gear further. Automatic shift points follow it.", "上げるほど、各ギアで出せる速度が伸びる。AT の変速点もここから決まる"),
                ("Engine braking", "エンジンブレーキ", "90 N·m", "More slows the car harder off the throttle", "大きいほど、アクセルを戻したときの減速が強い"),
                ("Engine inertia", "エンジンの慣性", "0.25", "Lighter revs up and down quickly. Heavier is lazier.", "軽いほど吹け上がりも回転落ちも速く、重いほどゆったり"),
            ]),
        }, {
            "title": ("GEARBOX", "「変速」"),
            "head": _HEAD,
            "rows": _rows([
                ("Forward gears", "前進の段数", "5", "More gears keep the revs closer between shifts", "多いほど、変速のたびの回転落ちが小さい"),
                ("1st gear ratio", "1速のギア比", "4.20", "Higher pulls away harder and tops out sooner in first", "大きいほど出だしが力強く、1 速で出せる速度は下がる"),
                ("Top gear ratio", "最高段のギア比", "0.85", "Lower raises top speed, but top gear accelerates less", "小さいほど最高速が伸びるが、最高段の加速は鈍い"),
                ("Drivetrain efficiency", "駆動系の伝達効率", "0.90", "Lower loses more power on the way to the wheels", "下げると、全体に加速が鈍い"),
                ("Shift time", "変速にかかる時間", "0.35 s", "Drive is cut during a shift. Shorter keeps the acceleration going.", "その間は駆動が抜ける。短いほど加速が途切れない"),
                ("Transmission", "変速", "AT", "AT or MT", "AT か MT"),
                ("Rev matching", "回転合わせ", "On", "Off makes the rear slide on a manual downshift", "切ると、MT のシフトダウンで後輪が滑る"),
            ]),
        }],
        "related": [("play-drive.html#mt", ("Switch to manual", "MT に切り替える")), ("play-parts.html#turbo", ("Turbo", "ターボ"))],
    },
    {
        "id": "driveline",
        "title": ("Driveline and differential", "駆動系・デフ"),
        "what": ("Which wheels are driven, and how freely the driven wheels turn against each other.",
                 "どの輪を駆動するかと、駆動輪どうしがどれだけ自由に回るかを決めます。"),
        "open": [("key", "G"), ("where", ("Drive", "「駆動」"))],
        "tables": [{
            "title": ("DRIVELINE", "「駆動」"),
            "head": _HEAD,
            "rows": _rows([
                ("Drive layout", "駆動方式", "4WD", "FF is stable. FR steps out when you floor it. 4WD puts power down on any surface.", "FF は安定。FR は踏むとお尻が出やすい。4WD はどんな路面でも力を伝えやすい"),
                ("Front/rear torque split", "前後トルク配分", "50% rear", "4WD only. More to the rear turns on the throttle like an FR car.", "4WD だけ。後ろ寄りほど、FR のように踏んで曲がる"),
                ("Centre diff lock", "センターデフ 締結の強さ", "0", "4WD only. Tighter spins less and turns less tightly.", "4WD だけ。締めるほど空転しにくく、小回りは利きにくい"),
                ("Diff preload", "デフ イニシャルトルク", "0", "More steadies the car in a straight line, and makes it reluctant to turn", "大きいほど直進が安定し、曲がりにくい"),
                ("Diff lock ratio", "デフ 差動制限率", "0 (open)", "Higher stops one wheel spinning, and steps the rear out under power", "上げるほど片輪が空転しにくく、踏んで曲がるとお尻が出やすい"),
                ("Diff coast ratio", "デフ 戻し側の効き", "0.5 (1.5-way)", "0 is 1-way, 1 is 2-way. Higher is calmer off the throttle.", "0 で 1way、1 で 2way。高いほど、アクセルを戻しても巻き込みにくい"),
            ]),
        }],
        "facts": [
            (("The Sports Coupe here is 4WD", "このスポーツクーペは 4WD"), ("The stock car starts as 4WD. Set Drive layout to FR for a rear-drive car.", "初期の車は 4WD です。後輪駆動にするには、駆動方式を FR にします。")),
        ],
    },
    {
        "id": "brake-aero",
        "title": ("Brakes and aerodynamics", "ブレーキ・走行抵抗と空力"),
        "what": ("ABS, the forces that slow the car, and the downforce of the body itself.",
                 "ABS、車を減速させる力、車体そのもののダウンフォースを決めます。"),
        "open": [("key", "G"), ("where", ("Brake and Aero", "「制動」「空力」"))],
        "tables": [{
            "title": ("BRAKES AND RESISTANCE", "「制動」"),
            "head": _HEAD,
            "rows": _rows([
                ("ABS", "ABS", "0.70", "Keeps the wheels from locking, so you can steer while braking. 0 is off.", "ロックを防ぐ。入れるとブレーキ中もハンドルが効く。0 で無し"),
                ("Rolling resistance", "転がり抵抗", "0.15", "More slows the car off the throttle and trims top speed a little", "大きいほど、アクセルを戻したときの減速が強く、最高速も少し下がる"),
            ]),
        }, {
            "title": ("AERODYNAMICS", "「空力」"),
            "head": _HEAD,
            "rows": _rows([
                ("Drag area (CdA)", "空気抵抗（CdA）", "0.78", "More holds the car back at speed and lowers top speed. A sports car is about 0.5, an SUV about 1.0.", "大きいほど高速で伸びず、最高速が下がる。スポーツカーで 0.5、SUV で 1.0 前後"),
                ("Front downforce", "ダウンフォース（前）", "0", "More front grip at speed. More than the rear leans towards oversteer.", "速度が出るほど前輪のグリップが増える。後ろより強いとオーバー寄り"),
                ("Rear downforce", "ダウンフォース（後）", "0", "More rear grip at speed, steadier in fast corners", "速度が出るほど後輪のグリップが増え、高速コーナーで安定"),
            ]),
        }],
        "facts": [
            (("Brake strength follows grip", "ブレーキの強さはグリップから"), ("There is no brake force setting. Raise Grip on the Tire tab to stop shorter.", "ブレーキの強さを決める項目はありません。短く止まりたいときは、「タイヤ」のグリップを上げます。")),
            (("Downforce costs speed", "ダウンフォースは最高速を削る"), ("Downforce adds drag. Wings on the Parts screen add to these values.", "ダウンフォースを増やすと、抵抗も増えます。パーツの画面のウイングは、この値に足されます。")),
        ],
        "related": [("play-parts.html#aero", ("Aero parts", "空力パーツ"))],
    },
    {
        "id": "controls",
        "title": ("Controls and aids", "操作と補助"),
        "what": ("How far and how fast the steering and pedals move, and how much the car helps you.",
                 "ハンドルとペダルの動く幅と速さ、それに車が助けてくれる度合いを決めます。"),
        "open": [("key", "G"), ("where", ("Input", "「操作」"))],
        "tables": [{
            "title": ("CONTROLS AND AIDS", "「操作」"),
            "head": _HEAD,
            "rows": _rows([
                ("Max steering angle", "最大切れ角", "35°", "More turns tighter and lets you counter-steer deeper in a drift", "大きいほど小回りが利き、ドリフトで深く当て舵できる"),
                ("Steering margin", "切れ角の余裕", "1.00", "1.00 stops the steering right at the limit of grip. Higher lets you over-steer and slide. 8.00 is as good as off.", "1.00 は限界ちょうどで止める。上げるほど切り過ぎて滑らせやすい。8.00 でほぼ切"),
                ("Countersteer range", "カウンターの切れ角", "45°", "Narrower counter-steers faster and more precisely. Wider goes deeper.", "狭いほどカウンターが速く正確に当たり、広いほど深く切り込める"),
                ("Anti-spin assist", "スピン防止アシスト", "On", "Unwinds the steering when the rear slides. Turn it off to drift.", "後ろが滑り出したら、舵を自動で戻す。ドリフトするなら切る"),
                ("Steering lock-to-lock time", "舵が入るまでの時間", "0.25 s", "On a keyboard, how long the steering takes to go fully over", "キーボードで、端から端まで切るのにかかる時間"),
                ("Steering return time", "舵が中立へ戻る時間", "0.25 s", "Shorter centres sooner", "短いほどすぐ戻る"),
                ("Self-aligning torque", "舵の自己復元", "0", "Higher turns the wheel towards where the car is going when you let go. Keyboard and gamepad only; on a steering wheel the car's caster and Self-centering (J) do this", "上げると、離したときにハンドルが進む向きへ戻る。キーボードとパッドだけ。ハンコンでは車のキャスターと J の「戻す力」が代わりに効く"),
                ("Pedal press time", "ペダルを踏みきる時間", "0.15 s", "Longer presses more gently, which helps against wheelspin and lock-up", "長いほどじわっと踏め、空転やロックを抑えやすい"),
                ("Pedal release time", "ペダルを戻しきる時間", "0.15 s", "Shorter lifts off sooner", "短いほどすぐ抜ける"),
                ("Handbrake press time", "サイドブレーキが効ききる時間", "0.15 s", "At 0 the rear wheels lock at once", "0 だと一瞬で後輪がロックする"),
                ("Traction control", "トラクションコントロール", "On", "Stops the driven wheels spinning. Turn it off to drift.", "空転を防ぐ。ドリフトしたいときは切る"),
            ]),
        }],
        "facts": [
            (("Wheels skip some of these", "ハンコンでは効かない項目がある"), ("With Steering wheel chosen on the controller screen, eight of these rows are marked as not used.", "コントローラ設定で「ハンコン」を選ぶと、このうち 8 つの行に「ハンコンでは無効」と出ます。")),
        ],
        "related": [("play-drive.html#assists", ("Driving aids", "運転補助")), ("play-controller.html#wheel", ("Drive with a steering wheel", "ハンコンで走る"))],
    },
    {
        "id": "symptoms",
        "title": ("Fixes by symptom", "症状から直す"),
        "what": ("Start from what the car does wrong, and try these settings.", "車の困った動きから、触る項目を探します。"),
        "tables": [{
            "title": ("WHAT TO TRY", "試すこと"),
            "head": [("The car…", "症状"), ("Try", "試すこと")],
            "rows": [
                (("Will not turn (understeer)", "曲がらない（アンダー）"), ("Weaken the front anti-roll bar or strengthen the rear. Lower the front roll centre. Move weight rearwards.", "フロントのスタビを弱める、リアのスタビを強める。フロントのロールセンターを下げる。荷重配分を後ろへ寄せる")),
                (("Rear steps out (oversteer)", "リアが出て滑る（オーバー）"), ("Strengthen the front anti-roll bar or weaken the rear. Add rear toe-in. Add rear downforce. Lower the diff lock ratio.", "フロントのスタビを強める、リアのスタビを弱める。リアをトーインにする。後ろのダウンフォースを増やす。デフの差動制限率を下げる")),
                (("Spins and cannot be caught", "スピンして立て直せない"), ("Keep the anti-spin assist on. Raise Self-aligning torque. Keep Grip loss when sliding low. Turn rev matching on.", "スピン防止アシストを入れておく。舵の自己復元を上げる。滑ったときのグリップ低下を小さくする。回転合わせを入れる")),
                (("Bounces or bottoms out", "跳ねる・底付きする"), ("Lengthen Travel. Raise rebound damping to settle the bounce. Raise Body clearance if the belly scrapes.", "ストロークを長くする。揺り返しには伸び側の減衰を強める。腹を擦るなら、ボディの地上高を上げる")),
                (("Lifts a wheel on rough ground", "荒れた道で輪が浮く"), ("Set the axles to solid. Raise Spring sag. Raise Tyre radius for higher steps.", "サス形式をリジッドにする。沈み込み率を上げる。高い段差にはタイヤ半径を上げる")),
                (("Spins its wheels under power", "加速で空転する"), ("Use traction control. Raise the diff lock ratio, or the centre diff lock on 4WD. Lengthen the pedal press time.", "トラクションコントロールを使う。デフの差動制限率（4WD ならセンターデフ）を上げる。ペダルを踏みきる時間を長くする")),
                (("Locks its wheels under braking", "ブレーキでロックする"), ("Use ABS. Raise Longitudinal slip stiffness. Lengthen the pedal press time.", "ABS を使う。縦すべり剛性を上げる。ペダルを踏みきる時間を長くする")),
                (("Top speed is too low", "最高速が伸びない"), ("Lower Drag area. Lower the top gear ratio. Raise the Redline. Take off downforce.", "空気抵抗を下げる。最高段のギア比を小さくする。レブリミットを上げる。ダウンフォースを減らす")),
                (("Wanders in a straight line", "直進でふらつく"), ("Add front toe-in. Raise Diff preload. Lengthen the wheelbase. Lengthen the steering lock-to-lock time.", "フロントをトーインにする。デフのイニシャルトルクを上げる。ホイールベースを長くする。舵が入るまでの時間を長くする")),
                (("Rolls over", "横転する"), ("Widen the track. Strengthen the anti-roll bars.", "トレッドを広げる。スタビを強める")),
            ],
        }],
        "facts": [
            (("More grip is not more acceleration", "グリップを上げても加速は伸びない"), ("If the 1st gear row says engine-limited, raising Grip will not help. Raise the torque instead.", "1 速の行に「エンジン律速」と出ていたら、グリップを上げても加速は変わりません。上げるのはトルクです。")),
            (("Change one thing at a time", "1 つずつ変える"), ("The screen stays open while you drive, so change one setting and feel it.", "画面は開いたまま走れます。1 項目ずつ変えて、走って確かめてください。")),
        ],
    },
    {
        "id": "presets",
        "title": ("Presets", "プリセット"),
        "what": ("Save a whole setup under a name, and load it on any car later.", "セッティングを丸ごと名前を付けて保存し、あとでどの車にも読み込めます。"),
        "open": [("key", "G"), ("where", ("Presets", "「プリセット」"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "steps": [
            {"text": ("To save, type a name in the box and press Save.", "保存するには、名前の欄に名前を打って「保存」を押します。"),
             "sub": ("If the name already exists, the button says Overwrite.", "同じ名前がすでにあれば、ボタンが「上書き」に変わります。"),
             "shot": ("play-presets", ("The Presets screen", "プリセットの画面"))},
            {"text": ("To load, press Load on a row. It replaces your current setup.", "読み込むには、その行の「読込」を押します。いまのセッティングが置き換わります。")},
            {"text": ("To delete, press Delete twice.", "消すには、「削除」を 2 回押します。"),
             "sub": ("Built-in presets cannot be deleted.", "組み込みのプリセットは消せません。")},
        ],
        "tables": [{
            "title": ("BUILT-IN PRESETS", "組み込みのプリセット"),
            "head": [("Preset", "プリセット"), ("What it sets up", "中身")],
            "rows": [
                (("Drift", "ドリフト"), ("Rear drive, manual, a locked diff, aids off, lots of steering angle, 4° caster and −3° front camber. Fits a turbo, a low GT wing and a twin muffler.", "後輪駆動・MT・締めたデフ・補助なし・大きな切れ角・キャスター 4°・フロントキャンバー −3°。ターボ、GT ウイング（ロー）、2 本出しマフラーも付く")),
                (("Dirt", "ダート"), ("Longer travel, traction control off, free steering. Fits gravel tyres and a turbo.", "長めのストローク、トラクションコントロールなし、切れ角の制限なし。ダートタイヤとターボが付く")),
                (("Off-road", "オフロード"), ("Solid axles, very long travel, big tyres, a heavy body, locked diffs. Fits mud-terrain tyres.", "前後リジッド、とても長いストローク、大きなタイヤ、重い車体、締めたデフ。オフロードタイヤが付く")),
            ],
        }],
        "facts": [
            (("Parts are included", "パーツも入る"), ("A preset holds the parts and their adjustments too. Loading it refits them.", "プリセットには、パーツとその調整値も入ります。読み込むと、パーツも付け替わります。")),
            (("Paint and plate are not", "塗装とナンバーは入らない"), ("Loading a preset never changes the colour or the licence plate.", "プリセットを読み込んでも、色とナンバーは変わりません。")),
            (("On another car", "別の車に読み込むと"), ("A part that does not fit that car is skipped, and a message tells you how many.", "その車に付かない部品は飛ばされ、いくつ飛ばしたかが出ます。")),
            (("Kept on your computer", "自分のパソコンに保存"), ("Presets live in config/kurumamod-setups.json, so they work in every world and on every server.", "プリセットは config/kurumamod-setups.json に入るので、どのワールド・どのサーバーでも使えます。")),
            (("Refused in a race", "レース中は読めないことがある"), ("A preset that breaks the rules of your race or class is not loaded at all.", "レースやクラスの決まりの外になるプリセットは、丸ごと読み込まれません。")),
        ],
        "related": [("play-drive.html#drift", ("Drifting", "ドリフトしたい"))],
    },
    {
        "id": "rules",
        "title": ("Setup during a race", "レース中のセッティング"),
        "what": ("While you are entered in a race, or running a time attack class, sliders stop at the edge of the rules.",
                 "レースにエントリーしている間と、クラスで走っている間は、スライダーが決まりの端で止まります。"),
        "shot": ("play-setup-rules", ("The Setup screen during a race: hatched sliders and fixed settings", "レース中のセッティングの画面。斜線の掛かったスライダーと、固定された項目")),
        "tables": [{
            "title": ("WHAT YOU SEE", "画面での見え方"),
            "head": [("On the screen", "見え方"), ("Meaning", "意味")],
            "rows": [
                (("Orange hatching on a slider", "スライダーのオレンジの斜線"), ("That range is outside the rules. The handle stops before it.", "その範囲は決まりの外。つまみは手前で止まる")),
                (("Grey hatching and a lock", "灰色の斜線と錠前"), ("The setting is fixed to the car model's value", "その項目は車種の値に固定されている")),
                (("A red name, a red tab", "赤い項目名・赤いタブ"), ("That setting breaks a rule. Fix it to be allowed to start.", "その項目が決まりを破っている。直すと出走できる")),
            ],
        }],
        "facts": [
            (("R still works", "R は押せる"), ("You can always return a fixed setting to the car model's value with R.", "固定された項目でも、R で車種の値へ戻すことはできます。")),
        ],
        "related": [("play-race.html#regulation", ("Regulations", "レギュレーション")), ("play-parts.html#rules", ("When a part is refused", "部品を換えられないとき"))],
    },
]
