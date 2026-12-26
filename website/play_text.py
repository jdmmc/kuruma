"""プレイヤーガイドの文。型（並べ方）は play.py。

どの文も (英語, 日本語) の組。文の中の [[G]] はキーの札になる。
<b>書いてある挙動と数値は、コードと docs/ で確かめたもの</b>（2026-11-18）。機能を直したら、ここも直すこと。
3・5〜9 章の文は play_text_setup.py・play_text_view.py・play_text_race.py にある。
units が空の章は、入口に「準備中」として並ぶだけでページは作らない。

1 機能（unit）に書けるもの（id・title・what 以外は省ける）:
  text    本文の段落の並び
  open    開き方。("key", "G") か ("where", (英, 日)) の並び。cond はその条件
  steps   手順。{"text", "sub", "shot": (画像の名前, (英, 日))}
  shot    手順の外に置く大きい画面写真
  tables  表。{"title", "head", "rows", "note"}
  facts   覚えておくこと。(見出し, 文) の並び
  related 関連。(リンク先, (英, 日)) の並び
"""

from play_text_race import HELP, RACE, RACE_INTRO, SERVER, SHADERS
from play_text_setup import SETUP
from play_text_view import CONTROLLER, VIEW

# 入口の「キーの早見表」
KEYS = [
    ("W / S", ("Throttle / brake", "アクセル／ブレーキ")),
    ("A / D", ("Steer", "ハンドル")),
    ("Space", ("Handbrake", "サイドブレーキ")),
    ("R / F", ("Shift up / down (manual)", "シフトアップ／ダウン（MT）")),
    ("Shift", ("Action wheel (get out, horn, lights)", "アクションのラジアルメニュー（降りる・クラクション・ライト）")),
    ("Left Ctrl", ("Clutch (manual)", "クラッチ（MT）")),
    ("V", ("Camera mode", "カメラモード")),
    ("PgUp / PgDn", ("Camera distance", "カメラの距離")),
    ("L", ("Headlights", "ヘッドライト")),
    ("G", ("Setup, presets and parts", "セッティング・プリセット・パーツ")),
    ("H", ("Mod menu", "MOD メニュー")),
    ("K", ("Time attack and races", "タイムアタック・レース")),
    ("Ctrl+L", ("Headlight settings", "ヘッドライトの調整")),
    ("J", ("Controller setup", "コントローラ設定")),
]

# 入口の「どのキーで何が開くか」
SCREENS = [
    ("G", ("Setup", "セッティング"),
     ("Change how the car drives. The Presets and Parts buttons are at the top right.",
      "車の走りを変える。右上に「プリセット」と「パーツ」のボタンがある")),
    ("H", ("Mod menu", "MOD メニュー"),
     ("Display, gauges, driving, sound and camera preferences.", "表示・メーター・運転・サウンド・カメラの調整")),
    ("K", ("Time attack and races", "タイムアタック・レース"),
     ("See records, pick a class, join or host a race.", "記録を見る、クラスを選ぶ、レースに参加する・開く")),
    ("Ctrl+L", ("Headlight settings", "ヘッドライトの調整"),
     ("Aim, brightness, colour and range of the headlights.", "光軸、明るさ、光の色、届く距離")),
    ("J", ("Controller setup", "コントローラ設定"),
     ("Bind a gamepad or a steering wheel.", "パッドやハンコンの割り当て")),
]

