package cn.minerealms.ImmersiveAstra.gcyr.mixin;

import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.GeodeConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GeodeFeature.class, remap = false)
abstract class LunarCraterMixin {
    @Unique private static final ResourceLocation astra$MOON = ResourceLocation.fromNamespaceAndPath("gcyr", "luna");
    @Unique private static final ResourceLocation astra$VILLAGE = LunarVillage.id("lunar_village");

    @Inject(method = {"place", "m_142674_"}, at = @At("HEAD"), cancellable = true)
    private void astra$keepCratersClearOfVillages(FeaturePlaceContext<GeodeConfiguration> context,
                                                 CallbackInfoReturnable<Boolean> result) {
        // GCYR carves lunar impact craters with geodes, sometimes writing across a village's chunk boundary.
        if (!(context.level() instanceof WorldGenRegion region)
                || !region.getLevel().dimension().location().equals(astra$MOON)) return;
        var village = region.registryAccess().registryOrThrow(Registries.STRUCTURE).get(astra$VILLAGE);
        if (village == null) return;

        var origin = context.origin();
        int min = context.config().minGenOffset;
        int max = context.config().maxGenOffset;
        var footprint = new BoundingBox(origin.offset(min, min, min)).encapsulate(origin.offset(max, max, max));
        if (astra$intersectsVillage(region, village, footprint)) result.setReturnValue(false);
    }

    @Unique
    private static boolean astra$intersectsVillage(WorldGenRegion region, Structure village, BoundingBox footprint) {
        for (int x = SectionPos.blockToSectionCoord(footprint.minX()); x <= SectionPos.blockToSectionCoord(footprint.maxX()); x++) {
            for (int z = SectionPos.blockToSectionCoord(footprint.minZ()); z <= SectionPos.blockToSectionCoord(footprint.maxZ()); z++) {
                var chunk = region.getChunk(x, z, ChunkStatus.STRUCTURE_REFERENCES, false);
                if (chunk == null) continue;
                var references = chunk.getReferencesForStructure(village).iterator();
                while (references.hasNext()) {
                    var position = new ChunkPos(references.nextLong());
                    var startChunk = region.getChunk(position.x, position.z, ChunkStatus.STRUCTURE_STARTS, false);
                    var start = startChunk == null ? null : startChunk.getStartForStructure(village);
                    if (start != null && start.isValid() && start.getBoundingBox().intersects(footprint)) return true;
                }
            }
        }
        return false;
    }
}
