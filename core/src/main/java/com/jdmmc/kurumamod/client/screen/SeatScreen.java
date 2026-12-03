package com.jdmmc.kurumamod.client.screen;

import com.jdmmc.kurumamod.client.ui.Slant;
import com.jdmmc.kurumamod.client.ui.UiButton;
import com.jdmmc.kurumamod.client.ui.UiCycleButton;
import com.jdmmc.kurumamod.client.ui.UiEditBox;
import com.jdmmc.kurumamod.client.ui.UiFont;
import com.jdmmc.kurumamod.client.ui.UiGraphics;
import com.jdmmc.kurumamod.client.ui.UiKey;
import com.jdmmc.kurumamod.client.ui.UiPressable;
import com.jdmmc.kurumamod.client.ui.UiScreen;
import com.jdmmc.kurumamod.client.ui.UiSlider;
import com.jdmmc.kurumamod.client.ui.UiTooltip;
import com.jdmmc.kurumamod.client.ui.UiWidget;
import com.jdmmc.kurumamod.client.ui.GaugeShapes;
import com.jdmmc.kurumamod.client.ui.ScreenStyle;
import com.jdmmc.kurumamod.race.RaceText;
import com.jdmmc.kurumamod.util.Mth;

import com.jdmmc.kurumamod.car.CarId;
import com.jdmmc.kurumamod.part.PartFitment;
import com.jdmmc.kurumamod.physics.CarSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.jdmmc.kurumamod.client.CarClient;
import com.jdmmc.kurumamod.client.model.CarModel;
import com.jdmmc.kurumamod.client.model.CarPartModel;
import com.jdmmc.kurumamod.client.CarSeat;
import com.jdmmc.kurumamod.client.camera.ShowroomCamera;
import com.jdmmc.kurumamod.client.DrivenCar;
import com.jdmmc.kurumamod.client.model.MeshShape;
import com.jdmmc.kurumamod.client.model.PartAnchorLayout;
import com.jdmmc.kurumamod.client.model.PlateMounts;
import com.jdmmc.kurumamod.client.model.CarRig;
import com.jdmmc.kurumamod.client.model.SeatGizmo;
import com.jdmmc.kurumamod.client.race.RaceClient;

/**
 * 座席とハンドルの位置、車体とホイールのデザイン寸法を合わせるデバッグ画面。
 * Ctrl+G（{@link KurumaKeys#OPEN_SEAT_DEBUG}）で開く。
 *
 * <p>座席（{@code vehicles/car.json} の {@code seat}）は、乗って一人称で見ないと決められない。
 * JSON を書き換えて F3+T で読み直すのを繰り返す代わりに、ここで動かしてその場で見る。
 * 値は {@link CarSeat#setOverride} で<b>この画面を開いたクライアントだけ</b>に効き、
 * ゲームを閉じれば消える。決まったら「JSON をコピー」で {@code seat} の行を取り出して、
 * カーパックの JSON へ貼る。</p>
 *
 * <p>ゲームは止めず、背景も暗くしない（{@code HeadlightScreen} と同じ）。助手席は運転席の
 * 左右反転なので、ここで動かせば一緒に動く。</p>
 *
 * <p><b>ハンドル</b>（{@code steering.offset}）も同じ画面で動かす。ハンドルの位置は座席から
 * 見て決めるもので、片方ずつ別の画面で合わせると行き来することになる。動かせるのは位置だけで、
 * 回す中心と軸はメッシュから読む（{@code SteeringWheelAxis}）。</p>
 *
 * <p><b>デザイン寸法</b>（{@code designWheelBase}・{@code designRideHeight}）は
 * 2 ページ目。メッシュが何 m で作られているかの申告で、間違えると車体やタイヤが小さく／大きく描かれる。
 * 座席の位置は車体の大きさが決まってから合わせるものなので、同じ画面に置いてある。
 * {@link CarModel#setDesignOverride} で、座席と同じく<b>このクライアントだけ・ゲームを閉じるまで</b>効く。</p>
 *
 * <p><b>左に項目のメニュー、右に選んだ項目の値、真ん中は車</b>（ゲームの画面そのまま。ドラッグで回し、ホイールで寄り引き。
 * 2026-12-03 に上 2 段のタブから組み直した）。ボタンは自分で描く（{@link Tile}）。スライダーとナンバーの候補だけがウィジェット。</p>
 *
 * <p><b>画面は貼り先のファイルで分ける。</b>メニューの見出しが「車の JSON」（{@code vehicles/<車>.json}）と
 * 「ホイールの JSON」（いま描いているホイールの部品の {@code car_parts/<id>.json}）で、
 * どちらのファイルの値を動かしているのかが常に見える。コピーもそのファイルにそのまま貼れる形だけを出す。</p>
 * <ul>
 *   <li>車の JSON はボディ・座席・ハンドルの 3 セクション。ボディは車体メッシュの寸法
 *       （{@code designWheelBase}・{@code designRideHeight}）。<b>車の JSON はホイールの項目を持たない</b>
 *       ——タイヤの位置は物理の寸法（ホイールベース・トレッド）が決めるので、調整画面（G）で動かす</li>
 *   <li>ホイールの JSON は {@code scale}・{@code designRadius}・{@code rimRadius}。
 *       車の JSON にメッシュを直接書いた以前の車では動かせない</li>
 * </ul>
 *
 * <p>換装画面の上書きや、履いた部品（角度と太さだけを書いた、メッシュを持たない部品など）の指定が勝っていて、
 * ここで動かしても見えない行は灰色にする。</p>
 */
public final class SeatScreen extends UiScreen {

    /** 何を動かすか。 */
    private enum Group {
        SEAT, STEERING, SHIFTER, DESIGN, WHEEL_PART, PLATE
    }

    /** ページ。{@link #WHEEL} だけがホイールの JSON、残りは車の JSON のセクション。 */
    private enum Page {
        BODY, SEAT, STEERING, SHIFTER, PLATE_FRONT, PLATE_REAR, WHEEL;

        boolean isCar() {
            return this != WHEEL;
        }

        /** ナンバーのページ（前・後ろ）か。 */
        boolean isPlate() {
            return this == PLATE_FRONT || this == PLATE_REAR;
        }
    }

    /**
     * 1 行ぶん。何を動かすか、どの値か（座席・ハンドルは 0: X 右、1: Y 上、2: Z 後ろ [m]、
     * {@link #TILT}: ハンドルの傾き [度]、{@link #COLUMN}: コラムの角度 [度]、{@link #CENTER}: 回す中心の上下 [m]。デザイン寸法は {@link #WHEEL_BASE} など）、
     * 動かせる範囲と、−／＋ 1 回の量（Shift でその 10 倍。スライダーもこの刻み）。
     */
    private record Row(Group group, String key, int axis, double min, double max, double step) {
    }

    /** {@link Row#axis} のうち、ハンドルの傾き [度]。 */
    private static final int TILT = 3;
    /**
     * {@link Row#axis} のうち、コラムの角度 [度]（{@code steering.column}）。傾きと違ってハンドルは動かず、
     * <b>回す軸だけ</b>が変わる。メッシュのとおりの角度で首振りが止まる。
     */
    private static final int COLUMN = 4;
    /**
     * {@link Row#axis} のうち、回す中心を面に沿って上へずらす量 [m]（{@code steering.center}）。
     * これもハンドルは動かず、回す中心だけが動く。円を描いて揺れるなら中心がずれている。
     */
    private static final int CENTER = 5;

    /** {@link Row#axis} のうち、デザイン寸法の 3 つ。 */
    private static final int WHEEL_BASE = 0;
    private static final int RIDE_HEIGHT = 1;

    /** 座席。車の原点からの位置。 */
    private static final Row[] SEAT_ROWS = {
            new Row(Group.SEAT, "x", 0, -1.5, 1.5, 0.01),
            new Row(Group.SEAT, "y", 1, -1.5, 1.5, 0.01),
            new Row(Group.SEAT, "z", 2, -2.5, 2.5, 0.01),
    };

    /** ハンドル。範囲が狭いのは、メッシュの位置からの<b>ずれ</b>だから。 */
    private static final Row[] STEERING_ROWS = {
            new Row(Group.STEERING, "x", 0, -0.5, 0.5, 0.01),
            new Row(Group.STEERING, "y", 1, -0.5, 0.5, 0.01),
            new Row(Group.STEERING, "z", 2, -0.5, 0.5, 0.01),
            new Row(Group.STEERING, "tilt", TILT, -30.0, 30.0, 0.5),
            // 90 度で面が真上。その先は反対側から測った角度と同じ軸（100 度＝-80 度）なので要らない。
            // 負はハンドルの上が運転者へ倒れた形。実車には無いが、ほぼ垂直に作ると数度だけ負になる
            new Row(Group.STEERING, "column", COLUMN, -30.0, 90.0, 0.5),
            // D 型で下を 3cm 削ってずれるのが 1.5cm ほど。外形の中点からそれほど離れることはない
            new Row(Group.STEERING, "center", CENTER, -0.1, 0.1, 0.001),
    };

