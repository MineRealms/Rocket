package cn.minerealms.ImmersiveAstra.telemetry.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Reader for the bundled unskinned, indexed GLB 2.0 sections. PNG palettes are embedded in the same GLB. */
final class TelemetryMesh {
    private static final java.util.Set<ResourceLocation> textures = new java.util.HashSet<>();
    static void release() {
        var manager = net.minecraft.client.Minecraft.getInstance().getTextureManager();
        textures.forEach(manager::release);
        textures.clear();
    }

    private record Part(ResourceLocation texture, int tint, boolean lit, float[] vertices, int[] corners) {}
    private final List<Part> parts = new ArrayList<>();

    static TelemetryMesh read(ResourceManager resources, String asset) throws IOException {
        String path = "spacecraft/" + asset + ".glb";
        ByteBuffer bytes;
        try (var in = resources.open(ResourceLocation.fromNamespaceAndPath("immersiveastra", path))) {
            bytes = ByteBuffer.wrap(in.readNBytes(4 * 1024 * 1024)).order(ByteOrder.LITTLE_ENDIAN);
        }
        if (bytes.getInt() != 0x46546c67 || bytes.getInt() != 2 || bytes.getInt() != bytes.capacity())
            throw new IOException("Not a supported GLB 2.0 section");
        int size = bytes.getInt();
        if (bytes.getInt() != 0x4e4f534a || size < 0 || size > bytes.remaining()) throw new IOException("Invalid GLB JSON");
        var json = JsonParser.parseString(new String(bytes.array(), bytes.position(), size, StandardCharsets.UTF_8)).getAsJsonObject();
        bytes.position(bytes.position() + size);
        if (bytes.getInt() != bytes.remaining() - 4 || bytes.getInt() != 0x004e4942) throw new IOException("Invalid GLB buffer");
        var bin = bytes.slice().order(ByteOrder.LITTLE_ENDIAN);
        var result = new TelemetryMesh();
        for (var nodeValue : json.getAsJsonArray("nodes")) {
            var node = nodeValue.getAsJsonObject();
            var mesh = json.getAsJsonArray("meshes").get(node.get("mesh").getAsInt()).getAsJsonObject();
            var rotation = new Quaternionf();
            var translation = new Vector3f();
            if (node.has("rotation")) {
                var r = node.getAsJsonArray("rotation");
                rotation.set(r.get(0).getAsFloat(), r.get(1).getAsFloat(), r.get(2).getAsFloat(), r.get(3).getAsFloat());
            }
            if (node.has("translation")) {
                var t = node.getAsJsonArray("translation");
                translation.set(t.get(0).getAsFloat(), t.get(1).getAsFloat(), t.get(2).getAsFloat());
            }
            for (var primitiveValue : mesh.getAsJsonArray("primitives")) {
                var primitive = primitiveValue.getAsJsonObject();
                var material = json.getAsJsonArray("materials").get(primitive.get("material").getAsInt()).getAsJsonObject();
                var pbr = material.getAsJsonObject("pbrMetallicRoughness");
                var texture = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
                int tint = 0xffffffff;
                if (pbr.has("baseColorTexture")) {
                    int index = pbr.getAsJsonObject("baseColorTexture").get("index").getAsInt();
                    int image = json.getAsJsonArray("textures").get(index).getAsJsonObject().get("source").getAsInt();
                    var embedded = json.getAsJsonArray("images").get(image).getAsJsonObject();
                    var view = json.getAsJsonArray("bufferViews").get(embedded.get("bufferView").getAsInt()).getAsJsonObject();
                    int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
                    int length = view.get("byteLength").getAsInt();
                    if (length < 0 || length > bin.capacity()) throw new IOException("Invalid texture size");
                    var data = new byte[length];
                    bin.slice(offset, length).get(data);
                    texture = ResourceLocation.fromNamespaceAndPath("immersiveastra", "dynamic/telemetry/"+asset+"/"+image);
                    if (textures.add(texture)) {
                        var pixels = com.mojang.blaze3d.platform.NativeImage.read(data);
                        net.minecraft.client.Minecraft.getInstance().getTextureManager().register(texture,
                                new net.minecraft.client.renderer.texture.DynamicTexture(pixels));
                    }
                } else if (pbr.has("baseColorFactor")) {
                    var color = pbr.getAsJsonArray("baseColorFactor");
                    tint = 0xff000000;
                    for (int i = 0; i < 3; i++)
                        tint |= (int) Math.round(255 * Math.pow(Math.clamp(color.get(i).getAsDouble(), 0, 1), 1 / 2.2)) << (16 - 8 * i);
                }
                var attributes = primitive.getAsJsonObject("attributes");
                var positions = view(json, bin, attributes.get("POSITION").getAsInt(), 5126, 12);
                var normals = view(json, bin, attributes.get("NORMAL").getAsInt(), 5126, 12);
                var uv = attributes.has("TEXCOORD_0") ? view(json, bin, attributes.get("TEXCOORD_0").getAsInt(), 5126, 8) : null;
                var indices = view(json, bin, primitive.get("indices").getAsInt(), 5123, 2);
                float[] vertices = new float[positions.remaining() / 12 * 8];
                var vector = new Vector3f();
                for (int i = 0; i < vertices.length; i += 8) {
                    vector.set(positions.getFloat(), positions.getFloat(), positions.getFloat()).rotate(rotation).add(translation);
                    vertices[i] = vector.x;
                    vertices[i + 1] = vector.y;
                    vertices[i + 2] = -vector.z;
                    vertices[i + 3] = uv == null ? .5f : uv.getFloat();
                    vertices[i + 4] = uv == null ? .5f : uv.getFloat();
                    vector.set(normals.getFloat(), normals.getFloat(), normals.getFloat()).rotate(rotation);
                    vertices[i + 5] = vector.x;
                    vertices[i + 6] = vector.y;
                    vertices[i + 7] = -vector.z;
                }
                if (indices.remaining() % 6 != 0) throw new IOException("Expected triangles");
                int[] corners = new int[indices.remaining() / 6 * 4];
                for (int i = 0; i < corners.length; i += 4) {
                    for (int k = 2; k >= 0; k--) {
                        int index = 8 * Short.toUnsignedInt(indices.getShort());
                        if (index >= vertices.length) throw new IOException("Invalid GLB index");
                        corners[i + k] = index;
                    }
                    corners[i + 3] = corners[i + 2];
                }
                if (material.has("alphaMode") && material.get("alphaMode").getAsString().equals("BLEND"))
                    tint = (tint & 0xffffff) | 0x50000000;
                result.parts.add(new Part(texture, tint, material.has("emissiveFactor"), vertices, corners));
            }
        }
        return result;
    }

