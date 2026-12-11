package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

final class RebelEntity extends Monster {
    RebelEntity(EntityType<? extends RebelEntity> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.MOVEMENT_SPEED, 0.29)
                .add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, HandEntity.class, true,
                candidate -> candidate instanceof HandEntity resident && resident.isBandfolk()));
    }

    static void archiveOpened(ServerLevel level, BlockPos pos, ServerPlayer player) {
        if (player.isSpectator() || player.isCreative()) return;
        if (!(level.getBlockEntity(pos) instanceof Nameable cabinet) || !cabinet.hasCustomName()
                || !(cabinet.getCustomName().getContents() instanceof TranslatableContents name)
                || !name.getKey().equals("outpost.bandfolk.archive")) return;
        var defenders = level.getEntitiesOfClass(RebelEntity.class, new AABB(pos).inflate(18, 8, 18), RebelEntity::isAlive);
        if (defenders.isEmpty()) return;
        defenders.forEach(rebel -> rebel.setTarget(player));
        player.displayClientMessage(Component.translatable("outpost.bandfolk.archive_alarm"), true);
    }
}
