package cn.minerealms.ImmersiveAstra.client.workflow;

import cn.minerealms.ImmersiveAstra.workflow.SignalPipeCover;
import cn.minerealms.ImmersiveAstra.workflow.SignalPipeJacket;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.client.renderer.cover.ICoverRenderer;
import com.gregtechceu.gtceu.client.util.StaticFaceBakery;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.List;

public final class SignalJacketRenderer implements ICoverRenderer {
    private static final ResourceLocation METAL = ResourceLocation.parse("immersiveastra:block/cover/pipe_jacket");

    private final ResourceLocation band;

    public SignalJacketRenderer(boolean actuator) {
        band = ResourceLocation.parse("immersiveastra:block/cover/pipe_jacket_" + (actuator ? "gate" : "meter"));
    }

    @Override public void renderCover(List<BakedQuad> quads, Direction side, RandomSource random, CoverBehavior cover,
                                      BlockPos pos, BlockAndTintGetter world, ModelData data, RenderType layer) {
        if (side != null || world == null || !(world.getBlockEntity(pos) instanceof IPipeNode<?, ?> pipe)) return;
        double rad = SignalPipeJacket.radius(pipe);
        var atlas = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        var metal = atlas.apply(METAL);
        var accent = atlas.apply(band);
        var face = cover.attachedSide;
        var first = cover.coverHolder.getCovers().stream().filter(SignalPipeCover.class::isInstance)
                .map(entry -> entry.attachedSide).min(java.util.Comparator.naturalOrder()).orElse(face);
        if (face == first) cube(quads, SignalPipeJacket.hub(rad), metal, null);

        double start = rad + .001;
        double end = SignalPipeJacket.outerEnd(rad);
        if (end <= start) return;
        double bandStart = start + (end - start) * .62;
        var base = SignalPipeJacket.collar(face, rad - .014, start, bandStart);
        var ring = SignalPipeJacket.collar(face, rad - .010, bandStart, end);
        cube(quads, base, metal, face.getAxis());
        cube(quads, ring, accent, face.getAxis());
        quads.add(StaticFaceBakery.bakeFace(ring, face, metal));
    }

    private static void cube(List<BakedQuad> quads, AABB bounds, TextureAtlasSprite sprite, Direction.Axis skip) {
        for (var face : Direction.values()) {
            if (face.getAxis() != skip) quads.add(StaticFaceBakery.bakeFace(bounds, face, sprite));
        }
    }
}
