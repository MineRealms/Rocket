package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class SitePanelModels {
    private static final List<String> PANELS = List.of("selenic_panel", "ferric_panel");
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final ModelProperty<Integer> NEIGHBORS = new ModelProperty<>();
    // Local UV axes: top and right in Minecraft's unrotated cube_all face textures.
    private static final int[][] FACE_MASKS = new int[6][64];
    private static final ModelData[] CONNECTIONS = new ModelData[64];
    static {
        for (int mask = 0; mask < 64; mask++) {
            CONNECTIONS[mask] = ModelData.builder().with(NEIGHBORS, mask).build();
            for (var face : DIRECTIONS) {
                var top = switch (face) {
                    case UP -> Direction.NORTH;
                    case DOWN -> Direction.SOUTH;
                    default -> Direction.UP;
                };
                var right = face.getAxis().isHorizontal() ? face.getCounterClockWise() : Direction.EAST;
                int texture = bit(mask, top) | (bit(mask, right) << 1)
                        | (bit(mask, top.getOpposite()) << 2) | (bit(mask, right.getOpposite()) << 3);
                FACE_MASKS[face.ordinal()][mask] = texture;
            }
        }
    }

    private static int bit(int mask, Direction direction) { return (mask >>> direction.ordinal()) & 1; }

    private static ResourceLocation variant(String panel, int mask) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, "block/" + panel + "_join_" + mask);
    }

    @SubscribeEvent public static void register(ModelEvent.RegisterAdditional event) {
        for (var panel : PANELS)
            for (int mask = 1; mask < 16; mask++) event.register(ModelResourceLocation.standalone(variant(panel, mask)));
    }

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        for (var panel : PANELS) {
            var key = new ModelResourceLocation(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, panel), "");
            var variants = new BakedModel[16];
            variants[0] = models.get(key);
            for (int mask = 1; mask < 16; mask++) variants[mask] = models.get(ModelResourceLocation.standalone(variant(panel, mask)));
            models.put(key, new JoinedPanel(variants));
        }
    }

    private static final class JoinedPanel extends BakedModelWrapper<BakedModel> {
        private final BakedModel[] variants;
        JoinedPanel(BakedModel[] variants) { super(variants[0]); this.variants = variants; }

        @Override public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData ignored) {
            int mask = 0;
            for (var side : DIRECTIONS)
                if (world.getBlockState(pos.relative(side)).is(state.getBlock())) mask |= 1 << side.ordinal();
            return CONNECTIONS[mask];
        }

        @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer) {
            Integer mask = data.get(NEIGHBORS);
            var model = side == null || mask == null ? originalModel : variants[FACE_MASKS[side.ordinal()][mask]];
            return model.getQuads(state, side, random, data, layer);
        }
    }

    private SitePanelModels() {}
}
