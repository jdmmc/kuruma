package com.jdmmc.kurumamod.render;

import com.jdmmc.kurumamod.entity.CarEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import com.jdmmc.kurumamod.client.model.CarModel;
import com.jdmmc.kurumamod.client.light.HeadlightBeam;
import com.jdmmc.kurumamod.client.light.HeadlightAim;
import com.jdmmc.kurumamod.client.Vec3d;
import com.jdmmc.kurumamod.client.light.HeadlightGround;

/**
 * 灯火の描画。
 *
 * <p>4 つに分かれる:</p>
 * <ul>
 *   <li><b>レンズ</b> … {@code light_*} のオブジェクトを<b>明るさ最大</b>で描く。
 *       消灯時は車体と同じ明るさで、色だけ薄く残す</li>
 *   <li><b>路面の照り返し</b> … 配光（ロービームのカットオフ付き）を<b>実際のブロックの面</b>へ
 *       投影して明るくする（{@link #renderGround}）。<b>Minecraft には動的ライトが無い</b>ので
 *       世界の明るさは変わらないが、見た目の上では路面・段差・壁が照らされる</li>
 *   <li><b>光の筋</b> … ヘッドライトから伸びる薄い光の層（{@link #renderVolume}）</li>
 *   <li><b>光芒</b> … レンズの前に浮かべる光の滲み（{@link #renderGlows}）。
 *       正面から見たときだけ強く出る</li>
 * </ul>
 *
 * <p>どれも<b>周りが暗いときだけ濃くする</b>。昼間に出しっぱなしにすると
 * 白い板が浮いて見えるだけで、ヘッドライトには見えない。</p>
 *
 * <h2>座標</h2>
 *
 * <p>ここで扱う位置はすべて<b>車の補間位置を原点にした世界の向きの座標</b>。
 * レンズの位置と光軸は車体と同じ変換（{@link CarObjRenderer#applyRotations} と
 * {@link CarObjRenderer#applyBodyTransform}）から求めるので、<b>ノーズダイブで照射が手前へ
 * 寄り、スクワットで奥へ伸びる</b>。路面はブロックの座標から原点を引いて置く。</p>
 */
public final class CarLights {

    /** レンズの名前。Blender 側は役割ごとに 1 オブジェクトでよい（左右はミラーのままでよい）。 */
    public static final String HEAD = ObjModel.LIGHT_PREFIX + "head";
    public static final String TAIL = ObjModel.LIGHT_PREFIX + "tail";
    public static final String REVERSE = ObjModel.LIGHT_PREFIX + "reverse";

    /**
     * 点灯時のレンズの色。
     *
     * <p><b>テクスチャがレンズの色を持っていないときだけ</b>掛ける。UV が展開されている
     * レンズには {@link #TEXTURED_COLOR}（白）を掛けて、描かれた色をそのまま出す。</p>
     */
    private static final float[] HEAD_COLOR = {1.0F, 0.97F, 0.88F};
    private static final float[] TAIL_COLOR = {1.0F, 0.15F, 0.10F};
    private static final float[] REVERSE_COLOR = {1.0F, 1.0F, 1.0F};

    /** テクスチャに色が描かれているレンズへ掛ける色。明暗だけを残す。 */
    private static final float[] TEXTURED_COLOR = {1.0F, 1.0F, 1.0F};

    /** 消灯時にレンズへ掛ける暗さ。0 だと真っ黒になって穴に見える。 */
    private static final float OFF_DIM = 0.35F;
    /** テールランプは常時うっすら点いている。ブレーキで最大になる。 */
    private static final float TAIL_IDLE = 0.35F;

    /** 照らされた光の色（Ctrl+L で選ぶ。既定はハロゲン寄りの暖かい白）。書き換えないこと。 */
    private static float[] beamColor() {
        return com.jdmmc.kurumamod.config.ClientConfig.headlightColor.rgb();
    }

    // ---- 配光 ----------------------------------------------------------------------
    // 配光の形と露出は core の HeadlightBeam（pattern・exposure・aimDown）


    // ---- 路面 ----------------------------------------------------------------------

    /** これより遠い車の路面は描かない。ブロックを数百個調べるので。 */
    private static final double GROUND_MAX_DISTANCE = 96.0;
    /**
     * 照らされた面を昼の姿へどこまで近づけるか。1 で昼と同じ明るさ。
     *
     * <p>1 にすると照らされた路面だけ真昼になって、夜の景色から浮く。</p>
     */
    private static final float LIT_MAX = 0.82F;
    /** 照らされた面に重ねる光の色味（加算）。これが無いと白昼の色のままで、ライトの暖かさが出ない。 */
    private static final float GROUND_ADD = 0.12F;
    /** テクスチャを持たない面（水面など）は加算だけで描くので、そのぶん強く足す。 */
    private static final float UNTEXTURED_BOOST = 2.5F;

    // ---- 光の筋 --------------------------------------------------------------------

    private static final double VOLUME_LENGTH = 26.0;
    private static final int VOLUME_RINGS = 14;
    private static final int VOLUME_SEGMENTS = 20;
    /** 根元の半径 [m]。レンズより少し大きい。 */
    private static final double VOLUME_START_RADIUS = 0.12;
    /** 横の広がりの半角。配光の広がりより狭い（空気が光って見えるのは芯の近くだけ）。 */
    private static final double VOLUME_SPREAD_X = Math.tan(Math.toRadians(20.0));
    /** 下の縁。上の縁はカットオフ。 */
    private static final double VOLUME_BOTTOM = -Math.tan(Math.toRadians(9.0));
    private static final float VOLUME_ALPHA = 0.16F;

    // ---- 光芒 ----------------------------------------------------------------------

    private static final double HEAD_GLOW_RADIUS = 0.60;
    private static final double TAIL_GLOW_RADIUS = 0.34;
    private static final double BRAKE_GLOW_RADIUS = 0.52;
    private static final double REVERSE_GLOW_RADIUS = 0.30;
    /** 横に流れる光の筋（アナモルフィック風）の半分の長さ [m]。 */
    private static final double STREAK_LENGTH = 1.9;
    private static final double STREAK_HEIGHT = 0.035;
    private static final int GLOW_SEGMENTS = 16;
    /** 光芒の半径方向の濃さ。中心が詰まっていて外へ長く尾を引く。 */
    private static final double[] GLOW_RING_RADIUS = {0.0, 0.16, 0.42, 1.0};
    private static final float[] GLOW_RING_ALPHA = {1.0F, 0.55F, 0.16F, 0.0F};

    /**
     * 明るい場所でも残す濃さの割合。
     *
     * <p>0 にすると昼間はまったく出なくなる。<b>出ていないのか、出ていて見えないのかが
     * 区別できなくなる</b>ので、光の筋と光芒は薄くても常に出す。路面だけは昼間 0 にする
     * （昼の路面を 1 割明るくしても誰にも見えず、ブロックを調べる分だけ損）。</p>
     */
    private static final float VOLUME_DAYLIGHT = 0.20F;
    private static final float GLOW_DAYLIGHT = 0.15F;

