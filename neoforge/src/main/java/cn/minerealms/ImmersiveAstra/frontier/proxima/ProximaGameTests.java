package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.planet.PlanetTestPlayer;
import cn.minerealms.ImmersiveAstra.fauna.PlanetFauna;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ProximaGameTests {
    // GameTest places the first layer one block above the structure block.
    @GameTest(template = "proxima_seed_court")
    public static void courtTendersAndPollination(GameTestHelper test) {
        var level = test.getLevel();
        test.assertBlockPresent(ProximaFrontier.SHRUB.get(), 3, 4, 6);
        var plant = test.absolutePos(new BlockPos(3,4,6));
        var animal = PlanetFauna.MOSSBACK.get().create(level);
        var insect = PlanetFauna.SKIMMER.get().create(level);
        animal.setPos(plant.getX()+.5, plant.getY(), plant.getZ()+.5);
        animal.setHealth(6);
        animal.tickCount = Math.floorMod(-animal.getId(), 100);
        Forage.visit(animal, false);
        test.assertTrue(animal.getHealth() == 9 && level.getBlockState(plant).getValue(Forage.AGE) == 0,
                "Mossback did not consume a ripe berry");
        insect.setPos(plant.getX()+.5, plant.getY()+2, plant.getZ()+.5);
        insect.tickCount = Math.floorMod(-insect.getId(), 100);
        Forage.visit(insect, false);
        test.assertTrue(level.getBlockState(plant).getValue(Forage.AGE) == 1, "Skimmer did not pollinate");
        test.assertTrue(level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                .containsKey(ProximaFrontier.id("grove_surface")), "Proxima surface flora missing");
        var bounds = new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(BlockPos.ZERO)), net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(23,16,19))));
        test.succeedWhen(() -> {
            var residents = level.getEntities(ProximaFrontier.GROWER.get(), bounds, CanopyKeeper::hasRestriction);
            test.assertTrue(residents.size() == 2, "The two canopy growers did not settle");
            var sale = residents.get(0).getOffers().get(0);
            test.assertTrue(sale.getResult().is(ProximaFrontier.TOKEN.get())
                    && sale.take(new ItemStack(ProximaFrontier.BERRY.get(), 6), ItemStack.EMPTY), "Seed trade missing");
        });
    }

    @GameTest(template = "proxima_seed_court")
    public static void cultivationPreservesObstructions(GameTestHelper test) {
        var level = test.getLevel();
        var planter = PlanetTestPlayer.create(level, "VeilGardener");
        var root = test.absolutePos(new BlockPos(11, 17, 9));
        var obstruction = root.offset(4, 6, 0);
        var stone = net.minecraft.world.level.block.Blocks.STONE;
        try {
            level.setBlockAndUpdate(root.below(), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(root, ProximaFrontier.FROND.get().defaultBlockState());
            level.setBlockAndUpdate(obstruction, stone.defaultBlockState());
            test.assertTrue(!VeilGrove.cultivate(level, root, planter) && level.getBlockState(obstruction).is(stone)
                    && level.getBlockState(root).is(ProximaFrontier.FROND.get()), "Grove replaced a structure");
            level.removeBlock(obstruction, false);
            test.assertTrue(VeilGrove.cultivate(level, root, planter)
                    && level.getBlockState(root.above(4)).is(ProximaFrontier.TRUNK.get()), "Veilwood did not regrow");
        } finally {
            level.removeBlock(obstruction, false);
            level.removeBlock(root.below(), false);
            for (var pos : BlockPos.betweenClosed(root.offset(-4,0,-4), root.offset(4,9,4))) {
                var state = level.getBlockState(pos);
                if (state.is(ProximaFrontier.FROND.get()) || state.is(ProximaFrontier.TRUNK.get()))
                    level.removeBlock(pos, false);
            }
        }
        test.succeed();
    }

    @GameTest(template = "proxima_night_lodge")
    public static void lodgeBarterNeedsBothInputs(GameTestHelper test) {
        test.assertBlockPresent(ProximaFrontier.FUNGUS.get(), 3, 4, 6);
        test.assertBlockPresent(ProximaFrontier.LAMP.get(), 13, 16, 15);
        var bounds = new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(BlockPos.ZERO)), net.minecraft.world.phys.Vec3.atLowerCornerOf(test.absolutePos(new BlockPos(23,16,19))));
        test.succeedWhen(() -> {
            var level = test.getLevel();
            var residents = level.getEntities(ProximaFrontier.GUIDE.get(), bounds, CanopyKeeper::hasRestriction);
            test.assertTrue(residents.size() == 1, "Night guide missing");
            var sale = residents.get(0).getOffers().get(2);
            var knot = new ItemStack(ProximaFrontier.TOKEN.get());
            var caps = new ItemStack(ProximaFrontier.CAP.get(), 2);
            test.assertTrue(!sale.satisfiedBy(knot, ItemStack.EMPTY) && sale.take(knot, caps)
                    && knot.isEmpty() && caps.isEmpty() && sale.getResult().is(ProximaFrontier.CAKE.get()),
                    "Night guide trade bypass");
        });
    }
}
