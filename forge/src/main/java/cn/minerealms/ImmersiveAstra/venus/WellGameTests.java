package cn.minerealms.ImmersiveAstra.venus;

import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.*;
import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.Kind.*;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class WellGameTests {
    private static void use(GameTestHelper test, Player player, BlockPos pos) {
        var level = test.getLevel();
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    @GameTest(template="venus_underground_base")
    public static void silenceTwoWells(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos center = test.absolutePos(new BlockPos(7,2,7));
        WellChamber.build(level, center, ALTAR.get());
        var player = test.makeMockSurvivalPlayer();
        player.setPos(Vec3.atBottomCenterOf(center.south(2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PASS.get()));
        level.setBlockAndUpdate(center, level.getBlockState(center).setValue(Resonator.ACTIVE, true));
        var spawn = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean old = spawn.get();
        try {
            spawn.set(true, level.getServer());
            use(test, player, center);
            use(test, player, center);
        } finally {
            spawn.set(old, level.getServer());
        }
        var actors = level.getEntities(BLIND_PRELATE.type.get(), new AABB(center).inflate(4), VenusActor::isAlive);
        test.assertTrue(actors.size()==1 && Resonator.activeCount(level, center)==3, "Duplicate or missing prelate");
        var boss = actors.get(0);
        var attack = level.damageSources().playerAttack(player);
        test.assertTrue(!boss.hurt(attack, 2), "Closed wells should prevent damage");
        use(test, player, center.west(3));
        use(test, player, center.east(3));
        use(test, player, center.north(3));
        test.assertTrue(Resonator.activeCount(level, center)==1 && Resonator.nextSpell(level, center, 0)==Resonance.BELL,
                "Final resonator should determine the last spell");
        var copy = BLIND_PRELATE.type.get().create(level);
        copy.readAdditionalSaveData(boss.saveWithoutId(new CompoundTag()));
        test.assertTrue(copy.stationedAt(center), "Lost altar binding on reload");
        test.runAfterDelay(10, () -> {
            test.assertTrue(boss.exposed() && boss.hurt(attack, 500), "The final well did not expose the boss");
            test.assertTrue(player.getInventory().countItem(SHARD.get())==1, "Missing first recovery");
            Resonator.victory(level, center, player);
            test.assertTrue(player.getInventory().countItem(SHARD.get())==1, "Duplicate shard");
            test.succeed();
        });
    }

    @GameTest(template="venus_underground_base")
    public static void wellFocusTradeAndWard(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        var pos = test.absolutePos(new BlockPos(7,2,7));
        player.setPos(Vec3.atBottomCenterOf(pos));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(VenusUnderground.CALIBRATOR.get()));
        player.addItem(new ItemStack(VenusContent.EXCHANGE_VOUCHER.get()));
        Resonator.trade(level, player, InteractionHand.MAIN_HAND, WELL_PATROL, pos);
        test.assertTrue(player.getInventory().countItem(Resonance.WARD.item.get())==1
                && player.getInventory().countItem(VenusContent.EXCHANGE_VOUCHER.get())==0, "Incorrect voucher exchange");
        var caster = SILENT_PRIEST.type.get().create(level);
        caster.moveTo(pos,0,0);
        var patrol = WELL_PATROL.type.get().create(level);
        patrol.moveTo(pos,0,0);
        level.addFreshEntity(patrol);
        float before = patrol.getHealth();
        Resonance.WARD.cast(level, patrol, patrol);
        Resonance.impact(level, caster, patrol, 5);
        test.assertTrue(patrol.getHealth()==before, "Ward missed the first pulse");
        Resonance.impact(level, caster, patrol, 5);
        test.assertTrue(patrol.getHealth()<before, "Ward absorbed multiple pulses");
        var resident = VenusContent.RESIDENT.get().create(level);
        resident.moveTo(pos,0,0);
        var focus = new ItemStack(Resonance.LENS.item.get());
        test.assertTrue(resident.wantsToPickUp(focus), "Resident ignored focus");
        resident.setItemInHand(InteractionHand.MAIN_HAND, focus);
        resident.setTarget(caster);
        test.assertTrue(Resonance.castHeld(resident) && Resonance.busy(resident), "Resident could not cast");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "venus_footing_before_magic", timeoutTicks = 130)
    public static void venusResidentDigsReachableFootingBeforeCasting(GameTestHelper test) {
        var level = test.getLevel();
        var start = new BlockPos(4, 3, 5);
        var post = test.absolutePos(start);
        for (var pos : BlockPos.betweenClosed(post.offset(-2, -1, -2), post.offset(6, -1, 2)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var base = post.east(2);
        level.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(base.above(), Blocks.DIRT.defaultBlockState());
        var resident = test.spawn(VenusContent.RESIDENT.get(), start);
        resident.restrictTo(post, 6);
        resident.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Resonance.LENS.item.get()));
        resident.setYRot(-90);
        resident.setYHeadRot(-90);
        resident.setXRot(-25);
        var monster = test.spawn(EntityType.ZOMBIE, start.offset(2, 2, 0));
        monster.setNoAi(true);
        monster.setOnGround(true);
        monster.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        test.onEachTick(() -> {
            if (resident.getTarget() == null) resident.getLookControl().setLookAt(monster, 30, 30);
            if (!level.isEmptyBlock(base.above()))
                test.assertTrue(!Resonance.busy(resident), "The resident started a spell before digging the reachable footing");
        });
        test.succeedWhen(() ->
                test.assertTrue(level.isEmptyBlock(base.above()), "The resident did not dig the reachable footing"));
    }

    @GameTest(template = "venus_underground_base", batch = "venus_resonance_echo")
    public static void echoAndInterruption(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos center = test.absolutePos(new BlockPos(7, 2, 7));
        // Both actors need the same ticking window, even when the chamber straddles a chunk border.
        test.startSequence().thenWaitUntil(() -> test.assertTrue(
                level.isPositionEntityTicking(center.east(2).south(2))
                        && level.isPositionEntityTicking(center.west(2).south(2)),
                "Waiting for both echo-test chunks to tick")).thenExecute(() -> beginEcho(test, center));
    }

    private static void beginEcho(GameTestHelper test, BlockPos center) {
        var level = test.getLevel();
        WellChamber.build(level, center, CHOIR.get());
        var caster = ECHO_GUARD.type.get().create(level);
        var target = WELL_PATROL.type.get().create(level);
        caster.moveTo(center.east(2).south(2), 0, 0);
        target.moveTo(center.west(2).south(2), 0, 0);
        caster.setNoAi(true);
        target.setNoAi(true);
        test.assertTrue(level.addFreshEntity(caster) && level.addFreshEntity(target), "Could not spawn resonance test actors");
        caster.setTarget(target);
        float initial = target.getHealth();
        test.assertTrue(Resonance.castHeld(caster), "Echo could not start");
        test.runAfterDelay(22, () -> {
            test.assertTrue(level.getEntity(caster.getUUID()) == caster && level.getEntity(target.getUUID()) == target,
                    "Resonance test actors were removed before the initial seal");
            test.assertTrue(target.getHealth() == initial - 5, "Initial seal did not deal five damage");
        });
        test.runAfterDelay(40, () -> {
            test.assertTrue(target.getHealth() == initial - 8 && !Resonance.busy(caster), "Echo not repeated exactly once");
            caster.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Resonance.BELL.item.get()));
            test.assertTrue(Resonance.castHeld(caster), "Bell could not start");
            level.setBlockAndUpdate(center.south(2).above(), TILE.get().defaultBlockState());
        });
        test.runAfterDelay(64, () -> {
            test.assertTrue(target.getHealth() == initial - 8 && !Resonance.busy(caster), "Bell hit through cover");
            test.succeed();
        });
    }

    private WellGameTests() {}
}