    /**
     * シフトノブの頭（{@code shifter}）。車体メッシュの座標（ナンバーと同じ基準）。
     * JSON にもメッシュ（{@code shift} で始まるオブジェクト）にも無い車では、動かしたときに初めて位置ができる。
     */
    private static final Row[] SHIFTER_ROWS = {
            new Row(Group.SHIFTER, "x", 0, -1.5, 1.5, 0.005),
            new Row(Group.SHIFTER, "y", 1, -0.5, 2.5, 0.005),
            new Row(Group.SHIFTER, "z", 2, -3.0, 3.0, 0.005),
    };
    /** シフトノブの位置がどこにも無い車で、動かし始める場所。 */
    private static final CarModel.Vec3 SHIFTER_START = new CarModel.Vec3(0.0, 0.8, 0.0);

    /** {@link Row#axis} のうち、ホイールの JSON の 3 つ。 */
    private static final int WIDTH = 0;
    private static final int DESIGN_RADIUS = 1;
    private static final int RIM_RADIUS = 2;

    /** ボディ。車体メッシュの寸法。メッシュの作りの申告なので、範囲は広めに取ってある。 */
    private static final Row[] BODY_ROWS = {
            new Row(Group.DESIGN, "wheel_base", WHEEL_BASE, 0.5, 8.0, 0.01),
            new Row(Group.DESIGN, "ride_height", RIDE_HEIGHT, -0.5, 2.0, 0.005),
    };

    /** ホイールの JSON。太さの範囲は換装画面と同じ。並びは {@link #WIDTH} などの値と揃える。 */
    private static final Row[] PART_ROWS = {
            new Row(Group.WHEEL_PART, "width", WIDTH, PartFitment.WIDTH_MIN, PartFitment.WIDTH_MAX, 0.01),
            new Row(Group.WHEEL_PART, "design_radius", DESIGN_RADIUS, 0.1, 1.5, 0.005),
            new Row(Group.WHEEL_PART, "rim_radius", RIM_RADIUS, 0.05, 1.5, 0.001),
    };

    /** {@link Row#axis} のうち、ナンバーの向き [度]。位置は 0〜2（X 右・Y 上・Z 後ろ [m]）。 */
    private static final int PLATE_PITCH = 6;
    private static final int PLATE_YAW = 7;
    /** {@link Row#axis} のうち、ナンバーの大きさの倍率。 */
    private static final int PLATE_SCALE = 8;

    /**
     * ナンバーの付ける位置（{@code plates} の候補 1 つ）。位置は車体メッシュの座標（座席と同じ基準）。
     * 範囲は車の外形より少し広く取ってある。
     */
    private static final Row[] PLATE_ROWS = {
            new Row(Group.PLATE, "x", 0, -1.5, 1.5, 0.005),
            new Row(Group.PLATE, "y", 1, -0.5, 2.0, 0.005),
            new Row(Group.PLATE, "z", 2, -3.5, 3.5, 0.005),
            new Row(Group.PLATE, "plate_pitch", PLATE_PITCH, -45.0, 45.0, 0.5),
            new Row(Group.PLATE, "plate_yaw", PLATE_YAW, -60.0, 60.0, 0.5),
            new Row(Group.PLATE, "plate_scale", PLATE_SCALE, PlateMounts.MIN_SCALE, PlateMounts.MAX_SCALE, 0.01),
    };

    /** ナンバーのページで動かしている候補が、その側の何番目か（前・後ろ）。 */
    private static final int[] PLATE_INDEX = new int[2];

    /** いま開いているページ。開き直しても前のページから。 */
    private static Page page = Page.BODY;
    /** 車の JSON で最後に開いていたセクション。ホイールの JSON から戻るときにここへ戻す。 */
    private static Page carPage = Page.BODY;

    // 左に項目のメニュー、右に値、真ん中は車（ゲームの画面）。上下に細い帯。
    // 1080p の GUI スケール自動（高さ 270）と、いちばん狭い 427×240 に収まるよう詰めてある
    private static final int TOP_BAR = 14;
    private static final int BOTTOM_BAR = 12;
    private static final int MENU_WIDTH = 92;
    private static final int MENU_ITEM = 15;
    private static final int MENU_HEAD = 21;
    private static final int PAD = 6;
    private static final int BUTTON_WIDTH = 13;
    private static final int TITLE_HEIGHT = 14;
    private static final int CHIPS_HEIGHT = 16;
    private static final int NOTE_HEIGHT = 10;
    private static final int COPY_HEIGHT = 18;
    /** 行の高さの下限と上限。名前の行（10）の下にスライダーを置く */
    private static final int ROW_MIN = 24;
    private static final int ROW_MAX = 28;
    /** 左右のパネルと上下の帯の地。車は透けて見えなくてよい所なので、行の下敷きより濃い */
    private static final int PANEL = 0xB4000000;
    private static final int BAR = 0xD8000000;
    /** 直す所がある（docs/ui-style.md の警告の色） */
    private static final int WARN = 0xFFE08080;

    /** メニューの「車の JSON」の下に並べる項目。 */
    private static final Page[] CAR_PAGES = {Page.BODY, Page.SEAT, Page.STEERING, Page.SHIFTER,
            Page.PLATE_FRONT, Page.PLATE_REAR};

