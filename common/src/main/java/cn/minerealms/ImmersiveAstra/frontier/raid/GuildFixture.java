package cn.minerealms.ImmersiveAstra.frontier.raid;

import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Only used by RaiderGameTests. Vanilla GameTestServer permanently disables natural structures. */
final class GuildFixture implements AutoCloseable {
    final StructureStart start;
    private final Runnable restore;

    private GuildFixture(StructureStart start, Runnable restore) {
        this.start=start;
        this.restore=restore;
    }

    static GuildFixture locate(ServerLevel level, Holder<Structure> site) {
        var generator=level.getChunkSource().getGenerator();
        if (level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            var result=generator.findNearestMapStructure(level,HolderSet.direct(site),BlockPos.ZERO,48,false);
            if (result==null) throw new AssertionError("Missing natural guild settlement");
            return new GuildFixture(level.getChunkAt(result.getFirst()).getStartForStructure(site.value()), () -> {});
        }
        var set=level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET)
                .get(Raiders.id("martian_pumping_station"));
        if (set==null || set.structures().stream().noneMatch(e -> e.structure().value()==site.value()))
            throw new AssertionError("Mars guild missing from settlement placement grid");
        var spread=(RandomSpreadStructurePlacement)set.placement();
        for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) {
            var chunk=spread.getPotentialStructureChunk(level.getSeed(),x*spread.spacing(),z*spread.spacing());
            var start=site.value().generate(level.registryAccess(),generator,generator.getBiomeSource(),
                    level.getChunkSource().randomState(),level.getStructureManager(),level.getSeed(),chunk,0,level,
                    site.value().biomes()::contains);
            if (!start.isValid()) continue;
            var anchor=level.getChunk(chunk.x,chunk.z);
            var center=level.getChunkAt(start.getPieces().get(0).getBoundingBox().getCenter());
            var starts=new HashMap<>(anchor.getAllStarts());
            var refs=new HashMap<>(center.getAllReferences());
            if (starts.containsKey(site.value()) || refs.containsKey(site.value())) continue;
            anchor.setStartForStructure(site.value(),start);
            center.addReferenceForStructure(site.value(),chunk.toLong());
            return new GuildFixture(start,() -> {
                center.setAllReferences(refs);
                anchor.setAllStarts(starts);
            });
        }
        throw new AssertionError("No valid guild start on the Mars placement grid");
    }

    @Override public void close() { restore.run(); }
}
