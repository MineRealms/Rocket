package cn.minerealms.ImmersiveAstra.environment.terrain;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class TerrainEngineeringTests {
    @GameTest(template = "terrain_works_lab")
    public static void earthworkConservesMaterialsAcrossResume(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = survivalPlayer(helper);
        var test = new TerrainData();
        helper.setBlock(1, 1, 1, Blocks.DIRT);
        helper.setBlock(2, 1, 1, Blocks.DIRT);
        helper.setBlock(2, 2, 1, Blocks.DIRT);
        helper.setBlock(3, 0, 1, Blocks.DIRT);
        var first = helper.absolutePos(new BlockPos(1, 1, 1));
        var second = helper.absolutePos(new BlockPos(3, 1, 1));
        var area = new TerrainSelection(level.dimension(), first, second);
        var plan = TerrainPlan.survey(level, test, player, area, TerrainPlan.Mode.GRADE);
        helper.assertTrue(plan != null && plan.changes().size() == 2 && plan.required() == 1,
                "a rectangular grade should plan one cut and one fill");

        var work = new TerrainData.Work(area, plan.mode(), plan.changes());
        helper.assertTrue(!test.advance(player, work) && work.index == 0, "a cut should wait for its first work cell");
        player.getInventory().add(new ItemStack(TerrainEngineering.POWER_CELL.get()));
        helper.assertTrue(test.advance(player, work) && work.successful == 1, "first cut should complete");
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(2, 2, 1));
        helper.assertTrue(player.getInventory().countItem(TerrainEngineering.POWER_CELL.get()) == 0, "one work cell should debit");

        var persisted = TerrainData.Work.load(work.save());
        helper.assertTrue(persisted != null && persisted.index == 1 && persisted.successful == 1, "saved job must resume at the first unfinished operation");
        var stock = test.save(new CompoundTag()).getList("Material", Tag.TAG_COMPOUND).getCompound(0)
                .getList("Items", Tag.TAG_COMPOUND);
        var dirt = ItemStack.of(stock.getCompound(0));
        helper.assertTrue(dirt.is(Items.DIRT) && dirt.getCount() == 1, "excavated dirt must be persisted as reusable material");
        player.getInventory().add(dirt);
        helper.assertTrue(test.advance(player, persisted) && persisted.successful == 2, "resume should fill using real material and the paid cell");
        helper.assertBlockPresent(Blocks.DIRT, new BlockPos(3, 1, 1));
        helper.assertTrue(player.getInventory().countItem(Items.DIRT) == 0, "exactly the fill input should be used");
        helper.succeed();
    }

    @GameTest(template = "terrain_works_lab")
    public static void actualRoadChannelAndRestoration(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = survivalPlayer(helper);
        var test = new TerrainData();
        for (int x = 1; x <= 4; x++) {
            helper.setBlock(x, 0, 2, Blocks.DIRT);
            helper.setBlock(x, 1, 2, Blocks.DIRT);
        }
        helper.setBlock(4, 2, 2, Blocks.OAK_PLANKS);
        var roofed = helper.absolutePos(new BlockPos(4, 1, 2));
        test.trackPlacement(level, roofed, Blocks.DIRT.defaultBlockState());
        var owner = player.getInventory();
        owner.add(new ItemStack(TerrainEngineering.POWER_CELL.get(), 3));
        owner.add(new ItemStack(TerrainEngineering.ROAD_ITEM.get()));
        owner.add(new ItemStack(TerrainEngineering.SOIL_MIX.get()));
        apply(helper, test, player, 1, TerrainPlan.Mode.ROAD);
        apply(helper, test, player, 2, TerrainPlan.Mode.CANAL);
        apply(helper, test, player, 3, TerrainPlan.Mode.RESTORE);
        helper.assertBlockPresent(TerrainEngineering.ROAD.get(), new BlockPos(1, 1, 2));
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(2, 1, 2));
        helper.assertBlockPresent(Blocks.DIRT, new BlockPos(2, 0, 2));
        helper.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(3, 1, 2));
        var selection = new TerrainSelection(level.dimension(), roofed, roofed);
        var excluded = TerrainPlan.survey(level, test, player, selection, TerrainPlan.Mode.RESTORE);
        helper.assertTrue(excluded != null && excluded.changes().isEmpty(), "roof and player edits must not be overwritten");
        helper.assertTrue(owner.countItem(TerrainEngineering.ROAD_ITEM.get()) == 0 && owner.countItem(TerrainEngineering.SOIL_MIX.get()) == 0
                && owner.countItem(TerrainEngineering.POWER_CELL.get()) == 0, "phase recipes must not duplicate work inputs");
        helper.succeed();
    }

    @GameTest(template = "terrain_works_lab")
    public static void placeProtectionRetainsBlockAndFunds(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = survivalPlayer(helper);
        var test = new TerrainData();
        var relative = new BlockPos(2, 1, 2);
        helper.setBlock(relative, Blocks.DIRT);
        var pos = helper.absolutePos(relative);
        var area = new TerrainSelection(level.dimension(), pos, pos);
        var plan = TerrainPlan.survey(level, test, player, area, TerrainPlan.Mode.ROAD);
        helper.assertTrue(plan != null && plan.changes().size() == 1, "preflight should see a workable natural surface");
        player.getInventory().add(new ItemStack(TerrainEngineering.ROAD_ITEM.get()));
        player.getInventory().add(new ItemStack(TerrainEngineering.POWER_CELL.get()));
        var blocker = new DenyPlace(pos);
        MinecraftForge.EVENT_BUS.register(blocker);
        try {
            var work = new TerrainData.Work(area, plan.mode(), plan.changes());
            helper.assertTrue(test.advance(player, work) && work.successful == 0 && work.skipped == 1,
                    "permission denial must skip the operation");
            helper.assertBlockPresent(Blocks.DIRT, relative);
            var refunds = test.save(new CompoundTag()).getList("Material", Tag.TAG_COMPOUND).getCompound(0)
                    .getList("Items", Tag.TAG_COMPOUND);
            helper.assertTrue(refunds.size() == 2, "both construction material and cell must be recoverable");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(blocker);
        }
        helper.succeed();
    }

    private static ServerPlayer survivalPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "terrain-test"));
        player.moveTo(helper.absolutePos(new BlockPos(0, 2, 0)), 0, 0);
        return player;
    }

    private static void apply(GameTestHelper helper, TerrainData data, ServerPlayer player, int x, TerrainPlan.Mode mode) {
        var pos = helper.absolutePos(new BlockPos(x, 1, 2));
        var area = new TerrainSelection(helper.getLevel().dimension(), pos, pos);
        var plan = TerrainPlan.survey(helper.getLevel(), data, player, area, mode);
        helper.assertTrue(plan != null && plan.changes().size() == 1, "exactly one surface change should be planned for " + mode);
        var work = new TerrainData.Work(area, mode, plan.changes());
        helper.assertTrue(data.advance(player, work) && work.successful == 1, "actual terrain edit should succeed for " + mode);
    }

    public record DenyPlace(BlockPos pos) {
        @SubscribeEvent public void deny(BlockEvent.EntityPlaceEvent event) {
            if (event.getPos().equals(pos)) event.setCanceled(true);
        }
    }
}