    /**
     * 自分で描くボタン 1 つ（{@code ScreenStyle#tileBox}）。毎フレーム並べ直し、押されたかも自分で見る。
     *
     * @param badge    右端に出す短い文字（変えた行の数）。null なら名前を中央に置く
     * @param selected 黄色の地に黒い文字
     * @param marked   名前を黄色い文字で出す（JSON から変えた項目）
     */
    private record Tile(int x, int y, int w, int h, String label, @org.jetbrains.annotations.Nullable String badge,
                        boolean selected, boolean enabled, boolean marked, Runnable action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        }
    }

    private final CarId carId;
    private final List<Slider> sliders = new ArrayList<>();
    /** 「コピーした」を出しておく残りのフレーム数。 */
    private int copiedFrames;
    /** 枠（{@link UiFrame}）と右のパネル、その中の段の位置。{@link #init} で決める。 */
    private int frameLeft;
    private int frameRight;
    private int panelLeft;
    private int panelWidth;
    private int helpLines;
    private int jsonLines;
    private int rowsTop;
    private int rowPitch;

    /** ギズモの軸の長さ [m]（世界での長さ） */
    private static final double GIZMO_LENGTH = 0.3;
    /** 軸の先のつまみの大きさと、つまめる距離 [GUI のピクセル] */
    private static final int GIZMO_KNOB = 5;
    private static final double GIZMO_GRAB = 6.0;
    /** このフレームのギズモ {中心, X の先, Y の先, Z の先}（画面の座標）。出していなければ null */
    @org.jetbrains.annotations.Nullable
    private float[][] gizmo;
    /** 軸の先まで動かしたときに行の値がどれだけ変わるか（行の単位。X・Y・Z の順） */
    private final double[] gizmoSpan = new double[3];
    /** つまんでいる軸（0〜2）。つまんでいなければ -1 */
    private int gizmoAxis = -1;
    /** つまんでいる間の値。行の刻みに丸める前（丸めた値から足していくと、小さな動きが捨てられて動かない） */
    private double gizmoValue;

    public SeatScreen(CarId carId) {
        super(RaceText.translatable("screen.kurumamod.seat.title"));
        this.carId = carId;
    }

    private static Row[] rows() {
        return switch (page) {
            case BODY -> BODY_ROWS;
            case SEAT -> SEAT_ROWS;
            case STEERING -> STEERING_ROWS;
            case SHIFTER -> SHIFTER_ROWS;
            case PLATE_FRONT, PLATE_REAR -> PLATE_ROWS;
            case WHEEL -> PART_ROWS;
        };
    }

    // ------------------------------------------------------------------
    // ナンバー
    // ------------------------------------------------------------------

    /** いま動かしている候補。候補が無ければ null。 */
    @org.jetbrains.annotations.Nullable
    private PlateMounts.Mount plateMount() {
        List<PlateMounts.Mount> side = PlateMounts.get(carId).side(plateFront());
        if (side.isEmpty()) {
            return null;
        }
        return side.get(plateIndex(side.size()));
    }

    /** 候補を 1 つ差し替える（この手元だけ・ゲームを閉じるまで）。 */
    private void setPlateMount(PlateMounts.Mount mount) {
        PlateMounts.Mounts mounts = PlateMounts.get(carId);
        List<PlateMounts.Mount> side = new ArrayList<>(mounts.side(plateFront()));
        if (side.isEmpty()) {
            return;
        }
        side.set(plateIndex(side.size()), mount);
        PlateMounts.setOverride(carId, mounts.withSide(plateFront(), side));
    }

    private static double plateValue(PlateMounts.Mount mount, Row row) {
        return switch (row.axis()) {
            case 0 -> mount.x();
            case 1 -> mount.y();
            case 2 -> mount.z();
            case PLATE_PITCH -> mount.pitch();
            case PLATE_SCALE -> mount.scale();
            default -> mount.yaw();
        };
    }

    /** JSON（と自動で置いた位置）の値。動かす前の値に戻すのに使う。見つからなければ NaN。 */
    private double plateOriginal(Row row) {
        PlateMounts.Mount now = plateMount();
        if (now == null) {
            return Double.NaN;
        }
        for (PlateMounts.Mount mount : PlateMounts.base(carId).side(plateFront())) {
            if (mount.id().equals(now.id())) {
                return plateValue(mount, row);
            }
        }
        return Double.NaN;
    }

    /**
     * 動かす候補を選ぶ。乗っている車もその候補に付け替える（動かしている位置がそのまま見えるように）。
     * 先頭の候補は「指定なし」で持つ（換装画面と同じ）。
     */
    private void selectPlateMount(int index) {
        boolean front = plateFront();
        PLATE_INDEX[front ? 0 : 1] = index;
        PlateMounts.Mount mount = plateMount();
        DrivenCar car = ridingCar();
        if (mount != null && car != null) {
            String stored = index == 0 ? null : mount.id();
            var look = car.getFitment().plate();
            CarClient.get().requestPlate(front ? look.withFront(stored) : look.withRear(stored));
        }
        rebuildWidgets();
    }

    /** 付ける位置の候補をまるごと（{@code vehicles/<車>.json} に貼れる形）。 */
    private String platesJson() {
        PlateMounts.Mounts mounts = PlateMounts.get(carId);
        return "\"plates\": { \"front\": " + mountsJson(mounts.front())
                + ", \"rear\": " + mountsJson(mounts.rear()) + " }";
    }

    private static String mountsJson(List<PlateMounts.Mount> mounts) {
        List<String> items = new ArrayList<>();
        for (PlateMounts.Mount mount : mounts) {
            items.add(mountJson(mount));
        }
        return "[" + String.join(", ", items) + "]";
    }

    private static String mountJson(PlateMounts.Mount mount) {
        StringBuilder json = new StringBuilder("{ \"id\": \"" + mount.id() + "\", \"pos\": "
                + array(new CarModel.Vec3(mount.x(), mount.y(), mount.z())));
        if (mount.pitch() != 0.0F) {
            json.append(", \"pitch\": ").append(number(mount.pitch()));
        }
        if (mount.yaw() != 0.0F) {
            json.append(", \"yaw\": ").append(number(mount.yaw()));
        }
        if (mount.scale() != 1.0F) {
            json.append(", \"scale\": ").append(number(mount.scale()));
        }
        if (mount.anchor() != PlateMounts.Anchor.CENTER) {
            json.append(", \"anchor\": \"").append(mount.anchor().serializedName()).append('"');
        }
        return json.append(" }").toString();
    }

    private void open(Page next) {
        page = next;
        if (next.isCar()) {
            carPage = next;
        }
        if (next.isPlate()) {
            syncPlateIndex();
        }
        rebuildWidgets();
    }

    /** その側でいま車に付いている候補から始める（見えているプレートを動かせるように）。 */
    private void syncPlateIndex() {
        DrivenCar car = ridingCar();
        if (car == null) {
            return;
        }
        boolean front = plateFront();
        List<PlateMounts.Mount> side = PlateMounts.get(carId).side(front);
        PlateMounts.Mount used = PlateMounts.pick(side, front ? car.getFitment().plate().front()
                : car.getFitment().plate().rear());
        if (used != null) {
            PLATE_INDEX[front ? 0 : 1] = side.indexOf(used);
        }
    }

    /** いま開いているナンバーのページが前か。 */
    private static boolean plateFront() {
        return page != Page.PLATE_REAR;
    }

    private static int plateIndex(int size) {
        return Mth.clamp(PLATE_INDEX[plateFront() ? 0 : 1], 0, Math.max(0, size - 1));
    }

    private static boolean isWheel(Row row) {
        return row.group() == Group.WHEEL_PART;
    }

    /** いま乗っている車（この画面の車種なら）。乗っていなければ null。 */
    private DrivenCar ridingCar() {
        DrivenCar car = CarClient.get().riding();
        return car != null && car.getCarId().equals(carId) ? car : null;
    }

    /** 描くホイールを決める装着状態。乗っていなければ何も履いていない状態（＝純正）。 */
    private PartFitment fitment() {
        DrivenCar car = ridingCar();
        return car != null ? car.getEffectiveFitment() : PartFitment.EMPTY;
    }

    /** 下の 4 行が動かす部品（いま描いているメッシュの持ち主）。車の JSON のメッシュなら null。 */
    @org.jetbrains.annotations.Nullable
    private CarId meshOwner() {
        return CarPartModel.meshOwner(carId, CarModel.get(carId), fitment());
    }

    /**
     * ホイールの JSON の値。書いていない項目は描くときに使われる値（キャンバー・太さは車の値、
     * 大きさはゲージ、リムの半径は測った値）。
     */
    private double meshValue(CarPartModel part, Row row) {
        CarModel car = CarModel.get(carId);
        if (row.axis() == WIDTH) {
            return part.scale() != null ? part.scale().x() : car.wheelScale().x();
        }
        if (row.axis() == DESIGN_RADIUS) {
            return part.designRadius() != null && part.designRadius() > 0.0
                    ? part.designRadius() : CarModel.GAUGE_WHEEL_RADIUS;
        }
        if (part.rimRadius() != null && part.rimRadius() > 0.0) {
            return part.rimRadius();
        }
        return measuredRim();
    }

    /** 書いていないときにリムの半径として使われる値（{@code CarObjRenderer#beadRadius}）。 */
    private double measuredRim() {
        CarPartModel.Wheel look = CarPartModel.wheelOf(carId, CarModel.get(carId), fitment());
        CarPartModel.Wheel unwritten = new CarPartModel.Wheel(look.model(), look.texture(), look.offset(),
                look.scale(), look.designRadius(), null);
        return CarClient.get().beadRadius(unwritten);
    }

    /**
     * 付け方の行が、換装画面の上書きか部品の指定に負けていて見えないか。描く値と車の値を比べる。
     * メッシュの行は持ち主がいなければ動かせない。
     */
    private boolean shadowed(Row row) {
        if (!isWheel(row)) {
            return false;
        }
        if (meshOwner() == null) {
            return true;
        }
        CarPartModel.Wheel look = CarPartModel.wheelOf(carId, CarModel.get(carId), fitment());
        double drawn;
        if (row.axis() == WIDTH) {
            drawn = look.scale().x();
        } else {
            return false;
        }
        return Math.abs(drawn - get(row)) > 1.0e-6;
    }

    private CarModel.Vec3 current(Row row) {
        return row.group() == Group.STEERING ? CarSeat.currentSteering(carId) : CarSeat.current(carId);
    }

    private static double component(CarModel.Vec3 v, Row row) {
        return row.axis() == 0 ? v.x() : row.axis() == 1 ? v.y() : v.z();
    }

    private static double component(CarModel.Design d, Row row) {
        return row.axis() == WHEEL_BASE ? d.wheelBase() : d.rideHeight();
    }

    private double get(Row row) {
        if (row.group() == Group.PLATE) {
            PlateMounts.Mount mount = plateMount();
            return mount == null ? 0.0 : plateValue(mount, row);
        }
        if (row.group() == Group.SHIFTER) {
            CarModel.Vec3 knob = CarSeat.currentShifter(carId);
            return component(knob != null ? knob : SHIFTER_START, row);
        }
        if (row.group() == Group.DESIGN) {
            return component(CarModel.get(carId).design(), row);
        }
        if (row.group() == Group.WHEEL_PART) {
            CarId owner = meshOwner();
            return owner == null ? row.min() : meshValue(CarPartModel.get(owner), row);
        }
        if (row.axis() == COLUMN) {
            return shownColumn();
        }
        if (row.axis() == CENTER) {
            return CarSeat.currentSteeringCenter(carId);
        }
        return row.axis() == TILT ? CarSeat.currentSteeringTilt(carId) : component(current(row), row);
    }

    /** コラムの行に出す角度。書いていなければ形から測った値、測れなければ 0（スライダーを置く場所が要る）。 */
    private double shownColumn() {
        double column = CarSeat.currentSteeringColumn(carId);
        if (!Double.isNaN(column)) {
            return column;
        }
        double measured = MeshShape.get(CarModel.get(carId).bodyModel()).steeringColumnAngle(Double.NaN);
        return Double.isNaN(measured) ? 0.0 : measured;
    }

    private double original(Row row) {
        if (row.group() == Group.PLATE) {
            double original = plateOriginal(row);
            return Double.isNaN(original) ? get(row) : original;
        }
        if (row.group() == Group.SHIFTER) {
            // JSON にもメッシュにも無ければ NaN。R で「位置が無い」へ戻る
            CarModel.Vec3 knob = CarSeat.writtenShifter(carId);
            return knob == null ? Double.NaN : component(knob, row);
        }
        CarModel model = CarModel.fromJson(carId);
        if (row.group() == Group.DESIGN) {
            return component(model.design(), row);
        }
        if (row.group() == Group.WHEEL_PART) {
            CarId owner = meshOwner();
            if (owner == null) {
                return row.min();
            }
            // JSON に書いていない項目は「書いていない」へ戻す（今の値を書いたことにしない）。NaN がその印
            return written(CarPartModel.fromJson(owner), row) == null
                    ? Double.NaN : meshValue(CarPartModel.fromJson(owner), row);
        }
        if (row.axis() == TILT) {
            return model.steeringTilt();
        }
        if (row.axis() == COLUMN) {
            // 書いていなければ NaN。R で「形から読む」へ戻る
            return model.steeringColumn();
        }
        if (row.axis() == CENTER) {
            return model.steeringCenter();
        }
        return component(row.group() == Group.STEERING ? model.steeringOffset() : model.seatOffset(), row);
    }

    private void set(Row row, double value) {
        if (row.group() == Group.WHEEL_PART && Double.isNaN(value)) {
            // 「R」で JSON に書いていない状態へ戻す
            CarId owner = meshOwner();
            if (owner != null) {
                setPart(owner, row, null);
            }
            return;
        }
        if (row.group() == Group.SHIFTER && Double.isNaN(value)) {
            CarSeat.clearShifterOverride(carId);
            return;
        }
        if (row.axis() == COLUMN && row.group() == Group.STEERING && Double.isNaN(value)) {
            CarSeat.clearSteeringColumnOverride(carId);
            return;
        }
        // 0.1mm（傾きは 0.0001 度）単位に丸める（浮動小数の端数が JSON へ出ないよう）
        double v = Math.round(Mth.clamp(value, row.min(), row.max()) * 10000.0) / 10000.0;
        if (row.group() == Group.PLATE) {
            PlateMounts.Mount now = plateMount();
            if (now != null) {
                setPlateMount(now.with(
                        row.axis() == 0 ? v : now.x(), row.axis() == 1 ? v : now.y(), row.axis() == 2 ? v : now.z(),
                        row.axis() == PLATE_PITCH ? (float) v : now.pitch(),
                        row.axis() == PLATE_YAW ? (float) v : now.yaw(),
                        row.axis() == PLATE_SCALE ? (float) v : now.scale()));
            }
            return;
        }
        if (row.group() == Group.WHEEL_PART) {
            CarId owner = meshOwner();
            if (owner != null) {
                setPart(owner, row, v);
            }
            return;
        }
        if (row.group() == Group.SHIFTER) {
            CarModel.Vec3 knob = CarSeat.currentShifter(carId);
            CarModel.Vec3 from = knob != null ? knob : SHIFTER_START;
            CarSeat.setShifterOverride(carId, new CarModel.Vec3(
                    row.axis() == 0 ? v : from.x(), row.axis() == 1 ? v : from.y(), row.axis() == 2 ? v : from.z()));
            return;
        }
        if (row.group() == Group.DESIGN) {
            CarModel.Design now = CarModel.get(carId).design();
            CarModel.setDesignOverride(carId, new CarModel.Design(
                    row.axis() == WHEEL_BASE ? v : now.wheelBase(),
                    row.axis() == RIDE_HEIGHT ? v : now.rideHeight()));
            return;
        }
        if (row.axis() == TILT) {
            CarSeat.setSteeringTiltOverride(carId, v);
            return;
        }
        if (row.axis() == COLUMN) {
            CarSeat.setSteeringColumnOverride(carId, v);
            return;
        }
        if (row.axis() == CENTER) {
            CarSeat.setSteeringCenterOverride(carId, v);
            return;
        }
        CarModel.Vec3 now = current(row);
        CarModel.Vec3 next = new CarModel.Vec3(
                row.axis() == 0 ? v : now.x(),
                row.axis() == 1 ? v : now.y(),
                row.axis() == 2 ? v : now.z());
        if (row.group() == Group.STEERING) {
            CarSeat.setSteeringOverride(carId, next);
        } else {
            CarSeat.setOverride(carId, next);
        }
    }

    /**
     * ホイールの JSON の 1 項目を上書きする。ほかの項目はいまの値（書いていなければ書いていないまま）を引き継ぐ。
     *
     * @param value null は「書いていない」へ戻す（リムの半径を測るに戻すときだけ使う）
     */
    private void setPart(CarId owner, Row row, @org.jetbrains.annotations.Nullable Double value) {
        CarPartModel now = CarPartModel.get(owner);
        Double width = row.axis() == WIDTH ? value : now.scale() != null ? Double.valueOf(now.scale().x()) : null;
        double design = row.axis() == DESIGN_RADIUS && value != null ? value
                : meshValue(now, PART_ROWS[DESIGN_RADIUS]);
        Double rim = row.axis() == RIM_RADIUS ? value : now.rimRadius();
        CarPartModel.setMeshOverride(owner, new CarPartModel.MeshOverride(width, design, rim));
    }

    private int rowY(int index) {
        return rowsTop + index * rowPitch;
    }

    /** 右のパネルの中身の左端と幅。 */
    private int contentLeft() {
        return panelLeft + PAD;
    }

    private int contentWidth() {
        return panelWidth - PAD * 2;
    }

    /** 真ん中（車の見える所）か。ここでのドラッグとホイールだけがカメラを動かす。 */
    private boolean inCenter(double mouseX, double mouseY) {
        return mouseX >= frameLeft + MENU_WIDTH && mouseX < panelLeft
                && mouseY >= TOP_BAR && mouseY < height - BOTTOM_BAR;
    }

    /**
     * 次のフレームで車に重ねるギズモを頼む（{@link SeatGizmo}）。座標を動かす項目（座席・ハンドル・シフトノブ・ナンバー）だけ。
     * 行の 0〜2 番目が X・Y・Z なので、軸と行はそのまま対応する。
     */
    private void aimGizmo() {
        CarModel model = CarModel.get(carId);
        double[] scale = CarRig.bodyScale(model);
        // 車体メッシュの座標で、世界の GIZMO_LENGTH になる長さ
        double[] onMesh = {GIZMO_LENGTH / scale[0], GIZMO_LENGTH / scale[1], GIZMO_LENGTH / scale[2]};
        double[] meters = {GIZMO_LENGTH, GIZMO_LENGTH, GIZMO_LENGTH};
        switch (page) {
            case SEAT -> {
                // 座席は姿勢だけ掛けた車の座標（m）にそのまま置かれる
                CarModel.Vec3 seat = CarSeat.current(carId);
                aimGizmo(PartAnchorLayout.Frame.CAR, new double[]{seat.x(), seat.y(), seat.z()}, meters, meters);
            }
            case STEERING -> {
                // 中心はメッシュから。ずらし（m）は車体の拡大で割ってから足される（CarObjRenderer の drawSteeringWheel）
                double[] center = MeshShape.get(model.bodyModel()).steeringCenter(
                        CarSeat.currentSteeringColumn(carId), CarSeat.currentSteeringCenter(carId));
                CarModel.Vec3 offset = CarSeat.currentSteering(carId);
                if (center == null) {
                    SeatGizmo.clear();
                } else {
                    aimGizmo(PartAnchorLayout.Frame.BODY, new double[]{center[0] + offset.x() / scale[0],
                            center[1] + offset.y() / scale[1], center[2] + offset.z() / scale[2]}, onMesh, meters);
                }
            }
            case SHIFTER -> {
                CarModel.Vec3 knob = CarSeat.currentShifter(carId);
                if (knob == null) {
                    SeatGizmo.clear();
                } else {
                    aimGizmo(PartAnchorLayout.Frame.BODY, new double[]{knob.x(), knob.y(), knob.z()}, onMesh, onMesh);
                }
            }
            case PLATE_FRONT, PLATE_REAR -> {
                PlateMounts.Mount mount = plateMount();
                if (mount == null) {
                    SeatGizmo.clear();
                } else {
                    aimGizmo(PartAnchorLayout.Frame.BODY, new double[]{mount.x(), mount.y(), mount.z()}, onMesh, onMesh);
                }
            }
            default -> SeatGizmo.clear();
        }
    }

    private void aimGizmo(PartAnchorLayout.Frame frame, double[] origin, double[] lengths, double[] span) {
        SeatGizmo.aim(frame, origin, lengths);
        System.arraycopy(span, 0, gizmoSpan, 0, 3);
    }

    /** ギズモの、マウスの下にある軸（0〜2）。先のつまみか、軸の線の近く。無ければ -1。 */
    private int gizmoAxisAt(double mouseX, double mouseY) {
        float[][] points = gizmo;
        if (points == null || points[0] == null || !inCenter(mouseX, mouseY)) {
            return -1;
        }
        int best = -1;
        double bestDistance = GIZMO_GRAB;
        for (int axis = 0; axis < 3; axis++) {
            float[] tip = points[axis + 1];
            if (tip == null) {
                continue;
            }
            // 中心の近くは 3 本が重なるので、線は中心から 3 割より先だけを見る
            double ax = tip[0] - points[0][0];
            double ay = tip[1] - points[0][1];
            double length2 = ax * ax + ay * ay;
            double t = length2 < 1.0e-6 ? 1.0
                    : Mth.clamp(((mouseX - points[0][0]) * ax + (mouseY - points[0][1]) * ay) / length2, 0.3, 1.0);
            double dx = mouseX - (points[0][0] + ax * t);
            double dy = mouseY - (points[0][1] + ay * t);
            double distance = Math.sqrt(dx * dx + dy * dy);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = axis;
            }
        }
        return best;
    }

    /** つまんだ軸を、マウスの動きのうち軸に沿ったぶんだけ動かす。 */
    private void dragGizmo(double dragX, double dragY) {
        float[][] points = gizmo;
        Row[] rows = rows();
        if (points == null || points[0] == null || points[gizmoAxis + 1] == null || gizmoAxis >= rows.length) {
            return;
        }
        double ax = points[gizmoAxis + 1][0] - points[0][0];
        double ay = points[gizmoAxis + 1][1] - points[0][1];
        double length2 = ax * ax + ay * ay;
        // 軸がほぼ視線と重なっている（画面で点になる）ときは動かさない。少しの動きで飛ぶ
        if (length2 < 16.0) {
            return;
        }
        Row row = rows[gizmoAxis];
        gizmoValue = Mth.clamp(gizmoValue + (dragX * ax + dragY * ay) / length2 * gizmoSpan[gizmoAxis],
                row.min(), row.max());
        set(row, Math.round(gizmoValue / row.step()) * row.step());
        syncSliders();
    }

    /** ギズモを描く。黄色の 3 本の軸と先のつまみ。マウスの下・つまんでいる軸は白。 */
    private void drawGizmo(UiGraphics graphics, int mouseX, int mouseY) {
        float[][] points = gizmo;
        if (points == null || points[0] == null) {
            return;
        }
        graphics.enableScissor(frameLeft + MENU_WIDTH, TOP_BAR, panelLeft, height - BOTTOM_BAR);
        int hot = gizmoAxis >= 0 ? gizmoAxis : gizmoAxisAt(mouseX, mouseY);
        String[] names = {"X", "Y", "Z"};
        int cx = Math.round(points[0][0]);
        int cy = Math.round(points[0][1]);
        for (int axis = 0; axis < 3; axis++) {
            float[] tip = points[axis + 1];
            if (tip == null) {
                continue;
            }
            int color = axis == hot ? 0xFFFFFFFF : ScreenStyle.ACCENT;
            int tx = Math.round(tip[0]);
            int ty = Math.round(tip[1]);
            line(graphics, cx, cy, tx, ty, color);
            int half = GIZMO_KNOB / 2;
            graphics.fill(tx - half - 1, ty - half - 1, tx + half + 2, ty + half + 2, 0xFF141414);
            graphics.fill(tx - half, ty - half, tx + half + 1, ty + half + 1, color);
            graphics.drawString(font, names[axis], tx + half + 3, ty - 4, color);
        }
        graphics.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF141414);
        graphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, ScreenStyle.ACCENT);
        graphics.disableScissor();
    }

    /** 2 点を結ぶ線（1 ピクセルの点を並べる。画面の外へ長く伸びた線は端で止める）。 */
    private static void line(UiGraphics graphics, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.min(600, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            int x = steps == 0 ? x0 : x0 + (x1 - x0) * i / steps;
            int y = steps == 0 ? y0 : y0 + (y1 - y0) * i / steps;
            graphics.fill(x, y, x + 1, y + 1, color);
        }
    }

    /** 開いている項目の説明。 */
    private RaceText helpText() {
        return RaceText.translatable(switch (page) {
            case BODY -> "screen.kurumamod.seat.design.note";
            case SEAT -> "screen.kurumamod.seat.help.seat";
            case STEERING -> "screen.kurumamod.seat.help.steering";
            case SHIFTER -> "screen.kurumamod.seat.help.shifter";
            case PLATE_FRONT, PLATE_REAR -> "screen.kurumamod.seat.help.plate";
            case WHEEL -> "screen.kurumamod.seat.wheel.gauge_note";
        });
    }

    /**
     * いま動かしている物の、フロアからの高さ [m]。カメラの回転の中心をここへ上げる（寄っても画面から外れないように）。
     * 車体の拡大は掛けていない——だいたいの高さで足りる。
     */
    private double focusHeight() {
        return switch (page) {
            case BODY -> 0.6;
            case SEAT, STEERING -> 0.9;
            case SHIFTER -> {
                CarModel.Vec3 knob = CarSeat.currentShifter(carId);
                yield knob != null ? knob.y() : SHIFTER_START.y();
            }
            case PLATE_FRONT, PLATE_REAR -> {
                PlateMounts.Mount mount = plateMount();
                yield mount != null ? mount.y() : 0.6;
            }
            case WHEEL -> 0.45;
        };
    }

    @Override
    protected void init() {
        sliders.clear();
        frameLeft = UiFrame.left(width);
        frameRight = UiFrame.right(width);
        panelWidth = Mth.clamp((int) ((frameRight - frameLeft) * 0.36), 176, 236);
        panelLeft = frameRight - panelWidth;
        ShowroomCamera.focus(focusHeight());

        // 右のパネルの段取り。上から題・説明・（ナンバーの候補）・行・ひとこと・貼る JSON・コピー。
        // 行が入りきらなければ、説明、JSON の順に行数を削る
        Row[] rows = rows();
        int top = TOP_BAR + 3;
        int bottom = height - BOTTOM_BAR - 3;
        int chips = page.isPlate() ? CHIPS_HEIGHT : 0;
        helpLines = Math.min(2, font.split(helpText(), contentWidth()).size());
        jsonLines = 3;
        while (rowSpace(top, bottom, chips) < rows.length * ROW_MIN && (helpLines > 0 || jsonLines > 1)) {
            // JSON は 2 行あればだいたい読めるので先に 1 行削り、次に説明、最後に JSON を 1 行まで
            if (jsonLines > 2 || helpLines == 0) {
                jsonLines--;
            } else {
                helpLines--;
            }
        }
        rowPitch = Mth.clamp(rowSpace(top, bottom, chips) / rows.length, ROW_MIN, ROW_MAX);
        rowsTop = top + TITLE_HEIGHT + helpHeight() + chips;

        int x = contentLeft();
        int sliderWidth = contentWidth() - 3 * (BUTTON_WIDTH + 2);
        for (int i = 0; i < rows.length; i++) {
            Row row = rows[i];
            Slider slider = new Slider(x + BUTTON_WIDTH + 2, rowY(i) + 10, sliderWidth, rowPitch - 12, row);
            // メッシュの持ち主がいない（車の JSON にメッシュを直接書いた以前の車）ときは動かせない
            slider.active = !(row.group() == Group.WHEEL_PART && meshOwner() == null)
                    && !(row.group() == Group.PLATE && plateMount() == null);
            sliders.add(slider);
            addRenderableWidget(slider);
        }
        if (page.isPlate()) {
            addPlateButtons(x, rowsTop - CHIPS_HEIGHT, contentWidth());
        }
    }

    private int helpHeight() {
        return helpLines == 0 ? 0 : helpLines * font.lineHeight + 3;
    }

    private int jsonHeight() {
        return jsonLines * font.lineHeight + 5;
    }

    /** 行に使える高さ。 */
    private int rowSpace(int top, int bottom, int chips) {
        return bottom - top - TITLE_HEIGHT - helpHeight() - chips - NOTE_HEIGHT - jsonHeight() - COPY_HEIGHT;
    }

    /** いまの画面のボタン（自分で描くもの）を並べる。描くときと押されたときに同じ並びを使う。 */
    private List<Tile> tiles() {
        List<Tile> tiles = new ArrayList<>();
        // 左: 項目のメニュー
        int menuLeft = frameLeft + 4;
        int menuWidth = MENU_WIDTH - 8;
        int y = TOP_BAR + 2 + MENU_HEAD;
        for (Page each : CAR_PAGES) {
            tiles.add(menuTile(each, menuLeft, y, menuWidth));
            y += MENU_ITEM + 1;
        }
        y += MENU_HEAD;
        tiles.add(menuTile(Page.WHEEL, menuLeft, y, menuWidth));
        int bottom = height - BOTTOM_BAR - 3;
        tiles.add(new Tile(menuLeft, bottom - 2 * MENU_ITEM - 1, menuWidth, MENU_ITEM,
                text("screen.kurumamod.seat.copy_changed"), null, false, true, false, this::copyChanged));
        tiles.add(new Tile(menuLeft, bottom - MENU_ITEM, menuWidth, MENU_ITEM,
                text("gui.done"), null, false, true, false, this::onClose));

        // 真ん中の上: 決まった角度から見る。一人称では回せないので押せない
        boolean orbit = !CarClient.get().firstPerson();
        int vx = frameLeft + MENU_WIDTH + 6 + font.width(text("screen.kurumamod.seat.view")) + 5;
        String[] views = {"rear", "side", "front", "top"};
        float[][] angles = {{0.0F, 10.0F}, {90.0F, 8.0F}, {150.0F, 12.0F}, {0.0F, 50.0F}};
        for (int i = 0; i < views.length; i++) {
            String label = text("screen.kurumamod.seat.view." + views[i]);
            int w = font.width(label) + 10;
            float[] angle = angles[i];
            tiles.add(new Tile(vx, TOP_BAR + 4, w, 13, label, null, false, orbit, false,
                    () -> ShowroomCamera.look(angle[0], angle[1])));
            vx += w + 2;
        }

        // 右: 題の右に「全部戻す」、各行に − ＋ R、下にコピー
        String reset = text("screen.kurumamod.seat.reset_all");
        int resetWidth = font.width(reset) + 8;
        tiles.add(new Tile(panelLeft + panelWidth - PAD - resetWidth, TOP_BAR + 3, resetWidth, 12,
                reset, null, false, true, false, this::resetSection));
        Row[] rows = rows();
        int x = contentLeft();
        int right = x + contentWidth();
        for (int i = 0; i < rows.length && i < sliders.size(); i++) {
            Row row = rows[i];
            Slider slider = sliders.get(i);
            int wy = rowY(i) + 10;
            int wh = rowPitch - 12;
            tiles.add(new Tile(x, wy, BUTTON_WIDTH, wh, "-", null, false, slider.active, false,
                    () -> nudge(row, slider, -1)));
            tiles.add(new Tile(right - 2 * BUTTON_WIDTH - 2, wy, BUTTON_WIDTH, wh, "+", null, false, slider.active,
                    false, () -> nudge(row, slider, 1)));
            // 変えていない行の R は押せない見た目にする（G の画面と同じ）
            tiles.add(new Tile(right - BUTTON_WIDTH, wy, BUTTON_WIDTH, wh, "R", null, false,
                    slider.active && changed(row), false, () -> {
                        set(row, original(row));
                        syncSliders();
                    }));
        }
        tiles.add(new Tile(x, bottom - COPY_HEIGHT + 2, contentWidth(), COPY_HEIGHT - 2,
                text("screen.kurumamod.seat.copy"), null, true, true, false, () -> copy(json())));
        return tiles;
    }

    private Tile menuTile(Page each, int x, int y, int w) {
        int changed = changedCount(each);
        return new Tile(x, y, w, MENU_ITEM,
                text("screen.kurumamod.seat.section." + each.name().toLowerCase(Locale.ROOT)),
                changed > 0 ? Integer.toString(changed) : "", each == page, true, changed > 0, () -> open(each));
    }

    private static String text(String key) {
        return RaceText.translatable(key).getString();
    }

    private void syncSliders() {
        for (Slider slider : sliders) {
            slider.sync();
        }
    }

    private void copy(String json) {
        CarClient.get().setClipboard(json);
        copiedFrames = 60;
    }

    /**
     * 開いているファイルの、JSON から変えた項目をまとめてコピーする。1 つも変えていなければ開いている項目だけ。
     * ナンバーは前後で 1 つのブロックなので 1 回だけ出す。
     */
    private void copyChanged() {
        if (!page.isCar()) {
            copy(json());
            return;
        }
        List<String> blocks = new ArrayList<>();
        Page keep = page;
        try {
            boolean plates = false;
            for (Page each : CAR_PAGES) {
                if (changedCount(each) == 0 || each.isPlate() && plates) {
                    continue;
                }
                plates |= each.isPlate();
                page = each;
                blocks.add(json());
            }
        } finally {
            page = keep;
        }
        copy(blocks.isEmpty() ? json() : String.join(",\n", blocks));
    }

    /** その項目で、JSON の値から動かした行の数。ナンバーの行はどちら側かをページで見るので、数える間だけ切り替える。 */
    private int changedCount(Page each) {
        Page keep = page;
        page = each;
        try {
            int count = 0;
            for (Row row : rows()) {
                if (changed(row)) {
                    count++;
                }
            }
            return count;
        } finally {
            page = keep;
        }
    }

    /** JSON の値から動かした行か。JSON に書いていない項目（NaN）は、手で値を入れたかで見る。 */
    private boolean changed(Row row) {
        double original = original(row);
        if (!Double.isNaN(original)) {
            return Math.abs(get(row) - original) > 1.0e-6;
        }
        return switch (row.group()) {
            case SHIFTER -> CarSeat.hasShifterOverride(carId);
            case STEERING -> row.axis() == COLUMN && CarSeat.hasSteeringColumnOverride(carId);
            case WHEEL_PART -> meshOwner() != null && hasPartOverride(row);
            default -> false;
        };
    }

    /** 開いている項目を JSON の値へ戻す。 */
    private void resetSection() {
        switch (page) {
            case BODY -> CarModel.clearDesignOverride(carId);
            case SEAT -> CarSeat.clearOverride(carId);
            case STEERING -> CarSeat.clearSteeringOverride(carId);
            case SHIFTER -> CarSeat.clearShifterOverride(carId);
            case PLATE_FRONT, PLATE_REAR -> {
                PlateMounts.clearOverride(carId);
                rebuildWidgets();
            }
            case WHEEL -> {
                CarId part = meshOwner();
                if (part != null) {
                    CarPartModel.clearMeshOverride(part);
                }
            }
        }
        syncSliders();
    }

    /**
     * ナンバーの項目の、行の上の段。左がこの側のどの候補を動かすか（中央・左・右など）、右が揃える端。
     * 候補を替えると乗っている車もその候補に付け替える。
     */
    private void addPlateButtons(int x, int y, int total) {
        List<PlateMounts.Mount> side = PlateMounts.get(carId).side(plateFront());
        int half = (total - 4) / 2;
        if (side.isEmpty()) {
            return;
        }
        List<Integer> choices = new ArrayList<>();
        for (int i = 0; i < side.size(); i++) {
            choices.add(i);
        }
        addRenderableWidget(UiCycleButton.<Integer>builder(
                        index -> RaceText.literal(side.get(index).id()))
                .withValues(choices)
                .withInitialValue(plateIndex(side.size()))
                .create(x, y, half, 14, RaceText.translatable("screen.kurumamod.seat.plate.mount"),
                        (button, index) -> selectPlateMount(index)));
        PlateMounts.Mount mount = plateMount();
        if (mount != null) {
            addRenderableWidget(UiCycleButton.<PlateMounts.Anchor>builder(
                            anchor -> RaceText.translatable("screen.kurumamod.seat.plate.anchor."
                                    + anchor.serializedName()))
                    .withValues(PlateMounts.Anchor.values())
                    .withInitialValue(mount.anchor())
                    .create(x + half + 4, y, half, 14, RaceText.translatable("screen.kurumamod.seat.plate.anchor"),
                            (button, anchor) -> {
                                PlateMounts.Mount now = plateMount();
                                if (now != null) {
                                    setPlateMount(now.withAnchor(anchor));
                                }
                            }));
        }
    }

    private void nudge(Row row, Slider slider, int direction) {
        if (!slider.active) {
            return;
        }
        set(row, get(row) + direction * row.step() * (CarClient.get().shiftDown() ? 10.0 : 1.0));
        slider.sync();
    }

    /** 開いているタブのファイルにそのまま貼れる行（開いているページの分）。 */
    private String json() {
        return switch (page) {
            case BODY -> designJson();
            case SEAT -> seatJson();
            case STEERING -> steeringJson();
            case SHIFTER -> shifterJson();
            case PLATE_FRONT, PLATE_REAR -> platesJson();
            case WHEEL -> {
                CarId owner = meshOwner();
                yield owner == null ? "" : wheelMeshJson(owner, true);
            }
        };
    }

    /**
     * 部品の {@code wheel}。<b>ブロックごと置き換えられる形</b>で出す（書いてあったオフセットの既定値も残す）。
     * 書いていない項目は書かない（大きさはゲージと同じなら、リムの半径は測るままなら書かない）。
     *
     * @param full false なら画面に出す短い形（モデルとテクスチャを省く）
     */
    private String wheelMeshJson(CarId owner, boolean full) {
        CarPartModel part = CarPartModel.get(owner);
        double design = meshValue(part, PART_ROWS[DESIGN_RADIUS]);
        List<String> fields = new ArrayList<>();
        if (full) {
            fields.add("\"model\": \"" + part.model() + "\"");
            if (part.texture() != null) {
                fields.add("\"texture\": \"" + part.texture() + "\"");
            }
            if (part.offset() != null) {
                fields.add("\"offset\": " + array(part.offset()));
            }
        }
        if (part.scale() != null) {
            fields.add("\"scale\": " + array(part.scale()));
        }
        if (Math.abs(design - CarModel.GAUGE_WHEEL_RADIUS) > 1.0e-6) {
            fields.add("\"designRadius\": " + number(design));
        }
        if (part.rimRadius() != null && part.rimRadius() > 0.0) {
            fields.add("\"rimRadius\": " + number(part.rimRadius()));
        }
        return "\"wheel\": { " + String.join(", ", fields) + " }";
    }

    private String seatJson() {
        return "\"seat\": " + array(CarSeat.current(carId));
    }

    /** {@code shifter}。位置がどこにも無ければ空（貼るものが無い）。 */
    private String shifterJson() {
        CarModel.Vec3 knob = CarSeat.currentShifter(carId);
        return knob == null ? "" : "\"shifter\": " + array(knob);
    }

    private String steeringJson() {
        // JSON に書いたコラムの角度は、ここで落とすと貼り直したときに回らなくなる
        double column = CarSeat.currentSteeringColumn(carId);
        double center = CarSeat.currentSteeringCenter(carId);
        return "\"steering\": { \"offset\": " + array(CarSeat.currentSteering(carId))
                + ", \"tilt\": " + number(CarSeat.currentSteeringTilt(carId))
                + (Double.isNaN(column) ? "" : ", \"column\": " + number(column))
                + (center == 0.0 ? "" : ", \"center\": " + number(center)) + " }";
    }

    private String designJson() {
        CarModel.Design d = CarModel.get(carId).design();
        return "\"designWheelBase\": " + number(d.wheelBase())
                + ", \"designRideHeight\": " + number(d.rideHeight());
    }

    private static String array(CarModel.Vec3 v) {
        return String.format(Locale.ROOT, "[%s, %s, %s]", number(v.x()), number(v.y()), number(v.z()));
    }

    private static String number(double v) {
        String s = String.format(Locale.ROOT, "%.4f", v);
        // 末尾の 0 を落とす（0.5500 → 0.55、-0.0000 → 0.0）
        s = s.replaceAll("0+$", "");
        if (s.endsWith(".")) {
            s += "0";
        }
        return s.equals("-0.0") ? "0.0" : s;
    }

    @Override
    public void render(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // renderBackground は呼ばない。車を見ながら動かす画面なので、暗くするのは左右のパネルと上下の帯だけ
        // ギズモ: 世界を描くときに写しておいてもらった点を受け取り、次のフレームのぶんを頼む。パネルより先に描く
        gizmo = SeatGizmo.take();
        aimGizmo();
        drawGizmo(graphics, mouseX, mouseY);
        int bottomBar = height - BOTTOM_BAR;
        graphics.fill(frameLeft, 0, frameRight, TOP_BAR, BAR);
        graphics.fill(frameLeft, bottomBar, frameRight, height, BAR);
        graphics.fill(frameLeft, TOP_BAR, frameLeft + MENU_WIDTH, bottomBar, PANEL);
        graphics.fill(panelLeft, TOP_BAR, frameRight, bottomBar, PANEL);

        // 上の帯: 題と車種、右にいま動かしているファイル（貼り先）
        graphics.fill(frameLeft + 4, 3, frameLeft + 6, TOP_BAR - 3, ScreenStyle.ACCENT);
        String head = title.getString();
        graphics.drawString(font, head, frameLeft + 10, 3, ScreenStyle.LABEL, false);
        graphics.drawString(font, carId.toString(), frameLeft + 10 + font.width(head) + 8, 3, ScreenStyle.SUB, false);
        String target = pasteTarget();
        graphics.drawString(font, target, frameRight - 6 - font.width(target), 3, ScreenStyle.ACCENT, false);

        // 左: ファイルの見出し（項目のボタンは下でまとめて描く）
        CarId owner = meshOwner();
        int headY = TOP_BAR + 2;
        menuHead(graphics, headY, "screen.kurumamod.seat.tab.car", carId.getPath() + ".json");
        menuHead(graphics, headY + MENU_HEAD + CAR_PAGES.length * (MENU_ITEM + 1),
                "screen.kurumamod.seat.tab.wheel", owner == null ? "-" : owner.getPath() + ".json");

        // 真ん中の上: 視点
        graphics.drawString(font, text("screen.kurumamod.seat.view"), frameLeft + MENU_WIDTH + 6, TOP_BAR + 7,
                ScreenStyle.LABEL);

        // 右: 題（白い文字と左の短い黄色の線）と説明
        int x = contentLeft();
        int top = TOP_BAR + 3;
        graphics.fill(x, top + 5, x + 8, top + 6, ScreenStyle.ACCENT);
        graphics.drawString(font, text("screen.kurumamod.seat.section." + page.name().toLowerCase(Locale.ROOT)),
                x + 12, top + 2, ScreenStyle.LABEL, false);
        List<RaceText> help = font.split(helpText(), contentWidth());
        for (int i = 0; i < helpLines && i < help.size(); i++) {
            graphics.drawString(font, help.get(i), x, top + TITLE_HEIGHT + i * font.lineHeight, ScreenStyle.HINT, false);
        }

        // 行。名前（JSON から変えていれば黄色、動かしても見えなければ灰色）と、右に JSON の中での名前
        Row[] rows = rows();
        for (int i = 0; i < rows.length; i++) {
            Row row = rows[i];
            int y = rowY(i);
            graphics.fill(panelLeft + 2, y - 1, frameRight - 2, y + rowPitch - 1,
                    (i & 1) == 0 ? ScreenStyle.ROW : ScreenStyle.ROW_ALT);
            RaceText label = row.group() == Group.DESIGN
                    ? RaceText.translatable("screen.kurumamod.seat.design." + row.key())
                    : isWheel(row)
                    ? RaceText.translatable("screen.kurumamod.seat.wheel." + row.key())
                    : RaceText.translatable("screen.kurumamod.seat." + row.key());
            int color = shadowed(row) ? ScreenStyle.SUB : changed(row) ? ScreenStyle.ACCENT : ScreenStyle.LABEL;
            graphics.drawString(font, label, x, y + 1, color, false);
            String key = jsonKey(row);
            graphics.drawString(font, key, x + contentWidth() - font.width(key), y + 1, ScreenStyle.SUB, false);
        }

        // 行の下のひとこと（1 行。入りきらなければ切る）
        int bottom = bottomBar - 3;
        int jsonTop = bottom - COPY_HEIGHT - jsonHeight();
        if (copiedFrames > 0) {
            copiedFrames--;
        }
        String note = copiedFrames > 0 ? text("screen.kurumamod.seat.copied") : noteText();
        if (note != null) {
            graphics.drawString(font, font.plainSubstrByWidth(note, contentWidth()), x, jsonTop - NOTE_HEIGHT,
                    copiedFrames > 0 ? ScreenStyle.ACCENT : noteWarns() ? WARN : ScreenStyle.SUB, false);
        }

        // 貼る JSON（コピーされる中身そのまま。長ければ折り返して入るぶんだけ）
        graphics.fill(x - 2, jsonTop, x + contentWidth() + 2, jsonTop + jsonHeight() - 2, ScreenStyle.ROW_ALT);
        List<RaceText> json = font.split(RaceText.literal(json()), contentWidth());
        for (int i = 0; i < jsonLines && i < json.size(); i++) {
            graphics.drawString(font, json.get(i), x, jsonTop + 2 + i * font.lineHeight, ScreenStyle.LABEL, false);
        }

        // 下の帯: 操作。ボディとホイールは、車に重ねている水色の線（Blender のゲージ）が何かを出す
        String hint = page == Page.BODY || page == Page.WHEEL
                ? text("screen.kurumamod.seat.gauge_legend")
                : RaceText.translatable("screen.kurumamod.seat.hint", pasteTarget()).getString();
        graphics.drawString(font, font.plainSubstrByWidth(hint, frameRight - frameLeft - 12), frameLeft + 6,
                bottomBar + 2, ScreenStyle.HINT, false);

        for (Tile tile : tiles()) {
            drawTile(graphics, tile, tile.enabled() && tile.contains(mouseX, mouseY));
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** メニューの、ファイルの見出し。名前の下にファイル名。 */
    private void menuHead(UiGraphics graphics, int y, String key, String file) {
        graphics.drawString(font, text(key), frameLeft + 6, y + 2, ScreenStyle.LABEL, false);
        graphics.drawString(font, font.plainSubstrByWidth(file, MENU_WIDTH - 12), frameLeft + 6, y + 11,
                ScreenStyle.SUB, false);
    }

    private void drawTile(UiGraphics graphics, Tile tile, boolean hovered) {
        ScreenStyle.tileBox(graphics, tile.x(), tile.y(), tile.w(), tile.h(), tile.selected(), hovered, tile.h());
        int color = tile.selected() ? ScreenStyle.LABEL_ON_ACCENT
                : !tile.enabled() ? ScreenStyle.SUB : tile.marked() ? ScreenStyle.ACCENT : ScreenStyle.LABEL;
        int textY = tile.y() + (tile.h() - 8) / 2;
        if (tile.badge() == null) {
            graphics.drawString(font, tile.label(), tile.x() + (tile.w() - font.width(tile.label())) / 2, textY,
                    color, false);
            return;
        }
        // メニューの項目。名前は左、変えた行の数は右
        graphics.drawString(font, font.plainSubstrByWidth(tile.label(), tile.w() - 10 - font.width(tile.badge())),
                tile.x() + 5, textY, color, false);
        graphics.drawString(font, tile.badge(), tile.x() + tile.w() - 5 - font.width(tile.badge()), textY, color, false);
    }

    /** その行の、JSON の中での名前。貼った先でどれがどれか分かるように。 */
    private static String jsonKey(Row row) {
        return switch (row.group()) {
            case SEAT -> "seat[" + row.axis() + "]";
            case SHIFTER -> "shifter[" + row.axis() + "]";
            case STEERING -> row.axis() <= 2 ? "offset[" + row.axis() + "]" : row.key();
            case DESIGN -> row.axis() == WHEEL_BASE ? "designWheelBase" : "designRideHeight";
            case PLATE -> row.axis() <= 2 ? "pos[" + row.axis() + "]"
                    : row.axis() == PLATE_PITCH ? "pitch" : row.axis() == PLATE_YAW ? "yaw" : "scale";
            case WHEEL_PART -> switch (row.axis()) {
                case WIDTH -> "scale[0]";
                case DESIGN_RADIUS -> "designRadius";
                default -> "rimRadius";
            };
        };
    }

    /** 行の下に出すひとこと。無ければ null。 */
    @org.jetbrains.annotations.Nullable
    private String noteText() {
        if (anyShadowed()) {
            return text("screen.kurumamod.seat.wheel.shadowed");
        }
        switch (page) {
            case SEAT -> {
                // 目線は実際のプレイヤーの目から測る（座席の Y に乗り方のずれと目の高さが足される）
                double eye = CarClient.get().eyeAboveVehicle();
                return Double.isNaN(eye) ? null : RaceText.translatable("screen.kurumamod.seat.eye",
                        String.format(Locale.ROOT, "%.3f", eye)).getString();
            }
            case SHIFTER -> {
                if (CarSeat.currentShifter(carId) == null) {
                    return text("screen.kurumamod.seat.shifter.none");
                }
                // メッシュのオブジェクトから読めているなら、JSON に書かなくてよい
                return !CarSeat.hasShifterOverride(carId) && CarModel.fromJson(carId).shifter() == null
                        ? text("screen.kurumamod.seat.shifter.mesh") : null;
            }
            case PLATE_FRONT, PLATE_REAR -> {
                if (plateMount() == null) {
                    return text("screen.kurumamod.seat.plate.none");
                }
                // 自動で置いた位置なら、それと分かるように（JSON に貼れば固定される）
                return PlateMounts.get(carId).automatic() ? text("screen.kurumamod.seat.plate.auto") : null;
            }
            case WHEEL -> {
                return meshOwner() == null ? text("screen.kurumamod.seat.wheel.legacy") : null;
            }
            default -> {
                return null;
            }
        }
    }

    /** ひとことが「直す所がある」の話か（赤みで出す）。 */
    private boolean noteWarns() {
        return anyShadowed() || page == Page.SHIFTER && CarSeat.currentShifter(carId) == null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // ギズモの軸をつまんだら、離すまで（＝次に押すまで）その軸を動かす
        gizmoAxis = gizmoAxisAt(mouseX, mouseY);
        if (gizmoAxis >= 0) {
            Row[] rows = rows();
            gizmoValue = gizmoAxis < rows.length ? get(rows[gizmoAxis]) : 0.0;
            return true;
        }
        for (Tile tile : tiles()) {
            if (tile.contains(mouseX, mouseY)) {
                if (tile.enabled()) {
                    tile.action().run();
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** 回転の中心をふだんの高さへ戻す（{@link ShowroomCamera#focus}）。 */
    @Override
    public void removed() {
        ShowroomCamera.focus(Double.NaN);
        SeatGizmo.clear();
        super.removed();
    }

    /** コピーした行の貼り先（画面に収まるよう、assets/<名前空間>/ を省いた形）。 */
    private String pasteTarget() {
        if (page.isCar()) {
            return "vehicles/" + carId.getPath() + ".json";
        }
        CarId owner = meshOwner();
        return owner == null ? "-" : "car_parts/" + owner.getPath() + ".json";
    }

    /** 動かしても見えない行があるか（メッシュの持ち主がいないのは別に出すので数えない）。 */
    private boolean anyShadowed() {
        if (page == Page.WHEEL && meshOwner() == null) {
            return false;
        }
        for (Row row : rows()) {
            if (shadowed(row)) {
                return true;
            }
        }
        return false;
    }

    /** JSON に書いていない項目に、手で値を入れたか。 */
    private boolean hasPartOverride(Row row) {
        CarId owner = meshOwner();
        if (owner == null) {
            return false;
        }
        Double now = written(CarPartModel.get(owner), row);
        Double json = written(CarPartModel.fromJson(owner), row);
        return now == null ? json != null : !now.equals(json);
    }

    /** ホイールの JSON にその項目が書いてあればその値、書いていなければ null。スケールは必ず値がある。 */
    @org.jetbrains.annotations.Nullable
    private static Double written(CarPartModel part, Row row) {
        return switch (row.axis()) {
            case WIDTH -> part.scale() != null ? Double.valueOf(part.scale().x()) : null;
            case RIM_RADIUS -> part.rimRadius() != null && part.rimRadius() > 0.0 ? part.rimRadius() : null;
            default -> part.designRadius() != null && part.designRadius() > 0.0
                    ? part.designRadius() : Double.valueOf(CarModel.GAUGE_WHEEL_RADIUS);
        };
    }

    /** 一人称でドラッグしたときの回り方 [度／画面の 1 ピクセル]。 */
    private static final double LOOK_DEGREES_PER_PIXEL = 0.15;

    /**
     * 何も無いところをドラッグしたら視点を動かす。先にウィジェットへ渡すこと（スライダーをつまんだ指が
     * カメラも動かしては困る）。
     *
     * <p>三人称はセッティング画面（G）と同じく車のまわりを回す（{@link CarChaseCamera#orbit}）。
     * <b>一人称は頭の向きを回す</b>——座席は運転席から見回して決めるもので、{@code orbit} は一人称では
     * 効かないため。マウスの移動は GUI の座標で来るので、画面の倍率を掛けて実際のピクセルへ戻す。</p>
     */
    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (super.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
            return true;
        }
        if (gizmoAxis >= 0) {
            dragGizmo(dragX, dragY);
            return true;
        }
        // 左右のパネルの上では動かさない（スライダーの脇をつまんで車が回らないように）
        if (!RaceClient.get().hasPlayer() || !inCenter(mouseX, mouseY)) {
            return false;
        }
        if (CarClient.get().firstPerson()) {
            // Entity#turn は渡した値に 0.15 を掛けて度にする
            double pixels = RaceClient.get().guiScale();
            CarClient.get().turnPlayer(dragX * pixels * LOOK_DEGREES_PER_PIXEL / 0.15,
                    dragY * pixels * LOOK_DEGREES_PER_PIXEL / 0.15);
        } else {
            CarClient.get().orbitCamera(dragX, dragY);
        }
        return true;
    }

    /** ホイールで寄り引き（三人称だけ。セッティング画面と同じ）。 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double delta) {
        if (super.mouseScrolled(mouseX, mouseY, scrollX, delta)) {
            return true;
        }
        if (!CarClient.get().firstPerson() && inCenter(mouseX, mouseY)) {
            CarClient.get().zoomCamera(delta);
        }
        return true;
    }

    /**
     * 運転に使うキーは画面へ渡さない。開いたまま運転できるので（{@link CarClientDriver#isDrivableScreen}）、
     * 渡すとスペース（サイドブレーキ）でフォーカス中のボタンが押されたり、
     * 矢印キーに割り当てた人のハンドルでフォーカスやスライダーが動いたりする。
     */
    @Override
    public boolean keyPressed(UiKey key) {
        if (key.driving()) {
            return true;
        }
        return super.keyPressed(key);
    }

    /**
     * 1.21 の {@code Screen#render} は先に背景（暗幕とぼかし）を描く。一人称の見え方を見ながら
     * 動かす画面なので描かない。
     */
    @Override
    public void renderBackground(UiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!inWorld()) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class Slider extends UiSlider {
        private final Row row;

        Slider(int x, int y, int width, int height, Row row) {
            super(x, y, width, height, RaceText.empty(), 0.0);
            this.row = row;
            sync();
        }

        void sync() {
            value = Mth.clamp((get(row) - row.min()) / (row.max() - row.min()), 0.0, 1.0);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (row.group() == Group.SHIFTER && CarSeat.currentShifter(carId) == null) {
                setMessage(RaceText.literal("-"));
                return;
            }
            if (row.group() == Group.DESIGN) {
                setMessage(RaceText.literal(designText()));
                return;
            }
            if (isWheel(row)) {
                setMessage(RaceText.literal(wheelText()));
                return;
            }
            if (row.axis() == COLUMN) {
                setMessage(columnText());
                return;
            }
            if (row.group() == Group.PLATE && (row.axis() == PLATE_PITCH || row.axis() == PLATE_YAW)) {
                setMessage(RaceText.literal(String.format(Locale.ROOT, "%+.1f°", get(row))));
                return;
            }
            // 大きさは倍率（長さではない）
            if (row.group() == Group.PLATE && row.axis() == PLATE_SCALE) {
                setMessage(RaceText.literal(String.format(Locale.ROOT, "×%.2f", get(row))));
                return;
            }
            if (row.axis() != TILT) {
                setMessage(RaceText.literal(String.format(Locale.ROOT, "%.3f m", get(row))));
                return;
            }
            // 足し分だけでは何度になったか分からないので、コラムの角度（水平から）も出す
            double column = MeshShape.get(CarModel.get(carId).bodyModel())
                    .steeringColumnAngle(CarSeat.currentSteeringColumn(carId));
            String text = String.format(Locale.ROOT, "%+.1f°", get(row));
            if (!Double.isNaN(column)) {
                text += String.format(Locale.ROOT, "  (%.1f°)", column + get(row));
            }
            setMessage(RaceText.literal(text));
        }

        /** 書いた角度か、形から測った角度か（JSON に無い）、測れないのか。見分けが付かないと貼り忘れる。 */
        private RaceText columnText() {
            String angle = String.format(Locale.ROOT, "%.1f°", get(row));
            if (!Double.isNaN(CarSeat.currentSteeringColumn(carId))) {
                return RaceText.literal(angle);
            }
            if (Double.isNaN(MeshShape.get(CarModel.get(carId).bodyModel()).steeringColumnAngle(Double.NaN))) {
                return RaceText.translatable("screen.kurumamod.seat.column.none");
            }
            return RaceText.translatable("screen.kurumamod.seat.column.auto", angle);
        }

        /** 値だけでは何倍に描かれるのか分からないので、拡大率も添える（小さい値ほど大きく描かれる）。 */
        private String designText() {
            double v = get(row);
            String text = String.format(Locale.ROOT, "%.3f m", v);
            if (row.axis() == WHEEL_BASE) {
                text += String.format(Locale.ROOT, "  (×%.3f)", CarSpec.DEFAULT.wheelBase() / v);
            }
            return text;
        }

        private String wheelText() {
            if (row.group() == Group.WHEEL_PART && meshOwner() == null) {
                return "-";
            }
            double v = get(row);
            if (row.axis() == WIDTH) {
                return String.format(Locale.ROOT, "%.0f %%", v * 100.0);
            }
            if (row.axis() == DESIGN_RADIUS) {
                // 小さい値ほど大きく描かれるので、拡大率も添える
                DrivenCar car = ridingCar();
                double radius = car != null ? car.getSpec().wheelRadius() : CarSpec.DEFAULT.wheelRadius();
                return String.format(Locale.ROOT, "%.3f m  (×%.3f)", v, radius / v);
            }
            String text = String.format(Locale.ROOT, "%.3f m", v);
            CarId owner = meshOwner();
            if (owner != null && CarPartModel.get(owner).rimRadius() == null) {
                text += "  (" + RaceText.translatable("screen.kurumamod.seat.wheel.measured").getString() + ")";
            }
            return text;
        }

        @Override
        protected void applyValue() {
            // スライダーは行の刻み（1cm・0.5 度）。細かくはボタンで
            double raw = row.min() + value * (row.max() - row.min());
            set(row, Math.round(raw / row.step()) * row.step());
        }
    }
}
