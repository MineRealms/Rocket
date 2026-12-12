package cn.minerealms.ImmersiveAstra.civilization;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Opt-in isolated client fixture. No writes to the integrated server or its saved chunks. */
@Mod.EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class SitePanelClientCheck {
    private static boolean ran;

    @SubscribeEvent public static void check(TickEvent.ClientTickEvent event) {
        if (ran || !Boolean.getBoolean("astra.sitePanelCheck") || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.hasSingleplayerServer()) return;
        // x/z and y at the very edge of a chunk section. Adjacent panels cross it.
        var chunk = mc.player.chunkPosition();
        var pos = new BlockPos(chunk.getMinBlockX()+15, mc.level.getMaxBuildHeight()-17, chunk.getMinBlockZ()+15);
        for (var d : Direction.values()) {
            if (!mc.level.hasChunkAt(pos.relative(d)) || !mc.level.isEmptyBlock(pos.relative(d))) return;
        }
        if (!mc.level.isEmptyBlock(pos)) return;
        ran = true;
        try {
            for (String name : new String[]{"selenic_panel","ferric_panel"}) {
                var id = ResourceLocation.fromNamespaceAndPath("immersiveastra",name);
                var block = ForgeRegistries.BLOCKS.getValue(id);
                var state = block.defaultBlockState();
                var model = mc.getBlockRenderer().getBlockModel(state);
                mc.level.setBlock(pos, state, 2);
                // Gray-code updates change one neighbor at a time, testing addition and removal.
                for (int i=0; i<64; i++) {
                    int mask = i ^ (i >>> 1);
                    for (var d : Direction.values()) {
                        var neighbor = pos.relative(d);
                        var target = (mask & (1 << d.ordinal())) == 0 ? Blocks.AIR.defaultBlockState() : state;
                        if (mc.level.getBlockState(neighbor) != target) mc.level.setBlock(neighbor, target, 2);
                    }
                    verifyFaces(mc.level, pos, state, model, name);
                }
                for (var d : Direction.values()) mc.level.setBlock(pos.relative(d), Blocks.AIR.defaultBlockState(), 2);
                verifyFaces(mc.level, pos, state, model, name);
            }
            LogUtils.getLogger().info("SITE_PANEL_CHECK PASS two materials, six faces, all 64 neighbor masks, cross-chunk placement and removal");
        } finally {
            for (var d : Direction.values()) mc.level.setBlock(pos.relative(d), Blocks.AIR.defaultBlockState(), 2);
            mc.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static void verifyFaces(ClientLevel level, BlockPos pos, BlockState state, BakedModel model, String name) {
        var data = model.getModelData(level, pos, state, ModelData.EMPTY);
        for (var face : Direction.values()) {
            var quads = model.getQuads(state, face, RandomSource.create(1), data, RenderType.solid());
            if (quads.size() != 1) throw new AssertionError("Expected one face quad for " + name + " " + face);
            var quad = quads.get(0);
            Direction right = textureAxis(quad, true);
            Direction top = textureAxis(quad, false).getOpposite();
            var edges = new Direction[]{top,right,top.getOpposite(),right.getOpposite()};
            int mask = 0;
            for (int i=0; i<edges.length; i++) {
                if (level.getBlockState(pos.relative(edges[i])).is(state.getBlock())) mask |= 1 << i;
            }
            String expected = "block/" + name + (mask == 0 ? "" : "_join_" + mask);
            String actual = quad.getSprite().contents().name().getPath();
            if (!expected.equals(actual)) throw new AssertionError(name + " face " + face + " expected " + expected + " got " + actual);
        }
    }

    // Infer +U and +V from the actual model vertices, independently of the production face lookup.
    private static Direction textureAxis(BakedQuad q, boolean u) {
        int[] vertices = q.getVertices();
        int stride = vertices.length / 4;
        for (int a=0; a<4; a++) {
            for (int b=0; b<4; b++) {
                int i=a*stride, j=b*stride;
                int move = u ? 4 : 5, fixed = u ? 5 : 4;
                if (vertices[i+fixed] == vertices[j+fixed] && f(vertices[j+move]) > f(vertices[i+move])) {
                    return Direction.getNearest(f(vertices[j])-f(vertices[i]), f(vertices[j+1])-f(vertices[i+1]),
                            f(vertices[j+2])-f(vertices[i+2]));
                }
            }
        }
        throw new AssertionError("Degenerate UVs for " + q.getDirection());
    }

    private static float f(int bits) { return Float.intBitsToFloat(bits); }
}