    private static ByteBuffer view(JsonObject json, ByteBuffer bin, int index, int type, int stride) throws IOException {
        var accessor = json.getAsJsonArray("accessors").get(index).getAsJsonObject();
        var view = json.getAsJsonArray("bufferViews").get(accessor.get("bufferView").getAsInt()).getAsJsonObject();
        int offset = view.has("byteOffset") ? view.get("byteOffset").getAsInt() : 0;
        if (accessor.has("byteOffset")) offset += accessor.get("byteOffset").getAsInt();
        int length = Math.multiplyExact(accessor.get("count").getAsInt(), stride);
        if (accessor.get("componentType").getAsInt() != type || length > view.get("byteLength").getAsInt())
            throw new IOException("Unexpected accessor format");
        return bin.slice(offset, length).order(ByteOrder.LITTLE_ENDIAN);
    }

    void draw(PoseStack pose, MultiBufferSource buffers, int light) {
        for (var part : parts) {
            var consumer = buffers.getBuffer(part.tint >>> 24 == 255 ? RenderType.entityCutoutNoCull(part.texture)
                    : RenderType.entityTranslucent(part.texture));
            var v = part.vertices;
            int packed = part.lit ? LightTexture.FULL_BRIGHT : light;
            var matrix = pose.last();
            for (int i : part.corners) consumer.addVertex(matrix, v[i], v[i + 1], v[i + 2]).setColor(part.tint)
                    .setUv(v[i + 3], v[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(packed)
                    .setNormal(matrix, v[i + 5], v[i + 6], v[i + 7]);
        }
    }
}
