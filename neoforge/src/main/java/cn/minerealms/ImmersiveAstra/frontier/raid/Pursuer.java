package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear;
import cn.minerealms.ImmersiveAstra.frontier.gear.SolarBeam;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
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
    private static final TagKey<DamageType> SPELLS = TagKey.create(Registries.DAMAGE_TYPE, Raiders.id("pursuit_magic"));
    private static final TagKey<EntityType<?>> SPELL_ENTITIES = TagKey.create(Registries.ENTITY_TYPE, Raiders.id("pursuit_magic"));
    private ServerPlayer targetPlayer;
    private CompoundTag encounter;
    private int defense;
    private int nextStrike, readyToAim, unseenTicks, stalledTicks, obstructedShots;
    private long nextBlink;
    private double lastDistance = Double.POSITIVE_INFINITY;
    private ItemStack blade = ItemStack.EMPTY, rifle = ItemStack.EMPTY;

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
        hunter.setAggressive(true);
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
                var enchantments = source.getAllEnchantments(registryAccess()
                        .lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT));
                if (enchantments.isEmpty()) continue;
                var list = new ListTag();
                for (var entry : enchantments.entrySet()) entry.getKey().unwrapKey().ifPresent(key -> {
                    var value = new CompoundTag();
                    value.putString("id", key.location().toString());
                    value.putInt("lvl", entry.getIntValue());
                    list.add(value);
                });
                snapshot.put(slot.getName(), list);
            }
            encounter.put("Enchantments", snapshot);
        }
        var snapshot = encounter.getCompound("Enchantments");
        for (var slot : EquipmentSlot.values()) {
            if (slot == EquipmentSlot.BODY) continue;
            if (slot != EquipmentSlot.MAINHAND && !snapshot.contains(slot.getName())) continue;
            var carrier = new ItemStack(switch (slot) {
                case MAINHAND -> judge ? Items.NETHERITE_AXE : Items.NETHERITE_SWORD;
                case OFFHAND -> Items.SHIELD;
                case HEAD -> Items.NETHERITE_HELMET;
                case CHEST -> Items.NETHERITE_CHESTPLATE;
                case LEGS -> Items.NETHERITE_LEGGINGS;
                case FEET -> Items.NETHERITE_BOOTS;
                case BODY -> throw new IllegalStateException("Body armor has no humanoid counterpart");
            });
            carrier.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
                    net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
            carrier.set(net.minecraft.core.component.DataComponents.UNBREAKABLE,
                    new net.minecraft.world.item.component.Unbreakable(false));
            var registry = registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            for (var element : snapshot.getList(slot.getName(), net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                var tag = (CompoundTag) element;
                var id = net.minecraft.resources.ResourceLocation.tryParse(tag.getString("id"));
                if (id == null) continue;
                registry.get(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ENCHANTMENT, id))
                        .ifPresent(holder -> carrier.enchant(holder, Math.clamp(tag.getInt("lvl"), 1, 255)));
            }
            setItemSlot(slot, carrier);
            setDropChance(slot, 0);
        }
        blade = getMainHandItem();
        rifle = new ItemStack(FrontierGear.LASER.get());
        // Both weapons carry the same sanitized enchantment snapshot, not the player's actual item.
        rifle.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, blade.getEnchantments());
        rifle.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
                net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
        rifle.set(net.minecraft.core.component.DataComponents.UNBREAKABLE,
                new net.minecraft.world.item.component.Unbreakable(false));
    }

    // Looting must not make the enchanted carriers obtainable.
    @Override protected void dropEquipment() {}

    @Nullable private static BlockPos ambushPosition(ServerPlayer player, EntityType<?> type) {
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
                var box = type.getDimensions().makeBoundingBox(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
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
        boolean visible = distance <= 32 * 32 && hasLineOfSight(targetPlayer);
        unseenTicks = visible ? 0 : unseenTicks + 1;
        if (distance > 32 * 32) {
            catchUp();
            return;
        }

        // When no landing spot is safe, keep navigating instead of freezing in place.
        if ((unseenTicks >= 60 || obstructedShots >= 8) && catchUp()) return;
        boolean aiming = getMainHandItem().is(FrontierGear.LASER.get());
        // Hold the current weapon in the transition band. Take a shot at a ledge or a blocked approach.
        boolean ranged = distance > 3.24 && (distance >= (aiming ? 36 : 64)
                || Math.abs(targetPlayer.getY() - getY()) > 1.8 || stalledTicks >= 40);
        if (ranged && visible) {
            if (!aiming) {
                setItemSlot(EquipmentSlot.MAINHAND, rifle);
                readyToAim = tickCount + 10;
                getNavigation().stop();
            }
            if (tickCount >= readyToAim && tickCount >= nextStrike) {
                if (SolarBeam.fireAt(targetPlayer.serverLevel(), this, targetPlayer)) {
                    getNavigation().stop();
                    obstructedShots = 0;
                    swing(InteractionHand.MAIN_HAND);
                    nextStrike = tickCount + 32;
                } else {
                    // A bystander or cover intercepted the sight line. Move instead of shooting through it.
                    obstructedShots++;
                    readyToAim = tickCount + 8;
                    findFiringPosition();
                }
            }
            return;
        }
        if (aiming) setItemSlot(EquipmentSlot.MAINHAND, blade);
        obstructedShots = 0;
        if (!visible || distance > 3.24) {
            if (distance + .25 < lastDistance) stalledTicks = 0;
            else stalledTicks++;
            lastDistance = distance;
            if (tickCount % 8 == 1) getNavigation().moveTo(targetPlayer, 1.15);
            return;
        }
        stalledTicks = 0;
        lastDistance = Double.POSITIVE_INFINITY;
        getNavigation().stop();
        if (tickCount >= nextStrike) {
            nextStrike = tickCount + 20;
            swing(InteractionHand.MAIN_HAND);
            doHurtTarget(targetPlayer);
        }
    }

    private void findFiringPosition() {
        var level = targetPlayer.serverLevel();
        var offset = targetPlayer.position().subtract(position());
        var side = new Vec3(-offset.z, 0, offset.x).normalize();
        // Test just two nearby flanks, and never choose a firing lane through another player.
        for (int sign : new int[]{1, -1}) {
            var pos = BlockPos.containing(position().add(side.scale(sign * 2.5)));
            if (!level.isPositionEntityTicking(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !Incursions.safe(level, pos)) continue;
            var feet = Vec3.atBottomCenterOf(pos);
            var box = getBoundingBox().move(feet.subtract(position()));
            if (!level.noCollision(this, box) || !level.getEntitiesOfClass(LivingEntity.class, box).isEmpty()
                    || !SolarBeam.clearShot(level, this, feet.add(0, getEyeHeight(), 0), targetPlayer)) continue;
            var path = getNavigation().createPath(pos, 0);
            if (path != null && path.canReach() && getNavigation().moveTo(path, 1.1)) return;
        }
        getNavigation().moveTo(targetPlayer, 1.1);
    }

    boolean catchUp() {
        long now = level().getGameTime();
        if (now < nextBlink || !engaged()) return false;
        nextBlink = now + 20;
        var pos = ambushPosition(targetPlayer, getType());
        if (pos == null) return false;
        getNavigation().stop();
        teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        setDeltaMovement(Vec3.ZERO);
        resetFallDistance();
        unseenTicks = stalledTicks = obstructedShots = 0;
        lastDistance = Double.POSITIVE_INFINITY;
        nextBlink = now + 60;
        nextStrike = Math.max(nextStrike, tickCount + 10);
        return true;
    }

    @Override public void setTarget(@Nullable LivingEntity target) {
        if (target == null || target == targetPlayer) super.setTarget(target);
    }

    @Override public boolean canAttack(LivingEntity target) { return target == targetPlayer && engaged(); }
    @Override public boolean doHurtTarget(Entity victim) {
        return victim == targetPlayer && engaged() && super.doHurtTarget(victim);
    }

    @Override public boolean canBeAffected(MobEffectInstance effect) {
        return effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL && super.canBeAffected(effect);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        // getEntity is the shooter for arrows. Traps, third parties and environmental damage are rejected.
        if (source.getEntity() != targetPlayer || !engaged() || source.is(SPELLS)
                || source.getDirectEntity() != null && source.getDirectEntity().getType().is(SPELL_ENTITIES)) return false;
        boolean hit = super.hurt(source, amount);
        if (hit && isAlive()) encounter.putFloat("Health", getHealth());
        return hit;
    }

    @Override public int getArmorValue() {
        return super.getArmorValue() + Math.max(0, defense - 30);
    }

    @Override protected void dropCustomDeathLoot(net.minecraft.server.level.ServerLevel level, DamageSource source, boolean recentlyHit) {
        if (getType() != Raiders.JUDGE.get() || targetPlayer == null || source.getEntity() != targetPlayer) return;
        var drop = spawnAtLocation(new ItemStack(Items.EMERALD, 3 + random.nextInt(62)));
        if (drop != null) drop.setTarget(targetPlayer.getUUID());
    }
}
