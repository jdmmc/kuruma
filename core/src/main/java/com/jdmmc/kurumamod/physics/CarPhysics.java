package com.jdmmc.kurumamod.physics;

/**
 * 車両の運動を解く。
 *
 * <p>Minecraft のクラスには一切依存しない。状態を持たない静的メソッドなので、
 * ゲームを起動せずに {@link #step} を回して挙動を観察できる。地形の情報は
 * {@link GroundContact} を通して外から与える。</p>
 *
 * <p>1 ステップの流れ:</p>
 * <ol>
 *   <li>{@link #updateSteering} … 入力から前輪の切れ角を決める</li>
 *   <li>{@link #updateDrivetrain} … エンジン回転数・変速・駆動トルクを決める</li>
 *   <li>{@link #computeTireForces} … 各輪のスリップ角と接地荷重からタイヤが出す力を求める</li>
 *   <li>{@link #updateSuspension} … バネとダンパー、それにタイヤの力による荷重移動を解く</li>
 *   <li>{@link #updateChassisMotion} … 車体の速度と向きを進める</li>
 * </ol>
 *
 * <p>タイヤの力は 1 ステップ前の接地荷重を使う。荷重とタイヤ力は互いに依存しているので
 * どこかで 1 ステップぶんずらす必要があり、刻みが 12.5ms なら実用上問題にならない。</p>
 *
 * <p>今後分解していく余地:</p>
 * <ul>
 *   <li>クラッチもトルクコンバータも無く、エンジンと駆動輪はギア比で直結。
 *       発進時はエンジン回転数をアイドルで下支えすることで代用している</li>
 *   <li>ブレーキはまだ減速度指定（{@code brakeDecel}）</li>
 * </ul>
 */
public final class CarPhysics {

    /** 重力加速度 [m/s^2]。Minecraft の落下加速度ではなく現実の値を使う。 */
    public static final double GRAVITY = 9.81;

    // 以下の 3 つは車の性格ではなく数値計算の都合で決まる値なので、諸元にしない

    /** 滑り率・スリップ角を求めるときの分母の下限 [m/s]。低速で発散させないための下駄 */
    public static final double SLIP_REFERENCE_SPEED = 2.0;

    /** この速度以下では運動学モデルへ寄せる [m/s] */
    private static final double LOW_SPEED_BLEND_SPEED = 3.0;

    /** これ以下の速さは「停止している」とみなす [m/s] */
    private static final double STOP_THRESHOLD = 0.3;

    /** H シフターでバックに入れられる前向きの速さの上限 [m/s]（約 7km/h。止まりかけ） */
    private static final double REVERSE_ENGAGE_SPEED = 2.0;
    /**
     * 回転の上限の手前で駆動を絞り始める幅 [rpm]（{@link #limitedTorque}）。<b>自動の変速点（レブの
     * {@code UPSHIFT_CEILING}）より上だけで絞る</b>——広げると、上がる直前に駆動を削って前進の加速が遅くなる
     * （250 だと 0-100 km/h が 0.06 秒遅れた）。
     */
    private static final double REV_LIMIT_BAND = 100.0;
    /** 後退のときの回転の上限（レブリミットに対する割合）。初期の車で約 3,150 rpm・26 km/h。 */
    private static final double REVERSE_RPM_SHARE = 0.45;

    /**
     * 1 輪が受け持つ荷重の上限（停車時荷重の何倍か）。
     *
     * <p>高所からの落下でバネが一気に縮むと、1 ステップぶんの力が現実離れした大きさになり
     * 数値が発散する。物理的な意味はない安全弁。</p>
     */
    private static final double MAX_LOAD_FACTOR = 8.0;

    /** 滑り率の上限。空転もロックもこの範囲に抑えて、数値が飛ぶのを防ぐ。 */
    private static final double MAX_SLIP_RATIO = 3.0;

    /**
     * 荷重移動に使う横加速度の上限 [G]。
     *
     * <p>タイヤが出せるのはせいぜい摩擦係数ぶんなので、これを超える値が出たら
     * 衝突などで速度が飛んだということ。物理的な意味はない安全弁で、
     * 入れておかないとその 1 ティックのモーメントで車体が横転する。</p>
     */
    private static final double MAX_LATERAL_G = 2.5;

    /** 低速で運動学モデルへ寄せる速さ [1/s]。大きいほど強く引き戻す。 */
    private static final double KINEMATIC_RELAXATION_RATE = 20.0;
    /**
     * 低速の運動学的な旋回で使う切れ角の上限 [rad]。{@code tan δ} は 90 度で発散し、
     * 最大切れ角を 90 度にすると歩くほどの速さで毎秒何回転もするヨー角速度へ寄せてしまう。
     * これより深い角度は、タイヤの横力が決める動きに任せる。
     */
    private static final double KINEMATIC_STEER_LIMIT = Math.toRadians(65.0);

    /**
     * トラクションコントロールの効きの強さ。滑り率の超過ぶんに掛けてアクセルを絞る。
     *
     * <p>超過はピーク滑り率で割った尺度で測る（{@code aidSlipScale}）。比例なので閾値の上に
     * 居座る量はこのゲインで決まり、3 だとピークをかなり越える。ピークを越えると落ちる
     * タイヤ（{@code tireFalloff} 0.3）では、後輪駆動の舵＋全開が舗装で車体スリップ角 50〜56 度
     * （スピン）になった。10 で 17〜24 度に収まり、0-100 は舗装 5.35→5.36 秒。</p>
     */
    private static final double TRACTION_CONTROL_GAIN = 10.0;
    /** トラクションコントロールの応答の速さ [1/s]。速すぎると振動する。 */
    private static final double TRACTION_CONTROL_RATE = 30.0;
    /**
     * ブレーキ LSD が空転輪を抑える目標。TCS の閾値に対する割合。
     *
     * <p>TCS（エンジンを絞る）より<b>手前</b>に置く。片輪だけの空転はブレーキで外輪へ回し、
     * 両輪とも空転したときだけエンジンを絞る、という順にするため。</p>
     */
    private static final double TRACTION_BRAKE_TARGET = 0.8;
    /** ブレーキ LSD の応答の速さ [1/s]。ブレーキの油圧が立ち上がる遅れ。 */
    private static final double TRACTION_BRAKE_RATE = 20.0;
    /** ブレーキ LSD が反対側の輪へ回すとき、その輪の摩擦円のどこまで使わせるか */
    private static final double TRACTION_SPARE_GRIP = 0.9;

    /**
     * ABS がブレーキを緩める速さ [1/s]。滑り率が閾値をピーク滑り率 1 つぶん超えているとき、
     * 1 秒あたりに緩める割合。<b>積分で効かせる</b>（{@link #modulateAxle}）。
     */
    private static final double ABS_INTEGRAL_RATE = 10.0;

    /** 舵を切っているときに ABS が許す、縦横を合わせた滑りの深さ（ピークの何倍か）。{@link #absExcess} */
    private static final double ABS_CORNER_TARGET = 1.2;
    /** 舵を切っているときでも縦に残す滑りの深さ（ピークの何倍か）。これより先は横がどれだけ立っていても緩めない */
    private static final double ABS_CORNER_FLOOR = 0.5;
    /** スリップ角がピーク角のこの倍数に立つまでかけて、直進の閾値から舵を切っているときの閾値へ移す */
    private static final double ABS_CORNER_BLEND = 0.2;

    /**
     * 後輪がピーク角をピーク角のこの倍数ぶん越えたところで、曲がる側の舵を戻しきる（{@link #rearUnwind}）。
     * S15・100km/h・惰性で右いっぱい（3 秒後の β）: 無し -40°、1.0 で -31°（間に合わない）、<b>0.5 で -2.6° に落ち着く</b>。
     * 0.5 でも 50m 走ったところの進む向きは 37.0° → 34.8° とほとんど変わらない（車体が流れなくなるだけ）
     */
    private static final double REAR_UNWIND_RANGE = 0.5;
    /** 後ろが出たときの舵の戻しを効かせ始める速さ [m/s]。この 2 倍で効ききる */
    private static final double REAR_UNWIND_SPEED = 5.0;

    /**
     * 縦にグリップを使いきっていても、横へ回せるぶんとして残す割合。
     *
     * <p>0 にすると全制動中に舵が完全に死ぬ。実車の ABS が目指すのは
     * 「ロックさせずに操舵性を残すこと」なので、それに倣って確保しておく。</p>
     */
    private static final double MIN_STEERING_GRIP = 0.45;

    /**
     * アクセルを踏んでいるとき、駆動軸の摩擦円のうち駆動のために舵の上限から空けておく割合。
     *
     * <p>大きいほど踏んだときに舵が戻って加速し、小さいほど曲がり続ける。FR・60km/h から
     * 右いっぱい＋全開（2 秒）で、0（入れる前）は縦 +0.03G・向き 66°、0.6 で +0.19G・50°、
     * <b>0.7 で +0.23G・44°</b>、0.8 で +0.28G・37°、1.0 で +0.34G・29°。0.7 は手で舵を
     * 上限の 8 割へ戻したとき（+0.22G・46°）とほぼ同じで、ドライバーが踏みながら戻す量に当たる。
     * 舵を限界まで切りたければアクセルを抜けばよい。</p>
     */
    private static final double DRIVE_RESERVE = 0.7;
    /**
     * 舵の上限を決めるとき、ブレーキの減速のうち「縦に使っている」と数える割合（低速のとき）。
     *
     * <p><b>全部数えると、ブレーキしながら曲がれない。</b>舵の上限は「縦に使っているぶんを摩擦円から引いた残り」で
     * 前輪のスリップ角を決めるので、フルブレーキの減速（0.67G）を全部引くと前輪はピークの 0.65 倍までしか切れない。
     * スリップ角が浅いと ABS も縦を緩めない（{@link #absExcess} は横の深さを見て閾値を下げる）ので、力は縦を向いたまま
     * 釣り合う（S15・キーボードでフルブレーキ＋右いっぱい、1 秒で 60km/h 20.6°・100km/h 14.4°。惰性なら 26.4°・21.2°）。
     * 2026-11-21、ユーザーの「ブレーキ中の曲がりが足りない」から。ハンコンの直結はこの上限を通らない。</p>
     *
     * <p><b>高速では全部数えたまま（{@link #brakeSteerShare}）。</b>どの速さでも半分にすると、止まるまで制動＋右いっぱいで
     * 140km/h 以上が回った（μ 1.0/0.6/0.3 × 60〜180km/h × フル・半分の 42 通りで、2.1.0 からある 3 件に加えて新たに
     * 舗装・濡れ・氷の 140km/h のフル）。60km/h まで半分、120km/h で全部へ戻すと、回るのは 2.1.0 と同じ 3 件だけ
     * （舗装・ブレーキ半分・140km/h 以上）で、1 秒の向きは 60km/h 26.4°・80km/h 20.1°・100km/h 17.5°・120km/h 14.2°
     * （前 20.6・15.3・14.4・12.9°）。直進の制動距離は変わらない（舵を切っていなければ効かない）。</p>
     */
    private static final double BRAKE_STEER_SHARE = 0.5;
    /** ブレーキの減速を {@link #BRAKE_STEER_SHARE} だけ数える上限の速さ [m/s]（60km/h）。 */
    private static final double BRAKE_SHARE_LOW = 60.0 / 3.6;
    /** ブレーキの減速を全部数える速さ [m/s]（120km/h）。間はつなぐ。 */
    private static final double BRAKE_SHARE_HIGH = 120.0 / 3.6;

    /** その速さで、舵の上限にブレーキの減速をどれだけ数えるか。 */
    private static double brakeSteerShare(double speed) {
        double t = clamp01((speed - BRAKE_SHARE_LOW) / (BRAKE_SHARE_HIGH - BRAKE_SHARE_LOW));
        return BRAKE_STEER_SHARE + (1.0 - BRAKE_STEER_SHARE) * t;
    }

    /**
     * 舵の変化率の基準にする範囲の下限。最大切れ角に対する割合。
     *
     * <p>変化率は「いま使える切れ角の範囲」を基準にするので、範囲が 0 に近づくと
     * 舵がまったく動かなくなる。氷の上のように上限が 0.3 度まで絞られる場面のための下限。</p>
     */
    private static final double MIN_STEER_SPAN = 0.02;

    /**
     * クラッチを切りきるまでの時間 [s]。速くてよい——切るのは踏むだけなので。
     *
     * <p>0 にすると駆動トルクが 1 ティックで断続するので、<b>変速を 0/1 で
     * 切り替えてはいけない</b>のと同じ理由で有限にしてある（{@link #shiftEngagement} 参照）。</p>
     */
    private static final double CLUTCH_RELEASE_SECONDS = 0.08;

    /** ミートポイントの中心の既定値（遊びの 5% を除いた踏み込み量 0..1）。J の画面で変えられる。 */
    public static final double DEFAULT_CLUTCH_BITE = 0.50;
    /** ミートポイントの幅の既定値（踏み込み量）。この幅の中だけで繋がる。 */
    public static final double DEFAULT_CLUTCH_BITE_WIDTH = 0.35;

    /**
     * クラッチペダルのミートポイント。踏み込み量がこれより浅ければ繋がりきっている。
     *
     * <p>以前はペダルの位置をそのまま繋がり具合にしていたので、踏み込みの全体に少しずつ繋がりが散って
     * <b>どこで繋がるのか分からなかった</b>（ハンコンで乗った人に「クラッチの感じが違う」と言われた）。
     * 実車は手前が遊びで、中ほどの狭い幅で一気に繋がる。</p>
     *
     * <p><b>運転者の手元の好み</b>（ペダルの踏みしろは機種で違う）なので諸元ではなく、クライアントが
     * {@link #setClutchBite} で置く。物理を解くのは運転しているクライアントだけなので、ここに置いてよい。</p>
     */
    private static volatile double clutchBiteEngaged = DEFAULT_CLUTCH_BITE - DEFAULT_CLUTCH_BITE_WIDTH / 2.0;
    /** これより深く踏めば切れきっている。{@link #clutchBiteEngaged} からここまでが繋がる幅。 */
    private static volatile double clutchBiteOpen = DEFAULT_CLUTCH_BITE + DEFAULT_CLUTCH_BITE_WIDTH / 2.0;

    /**
     * クラッチペダルのミートポイントを置く。
     *
     * @param center 繋がる幅の中心（踏み込み量 0..1）
     * @param width  繋がる幅（踏み込み量）。両端は 0..1 に収める
     */
    public static void setClutchBite(double center, double width) {
        double half = Math.max(0.005, width / 2.0);
        double engaged = clamp01(center - half);
        double open = clamp01(center + half);
        if (open - engaged < 0.01) {
            // 端に寄せきったときでも幅が 0 にならないように
            if (open >= 1.0) {
                engaged = 0.99;
            } else {
                open = engaged + 0.01;
            }
        }
        clutchBiteEngaged = engaged;
        clutchBiteOpen = open;
    }

    /**
     * H シフターとクラッチペダルで変速するとき、段に入るクラッチの繋がり具合の上限（{@link CarState#clutch}）。
     * ミートポイントの幅の中ほどより奥（既定で踏み込み 6 割弱）まで踏めば届く。実車より甘めにしてある——ペダルの
     * 奥まで踏み切らないと入らないと、届いていないことに気づけないまま「入らない」になるため。
     */
    private static final double PEDAL_SHIFT_CLUTCH = 0.3;

    /**
     * クラッチペダルで段に入れたあと、回転合わせが回転を保つ時間の上限 [s]。踏んだまま惰性で走っている間ずっと
     * 車輪の回転に貼り付けておくと、切っているのに回転計と排気音が車速に付いてくる。繋ぐまでの普通の間（0.2〜0.5 秒）は覆う。
     */
    private static final double REV_MATCH_HOLD_SECONDS = 1.0;

    /**
     * クラッチを繋ぎきるまでの時間 [s]。<b>切るときよりずっと遅くすること。</b>
     *
     * <p>ここが速いと、空吹かししたエンジンが車輪の回転へ<b>一瞬で引き戻される</b>。
     * 実測で 0.12 秒だと 1 ティック（12.5ms）に 1001rpm 落ち、回転計も排気音も跳ねる。
     * 0.30 秒にすると 1 ティックあたり 369rpm まで下がる。</p>
     *
     * <p>これは<b>ペダルを戻す速さ</b>で、{@link #CLUTCH_CAPACITY} に掛かる。
     * 速くすると滑りの区間が短くなり、蹴りが乱暴になる。</p>
     */
    private static final double CLUTCH_ENGAGE_SECONDS = 0.30;

    /**
     * クラッチが伝えられるトルクの上限。最大トルクの何倍か。
     *
     * <p>実車の乾式単板クラッチは最大トルクの 1.3〜2 倍で切られる（それ以下だと登坂で滑り、
     * 大きすぎると繋いだ瞬間が乱暴になる）。<b>諸元として持たない</b>——最大トルクが決まれば
     * 決まってしまう値なので（[他の諸元から決まる値]の考え方）。</p>
     *
     * <p>ここで頭打ちになるぶんが<b>クラッチの滑り</b>。回転差を 1 ティックで埋めきれない
     * ときは埋めきれないままエンジンが回り続ける。</p>
     */
    private static final double CLUTCH_CAPACITY = 1.6;

    /**
     * クラッチが直結したと見なす回転差 [rpm]。
     *
     * <p>滑っている間はトルクで繋ぐが、回転が揃ったら<b>直結の解きかたへ戻す</b>
     * （エンジンの慣性を車輪側へ換算する {@link #effectiveWheelInertia} の経路）。
     * そうしないと、普通に走っている間ずっと滑りクラッチを解くことになり、
     * <b>加速も変速も今までと変わってしまう</b>。</p>
     *
     * <p>切り替わる瞬間に伝達トルクが {@code engineInertia * 差 / dt} だけ跳ねるので、
     * 小さくすること。10rpm なら 2 速で 0.5m/s² 相当。</p>
     */
    private static final double CLUTCH_LOCK_RPM = 10.0;
    /**
     * 繋がり先が動いているときに {@link #CLUTCH_LOCK_RPM} へ足してよい遅れの上限 [rpm]。
     *
     * <p>40 だと、既定の車の 2 速の全開（遅れ 56rpm）で直結に戻れず、変速のあと滑ったまま走り続けた
     * （回転合わせ「あり」の変速もクラッチで抜き差しするようにして見つかった）。1 速の全開でも届くよう 100。</p>
     */
    private static final double CLUTCH_LOCK_LAG_RPM = 100.0;

    /**
     * 繋がりきったクラッチが回転を揃えるのにかける時間 [s]。
     *
     * <p>1 ティックで揃えようとすると必ず少し行き過ぎ、次のティックで逆向きのトルクが出る。
     * 実測で伝達トルクが 560 → -93 → 308 → -27 と<b>符号を振りながら減衰した</b>。
     * 数ティックかけて揃えれば出ない。ここは「揃うまでの時間」であって
     * {@link #CLUTCH_ENGAGE_SECONDS}（ペダルを戻す時間）とは別。</p>
     */
    private static final double CLUTCH_SYNC_SECONDS = 0.05;

    /**
     * 変速時間のうち、駆動系を抜く／繋ぐのに使う割合（前後それぞれ）。
     *
     * <p>0 にすると 0/1 の切り替えに戻り、コーナー中の変速で横グリップが段差になる。
     * 0.5 まで上げると駆動が 0 になる瞬間が消えて、変速そのものが感じられなくなる。</p>
     */
    private static final double SHIFT_RAMP = 0.35;

    /**
     * 発進でエンジンが回り込む回転数（ストール回転）。最大トルク回転数に対する割合。
     *
     * <p>実車のトルクコンバータは最大トルク回転数の 5〜7 割で止まる（2000〜3000rpm）。
     * <b>諸元として持たない</b>——トルク曲線が決まれば決まってしまう値なので。</p>
     */
    private static final double STALL_FRACTION = 0.6;
    /** ストール回転の下限。アイドルに対する倍率。最大トルク回転数の低い車でも滑らせる幅を残す */
    private static final double MIN_STALL_OVER_IDLE = 1.5;
    /**
     * 止まった状態からのトルクの増幅（トルク比）。AT だけ。実車のトルクコンバータは 1.8〜2.2。
     *
     * <p>MT は 1（自動で繋ぐ滑りクラッチ）。クラッチ板は滑ってもトルクを増やさない。</p>
     */
    private static final double STALL_TORQUE_RATIO = 2.0;
    /** トルク比が 1 まで下がりきる速度比（カップリング点）。駆動側の回転 ÷ エンジン回転 */
    private static final double COUPLING_SPEED_RATIO = 0.85;
    /** 速度比がここまで来たら直結へ移る（ロックアップ） */
    private static final double LOCKUP_SPEED_RATIO = 0.9;
    /**
     * 直結を外す駆動側の回転。アイドルに対する割合。
     *
     * <p>{@link #LOCKUP_SPEED_RATIO} より下に置いて幅を持たせる。同じ値だと境目で
     * 直結と滑りを毎ティック行き来する。</p>
     */
    private static final double UNLOCK_SPEED_RATIO = 0.8;
    /**
     * 車輪から切り離されたエンジンが、アクセルを離してアイドルへ戻る速さ（時定数）[s]。
     *
     * <p>エンジンブレーキ（{@link #engineBrakeTorque}）はアイドルで 0 へ落としてあるので、
     * アイドルの近くではほとんど効かない。直結中は車輪が回転を決めるので困らないが、切り離されている間は
     * それしか止めるものが無く、<b>時定数が 18 秒になって回転計が 1000rpm 前後に何秒も残った</b>。
     * 実車は空ぶかしから 1 秒足らずでアイドルへ戻る（内部の摩擦とポンプ損失）。</p>
     *
     * <p><b>切り離されている間だけ</b>掛ける。直結中のエンジンブレーキ（減速の効き）は変えない。</p>
     *
     * <p><b>エンジンブレーキにさらに足す減速なので、強くしすぎないこと。</b>エンジンブレーキの形を直した
     * （アイドルの少し上でも 35% 効く）あとも 0.35 秒のままにしていたら、合わせてレブから 1500rpm まで 0.57 秒、
     * 毎秒 18,000rpm で落ちていた。クラッチを踏んで 0.25 秒で変速すると次の段の回転を下回り、煽ってもすぐ落ちるので
     * ヒール＆トゥの間合いが狭かった（ハンコンで乗った人の指摘）。1.0 秒でレブから 1500rpm まで 1.1 秒、
     * 6900rpm で切って 0.25 秒後に 4890rpm（2→3 の 3 速の回転 4520 より上）。エンジンブレーキだけなら 2.4 秒。</p>
     */
    private static final double FREE_REV_SPINDOWN_SECONDS = 1.0;
    /**
     * クラッチペダルで段に入れたとき、回転合わせ（{@link CarSpec#isRevMatching}）が回転を寄せる速さ（時定数）[s]。
     *
     * <p>以前は入った刻みで回転を代入していて、回転計と排気音が 1 刻みで 1700rpm 飛んだ。実車のブリッピングと同じく
     * エンジンが吹け上がるのに時間をかける（0.15 秒で 95%）。寄せきる前に繋げば、合っていないぶんだけ揺れる。</p>
     */
    private static final double REV_MATCH_SECONDS = 0.05;
    /** 回りすぎる段へ落としたと見なす、レッドラインに対する倍率（直結中もこのくらいは出る） */
    private static final double OVER_REV_MARGIN = 1.01;
    /**
     * エンジンブレーキのうち、低い回転でも残るぶん（レブリミットでの値に対する割合）。
     * 実車の摩擦とポンプ損失は、アイドル付近でもレブリミットの 3〜4 割ある。
     */
    private static final double ENGINE_BRAKE_IDLE_SHARE = 0.35;
    /** エンジンブレーキをアイドルで 0 へ落とす幅 [rpm] */
    private static final double ENGINE_BRAKE_FADE_RPM = 300.0;

    private CarPhysics() {
    }

    /** タイヤが路面へ出す力の合計。車体基準で、縦は前が正・横は右が正。 */
    private record TireForces(double longitudinal, double lateral, double yawMoment) {

        static final TireForces NONE = new TireForces(0.0, 0.0, 0.0);
    }

