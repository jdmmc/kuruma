package com.jdmmc.kurumamod.client.action;

import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.client.input.CarDriver;
import com.jdmmc.kurumamod.race.RaceText;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * アクションの一覧。最初から入っているもの（{@link #BUILT_IN}）の後ろに、あとから足したもの（{@link #register}）が並ぶ。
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

    private static final List<CarAction> BUILT_IN = List.of(
            builtIn(0, "horn", "action.kurumamod.horn", null, Needs.DRIVING, null, CarDriver::honk),
            builtIn(1, "headlights", "help.kurumamod.headlights", "help.kurumamod.headlights", Needs.DRIVING,
                    CarDriver::headlightsOn, CarDriver::toggleHeadlights),
            builtIn(2, "camera", "help.kurumamod.camera", "help.kurumamod.camera", Needs.RIDING, null,
                    CarDriver::cycleCamera),
            builtIn(3, "tuning", "help.kurumamod.tuning", "help.kurumamod.tuning", Needs.RIDING, null,
                    CarDriver::openTuning),
            builtIn(4, "dismount", "help.kurumamod.dismount", null, Needs.RIDING, null,
                    CarDriver::dismount),
            builtIn(5, "menu", "help.kurumamod.menu", "help.kurumamod.menu", Needs.NOTHING, null,
                    CarDriver::openMenu),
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
        all.addAll(EXTRA);
        return all;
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
