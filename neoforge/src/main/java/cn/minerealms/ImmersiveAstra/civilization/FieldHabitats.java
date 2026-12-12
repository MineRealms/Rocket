package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;

/** The biome modifiers choose the regions. Natural groups must also be on native terrain.
 * Site placement and pump encounters do not use these rules. */
final class FieldHabitats {
    private FieldHabitats() {}

    static void register(RegisterSpawnPlacementsEvent event) {
        place(event, Civilization.MENDER.get());
        place(event, Civilization.ICE_PACK_BEAST.get());
        place(event, Civilization.SALT_SWARM.get());
        place(event, BioResources.CRYSTAL_BUG.get());
    }

    private static <T extends Mob> void place(RegisterSpawnPlacementsEvent event, EntityType<T> type) {
        event.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                FieldHabitats::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
    }

    private static <T extends Mob> boolean canSpawn(EntityType<T> type, ServerLevelAccessor level, MobSpawnType reason,
                                                   BlockPos pos, RandomSource random) {
        var world = level.getLevel();
        boolean lunar = type == Civilization.MENDER.get();
        boolean herd = type == Civilization.ICE_PACK_BEAST.get();
        boolean crystal = type == BioResources.CRYSTAL_BUG.get();
        if (!world.dimension().location().equals(ResourceLocation.fromNamespaceAndPath("gcyr", lunar ? "luna" : "mars"))
                || !world.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above()) || !level.canSeeSky(pos)) return false;
        var ground = level.getBlockState(pos.below());
        var id = BuiltInRegistries.BLOCK.getKey(ground.getBlock());
        if (id == null) return false;
        if (lunar) {
            if (!id.getNamespace().equals("gcyr") || !switch (id.getPath()) {
                case "lunar_stone", "lunar_mare_regolith", "lunar_sand" -> true;
                default -> false;
            }) return false;
        } else if (herd) {
            if (!ground.is(Blocks.SNOW_BLOCK) && !id.toString().equals("gcyr:martian_rock")) return false;
        } else if ((!crystal && level.getDifficulty() == Difficulty.PEACEFUL) || !id.toString().equals("gcyr:martian_rock")) {
            return false;
        }
        // WorldGenRegion cannot query live entities. Sample by chunk for sparse machines
        // so repeated placement attempts in the same chunk do not cancel out the rarity.
        if (reason == MobSpawnType.CHUNK_GENERATION) {
            return !lunar && !crystal || (net.minecraft.util.Mth.getSeed(pos.getX() >> 4, crystal ? 1 : 0, pos.getZ() >> 4) & 7) == 0;
        }
        return random.nextInt(lunar || crystal ? 24 : herd ? 4 : 12) == 0
                && world.getEntities(type, new AABB(pos).inflate(lunar || crystal ? 64 : 36), Mob::isAlive).size()
                    < (lunar ? 1 : crystal ? 2 : herd ? 4 : 3);
    }
}