    /**
     * 状態を dt 秒だけ進める。
     *
     * @param spec    車両諸元
     * @param state   書き換えられる状態
     * @param contact 各輪の直下にある接地面の高さ
     * @param dt      刻み幅 [s]
     * @param input   運転操作
     */
    public static void step(CarSpec spec, CarState state, GroundContact contact, double dt, CarInput input) {
        updateSteering(spec, state, contact, dt, input);
        updatePedals(spec, state, dt, input);
        updateDrivetrain(spec, state, contact, dt, input);
        TireForces forces = computeTireForces(spec, state, contact, input, dt);
        updateSuspension(spec, state, contact, forces, dt);
        dampTumbling(spec, state, dt);
        rightOverturned(state, dt);

        double lateralSpeedBefore = state.lateralSpeed;
        double forwardSpeedBefore = state.forwardSpeed;
        double yawRateBefore = state.yawRate;
        updateVelocities(spec, state, contact, forces, dt, input);
        // 向きを進めるのはヨー角速度が確定した後。低速補正の前に積分すると、
        // 停止中にハンドルを切っただけで車が回ってしまう
        blendToKinematicAtLowSpeed(spec, state, dt);
        // 低速補正まで済んだ「実際に生じた」横加速度を残す。次のステップの荷重移動が使う。
        // 衝突などで速度が飛んだときに車体が横転しないよう、タイヤが出しうる範囲に収める
        double lateralAcceleration =
                (state.lateralSpeed - lateralSpeedBefore) / dt + state.forwardSpeed * state.yawRate;
        double limit = MAX_LATERAL_G * GRAVITY;
        state.lateralAcceleration = Math.max(-limit, Math.min(limit, lateralAcceleration));

        // 縦も車体が回っているぶんを引く（横の + 前進速度×ヨー と対）。d(前進速度)/dt だけだと、
        // 横滑りしている車では向きが回るだけで前進速度が減り、減速していないのに減速して見える
        // （惰性で β 33° のとき -0.77G、実際はほぼ 0）
        double longitudinalAcceleration = (state.forwardSpeed - forwardSpeedBefore) / dt
                - state.lateralSpeed * state.yawRate;
        state.longitudinalAcceleration =
                Math.max(-limit, Math.min(limit, longitudinalAcceleration));
        // ヨー角加速度も同じく低速補正の後で取る。上限は「重心から軸までの距離で
        // 横加速度の上限を出せる」ところに置く（衝突で角速度が飛んだときの安全弁）
        double yawLimit = limit / Math.max(spec.wheelBase() * 0.5, 0.1);
        state.yawAcceleration = Math.max(-yawLimit,
                Math.min(yawLimit, (state.yawRate - yawRateBefore) / dt));

        state.yaw = wrapAngle(state.yaw + state.yawRate * dt);
    }

    // ------------------------------------------------------------------
    // ステアリング
    // ------------------------------------------------------------------

    /**
     * 前輪の切れ角。入力が 0/100 なので即座に上限まで振り切る。
     *
     * <p>上限は最大切れ角そのものではなく、<b>前輪のスリップ角がピーク × 余裕を越えない角度</b>で
     * 頭打ちにする。100km/h で 35 度も切れば前輪が滑るだけになり、走れたものではないため。
     * 実際のドライバーが、ハンドルが軽くなる（セルフアライニングトルクが抜ける）ところより
     * 先へは切らないのと同じ意味の運転補助。<b>前輪の角度で測るので、基準は前軸の進行方向</b>——
     * 振り出した車ではカウンターが自然に深く切れる。アナログ入力を入れる段になったら外してよい。</p>
     *
     * <p>以前は「グリップを使いきる定常旋回の切れ角」を車体の真正面から測り、
     * 立ち上がりの遅さを切り込みの上乗せ（{@code turnInLimit}）で補っていた。カウンター側まで
     * 同じ幅に閉じ込められ、振り出した車で当て舵が間に合わなかったので置き換えた。</p>
     */
    private static void updateSteering(CarSpec spec, CarState state, GroundContact contact,
                                       double dt, CarInput input) {
        if (input.analog() && input.directSteer()) {
            // ハンコンの直結。手元のハンドルの角度がそのままハンドルの角度（Assetto Corsa・BeamNG と同じ）。
            // 下の補助は<b>どれも掛けない</b>——ゲームの側で舵を動かすと、手元のハンドルは動かないので
            // 手の位置とタイヤの向きがずれる。切りすぎ・当て舵は運転者が手で決める
            state.steerAngle = Math.max(-1.0, Math.min(1.0, input.steerAxis())) * spec.maxSteerAngle();
            // パッドの扱いへ戻ったとき、基準のずれを持ち越さない
            state.steerFrame = 0.0;
            updateWheelSteer(spec, state);
            return;
        }
        double dir = input.analog()
                ? input.steerAxis()
                : (input.right() ? 1 : 0) - (input.left() ? 1 : 0);

        // 切れる範囲は「前輪のスリップ角がピーク × 余裕を越えない」ところまで。
        // <b>基準は車体の真正面ではなく、前軸が進んでいる方向</b>。実車のドライバーが切りすぎないのは、
        // 前輪がピークを越えるとセルフアライニングトルクが抜けてハンドルが軽くなるのを手で感じるからで、
        // その加減は車の向きではなく前輪が滑っている角度で決まる。
        // 車体基準にしていた頃は、振り出した車では<b>カウンターまで同じ幅に閉じ込められて回った</b>
        double max = spec.maxSteerAngle();
        double travel = selfAligningAngle(spec, state);
        double low = -max;
        double high = max;
        double speed = Math.abs(state.forwardSpeed);
        if (speed > 1.0) {
            // ロールステアとコンプライアンスステアで前輪がハンドルよりずれているぶん（前のステップの値）。
            // 蓋をするのは<b>タイヤの</b>角度なので、ハンドル側へ足し戻す
            Wheel probe = Wheel.FRONT_LEFT;
            double dynamic = state.wheelSteerAngle[probe.ordinal()] - spec.staticSteer(probe, state.steerAngle);
            double center = travel - dynamic;
            double width = peakFrontSlipAngle(spec, state, contact) * spec.steerGripMargin();
            // 低速では、滑らずに回れる幾何の角度のほうが大きい（車庫入れの小回り）。
            // 前軸の向きは車が回り出すまで付いてこないので、こちらは車体基準で下支えする
            double floor = Math.min(max, geometricSteer(spec, state, contact, speed));
            // 後ろが出たら、曲がる側（回っている向き）だけ舵を戻す。0 で今まで通り、1 で前輪の横力が 0 になる角度まで
            double rearSlip = rearSlipAngle(spec, state);
            double unwind = rearUnwind(spec, contact, rearSlip, speed);
            double highUnwind = rearSlip < 0.0 ? unwind : 0.0;
            double lowUnwind = rearSlip > 0.0 ? unwind : 0.0;
            high = Math.min(max, Math.max(floor * (1.0 - highUnwind), center + width * (1.0 - highUnwind)));
            low = Math.max(-max, Math.min(-floor * (1.0 - lowUnwind), center - width * (1.0 - lowUnwind)));
        }

        // カウンター中に切れる角度を、前軸の進む向き ± visualSlipLimit に収める。
        // 中心を自動カウンターの角度（進む向き × 強さ 0.84）にすると進む向きより内側へずれ、
        // 滑りを止める外側の余地が深い角度ほど無くなる（±15° でも drift 相当で 32 回中 13〜24 回スピン。
        // 進む向きを中心に ±5° なら 0 回）。
        // 止まりかけ（合成の速さ 2〜4m/s）では車庫入れの小回りを殺さないよう、窓を広げてつなぐ
        double counterWindow = spec.visualSlipLimit();
        double frame = 0.0;
        if (counterWindow > 0.0) {
            double groundSpeed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
            double fade = clamp01((groundSpeed - 2.0) / 2.0);
            fade = fade * fade * (3.0 - 2.0 * fade);
            if (fade > 0.0) {
                double base = Math.max(-max, Math.min(max, travel));
                frame = base * fade;
                double half = counterWindow + (1.0 - fade) * 2.0 * max;
                double windowLow = base - half;
                double windowHigh = base + half;
                // 窓と、グリップから決めた範囲が重ならなければ、窓の側を取る
                double newLow = Math.max(low, windowLow);
                double newHigh = Math.min(high, windowHigh);
                if (newLow > newHigh) {
                    newLow = Math.max(-max, windowLow);
                    newHigh = Math.min(max, windowHigh);
                }
                low = newLow;
                high = newHigh;
            }
        }

        // 舵を放している間は、前輪が自分から進行方向を向こうとする（セルフアライニングトルク）。
        // 直進していれば中立へ戻るだけだが、滑っているときはこれがそのままカウンターになる
        double target = dir > 0.0 ? high * dir : dir < 0.0 ? -low * dir : travel * spec.selfAligning();
        target = Math.max(low, Math.min(high, target));

        // 変化率の制限はアナログでもそのまま掛ける。<b>外すと横Gの立ち上がりが 41 G/s に達し、
        // 0/100 を直結していた頃と同じ「入れた瞬間にダートする」挙動に戻る</b>。
        // アナログで変わるのは上の target が棒の位置に比例することだけで、
        // 途中の角度を直接指示できるので、同じ制限でも操作は思いどおりになる
        // 変化率は基準（カウンター中は前軸の進む向き）からのずれに掛ける。基準が動けば舵も一緒に動く。
        // 絶対の角度に掛けると、窓を狭めたぶん舵の動きが遅くなり（±5° で毎秒 50°）、車が巻き込んで
        // 進む向きが毎秒 100° 以上動くと<b>カウンターが間に合わない</b>（外側の端へ届くまで平均 0.94 秒）
        double previous = state.steerAngle - state.steerFrame + frame;
        state.steerFrame = frame;
        boolean returning = Math.abs(target - frame) < Math.abs(previous - frame)
                || (target - frame) * (previous - frame) < 0.0;
        double seconds = returning ? spec.steerReturnSeconds() : spec.steerRateSeconds();
        // <b>基準にするのは最大切れ角ではなく、いま使える切れ角の範囲。</b>
        // 最大切れ角（35 度）を基準にすると 117 度/秒 ＝ 1 ティックで 5.85 度動くので、
        // 上限がそれより小さい速度域では<b>キーを 1 回叩いた時点で張り付き、制限が
        // まったく効かなくなる</b>（100km/h で 1 ティック 4.38 度に対し上限 4.41 度）。
        // 押している長さでアナログに操作できるという肝心の性質が、80km/h あたりから
        // 上では死んでいた。範囲を基準にすれば、どの速度でも同じだけ刻める
        double span = Math.max(high - low, 2.0 * max * MIN_STEER_SPAN) / 2.0;
        state.steerAngle = approach(previous, target, span, seconds, dt);

        // 速度が上がって範囲が狭まったときは、そちらには即座に従う
        state.steerAngle = Math.max(low, Math.min(high, state.steerAngle));

        updateWheelSteer(spec, state);
    }

    /**
     * ハンドルの角度から、各輪の実際の切れ角を決める（{@link CarState#wheelSteerAngle}）。
     *
     * <p>幾何で決まるぶん（アッカーマンとトー、{@link CarSpec#staticSteer}）に、
     * 走っている状態で決まるぶんを足す:</p>
     * <ul>
     *   <li><b>ロールステア</b> … 車体が傾くとリンクの形が変わってタイヤの向きが変わる。
     *       ロール角に比例</li>
     *   <li><b>コンプライアンスステア</b> … 横力でブッシュがたわんでタイヤの向きが変わる。
     *       軸の横力に比例</li>
     * </ul>
     * <p>どちらも係数が正ならアンダー側で、前輪は旋回の外へ、後輪は旋回の内へ（前輪と
     * 同じ向きへ）切れる。後輪が前輪と同じ向きに切れると、車はそのぶん曲がらなくなる。</p>
     *
     * <p><b>軸の横力はタイヤの力ではなく実際の運動から解く</b>（{@link #axleLateralForce}）。
     * 1 ステップ前の値になるが、ブッシュがたわむ速さを思えば遅れとして妥当で、
     * 切れ角 → 横力 → 切れ角の輪が同じステップの中で閉じないぶん安定する
     * （既定の諸元でループゲインは 0.1 程度）。</p>
     */
    private static void updateWheelSteer(CarSpec spec, CarState state) {
        double frontDynamic = 0.0;
        double rearDynamic = 0.0;
        if (spec.frontRollSteer() != 0.0 || spec.rearRollSteer() != 0.0
                || spec.frontComplianceSteer() != 0.0 || spec.rearComplianceSteer() != 0.0) {
            // 軸の横力を停車時の軸荷重で割った「その軸の横 G」。定常旋回ではどちらの軸も
            // 車の横 G と一致するので、係数の単位 [rad/G] がそのまま勾配になる
            double frontG = axleLateralForce(spec, state, true)
                    / (2.0 * spec.staticWheelLoad(Wheel.FRONT_LEFT));
            double rearG = axleLateralForce(spec, state, false)
                    / (2.0 * spec.staticWheelLoad(Wheel.REAR_LEFT));
            // 右旋回で横力は正（右向き）、ロールは負（外＝左が沈む）。
            // 前輪は左へ（負）、後輪は右へ（正）切れるのがアンダーの向き
            frontDynamic = -spec.frontComplianceSteer() * frontG + spec.frontRollSteer() * state.roll;
            rearDynamic = spec.rearComplianceSteer() * rearG - spec.rearRollSteer() * state.roll;
        }
        for (Wheel wheel : Wheel.VALUES) {
            state.wheelSteerAngle[wheel.ordinal()] = wheel.isFront()
                    ? spec.staticSteer(wheel, state.steerAngle) + frontDynamic
                    : spec.staticSteer(wheel, 0.0) + rearDynamic;
        }
    }

    /**
     * その軸が受け持っている横力 [N]。右向きが正。
     *
     * <p>タイヤの力ではなく<b>実際に生じた運動</b>から解く（{@code Ff + Fr = m·ay}、
     * {@code Ff·a − Fr·b = Iz·dr/dt}）。低速補正で打ち消した力が漏れないため。</p>
     */
    private static double axleLateralForce(CarSpec spec, CarState state, boolean front) {
        double toFront = spec.wheelForwardOffset(Wheel.FRONT_LEFT);  // 重心から前軸 a
        double toRear = -spec.wheelForwardOffset(Wheel.REAR_LEFT);   // 重心から後軸 b
        double inertial = spec.mass() * state.lateralAcceleration;
        double yaw = spec.yawInertia() * state.yawAcceleration;
        return front
                ? (inertial * toRear + yaw) / spec.wheelBase()
                : (inertial * toFront - yaw) / spec.wheelBase();
    }

    /**
     * 前輪が横力のピークを出すスリップ角 [rad]。
     *
     * <p>横へ回せるグリップ（摩擦円で縦に使っているぶんを引いた残り）を
     * コーナリングパワー係数で割ったもの。</p>
     */
    private static double peakFrontSlipAngle(CarSpec spec, CarState state, GroundContact contact) {
        // 縦に使っているぶんはダウンフォース込みのグリップと比べるが、ピークの角度そのものは
        // 荷重に依らない（グリップも横剛性も同じ荷重に比例する）ので、最後にそのぶん割り戻す
        double aero = spec.aeroGripFactor(Math.abs(state.forwardSpeed));
        double gripAccel = spec.tireFriction() * contact.frontGripScale() * GRAVITY * aero;
        double used = Math.min(gripAccel, longitudinalDemand(spec, state, gripAccel));
        double remaining = Math.sqrt(Math.max(0.0, gripAccel * gripAccel - used * used));
        double lateral = Math.max(gripAccel * MIN_STEERING_GRIP, remaining);
        return lateral / (GRAVITY * spec.effectiveCorneringStiffness() * aero);
    }

