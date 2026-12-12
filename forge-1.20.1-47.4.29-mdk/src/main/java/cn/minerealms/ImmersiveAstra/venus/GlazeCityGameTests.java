package cn.minerealms.ImmersiveAstra.venus;

import static cn.minerealms.ImmersiveAstra.venus.VenusGlazeworks.*;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class GlazeCityGameTests {
    private static void use(GameTestHelper test, Player player, BlockPos pos) {
        var level = test.getLevel();
        player.setPos(Vec3.atBottomCenterOf(pos.south()));
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    @GameTest(template = "venus_glaze_hall", batch = "venus_glaze")
    public static void twoOrdersWitnessTheVigil(GameTestHelper test) {
        var level = test.getLevel();
        // GameTest's structure block occupies Y=0. The three altars are at template Y=2.
        var amber = test.absolutePos(new BlockPos(5, 3, 28));
        var jade = test.absolutePos(new BlockPos(51, 3, 28));
        var vigil = test.absolutePos(new BlockPos(28, 3, 5));
        test.assertTrue(level.getBlockState(amber).is(AMBER.get()) && level.getBlockState(jade).is(JADE.get())
                && level.getBlockState(vigil).is(VIGIL.get()), "The three sanctuary altars must be accessible");
        // The hall spans 57 blocks. Its eastern patrols and northern chamber can become
        // visible a tick later than the central residents. Never repeat a paid altar action.
        test.startSequence().thenWaitUntil(() -> {
            test.assertEntityPresent(VenusContent.RESIDENT.get());
            test.assertEntityPresent(DeepVenus.Kind.LIGHT_GATHERER.type.get());
            test.assertEntityPresent(DeepVenus.Kind.WELL_PATROL.type.get());
            var foes = level.getEntitiesOfClass(TempleHorror.class, new AABB(vigil).inflate(8));
            test.assertTrue(foes.size() == 4, "Missing vigil chamber hostiles");
        }).thenExecute(() -> witnessVigil(test, amber, jade, vigil)).thenSucceed();
    }

    private static void witnessVigil(GameTestHelper test, BlockPos amber, BlockPos jade, BlockPos vigil) {
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        var hand = InteractionHand.MAIN_HAND;
        var foes = level.getEntitiesOfClass(TempleHorror.class, new AABB(vigil).inflate(8));
        player.setItemInHand(hand, new ItemStack(GLASS.get()));
        use(test, player, amber);
        test.assertTrue(player.getMainHandItem().isEmpty(), "The amber altar waived its glass cost");
        player.setItemInHand(hand, new ItemStack(CINDER.get()));
        Resonator.trade(level, player, hand, DeepVenus.Kind.WELL_PATROL, null);
        test.assertTrue(player.getMainHandItem().is(CINDER.get()), "Wrong order took payment");
        Resonator.trade(level, player, hand, DeepVenus.Kind.LIGHT_GATHERER, null);
        test.assertTrue(player.hasEffect(MobEffects.NIGHT_VISION), "No amber blessing");
        player.setItemInHand(hand, new ItemStack(GLASS.get()));
        use(test, player, jade);
        player.setItemInHand(hand, new ItemStack(CINDER.get()));
        Resonator.trade(level, player, hand, DeepVenus.Kind.WELL_PATROL, null);
        test.assertTrue(player.hasEffect(MobEffects.DAMAGE_RESISTANCE), "No watch blessing");
        player.setItemInHand(hand, new ItemStack(DeepVenus.PASS.get()));
        use(test, player, vigil);
        test.assertTrue(player.getInventory().countItem(LAMP.get().asItem()) == 0, "Awarded prize during encounter");
        foes.forEach(TempleHorror::discard);
        use(test, player, vigil);
        use(test, player, vigil);
        test.assertTrue(player.getInventory().countItem(LAMP.get().asItem()) == 8
                && player.getMainHandItem().is(DeepVenus.PASS.get()), "Missing or duplicate vigil prize, or lost pass");
    }

    @GameTest(template = "venus_underground_base")
    public static void venusCeramicsRequireHeatAndACompleteBase(GameTestHelper test) {
        var level = test.getLevel();
        var offers = VenusTradeData.offers().stream().filter(o -> o.getResult().is(FRIT.get())).toList();
        test.assertTrue(offers.size() == 3, "Expected three imported glaze supplies");
        var voucher = offers.stream().filter(o -> o.getBaseCostA().is(VenusContent.EXCHANGE_VOUCHER.get()))
                .findFirst().orElseThrow();
        test.assertTrue(voucher.take(new ItemStack(VenusContent.EXCHANGE_VOUCHER.get()), ItemStack.EMPTY)
                && voucher.getResult().getCount() == 2, "Voucher exchange failed");
        var player = test.makeMockSurvivalPlayer();
        var pos = test.absolutePos(new BlockPos(6, 2, 10));
        level.setBlockAndUpdate(pos, KILN.get().defaultBlockState());
        for (var side : Direction.Plane.HORIZONTAL)
            level.setBlockAndUpdate(pos.below().relative(side), FLUE.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, voucher.assemble());
        use(test, player, pos);
        test.assertTrue(player.getMainHandItem().getCount() == 2, "Kiln outside Venus ran without heat");
        level.setBlockAndUpdate(pos.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
        use(test, player, pos);
        level.removeBlock(pos.below().east(), false);
        level.getBlockState(pos).tick(level, pos, level.random);
        test.assertTrue(level.getBlockState(pos).getValue(Kiln.STAGE) == 1
                && player.getMainHandItem().getCount() == 1, "Bad charge or no pause after flue damage");
        level.setBlockAndUpdate(pos.below().east(), FLUE.get().defaultBlockState());
        use(test, player, pos);
        level.getBlockState(pos).tick(level, pos, level.random);
        level.getBlockState(pos).tick(level, pos, level.random);
        test.assertTrue(level.getBlockState(pos).getAnalogOutputSignal(level, pos) == 15, "Ready signal missing");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DeepVenus.PASS.get()));
        use(test, player, pos);
        use(test, player, pos);
        test.assertTrue(player.getInventory().countItem(GLASS.get()) == 1
                && player.getInventory().countItem(INLAY.get().asItem()) == 1, "Duplicate or lost firing result");
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void wellSounderSkipsClearedAnchors(GameTestHelper test) {
        var level = test.getLevel();
        var base = test.absolutePos(new BlockPos(8, 4, 7));
        var pos = new BlockPos((base.getX() & ~15) + 8, base.getY(), (base.getZ() & ~15) + 8);
        var other = pos.above(2);
        var saved = List.of(level.getBlockState(pos), level.getBlockState(other));
        try {
            level.setBlockAndUpdate(pos, DeepVenus.SURVEY.get().defaultBlockState().setValue(Resonator.CLEARED, true));
            level.setBlockAndUpdate(other, DeepVenus.CHOIR.get().defaultBlockState());
            var all = WellProbe.nearest(level, pos, false);
            var fresh = WellProbe.nearest(level, pos, true);
            test.assertTrue(all != null && all.pos().equals(pos) && fresh != null && fresh.pos().equals(other),
                    "Sounder returned the wrong well");
        } finally {
            level.setBlockAndUpdate(pos, saved.get(0));
            level.setBlockAndUpdate(other, saved.get(1));
        }
        test.succeed();
    }

    private GlazeCityGameTests() {}
}