    /** 路面の形は 1 ティックに 1 度だけ調べ直す。車ごとに持つ。 */
    private static final Map<CarEntity, HeadlightGround.Field> FIELDS = new WeakHashMap<>();

    private CarLights() {
    }

    /** レンズを描く。点いていれば明るさ最大、消えていれば車体と同じ明るさで暗く。 */
    public static void renderLenses(CarEntity car, ObjModel model, PoseStack pose,
                                    SubmitNodeCollector collector, int packedLight,
                                    net.minecraft.resources.Identifier texture) {
        java.util.Set<String> shown = shownParts(car, model);
        // 点灯の状態はいま読んでおく（頂点は後で、同じフレームのうちに積まれる）
        float head = headlightOn(car, CarModel.get(car.getCarId()), model) ? 1.0F : 0.0F;
        float tail = car.isBrakeLightOn() ? 1.0F : (car.isHeadlightOn() ? TAIL_IDLE : 0.0F);
        float reverse = car.isReverseLightOn() ? 1.0F : 0.0F;
        java.util.List<String> heads = model.roleNames(HEAD, shown);
        java.util.List<String> tails = model.roleNames(TAIL, shown);
        java.util.List<String> reverses = model.roleNames(REVERSE, shown);
        if (heads.isEmpty() && tails.isEmpty() && reverses.isEmpty()) {
            return;
        }
        // ObjModel.submit を通す: glTF のアニメーションの姿勢を預けた時点のまま描くため（リトラのレンズが動く）
        ObjModel.submit(collector, pose, RenderTypes.entityCutout(texture), (p, consumer) -> {
            for (String name : heads) {
                lens(model, p, consumer, packedLight, name, HEAD_COLOR, head);
            }
            for (String name : tails) {
                lens(model, p, consumer, packedLight, name, TAIL_COLOR, tail);
            }
            for (String name : reverses) {
                lens(model, p, consumer, packedLight, name, REVERSE_COLOR, reverse);
            }
        });
    }

    /** いま見せている部品の形。部品の中のライトは、その部品を付けているときだけ光る。 */
    private static java.util.Set<String> shownParts(CarEntity car, ObjModel body) {
        return CarModel.get(car.getCarId()).bodyParts(car.getEffectiveFitment(), body.optionalNames()).shown();
    }

    /**
     * その役目のライトの位置（いつものライトと、見せている部品の中のライト）。
     *
     * @param deltas glTF のアニメーションの姿勢（{@link CarObjRenderer#animationPose}）。リトラが開けばライトも一緒に動く
     */
    private static java.util.List<Vec3> lampCenters(ObjModel body, String role, java.util.Set<String> shown,
                                                    @org.jetbrains.annotations.Nullable double[][] deltas) {
        java.util.List<String> names = body.roleNames(role, shown);
        if (names.size() == 1) {
            return body.groupSideCenters(names.get(0), deltas);
        }
        java.util.List<Vec3> centers = new java.util.ArrayList<>();
        for (String name : names) {
            centers.addAll(body.groupSideCenters(name, deltas));
        }
        return centers;
    }

    /**
     * ヘッドライトの光の束。glTF の車体が {@code beam_head} の Empty を持っていれば、<b>位置と、霧の中の光線の向きを
     * その Empty から</b>決める（リトラのふたの子なら一緒に動く）。路面を照らす向きは変えない（車体の前方）。
     * 無ければ今までどおり、位置はレンズの形から、向きは車体の前方。
     */
    private static Beam headBeam(ObjModel body, java.util.Set<String> shown,
                                 @org.jetbrains.annotations.Nullable double[][] deltas, Matrix4f bodyMatrix,
                                 Vec3 forward, Vec3 bodyUp, double suspensionPitch) {
        List<double[]> arrows = body.beams(HEAD, deltas);
        if (arrows.isEmpty()) {
            return Beam.of(transform(bodyMatrix, lampCenters(body, HEAD, shown, deltas)), forward, bodyUp, suspensionPitch);
        }
        List<Vec3> points = new java.util.ArrayList<>(arrows.size());
        List<Vec3> directions = new java.util.ArrayList<>(arrows.size());
        for (double[] arrow : arrows) {
            points.add(new Vec3(arrow[0], arrow[1], arrow[2]));
            directions.add(direction(bodyMatrix, (float) arrow[3], (float) arrow[4], (float) arrow[5]));
        }
        return Beam.of(transform(bodyMatrix, points), directions, forward, bodyUp, suspensionPitch);
    }

    /**
     * ヘッドライトを光らせるか。スイッチが入っていて、リトラ（{@code lights_from}）ならそこまで開いていること。
     * 消すほうは待たない（スイッチを切った瞬間に消える）。
     */
    private static boolean headlightOn(CarEntity car, CarModel carModel, ObjModel body) {
        if (!car.isHeadlightOn()) {
            return false;
        }
        if (!body.isAnimated()) {
            return true;
        }
        float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        return com.jdmmc.kurumamod.client.model.CarAnimator.headlightsAllowed(car.carCore(), carModel, body,
                CarObjRenderer.animationSeconds(car, partialTick));
    }

    /**
     * レンズ 1 つ。
     *
     * <p><b>色を掛けるのは、テクスチャがレンズの色を持っていないときだけ。</b>UV が
     * 1 点に潰れているレンズはテクスチャの 1 画素を全面に写しているだけなので、赤いテール
     * ランプにするにはコード側で色を掛けるしかない。一方、Blender で展開してテクスチャに
     * 色を描いたなら、そこへさらに赤を掛けると<b>二重に掛かって暗い赤茶になる</b>。
     * 展開されているかで自動的に切り替える。</p>
     *
     * <p>どちらの場合も明暗（{@code tint} と明るさ最大）はそのまま効かせる。ここまで
     * 手放すと点いているのか消えているのか見て分からなくなる。</p>
     */
    private static void lens(ObjModel model, PoseStack.Pose pose, VertexConsumer consumer,
                             int packedLight, String name, float[] color, float power) {
        if (!model.hasGroup(name)) {
            return;
        }
        float[] hue = model.isUvMapped(name) ? TEXTURED_COLOR : color;
        // 点いている部分だけ明るさを最大にする。0xF000F0 は「空も松明も最大」
        int light = power > 0.0F ? LightCoordsUtil.FULL_BRIGHT : packedLight;
        float tint = OFF_DIM + (1.0F - OFF_DIM) * power;
        model.render(pose, consumer, light, OverlayTexture.NO_OVERLAY,
                hue[0] * tint, hue[1] * tint, hue[2] * tint, 1.0F, name);
    }

