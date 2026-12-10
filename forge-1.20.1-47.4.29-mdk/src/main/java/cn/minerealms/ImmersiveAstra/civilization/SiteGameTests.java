package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class SiteGameTests {
    @GameTest(template = "lunar_mirror_array")
    public static void decodeArchive(GameTestHelper test) {
        operateSite(test, false);
    }

    @GameTest(template = "martian_pumping_station", rotationSteps = 1)
    public static void repairRotatedPump(GameTestHelper test) {
        operateSite(test, true);
    }

    private static void operateSite(GameTestHelper test, boolean pump) {
        var level = test.getLevel();
        var player = test.makeMockPlayer();
        // GameTest coordinates include the structure block one block below the template.
        test.assertEntityPresent(pump ? Civilization.LURKER.get() : Civilization.SENTRY.get());
        test.assertEntityPresent(pump ? Civilization.ENGINEER.get() : Civilization.MENDER.get());
        if (pump) test.assertEntityPresent(Civilization.PORTER.get());
        var console = test.absolutePos(new BlockPos(7, 2, 9));
        var reward = pump ? Civilization.MEMBRANE.get() : Civilization.STANDARD.get();
        use(test, player, console);
        test.assertTrue(!level.getBlockState(console).getValue(BlockStateProperties.LIT), "Misaligned site activated");
        for (int x : new int[]{4, 10}) {
            var dial = test.absolutePos(new BlockPos(x, 2, 9));
            var target = Direction.getNearest(console.getX() - dial.getX(), 0, console.getZ() - dial.getZ());
            for (int turn = 0; turn < 4 && level.getBlockState(dial).getValue(DialBlock.FACING) != target; turn++)
                use(test, player, dial);
        }
        if (pump) {
            use(test, player, console);
            test.assertTrue(!level.getBlockState(console).getValue(BlockStateProperties.LIT), "Pump accepted missing seal");
            player.getAbilities().instabuild = false;
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COPPER_INGOT, 2));
        }
        use(test, player, console);
        test.assertTrue(level.getBlockState(console).getValue(BlockStateProperties.LIT), "Console failed to activate");
        use(test, player, console);
        test.assertTrue(player.getInventory().countItem(reward) == 1, "Expected exactly one reward");
        if (pump) {
            test.assertTrue(player.getInventory().countItem(Items.COPPER_INGOT) == 1, "Expected one consumed seal");
            var outlet = new BlockPos(7, 2, 10);
            test.setBlock(outlet, Blocks.CAULDRON);
            use(test, player, console);
            var basin = test.getBlockState(outlet);
            test.assertTrue(player.getInventory().countItem(reward) == 1, "Refilling dispensed another membrane");
            var porter = level.getEntities(Civilization.PORTER.get(), new net.minecraft.world.phys.AABB(console).inflate(8), mob -> true).get(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, 3));
            porter.mobInteract(player, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getInventory().countItem(Items.BREAD) == 1 && player.getInventory().countItem(Items.CLAY_BALL) == 0,
                    "Porter failed to trade after the repair");
            test.assertTrue(basin.is(Blocks.WATER_CAULDRON) && basin.getValue(LayeredCauldronBlock.LEVEL) == 3, "Empty outlet");
        }
        test.succeed();
    }

    @GameTest(template = "lunar_mirror_array")
    public static void findPlanetarySites(GameTestHelper test) {
        if (ModList.get().isLoaded("gcyr")) {
            verifyNaturalSite(test, "luna", "lunar_mirror_array", Civilization.ARCHIVE.get());
            verifyNaturalSite(test, "mars", "martian_pumping_station", Civilization.PUMP.get());
        }
        test.succeed();
    }

    private static void verifyNaturalSite(GameTestHelper test, String planet, String site, Block console) {
        var dimension = ResourceKey.create(Registries.DIMENSION,
                ResourceLocation.fromNamespaceAndPath("gcyr", planet));
        var level = test.getLevel().getServer().getLevel(dimension);
        test.assertTrue(level != null, "Missing GCYR dimension " + planet);
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var key = ResourceKey.create(Registries.STRUCTURE,
                ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, site));
        var holder = registry.getHolderOrThrow(key);
        var generator = level.getChunkSource().getGenerator();
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            // Vanilla's isolated GameTest server disables automatic structure placement.
            var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(key.location());
            test.assertTrue(set != null && set.placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement,
                    "Missing random-spread placement for " + site);
            var spread = (net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement) set.placement();
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    var pos = spread.getPotentialStructureChunk(level.getSeed(), x * spread.spacing(), z * spread.spacing());
                    var candidate = holder.value().generate(level.registryAccess(), generator, generator.getBiomeSource(),
                            level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), pos, 0, level,
                            holder.value().biomes()::contains);
                    if (candidate.isValid()) return;
                }
            }
            test.fail("No valid structure pieces in eligible planetary chunks: " + site);
            return;
        }
        var match = generator.findNearestMapStructure(level,
                HolderSet.direct(holder), BlockPos.ZERO, 20, false);
        test.assertTrue(match != null, "No natural placement for " + site);
        var start = level.getChunkAt(match.getFirst()).getStartForStructure(holder.value());
        test.assertTrue(start != null && start.isValid(), "Missing start for " + site);
        var box = start.getBoundingBox();
        boolean found = false;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(pos).is(console)) {
                found = true;
                break;
            }
        }
        test.assertTrue(found, "Generated site lacks console: " + site);
    }

    private static void use(GameTestHelper test, Player player, BlockPos pos) {
        var level = test.getLevel();
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND, hit);
    }
}
