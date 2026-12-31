package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandTerrainTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_terrain_obstruction", timeoutTicks = 420)
    public static void blockedColumnsWaitWhileOtherWorkContinues(GameTestHelper test) {
        var level = test.getLevel();
        int siteY = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 12;
        var hidden = new BlockPos(5, siteY, 5);
        var visible = hidden.east(3);
        for (BlockPos pos : BlockPos.betweenClosed(hidden.offset(-1, 0, -1), visible.south(3))) {
            test.setBlock(pos, Blocks.DIRT);
            for (int height = 1; height <= 4; height++) test.setBlock(pos.above(height), Blocks.AIR);
        }
        test.setBlock(hidden.above(), Blocks.SHORT_GRASS);
        test.setBlock(visible.above(), Blocks.SHORT_GRASS);
        var wall = hidden.south().above();
        test.setBlock(wall, Blocks.STONE);
        test.setBlock(wall.above(), Blocks.STONE);
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "WorksitePlanner"));
        owner.setPos(test.absolutePos(hidden.above()).getCenter());
        var band = new BandData.Band(owner.getUUID());
        var data = BandData.get(level);
        data.add(band);
        var worker = (HandEntity)test.spawn(EntityType.VILLAGER, hidden.south(2).above());
        worker.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        var member = new BandData.Member("Builder", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.addHand(band, worker.getUUID(), member);
        worker.syncBand(band, member);
        assign(test, owner, HandTerrain.Kind.WEED, test.absolutePos(hidden), test.absolutePos(visible));

        test.startSequence().thenWaitUntil(() -> {
            test.assertBlockPresent(Blocks.SHORT_GRASS, hidden.above());
            test.assertBlockPresent(Blocks.AIR, visible.above());
            test.assertTrue(band.project != null && band.project.completed() == 3,
                    "One inaccessible patch stopped the remaining columns");
        }).thenExecute(() -> {
            var restored = BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(owner.getUUID()).project;
            test.assertTrue(restored != null && restored.completed() == 3 && restored.cursor == 0,
                    "The remaining blocked column was lost after saving and loading");
            band.project = restored;
            test.setBlock(wall, Blocks.AIR);
            test.setBlock(wall.above(), Blocks.AIR);
        }).thenWaitUntil(() -> {
            test.assertBlockPresent(Blocks.AIR, hidden.above());
            test.assertTrue(band.project == null, "The worker did not resume the unblocked column");
        }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_terrain_work", timeoutTicks = 650)
    public static void terrainProjectsWorkWithRealBlocksAndStock(GameTestHelper test) {
        var level = test.getLevel();
        int siteY = level.getMaxBuildHeight() - test.absolutePos(BlockPos.ZERO).getY() - 12;
        var start = new BlockPos(5, siteY, 5);
        for (BlockPos pos : BlockPos.betweenClosed(start.offset(-1, -1, -2), start.offset(4, -1, 3))) {
            test.setBlock(pos, Blocks.STONE);
            for (int height = 1; height <= 5; height++) test.setBlock(pos.above(height), Blocks.AIR);
        }
        var left = test.absolutePos(start);
        var middle = left.east();
        var gap = middle.east();
        var right = gap.east();
        var chest = left.north(2);
        for (var pos : new BlockPos[]{left, middle, right}) level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(left.above(), Blocks.SHORT_GRASS.defaultBlockState());
        level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TerrainOwner"));
        owner.setPos(left.above().getCenter());
        var band = new BandData.Band(owner.getUUID());
        var data = BandData.get(level);
        data.add(band);
        band.strongbox = GlobalPos.of(level.dimension(), chest);
        var stock = BandService.container(level, band.strongbox);
        var worker = (HandEntity)test.spawn(EntityType.VILLAGER, start.south(2));
        worker.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        var member = new BandData.Member("Planner", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        data.addHand(band, worker.getUUID(), member);
        worker.syncBand(band, member);

        order(test, owner, worker, BandData.Order.STAY);
        assign(test, owner, HandTerrain.Kind.WEED, left, right);
        test.startSequence().thenIdle(45).thenExecute(() -> {
            test.assertTrue(level.getBlockState(left.above()).is(Blocks.SHORT_GRASS) && band.project.cursor == 0,
                    "A hand on standby started construction");
            order(test, owner, worker, BandData.Order.WORK);
        }).thenWaitUntil(() -> test.assertTrue(band.project == null, "The working hand did not finish weeding"))
                .thenExecute(() -> {
                    test.assertTrue(level.getBlockState(left.above()).isAir() && level.getBlockState(chest).is(Blocks.BARREL),
                            "Weeding failed or damaged the nearby strongbox");
                    level.setBlockAndUpdate(middle.above(), Blocks.DIRT.defaultBlockState());
                    stock.setItem(0, new ItemStack(Items.DIRT));
                    assign(test, owner, HandTerrain.Kind.GRADE, left, right);
                }).thenWaitUntil(() -> test.assertTrue(band.project == null, "The working hand did not finish grading "
                        + worker.position() + " chest=" + chest + " supply=" + worker.getPersistentData().getCompound("BandfolkSupplyMATERIAL")
                        + " task=" + worker.getPersistentData().getCompound("AstraWork")))
                .thenExecute(() -> {
                    test.assertTrue(level.getBlockState(middle.above()).isAir(), "Grading did not trim the raised dirt");
                    test.assertTrue(level.getBlockState(gap).is(Blocks.DIRT) && stock.countItem(Items.DIRT) == 0,
                            "Grading did not fill the low spot using one dirt");
                    level.setBlockAndUpdate(gap, Blocks.AIR.defaultBlockState());
                    assign(test, owner, HandTerrain.Kind.PLATFORM, left, right);
                }).thenWaitUntil(() -> test.assertTrue(band.project != null && band.project.cursor == 2,
                        "The working hand did not reach the platform gap"))
                .thenIdle(45).thenExecute(() -> {
                    test.assertTrue(level.getBlockState(gap).isAir() && band.project.cursor == 2,
                            "A platform was built with no materials");
                    var stats = worker.getPersistentData().getCompound("AstraWork");
                    test.assertTrue(stats.getString("Reason").equals("MISSING")
                                    && "minecraft:cobblestone".equals(stats.getString("Need"))
                                    && stats.getLong("RepeatFailures") > 0 && stats.getLong("Decisions") > 0,
                            "The crew did not report the missing platform supply " + stats);
                    var restored = BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(owner.getUUID()).project;
                    test.assertTrue(restored != null && restored.kind == HandTerrain.Kind.PLATFORM && restored.cursor == 2,
                            "Worksite progress was not saved");
                    stock.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
                }).thenWaitUntil(() -> test.assertTrue(band.project == null, "The working hand did not resume building"))
                .thenExecute(() -> test.assertTrue(level.getBlockState(gap).is(Blocks.COBBLESTONE)
                        && stock.countItem(Items.COBBLESTONE) == 1, "Platform material was not debited exactly once"))
                .thenExecute(() -> {
                    stock.setItem(1, new ItemStack(Items.STONE_BRICKS, 4));
                    assign(test, owner, HandTerrain.Kind.PAVE, left, right);
                }).thenWaitUntil(() -> test.assertTrue(band.project == null, "The hired hand did not finish the road"))
                .thenExecute(() -> {
                    test.assertTrue(level.getBlockState(left).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(right).is(Blocks.STONE_BRICKS)
                            && level.getBlockState(gap).is(Blocks.COBBLESTONE), "The road did not respect the platform");
                    test.assertTrue(stock.countItem(Items.STONE_BRICKS) == 1, "Paving did not consume exactly three bricks");
                }).thenSucceed();
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_gregtech_inspection")
    public static void dealsWithIncorrectAndCompleteGregTechPatterns(GameTestHelper test) {
        if (!net.neoforged.fml.ModList.get().isLoaded("gtceu")) {
            test.succeed();
            return;
        }
        var level = test.getLevel();
        var controllerBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("gtceu", "coke_oven"));
        var casing = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("gtceu", "coke_oven_bricks"));
        var location = test.absolutePos(new BlockPos(5, 5, 5));
        level.setBlockAndUpdate(location, controllerBlock.defaultBlockState());
        var controller = (com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine)
                com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, location);
        test.assertTrue(controller != null, "The GTCEu controller fixture was not created");
        var front = Direction.NORTH;
        controller.setFrontFacing(front);
        var inward = front.getOpposite();
        for (var pos : BlockPos.betweenClosed(location.west().below(), location.east().above().relative(inward, 2))) {
            if (pos.equals(location)) continue;
            level.setBlockAndUpdate(pos, pos.equals(location.relative(inward)) ? Blocks.AIR.defaultBlockState() : casing.defaultBlockState());
        }
        var wrong = location.above();
        level.setBlockAndUpdate(wrong, Blocks.DIRT.defaultBlockState());
        var failure = GregTechInspection.inspect(level, location);
        test.assertTrue(failure.getContents() instanceof TranslatableContents detail
                && detail.getKey().equals("bandfolk.terrain.inspect_fault") && detail.getArgs()[0].equals(wrong.getX())
                && detail.getArgs()[1].equals(wrong.getY()) && detail.getArgs()[2].equals(wrong.getZ()),
                "The inspection did not locate the wrong casing: " + failure);
        test.assertTrue(level.getBlockState(wrong).is(Blocks.DIRT), "Inspection changed the world");
        level.setBlockAndUpdate(wrong, casing.defaultBlockState());
        var success = GregTechInspection.inspect(level, location);
        test.assertTrue(success.getContents() instanceof TranslatableContents passed
                && passed.getKey().equals("bandfolk.terrain.inspect_pass"), "GT rejected the repaired oven: " + success);
        test.succeed();
    }

    static void assign(GameTestHelper test, FakePlayer owner, HandTerrain.Kind kind, BlockPos first, BlockPos last) {
        HandCoverTests.releaseLand(test.getLevel(), first, last);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(BandService.action(owner, "terrain_kind", null, kind.name()), "Could not choose a terrain job");
        var seal = new ItemStack(Bandfolk.SEAL.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, seal);
        owner.setShiftKeyDown(true);
        for (BlockPos corner : new BlockPos[]{first, last}) {
            seal.getItem().onItemUseFirst(seal, new UseOnContext(owner, InteractionHand.MAIN_HAND,
                    new BlockHitResult(corner.getCenter(), Direction.UP, corner, false)));
        }
        owner.setShiftKeyDown(false);
        test.assertTrue(BandData.get(owner.serverLevel()).owned(owner.getUUID()).project != null,
                "Could not mark the two worksite corners with the seal");
    }

    static void order(GameTestHelper test, FakePlayer owner, HandEntity worker, BandData.Order order) {
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(BandService.action(owner, "personal", worker.getUUID(), order.name()),
                "Could not change the hand's work order");
    }
}
