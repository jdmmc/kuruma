package com.jdmmc.kurumamod.client;

import com.jdmmc.kurumamod.car.CarId;

import java.util.HashMap;
import java.util.Map;
import com.jdmmc.kurumamod.client.model.CarModel;

/**
 * 座席の位置を<b>見た目の定義</b>（{@code vehicles/car.json} の {@code seat}）から引く。
 *
 * <p>座面の高さは車体の形で決まるので車ごとに違う。物理は一切読まない値なので、
 * 他の見た目と同じく {@code assets/} に置いてよい。<b>サーバーは読まないが実害はない</b>——
 * 乗員の位置は各クライアントが自分で計算するので、サーバー側の値はどこにも見えない。</p>
 *
 * <p><b>三人称のカメラはここを見ない。</b>{@link CarChaseCamera} が車の中心を軸に
 * カメラの位置そのものを置くので、運転席が右へ寄っていてもカメラは中央のまま。
 * 一人称だけがこの位置をそのまま目線にする（＝右ハンドルの視界）。</p>
 *
 * <p><b>かつては「カメラの起点＝乗り手の位置」をずらして距離を稼いでいたが、捨てた。</b>
 * 乗り手の位置は 20Hz でしか更新できないのにカメラの角度は毎フレーム変わるので、
 * 視点を振るたびに起点が遅れて追いかけ、画面がぐにゃぐにゃ揺れる。平滑化しても遅れが
 * 増えるだけ、起点を車基準に固定すると今度は視線と噛み合わない。
 * <b>位置を直接置ける以上、この方式に戻る理由はない。</b></p>
 */
public final class CarSeat {

    private CarSeat() {
    }

    /**
     * 座席の調整画面（{@link SeatScreen}）で動かした値。車種ごと。JSON の値より優先する。
     * <b>このクライアントだけ・ゲームを閉じるまで</b>（デバッグ用。決まった値は JSON へ書く）。
     */
    private static final Map<CarId, CarModel.Vec3> OVERRIDES = new HashMap<>();

    /** いま使っている運転席の位置（JSON の向き）。調整画面で動かしていればその値。 */
    public static CarModel.Vec3 current(CarId carId) {
        CarModel.Vec3 override = OVERRIDES.get(carId);
        return override != null ? override : CarModel.get(carId).seatOffset();
    }

    public static void setOverride(CarId carId, CarModel.Vec3 seat) {
        OVERRIDES.put(carId, seat);
    }

    /** JSON の値へ戻す。 */
    public static void clearOverride(CarId carId) {
        OVERRIDES.remove(carId);
    }

    /** シフトノブの頭の位置を調整画面で動かした値。座席と同じく<b>このクライアントだけ・ゲームを閉じるまで</b>。 */
    private static final Map<CarId, CarModel.Vec3> SHIFTER_OVERRIDES = new HashMap<>();

    /**
     * いま使っているシフトノブの頭の位置（車体メッシュの座標）。<b>無ければ null</b>（変速しても手は動かない）。
     *
     * <p>調整画面で動かした値 → JSON の {@code shifter} → 車体のメッシュの {@code shift} で始まるオブジェクト、の順で探す。
     * ふつうはオブジェクトに名前を付けるだけでよく、JSON は位置を直したいときだけ書く。</p>
     */
    @org.jetbrains.annotations.Nullable
    public static CarModel.Vec3 currentShifter(CarId carId) {
        CarModel.Vec3 override = SHIFTER_OVERRIDES.get(carId);
        return override != null ? override : writtenShifter(carId);
    }

    /** 調整画面で動かす前のシフトノブの位置（JSON、無ければメッシュのオブジェクト）。どちらも無ければ null。 */
    @org.jetbrains.annotations.Nullable
    public static CarModel.Vec3 writtenShifter(CarId carId) {
        CarModel model = CarModel.fromJson(carId);
        return model.shifter() != null ? model.shifter() : meshShifter(carId);
    }

    /** 車体のメッシュのオブジェクトから読んだシフトノブの位置。オブジェクトが無ければ null。 */
    @org.jetbrains.annotations.Nullable
    public static CarModel.Vec3 meshShifter(CarId carId) {
        double[] top = com.jdmmc.kurumamod.client.model.MeshShape.get(CarModel.fromJson(carId).bodyModel()).shifterTop();
        return top == null ? null : new CarModel.Vec3(top[0], top[1], top[2]);
    }

    public static void setShifterOverride(CarId carId, CarModel.Vec3 position) {
        SHIFTER_OVERRIDES.put(carId, position);
    }

    public static void clearShifterOverride(CarId carId) {
        SHIFTER_OVERRIDES.remove(carId);
    }

