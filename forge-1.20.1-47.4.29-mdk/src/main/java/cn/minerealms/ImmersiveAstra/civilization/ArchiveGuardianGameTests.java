package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class ArchiveGuardianGameTests {
    @GameTest(template = "lunar_mirror_array", rotationSteps = 1, timeoutTicks = 200)
    public static void guardianMirrorCycle(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(7, 2, 9));
        var state = level.getBlockState(pos).setValue(BlockStateProperties.LIT, true);
        level.setBlockAndUpdate(pos, state);
        var player = test.makeMockPlayer();
        var standard = new ItemStack(Civilization.STANDARD.get());
        var attack = level.damageSources().playerAttack(player);
        setMirrors(test, pos, false);
        test.assertTrue(ArchiveGuardian.activate(level, pos, state, player, standard).equals("guardian_ready"), "Ordinary inspection summoned the boss");
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, standard);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var activation = standard.getItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        test.assertTrue(activation.consumesAction(), "Sneak-use of the optical standard failed");
        test.assertTrue(ArchiveGuardian.activate(level, pos, state, player, standard).equals("guardian_active"), "Duplicate encounter permitted");
        var guardian = level.getEntities(Civilization.ARCHIVE_GUARDIAN.get(), new AABB(pos).inflate(3), mob -> true).get(0);
        test.assertTrue(!guardian.hurt(attack, 12), "Shield leaked damage");
        setMirrors(test, pos, true);
        test.runAfterDelay(10, () -> {
            test.assertTrue(guardian.isExposed() && guardian.hurt(attack, 12), "Outward mirrors did not expose the core");
            var restored = Civilization.ARCHIVE_GUARDIAN.get().create(level);
            restored.readAdditionalSaveData(guardian.saveWithoutId(new CompoundTag()));
            test.assertTrue(restored.isExposed(), "Reload lost core state");
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(!guardian.isExposed() && !guardian.hurt(attack, 12), "Shield failed to recover");
            setMirrors(test, pos, true);
        });
        test.runAfterDelay(120, () -> {
            boolean firstClear = ArchiveRecords.load(ArchiveRecords.get(level).save(new CompoundTag())).firstRecovery(pos);
            guardian.hurt(attack, 200);
            test.assertTrue(player.getInventory().countItem(firstClear ? Civilization.ARCHIVE_CHART.get() : Items.AMETHYST_SHARD) == 1,
                    "Encounter reward missing");
            var recovered = ArchiveRecords.load(ArchiveRecords.get(level).save(new CompoundTag()));
            test.assertTrue(!recovered.firstRecovery(pos) && recovered.firstRecovery(pos.above()), "Per-archive recovery was not saved");
        });
        test.runAfterDelay(150, () -> {
            setMirrors(test, pos, false);
            test.assertTrue(ArchiveGuardian.activate(level, pos, state, player, standard).equals("guardian_started"), "Rematch refused");
            setMirrors(test, pos, true);
        });
        test.runAfterDelay(160, () -> {
            var rematch = level.getEntities(Civilization.ARCHIVE_GUARDIAN.get(), new AABB(pos).inflate(3), mob -> mob.isAlive()).get(0);
            int charts = player.getInventory().countItem(Civilization.ARCHIVE_CHART.get());
            int shards = player.getInventory().countItem(Items.AMETHYST_SHARD);
            rematch.hurt(attack, 200);
            test.assertTrue(player.getInventory().countItem(Civilization.ARCHIVE_CHART.get()) == charts
                    && player.getInventory().countItem(Items.AMETHYST_SHARD) == shards + 1, "Rematch rewards were incorrect");
            test.succeed();
        });
    }

    private static void setMirrors(GameTestHelper test, BlockPos pos, boolean outward) {
        var level = test.getLevel();
        var side = level.getBlockState(pos).getValue(DialBlock.FACING).getClockWise();
        for (var ray : new Direction[]{side, side.getOpposite()}) {
            var mirror = pos.relative(ray, 3);
            level.setBlockAndUpdate(mirror, level.getBlockState(mirror).setValue(DialBlock.FACING, outward ? ray : ray.getOpposite()));
        }
    }
}
