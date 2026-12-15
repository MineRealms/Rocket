package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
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
                floor.getZ() - 4, floor.getX() + 4, floor.getY() + 4, floor.getZ() + 4)));
        var hole = floor.east(2).above();
        level.setBlockAndUpdate(hole.north(), Blocks.CUT_SANDSTONE.defaultBlockState());
        level.setBlockAndUpdate(hole.south(), Blocks.CUT_SANDSTONE.defaultBlockState());
        var resident = resident(test, floor);
        resident.setHomeVillage(town.id);
        level.setBlockAndUpdate(hole, Blocks.GLASS.defaultBlockState());
        var damage = new VillageRules.MiningAttempt(level, Blocks.GLASS.defaultBlockState(), null);
        level.removeBlock(hole, false);
        damage.finish(hole, true);
        test.startSequence().thenIdle(65).thenExecute(() -> {
            test.assertTrue(level.isEmptyBlock(hole), "The repair created building material from nothing");
            resident.getInventory().addItem(new ItemStack(Items.GLASS));
        }).thenWaitUntil(() -> {
            test.assertTrue(level.getBlockState(hole).is(Blocks.GLASS), "The house opening was not repaired");
            test.assertTrue(resident.getInventory().countItem(Items.GLASS) == 0, "The repair did not spend its material");
        }).thenSucceed();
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