RIDE = [
    {
        "id": "spawn",
        "title": ("Get a car", "車を出す"),
        "what": ("Cars are items. Take one from the creative inventory and place it on the ground.",
                 "車はアイテムです。クリエイティブのインベントリから取り出して、地面に置きます。"),
        "steps": [
            {"text": ("Open the creative inventory and go to the KurumaMod tab.", "クリエイティブのインベントリを開き、「KurumaMod」のタブを選びます。"),
             "sub": ("There is one item for each car.", "車種ごとにアイテムが 1 つずつ並んでいます。"),
             "shot": ("play-tab", ("The KurumaMod tab with one item per car", "KurumaMod のタブ。車種ごとのアイテムが並ぶ"))},
            {"text": ("Hold the item and right-click the ground.", "アイテムを持って、地面を右クリックします。"),
             "sub": ("The car appears next to the block you clicked, facing the way you are looking.",
                     "クリックしたブロックの隣に、自分が向いている方向へ向いて出ます。"),
             "shot": ("play-place", ("A car just placed on the ground", "地面に置いたばかりの車"))},
        ],
        "related": [("download.html#carpacks", ("Add car packs", "カーパックを追加する"))],
    },
    {
        "id": "ride",
        "title": ("Get in and out", "乗る・降りる"),
        "what": ("Right-click the car to get in. To get out, hold [[Shift]] and pick Get out at the lower left of the wheel. You step out onto the ground beside your door.", "車を右クリックで乗ります。降りるときは [[Shift]] を押して、ラジアルメニューの左下の「降りる」を選びます。降りると、自分のドアの横の地面に立ちます。"),
        "facts": [
            (("Two seats", "2 人乗り"), ("Every car seats two. Whoever gets in first drives.", "どの車も 2 人乗りです。先に乗った人が運転します。")),
            (("Passengers can look", "助手席は見るだけ"),
             ("A passenger sees the gauges and can open [[G]], but cannot change anything. [[L]] does nothing from the passenger seat.",
              "助手席でもメーターは見えます。[[G]] も開けますが、変えることはできません。[[L]] は助手席では効きません。")),
            (("Anyone can get in", "誰でも乗れる"), ("Cars have no owner. Any player can drive any car.", "車に持ち主はありません。どのプレイヤーも、どの車にも乗れます。")),
        ],
    },
    {
        "id": "first-drive",
        "title": ("Your first drive", "最初の運転"),
        "what": ("The car starts as an automatic, so these keys are all you need.", "最初はオートマなので、覚えるキーはこれだけです。"),
        "tables": [{
            "title": ("KEYS", "キー"),
            "head": [("Key", "キー"), ("What it does", "すること")],
            "rows": [
                (("[[W]]", "[[W]]"), ("Throttle", "アクセル")),
                (("[[S]]", "[[S]]"), ("Brake. Hold it at a standstill to reverse.", "ブレーキ。止まってから押し続けるとバック")),
                (("[[A]] [[D]]", "[[A]] [[D]]"), ("Steer", "ハンドル")),
                (("[[Space]]", "[[Space]]"), ("Handbrake, while held", "サイドブレーキ（押している間）")),
                (("[[V]]", "[[V]]"), ("Switch the camera", "カメラの切り替え")),
                (("[[L]]", "[[L]]"), ("Headlights", "ヘッドライト")),
            ],
        }],
        "facts": [
            (("The key list is on screen", "操作の一覧は画面にも出る"),
             ("While you drive, the keys are listed at the bottom right. You can hide the list in the [[H]] menu.",
              "運転している間、右下にキーの一覧が出ます。[[H]] のメニューで消せます。")),
        ],
        "related": [("play-drive.html#at", ("Automatic and reversing", "AT とバック")), ("play.html#keys", ("All keys", "キーの早見表"))],
    },
    {
        "id": "pickup",
        "title": ("Pick the car up", "車をしまう"),
        "what": ("Sneak and hit the car to put it back in your inventory, with its setup and parts.",
                 "しゃがんで車を殴ると、セッティングとパーツごとインベントリに戻ります。"),
        "steps": [
            {"text": ("Get out, then hold [[Shift]] and hit the car.", "車から降り、[[Shift]] を押しながら車を殴ります。"),
             "sub": ("The car goes into your inventory. If the inventory is full, it drops at your feet.",
                     "車がインベントリに入ります。いっぱいなら足元に落ちます。"),
             "shot": ("play-pickup", ("The car item with “Setup saved” in its tooltip", "説明欄に「セッティングを保存済み」と出た車のアイテム"))},
        ],
        "tables": [{
            "title": ("WHAT THE ITEM KEEPS", "アイテムに残るもの"),
            "head": [("Kept", "残るもの"), ("Details", "中身")],
            "rows": [
                (("Setup", "セッティング"), ("Everything you changed on the [[G]] screen", "[[G]] の画面で変えた値すべて")),
                (("Parts", "パーツ"), ("Fitted parts and their adjustments, such as wheel offset and wing angle", "付けた部品と、ホイールのオフセットやウイングの角度などの調整値")),
                (("Paint", "塗装"), ("The colour you chose", "選んだ色")),
                (("Licence plate", "ナンバー"), ("The plate style, the text and where it is mounted", "様式、打った字、付けた位置")),
            ],
        }],
        "facts": [
            (("It does not stack", "重ならない"), ("A car with a saved setup does not stack with other car items.", "セッティングの入った車は、ほかの車のアイテムと重なりません。")),
            (("Anyone can break it", "誰でも壊せる"), ("Cars have no owner, so another player can pick up or destroy a car you left.", "車に持ち主は無いので、置いていった車はほかのプレイヤーにも回収・破壊できます。")),
        ],
    },
    {
        "id": "stuck",
        "title": ("When the car is stuck", "動けなくなったとき"),
        "what": ("A car on its side or buried in the ground recovers by itself. There is no key for it.",
                 "横転した車も、地面に埋まった車も、自動で元に戻ります。操作は要りません。"),
        "tables": [{
            "title": ("WHAT HAPPENS", "起きること"),
            "head": [("Situation", "状況"), ("What the car does", "車の動き")],
            "rows": [
                (("On its side or roof", "横転・逆さま"), ("Once it has nearly stopped for one second, it rolls back onto its wheels.",
                                                    "ほぼ止まった状態が 1 秒続くと、起き上がります。")),
                (("Buried in blocks", "ブロックに埋まった"), ("It is lifted straight up until it is free.", "抜け出せる高さまで、真上へ持ち上がります。")),
            ],
        }],
    },
    {
        "id": "left",
        "title": ("Cars you leave behind", "置いていった車"),
        "what": ("An empty car is removed after a while. Pick it up if you want to keep it.",
                 "誰も乗っていない車は、しばらくすると消えます。残したい車は回収してください。"),
        "facts": [
            (("Gone after 10 minutes", "10 分で消える"),
             ("By default a car nobody has ridden for 10 minutes disappears, and drops nothing. Getting in resets the timer.",
              "初期設定では、誰も乗らないまま 10 分たった車は、何も落とさずに消えます。乗ると時間は数え直しです。")),
            (("The server decides", "決めるのはサーバー"),
             ("The time is a server setting. The server can also turn it off.", "この時間はサーバーの設定です。消さない設定にもできます。")),
            (("Cars hit each other", "車同士は当たる"),
             ("By default cars collide. A server operator can turn that off.", "初期設定では車同士が当たります。サーバーの管理者が切ることもできます。")),
        ],
        "related": [("#pickup", ("Pick the car up", "車をしまう"))],
    },
]