    /**
     * 光の効果（路面・光の筋・光芒）をまとめて描く。
     *
     * <p><b>車体もタイヤも描き終えた後に、姿勢を掛ける前の {@code pose} で呼ぶこと。</b>
     * どれも深度を書かないので、先に描くと後から描いた車体に上書きされ、
     * 車体の手前にあるはずの光芒が消える。</p>
     */
    public static void renderEffects(CarEntity car, CarModel carModel, float partialTick,
                                     PoseStack pose, SubmitNodeCollector collector) {
        ObjModel body = ObjModel.get(carModel.bodyModel());
        java.util.Set<String> shown = shownParts(car, body);
        boolean head = headlightOn(car, carModel, body) && !body.roleNames(HEAD, shown).isEmpty();
        double[][] deltas = CarObjRenderer.animationPose(car, carModel, partialTick);
        boolean tail = (car.isHeadlightOn() || car.isBrakeLightOn()) && !body.roleNames(TAIL, shown).isEmpty();
        boolean reverse = car.isReverseLightOn() && !body.roleNames(REVERSE, shown).isEmpty();
        if (!head && !tail && !reverse) {
            return;
        }
        // シェーダーパックを使っていて、設定で「使用中も光を描く」を切っているときは光の効果を描かない
        // （レンズの点灯は描く）。路面の照り返し・光の筋・光芒はどれも自前の合成で、パックによっては
        // 描画の流れごと差し替えられて正しく重ならない
        if (HeadlightVolume.suppressedByShaderPack()) {
            return;
        }
        // パックが影を描いている最中（光源の視点）は、光を描いても意味がなく、記録すると変な場所に出る
        if (DeferredGlows.skip()) {
            return;
        }

        // 車体と同じ変換を、姿勢を掛ける前の原点から組み直す。ここで出た位置は
        // 「車の補間位置を原点にした世界の向き」になる
        PoseStack rig = new PoseStack();
        CarObjRenderer.applyRotations(car, rig, partialTick);
        CarObjRenderer.applyBodyTransform(carModel, car.getSpec(), rig);
        Matrix4f bodyMatrix = rig.last().pose();

        Vec3 origin = car.getPosition(partialTick);
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        Vec3 eye = camera.position().subtract(origin);
        float darkness = darkness(car);

        Vec3 forward = direction(bodyMatrix, 0.0F, 0.0F, -1.0F);
        Vec3 bodyUp = direction(bodyMatrix, 0.0F, 1.0F, 0.0F);

        Beam beam = null;
        if (head) {
            beam = headBeam(body, shown, deltas, bodyMatrix, forward, bodyUp, suspensionPitch(car, partialTick));
        }

        // 掛け算の層は加算の層より先に、まとめて流す。種類の違うバッファを交互に取ると、
        // 共有のバッファがそのたびに流されてしまう
        // 画素ごとに解く光（HeadlightVolume）が使えるなら、路面と光の筋はそちらに任せる。
        // こちらは光芒だけ描く。使えないとき（シェーダーパックなど）はここで形を積んで代用する
        boolean screenSpace = HeadlightVolume.isActive();
        // シェーダーパック使用中は、加算の面をワールドの描画に乗せず記録して後から足す（DeferredGlows）。
        // そのまま出すとパックの gbuffer へ描かれ、灰色の板や黒い面になる
        boolean deferred = DeferredGlows.active();
        if (beam != null && !screenSpace && !MirrorRenderer.isRendering()) {
            float strength = darkness;
            if (strength > 0.03F && eye.lengthSqr() < GROUND_MAX_DISTANCE * GROUND_MAX_DISTANCE) {
                HeadlightGround.Field field = FIELDS.computeIfAbsent(car, key -> new HeadlightGround.Field());
                if (field.tick != car.tickCount) {
                    field.rebuild(blocks(car.level()), origin.x + beam.mid.x, origin.z + beam.mid.z, origin.y + beam.mid.y,
                            beam.axis.x, beam.axis.z);
                    field.tick = car.tickCount;
                }
                Lighting lit = renderGround(car.level(), field, beam, origin, strength);
                if (lit != null) {
                    // 頂点はここで求め終えてあるので、積むのは後（同じフレームのうち）でよい
                    Textured textured = lit.textured;
                    Vertices groundGlow = lit.glow;
                    if (deferred) {
                        // シェーダーパック使用中は、テクスチャで描き直す面は描けない（パックの gbuffer に乗る）。
                        // 加算の色味だけを後から足す
                        if (groundGlow.count > 0) {
                            groundGlow.emit(pose.last().pose(), DeferredGlows.GLOWS, GROUND_ADD);
                        }
                    } else {
                        if (textured.count > 0) {
                            collector.submitCustomGeometry(pose, EffectRenderTypes.LIT_SURFACE,
                                    (p, consumer) -> textured.emit(p, consumer));
                        }
                        if (groundGlow.count > 0) {
                            collector.submitCustomGeometry(pose, EffectRenderTypes.LIGHT_ADDITIVE,
                                    (p, consumer) -> groundGlow.emit(p.pose(), consumer, GROUND_ADD));
                        }
                    }
                }
                beam.field = field;
            }
        }

        // 光の筋と光芒は加算の層へ。形はここで求め、積むのは後
        Colored additive = new Colored();
        if (beam != null && !screenSpace) {
            float volume = VOLUME_DAYLIGHT + (1.0F - VOLUME_DAYLIGHT) * darkness;
            for (Beam one : beam.each()) {
                renderVolume(additive, one, one.lamps.get(0), eye, origin, volume);
            }
        }

        float glow = GLOW_DAYLIGHT + (1.0F - GLOW_DAYLIGHT) * darkness;
        if (head) {
            for (Beam one : beam.each()) {
                renderGlows(additive, camera, one.lamps.get(0), one.axis, eye, HEAD_GLOW_RADIUS,
                        beamColor(), glow, true);
            }
        }
        if (tail) {
            boolean braking = car.isBrakeLightOn();
            // ブレーキは昼間でもはっきり見えないと困る。テールだけのときは夜だけ
            float power = braking ? Math.max(0.55F, glow) : glow * 0.55F;
            for (Vec3 lamp : transform(bodyMatrix, lampCenters(body, TAIL, shown, deltas))) {
                renderGlows(additive, camera, lamp, forward.scale(-1.0), eye,
                        braking ? BRAKE_GLOW_RADIUS : TAIL_GLOW_RADIUS, TAIL_COLOR, power, false);
            }
        }
        if (reverse) {
            for (Vec3 lamp : transform(bodyMatrix, lampCenters(body, REVERSE, shown, deltas))) {
                renderGlows(additive, camera, lamp, forward.scale(-1.0), eye,
                        REVERSE_GLOW_RADIUS, REVERSE_COLOR, glow * 0.8F, false);
            }
        }
        if (additive.count > 0) {
            if (deferred) {
                additive.emit(pose.last().pose(), DeferredGlows.GLOWS);
            } else {
                collector.submitCustomGeometry(pose, EffectRenderTypes.LIGHT_ADDITIVE,
                        (p, consumer) -> additive.emit(p.pose(), consumer));
            }
        }
    }