    /**
     * 舵の上限を決めるときに「縦に使っている」とみなす加速度の大きさ [m/s²]。
     * 実際の加速度と、アクセルで求めている駆動の加速度の大きいほう。
     *
     * <p><b>実際の加速度だけを見てはいけない。</b>舵が横のグリップを使いきると、後輪駆動では
     * 駆動力を足す余地が無いので TCS が絞り、加速度はほぼ 0 になる。すると縦は使っていない
     * ことになって舵の上限が下がらず、また横に使いきる——<b>全開なのに加速しない</b>ところで
     * 釣り合ってしまう（FR・60km/h から右いっぱい＋全開で縦 +0.03G。舵を上限の 8 割に戻すだけで
     * +0.22G 出る）。実際のドライバーは踏んだぶんだけ舵を戻して、後輪に駆動の余地を作る。</p>
     *
     * <p>求めている駆動は、いまの回転数でエンジンが出せる駆動力 × アクセル開度（TCS で絞る前）。
     * 後退中・ブレーキ中は見ない。どれだけ余地を取るかは {@link #DRIVE_RESERVE}。</p>
     *
     * <p><b>ブレーキで減速しているときは、実際の減速の {@link #brakeSteerShare} 倍</b>（60km/h まで半分、120km/h で全部）。</p>
     */
    private static double longitudinalDemand(CarSpec spec, CarState state, double gripAccel) {
        double actual = Math.abs(state.longitudinalAcceleration);
        // オートマの後退では S（brake）がアクセルで、後ろへの加速が負の加速度になる。ブレーキの減速ではない
        boolean reverseDrive = !spec.isManual() && state.gear == -1;
        if (state.brake > 0.0 && state.longitudinalAcceleration < 0.0 && !reverseDrive) {
            // ブレーキで減速しているぶんは、低速では半分だけ数える（brakeSteerShare）。全部数えると舵が浅いまま ABS も縦を譲らない
            return actual * brakeSteerShare(Math.abs(state.forwardSpeed));
        }
        if (state.gear < 1 || state.brake > 0.0 || state.throttle <= 0.0) {
            return actual;
        }
        double force = spec.engineTorque(state.engineRpm) * (1.0 + spec.turbo().boostGain() * state.boost)
                * spec.totalRatio(state.gear) * spec.drivetrainEfficiency() / spec.wheelRadius();
        double requested = force * state.throttle / spec.mass();
        // 駆動輪が支えている荷重の割合までしか、路面へ駆動力を伝えられない
        double drivenLoad = 0.0;
        double totalLoad = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            double load = spec.staticWheelLoad(wheel);
            totalLoad += load;
            if (spec.driveShare(wheel) > 0.0) {
                drivenLoad += load;
            }
        }
        double drivenShare = drivenLoad / Math.max(1e-6, totalLoad);
        // 駆動力は駆動軸だけが受け持つので、その軸の摩擦円で見る（後輪駆動なら後軸の荷重 44% で割る）。
        // 車全体の摩擦円で引くと、FR では余地を半分以下に見積もって +0.11G しか出なかった
        double demand = Math.min(requested / drivenShare, gripAccel) * DRIVE_RESERVE;
        return Math.max(actual, demand);
    }

    /**
     * タイヤが滑らずに（幾何だけで）グリップを使いきる旋回の切れ角 [rad]。{@code atan(L·a/v²)}。
     *
     * <p>低速の下支えにだけ使う。高速では前輪のスリップ角のほうが大きいので効かない。</p>
     */
    private static double geometricSteer(CarSpec spec, CarState state, GroundContact contact, double speed) {
        double gripAccel = spec.tireFriction() * contact.frontGripScale() * GRAVITY
                * spec.aeroGripFactor(speed);
        double used = Math.min(gripAccel, longitudinalDemand(spec, state, gripAccel));
        double remaining = Math.sqrt(Math.max(0.0, gripAccel * gripAccel - used * used));
        double lateral = Math.max(gripAccel * MIN_STEERING_GRIP, remaining);
        return Math.atan(spec.wheelBase() * lateral / (speed * speed));
    }

    /**
     * 前輪のスリップ角が 0 になる切れ角 [rad]。舵を放したときに前輪が向こうとする向き。
     *
     * <p>タイヤの接地面は、路面に引きずられて<b>自分が進んでいる方向へ向こうとする</b>。
     * これが自己復元（セルフアライニング）トルクで、直進していれば中立へ戻る力になり、
     * 滑っているときはカウンターステアそのものになる。実車のドライバーが滑った瞬間に
     * ハンドルを緩めるだけである程度立て直せるのはこの働きによる。</p>
     *
     * <p><b>向きを裏返すのは後退の段に入っているときだけ。</b>前後の速度の符号で裏返していた頃は、
     * 流しすぎて車体が真横を越え、後ろ向きに進み始めた瞬間に<b>フルカウンターが逆のフルロックへ
     * 跳んでいた</b>（drift プリセット・60km/h で振り出して放すと、左 65° から右 59° へ 0.2 秒で）。
     * 前進のつもりで回っている車の前軸が進む向きは真横の先へ連続して回っていくので、
     * 裏返さずに測れば同じ側のまま、後ろ向きに止まるにつれて中立へ戻る。</p>
     */
    private static double selfAligningAngle(CarSpec spec, CarState state) {
        // 前軸の位置での横方向の速度。車体が回っているぶんが乗る
        // （腕は重心から前軸まで。前が重いほど短くなる）
        double frontLateral = state.lateralSpeed
                + spec.wheelForwardOffset(Wheel.FRONT_LEFT) * state.yawRate;
        double reference = Math.max(Math.abs(state.forwardSpeed), SLIP_REFERENCE_SPEED);
        double angle = Math.atan2(frontLateral, reference);
        // バックしているときは前輪が引きずられる向きが逆になる
        return state.forwardSpeed < 0.0 && state.gear == -1 ? -angle : angle;
    }

    /** ペダルの踏み込み量を進める。 */
    /**
     * ペダルの踏み込み量。
     *
     * <p><b>アナログ入力には変化率の制限を掛けない。</b>制限はキーボードの 0/100 を
     * アナログに近づけるための細工なので、最初からアナログな入力に掛けると
     * <b>踏んだぶんだけ遅れて効く</b>ことになり、かえって操作しづらくなる。</p>
     */
    private static void updatePedals(CarSpec spec, CarState state, double dt, CarInput input) {
        // サイドブレーキ。アナログ（ハンコンのサイドレバー）は位置をそのまま、キーボードは
        // 効ききるまでの時間をかけて上げる。<b>放したら即座に抜く</b>——ロックした後輪を
        // 戻すのに遅れがあると、当て舵より先に車が回りきってしまう
        if (input.analog()) {
            // 遊びを置いて伸ばし直す（クラッチペダルと同じ）。引いているかどうかでクラッチを切り、センターデフと
            // ブレーキ LSD を止めるので、止まっているレバーの読みが 0 からわずかに浮いているだけで駆動が
            // 切れたままになった（軸 0.01 で全開にしても動かない）
            state.handbrake = Math.max(0.0, input.handbrakeAxis() - CarInput.AXIS_THRESHOLD)
                    / (1.0 - CarInput.AXIS_THRESHOLD);
        } else {
            state.handbrake = input.handbrake()
                    ? approach(state.handbrake, 1.0, 1.0, spec.handbrakePressSeconds(), dt)
                    : 0.0;
        }
        if (input.analog()) {
            state.throttle = input.throttleAxis();
            state.brake = input.brakeAxis();
            return;
        }
        state.throttle = approach(state.throttle, input.throttle() ? 1.0 : 0.0, 1.0,
                input.throttle() ? spec.pedalPressSeconds() : spec.pedalReleaseSeconds(), dt);
        state.brake = approach(state.brake, input.brake() ? 1.0 : 0.0, 1.0,
                input.brake() ? spec.pedalPressSeconds() : spec.pedalReleaseSeconds(), dt);
    }

    /**
     * 現在値を目標へ近づける。全域を動くのに {@code seconds} かかる速さで、行き過ぎない。
     *
     * <p>キーが 0/100 しかなくても、ここを有限の速さにしておけば
     * <b>押している長さでアナログに操作できる</b>。短く叩けば少しだけ、長く押せば深く入る。</p>
     */
    private static double approach(double current, double target, double span, double seconds, double dt) {
        if (seconds <= 0.0) {
            return target;
        }
        double step = span / seconds * dt;
        double delta = target - current;
        return current + Math.max(-step, Math.min(step, delta));
    }

    // ------------------------------------------------------------------
    // エンジンと変速機
    // ------------------------------------------------------------------

    /**
     * エンジン回転数・変速・駆動トルクを決める。
     *
     * <p>クラッチもトルクコンバータも持たず、<b>エンジンと駆動輪はギア比で直結</b>している。
     * そのままだと停止時にエンジンも止まってしまうので、回転数をアイドルで下支えして
     * 発進を成立させている（実際のクラッチ滑りやトルコンの増幅は再現していない）。</p>
     *
     * <p>エンジンと変速機の慣性は {@link #effectiveWheelInertia} で総減速比の 2 乗を掛けて
     * 車輪側へ換算する。<b>低いギアほど回転部分が重く感じられる</b>のはこの項の効果で、
     * ギアごとに効き方が変わるため車輪の慣性に定数として混ぜてはいけない。</p>
     */
    /** アクセルを抜いたときにブーストが抜ける速さ [1/s]。ブローオフが開くので一気に落ちる。 */
    private static final double BOOST_VENT_RATE = 7.0;
    /** 踏んだまま目標が下がったとき（回転が落ちたなど）にブーストが落ちる速さ [1/s]。 */
    private static final double BOOST_DECAY_RATE = 2.4;

    /**
     * ターボのブーストを進める。
     *
     * <p>目標は「踏み込み量 × 回転の割合で立ち上がる smoothstep」。上がるのは
     * {@link Turbo#spoolRate()} の速さで（回すほど速い＝排気が多い）、下がるのは速い。
     * これが<b>ターボラグ</b>——踏んでから力が出るまでに間があり、回転が低いほど長い。</p>
     *
     * <p>{@code load} は駆動に使っている踏み込み量（トラクションコントロールで絞ったあと）。
     * 駆動していなければ 0。</p>
     */
    private static void updateBoost(CarSpec spec, CarState state, double dt, double load) {
        Turbo turbo = spec.turbo();
        if (!turbo.present()) {
            state.boost = 0.0;
            return;
        }
        double span = Math.max(1.0, spec.redlineRpm() - spec.idleRpm());
        double rev = Math.max(0.0, Math.min(1.0, (state.engineRpm - spec.idleRpm()) / span));
        double spool = Math.max(0.0, Math.min(1.0,
                (rev - turbo.spoolFrom()) / (turbo.spoolFull() - turbo.spoolFrom())));
        spool = spool * spool * (3.0 - 2.0 * spool);
        double target = load * spool;
        double rate;
        if (target > state.boost) {
            rate = turbo.spoolRate() * (0.4 + rev);
        } else {
            rate = load < 0.25 ? BOOST_VENT_RATE : BOOST_DECAY_RATE;
        }
        // 刻み幅に依らないよう指数で寄せる
        state.boost += (target - state.boost) * (1.0 - Math.exp(-rate * dt));
    }

    private static void updateDrivetrain(CarSpec spec, CarState state, GroundContact contact, double dt,
                                         CarInput input) {
        int previousGear = state.gear;
        state.gear = selectGear(spec, state, dt, input);
        java.util.Arrays.fill(state.wheelDriveTorque, 0.0);
        updateClutch(spec, state, dt, input);
        // 回転を合わせないマニュアルは、クラッチが切れきった（変速の真ん中）ところで段を変える
        if (state.pendingGear != CarState.NO_PENDING_GEAR && clutchEngagement(spec, state) <= 0.0) {
            state.gear = state.pendingGear;
            state.pendingGear = CarState.NO_PENDING_GEAR;
        }
        boolean geared = state.gear != previousGear;

        // 駆動輪の回転からエンジン回転数を逆算する。停止時はアイドルで下支えする。
        // クラッチが切れているぶんだけ車輪から切り離され、下の方で自分の慣性で回る
        double ratio = spec.totalRatio(state.gear);
        double drivelineSpeed = drivenWheelSpeed(spec, state);
        double rpm = Math.abs(drivelineSpeed * ratio) * 60.0 / (2.0 * Math.PI);
        // 停止時はアイドルで下支えする。クラッチの繋がり先もこの値
        double target = Math.max(spec.idleRpm(), rpm);
        // 駆動側がアイドルを割り込んだら直結を外す（発進の滑りへ渡す）。エンジンを
        // アイドルで下支えしたまま繋いでおくと、止まっている車輪にアイドルのトルクが
        // そのまま掛かり、エンジンは慣性を抱えたまま車速と一緒にしか回れない
        boolean belowIdle = state.gear != 0 && rpm < UNLOCK_SPEED_RATIO * spec.idleRpm();
        // 回りすぎる段へ落としたら直結を外す（下の clutchTorque でレッドラインまでしか揃えない）。
        // 直結したままだと駆動輪がレッドラインの回転へ一瞬で押さえ込まれ（clampToRedline）、
        // ロックしたのと同じになる。<b>段が変わった瞬間にだけ入る</b>——いつでも見ると、全開の
        // ホイールスピンでレッドラインに当たるたびに外れ、そこから車輪が抑えられなくなって
        // 1 速が抜けなくなった（FR の 0-100 が 6.38→5.74 秒に化けた）
        if (geared && state.gear != 0 && rpm > spec.redlineRpm() * OVER_REV_MARGIN) {
            state.overRevSlipping = true;
        }
        if (rpm <= spec.redlineRpm() || state.gear == 0) {
            state.overRevSlipping = false;
        }
        boolean overRev = state.overRevSlipping;
        // 直結の判定は<b>入るときだけ</b>行う。回転差で毎ティック見直してはいけない——
        // 加速中は 1 ティックで駆動系が 43rpm 動くので、どんな閾値でも必ず外れて
        // <b>普通に走っているだけで滑りっぱなしになる</b>（実測で制動距離が 21.4→12.1m、
        // 氷での車体スリップ角が 0.5→90 度になった）。切れるのはクラッチを踏んだとき
        // （サイドブレーキ）とニュートラルと、駆動側がアイドルを割り込んだときだけ
        // クラッチペダルで入れた段へ回転を合わせる（selectGearWithClutchPedal）。アクセルを踏んだら自分で回すので外す。
        // 直結の判定より前に置くこと——合わせた回転のまま繋げば、繋いだ瞬間に直結へ戻る
        if (state.revMatchHold > 0.0) {
            if (state.clutchLocked || state.throttle > 0.0 || state.gear == 0) {
                state.revMatchHold = 0.0;
            } else {
                state.revMatchHold = Math.max(0.0, state.revMatchHold - dt);
            }
        }
        // キーの変速（回転合わせ「あり」）は、段が変わったあと（変速の後半）に新しい段の回転へ寄せる。
        // 前半（駆動を抜いている間）に寄せると、まだ繋がっているクラッチが車を引きずる
        boolean keyBlip = spec.isManual() && spec.isRevMatching() && state.shiftTimer > 0.0
                && state.pendingGear == CarState.NO_PENDING_GEAR && state.gear != 0;
        boolean blipping = state.revMatchHold > 0.0 || keyBlip;
        if (blipping) {
            double matched = Math.min(spec.redlineRpm(), target);
            state.engineRpm += (matched - state.engineRpm) * (1.0 - Math.exp(-dt / REV_MATCH_SECONDS));
        }
        if (clutchEngagement(spec, state) < 1.0 || belowIdle || overRev) {
            state.clutchLocked = false;
        } else if (!state.clutchLocked) {
            // 繋ぎ直すのは駆動側がアイドルに届いてから。外す境目（belowIdle）と同じにすると、
            // その速さで転がっている間ずっと直結と滑りを行き来する
            // 繋がり先が動いている間は、滑りクラッチ（clutchTorque）が 1 刻みに差の一部ずつしか
            // 寄せないので、動く速さに応じた遅れが残る。そのぶんは許す——許さないと、エンジン
            // ブレーキで減速している間ずっと 17rpm 遅れのまま直結に戻れなかった
            double sync = Math.min(1.0, dt / CLUTCH_SYNC_SECONDS);
            double lag = Math.min(CLUTCH_LOCK_LAG_RPM, Math.abs(target - state.clutchTargetRpm) / sync);
            state.clutchLocked = Math.abs(state.engineRpm - target) <= CLUTCH_LOCK_RPM + lag
                    && (state.gear == 0 || rpm >= spec.idleRpm());
        }
        state.clutchTargetRpm = target;
        if (state.clutchLocked) {
            state.engineRpm = target;
        }
        // 駆動側がエンジンより十分遅い間は、発進の滑りで繋ぐ。速度比が上がりきったら
        // 従来のクラッチ（回転を揃えて直結へ戻す）に渡す
        state.converterSlipping = !state.clutchLocked && state.gear != 0
                && rpm < LOCKUP_SPEED_RATIO * state.engineRpm && rpm < stallRpm(spec);

        updateTractionControl(spec, state, contact, dt);

        // マニュアルでは段を自分で入れるので、バックでも W がアクセル。
        // ニュートラルでも踏めば回る（空ぶかし）——駆動系が切れているだけで、
        // エンジンが止まっているわけではない。
        // オートマは「停止して S でバック」なので S がアクセルを兼ねる。
        // <b>オートマのニュートラルでは回さない</b>——あちらの 0 は「後退中に W を踏んだ」
        // のような過渡的な状態で、そこでアクセルを踏むのは空ぶかしの意図ではない
        boolean accelerating = spec.isManual()
                ? input.throttle()
                // 前進中の S は段を保つようになったので、W と同時押しでも駆動しないよう明示する
                : (input.throttle() && !input.brake() && state.gear >= 1)
                        || (input.brake() && state.gear == -1);

        // 後退中は S が「アクセル」なので、そちらの踏み込み量を使う
        double pedal = !spec.isManual() && state.gear == -1 ? state.brake : state.throttle;
        updateBoost(spec, state, dt, accelerating ? pedal * state.tractionControlThrottle : 0.0);

        double torque;
        if (accelerating) {
            torque = limitedTorque(spec, state.engineRpm, revLimit(spec, state.gear));
        } else if (keyBlip) {
            // キーの変速の後半は、エンジンブレーキを繋がり具合に合わせて戻す（変速が終わった刻みに段差で戻ると
            // 減速が 1 刻みで 0.03→0.08G に跳ねた）。切れきっている間は 0 なので、上の寄せと綱引きしない
            torque = -engineBrakeTorque(spec, state.engineRpm) * clutchEngagement(spec, state);
        } else if (blipping) {
            // 回転合わせが煽っている間は、エンジンブレーキと切れたエンジンの戻り（spinDownFreeEngine）を掛けない。
            // 掛けると上の寄せと毎刻み綱引きになり、回転が車輪側より 130〜160rpm 低いところに居座った
            torque = 0.0;
        } else {
            torque = -engineBrakeTorque(spec, state.engineRpm);
        }
        // 駆動している間だけ絞る。エンジンブレーキまで弱めては意味が変わってしまう。
        // 後退中は S が「アクセル」なので、そちらの踏み込み量を使う
        if (torque > 0.0) {
            torque *= state.tractionControlThrottle * pedal;
            // ターボ。過給したぶんだけトルクが増える（ブーストは上で進めた）
            torque *= 1.0 + spec.turbo().boostGain() * state.boost;
            // キーで変速している間（回転合わせ「あり」）は、踏んだぶんをクラッチの繋がり具合までしか出さない（点火カット）。
            // キーボードでは W を押したまま変速するので、そのままだと切れていく間に吹け上がり、繋ぐたびに蹴られる。
            // 煽りは上の寄せが受け持つ
            if (spec.isManual() && spec.isRevMatching() && state.shiftTimer > 0.0) {
                torque *= clutchEngagement(spec, state);
            }
        }
        // 直結しているなら、エンジンが出したトルクがそのまま駆動系へ行く（今までどおり。
        // エンジンの慣性は effectiveWheelInertia が車輪側へ換算して受け持つ）。
        // 滑っているなら、クラッチが伝えられるぶんだけを伝え、残りでエンジン自身が回る
        double transmitted;
        if (state.clutchLocked) {
            transmitted = torque;
        } else if (state.converterSlipping) {
            transmitted = converterTorque(spec, state, dt, torque, rpm, accelerating);
        } else {
            // 回りすぎている間はレッドラインまでしか揃えない。揃ったあとはエンジンブレーキだけが
            // 伝わる（二輪のスリッパークラッチと同じ）。車輪の回転まで揃えにいくと、クラッチの容量
            // いっぱい（最大トルクの 1.5 倍）で引き戻すことになり、FR で 150km/h から 2 速へ落とすと
            // 後輪の滑り率が -0.34 まで行った（曲がりながらならスピンする）
            transmitted = clutchTorque(spec, state, dt, torque, Math.min(target, spec.redlineRpm()), !blipping);
        }

        // 変速中は駆動系が切れる。ここを 0/1 で切り替えると横グリップが段差になって出る
        // （回転を合わせないマニュアルは、クラッチの伝達ぶんにもう入っている）
        state.engineTorque = shiftsWithClutch(spec) ? transmitted : transmitted * shiftEngagement(spec, state);

        if (state.gear == 0) {
            // ニュートラルでは駆動系が切れている（差動制限のイニシャルトルクだけは残る）。
            // エンジン自身は上で回してあるので、ここへ来るのは「車輪へは何も伝えない」だけ
            state.driveTorque = 0.0;
            return;
        }

        // 後退は同じトルクを逆向きに掛ける
        double direction = state.gear == -1 ? -1.0 : 1.0;
        // エンジンブレーキは<b>実際に転がっている向きに逆らう</b>。段の向きと逆へ転がっているとき
        // （1 速のまま坂を後ろへ下がる、など）にそのまま掛けると、逆らうどころか転がる向きへ押してしまう
        double brakeSign = state.engineTorque < 0.0 && state.forwardSpeed * direction < -STOP_THRESHOLD ? -1.0 : 1.0;
        state.driveTorque = state.engineTorque * brakeSign * ratio * spec.drivetrainEfficiency() * direction;

        for (Wheel wheel : Wheel.VALUES) {
            state.wheelDriveTorque[wheel.ordinal()] = state.driveTorque * spec.driveShare(wheel);
        }
        // 左右の配り直し（差動制限）は、車輪の応答が分かる computeTireForces の中で行う
    }

    /**
     * オートマチックの段選び。
     *
     * <p>前後どちらへ進むかは今までどおり車速の符号で決める。前進中は回転数を見て
     * 上げ下げし、変速の間は駆動力を抜く。</p>
     */
    private static int selectGear(CarSpec spec, CarState state, double dt, CarInput input) {
        if (state.shiftTimer > 0.0) {
            state.shiftTimer = Math.max(0.0, state.shiftTimer - dt);
            return state.gear;
        }
        if (state.pendingGear != CarState.NO_PENDING_GEAR) {
            // 変速時間が 0 だとクラッチが切れきる瞬間が無いので、ここで入れる
            int gear = state.pendingGear;
            state.pendingGear = CarState.NO_PENDING_GEAR;
            return gear;
        }
        if (spec.isManual()) {
            return selectGearManually(spec, state, input);
        }

        // 後退中に W を踏んだらブレーキ扱い。駆動はニュートラル
        if (input.throttle() && state.forwardSpeed < -STOP_THRESHOLD) {
            return 0;
        }
        // 前進中に S を踏んでも<b>ニュートラルへ落とさない</b>。落とすと、離した瞬間に
        // 下の「0 なら 1 速」を通って<b>車速に関係なく 1 速へ放り込まれ</b>、強烈な
        // エンジンブレーキで後輪が滑る（実測で 25m/s から離した直後に後輪の滑り率 -0.44）。
        // 段を保ったまま下の変速判定を通せば、減速に合わせてシフトダウンしていく。
        // 駆動を切りたい場面（サイドブレーキ）はクラッチが受け持つ（updateClutch）
        boolean movingForward = state.forwardSpeed > STOP_THRESHOLD;
        if (input.brake() && !movingForward) {
            return -1; // 停止していれば S でバックに入る
        }
        // <b>後ろへ転がっている間は後退のまま。</b>実車の AT で R のまま足を離したのと同じ。ここで下の
        // 「0 以下なら 1 速」へ落ちると、後ろへ動いたまま 1 速に入り、前へ回るのを止める向きのエンジンブレーキが
        // 後ろへ押す力になって加速し続けた（S を 1 秒押して離すと、8 秒で後ろへ 55 km/h）
        if (state.gear == -1 && state.forwardSpeed < -STOP_THRESHOLD) {
            return -1;
        }
        if (state.gear <= 0) {
            return 1;
        }
        // 止まりきったら 1 速へ戻す。直結が外れると下の変速判定を通らないので、
        // 急ブレーキで落としきれなかった段のまま発進することになる
        if (!state.clutchLocked && !movingForward && state.gear > 1) {
            return 1;
        }

        // クラッチが直結するまでは空吹かしになる。その回転で段を選ぶと、
        // サイドブレーキを引いているだけでレブに当たって<b>勝手にシフトアップする</b>
        // （実測で 3 速から 4 速へ上がり、解放後に高すぎる段で出てくる）。
        // <b>ペダルが戻りきったかではなく、回転が揃って直結したかで見ること</b>——
        // 繋ぎ戻しの途中はまだ空吹かしのままなので、そこで見ると同じことが起きる
        if (!state.clutchLocked) {
            return state.gear;
        }

        int gears = spec.forwardGears();
        if (state.gear < gears && state.engineRpm > spec.upshiftRpm(state.gear)) {
            state.shiftTimer = spec.shiftSeconds();
            return state.gear + 1;
        }
        if (state.gear > 1 && state.engineRpm < spec.downshiftRpm(state.gear)) {
            state.shiftTimer = spec.shiftSeconds();
            return state.gear - 1;
        }
        return state.gear;
    }

    /**
     * マニュアルの段選び。R と F の要求で 1 段ずつ動かすだけ。H シフターを使っているときは
     * 入っている位置の段へ直接入れる（{@link CarInput#gearSelect}）。
     *
     * <p>並びは バック(-1) → ニュートラル(0) → 1 速 → … 最高段。オートマのような
     * 「停止して S でバックに入る」挙動は無く、<b>バックも自分で入れる</b>。</p>
     *
     * <p><b>回りすぎる段へも押した瞬間に入れる。</b>以前はレッドラインを超える落とし込みを
     * 黙って弾いていたので、速度が出ているとシフトダウンが効かなかった（既定の車で 3 速は 128km/h、
     * 2 速は 86km/h 以下でしか入らない）。入れられるまで待たせる案も試したが、今下げたくて押して
     * いるのに入らないのは同じだった。いまは入れて、<b>回りすぎるぶんはクラッチが滑る</b>
     * （{@link #updateDrivetrain} が直結を外す）。エンジンはレッドラインに張り付き、クラッチの
     * 容量までのエンジンブレーキが掛かり、車速が落ちて回転が揃ったら直結に戻る。</p>
     */
    private static int selectGearManually(CarSpec spec, CarState state, CarInput input) {
        int gear = state.gear;
        int requested = gear;
        if (input.hasGearSelect()) {
            // H シフター。入っている位置の段へ直接入れる。<b>その車に無い段（5 速の車で 6 速の位置）はニュートラル</b>
            // ——ゲートはあっても歯車が無い。位置で渡されるので、変速の途中（shiftTimer）で入らなかったぶんは
            // 次の刻みでまた要求され、変速が終わったところで入る
            requested = input.gearSelect() > spec.forwardGears() ? 0 : Math.max(-1, input.gearSelect());
            // 前へ走っている間のバックは入らない（実車ならギアが鳴って弾かれる）。入れると 100km/h から R に入り、
            // 滑りクラッチがレッドラインで引きずって急減速した（実測）。止まりかけになれば入る
            if (requested == -1 && state.forwardSpeed > REVERSE_ENGAGE_SPEED) {
                requested = 0;
            }
            if (input.hasClutch()) {
                return selectGearWithClutchPedal(spec, state, requested);
            }
        } else if (input.shiftUp()) {
            requested = Math.min(spec.forwardGears(), gear + 1);
        } else if (input.shiftDown()) {
            requested = Math.max(-1, gear - 1);
        }
        if (requested == gear) {
            return gear;
        }
        state.shiftTimer = spec.shiftSeconds();
        return shiftTo(spec, state, requested);
    }

    /**
     * H シフターとクラッチペダルの両方を使っているときの段選び。<b>クラッチを切らないと段に入らない。</b>
     *
     * <ul>
     *   <li>段から抜く（ニュートラルの位置へ動かす）のはクラッチ無しでよく、すぐ抜ける</li>
     *   <li>段の位置へ入れても、クラッチが {@link #PEDAL_SHIFT_CLUTCH} まで切れていなければニュートラルのまま。
     *       レバーの位置は毎刻み渡ってくるので、<b>そのままクラッチを踏めばその場で入る</b>（レバーを動かし直さなくてよい）。
     *       乗った瞬間にレバーが段に入っていても、踏むまでは飛び出さない</li>
     *   <li>入るときは<b>変速時間も自動の切りも掛けない</b>（{@code shiftTimer}・{@code pendingGear} を通さない）。
     *       その時間はプレイヤーの手足の動きそのもので、速さは腕前で決まってよい（2026-11-14、ユーザーの判断）</li>
     *   <li>回りすぎる段へも入る。繋げばスリッパークラッチが滑る（{@link #selectGearManually} と同じ）</li>
     * </ul>
     *
     * <p><b>回転合わせ（{@link CarSpec#isRevMatching}）がオンなら、入れた段の回転へエンジンを合わせる</b>
     * （シムのオートブリッピング）。自動の変速を通さないので、ここで合わせないと設定が効かない。
     * 合わせるのは入った瞬間と、そのあとクラッチを踏んだまま・アクセルを踏まない間（{@link #REV_MATCH_HOLD_SECONDS}
     * まで。{@link CarState#revMatchHold}）。オフにすれば自分で煽る（ヒール＆トゥ）。</p>
     *
     * <p>回転を合わせて入れる（フロートシフト）は、いまは許していない。</p>
     */
    private static int selectGearWithClutchPedal(CarSpec spec, CarState state, int requested) {
        state.pendingGear = CarState.NO_PENDING_GEAR;
        if (requested == state.gear) {
            return state.gear;
        }
        if (requested == 0 || state.clutch > PEDAL_SHIFT_CLUTCH) {
            state.revMatchHold = 0.0;
            return 0;
        }
        if (spec.isRevMatching()) {
            state.revMatchHold = REV_MATCH_HOLD_SECONDS;
        }
        return requested;
    }

    /**
     * 変速を始める。段はクラッチが切れきってから変わる（{@link CarState#pendingGear}）。
     *
     * <p>回転合わせ「あり」も同じ。以前は押した刻みで段を変えていたので、駆動がまだ抜けていないうちに
     * 回転計と排気音が 1 刻みで新しい段の回転へ飛んだ（2→3 で 6110→4126rpm）。いまは切れてから段を変え、
     * {@link #REV_MATCH_SECONDS} かけて回転を寄せる（{@link #updateDrivetrain}）。</p>
     */
    private static int shiftTo(CarSpec spec, CarState state, int requested) {
        state.pendingGear = requested;
        return state.gear;
    }

    /**
     * 変速の抜き差しをクラッチ（{@link #clutchEngagement}）が受け持つか。マニュアルは回転合わせの有無に関わらずそう。
     * オートマは駆動トルクだけを抜き（{@link #shiftEngagement}）、回転は段の始まりで新しい段へ移る。
     */
    private static boolean shiftsWithClutch(CarSpec spec) {
        return spec.isManual();
    }

    /** 既定の車が舗装路で縦のグリップのピークを出す滑り率。補助の閾値の基準 */
    private static final double DEFAULT_PEAK_SLIP =
            CarSpec.DEFAULT.tireFriction() / CarSpec.DEFAULT.longitudinalStiffness();

    /**
     * 補助（ABS・TCS）の閾値に掛ける倍率。その輪のピーク滑り率 ÷ {@link #DEFAULT_PEAK_SLIP}。
     *
     * <p>縦のピーク滑り率は μ / 縦のすべり剛性なので、路面と諸元で大きく変わる
     * （舗装 0.056・氷 0.008）。閾値を固定の滑り率で持つと、氷では ABS がピークの 17 倍まで
     * 滑らせることになり、<b>ピークを越えると落ちるタイヤ（{@code tireFalloff}）では
     * そのぶんがまるごと制動距離に出る</b>。実車の ABS / TCS はピーク付近を狙う。</p>
     *
     * <p>既定の車・舗装路では 1 ちょうどなので、{@link CarSpec#absSlip()} /
     * {@link CarSpec#tractionControlSlip()} の値はそこでの閾値として読める。</p>
     */
    private static double aidSlipScale(CarSpec spec, GroundContact contact, Wheel wheel) {
        double peak = spec.tireFriction() * contact.gripScale(wheel) / spec.effectiveLongitudinalStiffness();
        return Math.max(1e-3, peak / DEFAULT_PEAK_SLIP);
    }

    /**
     * ABS。ロックしかけた輪のブレーキを緩める。
     *
     * <p>制動力の配分は固定なのに、ブレーキをかけると荷重は前へ移る。結果、<b>後輪だけが
     * 先にロックして横のグリップを失い、高速からのブレーキと舵で尻が出る</b>。
     * 実車で前輪から先にロックするよう配分を決めるのも、ABS を積むのも、これを避けるため。</p>
     *
     * <p><b>後軸は左右同圧にする（セレクトロー）。</b> 輪ごとに独立して制御すると、
     * わずかにヨーがあるだけで内外輪の滑り率が違い、ブレーキの解放量が左右でずれて
     * <b>ヨーを増幅してしまう</b>（外乱 0.03rad/s が 1.5 倍に育つ）。実車の ABS が
     * 後軸をセレクトローにしているのはこれを防ぐため。前軸は操舵性のため輪ごとに制御する。</p>
     *
     * <p>{@code absSlip} を 0 にすれば無効になり、ロックさせられる。</p>
     */
    private static void updateAbs(CarSpec spec, CarState state, GroundContact contact, double dt) {
        if (!Double.isFinite(spec.absSlip())) {
            java.util.Arrays.fill(state.brakeRelease, 1.0);
            return;
        }
        // 後軸は左右同圧（セレクトロー）。前軸は輪ごとに制御して操舵性を残す
        modulateAxle(spec, state, contact, dt, Wheel.FRONT_LEFT, false);
        modulateAxle(spec, state, contact, dt, Wheel.FRONT_RIGHT, false);
        modulateAxle(spec, state, contact, dt, Wheel.REAR_LEFT, true);
    }

    /**
     * その輪のロックが ABS の閾値をどれだけ超えているか（既定の車・舗装の滑り率の尺度）。
     *
     * <p><b>舵を切っているときは閾値をピークの近くまで締める。</b>タイヤの力は滑りのベクトル
     * （縦の滑り率 × 縦の剛性、スリップ角 × 横の剛性）の向きに出るので、縦の滑りを
     * {@code absSlip}（既定でピークの 2.5 倍）まで深くしたままだと、舵の上限が許す角度
     * （合成でピークにいる前提の {@link #peakFrontSlipAngle}）では力がほぼ縦を向き、横が立たない。
     * S15・100km/h のフルブレーキ＋右いっぱいで横 G が 0.36 しか出ず、1 秒で 7 度しか向きが
     * 変わらなかった（惰性なら 25 度）。実車のコーナリング中の ABS も目標の滑り率を下げる。</p>
     *
     * <p>縦横を合わせた深さ {@code hypot(縦, 横)} が {@link #ABS_CORNER_TARGET} × ピークに収まる
     * ところまで縦を許す。スリップ角がピーク角の {@link #ABS_CORNER_BLEND} 倍に立つまでかけて
     * {@code absSlip} から移すので、直進の制動距離と ABS の強さの意味は変わらない。</p>
     */
    private static double absExcess(CarSpec spec, CarState state, GroundContact contact, Wheel wheel) {
        int index = wheel.ordinal();
        double lock = -state.wheelSlipRatio[index] / aidSlipScale(spec, contact, wheel);
        // 横の深さを縦と同じ尺度（既定の車・舗装の滑り率）へ直す。後軸にも掛ける——前だけだと前輪だけ横が立ち、
        // 深く滑ったままの後輪に負けて回る（停止まで制動＋右いっぱい、μ 1.0/0.6/0.3 × 60/100/140km/h の
        // 9 通りで 5 件スピン。両軸なら 0 件）
        // 下限を置く（aidSlipScale と同じ）。グリップの倍率が 0 の路面でスリップ角も 0 だと 0/0 になり、
        // ブレーキの解放量から車速まで NaN が広がった
        double peakAngle = Math.max(1e-6,
                spec.tireFriction() * contact.gripScale(wheel) / spec.effectiveCorneringStiffness());
        double lateral = wheelSlipAngle(spec, state, wheel) / peakAngle * DEFAULT_PEAK_SLIP;
        double combined = ABS_CORNER_TARGET * DEFAULT_PEAK_SLIP;
        double cornering = Math.max(ABS_CORNER_FLOOR * DEFAULT_PEAK_SLIP,
                Math.sqrt(Math.max(0.0, combined * combined - lateral * lateral)));
        double weight = Math.min(1.0, lateral / (ABS_CORNER_BLEND * DEFAULT_PEAK_SLIP));
        double threshold = spec.absSlip() - Math.max(0.0, spec.absSlip() - cornering) * weight;
        return lock - threshold;
    }

    /** その輪のスリップ角の大きさ [rad]（{@link #wheelContact} と同じ測り方）。 */
    private static double wheelSlipAngle(CarSpec spec, CarState state, Wheel wheel) {
        return Math.abs(signedSlipAngle(spec, state, wheel));
    }

    /** その輪のスリップ角 [rad]。接地面が右へ滑っていれば正（右へ曲がっている前輪は負）。 */
    private static double signedSlipAngle(CarSpec spec, CarState state, Wheel wheel) {
        double wheelForward = state.forwardSpeed - spec.wheelRightOffset(wheel) * state.yawRate;
        double wheelRight = state.lateralSpeed + spec.wheelForwardOffset(wheel) * state.yawRate;
        double steer = state.wheelSteerAngle[wheel.ordinal()];
        double rolling = wheelForward * Math.cos(steer) + wheelRight * Math.sin(steer);
        double sliding = -wheelForward * Math.sin(steer) + wheelRight * Math.cos(steer);
        return Math.atan2(sliding, Math.max(Math.abs(rolling), SLIP_REFERENCE_SPEED));
    }

    /** 後軸のスリップ角 [rad]（左右の平均）。負なら車は右へ回り込んでいる。 */
    private static double rearSlipAngle(CarSpec spec, CarState state) {
        return (signedSlipAngle(spec, state, Wheel.REAR_LEFT) + signedSlipAngle(spec, state, Wheel.REAR_RIGHT)) / 2.0;
    }

    /**
     * 後ろが出たときに、曲がる側の舵をどれだけ戻すか（0〜1）。
     *
     * <p><b>前後とも滑りきった車は、向きを戻す力がほぼ 0 になる。</b>飽和したタイヤはどちらも
     * μ × 荷重の横力を出し、停車時の荷重配分は重心まわりで「前の荷重 × 前の腕 ＝ 後ろの荷重 × 後ろの腕」に
     * 釣り合うので、ちょうど中立になる。舵の上限が前輪をピークに保ったまま（キーを押し続けたまま）だと、
     * 切り始めの揺り返しで後輪がピークを越えた車は戻らず、惰性のわずかな荷重移動で回り続けた
     * （S15・100km/h・惰性で右いっぱい、3 秒で β 40 度）。実車のドライバーは後ろが出た時点で舵を戻す。</p>
     *
     * <p>後輪のスリップ角がピーク角を越えたところから {@link #REAR_UNWIND_RANGE} 倍ぶんかけて、
     * 曲がる側の上限を前輪の横力が 0 になる角度（前軸の進む向き）まで寄せる。カウンター側には触らない。</p>
     *
     * <p>強さは {@link CarSpec#rearUnwind}（G の運転補助）。0 にすると、浅いドリフトを内側へ切ったまま
     * 保てる代わりに、後ろが出たら自分で舵を戻すことになる。</p>
     */
    private static double rearUnwind(CarSpec spec, GroundContact contact, double rearSlip, double speed) {
        double grip = (contact.gripScale(Wheel.REAR_LEFT) + contact.gripScale(Wheel.REAR_RIGHT)) / 2.0;
        double peak = spec.tireFriction() * grip / spec.effectiveCorneringStiffness();
        double over = (Math.abs(rearSlip) / Math.max(peak, 1e-6) - 1.0) / REAR_UNWIND_RANGE;
        // 低速ではスリップ角が分母の下駄で大きく出るうえ、車庫入れの小回りを殺したくない
        double fade = clamp01((speed - REAR_UNWIND_SPEED) / REAR_UNWIND_SPEED);
        return clamp01(over) * fade * clamp01(spec.rearUnwind());
    }

    /**
     * 1 輪ぶん、あるいは後軸まとめてブレーキを緩める。
     *
     * <p><b>比例ではなく積分で効かせる。</b>比例（超過ぶんに比例して緩める）だと、緩めるには
     * 超過し続けていなければならないので、滑り率が閾値の上に居座る。制動力はタイヤのμから
     * 決めていて路面のμを知らないので、低μ路ほど踏力が余り、居座る量が大きくなる
     * （氷ではピークの 50 倍を超えて、ほぼロックしたまま止まっていた）。
     * ピークを越えるとグリップが落ちるタイヤ（{@code tireFalloff}）では、それがそのまま
     * 制動距離に出る。積分なら閾値ちょうどに落ち着く。</p>
     *
     * @param selectLow true なら軸の左右でロックの深い方に合わせ、同じ圧を掛ける
     */
    private static void modulateAxle(CarSpec spec, CarState state, GroundContact contact, double dt,
                                     Wheel wheel, boolean selectLow) {
        int index = wheel.ordinal();
        // ピーク滑り率で割って測る（aidSlipScale）。セレクトローもこの尺度で比べる
        double excess = absExcess(spec, state, contact, wheel);
        int partner = -1;
        if (selectLow) {
            partner = (wheel.isLeft()
                    ? (wheel.isFront() ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT)
                    : (wheel.isFront() ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT)).ordinal();
            excess = Math.max(excess, absExcess(spec, state, contact, Wheel.VALUES[partner]));
        }

        // 超過をピーク滑り率いくつぶんかで測る。閾値より浅ければ同じ速さで踏み戻す
        double excessPeaks = excess / DEFAULT_PEAK_SLIP;
        double release = Math.max(0.0, Math.min(1.0,
                state.brakeRelease[index] - ABS_INTEGRAL_RATE * excessPeaks * dt));
        state.brakeRelease[index] = release;
        if (partner >= 0) {
            state.brakeRelease[partner] = release;
        }
    }

    /**
     * トラクションコントロール。駆動輪が滑りすぎたらアクセルを絞る。
     *
     * <p>アクセルが 0/100 しかないため、旋回中に全開にすると<b>駆動輪が必ず空転しきって</b>
     * 横のグリップを失い、パワーオーバーステアからスピンに至る。実車でこれを避けているのは
     * ドライバーのアクセル操作と、この装置。</p>
     *
     * <p>{@code tractionControlSlip} を 0 にすれば無効になり、アクセルで自由に流せる。</p>
     *
     * <p><b>ABS と違って比例のままにしてある。</b>閾値（強さ 1.0 でピークの 0.9 倍）が
     * ピークより下にあるので、積分で閾値ちょうどに張り付かせると<b>グリップを使い残す</b>
     * （0-100 が舗装 5.35→5.40 秒・氷 22.2→25.4 秒と、どの路面でも遅くなった）。
     * 比例の居座りがピークの少し上まで滑らせてくれている。</p>
     *
     * <p>片輪だけの空転は、反対側の輪に余裕があれば先にブレーキ LSD（{@link #applyTractionBrake}）が
     * そちらへ回すので、ここで絞る量はそのぶん減る。</p>
     */
    private static void updateTractionControl(CarSpec spec, CarState state, GroundContact contact, double dt) {
        if (!Double.isFinite(spec.tractionControlSlip())) {
            state.tractionControlThrottle = 1.0;
            return;
        }

        // 数えるのは空転の向き（段の向きへ路面より速く回っている）だけ。大きさで見ると、ブレーキやサイドで
        // ロックしかけた滑りも空転として数え、ABS が許す滑り（既定で 0.14）が閾値（0.05）より深いので、
        // 強く踏むたびにアクセルを 0 まで絞っていた（踏み替えた直後の駆動が遅れ、TCS の表示も点いた）
        double direction = driveDirection(state);
        double slip = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            if (spec.driveShare(wheel) > 0.0) {
                double longitudinal = Math.max(0.0, direction * state.wheelSlipRatio[wheel.ordinal()])
                        / aidSlipScale(spec, contact, wheel);
                slip = Math.max(slip, Math.hypot(longitudinal, rearSlipAngleAsSlip(spec, state, contact, wheel)));
            }
        }

        double excess = slip - spec.tractionControlSlip();
        double target = excess > 0.0 ? Math.max(0.0, 1.0 - excess * TRACTION_CONTROL_GAIN) : 1.0;
        // 一気に切ると駆動力が断続して暴れるので、なましてから効かせる
        double response = 1.0 - Math.exp(-dt * TRACTION_CONTROL_RATE);
        state.tractionControlThrottle += (target - state.tractionControlThrottle) * response;
    }

    /**
     * 後輪のスリップ角を、トラクションコントロールが見る縦の滑り率と同じ尺度へ直したもの。
     * 横のピークの角度で 1 になる量を {@link #DEFAULT_PEAK_SLIP} 倍する。前輪と浮いた輪は 0。
     *
     * <p>縦の滑り率だけを見ていると、旋回中の後輪駆動で<b>後輪が横のグリップを使いきっていても
     * 絞らない</b>。摩擦円の上では縦横は同じグリップの取り合いなので、残りの小さい後輪へ
     * 駆動力を足せば、空転しなくても尻が出る（既定の車を FR にして舵＋全開で車体スリップ角 11〜19 度）。
     * 縦と横を合わせた大きさで測れば、後輪が横に滑っているほど早く絞る。</p>
     *
     * <p>前輪は見ない。前輪のスリップ角は舵の上限（{@link #peakFrontSlipAngle}）がもとから
     * ピークに抑えているので、ここで足すと曲がるたびにアクセルを絞るだけになる。</p>
     */
    private static double rearSlipAngleAsSlip(CarSpec spec, CarState state, GroundContact contact, Wheel wheel) {
        if (wheel.isFront() || state.wheelLoad[wheel.ordinal()] <= 0.0) {
            return 0.0;
        }
        double wheelForward = state.forwardSpeed - spec.wheelRightOffset(wheel) * state.yawRate;
        double wheelRight = state.lateralSpeed + spec.wheelForwardOffset(wheel) * state.yawRate;
        double steer = state.wheelSteerAngle[wheel.ordinal()];
        double rolling = wheelForward * Math.cos(steer) + wheelRight * Math.sin(steer);
        double sliding = -wheelForward * Math.sin(steer) + wheelRight * Math.cos(steer);
        double slipAngle = Math.atan2(Math.abs(sliding), Math.max(Math.abs(rolling), SLIP_REFERENCE_SPEED));
        // 横のピークの角度はグリップ ÷ 横剛性（どちらも荷重に比例するので荷重に依らない）
        double peak = spec.tireFriction() * contact.gripScale(wheel) / spec.effectiveCorneringStiffness();
        return slipAngle / Math.max(1e-3, peak) * DEFAULT_PEAK_SLIP;
    }

    /** 駆動輪の平均角速度 [rad/s]。 */
    private static double drivenWheelSpeed(CarSpec spec, CarState state) {
        double sum = 0.0;
        double weight = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            double share = spec.driveShare(wheel);
            if (share > 0.0) {
                sum += state.wheelAngularVelocity[wheel.ordinal()] * share;
                weight += share;
            }
        }
        return weight > 0.0 ? sum / weight : 0.0;
    }

    /**
     * その輪の実効的な慣性モーメント [kg*m^2]。
     *
     * <p>駆動輪には、エンジンと変速機の慣性が総減速比の 2 乗に比例して乗ってくる。
     * 1 速では数十 kg*m^2 に達し、最高段では車輪単体とほとんど変わらない。</p>
     */
    private static double effectiveWheelInertia(CarSpec spec, CarState state, Wheel wheel) {
        double share = spec.driveShare(wheel);
        // 発進の滑りの間はエンジンが自分の慣性で回っている（converterTorque）ので、車輪へは乗せない
        if (share <= 0.0 || state.gear == 0 || state.converterSlipping) {
            return spec.wheelInertia();
        }
        // 駆動系が切れている間はエンジン側の慣性も外れる。トルクと同じ割合で抜き差しすること
        // （別々に切り替えると、片方だけ段差が残る）
        double ratio = spec.totalRatio(state.gear);
        return spec.wheelInertia()
                + spec.engineInertia() * ratio * ratio * share * drivelineEngagement(spec, state);
    }

    /**
     * 駆動系がどれだけ繋がっているか。変速とクラッチの両方が掛かる。
     *
     * <p>駆動トルクと、車輪側へ換算したエンジンの慣性の<b>両方</b>にこれを掛けること。
     * 片方だけだともう片方に段差が残る。</p>
     *
     * <p><b>0/1 で切り替えてはいけない。</b>滑っている間だけエンジンの慣性を車輪から
     * 外すと、車輪が軽くなりすぎて（2 速で 26.3→2.3kg·m²）クラッチの容量トルクに
     * 行き過ぎ、<b>伝達トルクが毎ティック ±560N·m と反転して発振する</b>
     * （後輪の角速度が 26〜48rad/s を往復した）。ペダルの戻りに合わせて滑らかに
     * 戻せば行き過ぎない。完全に切れているとき（サイドブレーキ）は 0 になるので、
     * <b>後輪がロックする</b>という肝心の性質は保たれる。</p>
     */
    private static double drivelineEngagement(CarSpec spec, CarState state) {
        // 回転を合わせないマニュアルは、変速の抜き差しをクラッチが受け持つ（clutchEngagement に入っている）
        return shiftsWithClutch(spec)
                ? clutchEngagement(spec, state)
                : shiftEngagement(spec, state) * clutchEngagement(spec, state);
    }

    /**
     * 変速中に駆動系がどれだけ繋がっているか。1 で直結、0 で完全に切れている。
     *
     * <p><b>変速を 0/1 で切り替えてはいけない。</b>コーナーを全開で回りながら変速すると、
     * 縦に使っていたグリップが 1 ティックでまるごと横へ回るので、<b>その瞬間だけ車が内側へ食い込む</b>。
     * 実測（2→3、中速コーナー・全開）で横 G が 0.90→1.07G、旋回半径が 44.4→31.9m と
     * <b>0.35 秒だけ 28% 小さく回り</b>、抜けると戻る。「シフトアップでグリップが強く出る」という
     * 違和感の正体はこれで、<b>タイヤでもデフでもなく変速の入り方</b>が作っていた。</p>
     *
     * <p>実車の自動変速機も駆動を切ってから繋ぐが、<b>抜くのにも繋ぐのにも時間をかける</b>
     * （トルクフェーズ）。ここでは変速時間の前後 {@link #SHIFT_RAMP} ぶんを smoothstep で
     * 抜き差しする。両端で傾きが 0 になるので、折れ目も残らない。</p>
     *
     * <p>中央では 0 まで落としきる。<b>落としきらないと変速そのものが感じられなくなる</b>ので、
     * 消したいのは段差であって、変速で駆動が切れること自体ではない。</p>
     */
    /**
     * サイドブレーキに合わせてクラッチを切る。<b>プレイヤーは操作しない</b>（マニュアルでも自動）。
     *
     * <p>サイドブレーキは後輪だけに掛かるので、<b>後輪を駆動していなければクラッチは要らない</b>
     * （前輪駆動でサイドを引いても、エンジンに繋がっているのは前輪のまま）。切ってしまうと
     * 前輪へ駆動を送れなくなり、前輪駆動のサイドターンが成立しなくなる。</p>
     *
     * <p>クラッチは 1 つの装置なので、要るときは全部切る。{@code driveBias} が 0 を
     * 超えた瞬間に切り替わるが、後輪へ 1% でも駆動が行っていればエンジンは引きずられるので
     * それでよい。</p>
     */
    private static void updateClutch(CarSpec spec, CarState state, double dt, CarInput input) {
        // クラッチペダル（ハンコンのペダル）を割り当てたマニュアルは、プレイヤーが切って繋ぐ。
        // 自動の切り（サイドブレーキ・止まりかけのブレーキ）は入れない——ペダルで切れる人にとっては、
        // 踏んでいないのに切れるほうが邪魔になる。発進の滑り（converterTorque）は残るので、
        // 止まったまま繋いでもエンストはしない（容量にペダルの繋がり具合が掛かるので半クラッチは効く）
        if (input.hasClutch() && spec.isManual()) {
            // 足を載せただけの揺れ（数 %）で直結が外れ続けないよう、踏み始めに遊びを置く
            double depressed = Math.max(0.0, input.clutchAxis() - CarInput.AXIS_THRESHOLD)
                    / (1.0 - CarInput.AXIS_THRESHOLD);
            // 繋がるのは踏み込みの中ほどの幅（ミートポイント）だけ。手前は繋がったまま、奥は切れたまま
            double engaged = clutchBiteEngaged;
            double pedal = 1.0 - clamp01((depressed - engaged) / (clutchBiteOpen - engaged));
            // 足で動かすペダルなので位置をそのまま追う。ただし 1 刻みで 0/1 を飛ばさないよう、
            // 切り・繋ぎとも切りきる速さ（0.08 秒）で頭打ちにする（自動の繋ぎ 0.30 秒は掛けない。
            // ゆっくり繋ぐのはプレイヤーの足の仕事で、蹴り出しもできるように）
            double step = dt / CLUTCH_RELEASE_SECONDS;
            state.clutch = Math.max(state.clutch - step, Math.min(state.clutch + step, pedal));
            state.clutchByPlayer = true;
            return;
        }
        // 少しでも引いていれば切る（引き量でクラッチを半分にはしない）。運転者が切らない設定にしていれば繋いだまま
        boolean handbrake = input.handbrakeClutch() && state.handbrake > 0.0 && spec.driveBias() > 0.0;
        // MT は発進の滑りの域（止まりかけ）でブレーキを踏んだら切る。繋いだままだと
        // ブレーキを踏んで全開にしたときストール回転のトルクがブレーキに勝ち、車が這い出す
        // （既定の車で 1.5 秒に 4m）。切っておけば踏んだまま回転を上げ、離して繋ぐ発進になる。
        // AT は W と S を同時に押すとブレーキが効かない作りなので要らない
        boolean braking = spec.isManual() && state.brake > 0.0 && state.converterSlipping;
        double target = handbrake || braking ? 0.0 : 1.0;
        if (target > state.clutch) {
            // キーやボタンで切っていたクラッチを離した直後は、蹴り出せるよう切るのと同じ速さで繋ぐ
            // （キーは離すと入力が「クラッチ無し」へ戻るので、ここへ来る）。自動で切れたぶんはゆっくり繋ぐ
            double seconds = state.clutchByPlayer ? CLUTCH_RELEASE_SECONDS : CLUTCH_ENGAGE_SECONDS;
            state.clutch = Math.min(target, state.clutch + dt / seconds);
        } else {
            state.clutch = Math.max(target, state.clutch - dt / CLUTCH_RELEASE_SECONDS);
            // 繋がりきったか、自動の切りが引き継いだ
            state.clutchByPlayer = false;
        }
    }

    /**
     * クラッチがどれだけ繋がっているか。両端で傾きが 0 になるよう均してある。
     *
     * <p><b>マニュアルのニュートラルは完全に切れているのと同じ。</b>こうしておくと、
     * エンジンが車輪の回転（＝0）へ引き戻されなくなり、<b>空ぶかしできる</b>。</p>
     *
     * <p><b>オートマのニュートラルでは切らない。</b>あちらの段 0 は「後退中に W を踏んだ」
     * ときに通る<b>過渡的な状態</b>。ここで切ると、
     * 止まりきって 1 速へ入る瞬間に<b>2600rpm のままクラッチミートになって車が飛び出す</b>
     * （実測で制動＋フルロックの車体スリップ角が 33.5→71.1 度）。</p>
     */
    private static double clutchEngagement(CarSpec spec, CarState state) {
        if (state.gear == 0 && spec.isManual()) {
            return 0.0;
        }
        double engagement = smoothstep(state.clutch);
        // 回転を合わせないマニュアルは、変速の間クラッチを切っている。エンジンは車輪から離れて
        // 自分のトルクで回り（W を押せば吹け上がる＝ヒール＆トゥ）、繋ぐときに回転差のぶんが
        // 駆動輪へ掛かる（clutchTorque）。シフトダウンで合わせなければ後輪が一瞬ロックする
        return shiftsWithClutch(spec) ? engagement * shiftEngagement(spec, state) : engagement;
    }

    /**
     * 滑っているクラッチが伝えるトルク [N*m]。あわせてエンジン自身の回転を進める。
     *
     * <p>ペダルが戻ったぶんだけ回転を揃えにいき、<b>そのために要るトルクをそのまま車へ渡す</b>。
     * これでエンジンの角運動量が車へ伝わる——以前は回転数を車輪側の値へ混ぜているだけだったので、
     * 7000rpm から繋いでもエンジンの運動エネルギー 67kJ がまるごと捨てられ、
     * <b>車はぴくりとも動かなかった</b>（実測で速度変化 0.0000m/s）。</p>
     *
     * <p><b>「回転を揃えるのに要るトルク」を慣性だけから求めてはいけない。</b>
     * 駆動系には路面からの反力が掛かっているので、それを無視すると<b>必要なトルクを
     * 大きく低く見積もる</b>。エンジンと駆動系の換算慣性で解いたときは、伝達トルクが
     * エンジンの出力の 1 割ほどにしかならず、<b>回転が永久に揃わないまま直結に戻れなくなった</b>
     * ——サイドブレーキを一度引くと、そのあとずっと駆動トルクが 728〜1291N·m
     * （本来 4400N·m）に落ちて<b>アクセルを踏んでもドリフトを維持できない</b>という形で出た。
     * ペダルの戻りを「揃える速さ」として与えれば、路面の反力を知らなくても必ず揃う。</p>
     *
     * <p>クラッチを切っているとき（サイドブレーキ）とニュートラルでは容量が 0 になるので、
     * 伝達 0・エンジンは生のトルクだけで回る＝空ぶかしになる。<b>場合分けは要らない。</b></p>
     *
     * @param torque エンジンが出している生のトルク（車輪へ伝わる前）
     * @param target 繋がった先の回転数 [rpm]。アイドルで下支えした車輪側の回転
     * @param spinDown 切れていてアクセルも離しているとき、アイドルへ戻すか（回転合わせが煽っている間は false）
     */
    private static double clutchTorque(CarSpec spec, CarState state, double dt,
                                       double torque, double target, boolean spinDown) {
        double engineOmega = state.engineRpm * 2.0 * Math.PI / 60.0;
        double targetOmega = target * 2.0 * Math.PI / 60.0;
        double inertia = spec.engineInertia();
        double engagement = clutchEngagement(spec, state);

        // ペダルが戻ったぶんだけ回転を揃えにいく。<b>そのために要るトルクが、そのまま
        // クラッチが伝えるトルクになる</b>——エンジンが失った角運動量が車へ渡る。
        // エンジン自身が出しているトルクはそこへ足す（滑っていても駆動は伝わる）
        double sync = Math.min(1.0, dt / CLUTCH_SYNC_SECONDS);
        double wanted = engineOmega + (targetOmega - engineOmega) * engagement * sync;
        double transmitted = torque + inertia * (engineOmega - wanted) / dt;

        // クラッチが伝えられる上限。ここで頭打ちになるぶんが滑りとして残る
        double capacity = CLUTCH_CAPACITY * spec.peakTorque() * engagement;
        transmitted = Math.max(-capacity, Math.min(capacity, transmitted));

        // 伝えられなかったぶんでエンジンが回る（吹け上がる／落ちる）
        double next = engineOmega + dt * (torque - transmitted) / inertia;
        state.engineRpm = Math.max(spec.idleRpm(),
                Math.min(spec.redlineRpm(), next * 60.0 / (2.0 * Math.PI)));
        // 完全に切れていてアクセルも離している（ニュートラル・サイドブレーキ・回転合わせ無しの変速）
        if (engagement <= 0.0 && torque <= 0.0 && spinDown) {
            spinDownFreeEngine(spec, state, dt);
        }
        return transmitted;
    }

    /**
     * 発進の滑りが伝えるトルク [N*m]（駆動側へ出ていく値）。あわせてエンジン自身の回転を進める。
     *
     * <p>AT はトルクコンバータ、MT は自動で繋ぐクラッチ。<b>どちらもプレイヤーは操作しない</b>。
     * エンジンが受け止める負荷を回転数の 2 乗で増やし、全開で {@link #stallRpm} に釣り合わせる。
     * 止まっていても W を押せばエンジンはストール回転まで回り込み、そのトルクで発進する。
     * 以前はエンジンをアイドルに貼り付けたまま直結していたので、発進はアイドルのトルクだけで、
     * そのあとは 1 速に換算した重い慣性を引きずりながら回転が上がっていた。</p>
     *
     * <p>AT は止まった状態でトルクを {@link #STALL_TORQUE_RATIO} 倍にし、速度比が
     * {@link #COUPLING_SPEED_RATIO} に届くまでに 1 倍へ戻す。滑りで捨てているエネルギーの
     * 一部を回転の遅い側のトルクに変えているだけなので、エネルギーは増えない。</p>
     *
     * <p><b>アクセルを離したら何も伝えない</b>（実車の AT のニュートラル制御に近い）。エンジンは自分の
     * 内部の摩擦でアイドルへ戻る（{@link #spinDownFreeEngine}。マニュアルのニュートラルで空ぶかししたときと同じ）。</p>
     * <ul>
     *   <li><b>離しても負荷を残すと、空吹かしの勢いで押し出される。</b>本物のトルコンはそうなるが、
     *   駐車で W を 0.15 秒叩くと、叩いている間は 0.03m しか進まず、<b>離したあとにエンジンの
     *   回転エネルギーで 3.7m 進んだ</b>（直結のころは 1.0m）。キーボードでは位置を合わせられない</li>
     *   <li><b>アイドルで負荷を 0 にする形（回転数の 2 乗からアイドルの 2 乗を引く）も使えない。</b>
     *   離したあとの押し出しは同じで、踏んだ直後にエンジンだけが先に吹け上がるぶん悪くなる</li>
     *   <li>離して負荷が消えるので、<b>クリープはしない</b>。この AT は止まっているときの S がバックなので、
     *   クリープすると止まっていられない</li>
     * </ul>
     *
     * <p>エンジン側の剛性は全開・ストール回転で 1 刻みあたり 0.2 程度なので、陽に解いて安定する。</p>
     *
     * @param torque       エンジンが出している生のトルク（車輪へ伝わる前）
     * @param turbineRpm   駆動側の回転をエンジン側へ換算した回転数（アイドルで下支えしない値）
     * @param accelerating アクセルを踏んでいるか
     */
    private static double converterTorque(CarSpec spec, CarState state, double dt,
                                          double torque, double turbineRpm, boolean accelerating) {
        double idle = spec.idleRpm();
        double stall = stallRpm(spec);
        double load = state.engineRpm / stall;
        // 全開ならストール回転で釣り合う。上限はクラッチと同じ（サイドブレーキで空吹かしした
        // あとに繋いでも、エンジンを一瞬で引きずり下ろさないように）
        double impeller = accelerating
                ? Math.min(spec.engineTorque(stall) * load * load, CLUTCH_CAPACITY * spec.peakTorque())
                        * clutchEngagement(spec, state)
                : 0.0;

        double engineOmega = state.engineRpm * 2.0 * Math.PI / 60.0;
        double next = engineOmega + dt * (torque - impeller) / spec.engineInertia();
        state.engineRpm = Math.max(idle, Math.min(spec.redlineRpm(), next * 60.0 / (2.0 * Math.PI)));
        if (!accelerating) {
            spinDownFreeEngine(spec, state, dt);
        }

        double stallRatio = spec.isManual() ? 1.0 : STALL_TORQUE_RATIO;
        double speedRatio = turbineRpm / Math.max(idle, state.engineRpm);
        double multiplication = stallRatio
                - (stallRatio - 1.0) * Math.min(1.0, speedRatio / COUPLING_SPEED_RATIO);
        return impeller * multiplication;
    }

    /**
     * アクセルを戻したときのエンジンブレーキ [N*m]（正の値。エンジンを止める向き）。
     *
     * <p>摩擦とポンプ損失は<b>低い回転でもすでに大きく</b>、そこから回転数にほぼ比例して増える。
     * レブリミットで {@code engineBrakeTorque}、アイドルの少し上でその
     * {@link #ENGINE_BRAKE_IDLE_SHARE} 倍。以前は「アイドルより上のぶんに比例」で、低い回転では
     * ほぼ 0 だったので、2 速 3500rpm で離しても 0.28m/s² しか効かなかった（実車は 1〜3m/s²）。</p>
     *
     * <p><b>アイドルでは 0 にする</b>——アイドル制御が自分の摩擦を打ち消している。アイドルで
     * 効かせると、停車中（アイドルで下支えしている）にも車輪へトルクが掛かり続け、止まっている車が
     * ノーズダウンし（-0.017 度）、停止中に舵を切るだけで少し動いた。0 へは
     * {@link #ENGINE_BRAKE_FADE_RPM} かけて滑らかに落とす（段差にすると直結の境目で車が揺れる）。</p>
     */
    /**
     * 踏んでいるときに回転の上限（{@link #revLimit}）で頭打ちにする。上限の {@link #REV_LIMIT_BAND} 手前から
     * 駆動を絞り、上限を超えたらエンジンブレーキで引き戻す。
     *
     * <p><b>ちょうど上限で 0 にするだけでは効かなかった。</b>上限の速さ（{@code maxReverseSpeed}）で頭を
     * 押さえているので回転数は上限の手前で止まり、判定は毎回「まだ手前」になって全開のまま押し付けていた
     * （バックで 3 秒のうちに 57.5 km/h へ張り付き、駆動は全開のまま）。</p>
     */
    private static double limitedTorque(CarSpec spec, double rpm, double limit) {
        if (rpm >= limit) {
            return -engineBrakeTorque(spec, rpm);
        }
        double torque = spec.engineTorque(rpm);
        double room = limit - rpm;
        return room < REV_LIMIT_BAND ? torque * room / REV_LIMIT_BAND : torque;
    }

    /**
     * 踏んでいるときの回転の上限。前進はレブリミット、<b>後退はその {@link #REVERSE_RPM_SHARE}</b>。
     * 後退は 1 速と同じギア比なので、レブまで回せると 1 速と同じ勢いで後ろへ走ってしまう（初期の車で 57.5 km/h）。
     * 実車の AT と同じく、後退では回転を低く抑える。
     */
    private static double revLimit(CarSpec spec, int gear) {
        return gear == -1 ? spec.redlineRpm() * REVERSE_RPM_SHARE : spec.redlineRpm();
    }

    private static double engineBrakeTorque(CarSpec spec, double rpm) {
        double above = rpm - spec.idleRpm();
        if (above <= 0.0) {
            return 0.0;
        }
        double range = Math.max(1.0, spec.redlineRpm() - spec.idleRpm());
        double shape = ENGINE_BRAKE_IDLE_SHARE + (1.0 - ENGINE_BRAKE_IDLE_SHARE) * Math.min(1.0, above / range);
        return spec.engineBrakeTorque() * shape * smoothstep(Math.min(1.0, above / ENGINE_BRAKE_FADE_RPM));
    }

    /**
     * 切り離されたエンジンの回転をアイドルへ戻す（{@link #FREE_REV_SPINDOWN_SECONDS}）。
     * 指数で落とすので、刻みが粗くてもアイドルを割り込まない。
     */
    private static void spinDownFreeEngine(CarSpec spec, CarState state, double dt) {
        double above = state.engineRpm - spec.idleRpm();
        if (above > 0.0) {
            state.engineRpm = spec.idleRpm() + above * Math.exp(-dt / FREE_REV_SPINDOWN_SECONDS);
        }
    }

    /** 発進でエンジンが回り込む回転数 [rpm]（ストール回転）。トルク曲線とアイドルから決まる。 */
    private static double stallRpm(CarSpec spec) {
        return Math.max(spec.peakTorqueRpm() * STALL_FRACTION, spec.idleRpm() * MIN_STALL_OVER_IDLE);
    }

    /**
     * 駆動系がどれだけ繋がっているか。変速とクラッチの両方が掛かる。
     *
     * <p>駆動トルクと、車輪側へ換算したエンジンの慣性の<b>両方</b>にこれを掛けること。
     * 片方だけだともう片方に段差が残る。</p>
     *
     * <p><b>エンジンの回転そのものにはクラッチだけを掛ける</b>（変速は掛けない）。
     * 変速中も回転を車輪に追従させておかないと、シフトのたびにエンジンが吹け上がって
     * 回転計と排気音が跳ねる。切りたいのは<b>駆動</b>であって回転の繋がりではない。</p>
     */
    private static double shiftEngagement(CarSpec spec, CarState state) {
        if (state.shiftTimer <= 0.0) {
            return 1.0;
        }
        double duration = spec.shiftSeconds();
        if (duration <= 0.0) {
            return 1.0;
        }
        double progress = clamp01(1.0 - state.shiftTimer / duration);
        if (progress < SHIFT_RAMP) {
            return 1.0 - smoothstep(progress / SHIFT_RAMP);
        }
        if (progress > 1.0 - SHIFT_RAMP) {
            return smoothstep((progress - (1.0 - SHIFT_RAMP)) / SHIFT_RAMP);
        }
        return 0.0;
    }

    /** 両端で傾きが 0 になる補間。段差だけでなく折れ目も出したくないときに使う。 */
    private static double smoothstep(double x) {
        double t = clamp01(x);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    // ------------------------------------------------------------------
    // タイヤ
    // ------------------------------------------------------------------

    /**
     * 各輪が出す力を合計する。
     *
     * <p>タイヤは縦（駆動・制動）と横（旋回）でひとつのグリップを分け合う。合力の大きさが
     * 摩擦係数×接地荷重を超えたら、縦横まとめて同じ比率で削る——これが<b>摩擦円</b>。
     * 全開で加速しながらフルグリップで曲がることはできなくなり、アクセルを踏めば横が抜ける。</p>
     *
     * <p>縦力は車輪の回転から求める。駆動トルクで車輪が路面より速く回れば空転（滑り率が正）、
     * ブレーキで止まればロック（-1）。どちらも合力を飽和させるので横のグリップが消える。</p>
     */
    private static TireForces computeTireForces(CarSpec spec, CarState state, GroundContact contact,
                                                CarInput input, double dt) {
        if (!state.isGrounded()) {
            // 空中では車輪に路面からの反力が無い。回転はそのまま保つ（着地で滑り率が跳ねる）。
            // 摩擦の仕事率は 0 に戻す。踏み切りの値が残ると、跳んでいる間ずっと
            // 空中にタイヤ痕が引かれ、煙も出続けた
            java.util.Arrays.fill(state.wheelFrictionPower, 0.0);
            // 路面から受ける力の記録も 0 に戻す。残すと、跳んでいる間ずっとハンドルに踏み切りのときの手応えが
            // 返り（SteeringTorque）、空転したまま踏み切ると古い滑り率で TCS が空中でも絞り続けた
            java.util.Arrays.fill(state.wheelLateralForce, 0.0);
            java.util.Arrays.fill(state.wheelGripLimit, 0.0);
            java.util.Arrays.fill(state.wheelSlipAngle, 0.0);
            java.util.Arrays.fill(state.wheelSlipRatio, 0.0);
            return TireForces.NONE;
        }

        double brakeForce = commandedBrakeForce(spec, state, input);
        updateAbs(spec, state, contact, dt);

        // 先に 4 輪ぶんの接地の条件を揃える。差動制限は左右の輪の応答を両方知らないと解けない
        WheelContact[] contacts = new WheelContact[Wheel.VALUES.length];
        for (Wheel wheel : Wheel.VALUES) {
            contacts[wheel.ordinal()] = wheelContact(spec, state, contact, input, wheel, brakeForce, dt);
        }
        applyDifferential(spec, state, contact, contacts, input, dt);

        double longitudinal = 0.0;
        double lateral = 0.0;
        double yawMoment = 0.0;

        for (Wheel wheel : Wheel.VALUES) {
            int index = wheel.ordinal();
            WheelContact c = contacts[index];
            if (c == null) {
                // 浮いている輪は路面へ力を出せないが、駆動トルクでは回る。
                // ここで回さずに放置すると角速度が止まったままになり、
                // 差動制限が「こちらが遅い輪だ」と誤認してトルクを空転側へ送ってしまう
                // 配分（brakeShare）は spinFreeWheel が掛ける。ここでも掛けると 2 乗になり、浮いた輪だけ
                // ブレーキが数分の一しか効かなかった
                spinFreeWheel(spec, state, wheel, dt, brakeForce);
                continue;
            }
            double forwardOffset = c.forwardOffset;
            double rightOffset = c.rightOffset;
            double cos = c.cos;
            double sin = c.sin;
            double rollingSpeed = c.rollingSpeed;
            double slidingSpeed = c.slidingSpeed;
            double slipReference = c.slipReference;
            double lateralForce = c.lateralForce;
            double longitudinalStiffness = c.longitudinalStiffness;
            double inertia = c.inertia;
            double driveTorque = state.wheelDriveTorque[index];
            double brakeTorque = c.brakeTorque;

            double angularVelocity = advanceGrippingWheel(spec, state, wheel, dt, inertia,
                    driveTorque, brakeTorque, rollingSpeed, slipReference, longitudinalStiffness);
            double slipRatio = clampSlipRatio(
                    (angularVelocity * spec.wheelRadius() - rollingSpeed) / slipReference);
            double longitudinalForce = longitudinalStiffness * slipRatio;


            // 摩擦円。合力が上限を超えたぶんを縦横まとめて削る
            double gripLimit = c.gripLimit;
            double magnitude = Math.hypot(longitudinalForce, lateralForce);
            if (magnitude > gripLimit) {
                // 縦も横も剛性×荷重の直線なので、magnitude / gripLimit は
                // 「ピークの何倍まで滑っているか」（縦横を合わせた正規化スリップ）そのもの
                double overshoot = magnitude / gripLimit;
                double slidingNow = Math.hypot(angularVelocity * spec.wheelRadius() - rollingSpeed, slidingSpeed);
                double scale = gripLimit * slideGripFactor(spec, overshoot, slidingNow) / magnitude;
                longitudinalForce *= scale;
                lateralForce *= scale;

                // 滑っている間、路面が返す縦力は車輪の回転にほぼ依らない一定値になる。
                // そうなると方程式は固くなくなるので、ここだけ素直に積分してよい。
                // 掴みきれなかったぶんのトルクが車輪を空転（またはロック）させる
                angularVelocity = clampAngularVelocity(spec,
                        state.wheelAngularVelocity[index] + dt / inertia
                                * (driveTorque + brakeTorque - longitudinalForce * spec.wheelRadius()),
                        rollingSpeed, slipReference);
                slipRatio = clampSlipRatio(
                        (angularVelocity * spec.wheelRadius() - rollingSpeed) / slipReference);
            }

            state.wheelAngularVelocity[index] = clampToRedline(spec, state, wheel, angularVelocity);
            state.wheelSlipRatio[index] = slipRatio;

            // 接地面で捨てている摩擦の仕事率。タイヤの力 × 実際の滑り速度。
            // 滑り角ではなく速度を使うので、止まりかけでは自然に 0 へ落ちる
            double slipSpeed = Math.hypot(angularVelocity * spec.wheelRadius() - rollingSpeed, slidingSpeed);
            state.wheelFrictionPower[index] = Math.hypot(longitudinalForce, lateralForce) * slipSpeed;
            state.wheelLateralForce[index] = lateralForce;
            state.wheelGripLimit[index] = gripLimit;
            state.wheelSlipAngle[index] = c.slipAngle;

            // タイヤの力を車体基準へ戻す。切れ角のぶん、縦力と横力が混ざる
            double bodyForward = longitudinalForce * cos - lateralForce * sin;
            double bodyRight = longitudinalForce * sin + lateralForce * cos;

            longitudinal += bodyForward;
            lateral += bodyRight;
            // 位置 (前後 a, 左右 b) に働く力 (前 Ff, 右 Fr) が生むヨーモーメントは Fr*a - Ff*b。
            // 左右で縦力が違えば（片輪だけ空転など）それもヨーを生む
            yawMoment += bodyRight * forwardOffset - bodyForward * rightOffset;
        }

        return new TireForces(longitudinal, lateral, yawMoment);
    }

    /**
     * 1 輪の、この刻みでの接地の条件。タイヤの力と、差動制限の見積もりの両方が使う。
     * 車輪の回転を進める前の値なので、どの輪から処理しても同じになる。
     */
    private static final class WheelContact {
        double forwardOffset;
        double rightOffset;
        double cos;
        double sin;
        double rollingSpeed;
        double slidingSpeed;
        double slipReference;
        double slipAngle;
        double lateralForce;
        double longitudinalStiffness;
        double gripLimit;
        double inertia;
        double brakeTorque;
    }

    /** 接地の条件を揃える。浮いている輪は null。 */
    private static WheelContact wheelContact(CarSpec spec, CarState state, GroundContact contact,
                                             CarInput input, Wheel wheel, double brakeForce, double dt) {
        int index = wheel.ordinal();
        double load = state.wheelLoad[index];
        if (load <= 0.0) {
            return null;
        }
        double forwardOffset = spec.wheelForwardOffset(wheel);
        double rightOffset = spec.wheelRightOffset(wheel);

        // 車輪の位置での速度。車体の回転ぶんが乗るので、前輪と後輪でずれる
        double wheelForward = state.forwardSpeed - rightOffset * state.yawRate;
        double wheelRight = state.lateralSpeed + forwardOffset * state.yawRate;

        // 速度をタイヤ自身の向きへ回してから測る。こうしておくと、
        // 後退時にタイヤが「前進している」と誤認して力の向きが反転するのを避けられる
        double steer = state.wheelSteerAngle[index];
        double cos = Math.cos(steer);
        double sin = Math.sin(steer);
        double rollingSpeed = wheelForward * cos + wheelRight * sin;
        double slidingSpeed = -wheelForward * sin + wheelRight * cos;

        // 縦横どちらの滑りも、速度が 0 に近づくと角度・比が跳ね上がる。
        // 分母に下限を入れて正則化する（これを怠ると、停止寸前にスリップ角が 90 度へ飛んで
        // 横力が摩擦円を食い潰し、発進もバックもできない車になる）
        double referenceSpeed = Math.max(Math.abs(rollingSpeed), SLIP_REFERENCE_SPEED);

        // 縦の滑り率だけは、転がり方向の速度ではなく<b>接地面が路面を擦る速さそのもの</b>で
        // 正規化する。転がり方向で割ると、車体が横を向くほど分母が cos(スリップ角) で
        // 痩せていき、同じ空転量が<b>実際より大きな滑り率</b>として出る。すると
        // 角速度の上限（clampAngularVelocity）が一緒に縮んで駆動輪が回れなくなり、
        // ギア比で直結しているエンジンまで引きずり下ろされる——
        // <b>深く横を向くほどエンジンの回転が落ちる</b>という形で出た（easy_drift・
        // TCS 切・3 速 25m/s で、スリップ角 60 度まで 6976rpm を保つのに 75 度で 3360rpm）。
        // 総速度で割れば分母は速度そのものなので痩せず、実測で 6984rpm と平らになる。
        // <b>グリップ走行では slidingSpeed ≈ 0 なので referenceSpeed と一致する</b>ため、
        // 0-100・最高速・制動距離・最大横 G・舵の立ち上がりはいずれも変わらない（実測で一致）。
        double slipReference = Math.max(Math.hypot(rollingSpeed, slidingSpeed),
                SLIP_REFERENCE_SPEED);

        // 横: スリップ角に比例して立ち上がる
        double slipAngle = Math.atan2(slidingSpeed, referenceSpeed);
        // タイヤが力に変える荷重。荷重感度のぶん、重い輪ほど割り引かれる。
        // 転がり抵抗と摩擦の仕事率は実際の荷重のまま
        double tireLoad = spec.tireLoadFactor(wheel, load);
        double corneringStiffness = spec.effectiveCorneringStiffness() * tireLoad;
        double lateralForce = -corneringStiffness * slipAngle;

        // 縦: まず車輪の回転をグリップしている前提で進め、滑り率を求める
        double longitudinalStiffness = spec.effectiveLongitudinalStiffness() * tireLoad;
        double inertia = effectiveWheelInertia(spec, state, wheel);
        // 制動力はブレーキ配分、転がり抵抗は接地荷重の比で分ける。
        // 荷重に比例させておくと、浮いている輪に転がり抵抗が掛からないのが自動で成り立ち、
        // 片輪だけ砂に落ちたときの左右差がそのままヨーモーメントになる
        double wheelBrakeForce = brakeForce * spec.brakeShare(wheel) * state.brakeRelease[index]
                + rollingResistanceForce(spec, contact, wheel, load)
                + handbrakeForce(spec, state, input, wheel);
        double gripLimit = spec.tireFriction() * contact.gripScale(wheel) * tireLoad;
        // キャンバー。路面に対するタイヤの傾きで、グリップの上限と横力が変わる
        double lean = wheelLean(spec, state, wheel);
        if (gripLimit > 0.0) {
            double side = Math.max(-1.0, Math.min(1.0, lateralForce / (CAMBER_SIDE_SHARE * gripLimit)));
            gripLimit *= camberGrip(lean, side);
        }
        // キャンバースラスト。傾いた側へ押す。転がっていないタイヤは押さない（止まって舵を切っただけで動き出さないように）
        lateralForce += camberThrust(tireLoad, gripLimit, lean) * (Math.abs(rollingSpeed) / referenceSpeed);
        // 路面は滑っている車輪を最大でグリップの上限まで回し返すので、そのぶんまでは効かせてよい
        double brakeTorque = brakeTorque(spec, state, wheel, dt, inertia, wheelBrakeForce,
                gripLimit * spec.wheelRadius());

        WheelContact c = new WheelContact();
        c.forwardOffset = forwardOffset;
        c.rightOffset = rightOffset;
        c.cos = cos;
        c.sin = sin;
        c.rollingSpeed = rollingSpeed;
        c.slidingSpeed = slidingSpeed;
        c.slipReference = slipReference;
        c.slipAngle = slipAngle;
        c.lateralForce = lateralForce;
        c.longitudinalStiffness = longitudinalStiffness;
        c.gripLimit = gripLimit;
        c.inertia = inertia;
        c.brakeTorque = brakeTorque;
        return c;
    }

    /**
     * キャンバースラストの係数 [1/rad]。荷重（荷重感度で割り引いたもの）に掛けて N/rad。コーナリングパワー係数
     * （12/rad）のおよそ 1/12 で、乗用車のタイヤの範囲。キャンバー 1° がスリップ角 0.08° ぶんの横力になる。
     */
    static final double CAMBER_STIFFNESS = 1.0;
    /**
     * キャンバースラストの上限（グリップの上限に対する比）。鬼キャン（-30°）で押す力がそのまま摩擦円を埋めると、
     * 左右で打ち消し合いながら縦のグリップが無くなり、加速もブレーキもできなくなる。2 割で頭打ちにすれば、
     * 縦には 98% が残る。数度のキャンバーでは上限に届かない（線形のまま）。
     */
    private static final double CAMBER_THRUST_SHARE = 0.2;

    /**
     * グリップがいちばん高くなる傾き [rad]。力を出している向き（曲がる側）へ 2° 倒れたところ。
     * 旋回中は接地面がタイヤの外側へ寄るので、少し内へ倒れていると接地面が平らになる。
     */
    static final double CAMBER_BEST = Math.toRadians(2.0);
    /**
     * 傾きのずれで落ちるグリップ [1/rad²]。最適から 5° ずれて 7% 落ちる。立っている（傾き 0）ときは最適より 1.1% 低い。
     * 13.2（5° で 1 割）では内輪の損が勝ちすぎ、前のキャンバーを -3° にすると舗装の最大横 G が 0.930→0.922 と落ちた。
     */
    static final double CAMBER_GRIP_LOSS = 9.0;
    /**
     * 横に使っているぶんを測る基準（グリップの上限に対する横力の比）。これより横へ使っていれば「曲がっている」とみなして
     * 曲がる側への傾きを得にする。まっすぐ（横力 0）では傾きはどちらへでも損になる（接地面が片側へ寄る）。
     */
    private static final double CAMBER_SIDE_SHARE = 0.3;
    /** キャンバーで落ちるグリップの下限（倍率）。 */
    private static final double CAMBER_GRIP_FLOOR = 0.5;
    /**
     * 車体のロールのうち、サスペンションの動きで打ち消されてタイヤに残らない割合（独立懸架）。ストラットで 2〜3 割、
     * ダブルウィッシュボーンで 5〜7 割。リジッドアクスルはタイヤが路面に沿ったままなので、ロールが傾きにならない。
     */
    private static final double ROLL_CAMBER_RECOVERY = 0.4;

    /**
     * その輪の、路面に対する傾き [rad]。右へ傾くのが正（タイヤの上が右）。
     *
     * <p>静的キャンバー（左右で向きが逆）＋車体のロールのうちサスで打ち消されなかったぶん＋キャスター（前輪だけ、
     * {@link CarSpec#casterLean}）。ロールは路面に対する傾きなので、左右のサスの長さの差から取る（坂の傾きは入らない）。</p>
     */
    static double wheelLean(CarSpec spec, CarState state, Wheel wheel) {
        Wheel left = wheel.isFront() ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT;
        Wheel right = wheel.isFront() ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT;
        double lenLeft = state.suspensionLength[left.ordinal()];
        double lenRight = state.suspensionLength[right.ordinal()];
        double body = spec.isSolidAxle(wheel) ? 0.0 : bodyLean(spec, wheel, lenLeft, lenRight);
        return wheelLeanOnBody(spec, wheel, state.wheelSteerAngle[wheel.ordinal()], lenLeft, lenRight) + body;
    }

    /**
     * その輪の、<b>車体に対する</b>傾き [rad]。右へ傾くのが正。描画はこれで車体に付いたタイヤを倒す
     * （車体はもう路面に対して傾いて描かれているので、物理の {@link #wheelLean} からそのぶんを引いたもの）。
     *
     * <p>独立懸架はロールのうちサスが打ち消すぶん（{@link #ROLL_CAMBER_RECOVERY}）だけ車体に逆らって起き上がる。
     * リジッドアクスルは軸ごと傾くので、ここでは何もしない（軸の傾きは描画が別に掛ける）。</p>
     *
     * @param tireSteer そのタイヤの切れ角 [rad]（正で右）
     * @param lenLeft   その軸の左のサスの長さ [m]
     * @param lenRight  その軸の右のサスの長さ [m]
     */
    public static double wheelLeanOnBody(CarSpec spec, Wheel wheel, double tireSteer, double lenLeft, double lenRight) {
        // ネガティブ（負）は上が車の内側。左輪なら右へ、右輪なら左へ倒れる
        double lean = wheel.isLeft() ? -spec.camber(wheel) : spec.camber(wheel);
        if (!spec.isSolidAxle(wheel)) {
            lean -= bodyLean(spec, wheel, lenLeft, lenRight) * ROLL_CAMBER_RECOVERY;
        }
        if (wheel.isFront()) {
            lean += spec.casterLean(tireSteer);
        }
        return lean;
    }

    /** その軸の位置での、路面に対する車体の傾き [rad]。右が縮んでいれば右へ傾く（正）。 */
    private static double bodyLean(CarSpec spec, Wheel wheel, double lenLeft, double lenRight) {
        return (lenLeft - lenRight) / spec.trackWidth(wheel);
    }

    /** キャンバースラスト [N]。小さい傾きでは {@link #CAMBER_STIFFNESS} の線形で、大きい傾きでは上限へ寄る。 */
    private static double camberThrust(double tireLoad, double gripLimit, double lean) {
        double cap = CAMBER_THRUST_SHARE * gripLimit;
        if (cap <= 0.0) {
            return 0.0;
        }
        return cap * Math.tanh(CAMBER_STIFFNESS * tireLoad * lean / cap);
    }

    /**
     * キャンバーで変わるグリップの倍率。
     *
     * @param lean 路面に対する傾き [rad]。右が正
     * @param side 横に使っている向きと量（-1〜1）。右へ押していれば正
     */
    static double camberGrip(double lean, double side) {
        double g = 1.0 + CAMBER_GRIP_LOSS * (2.0 * CAMBER_BEST * lean * side - lean * lean);
        // 鬼キャン（-30°）でまっすぐ走るとここに張り付く。グリップは半分になるが走れなくはない
        return Math.max(CAMBER_GRIP_FLOOR, Math.min(1.1, g));
    }

    /**
     * 機械式の差動制限（クラッチ式 LSD）。左右の駆動輪のトルクをやり取りする。
     *
     * <p>そのままだと左右へ等トルクに配れるだけで、これは<b>オープンデフ</b>。コーナーで
     * 内輪の荷重が抜けると、その輪が空転してしまい外輪へ駆動力を渡せない。</p>
     *
     * <p><b>摩擦として解く。</b>クラッチは容量に届くまでは<b>滑らずに締結</b>し、左右を同じ回転に
     * 縛る——そのために要るぶんだけトルクを移す。容量を超えたら滑り、容量ぶんを速い側から遅い側へ移す。
     * 容量はイニシャルトルク（予圧）＋軸のトルクに比例する分（カム式）で、アクセルを戻したときの効きは
     * {@code diffCoastRatio} で変えられる（0 で 1way、0.5 で 1.5way、1 で 2way）。</p>
     *
     * <p>以前は回転差に比例して移していた（1rad/s あたり 40N·m）。旋回中の左右の回転差は
     * 20m/s・半径 60m でも 1.3rad/s しかないので、<b>普段の走りではロック率も予圧も 1way/2way も
     * 効いていなかった</b>（ロック率 0.5 と「1.0＋予圧 150」の挙動が小数まで一致した）。</p>
     *
     * <p><b>締結に要るトルクは、タイヤの反力込みで解くこと。</b>車輪の縦力は陰的に解いているので
     * （{@link #advanceGrippingWheel}）、次の角速度は加えたトルクに対して {@code ω' = A + B·τ} と線形になる。
     * 左右で {@code ω'} が揃う移し量は {@code (A_左 − A_右)/(B_左 + B_右)}。慣性だけで見積もると、
     * 路面が押し返すぶんを知らないので大きく外れる（クラッチで踏んだのと同じ地雷）。</p>
     *
     * <p>移すだけなので軸の合計トルクは変わらない。</p>
     */
    private static void applyDifferential(CarSpec spec, CarState state, GroundContact contact,
                                          WheelContact[] contacts, CarInput input, double dt) {
        // 前後を先に決める。左右のデフはそれぞれの軸に来たトルクを配り直すだけなので、後でよい
        lockCenter(spec, state, contacts, input, dt);
        lockAxle(spec, state, contacts, dt, Wheel.FRONT_LEFT, Wheel.FRONT_RIGHT);
        lockAxle(spec, state, contacts, dt, Wheel.REAR_LEFT, Wheel.REAR_RIGHT);
        // 機械式の LSD で揃えきれなかった空転を、ブレーキで抑える
        applyTractionBrake(spec, state, contact, contacts, dt, Wheel.FRONT_LEFT, Wheel.FRONT_RIGHT);
        applyTractionBrake(spec, state, contact, contacts, dt, Wheel.REAR_LEFT, Wheel.REAR_RIGHT);
        limitConverterSpin(spec, state, contact, contacts, dt);
    }

    /**
     * 発進の滑りの間だけ、駆動輪の滑り率を TCS の閾値で頭打ちにする。余ったトルクはブレーキで捨てる。
     *
     * <p>滑っている間はエンジンの慣性が車輪に乗らないので、車輪が軽い（1 速で 26→2.3kg·m²）。
     * アクセルを絞るだけの TCS では、エンジン回転の低下を介してしか駆動トルクが下がらず
     * 間に合わない。<b>3 刻み周期で空転と回復を繰り返し</b>、FR の発進が 0.42〜0.53G で振れて
     * 平均で 0.48G に落ちた（直結のころは 0.54G で平ら）。必要なトルクをタイヤの反力込みで解いて
     * （{@link #advanceGrippingWheel} の式を駆動トルクについて解く）1 刻みで目標の滑り率に置けば振れない。</p>
     *
     * <p>TCS を切っていれば何もしない（全開でホイールスピンする）。</p>
     *
     * <p><b>段の向きで見る。</b>後退の駆動トルクは負なので、正のトルクだけを見ていた頃は後退の発進が素通しで、
     * 上の空転と回復がそのまま出た（既定の 4WD・舗装の後退で 0.5〜2 秒の加速が 0.32G ±0.30、滑り率 0.83）。</p>
     */
    private static void limitConverterSpin(CarSpec spec, CarState state, GroundContact contact,
                                           WheelContact[] contacts, double dt) {
        if (!state.converterSlipping || !Double.isFinite(spec.tractionControlSlip())) {
            return;
        }
        double radius = spec.wheelRadius();
        double direction = driveDirection(state);
        for (Wheel wheel : Wheel.VALUES) {
            int index = wheel.ordinal();
            WheelContact c = contacts[index];
            // 段の向きを正にした駆動トルク
            double torque = state.wheelDriveTorque[index] * direction;
            if (c == null || torque <= 0.0) {
                continue;
            }
            // 閾値はピークの 0.9 倍なので、そこに置くとグリップを使い残す（FR の発進が 0.54→0.47G）。
            // 摩擦円の中で縦に使えるところまでは許す
            double usable = Math.sqrt(Math.max(0.0, c.gripLimit * c.gripLimit - c.lateralForce * c.lateralForce));
            double slip = Math.max(spec.tractionControlSlip() * aidSlipScale(spec, contact, wheel),
                    usable / c.longitudinalStiffness);
            double target = (c.rollingSpeed + direction * slip * c.slipReference) / radius;
            double implicitTerm = dt * c.longitudinalStiffness * radius * radius / (c.inertia * c.slipReference);
            double hold = ((target * (1.0 + implicitTerm) - state.wheelAngularVelocity[index]) * c.inertia / dt
                    - c.brakeTorque - c.longitudinalStiffness * radius * c.rollingSpeed / c.slipReference) * direction;
            state.wheelDriveTorque[index] = direction * Math.min(torque, Math.max(0.0, hold));
        }
    }

    /** 段が駆動する向き。後退の段で -1、ほかは 1。空転の向き（路面より速く回る向き）もこれで決まる。 */
    private static double driveDirection(CarState state) {
        return state.gear == -1 ? -1.0 : 1.0;
    }

    /**
     * ブレーキ LSD。トラクションコントロールの一部で、片輪だけ空転したらその輪にブレーキを掛ける。
     *
     * <p>オープンデフは左右へ同じトルクしか配れないので、旋回中に荷重の抜けた内輪が空転すると、
     * 外輪はまだ押せるのに駆動力を増やせない。空転している輪にブレーキを掛ければ、その反力の
     * ぶんデフが反対側へトルクを送れる。実車の TCS はエンジンを絞る前にこれをやる。</p>
     *
     * <p>以前の TCS はエンジンを絞るだけだったので、<b>内輪 1 輪の空転で 4 輪ぶんの駆動力を
     * まとめて落としていた</b>（既定の 4WD で、60km/h から右いっぱい＋全開のとき内前輪だけが
     * 滑り率 0.072 で空転し、アクセルが 0.78 まで絞られて横 G が 0.78 に落ちた）。
     * 入れた後は同じ条件で横 G 0.82・縦 G +0.30 → +0.34。片側だけ氷（μ0.15）の発進 0-60 は
     * 4WD 12.8 → 8.9 秒、FR 31.5 → 18.2 秒、FF 24.5 → 14.9 秒。直線の 0-100 と、
     * 舵＋全開・切り返しのスピンは変わらない。</p>
     *
     * <p><b>ここの「オープンデフ」は駆動力を固定の比で配るだけ</b>で、空転した輪の反力で
     * 反対側のトルクが頭打ちになるところまでは解いていない。そのため、ブレーキの効果は
     * 「空転輪のトルクを掛けたブレーキのぶん減らし、同じだけ反対側へ足す」として入れる。
     * 掛けるのはその輪の駆動トルクまで（ブレーキで逆向きに回させない）。</p>
     *
     * <p>目標は空転輪の滑り率を TCS の閾値の {@link #TRACTION_BRAKE_TARGET} 倍に抑えること。
     * 必要なトルクは {@link #lockAxle} と同じく、タイヤの反力込みの応答から解く。
     * TCS を切っている（{@code tractionControlSlip} 0）とき、サイドブレーキを引いているとき、
     * アクセルを戻しているときは効かない。</p>
     *
     * <p><b>後退でも働く</b>（段の向きを正にして同じ式を通す）。正のトルクだけを見ていた頃は、片側だけ氷の
     * 後退の発進で反対側へ回らなかった（4WD の 0-20 が前進 2.3 秒・後退 4.9 秒）。</p>
     */
    private static void applyTractionBrake(CarSpec spec, CarState state, GroundContact contact,
                                           WheelContact[] contacts, double dt, Wheel left, Wheel right) {
        int leftIndex = left.ordinal();
        int rightIndex = right.ordinal();
        double[] torque = state.wheelDriveTorque;
        double leftTarget = 0.0;
        double rightTarget = 0.0;
        // 段の向きを正にした駆動トルクで見る（後退の駆動トルクは負）
        double direction = driveDirection(state);
        double leftDrive = torque[leftIndex] * direction;
        double rightDrive = torque[rightIndex] * direction;
        boolean active = Double.isFinite(spec.tractionControlSlip())
                && spec.driveShare(left) > 0.0
                && state.handbrake <= 0.0
                && leftDrive + rightDrive > 0.0;
        if (active) {
            double[] leftResponse = wheelResponse(spec, state, contacts[leftIndex], left, dt);
            double[] rightResponse = wheelResponse(spec, state, contacts[rightIndex], right, dt);
            double leftNeed = brakeToHold(spec, contact, contacts[leftIndex], left,
                    leftResponse, rightResponse[0], direction);
            double rightNeed = brakeToHold(spec, contact, contacts[rightIndex], right,
                    rightResponse, leftResponse[0], direction);
            // 掛けるのは空転の深い側だけ。両側に掛けると移し合って打ち消す。
            // 量は反対側が受け取れるぶんまで（spareTorque）
            if (leftNeed > rightNeed) {
                leftTarget = Math.min(Math.min(leftNeed, Math.max(0.0, leftDrive)),
                        spareTorque(spec, state, contacts[rightIndex], right, direction));
            } else {
                rightTarget = Math.min(Math.min(rightNeed, Math.max(0.0, rightDrive)),
                        spareTorque(spec, state, contacts[leftIndex], left, direction));
            }
        }
        double response = 1.0 - Math.exp(-dt * TRACTION_BRAKE_RATE);
        state.tractionBrake[leftIndex] += (leftTarget - state.tractionBrake[leftIndex]) * response;
        state.tractionBrake[rightIndex] += (rightTarget - state.tractionBrake[rightIndex]) * response;

        // 油圧の遅れで目標より残っていても、その輪の駆動トルクより多くは掛けない
        double leftBrake = Math.min(state.tractionBrake[leftIndex], Math.max(0.0, leftDrive));
        double rightBrake = Math.min(state.tractionBrake[rightIndex], Math.max(0.0, rightDrive));
        torque[leftIndex] += direction * (rightBrake - leftBrake);
        torque[rightIndex] += direction * (leftBrake - rightBrake);
    }

    /**
     * その輪が摩擦円の中でまだ受け取れる駆動トルク [N·m]。
     *
     * <p><b>ブレーキ LSD が回したトルクを、反対側が使いきれるとは限らない。</b>後輪駆動で旋回中の
     * 外輪は横のグリップをほぼ使いきっているので、そこへ駆動力を足すと機械式 LSD と同じく
     * 尻が出る（FR・80km/h から右いっぱい＋全開で、最大の車体スリップ角が 6.7 → 11.1 度）。
     * 横に使っているぶんを引いた残りのうち、TCS が許すところ（ピークの 0.9 倍）までにする。
     * 後輪だけに掛ける。</p>
     */
    private static double spareTorque(CarSpec spec, CarState state, WheelContact c, Wheel wheel, double direction) {
        if (c == null) {
            return 0.0;
        }
        // 前軸は制限しない。外の前輪へ回しても曲がりにくくなる（アンダー側）だけで回りはしないうえ、
        // 舵の上限が前輪を横のピークに置いているので、制限すると何も回せなくなる。
        // 内前輪の空転が止まって横のグリップが戻るぶん、かえって曲がる（4WD・60km/h 全開で
        // 横 G 0.777 → 0.820。制限すると 0.777 のまま）
        if (wheel.isFront()) {
            return Double.POSITIVE_INFINITY;
        }
        double usable = c.gripLimit * TRACTION_SPARE_GRIP;
        double longitudinal = Math.sqrt(Math.max(0.0, usable * usable - c.lateralForce * c.lateralForce));
        double current = c.longitudinalStiffness * state.wheelSlipRatio[wheel.ordinal()] * direction;
        return Math.max(0.0, longitudinal - current) * spec.wheelRadius();
    }

    /**
     * 空転を目標の滑り率まで抑えるのに要るブレーキ [N·m]。空転していなければ 0。
     *
     * <p>浮いている輪は滑り率が出ないので、反対側の輪より速く回らないことを目標にする
     * （片輪が浮いたときの脱出）。</p>
     *
     * @param response この輪の {@link #wheelResponse}
     * @param partnerOmega 反対側の輪の、この刻みの後の角速度の見積もり
     * @param direction 段が駆動する向き（{@link #driveDirection}）。後退では角速度の大小が逆になる
     */
    private static double brakeToHold(CarSpec spec, GroundContact contact, WheelContact c, Wheel wheel,
                                      double[] response, double partnerOmega, double direction) {
        // 段の向きを正にした角速度で比べる
        double targetOmega;
        if (c == null) {
            targetOmega = partnerOmega * direction;
        } else {
            double allowed = spec.tractionControlSlip() * TRACTION_BRAKE_TARGET * aidSlipScale(spec, contact, wheel);
            // 反対側も同じだけ回っているなら、それは軸ごとの空転なのでエンジンを絞る側（TCS）の仕事。
            // ブレーキで片側へ寄せても、寄せた先が空転するだけになる
            targetOmega = Math.max((c.rollingSpeed * direction + allowed * c.slipReference) / spec.wheelRadius(),
                    partnerOmega * direction);
        }
        // ω' = A − B·brake を目標へ下ろす
        return Math.max(0.0, (response[0] * direction - targetOmega) / response[1]);
    }

    /**
     * センターデフ（四駆の前後）の差動制限。左右の {@link #lockAxle} と同じく<b>摩擦として解く</b>。
     *
     * <p>差動制限が無ければ前後へ {@code driveBias} どおりの固定比で配るだけで、これは
     * <b>オープンのセンターデフ</b>そのもの（入れる前の挙動）。荷重の軽い前軸が先に空転すると、
     * 後軸がまだ押せるのにトルクを増やせない。</p>
     *
     * <p>移す量は「前後の平均の回転を揃えるのに要るトルク」に、締結の強さから決まる割合
     * （{@link CarSpec#centerDiffLockFraction}）を掛けたもの。アクセルの有無に依らず、戻し側も同じ効き。
     * イニシャルトルクは持たない——強さと役目がほぼ重なり、どちらを触ればよいか分からなくなるため
     * （グランツーリスモもイニシャルを持つのは左右の LSD だけ）。</p>
     *
     * <p><b>締結の強さを「全体のトルクの何割まで移せるか」（左右の LSD と同じ容量の形）に
     * してはいけない。</b>前後のグリップはもともと近く、要る移し量は全体の 1 割にも届かないので、
     * 目盛りの 0.1 から上がすべて直結と同じになった（駆動配分 0.65 の車で実測）。
     * 要る量に対する割合なら、端から端まで意味を持つ。</p>
     *
     * <p><b>軸の応答は左右の輪から組む。</b>軸へ Δ 足すと左右へ半分ずつ行くので
     * （ここでは軸のデフはオープンとして見積もる）、軸の平均の角速度は
     * {@code (A左+A右)/2 + (B左+B右)/4·Δ}。</p>
     *
     * <p><b>サイドブレーキを引いている間は切る。</b>ラリー車の油圧サイドと同じ。締結したままだと、
     * 後輪を止めようとする力がセンターデフを通って前輪まで止めてしまい、サイドターンにならない。</p>
     */
    private static void lockCenter(CarSpec spec, CarState state, WheelContact[] contacts,
                                   CarInput input, double dt) {
        double fraction = spec.centerDiffLockFraction();
        if (!spec.isAwd() || fraction <= 0.0 || state.handbrake > 0.0) {
            return;
        }
        double[] torque = state.wheelDriveTorque;

        double[] fl = wheelResponse(spec, state, contacts[Wheel.FRONT_LEFT.ordinal()], Wheel.FRONT_LEFT, dt);
        double[] fr = wheelResponse(spec, state, contacts[Wheel.FRONT_RIGHT.ordinal()], Wheel.FRONT_RIGHT, dt);
        double[] rl = wheelResponse(spec, state, contacts[Wheel.REAR_LEFT.ordinal()], Wheel.REAR_LEFT, dt);
        double[] rr = wheelResponse(spec, state, contacts[Wheel.REAR_RIGHT.ordinal()], Wheel.REAR_RIGHT, dt);
        double frontA = (fl[0] + fr[0]) / 2.0;
        double frontB = (fl[1] + fr[1]) / 4.0;
        double rearA = (rl[0] + rr[0]) / 2.0;
        double rearB = (rl[1] + rr[1]) / 4.0;
        // 前から後ろへ transfer だけ移すと、前の平均 = 前A − 前B·transfer、後ろ = 後A + 後B·transfer
        double lockingTransfer = (frontA - rearA) / (frontB + rearB);
        double transfer = fraction * lockingTransfer;

        torque[Wheel.FRONT_LEFT.ordinal()] -= transfer / 2.0;
        torque[Wheel.FRONT_RIGHT.ordinal()] -= transfer / 2.0;
        torque[Wheel.REAR_LEFT.ordinal()] += transfer / 2.0;
        torque[Wheel.REAR_RIGHT.ordinal()] += transfer / 2.0;
    }

    private static void lockAxle(CarSpec spec, CarState state, WheelContact[] contacts, double dt,
                                 Wheel left, Wheel right) {
        // 駆動していない軸にはデフが無い。左右の車輪は完全に独立
        if (spec.driveShare(left) <= 0.0) {
            return;
        }
        int leftIndex = left.ordinal();
        int rightIndex = right.ordinal();

        double axleTorque = state.wheelDriveTorque[leftIndex] + state.wheelDriveTorque[rightIndex];
        double ratio = axleTorque < 0.0
                ? spec.diffLockRatio() * spec.diffCoastRatio()
                : spec.diffLockRatio();
        double capacity = spec.diffPreload() + ratio * Math.abs(axleTorque);
        if (capacity <= 0.0) {
            return;
        }

        double[] leftResponse = wheelResponse(spec, state, contacts[leftIndex], left, dt);
        double[] rightResponse = wheelResponse(spec, state, contacts[rightIndex], right, dt);
        // 左から右へ transfer だけ移すと、ω'左 = A左 − B左·transfer、ω'右 = A右 + B右·transfer
        double lockingTransfer = (leftResponse[0] - rightResponse[0]) / (leftResponse[1] + rightResponse[1]);
        double transfer = Math.max(-capacity, Math.min(capacity, lockingTransfer));

        state.wheelDriveTorque[leftIndex] -= transfer;
        state.wheelDriveTorque[rightIndex] += transfer;
    }

    /**
     * 車輪に掛かる駆動トルクを τ だけ足したときの次の角速度を {@code A + B·τ} で表した {A, B}。
     *
     * <p>グリップしていれば縦力が陰的に効くので B は小さく（路面が押し返す）、
     * 摩擦円を超えて滑っていれば縦力は一定なので {@code B = dt/I}。浮いている輪も {@code dt/I}。
     * 角速度の上限（滑り率・レブ）は入れていない。外れたぶんは次の刻みで解き直される。</p>
     */
    private static double[] wheelResponse(CarSpec spec, CarState state, WheelContact c, Wheel wheel, double dt) {
        int index = wheel.ordinal();
        double omega = state.wheelAngularVelocity[index];
        double drive = state.wheelDriveTorque[index];
        if (c == null) {
            double inertia = effectiveWheelInertia(spec, state, wheel);
            return new double[]{omega + dt / inertia * drive, dt / inertia};
        }
        double radius = spec.wheelRadius();
        double implicitTerm = dt * c.longitudinalStiffness * radius * radius / (c.inertia * c.slipReference);
        double gripping = (omega + dt / c.inertia
                * (drive + c.brakeTorque + c.longitudinalStiffness * radius * c.rollingSpeed / c.slipReference))
                / (1.0 + implicitTerm);
        double slipRatio = clampSlipRatio((gripping * radius - c.rollingSpeed) / c.slipReference);
        double longitudinalForce = c.longitudinalStiffness * slipRatio;
        if (Math.hypot(longitudinalForce, c.lateralForce) <= c.gripLimit) {
            return new double[]{gripping, dt / c.inertia / (1.0 + implicitTerm)};
        }
        // 滑っている。路面が返す縦力は摩擦円の上限でほぼ一定
        double saturated = Math.signum(longitudinalForce)
                * Math.sqrt(Math.max(0.0, c.gripLimit * c.gripLimit - c.lateralForce * c.lateralForce));
        double sliding = omega + dt / c.inertia * (drive + c.brakeTorque - saturated * radius);
        return new double[]{sliding, dt / c.inertia};
    }

    /** 接地していない輪を、駆動トルクとブレーキだけで回す。 */
    private static void spinFreeWheel(CarSpec spec, CarState state, Wheel wheel, double dt, double brakeForce) {
        int index = wheel.ordinal();
        double inertia = effectiveWheelInertia(spec, state, wheel);
        double brake = brakeTorque(spec, state, wheel, dt, inertia,
                brakeForce * spec.brakeShare(wheel) * state.brakeRelease[index], 0.0);
        double next = state.wheelAngularVelocity[index]
                + dt / inertia * (state.wheelDriveTorque[index] + brake);
        state.wheelAngularVelocity[index] = clampToRedline(spec, state, wheel, next);
        state.wheelSlipRatio[index] = 0.0;
        // 路面に触れていないので摩擦は生じない。空転していても煙は出ない
        state.wheelFrictionPower[index] = 0.0;
        state.wheelLateralForce[index] = 0.0;
        state.wheelGripLimit[index] = 0.0;
        state.wheelSlipAngle[index] = 0.0;
    }

    /**
     * 駆動輪の回転を、エンジンのレブリミットから決まる上限で抑える。
     *
     * <p>駆動輪はギア比でエンジンと直結しているので、エンジンが回れる以上には回らない。
     * 空転しても際限なく吹け上がらないのはこのため。</p>
     */
    private static double clampToRedline(CarSpec spec, CarState state, Wheel wheel, double angularVelocity) {
        double ratio = Math.abs(spec.totalRatio(state.gear));
        // 回りすぎる段へ落とした直後は、車輪とエンジンの間でクラッチが滑っている。抑えるのは
        // クラッチの役目（ここで抑えると車輪がロックする）
        if (spec.driveShare(wheel) <= 0.0 || ratio <= 0.0 || state.overRevSlipping) {
            return angularVelocity;
        }
        double max = spec.redlineRpm() * 2.0 * Math.PI / 60.0 / ratio;
        return Math.max(-max, Math.min(max, angularVelocity));
    }

    /**
     * グリップしている前提で車輪の回転を dt だけ進める。
     *
     * <p>グリップ域では縦力が滑り率に比例するため、方程式が非常に固くなる
     * （既定の諸元では時定数が 0.3ms 程度）。12.5ms 刻みで素直に積分すると必ず発散するので、
     * <b>タイヤの縦力だけ陰的に扱い</b>、次の角速度について解いた式を直接使う。
     * これで刻みを細かくせずに安定する。</p>
     *
     * <pre>
     *   I(ω' - ω)/dt = 駆動 + 制動 - Kx(ω'r - v)/V * r
     *   ω' = (ω + dt/I(駆動 + 制動 + Kx*r*v/V)) / (1 + dt*Kx*r^2/(I*V))
     * </pre>
     *
     * <p>滑り出したら縦力が一定になって固さが消えるので、呼び出し側で素直な積分に切り替える。</p>
     */
    private static double advanceGrippingWheel(CarSpec spec, CarState state, Wheel wheel, double dt,
                                               double inertia, double driveTorque, double brakeTorque,
                                               double rollingSpeed, double referenceSpeed,
                                               double longitudinalStiffness) {
        double radius = spec.wheelRadius();
        double angularVelocity = state.wheelAngularVelocity[wheel.ordinal()];

        double implicitTerm = dt * longitudinalStiffness * radius * radius / (inertia * referenceSpeed);
        double next = (angularVelocity + dt / inertia
                * (driveTorque + brakeTorque + longitudinalStiffness * radius * rollingSpeed / referenceSpeed))
                / (1.0 + implicitTerm);
        return clampAngularVelocity(spec, next, rollingSpeed, referenceSpeed);
    }

    /**
     * 車輪の回転を止める向きのトルク。
     *
     * <p>この 1 ステップで止まりきる以上には効かせない。行き過ぎると車輪が逆回転してしまう。</p>
     *
     * <p><b>止まりきるのに要るトルクには、路面が車輪を回し返すぶん（{@code roadTorque}）も入れること。</b>
     * 慣性のぶん（{@code |ω|·I/dt}）だけで頭打ちにすると、<b>軽い車輪ほど低速でブレーキが抜ける</b>。
     * 慣性 2.3kg·m² の車輪は 3m/s を割ったあたりから踏力の半分しか掛からず、FR の前輪
     * （エンジンにつながらず軽い）で 5m/s からの制動が 0.46G しか出ていなかった（4WD・FF は 0.68G）。</p>
     *
     * @param roadTorque 路面が車輪を回し返すトルクの上限 [N*m]。浮いている輪は 0
     */
    private static double brakeTorque(CarSpec spec, CarState state, Wheel wheel, double dt,
                                      double inertia, double brakeForce, double roadTorque) {
        double angularVelocity = state.wheelAngularVelocity[wheel.ordinal()];
        if (brakeForce <= 0.0 || angularVelocity == 0.0) {
            return 0.0;
        }
        double stoppingTorque = Math.abs(angularVelocity) * inertia / dt + roadTorque;
        return -Math.signum(angularVelocity)
                * Math.min(brakeForce * spec.wheelRadius(), stoppingTorque);
    }

    /** 滑り率が現実離れした値にならないよう角速度を抑える。 */
    private static double clampAngularVelocity(CarSpec spec, double angularVelocity,
                                               double rollingSpeed, double referenceSpeed) {
        double span = MAX_SLIP_RATIO * referenceSpeed;
        double max = (rollingSpeed + span) / spec.wheelRadius();
        double min = (rollingSpeed - span) / spec.wheelRadius();
        return Math.max(min, Math.min(max, angularVelocity));
    }

    /**
     * ピークの何倍まで滑ったところでグリップが落ちきるか。既定のタイヤ（μ1.0）なら縦は滑り率 0.67、横は約 57 度。
     *
     * <p>以前は 4 倍（滑り率 0.22・19 度）で、軽く滑っただけで落ちきっていた。実タイヤは少し越えた程度では
     * 数 % しか落ちず、落ちきるのは大きな空転かロック（滑り率 0.5〜1.0）。12 倍にすると、落ち幅 0.20 で
     * 滑り率 0.2 が 97%・0.5 が 84%・ロックが 80%、スリップ角 15 度が 98%・30 度が 91% になる。</p>
     */
    private static final double FALLOFF_FULL_OVERSHOOT = 12.0;
    /** 接地面の滑り速度がこれに届くまでは落ち込みを弱める [m/s]。止まりかけで正則化された角度に騙されないため */
    private static final double FALLOFF_SLIDE_SPEED = 1.0;

    /**
     * ピークを越えて滑っているときに、摩擦円の上限に掛ける倍率（1 以下）。
     *
     * <p>実タイヤの横力（縦力も）はピークを越えると下がる。ピークまでは直線のままにして、
     * そこから {@link #FALLOFF_FULL_OVERSHOOT} 倍までを smoothstep で {@code 1 - tireFalloff} へ落とす。
     * <b>ピーク以下は一切変えない</b>ので、グリップ走行の挙動はそのまま。</p>
     *
     * @param overshoot  ピークに対する正規化スリップ（1 を超えている前提）
     * @param slideSpeed 接地面が路面を擦る速さ [m/s]
     */
    private static double slideGripFactor(CarSpec spec, double overshoot, double slideSpeed) {
        if (spec.tireFalloff() <= 0.0) return 1.0;
        double t = Math.min(1.0, (overshoot - 1.0) / (FALLOFF_FULL_OVERSHOOT - 1.0));
        double shape = t * t * (3.0 - 2.0 * t);
        double gate = Math.min(1.0, slideSpeed / FALLOFF_SLIDE_SPEED);
        return 1.0 - spec.tireFalloff() * shape * gate;
    }

    private static double clampSlipRatio(double slipRatio) {
        return Math.max(-MAX_SLIP_RATIO, Math.min(MAX_SLIP_RATIO, slipRatio));
    }

    /**
     * ブレーキが車輪の回転を止める向きに掛ける力 [N]。常に正。
     *
     * <p>転がり抵抗はここには含めない。路面で変わるうえ接地荷重に比例するので、
     * 輪ごとに {@link #rollingResistanceForce} で足す。</p>
     */
    private static double commandedBrakeForce(CarSpec spec, CarState state, CarInput input) {
        // ダウンフォースで増えたグリップのぶん強く踏む。踏力が車重ぶんのままだと、
        // 高速ではタイヤの限界まで踏めない（ABS も介入しないまま制動距離が伸びる）
        double full = spec.brakeDecel() * spec.mass() * spec.aeroGripFactor(Math.abs(state.forwardSpeed));

        if (spec.isManual()) {
            // 段を自分で入れるので、S は前進中でも後退中でも純粋にブレーキ。
            // 向きは brakeTorque が車輪の回転を見て決める
            return full * state.brake;
        }
        if (input.throttle()) {
            // 後退中の W はブレーキ扱い。アクセルの踏み込み量をそのまま踏力に使う
            return state.forwardSpeed < -STOP_THRESHOLD ? full * state.throttle : 0.0;
        }
        if (input.brake()) {
            return state.forwardSpeed > STOP_THRESHOLD ? full * state.brake : 0.0;
        }
        return 0.0;
    }

    /**
     * サイドブレーキが掛ける力 [N]。
     *
     * <p><b>後輪だけに掛かり、ABS を通さない。</b>後輪をロックさせて車を回すための装置なので、
     * ロックを防ぐ ABS を通してしまっては意味がない。</p>
     */
    private static double handbrakeForce(CarSpec spec, CarState state, CarInput input, Wheel wheel) {
        if (state.handbrake <= 0.0 || wheel.isFront()) {
            return 0.0;
        }
        // 引き量に比例。後軸のダウンフォースのぶん強くする。でないと高速では後輪をロックできない
        return state.handbrake * spec.handbrakeDecel() * spec.mass() / 2.0
                * spec.axleAeroGripFactor(false, Math.abs(state.forwardSpeed));
    }

    /**
     * その輪に掛かる転がり抵抗 [N]。
     *
     * <p>諸元の {@code rollingResistance} は車全体の減速度なので、全輪ぶんを足すと
     * {@code rollingResistance * mass} に戻るよう、接地荷重の比で分ける
     * （全荷重の合計は 車重×g なので、荷重÷g がそのまま質量ぶんの取り分になる）。</p>
     */
    private static double rollingResistanceForce(CarSpec spec, GroundContact contact,
                                                 Wheel wheel, double load) {
        return spec.rollingResistance() * contact.rollingScale(wheel) * load / GRAVITY;
    }

    // ------------------------------------------------------------------
    // サスペンション
    // ------------------------------------------------------------------

    /**
     * サスペンション。各輪のバネとダンパーが出す力から、車体の上下・ピッチ・ロールを解く。
     *
     * <p>タイヤの力は接地面（高さ 0）に働くのに対し、その反作用は重心（高さ
     * {@code cgHeight}）に働く。この高さの差がモーメントになり、ブレーキで前が沈み、
     * コーナーで外側へ傾く——つまり荷重移動が生まれる。</p>
     *
     * <p>ロール側だけはタイヤの横力ではなく<b>実際に生じている横加速度</b>から求める。
     * 低速補正が速度を書き換えるので、低速域ではタイヤ力と実際の加速度が食い違い、
     * タイヤ力を使うと<b>1km/h でほとんど横 G が掛かっていないのに車体が数度傾く</b>。</p>
     */
    private static void updateSuspension(CarSpec spec, CarState state, GroundContact contact,
                                         TireForces forces, double dt) {
        double totalLoad = 0.0;
        double pitchMoment = 0.0;
        double rollMoment = 0.0;

        for (Wheel wheel : Wheel.VALUES) {
            int index = wheel.ordinal();
            double forwardOffset = spec.wheelForwardOffset(wheel);
            double rightOffset = spec.wheelRightOffset(wheel);

            // 地面が無い（NEGATIVE_INFINITY）ときは伸びが無限大になり、
            // 下の clamp で伸びきり長に落ちて荷重 0 になる
            double gap = state.hardpointHeight(forwardOffset, rightOffset)
                    - contact.groundHeight[index] - spec.wheelRadius();
            double length = Math.min(spec.suspensionMaxLength(), gap);
            state.suspensionLength[index] = Math.max(0.0, length);

            // gap が負ならストロークを使いきってバンプストップに乗っている
            double compression = spec.suspensionMaxLength() - length;
            double springTravel = Math.min(compression, spec.suspensionMaxLength());
            double bumpStopTravel = Math.max(0.0, compression - spec.suspensionMaxLength());

            // 地面が上下する速さ。坂を走ると、車が前へ進むぶんだけ足元の地面が上がり下がりする
            double ground = contact.groundHeight[index];
            double previousGround = state.previousGroundHeight[index];
            double groundSpeed = ground > Double.NEGATIVE_INFINITY && previousGround > Double.NEGATIVE_INFINITY
                    ? (ground - previousGround) / dt
                    : 0.0;
            state.previousGroundHeight[index] = ground;
            if (spec.isSolidAxle(wheel)) {
                // リジッドは左右をまとめて下で解く
                continue;
            }

            double load = 0.0;
            if (compression > 0.0) {
                // ダンパーはハードポイントが地面から離れる（＝伸びる）ほど荷重を減らす向きに効く。
                // 離れていれば伸び側、近づいていれば縮み側の係数。
                // <b>地面に対する速さで見ること。</b>車体だけの上下速度で見ると、坂を下る車は
                // 沈み続けているように見えて縮み側のダンパーが車体を押し上げ、30 度の下りでは
                // 9 割の時間 4 輪とも宙に浮いていた（上りでは逆に荷重が抜ける）
                double speed = state.hardpointVerticalSpeed(forwardOffset, rightOffset) - groundSpeed;
                load = spec.suspensionStiffness(wheel) * springTravel
                        + spec.bumpStopStiffness(wheel) * bumpStopTravel
                        - spec.suspensionDamping(wheel, speed > 0.0) * speed;
                // サスペンションは押すだけで引っ張れない。上限は停車時荷重の何倍かで置くので、
                // 荷重配分の軽い側は上限も低い
                load = Math.max(0.0, Math.min(spec.staticWheelLoad(wheel) * MAX_LOAD_FACTOR, load));
            }
            state.wheelLoad[index] = load;
        }

        for (boolean front : new boolean[]{true, false}) {
            if (spec.isSolidAxle(front ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT)) {
                solveSolidAxle(spec, state, contact, front, dt);
            }
        }

        applyAntiRollBars(spec, state);
        applyRollCenterTransfer(spec, state);

        for (Wheel wheel : Wheel.VALUES) {
            int index = wheel.ordinal();
            double load = state.wheelLoad[index];
            totalLoad += load;
            // 前側を持ち上げる力は鼻上げ、右側を持ち上げる力はロールを戻す向き
            pitchMoment += load * spec.wheelForwardOffset(wheel);
            rollMoment -= load * spec.wheelRightOffset(wheel);
        }

        // 荷重移動。前向きの力は鼻上げ（スクワット）、右向きの加速度は左下がり（外へ傾く）。
        // ロールの腕は重心高まるごとでよい——ロールセンターぶんは applyRollCenterTransfer が
        // 荷重の対として上で足してあり、それが逆向きのモーメントになって
        // 腕を（重心高 − ロール軸の高さ）へ縮める
        pitchMoment += forces.longitudinal() * spec.cgHeight();
        rollMoment -= state.lateralAcceleration * spec.mass() * spec.cgHeight();

        // ダウンフォース。前軸と後軸の位置で車体を下へ押す。輪の荷重へは直接足さない——
        // 車体が沈んでサスが縮むことで荷重が増える（バネを通る）ので、ピッチもそこから出る。
        // 速度は前後方向だけを見る。横を向いて滑っている車ではウイングに風が当たらない
        double frontDown = spec.downforce(true, state.forwardSpeed);
        double rearDown = spec.downforce(false, state.forwardSpeed);
        totalLoad -= frontDown + rearDown;
        pitchMoment -= frontDown * spec.wheelForwardOffset(Wheel.FRONT_LEFT)
                + rearDown * spec.wheelForwardOffset(Wheel.REAR_LEFT);

        state.verticalSpeed += (totalLoad / spec.mass() - GRAVITY) * dt;
        state.height += state.verticalSpeed * dt;

        state.pitchRate += (pitchMoment / spec.pitchInertia()) * dt;
        state.pitch = wrapAngle(state.pitch + state.pitchRate * dt);

        state.rollRate += (rollMoment / spec.rollInertia()) * dt;
        // ±180 度に巻き取る。裏返って回り続けたときに角度が青天井に増えるのを防ぐ
        // （同期する float の精度が落ちるうえ、立ち直りの向きも決められなくなる）
        state.roll = wrapAngle(state.roll + state.rollRate * dt);
    }

    // ------------------------------------------------------------------
    // リジッドアクスル
    // ------------------------------------------------------------------

    /**
     * リジッドアクスル。左右の輪を 1 本の車軸として、荷重とタイヤの位置を解く。
     *
     * <p><b>軸に質量を持たせない。</b>独立懸架の輪と同じく、毎ステップ力の釣り合いで位置を決める。
     * 質量を持たせて積分すると、軸とタイヤの組の固有振動数が高く、ゲームの刻み（12.5ms）では
     * 荷重がでたらめになったり発散したりした（実験で確認。1ms で積分した質量ありの軸とは、
     * 釣り合いで解いた軸の荷重が 1〜8 ポイントの差で一致した）。タイヤもたわまない拘束として扱うので、
     * 車高は独立懸架と変わらない。</p>
     *
     * <p>軸の位置は左右のタイヤ中心の高さ {@code (wL, wR)} で表す。軸に働く力は、内側の 2 本のバネ
     * （{@link CarSpec#SOLID_AXLE_SPRING_SPAN}）、タイヤの位置の縮みきり・伸びきり、スタビ（軸と車体の
     * 傾きの差に掛かるねじり）、タイヤの接地力で、質量が無いので必ず釣り合う。場合は 3 つ:</p>
     * <ol>
     *   <li><b>両輪接地</b> … 位置は地面で決まる。荷重を釣り合いから求め、両方 0 以上なら終わり</li>
     *   <li><b>片輪が浮く</b> … 接地している輪を支点に、浮いた輪の荷重が 0 になる高さを二分法で探す
     *       （浮いた輪を上げるほどその側のバネが縮んで荷重が増えるので、単調）</li>
     *   <li><b>両輪とも浮く</b> … タイヤの位置で伸びきった位置で吊る</li>
     * </ol>
     *
     * <p>軸が釣り合っているので、車体が受ける力とモーメントは「タイヤの荷重がタイヤの位置に掛かる」
     * と同じになる。そのため呼ぶ側は独立懸架と同じく {@code wheelLoad} を足し合わせればよい。</p>
     */
    private static void solveSolidAxle(CarSpec spec, CarState state, GroundContact contact, boolean front, double dt) {
        Wheel left = front ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT;
        Wheel right = front ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT;
        SolidAxle axle = new SolidAxle(spec, state, left, right, dt);
        double groundLeft = contact.groundHeight[left.ordinal()];
        double groundRight = contact.groundHeight[right.ordinal()];
        boolean hasLeft = groundLeft > Double.NEGATIVE_INFINITY;
        boolean hasRight = groundRight > Double.NEGATIVE_INFINITY;
        double radius = spec.wheelRadius();

        double[] hang = axle.hanging();
        boolean leftReaches = hasLeft && hang[0] < groundLeft + radius;
        boolean rightReaches = hasRight && hang[1] < groundRight + radius;

        double wL = hang[0];
        double wR = hang[1];
        if (leftReaches && rightReaches) {
            double[] loads = axle.loads(groundLeft + radius, groundRight + radius);
            if (loads[0] >= 0.0 && loads[1] >= 0.0) {
                wL = groundLeft + radius;
                wR = groundRight + radius;
            } else {
                // 荷重が負になった側が浮く。もう片方を支点に解く
                boolean pivotLeft = loads[0] >= loads[1];
                double[] pivot = pivotLeft
                        ? axle.pivot(true, groundLeft + radius, groundRight + radius)
                        : axle.pivot(false, groundRight + radius, groundLeft + radius);
                if (pivot != null) {
                    wL = pivot[0];
                    wR = pivot[1];
                } else {
                    // 解けなければ両輪接地のまま（荷重は下で 0 に丸める）
                    wL = groundLeft + radius;
                    wR = groundRight + radius;
                }
            }
        } else if (leftReaches || rightReaches) {
            double[] pivot = leftReaches
                    ? axle.pivot(true, groundLeft + radius, hasRight ? groundRight + radius : Double.NEGATIVE_INFINITY)
                    : axle.pivot(false, groundRight + radius, hasLeft ? groundLeft + radius : Double.NEGATIVE_INFINITY);
            if (pivot != null) {
                wL = pivot[0];
                wR = pivot[1];
            }
        }

        double[] loads = axle.loads(wL, wR);
        axle.remember(wL, wR);
        double lmax = spec.suspensionMaxLength();
        double cap = spec.staticWheelLoad(left) * MAX_LOAD_FACTOR;
        for (int side = 0; side < 2; side++) {
            Wheel wheel = side == 0 ? left : right;
            double centre = side == 0 ? wL : wR;
            double length = state.hardpointHeight(spec.wheelForwardOffset(wheel), spec.wheelRightOffset(wheel)) - centre;
            // タイヤの位置での長さ。止めもタイヤの位置にあるので、独立懸架と同じ範囲に収まる
            // （止めを押し込んだぶんのはみ出しは丸める）
            state.suspensionLength[wheel.ordinal()] = Math.max(0.0, Math.min(lmax, length));
            state.wheelLoad[wheel.ordinal()] = Math.max(0.0, Math.min(cap, loads[side]));
        }
    }

    /** リジッドアクスル 1 本ぶんの力の計算。{@link #solveSolidAxle} の中だけで使う。 */
    private static final class SolidAxle {
        private final CarSpec spec;
        private final CarState state;
        private final Wheel left;
        private final Wheel right;
        private final double dt;
        private final double halfTrack;
        private final double springOffset;
        private final double forward;

        SolidAxle(CarSpec spec, CarState state, Wheel left, Wheel right, double dt) {
            this.spec = spec;
            this.state = state;
            this.left = left;
            this.right = right;
            this.dt = dt;
            this.halfTrack = spec.trackWidth(left) / 2.0;
            this.springOffset = halfTrack * CarSpec.SOLID_AXLE_SPRING_SPAN;
            this.forward = spec.wheelForwardOffset(left);
        }

        /** 左右のタイヤ中心が (wL, wR) のとき、右へ y の位置の軸の高さ。 */
        private double axleHeight(double wL, double wR, double y) {
            return (wL + wR) / 2.0 + (y / halfTrack) * (wR - wL) / 2.0;
        }

        /** 片側のバネの長さ。side は 0 が左、1 が右。 */
        private double springLength(double wL, double wR, int side) {
            double y = side == 0 ? -springOffset : springOffset;
            return state.hardpointHeight(forward, y) - axleHeight(wL, wR, y);
        }

        /**
         * 片側のバネとダンパーが車体を押し上げる力。押すだけで引かない。
         * 縮みきりと伸びきりはここではなくタイヤの位置で止める（{@link #stopForce}）。
         */
        private double springForce(double length, int side) {
            Wheel wheel = side == 0 ? left : right;
            double lmax = spec.suspensionMaxLength();
            double compression = lmax - length;
            if (compression <= 0.0) {
                return 0.0;
            }
            double previous = state.solidAxleSpringLength[wheel.ordinal()];
            double speed = Double.isNaN(previous) ? 0.0 : (length - previous) / dt;
            double force = spec.suspensionStiffness(wheel) * Math.min(compression, lmax)
                    - spec.suspensionDamping(wheel, speed > 0.0) * speed;
            return Math.max(0.0, force);
        }

        /**
         * タイヤの位置の縮みきり（バンプストップ）と伸びきり（ショックの伸びきり）が車体を押し上げる力。
         * 負なら伸びきって軸を吊っている。
         *
         * <p><b>止めはタイヤの位置に置く。</b>バネの位置（内側）に置くと、軸が傾いたときに外側のタイヤが
         * それより大きく動き、ストロークを 27% 超えて車体へ食い込み、下へも同じだけ垂れた。
         * タイヤの位置で動ける範囲を独立懸架と同じ 0〜ストロークにそろえる。硬さもバンプストップと同じ。</p>
         */
        private double stopForce(double wheelCentre, Wheel wheel) {
            double lmax = spec.suspensionMaxLength();
            double length = state.hardpointHeight(forward, spec.wheelRightOffset(wheel)) - wheelCentre;
            if (length < 0.0) {
                return spec.bumpStopStiffness(wheel) * -length;
            }
            if (length > lmax) {
                return -spec.bumpStopStiffness(wheel) * (length - lmax);
            }
            return 0.0;
        }

        /**
         * タイヤ中心が (wL, wR) のときの左右の接地荷重。軸の上下とロールの釣り合いから。
         * 負なら、その輪は地面に引っ張られないと留まれない（＝浮く）。
         */
        double[] loads(double wL, double wR) {
            double forceLeft = springForce(springLength(wL, wR, 0), 0);
            double forceRight = springForce(springLength(wL, wR, 1), 1);
            // スタビ: 軸が車体より左上がりなら、軸を右上がりへ戻すねじり（車体は左上がりへ引かれる）
            double axleRoll = (wL - wR) / (2.0 * halfTrack);
            double torque = spec.antiRollStiffness(left) * 4.0 * halfTrack * halfTrack
                    * (axleRoll - Math.sin(state.roll));
            double stopLeft = stopForce(wL, left);
            double stopRight = stopForce(wR, right);
            double sum = forceLeft + forceRight + stopLeft + stopRight;
            double moment = springOffset * (forceLeft - forceRight) + halfTrack * (stopLeft - stopRight) + torque;
            return new double[]{sum / 2.0 + moment / (2.0 * halfTrack), sum / 2.0 - moment / (2.0 * halfTrack)};
        }

        /**
         * 両輪とも伸びきった位置（両輪とも浮いたとき）。タイヤの位置で伸びきるので、
         * 軸は車体と平行になり、内側のバネもちょうど伸びきる（力 0、スタビのねじりも 0）。
         */
        double[] hanging() {
            double lmax = spec.suspensionMaxLength();
            return new double[]{
                    state.hardpointHeight(forward, spec.wheelRightOffset(left)) - lmax,
                    state.hardpointHeight(forward, spec.wheelRightOffset(right)) - lmax};
        }

        /**
         * 片輪を支点に、もう片方の荷重が 0 になる高さを探す。
         *
         * @param pivotLeft 支点が左か
         * @param pivotHeight 支点の輪のタイヤ中心の高さ
         * @param freeFloor 浮く輪のタイヤ中心がこれより下へは行けない（地面）。無ければ負の無限大
         * @return {wL, wR}。支点の荷重が負になる（その輪も浮く）なら null
         */
        double[] pivot(boolean pivotLeft, double pivotHeight, double freeFloor) {
            int free = pivotLeft ? 1 : 0;
            // 浮く輪の荷重は、その輪を上げるほど増える。下端は地面か、十分下
            double lo = freeFloor > Double.NEGATIVE_INFINITY
                    ? freeFloor
                    : pivotHeight - 4.0 * spec.suspensionMaxLength() - 2.0 * halfTrack;
            if (freeLoad(pivotLeft, pivotHeight, lo, free) >= 0.0) {
                // 下端でもう荷重が正なら、地面に着いたまま（呼ぶ側の判断と食い違うときの保険）
                return together(pivotLeft, pivotHeight, lo, pivotLeft ? 0 : 1);
            }
            double step = 0.05;
            double hi = lo + step;
            for (int i = 0; i < 24 && freeLoad(pivotLeft, pivotHeight, hi, free) < 0.0; i++) {
                lo = hi;
                step *= 2.0;
                hi = lo + step;
            }
            for (int i = 0; i < 40; i++) {
                double mid = (lo + hi) / 2.0;
                if (freeLoad(pivotLeft, pivotHeight, mid, free) < 0.0) {
                    lo = mid;
                } else {
                    hi = mid;
                }
            }
            return together(pivotLeft, pivotHeight, hi, pivotLeft ? 0 : 1);
        }

        private double freeLoad(boolean pivotLeft, double pivotHeight, double freeHeight, int free) {
            return pivotLeft ? loads(pivotHeight, freeHeight)[free] : loads(freeHeight, pivotHeight)[free];
        }

        /** 支点の荷重が負でなければ {wL, wR}、負なら null。 */
        private double[] together(boolean pivotLeft, double pivotHeight, double freeHeight, int pivotSide) {
            double wL = pivotLeft ? pivotHeight : freeHeight;
            double wR = pivotLeft ? freeHeight : pivotHeight;
            return loads(wL, wR)[pivotSide] >= 0.0 ? new double[]{wL, wR} : null;
        }

        /** 次のステップのダンパーのために、いまのバネの長さを残す。 */
        void remember(double wL, double wR) {
            state.solidAxleSpringLength[left.ordinal()] = springLength(wL, wR, 0);
            state.solidAxleSpringLength[right.ordinal()] = springLength(wL, wR, 1);
        }
    }

    /**
     * 横転したまま<b>止まってしまった</b>ときの減衰。
     *
     * <p><b>起こす力は加えない。</b>転がる勢いを削るだけで、足を下へ向けるのは
     * サスペンションの仕事——タイヤが地面を押し返す力は、傾いた車体を水平へ戻す向きに
     * 働くので、勢いさえ削れば車は自分で起き上がる。</p>
     *
     * <p>効くのは 2 つそろったときだけ:</p>
     *
     * <ul>
     *   <li><b>ほとんど止まっている</b>（前後・横の合成速度が {@link #TUMBLE_SPEED_LIMIT} 以下）。
     *       転がっている最中は自由に転がってよい——事故の見え方には手を入れず、
     *       <b>収拾がつかなくなったところだけ収める</b>。以前は停止のしきい値（0.3m/s）で
     *       見ていたが、それだと横倒しのままゆっくり転がり続ける車がいつまでも収まらない</li>
     *   <li><b>大きく傾いている</b>（{@link #TUMBLE_START} から効きはじめ
     *       {@link #TUMBLE_FULL} で全開）。停まっている車の揺れ戻りまで殺さないため</li>
     * </ul>
     *
     * <p><b>接地は問わない。</b>以前は「空中で効かせるとジャンプで崩した体勢が勝手に
     * 直ってしまう」ため接地を条件にしていたが、<b>止まっていることを条件にした時点で
     * その心配は無くなる</b>——飛んでいる車には必ず速度があるので、空中で効くのは
     * 落下しているだけの車だけ。走行中に効かないことも速度の条件から自明になる。</p>
     *
     * <p>強さは車の性格ではなく「収拾のつかない姿勢から抜け出せるか」だけで決まるので、
     * 諸元には持たせず {@link #TUMBLE_DAMPING_PER_TICK} に固定してある。</p>
     */
    private static void dampTumbling(CarSpec spec, CarState state, double dt) {
        // ほとんど止まっているときだけ。勢いよく転がっている最中は削らない
        if (Math.hypot(state.forwardSpeed, state.lateralSpeed) > TUMBLE_SPEED_LIMIT) {
            return;
        }
        // 車体の上向きと世界の上向きのなす角。水平で 0、裏返しで π
        double upright = Math.cos(state.pitch) * Math.cos(state.roll);
        double tilt = Math.acos(Math.max(-1.0, Math.min(1.0, upright)));
        if (tilt <= TUMBLE_START) {
            return;
        }
        double blend = Math.min(1.0, (tilt - TUMBLE_START) / (TUMBLE_FULL - TUMBLE_START));
        blend = blend * blend * (3.0 - 2.0 * blend); // 効きはじめを滑らかに

        // 「1 ティックで 30%」を刻み幅へ割り直す。サブステップ数を変えても効きが変わらない
        double perStep = 1.0 - Math.pow(1.0 - TUMBLE_DAMPING_PER_TICK, dt / TICK_SECONDS);
        double decay = Math.min(1.0, blend * perStep);
        state.rollRate -= state.rollRate * decay;
        state.pitchRate -= state.pitchRate * decay;
    }

    /**
     * 止まって横転しているときに、1 ティックで角速度がどれだけ減るか。
     *
     * <p>走行中も効かせていた頃は<b>接地しているのがぶつかった一瞬だけ</b>だったので
     * 8 割ぶん削らないと収まらなかった。止まってからだけ効かせるならずっと接地して
     * いるので、この強さで足りる。</p>
     */
    private static final double TUMBLE_DAMPING_PER_TICK = 0.30;

    /** 横転の減衰が効く速さの上限 [m/s]。10km/h。 */
    private static final double TUMBLE_SPEED_LIMIT = 10.0 / 3.6;

    /**
     * 横転したまま<b>止まってしまった</b>車を起こす。
     *
     * <p>車体が硬い箱になってから、70 度より傾くとタイヤが地面に届かない
     * （サスペンションは真下へしか伸びない）。以前は傾いた車体をタイヤの押し返しが
     * 起こしていたが、その力が無くなったので、横倒しや裏返しのまま止まった車は
     * 自分では起き上がらない（78 条件中 17 しか起きなかった）。</p>
     *
     * <p><b>起こすのは止まって {@link #RIGHTING_DELAY} たってから。</b>転がっている最中や
     * 飛んでいる間は一切触らない——事故の見え方とジャンプで崩した体勢は、その場の
     * 物理のまま。条件は {@link #dampTumbling} と同じく「ほとんど止まっている」に加えて
     * 上下にも動いていないこと（真下へ落ちている車を除くため）。</p>
     *
     * <p>回し方はピッチとロールを<b>まっすぐ 0 へ</b>戻す向き。傾きの勾配に沿わせると
     * 裏返しから「ピッチもロールも 180 度」という同じ向きの別の表し方へ転がり込み、
     * サスペンションの式がそれを水平と読まない。地面への食い込みは車体の当たり判定
     * （{@link CarBody}）が押し返すので、ここは向きを回すだけでよい。傾きが
     * {@link #RIGHTING_END} を下回ればタイヤが地面に届き、あとはサスペンションの仕事。</p>
     */
    private static void rightOverturned(CarState state, double dt) {
        double upright = Math.cos(state.pitch) * Math.cos(state.roll);
        double tilt = Math.acos(Math.max(-1.0, Math.min(1.0, upright)));
        double speed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
        boolean active = state.overturnedSeconds >= RIGHTING_DELAY;
        // 起こしている最中は、押し返しで上へ動いても、少し横へずれても止めない
        boolean still = active
                ? speed <= TUMBLE_SPEED_LIMIT * 2.0
                : speed <= TUMBLE_SPEED_LIMIT && Math.abs(state.verticalSpeed) <= RIGHTING_REST_SPEED;
        if (tilt <= (active ? RIGHTING_END : RIGHTING_START)) {
            state.overturnedSeconds = 0.0;
            return;
        }
        if (!still) {
            // 一気に 0 へ戻さず、動いていたぶんだけ減らす。縦に立った車は当たり判定が
            // わずかに震え続けるので、0 に戻すと待ち時間がいつまでも貯まらない
            state.overturnedSeconds = Math.max(0.0, Math.min(state.overturnedSeconds, RIGHTING_DELAY) - dt);
            return;
        }
        state.overturnedSeconds += dt;
        if (state.overturnedSeconds < RIGHTING_DELAY) {
            return;
        }
        // 前後にひっくり返っている表し方（ピッチが 90 度を超える）なら、同じ姿勢の別の表し方へ
        // 置き換える。そのまま 0 へ戻すと<b>前転して</b>起き上がる。置き換えればロールが主になり、
        // 車体の前後軸まわりに横へ転がって起きる。鼻先の向きも変わらない
        if (Math.abs(state.pitch) > Math.PI / 2.0) {
            flipRepresentation(state);
        }
        // ピッチとロールを 0 へ向かうまっすぐな向きに、残りが小さくなるほど緩めて回す
        double distance = Math.hypot(state.pitch, state.roll);
        if (distance < 1e-6) {
            return;
        }
        // 回り出しは時間で、着地は残りの角度で緩める。角速度は<b>毎刻み狙いの値に置く</b>——
        // 寄せるだけだと、屋根や側面が地面に平らに乗っているとき、地面へ食い込む側の縁を
        // 押し返す当たり判定に毎刻み半分ずつ打ち消されて、ほとんど回らない
        double rampIn = Math.min(1.0, (state.overturnedSeconds - RIGHTING_DELAY) / RIGHTING_RAMP);
        double rate = RIGHTING_RATE * rampIn * Math.min(1.0, distance / RIGHTING_EASE);
        state.pitchRate = -state.pitch / distance * rate;
        state.rollRate = -state.roll / distance * rate;
        // 鼻先か尻で縦に立った車（ピッチ 90 度付近）は、ピッチ・ロール・ヨーの表し方が
        // 特異になる向きで、車体の当たり判定を通すと角速度がほとんど打ち消される。
        // ここだけ角度そのものを直接戻す。食い込んだぶんは当たり判定が上へ押し出す
        if (Math.abs(state.pitch) > RIGHTING_UPRIGHT_PITCH && Math.abs(state.pitch) < Math.PI - RIGHTING_UPRIGHT_PITCH) {
            state.pitch += state.pitchRate * dt;
        }
    }

    /**
     * 姿勢を、同じ向きの別の表し方（ヨー +180 度・ピッチ π−p・ロール +π）へ置き換える。
     *
     * <p>描画はヨー → ピッチ → ロールの順に回すので、この 2 つは回転として完全に一致する
     * （車体のどちらが前かも含めて）。前後の速度はヨーの向きで持っているので、ワールドでの
     * 速度が変わらないよう前後・左右とも符号を返す。ピッチの角速度も向きが逆になる。
     * 車体そのものは動いていないので、車輪の回転と切れ角には触らない。</p>
     */
    static void flipRepresentation(CarState state) {
        state.yaw = wrapAngle(state.yaw + Math.PI);
        state.pitch = wrapAngle(Math.PI - state.pitch);
        state.roll = wrapAngle(state.roll + Math.PI);
        state.pitchRate = -state.pitchRate;
        state.forwardSpeed = -state.forwardSpeed;
        state.lateralSpeed = -state.lateralSpeed;
    }

    /**
     * 起き上がり補助が車を回している最中か。補助は重心まわりに回すので、地面側の縁が
     * 潜り込む。{@code CarEntity} はこの間だけ、潜ったぶんを真上へ持ち上げる。
     */
    public static boolean isRighting(CarState state) {
        return state.overturnedSeconds >= RIGHTING_DELAY;
    }

    /** 起き上がり補助を始める傾き [rad]。タイヤが地面に届かなくなる角度（約 70 度）。 */
    private static final double RIGHTING_START = Math.toRadians(70.0);
    /** 起き上がり補助をやめる傾き [rad]。ここまで戻ればタイヤが着いてサスペンションが受け取る。 */
    private static final double RIGHTING_END = Math.toRadians(35.0);
    /** 横倒しのまま何秒止まっていたら起こすか [s]。転がり終わりの揺れ戻りを待つ。 */
    private static final double RIGHTING_DELAY = 1.0;
    /** 「止まっている」とみなす上下の速さ [m/s]。真下へ落ちている車を除く。 */
    private static final double RIGHTING_REST_SPEED = 1.0;
    /** 起こすときの回転の速さ [rad/s]。約 90 度/秒。 */
    private static final double RIGHTING_RATE = 1.6;
    /** 残りの角度がこれより小さいと回転を緩める [rad]。着地で跳ねないように。 */
    private static final double RIGHTING_EASE = Math.toRadians(60.0);
    /** これより縦に立っていたら、ピッチを角度で直接戻す [rad]。 */
    private static final double RIGHTING_UPRIGHT_PITCH = Math.toRadians(70.0);
    /** 回り出しにかける時間 [s]。いきなり回り出すと跳ねる。 */
    private static final double RIGHTING_RAMP = 0.3;

    /** 1 ティックの秒数 [s]。上の割合をサブステップの刻みへ割り直すのに使う。 */
    private static final double TICK_SECONDS = 0.05;

    /**
     * スタビライザー。左右のサス変位の差に応じて、沈んでいる側の荷重を増やし、
     * 伸びている側から同じだけ減らす。
     *
     * <p><b>左右が同じだけ沈む動き（＝上下）には効かず、逆に動く動き（＝ロール）にだけ効く。</b>
     * だからバネを緩めたまま——沈み込みもノーズダイブも柔らかいまま——ロールだけを締められる。
     * 実車のセッティングで前後のロール剛性配分を決めているのがこれで、
     * 前を強くするとアンダー、後ろを強くするとオーバーになる。</p>
     *
     * <p><b>移す量は「軽い側が手放せるぶん」で頭打ちにすること。</b> 荷重は 0 未満になれない
     * （サスは押すだけで引けない）ので、そのまま足し引きすると<b>減らした側が 0 で止まる一方
     * 増やした側はそのまま残り、合計荷重が車重を上回る</b>。内輪が浮くほど強いスタビでも、
     * 実際に移せるのは内輪の荷重を 0 にするところまで——そこから先はバーがねじれず、
     * 内輪が持ち上がるだけ。頭打ちにしておけば力の対が必ず打ち消し合い、
     * 合計荷重の保存もそのまま成り立つ。</p>
     */
    private static void applyAntiRollBars(CarSpec spec, CarState state) {
        for (int axle = 0; axle < 2; axle++) {
            Wheel left = axle == 0 ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT;
            Wheel right = axle == 0 ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT;
            double stiffness = spec.antiRollStiffness(left);
            // リジッドのスタビは軸と車体の傾きの差に効くので、軸と一緒に解いてある
            if (stiffness <= 0.0 || spec.isSolidAxle(left)) {
                continue;
            }
            int l = left.ordinal();
            int r = right.ordinal();
            // 伸びきった側は変位 0。suspensionLength は [0, ストローク] に収めてあるので、
            // 差を取るだけで縮み量になる
            double travelLeft = spec.suspensionMaxLength() - state.suspensionLength[l];
            double travelRight = spec.suspensionMaxLength() - state.suspensionLength[r];

            // 左が余計に縮んでいれば、左を地面へ押し付けて右を持ち上げる向き
            double transfer = stiffness * (travelLeft - travelRight);
            transfer = Math.max(-state.wheelLoad[l], Math.min(state.wheelLoad[r], transfer));

            state.wheelLoad[l] += transfer;
            state.wheelLoad[r] -= transfer;
        }
    }

    /**
     * ロールセンターを通る荷重移動（幾何学的な荷重移動）。
     *
     * <p>軸の横力 {@code Fy} のうちロールセンター高 {@code h_rc} ぶんは、バネもスタビも通らず
     * リンクを通ってそのままタイヤへ届く。<b>車体が傾くのを待たない</b>ので、舵を入れた瞬間から
     * 効く（バネ経由のぶんはロールが進むのに合わせて遅れて効く）。</p>
     *
     * <p><b>車体のロールモーメントは別に減らさなくてよい。</b>ここで足した荷重の対は
     * 下の合計で {@code Fy · h_rc} のモーメントとして車体へ返り、重心高で掛けている
     * 慣性のモーメントを打ち消す。差し引いた腕がちょうど（重心高 − ロール軸）になる。
     * 荷重の対なので合計荷重も変わらない。</p>
     *
     * <p>軸の横力はタイヤの力ではなく<b>実際に生じた運動</b>から解く
     * （{@code Ff + Fr = m·ay}、{@code Ff·a − Fr·b = Iz·dr/dt}）。ロールと同じく、
     * 低速補正で打ち消した力が荷重へ漏れないため。</p>
     *
     * <p>移す量は軽い側が手放せるぶんで頭打ちにする（スタビと同じ理由）。</p>
     */
    private static void applyRollCenterTransfer(CarSpec spec, CarState state) {
        double frontHeight = spec.rollCenterHeight(Wheel.FRONT_LEFT);
        double rearHeight = spec.rollCenterHeight(Wheel.REAR_LEFT);
        if (frontHeight == 0.0 && rearHeight == 0.0) {
            return;
        }
        double frontForce = axleLateralForce(spec, state, true);
        double rearForce = axleLateralForce(spec, state, false);

        for (int axle = 0; axle < 2; axle++) {
            Wheel left = axle == 0 ? Wheel.FRONT_LEFT : Wheel.REAR_LEFT;
            Wheel right = axle == 0 ? Wheel.FRONT_RIGHT : Wheel.REAR_RIGHT;
            double axleForce = axle == 0 ? frontForce : rearForce;
            int l = left.ordinal();
            int r = right.ordinal();
            // 右向きの横力（右旋回）は外側＝左へ荷重を寄せる
            double transfer = axleForce * spec.rollCenterHeight(left) / spec.trackWidth(left);
            transfer = Math.max(-state.wheelLoad[l], Math.min(state.wheelLoad[r], transfer));
            state.wheelLoad[l] += transfer;
            state.wheelLoad[r] -= transfer;
        }
    }

    // ------------------------------------------------------------------
    // 車体の運動
    // ------------------------------------------------------------------

    /**
     * 車体の速度と向きを進める。
     *
     * <p>車体基準の座標系は車と一緒に回るため、力を質量で割っただけでは足りず、
     * 回転による見かけの項（{@code lateralSpeed * yawRate} など）が入る。</p>
     */
    private static void updateVelocities(CarSpec spec, CarState state, GroundContact contact,
                                         TireForces forces, double dt, CarInput input) {
        // 空気抵抗はタイヤと無関係にかかるので、グリップの上限とは別に足す
        // 力なので車重で割る。重い車ほど空気に負けにくい
        double dragAccel = -Math.signum(state.forwardSpeed) * spec.dragForce(state.forwardSpeed) / spec.mass();

        double forwardAccel = forces.longitudinal() / spec.mass() + state.lateralSpeed * state.yawRate + dragAccel;
        double lateralAccel = forces.lateral() / spec.mass() - state.forwardSpeed * state.yawRate;

        state.forwardSpeed += forwardAccel * dt;
        state.lateralSpeed += lateralAccel * dt;
        state.yawRate += (forces.yawMoment() / spec.yawInertia()) * dt;

        // 無操作で止まりきる直前は、転がり抵抗の符号が反転して逆走しないよう 0 に落とす
        if (!input.throttle() && !input.brake()
                && Math.abs(state.forwardSpeed)
                        <= spec.rollingResistance() * averageRollingScale(state, contact) * dt) {
            state.forwardSpeed = 0.0;
        }
        // 最高段でレブまで回しきった速度が上限（前後とも。ふつうは抵抗と釣り合う速度が先に来て、ここまで届かない）。
        // <b>後退の最高速（1 速のレブ相当。既定の車で 57km/h）ではここで切らない。</b>切っていた頃は、スピンして
        // 後ろ向きに滑っている車（150km/h で半回転すれば後ろ向きに 150km/h）が 1 刻みで 57km/h まで削られ、
        // 勢いが消えた。後ろへ弾かれた車・後ろ向きに坂を転がる車も同じ。後退の段で出せる速さは、回転の上限
        // （revLimit が駆動を絞り、clampToRedline が駆動輪の回転を抑える）がタイヤの力を通して決める
        double limit = spec.topGearSpeed();
        state.forwardSpeed = Math.max(-limit, Math.min(limit, state.forwardSpeed));
    }

    /** 接地荷重で重み付けした転がり抵抗の倍率。停止しきい値に使う。 */
    private static double averageRollingScale(CarState state, GroundContact contact) {
        double weighted = 0.0;
        double total = 0.0;
        for (Wheel wheel : Wheel.VALUES) {
            double load = state.wheelLoad[wheel.ordinal()];
            weighted += contact.rollingScale(wheel) * load;
            total += load;
        }
        return total > 0.0 ? weighted / total : 1.0;
    }

    /**
     * 低速域で運動学モデルへ寄せる。
     *
     * <p>スリップ角は進行方向の角度なので、停止寸前には僅かな横速度でも角度が跳ね上がり、
     * 数値が振動する。ここは実車シムでも定番の難所で、低速では
     * 「切れ角どおりに曲がる」運動学モデルへ滑らかに戻すのが手堅い。</p>
     *
     * <p><b>速いか遅いかは前後方向だけで判断してはいけない。</b> 大きく横に滑っている車は
     * ほとんど横を向いていて、前後速度は小さいのに横速度は大きい。前後速度だけを見ると
     * これを「止まりかけ」と誤判定し、<b>横速度を 1 ティックで 0 に潰して急停止させる</b>。
     * さらにその急変が巨大な横加速度として荷重移動に入り、車体が横転する。</p>
     *
     * <p><b>横速度を 0 に寄せてはいけない。</b> 運動学的な旋回では旋回中心が後軸上に来るので、
     * 重心はホイールベースの半分にヨー角速度を掛けたぶんの横速度を持つ。これを 0 にすると
     * 後輪に実在しないスリップ角が立ち、1km/h でも数千 N の横力が出る。走りには
     * 影響しないが（横速度は次のステップでまた潰されるため）、その横力は荷重移動の
     * モーメントに入るので、<b>ほとんど止まっているのに車体が傾く</b>。</p>
     */
    private static void blendToKinematicAtLowSpeed(CarSpec spec, CarState state, double dt) {
        double speed = Math.hypot(state.forwardSpeed, state.lateralSpeed);
        double blend = Math.min(1.0, speed / LOW_SPEED_BLEND_SPEED);
        if (blend >= 1.0) {
            return;
        }
        // tan は 90 度で発散するので、切れ角は上限で頭打ちにして使う
        double kinematicSteer = Math.max(-KINEMATIC_STEER_LIMIT,
                Math.min(KINEMATIC_STEER_LIMIT, state.steerAngle));
        double kinematicYawRate = (state.forwardSpeed / spec.wheelBase()) * Math.tan(kinematicSteer);
        // 旋回中心は後軸上。重心はそこから前へ離れているので、その距離×角速度が横速度になる
        // （距離は重心から後軸まで。前が重いほど長くなる）
        double kinematicLateralSpeed = kinematicYawRate * -spec.wheelForwardOffset(Wheel.REAR_LEFT);

        // 一気に置き換えず、時定数を持たせて寄せる。置き換えてしまうと滑り終わりの
        // 1 ティックで速度が飛び、その急変が横加速度として荷重移動に入る
        double relaxation = 1.0 - Math.exp(-dt * (1.0 - blend) * KINEMATIC_RELAXATION_RATE);
        state.yawRate += (kinematicYawRate - state.yawRate) * relaxation;
        state.lateralSpeed += (kinematicLateralSpeed - state.lateralSpeed) * relaxation;
    }

    /** 角度を -PI 〜 PI に収める */
    /** 転がりの減衰が効きはじめる傾き [rad]。普通に走る範囲（〜10 度）から充分離す。 */
    private static final double TUMBLE_START = Math.toRadians(60.0);
    /** 転がりの減衰が全開になる傾き [rad]。 */
    private static final double TUMBLE_FULL = Math.toRadians(110.0);

    private static double wrapAngle(double radians) {
        double a = radians % (Math.PI * 2.0);
        if (a >= Math.PI) a -= Math.PI * 2.0;
        if (a < -Math.PI) a += Math.PI * 2.0;
        return a;
    }
}
