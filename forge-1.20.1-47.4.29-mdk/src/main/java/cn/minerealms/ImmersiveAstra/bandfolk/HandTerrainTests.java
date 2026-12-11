package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandTerrainTests {
    @GameTest(template = "hand_meadow")
    public static void terrainProjectsWorkWithRealBlocksAndStock(GameTestHelper test) {
        var level = test.getLevel();
        var left = test.absolutePos(new BlockPos(5, 2, 5));
        var middle = left.east();
        var right = middle.east();
        var chest = left.north(2);
        for (var pos : new BlockPos[]{left, middle, right}) level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(left.above(), Blocks.GRASS.defaultBlockState());
        level.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TerrainOwner"));
        owner.setPos(left.above().getCenter());
        var band = new BandData.Band(owner.getUUID());
        var data = BandData.get(level);
        data.add(band);
        band.strongbox = GlobalPos.of(level.dimension(), chest);
        var stock = BandService.container(level, band.strongbox);
        var worker = (HandEntity)EntityType.VILLAGER.create(level);
        worker.setPos(left.south().above().getCenter());
        var member = new BandData.Member("Planner", BandData.Profession.HAULER, BandData.TradeTheme.GEAR);
        data.addHand(band, worker.getUUID(), member);
        worker.syncBand(band, member);

        assign(test, owner, HandTerrain.Kind.WEED, left, right);
        finish(test, worker, band);
        test.assertTrue(level.getBlockState(left.above()).isAir() && level.getBlockState(chest).is(Blocks.BARREL),
                "Weeding failed or damaged the nearby strongbox");

        level.setBlockAndUpdate(middle.above(), Blocks.DIRT.defaultBlockState());
        assign(test, owner, HandTerrain.Kind.GRADE, left, right);
        finish(test, worker, band);
        test.assertTrue(level.getBlockState(middle.above()).isAir() && level.getBlockState(middle).is(Blocks.DIRT),
                "Grading did not trim excess soil to the selected height");

        level.setBlockAndUpdate(middle, Blocks.AIR.defaultBlockState());
        assign(test, owner, HandTerrain.Kind.PLATFORM, left, right);
        HandTerrain.work(level, worker, band);
        var restored = BandData.load(data.save(new CompoundTag())).owned(owner.getUUID()).project;
        test.assertTrue(restored != null && restored.kind == HandTerrain.Kind.PLATFORM && restored.cursor == 1,
                "Worksite progress was not saved");
        band.project.nextWork = 0;
        HandTerrain.work(level, worker, band);
        test.assertTrue(level.getBlockState(middle).isAir() && band.project.cursor == 1,
                "A platform was built with no materials");
        stock.setItem(0, new ItemStack(Items.COBBLESTONE, 2));
        finish(test, worker, band);
        test.assertTrue(level.getBlockState(middle).is(Blocks.COBBLESTONE)
                && stock.countItem(Items.COBBLESTONE) == 1, "Platform material was not debited exactly once");
        test.succeed();
    }

    private static void assign(GameTestHelper test, FakePlayer owner, HandTerrain.Kind kind, BlockPos first, BlockPos last) {
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(BandService.action(owner, "terrain_kind", null, kind.name()), "Could not choose a terrain job");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.SEAL.get()));
        test.assertTrue(HandTerrain.mark(owner, first) && HandTerrain.mark(owner, last)
                && BandData.get(owner.serverLevel()).owned(owner.getUUID()).project != null, "Could not mark the two worksite corners");
    }

    private static void finish(GameTestHelper test, HandEntity worker, BandData.Band band) {
        for (int attempt = 0; attempt < 16 && band.project != null; attempt++) {
            band.project.nextWork = 0;
            HandTerrain.work(test.getLevel(), worker, band);
        }
        test.assertTrue(band.project == null, "Terrain job did not finish");
    }
}