    /**
     * {@link HeadlightVolume} へ渡すランプを {@code out[start..]} に詰める。詰めた数を返す。
     *
     * <p>1 灯を行列 1 つで渡す。列 0 = 位置（カメラ基準）と届く距離、列 1 = 光軸と強さ、
     * 列 2 = 右、列 3 = 上。</p>
     *
     * <p>届く距離（列 0 の w）は今は使っていない（大きな値を入れる）。以前は光軸に沿って
     * 1 本だけ光線を飛ばして決めていたが、光軸から外れた幹が影を落とさなかった。
     * 遮るのは {@link HeadlightShadows} の仕事。</p>
     */
    static int collectLamps(CarEntity car, float partialTick, Vec3 camera, Matrix4f[] out, int start) {
        CarModel carModel = CarModel.get(car.getCarId());
        ObjModel body = ObjModel.get(carModel.bodyModel());
        java.util.Set<String> shown = shownParts(car, body);
        if (!car.isHeadlightOn()) {
            return 0;
        }
        if (!headlightOn(car, carModel, body)) {
            // リトラがまだ開ききっていない。ナンバー灯だけ灯す
            return collectPlateLamp(car, partialTick, camera, out, start, darkness(car));
        }
        if (body.roleNames(HEAD, shown).isEmpty()) {
            // ヘッドライトの無い車でもナンバー灯は灯る
            return collectPlateLamp(car, partialTick, camera, out, start, darkness(car));
        }
        PoseStack rig = new PoseStack();
        CarObjRenderer.applyRotations(car, rig, partialTick);
        CarObjRenderer.applyBodyTransform(carModel, car.getSpec(), rig);
        Matrix4f bodyMatrix = rig.last().pose();
        Beam beam = headBeam(body, shown, CarObjRenderer.animationPose(car, carModel, partialTick), bodyMatrix,
                direction(bodyMatrix, 0.0F, 0.0F, -1.0F), direction(bodyMatrix, 0.0F, 1.0F, 0.0F), suspensionPitch(car, partialTick));
        Vec3 origin = car.getPosition(partialTick);
        float strength = darkness(car);
        int count = 0;
        // 路面を照らす光軸は全灯で同じ（車体の前方）。beam_head の Empty の向きは、霧の中の光線を下へ傾ける角度
        // （列 2 の w）としてだけ渡す
        for (Beam one : beam.each()) {
            Vec3 lamp = one.lamps.get(0);
            if (start + count >= out.length) {
                break;
            }
            Vec3 from = origin.add(lamp);
            // 壁で光を止めるのは影（HeadlightShadows）の仕事。ここでは切らない
            double reach = 1000.0;
            Vec3 at = from.subtract(camera);
            Matrix4f m = new Matrix4f();
            m.setColumn(0, new Vector4f((float) at.x, (float) at.y, (float) at.z, (float) reach));
            m.setColumn(1, new Vector4f((float) beam.axis.x, (float) beam.axis.y, (float) beam.axis.z, strength));
            m.setColumn(2, new Vector4f((float) beam.right.x, (float) beam.right.y, (float) beam.right.z, (float) one.tilt));
            m.setColumn(3, new Vector4f((float) beam.up.x, (float) beam.up.y, (float) beam.up.z, 0.0F));
            out[start + count] = m;
            count++;
        }
        return count + collectPlateLamp(car, partialTick, camera, out, start + count, strength);
    }

    /**
     * 光を遮る車体の箱を {@link com.jdmmc.kurumamod.client.light.LightOccluders} へ足す。車体のメッシュを囲む箱に、
     * 描画と同じ行列（姿勢・位置合わせ・拡大）を掛けたもの。
     *
     * @return 足した箱の番号。足せなければ -1
     */
    static int addOccluder(CarEntity car, float partialTick, Vec3 camera) {
        CarModel carModel = CarModel.get(car.getCarId());
        ObjModel body = ObjModel.get(carModel.bodyModel());
        PoseStack rig = new PoseStack();
        CarObjRenderer.applyRotations(car, rig, partialTick);
        CarObjRenderer.applyBodyTransform(carModel, car.getSpec(), rig);
        Vec3 origin = car.getPosition(partialTick).subtract(camera);
        return com.jdmmc.kurumamod.client.light.LightOccluders.add(rig.last().pose().get(new float[16]), body.bounds(),
                origin.x, origin.y, origin.z, false);
    }

    /** ナンバー灯がプレートの中央を照らす強さ（暗さ 1 のとき）。プレートの中央の露出が 6 割ほどになる値。 */
    private static final float PLATE_LAMP_STRENGTH = 3.5e-6F;
    /** ナンバー灯の届く距離 [m]。プレートとその下のバンパーの縁だけ。 */
    private static final float PLATE_LAMP_REACH = 0.45F;

    /**
     * ナンバー灯 1 灯を {@code out[start]} に詰める。詰めたら 1、無ければ 0。
     *
     * <p>行列の形はヘッドライトと同じだが、<b>列 3 の w を 1 にする</b>のが印。シェーダーはこれを見て、
     * カットオフの無い柔らかい円錐で、路面（プレートの面）だけを照らす（霧の光線・煙には出さない）。
     * 届く距離（列 0 の w）は {@link #PLATE_LAMP_REACH}。</p>
     */
    private static int collectPlateLamp(CarEntity car, float partialTick, Vec3 camera, Matrix4f[] out, int start,
                                        float strength) {
        if (start >= out.length || strength <= 0.0F) {
            return 0;
        }
        org.joml.Vector3f[] lamp = PlateRenderer.rearLamp(car, partialTick);
        if (lamp == null) {
            return 0;
        }
        Vec3 at = car.getPosition(partialTick).add(lamp[0].x(), lamp[0].y(), lamp[0].z()).subtract(camera);
        Matrix4f m = new Matrix4f();
        m.setColumn(0, new Vector4f((float) at.x, (float) at.y, (float) at.z, PLATE_LAMP_REACH));
        m.setColumn(1, new Vector4f(lamp[1].x(), lamp[1].y(), lamp[1].z(), strength * PLATE_LAMP_STRENGTH));
        m.setColumn(2, new Vector4f(lamp[2].x(), lamp[2].y(), lamp[2].z(), 0.0F));
        m.setColumn(3, new Vector4f(lamp[3].x(), lamp[3].y(), lamp[3].z(), 1.0F));
        out[start] = m;
        return 1;
    }

    /**
     * サスの沈み込みで生じた前後の傾き [rad]。正で鼻上げ（前のサスが長い）。
     *
     * <p>車体の姿勢（ピッチ）をそのまま使ってはいけない。あちらは坂の傾きも含むので、
     * 打ち消すと坂道で光が路面に沿わなくなる。前後のサスの長さの差なら、路面に対する
     * 車体の傾きだけが取れる——実車のオートレベライザーが車高センサーで測っているのと同じ量。</p>
     */
    private static double suspensionPitch(CarEntity car, float partialTick) {
        return HeadlightAim.suspensionPitch(car.carCore(), partialTick);
    }

