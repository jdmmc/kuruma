package com.jdmmc.kurumamod.client.action;

import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.client.CarClient;
import com.jdmmc.kurumamod.client.DrivenCar;
import com.jdmmc.kurumamod.client.input.CarDriver;
import com.jdmmc.kurumamod.client.model.CarAnimation;
import com.jdmmc.kurumamod.client.model.CarModel;
import com.jdmmc.kurumamod.client.model.CarPackAction;
import com.jdmmc.kurumamod.race.RaceText;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * アクションの一覧。最初から入っているもの（{@link #BUILT_IN}）の後ろに、運転している車のカーパックが足したもの
 * （車の JSON の {@code actions}。{@link CarPackAction}）、コードから足したもの（{@link #register}）が並ぶ。
 *
 * <p><b>並び順は輪の向きになる</b>（先頭が真上、そこから時計回り）。向きで覚えるものなので、
 * 最初から入っているものの順番を入れ替えないこと。足すものは後ろへ。</p>
 */
public final class CarActions {

    /** 何をいつ実行できるか。 */
    private enum Needs {
        /** いつでも。 */
        NOTHING,
        /** 車に乗っている（助手席でもよい）。 */
        RIDING,
        /** 運転している。車の状態を変えるもの。 */
        DRIVING
    }

    /** 最初から入っているアクションのアイコンを横に並べた 1 枚（{@code tools/make_action_icons.py}。並びは下の一覧と同じ）。 */
    private static final CarId ICONS = CarId.of("kurumamod", "textures/gui/action_icons.png");
    private static final int ICON_SIZE = 32;
    private static final int ICON_COUNT = 7;

    // カメラの切り替えとメニュー（H）は輪に並べない（2026-12-26、ユーザーの指示。キーで足りる）。
    // アイコンの絵には 2 と 5 の枠が残っているので、番号は詰めない
    private static final List<CarAction> BUILT_IN = List.of(
            builtIn(0, "horn", "action.kurumamod.horn", null, Needs.DRIVING, null, CarDriver::honk),
            builtIn(1, "headlights", "help.kurumamod.headlights", "help.kurumamod.headlights", Needs.DRIVING,
                    CarDriver::headlightsOn, CarDriver::toggleHeadlights),
            builtIn(3, "tuning", "help.kurumamod.tuning", "help.kurumamod.tuning", Needs.RIDING, null,
                    CarDriver::openTuning),
            builtIn(4, "dismount", "help.kurumamod.dismount", null, Needs.RIDING, null,
                    CarDriver::dismount),
            builtIn(6, "race", "action.kurumamod.race", "help.kurumamod.race", Needs.NOTHING, null,
                    CarDriver::openRace));

    private static final List<CarAction> EXTRA = new CopyOnWriteArrayList<>();

    private CarActions() {
    }

    /** アクションを足す。同じ {@link CarAction#id} のものがあれば入れ替える。 */
    public static void register(CarAction action) {
        EXTRA.removeIf(other -> other.id().equals(action.id()));
        EXTRA.add(action);
    }

    /** 足したアクションを外す（{@link #register} したものだけ）。 */
    public static void unregister(String id) {
        EXTRA.removeIf(other -> other.id().equals(id));
    }

    /** いまの一覧（輪に並べる順）。 */
    public static List<CarAction> all() {
        List<CarAction> all = new ArrayList<>(BUILT_IN);
        // 車の状態を変えるものなので、運転している車のぶんだけ並べる
        DrivenCar car = CarClient.get().driving();
        if (car != null) {
            CarId carId = car.getCarId();
            for (CarPackAction action : CarModel.get(carId).actions()) {
                all.add(new Pack(carId, action));
            }
        }
        all.addAll(EXTRA);
        return all;
    }

    /**
     * 輪のページごとの並び。<b>1 ページ目は最初から入っているものだけ</b>で、カーパックとコードが足したものは
     * 2 ページ目から並べる。車によって足される数が違っても、最初から入っているものの向きが変わらない
     * （向きで覚えるものなので、乗り換えるたびに位置がずれると使いにくい。2026-12-26、ユーザーの指示）。
     *
     * @param perPage 1 ページに並べる数
     */
    public static List<List<CarAction>> pages(int perPage) {
        List<CarAction> all = all();
        List<List<CarAction>> pages = new ArrayList<>();
        addPages(pages, all.subList(0, BUILT_IN.size()), perPage);
        addPages(pages, all.subList(BUILT_IN.size(), all.size()), perPage);
        return pages;
    }

    private static void addPages(List<List<CarAction>> pages, List<CarAction> actions, int perPage) {
        for (int from = 0; from < actions.size(); from += perPage) {
            pages.add(List.copyOf(actions.subList(from, Math.min(actions.size(), from + perPage))));
        }
    }

    /**
     * カーパックが足したアクション。動きの位置を {@code values} の次の値へ進める。
     * 書き換え方は換装画面のスライダーと同じ（手元を先に変えて、サーバーへ要求する）。
     */
    private record Pack(CarId carId, CarPackAction action) implements CarAction {

        @Override
        public String id() {
            return action.id();
        }

        @Override
        public RaceText label() {
            return RaceText.translatable(action.labelKey());
        }

        @Override
        public Icon icon() {
            // 正方形 1 枚まるごと。大きさは割合でしか使わないので、何 px の絵でもよい
            return action.icon() == null ? null : Icon.whole(action.icon(), ICON_SIZE);
        }

        @Override
        public RaceText blocked() {
            return blockedBy(Needs.DRIVING);
        }

        /** 値が 2 つなら入り切り（2 つ目にあるとき点く）。3 つ以上は順に回るだけなのでランプを出さない。 */
        @Override
        public Boolean lit() {
            DrivenCar car = car();
            return car == null || action.values().size() != 2 ? null : action.indexOf(position(car)) == 1;
        }

        @Override
        public void run() {
            DrivenCar car = car();
            if (car == null) {
                return;
            }
            List<Double> values = action.values();
            double next = values.get((action.indexOf(position(car)) + 1) % values.size());
            car.setFitment(car.getFitment().withMove(action.move(), next));
            CarDriver.requestMove(action.move(), next);
        }

        /** いま運転している、このアクションの車。乗り換えていれば null。 */
        @Nullable
        private DrivenCar car() {
            DrivenCar car = CarClient.get().driving();
            return car != null && car.getCarId().equals(carId) ? car : null;
        }

        /** 動きのいまの位置。プレイヤーがまだ決めていなければ作者の既定値。 */
        private double position(DrivenCar car) {
            Double chosen = car.getFitment().move(action.move());
            if (chosen != null) {
                return chosen;
            }
            for (CarAnimation animation : CarModel.get(carId).animations()) {
                for (CarAnimation.Target target : List.of(animation.off(), animation.on())) {
                    if (action.move().equals(target.player())) {
                        return target.value();
                    }
                }
            }
            return action.values().get(0);
        }
    }

    private static CarAction builtIn(int icon, String name, String labelKey, @Nullable String helpKey, Needs needs,
                                     @Nullable BooleanSupplier lit, Runnable run) {
        return new Simple("kurumamod:" + name, RaceText.translatable(labelKey),
                new CarAction.Icon(ICONS, icon * ICON_SIZE, 0, ICON_SIZE, ICON_COUNT * ICON_SIZE, ICON_SIZE), helpKey,
                () -> blockedBy(needs), lit, run);
    }

    @Nullable
    private static RaceText blockedBy(Needs needs) {
        if (needs == Needs.NOTHING) {
            return null;
        }
        if (!CarDriver.isRiding()) {
            return RaceText.translatable("message.kurumamod.need_car");
        }
        if (needs == Needs.DRIVING && !CarDriver.isDriver()) {
            return RaceText.translatable("screen.kurumamod.actions.driver_only");
        }
        return null;
    }

    /** 部品を渡して作るアクション。 */
    public record Simple(String id, RaceText label, @Nullable Icon icon, @Nullable String helpKey, Supplier<RaceText> blockedReason,
                         @Nullable BooleanSupplier litState, Runnable action) implements CarAction {

        @Override
        public RaceText blocked() {
            return blockedReason.get();
        }

        @Override
        public Boolean lit() {
            return litState == null ? null : litState.getAsBoolean();
        }

        @Override
        public void run() {
            action.run();
        }
    }
}
