package cn.minerealms.astracivilization.mixin;

import cn.minerealms.astracivilization.bandfolk.ZombieRaidGoal;
import cn.minerealms.astracivilization.bandfolk.HandEntity;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RemoveBlockGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Zombie.class, remap = false)
abstract class BandfolkZombieMixin extends Monster {
    @Unique private static final net.minecraft.resources.ResourceLocation BAND_FOLK_CHASE_SPEED =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("bandfolk", "chase_speed");
    @Unique private boolean bandfolk$chasing;
    @Unique private boolean bandfolk$chasingAsBaby;
    @Unique private ZombieRaidGoal bandfolk$raidGoal;

    protected BandfolkZombieMixin(EntityType<? extends Monster> type, Level level) { super(type, level); }

    @Inject(method = "<init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V",
            at = @At("TAIL"), remap = false)
    private void bandfolk$registerRaidGoal(EntityType<? extends Zombie> type, Level level, CallbackInfo callback) {
        // Subclasses may register their own goals without calling Zombie.registerGoals.
        if (level.isClientSide || (Object)this instanceof ZombifiedPiglin) return;
        goalSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).filter(RemoveBlockGoal.class::isInstance)
                .toList().forEach(goalSelector::removeGoal);
        bandfolk$raidGoal = new ZombieRaidGoal((Zombie)(Object)this);
        goalSelector.addGoal(0, bandfolk$raidGoal);
    }

    @Inject(method = {"setCanBreakDoors", "m_34336_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void bandfolk$keepDoorsIntact(boolean enabled, CallbackInfo callback) {
        if (enabled && !((Object)this instanceof ZombifiedPiglin)) callback.cancel();
    }

    @Inject(method = {"wantsToPickUp", "m_7243_"}, at = @At("HEAD"), cancellable = true, remap = false)
    private void bandfolk$pickUpOnlyUsableGear(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if ((Object)this instanceof ZombifiedPiglin || (Object)this instanceof Drowned && stack.is(Items.NAUTILUS_SHELL))
            return;
        if (!HandEntity.isCombatGear(stack) || !canReplaceCurrentItem(stack, getItemBySlot(getEquipmentSlotForItem(stack))))
            callback.setReturnValue(false);
    }

    @Inject(method = {"aiStep", "m_8107_"}, at = @At("HEAD"), remap = false)
    private void bandfolk$equipAndSprint(CallbackInfo callback) {
        if (level().isClientSide || (Object)this instanceof ZombifiedPiglin || isNoAi()) return;
        if (bandfolk$raidGoal != null) bandfolk$raidGoal.trackTarget();
        if (!canPickUpLoot()) setCanPickUpLoot(true);
        var target = getTarget();
        boolean chasing = target != null && target.isAlive() && !isInWaterOrBubble() && !isPassenger();
        boolean baby = isBaby();
        if (chasing == bandfolk$chasing && (!chasing || baby == bandfolk$chasingAsBaby)) return;
        bandfolk$chasing = chasing;
        bandfolk$chasingAsBaby = baby;
        setSprinting(chasing);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        speed.removeModifier(BAND_FOLK_CHASE_SPEED);
        // Ground movement uses the mob's speed as both its acceleration scale and its forward input.
        if (chasing) speed.addTransientModifier(new AttributeModifier(BAND_FOLK_CHASE_SPEED,
                baby ? -0.20 : 0.20, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    @Inject(method = {"aiStep", "m_8107_"}, at = @At("TAIL"), remap = false)
    private void bandfolk$trampleCrops(CallbackInfo callback) {
        if (level() instanceof ServerLevel level && !((Object)this instanceof ZombifiedPiglin)
                && !isNoAi() && isAlive() && onGround() && (tickCount + getId()) % 3 == 0)
            ZombieRaidGoal.trampleCrop((Zombie)(Object)this, level);
    }
}