DRIVE = [
    {
        "id": "at",
        "title": ("Driving an automatic", "AT で走る"),
        "what": ("Cars start as automatics. The gears change by themselves, and reverse is on the brake key.",
                 "最初はオートマです。変速は自動で、バックはブレーキのキーで入れます。"),
        "steps": [
            {"text": ("To reverse, stop the car and keep holding [[S]].", "バックするには、車を止めてから [[S]] を押し続けます。"),
             "sub": ("The gear changes to R. While reversing, [[S]] is the throttle.", "ギアが R に入ります。バックしている間は [[S]] がアクセルです。")},
            {"text": ("To go forward again, press [[W]].", "前へ進むには [[W]] を押します。"),
             "sub": ("[[W]] brakes first. Once the car stops, it goes into first gear.", "まずブレーキが掛かり、止まると 1 速に入ります。")},
        ],
        "facts": [
            (("No creep", "クリープしない"), ("The car does not move by itself when you let go of the brake.", "ブレーキを離しても、車は勝手に動き出しません。")),
            (("R and F do nothing", "R と F は効かない"), ("The shift keys work only in a manual.", "変速のキーが効くのは MT のときだけです。")),
        ],
        "related": [("#mt", ("Switch to manual", "MT に切り替える"))],
    },
    {
        "id": "mt",
        "title": ("Switch to manual", "MT に切り替える"),
        "what": ("Change gears yourself with [[R]] and [[F]]. The clutch is automatic.",
                 "[[R]] と [[F]] で自分で変速します。クラッチは自動です。"),
        "open": [("key", "G"), ("where", ("the Gears tab", "「変速」のタブ")), ("where", ("the Transmission row", "「変速」の行"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "steps": [
            {"text": ("Press [[G]], open the Gears tab and set Transmission to MT.", "[[G]] を押し、「変速」のタブで「変速」の行を MT にします。"),
             "sub": ("The row shows “MT (R/F)” or “AT”.", "行の補足に「MT (R/F)」か「AT」と出ます。"),
             "shot": ("play-mt", ("The Gears tab with Transmission set to MT", "「変速」のタブで MT にしたところ"))},
            {"text": ("Shift up with [[R]] and down with [[F]].", "[[R]] でシフトアップ、[[F]] でシフトダウンします。"),
             "sub": ("[[W]] is always the throttle and [[S]] is always the brake.", "[[W]] はいつもアクセル、[[S]] はいつもブレーキです。")},
            {"text": ("To reverse, press [[F]] in first gear for neutral, then [[F]] again for R.",
                      "バックは、1 速で [[F]] を押して N、もう一度 [[F]] を押して R に入れます。"),
             "sub": ("The gears go R, N, 1, 2 and up.", "ギアの並びは R・N・1・2…の順です。")},
        ],
        "facts": [
            (("Saved with the car", "車ごとに覚える"), ("AT or MT is part of the car's setup, so each car remembers its own.", "AT か MT かは車のセッティングの一部なので、車ごとに覚えます。")),
            (("Rev matching is on by default", "回転合わせは最初から入"), ("The engine speed is matched for you on downshifts.", "シフトダウンのとき、回転数を自動で合わせます。")),
            (("No stalling", "エンストしない"), ("The clutch opens by itself when you stop.", "止まるときは、クラッチが自動で切れます。")),
        ],
    },
    {
        "id": "handbrake",
        "title": ("Handbrake", "サイドブレーキ"),
        "what": ("Hold [[Space]] to lock the rear wheels. Use it to start a slide, not to stop.",
                 "[[Space]] を押している間、後輪にブレーキが掛かります。止まるためではなく、車を滑らせるきっかけに使います。"),
        "facts": [
            (("Rear wheels only", "効くのは後輪だけ"), ("It works in automatics too, and ABS does not interfere.", "AT でも効きます。ABS は介入しません。")),
            (("Not for stopping", "止まるには向かない"), ("Stopping takes longer with the handbrake than with [[S]].", "[[S]] のブレーキより、止まるまでの距離が伸びます。")),
            (("A lamp shows it", "ランプで分かる"), ("The E-BRAKE lamp in the rev counter lights while it is pulled.", "引いている間、回転計の中の E-BRAKE のランプが点きます。")),
        ],
        "related": [("#drift", ("Drifting", "ドリフトしたい"))],
    },
    {
        "id": "drift",
        "title": ("Drifting", "ドリフトしたい"),
        "what": ("The driving aids stop the car from sliding. Load the Drift preset, or turn the aids off yourself.",
                 "初期の車は、運転補助が滑りを止めます。プリセット「ドリフト」を読み込むか、補助を自分で切ります。"),
        "open": [("key", "G"), ("where", ("Presets", "プリセット")), ("where", ("Drift", "ドリフト")), ("where", ("Load", "読込"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "tables": [{
            "title": ("TO DO IT YOURSELF", "自分で切るなら"),
            "head": [("Setting", "項目"), ("Where", "場所"), ("Set it to", "こうする")],
            "rows": [
                (("Traction control", "トラクションコントロール"), ("[[G]] › Input", "[[G]] › 「操作」"), ("0", "0")),
                (("Anti-spin assist", "スピン防止アシスト"), ("[[G]] › Input", "[[G]] › 「操作」"), ("Off", "切")),
                (("Transmission", "変速"), ("[[G]] › Gears", "[[G]] › 「変速」"), ("MT, so the gear stays where you put it", "MT（選んだギアのまま走れる）")),
            ],
        }],
        "related": [("#assists", ("Driving aids", "運転補助")), ("#handbrake", ("Handbrake", "サイドブレーキ"))],
    },
    {
        "id": "assists",
        "title": ("Driving aids", "運転補助"),
        "what": ("Four aids help you keep the car under control. Each is a slider on the [[G]] screen.",
                 "車を抑えるのを助ける補助が 4 つあります。どれも [[G]] の画面のスライダーです。"),
        "tables": [{
            "title": ("THE AIDS", "補助の一覧"),
            "head": [("Aid", "補助"), ("What it does", "すること"), ("Where", "場所"), ("Default", "初期")],
            "rows": [
                (("Traction control (TCS)", "トラクションコントロール（TCS）"), ("Cuts power when the driven wheels spin", "駆動輪が空転したら出力を絞る"), ("Input", "「操作」"), ("On", "入")),
                (("ABS", "ABS"), ("Keeps the wheels from locking under braking", "ブレーキでタイヤがロックするのを防ぐ"), ("Brake", "「制動」"), ("On", "入")),
                (("Steering grip margin", "切れ角の余裕"), ("Limits steering to what the front tyres can use. Raise it to steer further.", "前輪が使える分まで切れ角を抑える。上げると余分に切れる"), ("Input", "「操作」"), ("1.00", "1.00")),
                (("Anti-spin assist", "スピン防止アシスト"), ("Unwinds the steering when the rear slides", "後ろが滑ったとき、舵を戻す"), ("Input", "「操作」"), ("On", "入")),
            ],
        }],
        "facts": [
            (("Lamps show them working", "効いているとランプが点く"), ("The ABS and TCS lamps in the rev counter light while they step in.", "ABS と TCS は、介入している間、回転計の中のランプが点きます。")),
            (("Keyboard steering is smoothed", "キーボードの舵はなめらかに入る"),
             ("A key press turns the wheel over about 0.25 s. You can change that on the Input tab too.",
              "キーを押すと、約 0.25 秒かけて舵が入ります。この速さも「操作」で変えられます。")),
            (("Races can ban them", "レースでは禁止されることも"), ("A race or class may forbid TCS or ABS.", "レースやクラスの決まりで、TCS や ABS が禁止されることがあります。")),
        ],
        "related": [("#drift", ("Drifting", "ドリフトしたい"))],
    },
    {
        "id": "surface",
        "title": ("Surfaces and rain", "路面と雨"),
        "what": ("Grip depends on the block under each tyre, and on whether it is wet.",
                 "グリップは、タイヤの下のブロックと、濡れているかどうかで変わります。"),
        "tables": [{
            "title": ("GRIP BY SURFACE", "路面ごとのグリップ"),
            "head": [("Surface", "路面"), ("Grip", "グリップ"), ("When wet", "濡れると")],
            "rows": [
                (("Tarmac", "舗装"), ("1.00", "1.00"), ("× 0.70", "× 0.70")),
                (("Dirt, grass", "土・草"), ("0.75", "0.75"), ("× 0.55", "× 0.55")),
                (("Gravel", "砂利"), ("0.65", "0.65"), ("× 0.85", "× 0.85")),
                (("Sand", "砂"), ("0.55", "0.55"), ("× 1.10 (it firms up)", "× 1.10（締まる）")),
                (("Snow", "雪"), ("0.45", "0.45"), ("No change", "変わらない")),
                (("Ice", "氷"), ("0.15", "0.15"), ("No change", "変わらない")),
            ],
            "note": ("With the normal tyres. Blocks the mod does not know, such as blocks from other mods, count as tarmac.",
                     "ノーマルタイヤでの値です。MOD が知らないブロック（ほかの MOD のブロックなど）は舗装として扱います。"),
        }, {
            "title": ("ACCELERATION AND BRAKING BY SURFACE", "路面ごとの加速と制動"),
            "head": [("Surface", "路面"), ("0-100 km/h", "0-100 km/h"), ("Braking from 72 km/h", "72km/h からの制動距離")],
            "rows": [
                (("Tarmac", "舗装"), ("5.34 s", "5.34 秒"), ("19.2 m", "19.2 m")),
                (("Dirt, grass", "土・草"), ("5.89 s", "5.89 秒"), ("23.4 m", "23.4 m")),
                (("Gravel", "砂利"), ("6.03 s", "6.03 秒"), ("27.1 m", "27.1 m")),
                (("Sand", "砂"), ("7.24 s", "7.24 秒"), ("28.1 m", "28.1 m")),
                (("Snow", "雪"), ("7.45 s", "7.45 秒"), ("36.0 m", "36.0 m")),
                (("Ice", "氷"), ("21.11 s", "21.11 秒"), ("112.1 m", "112.1 m")),
            ],
            "note": ("Measured with the mod's reference car (AWD, 350 N·m).", "MOD の基準車（4WD・350N·m）で測った値です。"),
        }],
        "facts": [
            (("Rain wets only what it hits", "濡れるのは雨が当たる所だけ"), ("Tunnels and the road under a bridge stay dry.", "トンネルの中や橋の下は、乾いたままです。")),
            (("Wet in 3 s, dry in 20 s", "3 秒で濡れ、20 秒で乾く"), ("The road stays slippery for a while after the rain stops.", "雨がやんでも、しばらくは滑ります。")),
            (("The screen tells you", "画面に出る"), ("The telemetry at the bottom left shows the surface and its grip.", "左下のテレメトリに、いまの路面とグリップが出ます。")),
        ],
        "related": [("play-parts.html#tires", ("Tyres for each surface", "路面に合うタイヤ")), ("#telemetry", ("Telemetry", "テレメトリ"))],
    },
    {
        "id": "gauges",
        "title": ("Reading the gauges", "メーターの読み方"),
        "what": ("The rev counter is on the left and the speedometer on the right, at the bottom of the screen.",
                 "画面の下に、左が回転計、右が速度計です。"),
        "shot": ("play-gauges", ("The gauges at the bottom of the screen", "画面の下のメーター")),
        "tables": [{
            "title": ("WHAT IS WHERE", "どこに何が出るか"),
            "head": [("Where", "場所"), ("What it shows", "出るもの")],
            "rows": [
                (("Rev counter (left)", "回転計（左）"), ("Engine speed, in thousands of rpm. The red arc is the red zone.", "エンジンの回転数（×1000rpm）。赤い弧がレッドゾーン")),
                (("Inside the rev counter", "回転計の中"), ("ABS and TCS lamps (while they step in), E-BRAKE (handbrake), TURBO on turbo cars", "ABS・TCS のランプ（介入中）、E-BRAKE（サイドブレーキ）、ターボ車は TURBO")),
                (("Centre", "中央"), ("Shift lights, the gear (number, N or R), AT or MT, and the speed in digits", "シフトのランプ、ギア（数字・N・R）、AT か MT、数字の速度")),
                (("Speedometer (right)", "速度計（右）"), ("Speed in km/h or mph", "速度（km/h か mph）")),
                (("Inside the speedometer", "速度計の中"), ("Bars for throttle (THR) and brake (BRK). The driver also sees the handbrake (HB).", "アクセル（THR）とブレーキ（BRK）の棒。運転者にはサイドブレーキ（HB）も出る")),
            ],
        }],
        "facts": [
            (("Shift when the lights fill", "ランプが埋まったら変速"), ("The shift lights fill from the left as the revs rise.", "回転が上がると、シフトのランプが左から順に点きます。")),
            (("Change it in the H menu", "H のメニューで変えられる"), ("Hide the gauges, or change their size, opacity, colours and units.", "メーターを消す、大きさ・濃さ・配色・単位を変える、ができます。")),
            (("Hidden behind screens", "画面を開くと隠れる"), ("The gauges step aside while the [[G]] or Parts screen is open.", "[[G]] やパーツの画面を開いている間は、メーターが引っ込みます。")),
        ],
    },
    {
        "id": "telemetry",
        "title": ("Telemetry", "テレメトリ"),
        "what": ("The numbers at the bottom left show what the car is doing right now.", "左下の数字は、いま車に起きていることです。"),
        "shot": ("play-telemetry", ("The telemetry at the bottom left", "左下のテレメトリ")),
        "tables": [{
            "title": ("WHAT IT SHOWS", "出るもの"),
            "head": [("Item", "項目"), ("Meaning", "意味")],
            "rows": [
                (("Four-wheel diagram", "4 輪の図"), ("Bar height is the load on that wheel. Green grips, yellow starts to slide, red spins or locks, grey is off the ground.",
                                               "棒の高さがその輪の荷重。緑は掴んでいる、黄は滑り始め、赤は空転かロック、灰は浮いている")),
                (("Lateral G", "横 G"), ("How hard the car is cornering", "どれだけ強く曲がっているか")),
                (("Drag", "空気抵抗"), ("The air resistance holding the car back", "車を押し戻している空気の力")),
                (("Downforce", "ダウンフォース"), ("How hard the air presses the front and rear down", "空気が前と後ろを押し付けている力")),
                (("Drift angle", "ドリフト角"), ("The angle between where the car points and where it goes", "車の向きと、進んでいる向きの差")),
                (("Surface", "路面"), ("The surface under the tyres and its grip. Wet surfaces are marked.", "タイヤの下の路面とグリップ。濡れていれば印が付く")),
            ],
        }],
        "facts": [
            (("Hide it in the H menu", "H のメニューで消せる"), ("The telemetry and the gauges are separate switches.", "テレメトリとメーターは、別々に消せます。")),
        ],
        "related": [("#surface", ("Surfaces and rain", "路面と雨"))],
    },
]

PARTS = [
    {
        "id": "screen",
        "title": ("The Parts screen", "画面の見方"),
        "what": ("Parts, wheels, paint and plates are all changed on one screen, while you sit in the car.",
                 "パーツ・ホイール・塗装・ナンバーは、車に乗ったまま 1 つの画面で変えます。"),
        "open": [("key", "G"), ("where", ("the Parts button at the top right", "右上の「パーツ」のボタン"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "steps": [
            {"text": ("Press [[G]], then the Parts button at the top right.", "[[G]] を押し、右上の「パーツ」のボタンを押します。"),
             "sub": ("The game keeps running. You can drive with the screen open.", "ゲームは止まりません。開いたまま運転できます。"),
             "shot": ("play-parts-open", ("The Setup screen with the Parts button at the top right", "セッティングの画面。右上に「パーツ」のボタン"))},
            {"text": ("Click a tag on the car to choose a place.", "車のまわりの札を押して、付ける場所を選びます。"),
             "sub": ("Each tag shows the place and what is fitted there. The chosen tag turns yellow.", "札には、場所の名前と、いま付いている物が出ています。選んだ札は黄色になります。"),
             "shot": ("play-parts-tag", ("A selected tag in yellow", "選んだ札（黄色）"))},
            {"text": ("Click a tile at the bottom to fit that part.", "下に並んだタイルを押すと、その部品が付きます。"),
             "sub": ("The fitted tile changes colour and stands taller. The first tile is always the stock part.", "付いている部品のタイルは、色が変わり、背が高くなります。先頭のタイルはいつも純正です。"),
             "shot": ("play-parts-tile", ("The tiles at the bottom, with the fitted one raised", "下のタイル。装着中のものが高い"))},
        ],
        "tables": [{
            "title": ("MOUSE", "マウスの操作"),
            "head": [("Action", "操作"), ("What it does", "すること")],
            "rows": [
                (("Drag empty space", "何も無い所をドラッグ"), ("Turn the camera around the car", "車のまわりを回る")),
                (("Scroll over the car", "車の上でホイール"), ("Zoom in and out", "寄る・引く")),
                (("Scroll over the tiles", "タイルの上でホイール"), ("Scroll the row of tiles", "タイルの列を送る")),
                (("[[Esc]]", "[[Esc]]"), ("Back to the setup screen", "セッティングの画面へ戻る")),
            ],
        }],
        "facts": [
            (("Hover to compare", "乗せて見比べる"),
             ("For tyres, turbos and body parts, a panel at the top right shows the numbers of the tile under the mouse.",
              "タイヤ・ターボ・車体の部品では、マウスを乗せたタイルの性能が右上の表に出ます。")),
            (("Everyone sees it", "ほかの人にも見える"), ("Parts and looks are shared with other players.", "パーツと見た目は、ほかのプレイヤーにも同じに見えます。")),
        ],
    },
    {
        "id": "tires",
        "title": ("Tyres", "タイヤ"),
        "what": ("Three tyres, each good on different surfaces. Pick the one for the road you drive.",
                 "タイヤは 3 種類で、得意な路面が違います。走る道に合わせて選びます。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Tyre tag", "「タイヤ」の札"))],
        "tables": [{
            "title": ("CORNERING GRIP BY SURFACE", "路面ごとの曲がる力"),
            "head": [("Tyre", "タイヤ"), ("Tarmac", "舗装"), ("Dirt", "土"), ("Gravel", "砂利"), ("Sand", "砂"), ("Snow", "雪")],
            "rows": [
                (("Normal", "ノーマル"), ("0.93 G", "0.93 G"), ("0.70", "0.70"), ("0.62", "0.62"), ("0.48", "0.48"), ("0.41", "0.41")),
                (("Gravel", "ダート"), ("0.84", "0.84"), ("0.84", "0.84"), ("0.77", "0.77"), ("0.54", "0.54"), ("0.46", "0.46")),
                (("Mud terrain", "オフロード"), ("0.77", "0.77"), ("0.81", "0.81"), ("0.68", "0.68"), ("0.68", "0.68"), ("0.53", "0.53")),
            ],
            "note": ("Peak cornering force, measured on the stock Sports Coupe. Higher is better.", "初期のスポーツクーペで測った、曲がるときの最大の横 G です。大きいほどよく曲がります。"),
        }],
        "facts": [
            (("Normal", "ノーマル"), ("Best on tarmac.", "舗装でいちばん強いタイヤです。")),
            (("Gravel", "ダート"), ("Best on dirt and gravel.", "土と砂利でいちばん強いタイヤです。")),
            (("Mud terrain", "オフロード"), ("Best on sand and snow, and it rolls easily there.", "砂と雪でいちばん強く、そこでの抵抗も小さいタイヤです。")),
        ],
        "related": [("play-drive.html#surface", ("Surfaces and rain", "路面と雨"))],
    },
    {
        "id": "turbo",
        "title": ("Turbo and blow-off", "ターボとブローオフ"),
        "what": ("A turbo adds power. A bigger one adds more, but only at higher revs.",
                 "ターボを付けるとパワーが上がります。大きいほど上がりますが、効くのは高い回転からです。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Turbo tag", "「ターボ」の札"))],
        "tables": [{
            "title": ("ON THE STOCK SPORTS COUPE", "初期のスポーツクーペに付けたとき"),
            "head": [("Turbo", "ターボ"), ("Peak torque", "最大トルク"), ("Peak power", "最高出力"), ("Boost builds from", "効き始める回転"), ("0-100 km/h", "0-100km/h")],
            "rows": [
                (("None", "なし"), ("350 N·m", "350 N·m"), ("281 PS", "281 PS"), ("—", "—"), ("5.25 s", "5.25 秒")),
                (("Stock turbo", "純正タービン"), ("472 N·m", "472 N·m"), ("379 PS", "379 PS"), ("about 2,200 rpm", "約 2,200rpm"), ("4.55 s", "4.55 秒")),
                (("Big turbo", "ビッグタービン"), ("567 N·m", "567 N·m"), ("477 PS", "477 PS"), ("about 3,300 rpm", "約 3,300rpm"), ("4.41 s", "4.41 秒")),
            ],
        }],
        "facts": [
            (("Blow-off is sound only", "ブローオフは音だけ"), ("It adds the sound when you lift off. It does not change how the car drives.", "アクセルを戻したときの音が付きます。走りは変わりません。")),
            (("A lamp shows boost", "過給はランプで分かる"), ("The TURBO lamp in the rev counter brightens as boost builds.", "回転計の中の TURBO のランプが、過給に合わせて明るくなります。")),
            (("Races can ban it", "レースでは禁止されることも"), ("A race or class may forbid turbos or cap the power.", "レースやクラスの決まりで、ターボの禁止や出力の上限があることがあります。")),
        ],
        "related": [("#rules", ("When a part is refused", "部品を換えられないとき"))],
    },
    {
        "id": "aero",
        "title": ("Aero parts", "空力パーツ"),
        "what": ("Wings and lips press the car onto the road at speed. Corners get faster, top speed gets lower.",
                 "ウイングやリップは、速度が出るほど車を路面に押し付けます。高速のコーナーは速くなり、最高速は落ちます。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Wing or Front tag", "「ウイング」か「フロント」の札"))],
        "tables": [{
            "title": ("PARTS IN THE MOD", "本体に入っている部品"),
            "head": [("Part", "部品"), ("Presses", "押す所"), ("Downforce at 200 km/h", "200km/h での押し付け"), ("Angle slider", "角度の調整")],
            "rows": [
                (("Stock spoiler", "純正スポイラー"), ("Rear", "後ろ"), ("about 20 kg", "約 20kg"), ("—", "—")),
                (("Ducktail", "ダックテール"), ("Rear", "後ろ"), ("about 50 kg", "約 50kg"), ("—", "—")),
                (("GT wing (low)", "GT ウイング（ロー）"), ("Rear", "後ろ"), ("about 75–210 kg", "約 75〜210kg"), ("Yes", "あり")),
                (("GT wing", "GT ウイング"), ("Rear", "後ろ"), ("about 115–310 kg", "約 115〜310kg"), ("Yes", "あり")),
                (("Front lip", "フロントリップ"), ("Front", "前"), ("about 40 kg", "約 40kg"), ("—", "—")),
                (("Splitter", "スプリッター"), ("Front", "前"), ("about 60–155 kg", "約 60〜155kg"), ("Yes", "あり")),
            ],
            "note": ("Rough figures. The panel at the top right of the Parts screen shows the exact numbers for your car.",
                     "目安の値です。あなたの車での正確な値は、パーツの画面の右上の表に出ます。"),
        }],
        "facts": [
            (("More rear is stable", "後ろを強くすると安定"), ("More rear downforce makes the car steadier and less eager to turn.", "後ろを強くすると、安定して曲がりにくくなります。")),
            (("More front turns in", "前を強くすると曲がる"), ("More front downforce makes the car turn in harder.", "前を強くすると、よく曲がるようになります。")),
            (("See it in the telemetry", "テレメトリで見える"), ("The telemetry shows the downforce at the front and rear as you drive.", "走っている間、テレメトリに前後の押し付ける力が出ます。")),
        ],
        "related": [("play-drive.html#telemetry", ("Telemetry", "テレメトリ"))],
    },
    {
        "id": "exhaust",
        "title": ("Exhaust", "マフラー"),
        "what": ("An exhaust changes the sound and the look. It does not change how the car drives.",
                 "マフラーで変わるのは、音と見た目です。走りは変わりません。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Exhaust tag", "「マフラー」の札"))],
        "tables": [{
            "title": ("PARTS IN THE MOD", "本体に入っている部品"),
            "head": [("Exhaust", "マフラー"), ("Loudness", "音の大きさ"), ("Pitch", "音の高さ")],
            "rows": [
                (("Stock", "純正"), ("× 1.0", "× 1.0"), ("As it is", "そのまま")),
                (("Sport", "スポーツ"), ("× 1.15", "× 1.15"), ("A little lower", "少し低い")),
                (("Twin", "2 本出し"), ("× 1.2", "× 1.2"), ("Lower", "低い")),
                (("Straight pipe", "ストレートパイプ"), ("× 1.3", "× 1.3"), ("Lowest", "いちばん低い")),
            ],
        }],
        "facts": [
            (("Tune the pitch", "音の低さを決められる"), ("Exhausts with a range get a Tone slider above the tiles.", "音の高さに幅があるマフラーでは、タイルの上に「音の低さ」のスライダーが出ます。")),
            (("It depends on the car", "車によって違う"), ("Like other body parts, an exhaust appears only on cars that have its shape.", "ほかの車体の部品と同じく、その形を持っている車にだけ並びます。")),
        ],
    },
    {
        "id": "wheels",
        "title": ("Wheels", "ホイール"),
        "what": ("Choose the wheels, then set their offset and width with two sliders.",
                 "ホイールを選び、2 本のスライダーでオフセットと太さを決めます。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Wheel tag", "「ホイール」の札"))],
        "tables": [{
            "title": ("THE SLIDERS", "スライダー"),
            "head": [("Slider", "項目"), ("Range", "範囲"), ("What it does", "すること")],
            "rows": [
                (("Offset", "オフセット"), ("−100 to +50 mm", "−100〜+50mm"), ("Smaller pushes the wheel outwards", "小さくすると、ホイールが外へ出る")),
                (("Width", "太さ"), ("50% to 250%", "50〜250%"), ("Makes the tyre wider or narrower", "タイヤを太く・細くする")),
            ],
            "note": ("The R button next to each slider returns it to the value the wheel comes with.", "各スライダーの横の R で、そのホイールの元の値に戻ります。"),
        }],
        "shot": ("play-wheels", ("The Wheel tag with the offset and width sliders", "「ホイール」の札と、オフセット・太さのスライダー")),
        "facts": [
            (("Looks only", "見た目だけ"), ("Offset and width do not change grip or handling.", "オフセットと太さは、グリップにも曲がり方にも影響しません。")),
            (("Camber is on the setup screen", "キャンバーはセッティング画面"), ("Camber is set under Geometry on the [[G]] setup screen. It changes both the grip and how the wheels lean, down to −30° for a stance look.", "キャンバーは [[G]] のセッティング画面の「ジオメトリ」で決めます。グリップとタイヤの傾きの両方が変わり、鬼キャンの −30° まで倒せます。")),
            (("They stay when you swap wheels", "履き替えても残る"), ("Both settings carry over to the next wheels you fit.", "2 つの値は、ホイールを履き替えても引き継がれます。")),
        ],
    },
    {
        "id": "paint",
        "title": ("Paint", "塗装"),
        "what": ("Pick the body colour from the colours the car comes with.", "車体の色を、その車に用意された色の中から選びます。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Paint tag on the roof", "屋根のあたりの「塗装」の札"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "steps": [
            {"text": ("Open the Parts screen and click the Paint tag near the roof.", "パーツの画面を開き、屋根のあたりにある「塗装」の札を押します。"),
             "shot": ("play-paint-tag", ("The Paint tag selected (yellow)", "「塗装」の札を選んだところ（黄色）"))},
            {"text": ("Click a colour tile at the bottom. The car changes at once.", "下に並んだ色のタイルを押します。車の色がその場で変わります。"),
             "sub": ("The Sports Coupe comes in blue, red, black, white, silver and yellow.", "スポーツクーペの色は、ブルー・レッド・ブラック・ホワイト・シルバー・イエローの 6 つです。"),
             "shot": ("play-paint-tiles", ("The colour tiles", "色のタイル"))},
        ],
        "facts": [
            (("It stays with the car", "車と一緒に残る"), ("Picking the car up keeps its colour.", "車を回収しても、色は残ります。")),
            (("Not part of presets", "プリセットには入らない"), ("Loading a setup preset never changes the colour.", "セッティングのプリセットを読み込んでも、色は変わりません。")),
        ],
    },
    {
        "id": "plate",
        "title": ("Licence plates", "ナンバープレート"),
        "what": ("Choose a plate style, type your own text, and pick where it is mounted.",
                 "プレートの様式を選び、好きな字を打ち、付ける位置を決めます。"),
        "open": [("key", "G"), ("where", ("Parts", "パーツ")), ("where", ("the Plate tag", "「ナンバー」の札"))],
        "cond": ("While driving the car", "車を運転しているとき"),
        "steps": [
            {"text": ("Click the Plate tag and choose a style from the tiles.", "「ナンバー」の札を押し、タイルから様式を選びます。"),
             "shot": ("play-plate", ("The plate rows above the tiles", "タイルの上に並んだナンバーの行"))},
            {"text": ("Type into the boxes above the tiles.", "タイルの上に並んだ欄に、字を打ちます。"),
             "sub": ("The plate on the car changes as you type.", "打った字は、その場で車のプレートに出ます。")},
            {"text": ("Use the Front and Rear buttons to choose where the plate sits, or to leave it off.",
                      "「前」と「後ろ」のボタンで、付ける位置を選びます。「付けない」も選べます。")},
        ],
        "tables": [{
            "title": ("STYLES", "様式と打てる欄"),
            "head": [("Style", "様式"), ("Boxes", "打てる欄")],
            "rows": [
                (("Japan (private, kei, commercial)", "日本（自家用・軽・事業用）"), ("Region, class number, kana, serial number", "地名、分類番号、かな、一連番号")),
                (("EU", "EU"), ("Country code, main text", "国名コード、本文")),
                (("UK", "UK"), ("Main text", "本文")),
                (("US", "US"), ("Top line, main text, bottom line", "上の字、本文、下の字")),
            ],
        }],
        "facts": [
            (("It stays with the car", "車と一緒に残る"), ("Picking the car up keeps the plate and its text.", "車を回収しても、プレートと字は残ります。")),
            (("Not part of presets", "プリセットには入らない"), ("Loading a setup preset never changes the plate.", "セッティングのプリセットを読み込んでも、ナンバーは変わりません。")),
        ],
    },
    {
        "id": "rules",
        "title": ("When a part is refused", "部品を換えられないとき"),
        "what": ("During a race, or while you run a time attack class, parts that break the rules are not fitted.",
                 "レース中と、タイムアタックでクラスを選んでいる間は、決まりの外になる部品は付きません。"),
        "tables": [{
            "title": ("WHEN THE RULES APPLY", "決まりが掛かるとき"),
            "head": [("When", "いつ"), ("Whose rules", "どの決まり")],
            "rows": [
                (("From entering a race until the results", "レースにエントリーしてから、結果が出るまで"), ("That race's rules", "そのレースの決まり")),
                (("While a class is chosen for time attack", "タイムアタックでクラスを選んでいる間"), ("That class's rules", "そのクラスの決まり")),
            ],
        }],
        "facts": [
            (("Spectators are free", "観戦中は掛からない"), ("The rules apply only while you are entered or running a class.", "決まりが掛かるのは、エントリーしている間とクラスで走っている間だけです。")),
        ],
    },
]

