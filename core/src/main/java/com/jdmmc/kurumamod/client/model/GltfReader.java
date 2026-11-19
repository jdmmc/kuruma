package com.jdmmc.kurumamod.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * glTF 2.0（{@code .gltf} と {@code .glb}）を {@link GltfScene} へ読む。Minecraft に依存しない。
 *
 * <p>外部のファイル（{@code .gltf} の隣の {@code .bin}）は呼ぶ側が {@link Resolver} で渡す。
 * リソースパックから開くのは版ではなく {@code ObjMesh}（{@code Assets}）の仕事なので、ここはバイト列しか見ない。</p>
 *
 * <p>読まないもの: スキン・モーフ・疎な accessor（{@code sparse}）・三角形以外のプリミティブ。
 * 出てきたらログに出して、その部分だけ飛ばす（モデルごと捨てない）。</p>
 */
public final class GltfReader {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(GltfReader.class);

    /** {@code .glb} の先頭（"glTF"）。 */
    private static final int GLB_MAGIC = 0x46546C67;
    private static final int CHUNK_JSON = 0x4E4F534A;
    private static final int CHUNK_BIN = 0x004E4942;

    private static final int FLOAT = 5126;
    private static final int UNSIGNED_INT = 5125;
    private static final int UNSIGNED_SHORT = 5123;
    private static final int SHORT = 5122;
    private static final int UNSIGNED_BYTE = 5121;
    private static final int BYTE = 5120;

    private static final int MODE_TRIANGLES = 4;

    /** 読めなくても形は描ける拡張。{@code extensionsRequired} にこれ以外があれば読まない。 */
    private static final Set<String> TOLERATED = Set.of("KHR_materials_emissive_strength", "KHR_texture_transform",
            "KHR_materials_specular", "KHR_materials_ior", "KHR_materials_transmission");

    /** 外部のファイルを開く口。{@code uri} は glTF に書かれたままの相対パス。 */
    public interface Resolver {
        byte[] open(String uri) throws IOException;
    }

    private final JsonObject root;
    private final List<ByteBuffer> buffers = new ArrayList<>();
    private final String source;

