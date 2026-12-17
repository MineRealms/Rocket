package cn.minerealms.ImmersiveAstra.frontier.raid;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** A private encounter, not a general-purpose Enemy that would attract the entire settlement. */
public final class Pursuer extends PathfinderMob {
    private static final int[] FLOOR_OFFSETS = {0, 1, -1, 2, -2};
    private ServerPlayer targetPlayer;
    private CompoundTag encounter;
    private int defense;
    private int nextStrike;

    Pursuer(EntityType<? extends Pursuer> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.ATTACK_DAMAGE, 10)
                .add(Attributes.FOLLOW_RANGE, 64).add(Attributes.MOVEMENT_SPEED, .33);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
    }

    @Nullable static Pursuer place(ServerPlayer player, CompoundTag encounter) {
        var level = player.serverLevel();
        boolean judge = encounter.getBoolean("Judge");
        var type = (judge ? Raiders.JUDGE : Raiders.ASSASSIN).get();
        var pos = ambushPosition(player, type);
        if (pos == null) return null;
        var hunter = type.create(level);
        if (hunter == null) return null;
        hunter.moveTo(pos, player.getYRot(), 0);
        hunter.targetPlayer = player;
        hunter.encounter = encounter;
        // Freeze the equipment snapshot on arrival. Swapping armour or reconnecting cannot reroll a fight.
        if (!encounter.contains("Maximum")) {
            int tier = Math.max(0, (Math.min(90, Sin.points(player)) - 30) / 10);
            float maximum = judge ? 20 + 1.5f * player.getMaxHealth() : 20 + 4 * tier;
            encounter.putFloat("Maximum", maximum);
            encounter.putFloat("Health", maximum);
            encounter.putInt("Armor", (int)Math.ceil(player.getArmorValue() * (judge ? 2.5 : 1)));
            encounter.putDouble("Attack", judge ? 15 : 10 + 5.0 * tier / 6);
        }
        hunter.defense = encounter.getInt("Armor");
        hunter.getAttribute(Attributes.ARMOR).setBaseValue(hunter.defense);
        hunter.getAttribute(Attributes.MAX_HEALTH).setBaseValue(encounter.getFloat("Maximum"));
        hunter.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(encounter.getDouble("Attack"));
        hunter.setHealth(encounter.getFloat("Health"));
        hunter.mirrorEnchantments(player, judge);
        hunter.setCustomName(type.getDescription());
        hunter.setCustomNameVisible(true);
        if (!level.addFreshEntity(hunter)) return null;
        if (level.getEntity(hunter.getUUID()) != hunter || !hunter.isAlive()) {
            hunter.discard();
            return null;
        }
        return hunter;
    }

    private void mirrorEnchantments(ServerPlayer player, boolean judge) {
        // Store only enchantment IDs and levels. Never clone the player's inventory data,
        // durability, attributes, capabilities, or any contents stored inside the item.
        if (!encounter.contains("Enchantments")) {
            var snapshot = new CompoundTag();
            for (var slot : EquipmentSlot.values()) {
                var source = player.getItemBySlot(slot);
                if (source.isEmpty()) continue;
                var enchantments = source.getAllEnchantments();
                if (enchantments.isEmpty()) continue;
                var list = new ListTag();
                enchantments.forEach((enchantment, level) -> list.add(
                        EnchantmentHelper.storeEnchantment(EnchantmentHelper.getEnchantmentId(enchantment), level)));
                snapshot.put(slot.getName(), list);
            }
            encounter.put("Enchantments", snapshot);
        }
        var snapshot = encounter.getCompound("Enchantments");
        for (var slot : EquipmentSlot.values()) {
            if (slot != EquipmentSlot.MAINHAND && !snapshot.contains(slot.getName())) continue;
            var carrier = new ItemStack(switch (slot) {
                case MAINHAND -> judge ? Items.NETHERITE_AXE : Items.NETHERITE_SWORD;
                case OFFHAND -> Items.SHIELD;
                case HEAD -> Items.NETHERITE_HELMET;
                case CHEST -> Items.NETHERITE_CHESTPLATE;
                case LEGS -> Items.NETHERITE_LEGGINGS;
                case FEET -> Items.NETHERITE_BOOTS;
            });
            var tag = carrier.getOrCreateTag();
            tag.put("AttributeModifiers", new ListTag());
            tag.putBoolean("Unbreakable", true);
            if (snapshot.contains(slot.getName())) tag.put("Enchantments", snapshot.get(slot.getName()).copy());
            setItemSlot(slot, carrier);
            setDropChance(slot, 0);
        }
    }

    // Looting must not make the enchanted carriers obtainable.
    @Override protected void dropEquipment() {}

    @Nullable private static BlockPos ambushPosition(ServerPlayer player, EntityType<Pursuer> type) {
        var level = player.serverLevel();
        var random = player.getRandom();
        double behind = Math.toRadians(player.getYRot());
        for (int i = 0; i < 32; ++i) {
            double angle = behind + (random.nextDouble() - .5) * (i < 12 ? 1.8 : 2 * Math.PI);
            int range = i < 22 ? 4 + random.nextInt(4) : 2 + random.nextInt(2);
            var column = player.blockPosition().offset((int)Math.round(Math.sin(angle) * range), 0,
                    -(int)Math.round(Math.cos(angle) * range));
            if (!level.isPositionEntityTicking(column) || !level.getWorldBorder().isWithinBounds(column)) continue;
            for (int dy : FLOOR_OFFSETS) {
                var pos = column.above(dy);
                if (!Incursions.safe(level, pos)) continue;
                var box = type.getAABB(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
                if (!level.noCollision(box) || !level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()) continue;
                var sight = new ClipContext(player.getEyePosition(), Vec3.atBottomCenterOf(pos).add(0, 1.5, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player);
                if (level.clip(sight).getType() == net.minecraft.world.phys.HitResult.Type.MISS) return pos;
            }
        }
        return null;
    }

    boolean boundTo(ServerPlayer player) { return targetPlayer == player && Sin.current(player, this); }

    private boolean engaged() {
        return targetPlayer != null && boundTo(targetPlayer) && targetPlayer.level() == level()
                && !Sin.suspended(targetPlayer);
    }

    @Override public void tick() {
        if (!level().isClientSide && isAlive() && !engaged()) {
            discard();
            return;
        }
        super.tick();
    }

    @Override public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!engaged()) return;
        if (getTarget() != targetPlayer) setTarget(targetPlayer);
        getLookControl().setLookAt(targetPlayer, 50, 40);
        double distance = distanceToSqr(targetPlayer);
        if (distance > 3.24 || !hasLineOfSight(targetPlayer)) {
            if (tickCount % 8 == 1) getNavigation().moveTo(targetPlayer, 1.15);
            return;
        }
        getNavigation().stop();
        if (tickCount >= nextStrike) {
            nextStrike = tickCount + 20;
            swing(InteractionHand.MAIN_HAND);
            doHurtTarget(targetPlayer);
        }
    }

    @Override public void setTarget(@Nullable LivingEntity target) {
        if (target == null || target == targetPlayer) super.setTarget(target);
    }

    @Override public boolean canAttack(LivingEntity target) { return target == targetPlayer && engaged(); }
    @Override public boolean doHurtTarget(Entity victim) {
        return victim == targetPlayer && engaged() && super.doHurtTarget(victim);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        // getEntity is the shooter for arrows. Traps, third parties and environmental damage are rejected.
        if (source.getEntity() != targetPlayer || !engaged()) return false;
        boolean hit = super.hurt(source, amount);
        if (hit && isAlive()) encounter.putFloat("Health", getHealth());
        return hit;
    }

    @Override public int getArmorValue() {
        return super.getArmorValue() + Math.max(0, defense - 30);
    }

    @Override protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        if (getType() != Raiders.JUDGE.get() || targetPlayer == null || source.getEntity() != targetPlayer) return;
        var drop = spawnAtLocation(new ItemStack(Items.EMERALD, 3 + random.nextInt(62)));
        if (drop != null) drop.setTarget(targetPlayer.getUUID());
    }
}
