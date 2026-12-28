package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.frontier.raid.Raiders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The loader fixtures supply the actual mapped Mars structure and a survival player. */
public final class IndustrialSecurityChecks {
    private IndustrialSecurityChecks() {}

    public static void witness(GameTestHelper test, ServerPlayer owner) {
        var level = owner.serverLevel();
        var source = owner.blockPosition();
        var post = source.west(3);
        var archive = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:lunar_archive"));
        var trader = (PathfinderMob) BuiltInRegistries.ENTITY_TYPE.getOptional(
                ResourceLocation.parse("immersiveastra:mars_city_grower")).orElseThrow().create(level);
        var map = Industry.map(level);
        var cell = map.touch(source, owner.getUUID(), level.getGameTime());
        try {
            level.setBlockAndUpdate(post, archive.defaultBlockState());
            trader.moveTo(post.east(), -90, 0);
            trader.setYHeadRot(-90);
            trader.restrictTo(post, 6);
            level.addFreshEntity(trader);
            level.addNewPlayer(owner);
            for (int i = 0; i < 240; i++)
                cell.load.step(8, 2, 8, 1, 10, true, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            test.assertTrue(cell.load.relations() < 40, "The industrial sample did not disturb residents");
            level.setBlockAndUpdate(source.west().above(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(source.west(), Blocks.STONE.defaultBlockState());
            IndustrialSecurity.check(level, source, owner);
            test.assertTrue(IndustrialSecurity.surcharge(owner, "ares") == 0, "A witness saw through a wall");
            level.setBlockAndUpdate(source.west().above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(source.west(), Blocks.AIR.defaultBlockState());
            IndustrialSecurity.check(level, source, owner);
            test.assertTrue(IndustrialSecurity.surcharge(owner, "ares") == 2
                    && IndustrialSecurity.surcharge(owner, "guild") == 0, "Incorrect local trade surcharge");
            for (int i = 0; i < 420; i++)
                cell.load.step(0, 0, 0, 0, 0, true, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            test.assertTrue(IndustrialSecurity.surcharge(owner, "ares") == 0, "Trade did not recover after cleanup");
        } finally {
            trader.discard();
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            level.setBlockAndUpdate(post, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(source.west().above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(source.west(), Blocks.AIR.defaultBlockState());
            map.active.remove(cell);
            map.forget(cell);
        }
    }

    public static void outpost(java.util.function.BiConsumer<Boolean, String> check, ServerPlayer owner, BlockPos post) {
        var level = owner.serverLevel();
        var source = owner.blockPosition();
        var map = Industry.map(level);
        var sentry = Raiders.REGULAR.get().create(level);
        sentry.moveTo(post, 0, 0);
        check.accept(level.addFreshEntity(sentry), "The outpost sentry was not registered");
        var cell = map.touch(source, owner.getUUID(), level.getGameTime());
        try {
            for (int i = 0; i < 140; i++)
                cell.load.step(4, 2, 4, 1, 10, true, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            check.accept(cell.load.threat >= 60, "Sustained work failed to raise the threat");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 8));
            IndustrialSecurity.check(level, source, owner);
            check.accept(IndustrialSecurity.truce(owner) == 0, "An absent owner commissioned a patrol");
            level.addNewPlayer(owner);
            IndustrialSecurity.check(level, source, owner);
            check.accept(IndustrialSecurity.truce(owner) == 1 && owner.getMainHandItem().getCount() == 4,
                    "A live outpost failed to negotiate a truce");
            IndustrialSecurity.check(level, source, owner);
            check.accept(IndustrialSecurity.truce(owner) == 0 && owner.getMainHandItem().getCount() == 4,
                    "A duplicate patrol bypassed the truce");
            var restored = new IndustryMap();
            restored.load(map.save(new CompoundTag()));
            check.accept(restored.get(source, owner.getUUID()).nextPatrol == level.getGameTime() + 12000,
                    "The ceasefire deadline was lost on reload");
        } finally {
            sentry.discard();
            if (level.getPlayerByUUID(owner.getUUID()) == owner)
                level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            map.active.remove(cell);
            map.forget(cell);
        }
    }
}