    /** 周りの暗さ 0..1。松明の下や昼間は 0 に近づく。 */
    private static float darkness(CarEntity car) {
        BlockPos pos = car.blockPosition();
        int block = car.level().getBrightness(LightLayer.BLOCK, pos);
        // 空の明るさは時刻で減る。
        //
        // <b>int の getSkyDarken() を使ってはいけない。クライアントでは更新されず、夜でも 0 のまま</b>
        // （サーバーの tick でしか計算されない）。そのせいで夜なのに「真昼」と判定し、光の強さが
        // ずっと 0 だった——路面が照らされない、光線がうっすらとしか出ない、の原因はすべてこれ。
        // クライアントの getSkyDarken(partialTick) は時刻と雨から毎回求めた空の明るさで、
        // 夜 0.2・真昼 1.0 を返す
        // 26.3 では空の明るさが環境の属性（0..15。夜 4・真昼 15）になり、クライアントでも毎ティック求め直される。
        // 1.21.1 の getSkyDarken(partialTick)（夜 0.2・真昼 1.0）に合わせて 0..1 へ直す
        float skyLight = car.level().environmentAttributes()
                .getDimensionValue(net.minecraft.world.attribute.EnvironmentAttributes.SKY_LIGHT_LEVEL) / 15.0F;
        float daylight = Mth.clamp((skyLight - 0.27F) / 0.73F, 0.0F, 1.0F);
        float sky = car.level().getBrightness(LightLayer.SKY, pos) * daylight;
        float ambient = Math.max(block, sky);
        return Mth.clamp(1.0F - ambient / 12.0F, 0.0F, 1.0F);
    }

    // ---- 配光 ----------------------------------------------------------------------

    /**
     * ヘッドライト 2 灯ぶんの位置と光軸。
     *
     * <p>光軸は<b>車体の前方を {@link HeadlightBeam#AIM_DOWN} だけ下げたもの</b>。レンズの平均法線から
     * 取ろうとしたことがあるが、箱で作ると法線が打ち消し合って向きが定まらない。</p>
     */
    private static final class Beam {
        final List<Vec3> lamps;
        final Vec3 mid;
        final Vec3 axis;
        final Vec3 right;
        final Vec3 up;
        /** 光の筋の裾を路面で消すのに使う。路面を調べていないときは null。 */
        HeadlightGround.Field field;
        /** 光軸と照度の計算（core）。 */
        private final HeadlightAim aim;
        /** {@link #each} で分けた 1 灯の、路面を照らす光軸から光線が下へ傾いている角度 [rad]。束そのものは 0。 */
        double tilt;

        private Beam(List<Vec3> lamps, HeadlightAim aim) {
            this(lamps, aim, vec3(aim.mid), vec3(aim.axis), vec3(aim.right), vec3(aim.up));
        }

        private Beam(List<Vec3> lamps, HeadlightAim aim, Vec3 mid, Vec3 axis, Vec3 right, Vec3 up) {
            this.lamps = lamps;
            this.aim = aim;
            this.mid = mid;
            this.axis = axis;
            this.right = right;
            this.up = up;
        }

        /**
         * 1 灯ずつに分けたもの。<b>向きはその灯の光線の向き</b>（{@code beam_head} の Empty があればその向き。無ければ
         * 路面を照らす光軸と同じ）。光の筋と光芒が使う。路面を照らす向きは元の束の {@link #axis}（全灯で同じ）。
         * 路面の形（{@link #field}）は元の束のものを引き継ぐ。
         */
        List<Beam> each() {
            List<Beam> singles = new java.util.ArrayList<>(lamps.size());
            for (int i = 0; i < lamps.size(); i++) {
                HeadlightAim.Ray ray = aim.rays.get(i);
                Beam one = new Beam(List.of(lamps.get(i)), aim, lamps.get(i), vec3(ray.axis()), vec3(ray.right()),
                        vec3(ray.up()));
                one.field = field;
                one.tilt = ray.tilt();
                singles.add(one);
            }
            return singles;
        }

        /**
         * @param suspensionPitch サスの沈み込みで生じた前後の傾き [rad]。正で鼻上げ。
         *                        {@link HeadlightBeam#LEVELING} の割合だけ打ち消す
         */
        static Beam of(List<Vec3> lamps, Vec3 forward, Vec3 bodyUp, double suspensionPitch) {
            return of(lamps, null, forward, bodyUp, suspensionPitch);
        }

        /** @param directions 1 灯ずつの向き（{@code lamps} と同じ並び）。null なら全灯が車体の前方 */
        static Beam of(List<Vec3> lamps, @org.jetbrains.annotations.Nullable List<Vec3> directions, Vec3 forward,
                       Vec3 bodyUp, double suspensionPitch) {
            List<Vec3d> points = new java.util.ArrayList<>(lamps.size());
            for (Vec3 lamp : lamps) {
                points.add(vec3d(lamp));
            }
            List<Vec3d> arrows = null;
            if (directions != null) {
                arrows = new java.util.ArrayList<>(directions.size());
                for (Vec3 direction : directions) {
                    arrows.add(vec3d(direction));
                }
            }
            return new Beam(lamps, HeadlightAim.of(points, arrows, vec3d(forward), vec3d(bodyUp), suspensionPitch));
        }

        /** 点 (x, y, z) の面（法線 n）が受ける照度。2 灯の合計（{@link HeadlightAim#illuminance}）。 */
        double illuminance(double x, double y, double z, double nx, double ny, double nz) {
            return aim.illuminance(x, y, z, nx, ny, nz);
        }

        private static Vec3 vec3(Vec3d v) {
            return new Vec3(v.x(), v.y(), v.z());
        }

        private static Vec3d vec3d(Vec3 v) {
            return new Vec3d(v.x, v.y, v.z);
        }
    }


    // ---- 路面 ----------------------------------------------------------------------

    /**
     * そのブロックの上面の高さ。当たり判定も液体も無ければ NaN。
     *
     * <p>液体も面として扱う（水面が照らされ、その下の水底は照らされない）。
     * 草や花は当たり判定が無いので素通りして、下の地面が照らされる。</p>
     *
     * <p><b>当たり判定だけで見てはいけない。</b>雪の層 1 枚や、道路 MOD のアスファルトの薄い層は
     * 当たり判定が空なので素通りしてしまい、<b>その下のブロックの上面</b>を照らすことになる。
     * そこは層に覆われて見えないので、路面がまったく明るくならなかった。見た目の形が
     * <b>1 ブロックの床いっぱいに広がっているもの</b>は面として数える（草花は広がっていないので素通り）。</p>
     */
    private static double surfaceTop(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return Double.NaN;
        }
        double top = Double.NaN;
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (!shape.isEmpty()) {
            top = pos.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        VoxelShape outline = state.getShape(level, pos);
        if (!outline.isEmpty()) {
            AABB box = outline.bounds();
            if (box.minX < 0.01 && box.maxX > 0.99 && box.minZ < 0.01 && box.maxZ > 0.99) {
                double visible = pos.getY() + box.maxY;
                top = Double.isNaN(top) ? visible : Math.max(top, visible);
            }
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            double surface = pos.getY() + fluid.getHeight(level, pos);
            top = Double.isNaN(top) ? surface : Math.max(top, surface);
        }
        return top;
    }