CHAPTERS = [
    {"file": "play-ride.html", "tab": ("Ride", "乗る・走る"), "title": ("Get in, drive, put it away", "乗る・走る・しまう"),
     "sub": ("Getting a car, getting in, your first drive, and putting the car away with its setup.",
             "車を出す、乗る、最初の運転、そしてセッティングごと車をしまうまで。"), "units": RIDE},
    {"file": "play-drive.html", "tab": ("Driving", "運転"), "title": ("Driving", "運転"),
     "sub": ("Automatic and manual, the handbrake, driving aids, surfaces, and how to read the gauges.",
             "AT と MT、サイドブレーキ、運転補助、路面、メーターの読み方。"), "units": DRIVE},
    {"file": "play-setup.html", "tab": ("Setup", "セッティング"), "title": ("Setup", "セッティング"),
     "sub": ("What each setting does, fixes by symptom, and presets.", "各項目が何に効くか、症状からの直し方、プリセット。"), "units": SETUP},
    {"file": "play-parts.html", "tab": ("Parts &amp; looks", "パーツと見た目"), "title": ("Parts and looks", "パーツと見た目"),
     "sub": ("Swap tyres, turbos and wings, and make the car yours with wheels, paint and plates. All of it happens on one screen, while you sit in the car.",
             "タイヤやターボ、ウイングを付け替え、ホイール・塗装・ナンバーで自分の車に仕上げます。どれも、車に乗ったまま 1 つの画面でできます。"), "units": PARTS},
    {"file": "play-view.html", "tab": ("UI/HUD", "UI/HUD"), "title": ("UI/HUD", "UI/HUD"),
     "sub": ("Headlights, camera modes, mirrors, gauges, the minimap, smoke and sound.", "ヘッドライト、カメラ、ミラー、メーター、ミニマップ、煙、音。"), "units": VIEW},
    {"file": "play-controller.html", "tab": ("Controllers", "コントローラ"), "title": ("Controllers and wheels", "コントローラとハンコン"),
     "sub": ("Binding a gamepad or a steering wheel, force feedback and the clutch pedal.", "パッドやハンコンの割り当て、フォースフィードバック、クラッチペダル。"), "units": CONTROLLER},
    {"file": "play-race.html", "tab": ("Racing", "レース"), "title": ("Time attack and races", "タイムアタックとレース"),
     "sub": ("Timing laps, ghosts, classes, and joining or hosting a race.", "計測、ゴースト、クラス、レースへの参加と主催。"), "units": RACE, "intro": RACE_INTRO},
    {"file": "play-shaders.html", "tab": ("Shaders", "シェーダー"), "title": ("Shader packs", "シェーダーパック"),
     "sub": ("Tested combinations, what changes with a pack, and the settings for packs.", "確かめた組み合わせ、シェーダーで変わるところ、パック用の設定。"), "units": SHADERS},
    {"file": "play-help.html", "tab": ("Help", "困ったとき"), "title": ("Troubleshooting", "困ったとき"),
     "sub": ("Performance, controllers and servers.", "重いとき、コントローラ、サーバー。"), "units": HELP},
    {"file": "play-server.html", "tab": ("Servers", "サーバー"), "title": ("For server owners", "サーバーを開く人へ"),
     "sub": ("Building courses, collision rules, minimap roads and server settings.", "コースの作り方、当たり判定、ミニマップの道路、サーバーの設定。"), "units": SERVER},
]