    private GltfReader(JsonObject root, @Nullable byte[] glbBinary, Resolver resolver, String source)
            throws IOException {
        this.root = root;
        this.source = source;
        for (JsonElement element : array(root, "buffers")) {
            JsonObject buffer = element.getAsJsonObject();
            byte[] bytes;
            if (!buffer.has("uri")) {
                // .glb の BIN の塊を指す（uri を持たない最初のバッファ）
                if (glbBinary == null) {
                    throw new IOException("uri の無いバッファがありますが、.glb ではありません");
                }
                bytes = glbBinary;
            } else {
                String uri = buffer.get("uri").getAsString();
                bytes = uri.startsWith("data:") ? decodeDataUri(uri) : resolver.open(decodeUri(uri));
            }
            buffers.add(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN));
        }
    }

    /**
     * 読む。{@code .glb} か {@code .gltf} かは先頭のバイトで見分ける（拡張子は見ない）。
     *
     * @param source ログに出す名前
     */
    public static GltfScene read(byte[] bytes, Resolver resolver, String source) throws IOException {
        ByteBuffer head = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length >= 12 && head.getInt(0) == GLB_MAGIC) {
            return readGlb(head, resolver, source);
        }
        JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        return new GltfReader(root, null, resolver, source).scene();
    }

    private static GltfScene readGlb(ByteBuffer data, Resolver resolver, String source) throws IOException {
        int version = data.getInt(4);
        if (version != 2) {
            throw new IOException(".glb の版が 2 ではありません: " + version);
        }
        int length = Math.min(data.getInt(8), data.capacity());
        JsonObject json = null;
        byte[] binary = null;
        int offset = 12;
        while (offset + 8 <= length) {
            int chunkLength = data.getInt(offset);
            int chunkType = data.getInt(offset + 4);
            int start = offset + 8;
            if (start + chunkLength > length) {
                throw new IOException(".glb の塊がファイルの外へはみ出しています");
            }
            byte[] chunk = new byte[chunkLength];
            data.get(start, chunk);
            if (chunkType == CHUNK_JSON && json == null) {
                json = JsonParser.parseString(new String(chunk, StandardCharsets.UTF_8)).getAsJsonObject();
            } else if (chunkType == CHUNK_BIN && binary == null) {
                binary = chunk;
            }
            // 塊は 4 バイト境界に揃っている
            offset = start + ((chunkLength + 3) & ~3);
        }
        if (json == null) {
            throw new IOException(".glb に JSON の塊がありません");
        }
        return new GltfReader(json, binary, resolver, source).scene();
    }

    private GltfScene scene() throws IOException {
        for (JsonElement required : array(root, "extensionsRequired")) {
            String name = required.getAsString();
            if (!TOLERATED.contains(name)) {
                // 圧縮（Draco・meshopt）などは頂点そのものが読めない
                throw new IOException("対応していない拡張が必須になっています: " + name);
            }
        }

        List<GltfScene.Material> materials = new ArrayList<>();
        for (JsonElement element : array(root, "materials")) {
            materials.add(material(element.getAsJsonObject()));
        }

        List<GltfScene.Mesh> meshes = new ArrayList<>();
        JsonArray meshArray = array(root, "meshes");
        for (int i = 0; i < meshArray.size(); i++) {
            meshes.add(mesh(meshArray.get(i).getAsJsonObject(), i));
        }

        JsonArray nodeArray = array(root, "nodes");
        int[] parents = new int[nodeArray.size()];
        java.util.Arrays.fill(parents, -1);
        for (int i = 0; i < nodeArray.size(); i++) {
            for (int child : ints(nodeArray.get(i).getAsJsonObject(), "children")) {
                if (child >= 0 && child < parents.length) {
                    parents[child] = i;
                }
            }
        }
        List<GltfScene.Node> nodes = new ArrayList<>();
        for (int i = 0; i < nodeArray.size(); i++) {
            nodes.add(node(nodeArray.get(i).getAsJsonObject(), i, parents[i]));
        }

        int[] roots = roots(parents);

        List<GltfScene.Animation> animations = new ArrayList<>();
        JsonArray animationArray = array(root, "animations");
        for (int i = 0; i < animationArray.size(); i++) {
            GltfScene.Animation animation = animation(animationArray.get(i).getAsJsonObject(), i, nodes.size());
            if (animation != null) {
                animations.add(animation);
            }
        }
        return new GltfScene(List.copyOf(nodes), roots, List.copyOf(meshes), List.copyOf(materials),
                List.copyOf(animations));
    }

    /** 描く場面の根。{@code scene}（無ければ 0 番）の {@code nodes}。場面が無ければ親の無いノード全部。 */
    private int[] roots(int[] parents) {
        JsonArray scenes = array(root, "scenes");
        if (!scenes.isEmpty()) {
            int index = root.has("scene") ? root.get("scene").getAsInt() : 0;
            if (index >= 0 && index < scenes.size()) {
                return ints(scenes.get(index).getAsJsonObject(), "nodes");
            }
        }
        List<Integer> found = new ArrayList<>();
        for (int i = 0; i < parents.length; i++) {
            if (parents[i] < 0) {
                found.add(i);
            }
        }
        return found.stream().mapToInt(Integer::intValue).toArray();
    }

    private static GltfScene.Material material(JsonObject json) {
        String name = json.has("name") ? json.get("name").getAsString() : null;
        float[] color = {1.0F, 1.0F, 1.0F, 1.0F};
        if (json.has("pbrMetallicRoughness")) {
            JsonObject pbr = json.getAsJsonObject("pbrMetallicRoughness");
            if (pbr.has("baseColorFactor")) {
                JsonArray factor = pbr.getAsJsonArray("baseColorFactor");
                for (int i = 0; i < 4 && i < factor.size(); i++) {
                    color[i] = factor.get(i).getAsFloat();
                }
            }
        }
        boolean blend = json.has("alphaMode") && "BLEND".equals(json.get("alphaMode").getAsString());
        return new GltfScene.Material(name, color, blend);
    }

    private GltfScene.Mesh mesh(JsonObject json, int index) throws IOException {
        String name = json.has("name") ? json.get("name").getAsString() : "mesh" + index;
        List<GltfScene.Primitive> primitives = new ArrayList<>();
        for (JsonElement element : array(json, "primitives")) {
            JsonObject primitive = element.getAsJsonObject();
            int mode = primitive.has("mode") ? primitive.get("mode").getAsInt() : MODE_TRIANGLES;
            if (mode != MODE_TRIANGLES) {
                // 線や点（Blender の辺だけのオブジェクト）は描かない
                LOGGER.warn("glTF の三角形でないプリミティブを飛ばします（{} のメッシュ {}、mode {}）", source, name, mode);
                continue;
            }
            JsonObject attributes = primitive.getAsJsonObject("attributes");
            if (attributes == null || !attributes.has("POSITION")) {
                continue;
            }
            float[] positions = floats(attributes.get("POSITION").getAsInt());
            float[] normals = attributes.has("NORMAL") ? floats(attributes.get("NORMAL").getAsInt()) : null;
            float[] uvs = attributes.has("TEXCOORD_0") ? floats(attributes.get("TEXCOORD_0").getAsInt()) : null;
            int vertexCount = positions.length / 3;
            int[] indices;
            if (primitive.has("indices")) {
                indices = indices(primitive.get("indices").getAsInt());
            } else {
                indices = new int[vertexCount - vertexCount % 3];
                for (int i = 0; i < indices.length; i++) {
                    indices[i] = i;
                }
            }
            if (normals != null && normals.length / 3 != vertexCount) {
                normals = null;
            }
            if (uvs != null && uvs.length / 2 != vertexCount) {
                uvs = null;
            }
            int material = primitive.has("material") ? primitive.get("material").getAsInt() : -1;
            primitives.add(new GltfScene.Primitive(positions, normals, uvs, indices, material));
        }
        return new GltfScene.Mesh(name, List.copyOf(primitives));
    }

    private static GltfScene.Node node(JsonObject json, int index, int parent) {
        String name = json.has("name") ? json.get("name").getAsString() : "node" + index;
        double[] translation = doubles(json, "translation", new double[]{0, 0, 0});
        double[] rotation = doubles(json, "rotation", new double[]{0, 0, 0, 1});
        double[] scale = doubles(json, "scale", new double[]{1, 1, 1});
        double[] matrix = json.has("matrix") ? doubles(json, "matrix", null) : null;
        if (matrix != null && matrix.length != 16) {
            matrix = null;
        }
        int mesh = json.has("mesh") ? json.get("mesh").getAsInt() : -1;
        return new GltfScene.Node(name, parent, ints(json, "children"), translation, rotation, scale, matrix, mesh);
    }

    @Nullable
    private GltfScene.Animation animation(JsonObject json, int index, int nodeCount) throws IOException {
        String name = json.has("name") ? json.get("name").getAsString() : "animation" + index;
        JsonArray samplers = array(json, "samplers");
        List<GltfScene.Channel> channels = new ArrayList<>();
        for (JsonElement element : array(json, "channels")) {
            JsonObject channel = element.getAsJsonObject();
            JsonObject target = channel.getAsJsonObject("target");
            if (target == null || !target.has("node")) {
                continue;
            }
            int node = target.get("node").getAsInt();
            GltfScene.Path path = switch (target.has("path") ? target.get("path").getAsString() : "") {
                case "translation" -> GltfScene.Path.TRANSLATION;
                case "rotation" -> GltfScene.Path.ROTATION;
                case "scale" -> GltfScene.Path.SCALE;
                // weights（モーフ）は読まない
                default -> null;
            };
            int samplerIndex = channel.has("sampler") ? channel.get("sampler").getAsInt() : -1;
            if (path == null || node < 0 || node >= nodeCount || samplerIndex < 0 || samplerIndex >= samplers.size()) {
                continue;
            }
            JsonObject sampler = samplers.get(samplerIndex).getAsJsonObject();
            GltfScene.Interpolation interpolation = switch (sampler.has("interpolation")
                    ? sampler.get("interpolation").getAsString() : "LINEAR") {
                case "STEP" -> GltfScene.Interpolation.STEP;
                case "CUBICSPLINE" -> GltfScene.Interpolation.CUBICSPLINE;
                default -> GltfScene.Interpolation.LINEAR;
            };
            float[] times = floats(sampler.get("input").getAsInt());
            float[] values = floats(sampler.get("output").getAsInt());
            int perKey = path.components * (interpolation == GltfScene.Interpolation.CUBICSPLINE ? 3 : 1);
            if (times.length == 0 || values.length < times.length * perKey) {
                LOGGER.warn("glTF のアニメーション {} のキーの数が合わないので飛ばします（{}）", name, source);
                continue;
            }
            channels.add(new GltfScene.Channel(node, path, interpolation, times, values));
        }
        return channels.isEmpty() ? null : new GltfScene.Animation(name, List.copyOf(channels));
    }

    // ------------------------------------------------------------------
    // accessor
    // ------------------------------------------------------------------

    /** accessor を浮動小数で読む（整数は {@code normalized} なら 0〜1 / -1〜1 へ直す）。 */
    private float[] floats(int accessorIndex) throws IOException {
        Accessor accessor = accessor(accessorIndex);
        float[] out = new float[accessor.count * accessor.components];
        if (accessor.buffer == null) {
            return out;
        }
        for (int i = 0; i < accessor.count; i++) {
            int base = accessor.offset + i * accessor.stride;
            for (int c = 0; c < accessor.components; c++) {
                out[i * accessor.components + c] = accessor.readFloat(base, c);
            }
        }
        return out;
    }

    private int[] indices(int accessorIndex) throws IOException {
        Accessor accessor = accessor(accessorIndex);
        int[] out = new int[accessor.count];
        if (accessor.buffer == null) {
            return out;
        }
        for (int i = 0; i < accessor.count; i++) {
            out[i] = accessor.readInt(accessor.offset + i * accessor.stride);
        }
        return out;
    }

    private Accessor accessor(int index) throws IOException {
        JsonArray accessors = array(root, "accessors");
        if (index < 0 || index >= accessors.size()) {
            throw new IOException("accessor " + index + " がありません");
        }
        JsonObject json = accessors.get(index).getAsJsonObject();
        if (json.has("sparse")) {
            LOGGER.warn("glTF の疎な accessor は読みません（{} の accessor {}。元の値のまま使います）", source, index);
        }
        int componentType = json.get("componentType").getAsInt();
        int count = json.get("count").getAsInt();
        int components = switch (json.get("type").getAsString()) {
            case "SCALAR" -> 1;
            case "VEC2" -> 2;
            case "VEC3" -> 3;
            case "VEC4" -> 4;
            case "MAT2" -> 4;
            case "MAT3" -> 9;
            case "MAT4" -> 16;
            default -> throw new IOException("知らない accessor の型: " + json.get("type").getAsString());
        };
        boolean normalized = json.has("normalized") && json.get("normalized").getAsBoolean();
        int componentSize = switch (componentType) {
            case FLOAT, UNSIGNED_INT -> 4;
            case SHORT, UNSIGNED_SHORT -> 2;
            case BYTE, UNSIGNED_BYTE -> 1;
            default -> throw new IOException("知らない成分の型: " + componentType);
        };
        if (!json.has("bufferView")) {
            // バッファを指さない accessor は全部 0（疎な accessor の土台に使われる）
            return new Accessor(null, 0, 0, componentType, componentSize, components, count, normalized);
        }
        JsonObject view = array(root, "bufferViews").get(json.get("bufferView").getAsInt()).getAsJsonObject();
        ByteBuffer buffer = buffers.get(view.get("buffer").getAsInt());
        int offset = (view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0)
                + (json.has("byteOffset") ? json.get("byteOffset").getAsInt() : 0);
        int packed = componentSize * components;
        int stride = view.has("byteStride") ? view.get("byteStride").getAsInt() : packed;
        if (count > 0 && offset + (long) (count - 1) * stride + packed > buffer.capacity()) {
            throw new IOException("accessor " + index + " がバッファの外を指しています");
        }
        return new Accessor(buffer, offset, stride, componentType, componentSize, components, count, normalized);
    }

    private record Accessor(@Nullable ByteBuffer buffer, int offset, int stride, int componentType,
                            int componentSize, int components, int count, boolean normalized) {

        float readFloat(int base, int component) {
            int at = base + component * componentSize;
            return switch (componentType) {
                case FLOAT -> buffer.getFloat(at);
                case UNSIGNED_BYTE -> normalized ? (buffer.get(at) & 0xFF) / 255.0F : buffer.get(at) & 0xFF;
                case BYTE -> normalized ? Math.max(buffer.get(at) / 127.0F, -1.0F) : buffer.get(at);
                case UNSIGNED_SHORT -> normalized ? (buffer.getShort(at) & 0xFFFF) / 65535.0F
                        : buffer.getShort(at) & 0xFFFF;
                case SHORT -> normalized ? Math.max(buffer.getShort(at) / 32767.0F, -1.0F) : buffer.getShort(at);
                default -> (float) (buffer.getInt(at) & 0xFFFFFFFFL);
            };
        }

        int readInt(int at) {
            return switch (componentType) {
                case UNSIGNED_BYTE -> buffer.get(at) & 0xFF;
                case UNSIGNED_SHORT -> buffer.getShort(at) & 0xFFFF;
                default -> buffer.getInt(at);
            };
        }
    }

    // ------------------------------------------------------------------
    // 小物
    // ------------------------------------------------------------------

    private static JsonArray array(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonArray() ? json.getAsJsonArray(key) : new JsonArray();
    }

    private static int[] ints(JsonObject json, String key) {
        JsonArray array = array(json, key);
        int[] out = new int[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsInt();
        }
        return out;
    }

    private static double[] doubles(JsonObject json, String key, double[] fallback) {
        if (!json.has(key) || !json.get(key).isJsonArray()) {
            return fallback;
        }
        JsonArray array = json.getAsJsonArray(key);
        double[] out = new double[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsDouble();
        }
        return out;
    }

    private static byte[] decodeDataUri(String uri) throws IOException {
        int comma = uri.indexOf(',');
        if (comma < 0 || !uri.substring(0, comma).endsWith(";base64")) {
            throw new IOException("base64 でない data URI は読めません");
        }
        return Base64.getDecoder().decode(uri.substring(comma + 1));
    }

    /** URI の %20 などを戻す（Blender はファイル名の空白をこう書く）。 */
    private static String decodeUri(String uri) {
        return java.net.URLDecoder.decode(uri.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
