package com.jdmmc.kurumamod.client.model;

/**
 * ハンドルのどこを左右の手で握っているか。<b>クロスハンドル</b>（手を交差させて上で持ち替える回し方）。
 * Minecraft に依存しない。
 *
 * <p><b>手の位置はハンドルの角度だけで決まる</b>（Assetto Corsa の運転者と同じ作り。あちらはハンドルの角度で引く
 * キーフレーム）。10 時と 2 時を握ったところから始めて、<b>ちょうど 1 回転で 10 時と 2 時へ戻る</b>手順を 1 つ持ち、
 * 1 回転を越えたら同じ手順を繰り返す。左へ切るときは左右を入れ替えた鏡像。角度が同じなら手の位置も同じなので、
 * 切っても戻しても同じ所を通り、まっすぐに戻せば必ず定位置にいる。</p>
 *
 * <p>右へ 1 回転する間の手順（角度は運転者から見て、真上から時計回りの度）。<b>持ち替えは片手 1 回ずつ、合わせて 2 回。</b></p>
 * <pre>
 *   ハンドル     右手                              左手
 *     0〜110     2 時から 6 時前へ引く             10 時から押し上げる
 *   110〜210     離して 9 時へ（左腕の上を越える） そのまま頂点を越えて 5 時まで押す
 *   210〜310     9 時から引き上げる                離して 8 時過ぎへ戻る
 *   310〜360     2 時へ                            10 時へ
 * </pre>
 *
 * <p>110 度までは持ち替えない（腕を交差させて握ったまま）。片手は必ず握っている。持ち替える手はリムに沿わず、
 * ハンドルの面の上をまっすぐ横切る。</p>
 *
 * <p><b>2 回で 1 回転して元の位置へ戻すには、1 回の持ち替えにハンドル 100 度ぶん掛け、握る幅も大きく取るしかない</b>
 * （左手は 10 時から 5 時まで 210 度）。手は握っている間ハンドルと同じだけ回るので、持ち替え 1 回で
 * 「1 回転 − 持ち替えの間に回る角度」を戻すことになる。持ち替えを短くすると、戻す先が 8 時より下になって届かない。</p>
 *
 * <p>手順はハンドルの角度で進むので、ゆっくり回せば手もゆっくり移る。ただし<b>手の速さには上限を掛ける</b>——
 * キーボードの毎秒 900 度では持ち替えが 0.11 秒になり、手が瞬間移動して見える。追いつくまでは宙にいる。</p>
 *
 * <p><b>舵を放している間（A/D を押していない）は手を離している。</b>手は定位置（10 時と 2 時）へ戻ってそこで止まり、
 * 戻っていくハンドルのリムが手の下を滑る。次に舵を入れたら、そのときの角度の手順の位置を掴みに行く。</p>
 */
public final class SteeringGrip {

    /** 右手の定位置（2 時）[度]。左手は符号を返す。 */
    public static final double REST = 60.0;

    /** 手順 1 巡ぶんのハンドルの角度 [度] */
    private static final double CYCLE = 360.0;

    /**
     * 右へ切るときの右手（引く手）の手順。{ハンドルの角度の始まり, 終わり, 手の位置の始まり, 終わり, 宙にいるか}。
     * 握っている区間は手がハンドルと同じだけ回る（終わり − 始まりが両方で同じ）。
     */
    private static final double[][] PULL = {
            {0, 110, 60, 170, 0},
            {110, 210, 170, -90, 1},
            {210, 360, -90, 60, 0},
    };
    /** 右へ切るときの左手（押す手）の手順。宙にいる区間は引く手と重ならない */
    private static final double[][] PUSH = {
            {0, 210, -60, 150, 0},
            {210, 310, 150, -110, 1},
            {310, 360, -110, -60, 0},
    };

    /**
     * 手が動ける速さの上限（リムの半径を 1 として毎秒）。握る先はハンドルと一緒に動くので、そのぶんは別に足す。
     * 面を横切る持ち替え（長さ 1.7 前後）が 0.2 秒ほどになる
     */
    private static final double HAND_SPEED = 8.0;
    /** 握る先にこれだけ近づいたら握ったことにする */
    private static final double GRAB_DISTANCE = 0.02;
    /** 握っている手が、握る先からこれ以上離れたら付いて行かない（刻みの粗さぶんの余裕） */
    private static final double ATTACH_SLACK = 0.05;
    /** 握る先からこれだけ離れていると、いっぱいまで浮かせる */
    private static final double LIFT_DISTANCE = 0.5;

    /** 片手ぶん。 */
    private static final class Hand {
        /** 右手なら 1、左手なら -1 */
        final double side;
        /** いまの位置。ハンドルの面の上の {右, 上}（リムを 1 とする） */
        double x;
        double y;
        /** リムから浮かせている割合 0〜1 */
        double lift;
        /** リムを握っているか */
        boolean gripping = true;

        Hand(double side) {
            this.side = side;
        }
    }

    /** 手順から引いた、ある角度での片手の姿。 */
    private static final class Pose {
        double x;
        double y;
        double lift;
        boolean flying;
    }

    private final Hand right = new Hand(1.0);
    private final Hand left = new Hand(-1.0);
    private final Hand[] hands = {right, left};
    private final Pose pose = new Pose();
    private double lastWheel;
    private boolean started;