    /** 路面を読む口（{@link HeadlightGround.Blocks}）。 */
    private static HeadlightGround.Blocks blocks(Level level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return new HeadlightGround.Blocks() {
            @Override
            public double surfaceTop(int x, int y, int z) {
                return CarLights.surfaceTop(level, pos.set(x, y, z));
            }

            @Override
            public double[] wallBox(int x, int y, int z) {
                pos.set(x, y, z);
                VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
                AABB box = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
                return new double[]{box.minX, box.maxX, box.minZ, box.maxZ};
            }
        };
    }

    /**
     * 路面の照り返しを組み立てる（どこを照らすかは {@link HeadlightGround#light}）。ブロックごとに<b>上面と、光源を
     * 向いている側面</b>を、<b>そのブロックのモデルの面</b>として明るさ最大で描き直し、頂点ごとに配光から求めた濃さで重ねる。
     */
    private static Lighting renderGround(Level level, HeadlightGround.Field field, Beam beam, Vec3 origin,
                                         float strength) {
        double fx = beam.axis.x;
        double fz = beam.axis.z;
        double length = Math.hypot(fx, fz);
        if (length < 1.0E-4) {
            return null;
        }
        double mx = origin.x + beam.mid.x;
        double mz = origin.z + beam.mid.z;
        double lampY = origin.y + beam.mid.y;
        Lighting lighting = new Lighting(level, beam, origin, strength, mx, mz, fx / length, fz / length,
                -fz / length, fx / length);
        boolean any = HeadlightGround.light(field, new HeadlightGround.Faces() {
            @Override
            public boolean surface(int x, int y, int z, HeadlightGround.Side side) {
                return lighting.surface(x, y, z, switch (side) {
                    case UP -> Direction.UP;
                    case WEST -> Direction.WEST;
                    case EAST -> Direction.EAST;
                    case NORTH -> Direction.NORTH;
                    case SOUTH -> Direction.SOUTH;
                });
            }

            @Override
            public void quad(float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             double nx, double ny, double nz) {
                lighting.quad(lighting.glow, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, nx, ny, nz);
            }
        }, mx, mz, lampY, fx, fz);
        return any ? lighting : null;
    }

    /** 路面の頂点の明るさを求めて積む係。範囲の端で消していくのもここ。 */
    private static final class Lighting {
        /** 照らされた面を、そのブロックのテクスチャで描き直したもの。 */
        final Textured textured = new Textured();
        /** 光の色味として足すもの。 */
        final Vertices glow = new Vertices();
        final Level level;
        final BlockStateModelSet blocks = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        final BlockColors colors = Minecraft.getInstance().getBlockColors();
        final RandomSource random = RandomSource.create();
        final List<BlockStateModelPart> parts = new java.util.ArrayList<>();
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        final Beam beam;
        final Vec3 origin;
        final float strength;
        final double mx;
        final double mz;
        final double fx;
        final double fz;
        final double rx;
        final double rz;

        Lighting(Level level, Beam beam, Vec3 origin, float strength, double mx, double mz,
                 double fx, double fz, double rx, double rz) {
            this.level = level;
            this.beam = beam;
            this.origin = origin;
            this.strength = strength;
            this.mx = mx;
            this.mz = mz;
            this.fx = fx;
            this.fz = fz;
            this.rx = rx;
            this.rz = rz;
        }

        void quad(Vertices out, float x0, float y0, float z0, float x1, float y1, float z1,
                  float x2, float y2, float z2, float x3, float y3, float z3,
                  double nx, double ny, double nz) {
            float b0 = brightness(x0, y0, z0, nx, ny, nz);
            float b1 = brightness(x1, y1, z1, nx, ny, nz);
            float b2 = brightness(x2, y2, z2, nx, ny, nz);
            float b3 = brightness(x3, y3, z3, nx, ny, nz);
            if (b0 + b1 + b2 + b3 < 0.01F) {
                return;
            }
            float k = UNTEXTURED_BOOST;
            out.add(x0 - origin.x, y0 - origin.y, z0 - origin.z, b0 * k);
            out.add(x1 - origin.x, y1 - origin.y, z1 - origin.z, b1 * k);
            out.add(x2 - origin.x, y2 - origin.y, z2 - origin.z, b2 * k);
            out.add(x3 - origin.x, y3 - origin.y, z3 - origin.z, b3 * k);
        }

        /**
         * ブロック (x, y, z) の、{@code side} を向いたモデルの面を照らして積む。
         *
         * <p>面の一覧は描画と同じ乱数の種で引く（草のように向きがばらつくテクスチャで、
         * 照らした面だけ模様がずれないように）。色の付く面（草の上面・葉）は
         * {@link BlockColors} で染める。付けないと草が灰色に光る。</p>
         *
         * @return モデルにその向きの面があったか（照らされたかどうかではない）
         */
        boolean surface(int x, int y, int z, Direction side) {
            if (side == null) {
                return false;
            }
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.getRenderShape() != RenderShape.MODEL) {
                return false;
            }
            BlockStateModel model = blocks.get(state);
            // 面の一覧は描画と同じ乱数の種で引く。<b>素の Minecraft の口（collectParts / getQuads）だけを使う</b>
            // （NeoForge のモデルデータは見ない。つながるテクスチャの MOD では模様がずれることがある）
            boolean found = false;
            parts.clear();
            random.setSeed(state.getSeed(pos));
            model.collectParts(random, parts);
            for (BlockStateModelPart part : parts) {
                for (BakedQuad quad : part.getQuads(side)) {
                    found |= emitQuad(state, quad, x, y, z);
                }
                for (BakedQuad quad : part.getQuads(null)) {
                    if (quad.direction() == side) {
                        found |= emitQuad(state, quad, x, y, z);
                    }
                }
            }
            return found;
        }

        private boolean emitQuad(BlockState state, BakedQuad quad, int x, int y, int z) {
            Direction face = quad.direction();
            double nx = face.getStepX();
            double ny = face.getStepY();
            double nz = face.getStepZ();
            float[] px = new float[4];
            float[] py = new float[4];
            float[] pz = new float[4];
            float[] b = new float[4];
            float sum = 0.0F;
            for (int v = 0; v < 4; v++) {
                Vector3fc position = quad.position(v);
                px[v] = (float) (x + position.x() + nx * HeadlightGround.SURFACE_LIFT);
                py[v] = (float) (y + position.y() + ny * HeadlightGround.SURFACE_LIFT);
                pz[v] = (float) (z + position.z() + nz * HeadlightGround.SURFACE_LIFT);
                b[v] = brightness(px[v], py[v], pz[v], nx, ny, nz);
                sum += b[v];
            }
            if (sum < 0.01F) {
                return true;
            }
            float r = 1.0F;
            float g = 1.0F;
            float bl = 1.0F;
            BlockTintSource tint = quad.materialInfo().isTinted()
                    ? colors.getTintSource(state, quad.materialInfo().tintIndex()) : null;
            if (tint != null) {
                int color = level instanceof BlockAndTintGetter tinted
                        ? tint.colorInWorld(state, tinted, pos) : tint.color(state);
                r = (color >> 16 & 0xFF) / 255.0F;
                g = (color >> 8 & 0xFF) / 255.0F;
                bl = (color & 0xFF) / 255.0F;
            }
            // 光の色も掛ける。昼の白い光で描くと、照らされたところだけ真昼に見える
            r *= beamColor()[0];
            g *= beamColor()[1];
            bl *= beamColor()[2];
            for (int v = 0; v < 4; v++) {
                long uv = quad.packedUV(v);
                float rx = px[v] - (float) origin.x;
                float ry = py[v] - (float) origin.y;
                float rz = pz[v] - (float) origin.z;
                textured.add(rx, ry, rz, r, g, bl, b[v] * LIT_MAX,
                        UVPair.unpackU(uv), UVPair.unpackV(uv),
                        (float) nx, (float) ny, (float) nz);
                glow.add(rx, ry, rz, b[v]);
            }
            return true;
        }