    public static boolean hasShifterOverride(CarId carId) {
        return SHIFTER_OVERRIDES.containsKey(carId);
    }

    /**
     * ハンドルの位置を調整画面で動かした値。座席と同じく<b>このクライアントだけ・ゲームを閉じるまで</b>。
     * ハンドルの位置は座席から見て決めるものなので、同じ画面・同じ置き場にまとめてある。
     */
    private static final Map<CarId, CarModel.Vec3> STEERING_OVERRIDES = new HashMap<>();

    /** いま使っているハンドルの平行移動（JSON の向き）。調整画面で動かしていればその値。 */
    public static CarModel.Vec3 currentSteering(CarId carId) {
        CarModel.Vec3 override = STEERING_OVERRIDES.get(carId);
        return override != null ? override : CarModel.get(carId).steeringOffset();
    }

    public static void setSteeringOverride(CarId carId, CarModel.Vec3 offset) {
        STEERING_OVERRIDES.put(carId, offset);
    }

    /** ハンドルの傾きを調整画面で動かした値 [度]。位置と同じく、このクライアントだけ・ゲームを閉じるまで。 */
    private static final Map<CarId, Double> STEERING_TILT_OVERRIDES = new HashMap<>();

    /** いま使っているハンドルの傾きの足し分 [度]。正でコラムが起きる。 */
    public static double currentSteeringTilt(CarId carId) {
        Double override = STEERING_TILT_OVERRIDES.get(carId);
        return override != null ? override : CarModel.get(carId).steeringTilt();
    }

    public static void setSteeringTiltOverride(CarId carId, double tilt) {
        STEERING_TILT_OVERRIDES.put(carId, tilt);
    }

    /**
     * ハンドルのコラムの角度を調整画面で動かした値 [度]。位置と同じく、このクライアントだけ・ゲームを閉じるまで。
     * 首を振らずに回るところまで、乗ったまま合わせるためのもの。
     */
    private static final Map<CarId, Double> STEERING_COLUMN_OVERRIDES = new HashMap<>();

    /**
     * いま使っているコラムの角度 [度]（{@code steering.column}）。<b>書いていなければ NaN</b>（軸は形から読む）。
     */
    public static double currentSteeringColumn(CarId carId) {
        Double override = STEERING_COLUMN_OVERRIDES.get(carId);
        return override != null ? override : CarModel.get(carId).steeringColumn();
    }

    public static void setSteeringColumnOverride(CarId carId, double column) {
        STEERING_COLUMN_OVERRIDES.put(carId, column);
    }

    /** コラムの角度だけ JSON の値（書いていなければ「形から読む」）へ戻す。 */
    public static void clearSteeringColumnOverride(CarId carId) {
        STEERING_COLUMN_OVERRIDES.remove(carId);
    }

    public static boolean hasSteeringColumnOverride(CarId carId) {
        return STEERING_COLUMN_OVERRIDES.containsKey(carId);
    }

    /** 回す中心を上へずらす量を調整画面で動かした値 [m]。位置と同じく、このクライアントだけ・ゲームを閉じるまで。 */
    private static final Map<CarId, Double> STEERING_CENTER_OVERRIDES = new HashMap<>();

    /** いま使っている、回す中心を上へずらす量 [m]（{@code steering.center}）。 */
    public static double currentSteeringCenter(CarId carId) {
        Double override = STEERING_CENTER_OVERRIDES.get(carId);
        return override != null ? override : CarModel.get(carId).steeringCenter();
    }

    public static void setSteeringCenterOverride(CarId carId, double up) {
        STEERING_CENTER_OVERRIDES.put(carId, up);
    }

    /** JSON の値へ戻す（位置も傾きもコラムの角度も中心も）。 */
    public static void clearSteeringOverride(CarId carId) {
        STEERING_OVERRIDES.remove(carId);
        STEERING_TILT_OVERRIDES.remove(carId);
        STEERING_COLUMN_OVERRIDES.remove(carId);
        STEERING_CENTER_OVERRIDES.remove(carId);
    }

    /**
     * 席の位置（車体基準）。
     *
     * <p>JSON は<b>見た目の向き</b>（+X 右・+Y 上・-Z 前）で書くのに対し、乗員を置く座標系は
     * <b>+X 左・+Z 前</b>（{@code yRot(-yaw)} で回すため）。ここで読み替える。</p>
     *
     * @param passengerSeat true なら助手席（左右反転）
     */
    public static CarModel.Vec3 seatOffset(CarId carId, boolean passengerSeat) {
        CarModel.Vec3 seat = current(carId);
        double right = passengerSeat ? -seat.x() : seat.x();
        return new CarModel.Vec3(-right, seat.y(), -seat.z());
    }
}