    /** 乗り直したときなど。その角度の手順の位置で握らせ直す。 */
    public void reset(double wheelAngle) {
        for (Hand hand : hands) {
            keyed(hand, wheelAngle);
            hand.x = pose.x;
            hand.y = pose.y;
            hand.lift = pose.lift;
            hand.gripping = !pose.flying;
        }
        lastWheel = wheelAngle;
        started = true;
    }

    /** 舵を握っているものとして進める。 */
    public void update(double wheelAngle, double dt) {
        update(wheelAngle, dt, true);
    }

    /**
     * 進める。
     *
     * @param wheelAngle ハンドルの回転角 [度]。正で右へ切る（時計回り）
     * @param dt         前回からの時間 [s]
     * @param held       舵を操作しているか。false なら手を離していて、定位置で止まる
     */
    public void update(double wheelAngle, double dt, boolean held) {
        if (!started) {
            reset(wheelAngle);
            return;
        }
        if (dt <= 0.0) {
            return;
        }
        // 握る先がリムと一緒に動く速さ（半径を 1 として）。追いかける手はこのぶんだけ速く動いてよい
        double rimSpeed = Math.abs(Math.toRadians(wheelAngle - lastWheel)) / dt;
        lastWheel = wheelAngle;

        for (Hand hand : hands) {
            if (held) {
                keyed(hand, wheelAngle);
            } else {
                // 手を離している。定位置で止まり、リムが手の下を滑る
                double rest = Math.toRadians(hand.side * REST);
                pose.x = Math.sin(rest);
                pose.y = Math.cos(rest);
                pose.lift = 0.0;
                pose.flying = false;
            }
            double dx = pose.x - hand.x;
            double dy = pose.y - hand.y;
            double distance = Math.sqrt(dx * dx + dy * dy);
            // 手順の上で握っていて、すでにそこにいる手はリムに付いて回る（速さの上限は掛けない）
            // 握る先が飛んだとき（舵を入れ直した）は付いて行かず、宙を移る
            boolean attached = held && hand.gripping && !pose.flying
                    && distance <= rimSpeed * dt * 1.5 + ATTACH_SLACK;
            double reach = (HAND_SPEED + (pose.flying || !held ? 0.0 : rimSpeed)) * dt;
            if (attached || distance <= Math.max(reach, GRAB_DISTANCE)) {
                hand.x = pose.x;
                hand.y = pose.y;
                hand.lift = pose.lift;
                hand.gripping = held && !pose.flying;
            } else {
                // 追いつくまでは宙にいる
                hand.x += dx / distance * reach;
                hand.y += dy / distance * reach;
                hand.lift = Math.max(pose.lift, Math.min(1.0, (distance - reach) / LIFT_DISTANCE));
                hand.gripping = false;
            }
        }
    }

    /** ハンドルの角度から、手順の上での手の姿を {@link #pose} へ入れる。 */
    private void keyed(Hand hand, double wheelAngle) {
        // 左へ切るときは鏡像。右へ切るときの引く手が右手、左へ切るときの引く手が左手
        double mirror = wheelAngle < 0.0 ? -1.0 : 1.0;
        double turned = Math.abs(wheelAngle) % CYCLE;
        double[][] steps = hand.side * mirror > 0.0 ? PULL : PUSH;
        double[] step = steps[steps.length - 1];
        for (double[] candidate : steps) {
            if (turned < candidate[1]) {
                step = candidate;
                break;
            }
        }
        double t = (turned - step[0]) / (step[1] - step[0]);
        if (step[4] == 0.0) {
            double angle = Math.toRadians(mirror * (step[2] + (step[3] - step[2]) * t));
            pose.x = Math.sin(angle);
            pose.y = Math.cos(angle);
            pose.lift = 0.0;
            pose.flying = false;
            return;
        }
        // 離した位置から掴む先へ、面の上をまっすぐ横切る
        double from = Math.toRadians(mirror * step[2]);
        double to = Math.toRadians(mirror * step[3]);
        double eased = t * t * (3.0 - 2.0 * t);
        pose.x = Math.sin(from) + (Math.sin(to) - Math.sin(from)) * eased;
        pose.y = Math.cos(from) + (Math.cos(to) - Math.cos(from)) * eased;
        pose.lift = Math.sin(Math.PI * t);
        pose.flying = true;
    }

    /** 手の位置（見た目の角度。真上から時計回り）[度]。 */
    public double angle(boolean rightHand) {
        Hand hand = rightHand ? right : left;
        return Math.toDegrees(Math.atan2(hand.x, hand.y));
    }

    /** 手の位置の、中心からの距離（リムを 1 とする）。握っていれば 1、持ち替えで面を横切る間は小さくなる。 */
    public double radius(boolean rightHand) {
        Hand hand = rightHand ? right : left;
        return Math.sqrt(hand.x * hand.x + hand.y * hand.y);
    }

    /** リムから浮かせている割合 0〜1。 */
    public double lift(boolean rightHand) {
        return (rightHand ? right : left).lift;
    }

    /** 握っているか（宙を移っている間は false）。 */
    public boolean gripping(boolean rightHand) {
        return (rightHand ? right : left).gripping;
    }
}
