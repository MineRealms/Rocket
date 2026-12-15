package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcEmergency;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandRescueTests {
    @GameTest(template = "hand_meadow", batch = "bandfolk_pit_rescue", timeoutTicks = 240)
    public static void residentBuildsItsWayOutOfAPit(GameTestHelper test) {
        var level = test.getLevel();
        var bottom = test.absolutePos(BlockPos.ZERO).offset(8, 171, 8);
        for (var pos : BlockPos.betweenClosed(bottom.offset(-2, -1, -2), bottom.offset(2, 2, 2))) {
            if (pos.getY() < bottom.getY() || pos.getX() != bottom.getX() || pos.getZ() != bottom.getZ())
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var resident = resident(test, bottom);
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(bottom).is(Blocks.COBBLESTONE)
                            && level.getBlockState(bottom.above()).is(Blocks.COBBLESTONE),
                    "The resident did not actually place two blocks under itself. Position: " + resident.position());
            test.assertTrue(resident.onGround() && resident.getY() >= bottom.getY() + 3
                            && (resident.getBlockX() != bottom.getX() || resident.getBlockZ() != bottom.getZ()),
                    "The resident did not walk onto the rim. Position: " + resident.position());
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_blocked_rescue", timeoutTicks = 160)
    public static void residentOpensASoftExitWhileAHiredHandLeavesItIntact(GameTestHelper test) {
        var level = test.getLevel();
        var civilian = test.absolutePos(BlockPos.ZERO).offset(6, 179, 5);
        var hired = civilian.south(6);
        for (var center : List.of(civilian, hired)) {
            for (var pos : BlockPos.betweenClosed(center.offset(-2, -1, -1), center.offset(3, -1, 1)))
                level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            for (var side : Direction.Plane.HORIZONTAL) {
                var wall = center.relative(side);
                for (int height = 0; height < 3; height++) level.setBlockAndUpdate(wall.above(height), Blocks.STONE.defaultBlockState());
            }
            level.setBlockAndUpdate(center.above(2), Blocks.STONE.defaultBlockState());
            level.removeBlock(center.east(), false);
            level.setBlockAndUpdate(center.east().above(), Blocks.DIRT.defaultBlockState());
        }
        var villager = resident(test, civilian);
        var crewHand = resident(test, hired);
        var bands = BandData.get(level);
        var band = new BandData.Band(UUID.randomUUID());
        bands.add(band);
        var member = new BandData.Member("Rescue fixture", BandData.Profession.HAULER, BandData.TradeTheme.FIELD);
        bands.addHand(band, crewHand.getUUID(), member);
        band.order = BandData.Order.STAY;
        crewHand.syncBand(band, member);
        test.runAfterDelay(100, () -> {
            test.assertTrue(level.isEmptyBlock(civilian.east().above()) && villager.isAlive(),
                    "The villager did not open the only soft exit");
            test.assertTrue(level.getBlockState(hired.east().above()).is(Blocks.DIRT),
                    "A hired hand broke part of an exit");
            test.succeed();
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_house_repair", timeoutTicks = 280)
    public static void residentConsumesAMatchingBlockToRepairADamagedHouse(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var floor = chunk.getBlockAt(8, 186, 8);
        for (var pos : BlockPos.betweenClosed(floor.offset(-4, -1, -4), floor.offset(4, -1, 4)))
            level.setBlockAndUpdate(pos, Blocks.CUT_SANDSTONE.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(floor.getX() - 4, floor.getY() - 2,
                floor.getZ() - 4, floor.getX() + 4, floor.getY() + 6, floor.getZ() + 4)));
        var second = floor.east(2).south(2).above();
        var hole = floor.east(2).above();
        var top = floor.east(2).above(5);
        for (var pos : BlockPos.betweenClosed(top.below(2), top))
            level.setBlockAndUpdate(pos, Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(hole.north(), Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(hole.south(), Blocks.CUT_SANDSTONE.defaultBlockState());
        var resident = resident(test, floor);
        resident.setHomeVillage(town.id);
        level.setBlockAndUpdate(hole, Blocks.GLASS.defaultBlockState());
        level.setBlockAndUpdate(second.north(), Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(second, Blocks.GLASS_PANE.defaultBlockState());
        resident.getInventory().addItem(new ItemStack(Items.GLASS));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MaintenanceMiner"));
        player.setGameMode(GameType.CREATIVE);
        test.assertTrue(player.gameMode.destroyBlock(hole) && level.isEmptyBlock(hole), "The creative player did not break the window");
        test.assertTrue(player.gameMode.destroyBlock(second) && level.isEmptyBlock(second), "The player did not break the second window");
        test.assertTrue(player.gameMode.destroyBlock(top), "The player did not break the gable");
        test.succeedWhen(() -> {
            test.assertTrue(level.getBlockState(hole).is(Blocks.GLASS), "The house opening was not repaired");
            test.assertTrue(level.getBlockState(second).is(Blocks.GLASS_PANE), "The resident did not use community stock");
            test.assertTrue(level.getBlockState(top).is(Blocks.CUT_SANDSTONE), "The resident did not reach the high exposed wall");
            test.assertTrue(resident.getInventory().countItem(Items.GLASS) == 0, "The repair did not spend the carried glass first");
        });
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_maintenance_crew", timeoutTicks = 280)
    public static void aBlockedHouseGetsOneWorkerAndAPrimedFuseInterrupts(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var center = chunk.getBlockAt(8, 198, 8);
        for (var pos : BlockPos.betweenClosed(center.offset(-6, -1, -6), center.offset(6, -1, 6)))
            level.setBlockAndUpdate(pos, Blocks.ACACIA_PLANKS.defaultBlockState());
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(new BoundingBox(center.getX() - 7, center.getY() - 2,
                center.getZ() - 7, center.getX() + 7, center.getY() + 4, center.getZ() + 7)));
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MaintenanceBuilder"));
        player.setGameMode(GameType.CREATIVE);
        var firstBlock = center.east(2);
        var nextBlock = center.east(3);
        var intactBlock = center.south(4);
        var tntPos = center.north(2);
        for (var pos : List.of(firstBlock, nextBlock, intactBlock)) {
            var item = pos.equals(intactBlock) ? Items.IRON_BLOCK : Items.STONE;
            var held = new ItemStack(item);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            test.assertTrue(held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false))).consumesAction(),
                    "Normal block placement failed");
        }
        var worker = resident(test, center);
        var other = resident(test, center.south(2));
        worker.setHomeVillage(town.id);
        other.setHomeVillage(town.id);
        // Claim the two adjacent jobs outside the villagers' scheduler to verify reservation and reassignment.
        var first = new NpcEmergency(worker);
        var second = new NpcEmergency(other);
        worker.setNoAi(true);
        other.setNoAi(true);
        test.startSequence().thenIdle(30).thenExecute(() -> {
            test.assertTrue(first.begin(level, town::protects, town.id), "Interior floor placement never became a job");
            test.assertTrue(!second.begin(level, town::protects, town.id), "An adjacent obstruction drew a second worker");
            first.stop();
            worker.setNoAi(false);
            other.setNoAi(false);
            level.setBlockAndUpdate(tntPos, Blocks.TNT.defaultBlockState());
        }).thenWaitUntil(() -> {
            test.assertTrue(level.isEmptyBlock(tntPos), "The resident did not disarm unlit TNT");
        }).thenWaitUntil(() -> {
            test.assertTrue(level.isEmptyBlock(firstBlock) && level.isEmptyBlock(nextBlock),
                    "The residents did not clear added blocks from the interior floor");
            test.assertTrue(level.getBlockState(intactBlock).is(Blocks.IRON_BLOCK), "The residents broke the iron limit");
        }).thenExecute(() -> {
            var blast = new PrimedTnt(level, worker.getX(), worker.getY(), worker.getZ(), null);
            blast.setFuse(75);
            blast.setNoGravity(true);
            blast.setDeltaMovement(Vec3.ZERO);
            var origin = worker.position();
            level.addFreshEntity(blast);
            test.runAfterDelay(12, () -> test.assertTrue(worker.position().distanceToSqr(origin) > 1.0,
                    "The villager did not immediately move away from a live fuse"));
            test.runAfterDelay(22, blast::discard);
        }).thenIdle(24).thenSucceed();
    }

    private static HandEntity resident(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        var hand = (HandEntity) EntityType.VILLAGER.create(level);
        hand.setPos(Vec3.atBottomCenterOf(pos));
        hand.setProfession(BandData.Profession.HAULER);
        level.addFreshEntity(hand);
        return hand;
    }
}
