package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import java.util.Comparator;

final class GearItem extends Item {
    private static final TagKey<EntityType<?>> SABER = tag("saber_immune"), LASER = tag("laser_immune"),
            FROST = tag("frost_immune"), PHANTOM = tag("phantoms");
    final Gear gear;

    GearItem(Gear gear) {
        super(new Properties().stacksTo(gear.kind == Gear.Kind.BURST ? 16 : 1));
        this.gear = gear;
    }

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, Armory.id(name));
    }

    static boolean laserImmune(LivingEntity mob) { return mob.getType().is(LASER); }
    static boolean frostImmune(LivingEntity mob) { return mob.getType().is(FROST); }

    private boolean pay(Player player) {
        if (player.getCooldowns().isOnCooldown(this)) return false;
        if (gear.eu > 0 && !player.getAbilities().instabuild) {
            ItemStack stack = player.getOffhandItem();
            var cell = stack.isEmpty() ? null : GTCapabilityHelper.getElectricItem(stack);
            if (cell == null || cell.getTier() < gear.tier
                    || cell.discharge(gear.eu, cell.getTier(), true, true, true) != gear.eu
                    || cell.discharge(gear.eu, cell.getTier(), true, true, false) != gear.eu) {
                player.displayClientMessage(Component.translatable("mrarmory.cell", gear.eu), true);
                return false;
            }
        }
        player.getCooldowns().addCooldown(this, gear.cooldown);
        return true;
    }

    private static boolean enemy(Player player, LivingEntity target) {
        return target instanceof Enemy && target.isAlive() && !target.isAlliedTo(player)
                && !player.isAlliedTo(target) && player.hasLineOfSight(target);
    }

    void strike(Player player, Entity entity) {
        if (!(player instanceof ServerPlayer) || !(entity instanceof LivingEntity target)
                || !enemy(player, target) || player.distanceToSqr(target) > 25
                || player.getAttackStrengthScale(0) < .95f || !pay(player)) return;
        player.resetAttackStrengthTicker();
        hit(player, target);
    }

    private void hit(Player player, LivingEntity target) {
        if ((gear.kind == Gear.Kind.SABER && target.getType().is(SABER))
                || (gear.kind == Gear.Kind.RAY && gear.tier >= 4 && target.getType().is(LASER))) {
            player.displayClientMessage(Component.translatable("mrarmory.immune"), true);
            return;
        }
        if (!target.hurt(player.damageSources().playerAttack(player), gear.damage)) return;
        if (gear == Gear.ARC || gear == Gear.MINER || gear == Gear.SPECTRUM && player.isShiftKeyDown())
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 1));
        if (gear == Gear.AURORA || gear == Gear.SPECTRUM || gear == Gear.RING)
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100));
        if (gear == Gear.WATCH) player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 25));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || gear.closeRange() || gear.kind == Gear.Kind.STORY || gear.kind == Gear.Kind.FLIGHT)
            return InteractionResultHolder.pass(held);
        if (!(player instanceof ServerPlayer p)) return InteractionResultHolder.success(held);
        if (p.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(held);
        if (gear.kind == Gear.Kind.ORBIT) {
            if (!Armory.support(p, gear)) {
                p.displayClientMessage(Component.translatable("mrarmory.unavailable"), true);
                return InteractionResultHolder.fail(held);
            }
            p.getCooldowns().addCooldown(this, gear.cooldown);
        } else if (gear.kind == Gear.Kind.RAY) {
            Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(20));
            var target = level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1),
                    e -> enemy(p, e) && e.getBoundingBox().inflate(.12).clip(eye, end).isPresent())
                    .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
            if (target == null || !pay(p)) return InteractionResultHolder.fail(held);
            level.gameEvent(GameEvent.PROJECTILE_SHOOT, p.position(), GameEvent.Context.of(p));
            hit(p, target);
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, target.getX(), target.getEyeY(), target.getZ(),
                    8, .3, .3, .3, .04);
        } else if (pay(p)) {
            if (gear.kind == Gear.Kind.FIELD) {
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, gear == Gear.HALO ? 1 : 0));
                if (gear == Gear.HALO) p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100));
            } else if (!p.getAbilities().instabuild) held.shrink(1);
            burst(p);
        } else return InteractionResultHolder.fail(held);
        return InteractionResultHolder.consume(held);
    }

    private static boolean focus(ServerPlayer p, String mod, String path) {
        if (!Platform.loaded(mod) || p.getOffhandItem().isEmpty()) return false;
        var key = BuiltInRegistries.ITEM.getKey(p.getOffhandItem().getItem());
        return key.getNamespace().equals(mod) && key.getPath().equals(path);
    }

    private void burst(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * i / 12;
            level.sendParticles(switch (gear) {
                case COLOR -> ParticleTypes.NOTE;
                case PHASE -> ParticleTypes.PORTAL;
                case FROST -> ParticleTypes.SNOWFLAKE;
                default -> ParticleTypes.END_ROD;
            }, p.getX() + 3 * Math.cos(a), p.getY() + .8, p.getZ() + 3 * Math.sin(a), 1, 0, .1, 0, .05);
        }
        if (gear == Gear.COLOR) {
            if (focus(p, "botania", "mana_pearl")) {
                int count = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                        p.getBoundingBox().inflate(7), e -> e.isAlive() && p.hasLineOfSight(e)
                        && e.distanceToSqr(p) <= 49).size();
                p.displayClientMessage(Component.translatable("mrarmory.fauna", count), true);
            }
            return;
        }
        var nearby = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(7),
                t -> enemy(p, t) && t.distanceToSqr(p) <= 49);
        if (gear == Gear.ECHO && focus(p, "thaumcraft", "thaumometer")) {
            nearby.stream().min(Comparator.comparingDouble(t -> t.distanceToSqr(p))).ifPresent(e ->
                    p.displayClientMessage(Component.translatable("mrarmory.affinity", e.getDisplayName(),
                            e.getType().is(SABER) ? "○" : "—", e.getType().is(LASER) ? "○" : "—",
                            e.getType().is(FROST) ? "○" : "—"), true));
        }
        if (gear == Gear.PHASE && focus(p, "astralsorcery", "tome")) {
            long echoes = nearby.stream().filter(e -> e.getType().is(PHANTOM)).count();
            p.displayClientMessage(Component.translatable("mrarmory.echoes", echoes, level.getMoonPhase()), true);
        }
        for (LivingEntity e : nearby) {
            if (gear == Gear.FROST || gear == Gear.TIDE) {
                if (!e.getType().is(FROST)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 2));
            } else if (gear != Gear.PHASE || e.getType().is(PHANTOM)) {
                e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 140));
                if (gear == Gear.PHASE) e.removeEffect(MobEffects.INVISIBILITY);
            }
        }
    }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        var pos = ctx.getClickedPos();
        var block = ctx.getLevel().getBlockState(pos).getBlock();
        if (gear.kind == Gear.Kind.FLIGHT) {
            if (!block.equals(Armory.BLOCKS.get(Gear.AURORA_PAD).get()) || ctx.getHand() != InteractionHand.MAIN_HAND)
                return InteractionResult.PASS;
            if (ctx.getPlayer() instanceof ServerPlayer p) AuroraMissile.place(p, pos);
            return InteractionResult.SUCCESS;
        }
        if (block instanceof WorkshopBlock desk && desk.gear == Gear.ARCHIVE_DESK) {
            if (gear != Gear.STARFALL || ctx.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (ctx.getPlayer() instanceof ServerPlayer p) Colossus.open(p, pos);
            return InteractionResult.SUCCESS;
        }
        if (block instanceof WorkshopBlock station) {
            if (ctx.getPlayer() instanceof ServerPlayer p && ctx.getHand() == InteractionHand.MAIN_HAND) {
                if (station.gear == Gear.DUMMY && gear.damage > 0 && pay(p))
                    p.displayClientMessage(Component.translatable("mrarmory.test", gear.damage, gear.eu), true);
                else if (station.gear == Gear.BEACON) station.start(p, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (block != Blocks.LODESTONE || gear.kind != Gear.Kind.STORY || ctx.getLevel().dimension() != Level.OVERWORLD)
            return InteractionResult.PASS;
        if (ctx.getPlayer() instanceof ServerPlayer p && pay(p)) {
            var data = p.getPersistentData();
            var record = data.getCompound("PlayerPersisted");
            int stage = record.getInt("mrarmory.story");
            if ((gear == Gear.STARFALL && stage == 0) || (gear == Gear.ARCHIVE && stage == 1)) {
                record.putInt("mrarmory.story", ++stage);
                data.put("PlayerPersisted", record);
                for (int i = 0; i <= 30; i++)
                    p.serverLevel().sendParticles(ParticleTypes.END_ROD, pos.getX() - 7 + .5 * i,
                            pos.getY() + 3 + Math.sin(i * Math.PI / 30) * 5, pos.getZ() + .5, 3, .1, .1, .1, .01);
                p.sendSystemMessage(Component.translatable("mrarmory.memory." + stage));
                p.getInventory().placeItemBackInInventory(new ItemStack(stage == 1 ? Items.AMETHYST_SHARD : Items.ECHO_SHARD));
            } else p.displayClientMessage(Component.translatable("mrarmory.record", stage), true);
        }
        return InteractionResult.SUCCESS;
    }
}
