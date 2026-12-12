package cn.minerealms.ImmersiveAstra.frontier.mercury;

import static cn.minerealms.ImmersiveAstra.frontier.mercury.MercuryFrontier.*;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class MercuryGameTests {
    @GameTest(template = "mercury_solar_dispatch")
    public static void mercuryClerksBarterAndSurvive(GameTestHelper test) {
        for (String tag : List.of("ignore_oxygen", "ignore_temperature")) {
            var key = TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse("gcyr:" + tag));
            for (var type : List.of(CLERK, DRILL, BEETLE, SPIDER))
                test.assertTrue(type.get().is(key), "Missing Mercury exemption " + tag + " " + type.getId());
        }
        var box = new AABB(test.absolutePos(BlockPos.ZERO), test.absolutePos(new BlockPos(17, 15, 17)));
        var list = test.getLevel().getEntities(CLERK.get(), box, DeltaMob::isAlive);
        test.assertTrue(list.size() == 2, "Dispatch must have two clerks");
        var clerk = list.get(0);
        var player = test.makeMockSurvivalPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BASALT, 3));
        clerk.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getInventory().countItem(Items.BASALT) == 3, "Short payment was consumed");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BASALT, 4));
        clerk.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getInventory().countItem(FERRULE.get()) == 1 && player.getInventory().countItem(Items.BASALT) == 0,
                "Exchange took wrong amount");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SAMPLE.get()));
        clerk.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getInventory().countItem(TILE.get().asItem()) == 4, "Polished tile exchange failed");
        test.succeed();
    }

    @GameTest(template = "mercury_sorting_yard")
    public static void mercuryMachineRejectsWrongWorldAndFullOutput(GameTestHelper test) {
        test.assertBlockPresent(SORTER.get(), 12, 3, 10);
        test.assertBlockPresent(FIN.get(), 9, 3, 10);
        test.assertBlockPresent(FIN.get(), 15, 3, 10);
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(12, 3, 10));
        var drills = level.getEntities(DRILL.get(), new AABB(pos).inflate(12, 5, 12), DeltaMob::isAlive);
        test.assertTrue(drills.size() == 1 && !drills.get(0).serviced(), "Expected one runaway drill");
        var player = test.makeMockSurvivalPlayer();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FERRULE.get()));
        use(level, pos, player);
        test.assertTrue(!level.getBlockState(pos).getValue(OreSorter.LIT) && player.getMainHandItem().is(FERRULE.get()),
                "Off-world activation");
        test.assertTrue(!drills.get(0).serviced(), "Invalid attempt restored a drill");
        OreSorter.resetDrives(level, pos);
        test.assertTrue(drills.get(0).serviced(), "Reset signal missed the drill in the yard");
        var input = (BarrelBlockEntity) level.getBlockEntity(pos.south());
        var output = (BarrelBlockEntity) level.getBlockEntity(pos.north());
        input.setItem(0, new ItemStack(Items.BLACKSTONE, 4));
        for (int i = 0; i < output.getContainerSize(); i++) output.setItem(i, new ItemStack(SAMPLE.get(), 64));
        test.assertTrue(!OreSorter.batch(input, output) && input.getItem(0).getCount() == 4, "Blocked line voided feed");
        output.getItem(1).shrink(1);
        test.assertTrue(OreSorter.batch(input, output) && output.getItem(1).getCount() == 64
                && input.getItem(0).getCount() == 2, "Failed to fill final space");
        input.clearContent();
        output.clearContent();
        test.succeed();
    }

    @GameTest(template = "mercury_sorting_yard")
    public static void mercuryHeatLineResetsDrive(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(MERCURY);
        if (level == null) { test.succeed(); return; }
        var pos = new BlockPos(8, level.getMaxBuildHeight() - 16, 8);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "HeatProbe"));
        player.getAbilities().instabuild = false;
        try {
            for (int offset = -3; offset <= 3; offset++) {
                var block = offset == 0 ? SORTER : Math.abs(offset) == 3 ? FIN : BUS;
                level.setBlockAndUpdate(pos.east(offset), block.get().defaultBlockState());
            }
            for (var p : List.of(pos.north(), pos.south())) level.setBlockAndUpdate(p, Blocks.BARREL.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FERRULE.get()));
            use(level, pos, player);
            test.assertTrue(!level.getBlockState(pos).getValue(OreSorter.LIT) && player.getMainHandItem().is(FERRULE.get()), "Skipped fin interlock");
            use(level, pos.east(3), player);
            use(level, pos.west(3), player);
            use(level, pos, player);
            var state = level.getBlockState(pos);
            test.assertTrue(state.getValue(OreSorter.LIT), "Repair did not power sorter");
            test.assertTrue(player.getMainHandItem().isEmpty(), "Repair did not consume ferrule");
            var input = (BarrelBlockEntity) level.getBlockEntity(pos.south());
            var output = (BarrelBlockEntity) level.getBlockEntity(pos.north());
            input.setItem(0, new ItemStack(Items.BLACKSTONE, 4));
            state.tick(level, pos, level.random);
            test.assertTrue(output.getItem(0).is(SAMPLE.get()) && input.getItem(0).getCount() == 2, "No automated output");
            level.setBlockAndUpdate(pos.above(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            state.tick(level, pos, level.random);
            test.assertTrue(input.getItem(0).getCount() == 2, "Redstone shutdown ignored");
            input.clearContent();
            output.clearContent();
        } finally {
            for (int offset = -3; offset <= 3; offset++) level.removeBlock(pos.east(offset), false);
            for (var p : List.of(pos.north(), pos.south(), pos.above())) level.removeBlock(p, false);
        }
        test.succeed();
    }

    private static void use(ServerLevel level, BlockPos pos, Player player) {
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