        private float brightness(double x, double y, double z, double nx, double ny, double nz) {
            double dx = x - mx;
            double dz = z - mz;
            double f = dx * fx + dz * fz;
            double l = Math.abs(dx * rx + dz * rz);
            // 調べた範囲の奥と横の端でなめらかに消す。切れ目がそのまま見えないように
            double fade = (1.0 - HeadlightBeam.smoothstep(HeadlightGround.GROUND_FADE_START, HeadlightGround.GROUND_RANGE, f))
                    * (1.0 - HeadlightBeam.smoothstep(HeadlightGround.halfWidth(Math.max(0.0, f)) - 2.5, HeadlightGround.halfWidth(Math.max(0.0, f)), l));
            if (fade <= 0.0) {
                return 0.0F;
            }
            double e = beam.illuminance(x - origin.x, y - origin.y, z - origin.z, nx, ny, nz);
            return (float) (strength * fade) * HeadlightBeam.exposure(e);
        }
    }

    // ---- 光の筋 --------------------------------------------------------------------

    /**
     * 光の筋。<b>空気中の塵が光って見える</b>層を、光軸を包む殻として描く。
     *
     * <ul>
     *   <li><b>上の縁はカットオフ</b>で水平に近く、下の縁は路面へ向かって落ちる。
     *       ロービームの光は円錐ではなく、路面へ向かう薄い板に近い</li>
     *   <li><b>殻を斜めから見るほど薄くする。</b>光る空気の層は、厚みを真横から透かしたときに
     *       いちばん濃く、縁（接線方向から見る）では 0 になる。一様な濃さの殻は
     *       プラスチックの円錐に見える</li>
     *   <li><b>路面の近くで消す。</b>地面に潜った部分は深度テストで切られるので、
     *       そのままでは地面との交わりが硬い線になる</li>
     * </ul>
     */
    private static void renderVolume(Colored out, Beam beam, Vec3 lamp,
                                     Vec3 eye, Vec3 origin, float strength) {
        double centerY = (HeadlightBeam.CUTOFF + VOLUME_BOTTOM) / 2.0;
        double halfY = (HeadlightBeam.CUTOFF - VOLUME_BOTTOM) / 2.0;
        double[] ringZ = new double[VOLUME_RINGS];
        double[] ringGround = new double[VOLUME_RINGS];
        for (int r = 0; r < VOLUME_RINGS; r++) {
            // 根元を細かく刻む（形の変化が大きいのは手前）
            double z = VOLUME_LENGTH * Math.pow(r / (double) (VOLUME_RINGS - 1), 1.6) + 0.05;
            ringZ[r] = z;
            Vec3 center = lamp.add(beam.axis.scale(z));
            double ground = beam.field != null
                    ? beam.field.floorAt(origin.x + center.x, origin.z + center.z) - origin.y
                    : Double.NaN;
            ringGround[r] = ground;
        }

        float[][] ring0 = null;
        for (int r = 0; r < VOLUME_RINGS; r++) {
            float[][] ring = new float[VOLUME_SEGMENTS + 1][];
            double z = ringZ[r];
            double t = z / VOLUME_LENGTH;
            // 根元から立ち上がり、奥へ行くほど薄れる
            double along = Math.min(1.0, z / 0.8) * (1.0 - t) * (1.0 - t);
            double semiX = VOLUME_START_RADIUS + z * VOLUME_SPREAD_X;
            double semiY = VOLUME_START_RADIUS * 0.55 + z * halfY;
            for (int s = 0; s <= VOLUME_SEGMENTS; s++) {
                double phi = 2.0 * Math.PI * s / VOLUME_SEGMENTS;
                double cos = Math.cos(phi);
                double sin = Math.sin(phi);
                double lx = semiX * cos;
                double ly = z * centerY + semiY * sin;
                Vec3 pos = lamp.add(beam.axis.scale(z)).add(beam.right.scale(lx)).add(beam.up.scale(ly));
                // 楕円の法線
                Vec3 normal = beam.right.scale(cos / semiX).add(beam.up.scale(sin / semiY)).normalize();
                Vec3 view = eye.subtract(pos).normalize();
                double facing = Math.abs(normal.dot(view));
                double ground = ringGround[r];
                double groundFade = Double.isNaN(ground) ? 1.0 : HeadlightBeam.smoothstep(0.0, 0.45, pos.y - ground);
                float alpha = (float) (VOLUME_ALPHA * strength * along * Math.pow(facing, 1.5) * groundFade);
                ring[s] = new float[]{(float) pos.x, (float) pos.y, (float) pos.z, alpha};
            }
            if (ring0 != null) {
                for (int s = 0; s < VOLUME_SEGMENTS; s++) {
                    colored(out, ring0[s], beamColor());
                    colored(out, ring0[s + 1], beamColor());
                    colored(out, ring[s + 1], beamColor());
                    colored(out, ring[s], beamColor());
                }
            }
            ring0 = ring;
        }
    }

    private static void colored(Colored out, float[] v, float[] color) {
        out.add(v[0], v[1], v[2], color[0], color[1], color[2], v[3]);
    }

    // ---- 光芒 ----------------------------------------------------------------------

    /**
     * レンズの前に浮かぶ光の滲み。
     *
     * <p>カメラの方を向いた円盤で、<b>ランプの正面から見たときだけ</b>強く出る
     * （横や後ろから見たヘッドライトは眩しくない）。深度テストはするので、壁や他の車の
     * 陰に入れば隠れる。レンズに埋もれないよう、カメラ側へ少し浮かせる。</p>
     */
    private static void renderGlows(Colored consumer, Camera camera, Vec3 lamp,
                                    Vec3 facing, Vec3 eye, double radius, float[] color, float strength,
                                    boolean streak) {
        Vec3 toEye = eye.subtract(lamp);
        double distance = toEye.length();
        if (distance < 0.5) {
            return;
        }
        toEye = toEye.scale(1.0 / distance);
        double visibility = HeadlightBeam.smoothstep(-0.05, 0.55, facing.dot(toEye));
        float alpha = (float) (strength * visibility);
        if (alpha < 0.005F) {
            return;
        }
        Vector3fc left = camera.leftVector();
        Vector3fc upVector = camera.upVector();
        Vec3 right = new Vec3(-left.x(), -left.y(), -left.z());
        Vec3 up = new Vec3(upVector.x(), upVector.y(), upVector.z());
        Vec3 center = lamp.add(toEye.scale(Math.min(0.35, distance * 0.5)));

        for (int r = 0; r < GLOW_RING_RADIUS.length - 1; r++) {
            double r0 = GLOW_RING_RADIUS[r] * radius;
            double r1 = GLOW_RING_RADIUS[r + 1] * radius;
            float a0 = GLOW_RING_ALPHA[r] * alpha;
            float a1 = GLOW_RING_ALPHA[r + 1] * alpha;
            for (int s = 0; s < GLOW_SEGMENTS; s++) {
                double p0 = 2.0 * Math.PI * s / GLOW_SEGMENTS;
                double p1 = 2.0 * Math.PI * (s + 1) / GLOW_SEGMENTS;
                glowVertex(consumer, center, right, up, Math.cos(p0) * r0, Math.sin(p0) * r0, color, a0);
                glowVertex(consumer, center, right, up, Math.cos(p1) * r0, Math.sin(p1) * r0, color, a0);
                glowVertex(consumer, center, right, up, Math.cos(p1) * r1, Math.sin(p1) * r1, color, a1);
                glowVertex(consumer, center, right, up, Math.cos(p0) * r1, Math.sin(p0) * r1, color, a1);
            }
        }

        if (streak) {
            // 横に流れる細い光。夜に正面から見たときにだけ効く
            float a = alpha * 0.35F;
            for (int side = -1; side <= 1; side += 2) {
                double end = side * STREAK_LENGTH * radius / HEAD_GLOW_RADIUS;
                for (int half = -1; half <= 1; half += 2) {
                    double edge = half * STREAK_HEIGHT;
                    glowVertex(consumer, center, right, up, 0.0, 0.0, color, a);
                    glowVertex(consumer, center, right, up, end, 0.0, color, 0.0F);
                    glowVertex(consumer, center, right, up, end, edge, color, 0.0F);
                    glowVertex(consumer, center, right, up, 0.0, edge, color, 0.0F);
                }
            }
        }
    }

    private static void glowVertex(Colored out, Vec3 center, Vec3 right, Vec3 up,
                                   double x, double y, float[] color, float alpha) {
        out.add((float) (center.x + right.x * x + up.x * y),
                (float) (center.y + right.y * x + up.y * y),
                (float) (center.z + right.z * x + up.z * y),
                color[0], color[1], color[2], alpha);
    }

    // ---- 小道具 --------------------------------------------------------------------

    /** 路面の頂点（位置と明るさ）。掛け算と加算の 2 層へ同じものを流すので、いったん溜める。 */
    private static final class Vertices {
        float[] data = new float[4096];
        int count;

        void add(double x, double y, double z, float brightness) {
            if ((count + 1) * 4 > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int o = count * 4;
            data[o] = (float) x;
            data[o + 1] = (float) y;
            data[o + 2] = (float) z;
            data[o + 3] = brightness;
            count++;
        }

        /** 加算の層へ流す。明るさを α に入れる（加算は色 × α を足す）。 */
        void emit(Matrix4f matrix, VertexConsumer consumer, float gain) {
            for (int v = 0; v < count; v++) {
                int o = v * 4;
                consumer.addVertex(matrix, data[o], data[o + 1], data[o + 2])
                        .setColor(beamColor()[0], beamColor()[1], beamColor()[2], Math.min(1.0F, data[o + 3] * gain));
            }
        }
    }

    /**
     * 加算の層へ流す頂点（位置と色）。<b>形はエンティティを出すときに求め、積むのは描く直前</b>
     * （{@code submitCustomGeometry} の中）なので、いったんここへ溜める。QUADS 前提で 4 頂点ずつ。
     */
    private static final class Colored {
        private static final int STRIDE = 7;
        float[] data = new float[STRIDE * 1024];
        int count;

        void add(float x, float y, float z, float r, float g, float b, float a) {
            if ((count + 1) * STRIDE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int o = count * STRIDE;
            data[o] = x;
            data[o + 1] = y;
            data[o + 2] = z;
            data[o + 3] = r;
            data[o + 4] = g;
            data[o + 5] = b;
            data[o + 6] = a;
            count++;
        }

        void emit(Matrix4f matrix, VertexConsumer consumer) {
            for (int v = 0; v < count; v++) {
                int o = v * STRIDE;
                consumer.addVertex(matrix, data[o], data[o + 1], data[o + 2])
                        .setColor(data[o + 3], data[o + 4], data[o + 5], data[o + 6]);
            }
        }
    }

    /** 照らされた面の頂点（位置・色・濃さ・UV・法線）。 */
    private static final class Textured {
        private static final int STRIDE = 12;
        float[] data = new float[STRIDE * 1024];
        int count;

        void add(float x, float y, float z, float r, float g, float b, float a,
                 float u, float v, float nx, float ny, float nz) {
            if ((count + 1) * STRIDE > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            int o = count * STRIDE;
            data[o] = x;
            data[o + 1] = y;
            data[o + 2] = z;
            data[o + 3] = r;
            data[o + 4] = g;
            data[o + 5] = b;
            data[o + 6] = a;
            data[o + 7] = u;
            data[o + 8] = v;
            data[o + 9] = nx;
            data[o + 10] = ny;
            data[o + 11] = nz;
            count++;
        }

        /** 明るさ最大（{@code FULL_BRIGHT}）で流す。暗さは α が受け持つ。 */
        void emit(PoseStack.Pose pose, VertexConsumer consumer) {
            Matrix4f matrix = pose.pose();
            Matrix3f normal = pose.normal();
            Vector3f n = new Vector3f();
            for (int v = 0; v < count; v++) {
                int o = v * STRIDE;
                normal.transform(n.set(data[o + 9], data[o + 10], data[o + 11]));
                consumer.addVertex(matrix, data[o], data[o + 1], data[o + 2])
                        .setColor(data[o + 3], data[o + 4], data[o + 5], data[o + 6])
                        .setUv(data[o + 7], data[o + 8])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightCoordsUtil.FULL_BRIGHT)
                        .setNormal(n.x, n.y, n.z);
            }
        }
    }

    private static List<Vec3> transform(Matrix4f matrix, List<Vec3> points) {
        return points.stream().map(p -> {
            Vector3f v = matrix.transformPosition(new Vector3f((float) p.x, (float) p.y, (float) p.z));
            return new Vec3(v.x(), v.y(), v.z());
        }).toList();
    }

    private static Vec3 direction(Matrix4f matrix, float x, float y, float z) {
        Vector3f v = matrix.transformDirection(new Vector3f(x, y, z)).normalize();
        return new Vec3(v.x(), v.y(), v.z());
    }

}
