package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
enum Resonance {
    LENS("amber_refractor", 70, 0xffb347),
    WARD("nickel_halo", 120, 0x55e6ba),
    BELL("glyph_bell", 96, 0xc692ff),
    SEAL("echo_seal", 100, 0x84dcff);

    static final String CAST = "AstraResonanceCast";
    static final String WARD_UNTIL = "AstraHaloExpiry";
    final RegistryObject<Item> item;
    final int cooldown;
    final DustParticleOptions dust;

    Resonance(String id, int cooldown, int rgb) {
        this.cooldown = cooldown;
        dust = new DustParticleOptions(Vec3.fromRGB24(rgb).toVector3f(), 1.1f);
        item = DeepVenus.ITEMS.register(id, () -> new Focus(this));
    }

    static final class Focus extends Item {
        final Resonance spell;
        Focus(Resonance spell) {
            super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
            this.spell = spell;
        }

        @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines,
                                              net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId()+".hint")
                    .withStyle(net.minecraft.ChatFormatting.AQUA));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack held = player.getItemInHand(hand);
            if (level instanceof ServerLevel server) {
                if (player.isSpectator() || busy(player)) return InteractionResultHolder.fail(held);
                Vec3 aim = player.getLookAngle();
                var target = server.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(14),
                        entity -> entity instanceof Enemy && entity.isAlive() && player.hasLineOfSight(entity)
                                && entity.getEyePosition().subtract(player.getEyePosition()).normalize().dot(aim) > .90
                                && player.distanceToSqr(entity) <= 196 && !player.isAlliedTo(entity))
                        .stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
                if (spell != WARD && target == null) {
                    player.displayClientMessage(Component.translatable("well.immersiveastra.aim"), true);
                    return InteractionResultHolder.fail(held);
                }
                spell.cast(server, player, target == null ? player : target);
                player.getCooldowns().addCooldown(this, spell.cooldown);
            }
            return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
        }
    }

    static boolean busy(LivingEntity caster) { return caster.getPersistentData().contains(CAST); }

    static boolean castHeld(Mob caster) {
        if (!(caster.level() instanceof ServerLevel server) || !(caster.getMainHandItem().getItem() instanceof Focus focus)
                || caster.getTarget() == null || !caster.hasLineOfSight(caster.getTarget())
                || caster.distanceToSqr(caster.getTarget()) > 196 || busy(caster)) return false;
        focus.spell.cast(server, caster, caster.getTarget());
        caster.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    void cast(ServerLevel level, LivingEntity caster, LivingEntity target) {
        CompoundTag cast = new CompoundTag();
        cast.putString("Spell", name());
        cast.putUUID("Target", target.getUUID());
        cast.putLong("Start", level.getGameTime());
        cast.putString("World", level.dimension().location().toString());
        putPoint(cast, "Aim", target.position());
        putPoint(cast, "Source", caster.getEyePosition());
        caster.getPersistentData().put(CAST, cast);
        level.playSound(null, caster.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1, .7f + ordinal() * .23f);
        if (this == WARD) caster.getPersistentData().putLong(WARD_UNTIL, level.getGameTime() + 80);
        if (this == BELL) VenusActor.attractListeners(level, caster.blockPosition());
    }

    private static void putPoint(CompoundTag tag, String key, Vec3 point) {
        tag.putDouble(key+"X", point.x);
        tag.putDouble(key+"Y", point.y);
        tag.putDouble(key+"Z", point.z);
    }

    private static Vec3 point(CompoundTag tag, String key) {
        return new Vec3(tag.getDouble(key+"X"), tag.getDouble(key+"Y"), tag.getDouble(key+"Z"));
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity caster = event.getEntity();
        if (!(caster.level() instanceof ServerLevel level) || !(caster instanceof VenusActor || caster instanceof TempleHorror || caster instanceof VenusResident
                || caster instanceof Player)) return;
        var data = caster.getPersistentData();
        if (data.contains(WARD_UNTIL)) {
            if (data.getLong(WARD_UNTIL) <= level.getGameTime()) data.remove(WARD_UNTIL);
            else if (caster.tickCount % 5 == 0) ring(level, caster.position().add(0, 1, 0), 1.1, WARD.dust);
        }
        if (!data.contains(CAST)) return;
        var cast = data.getCompound(CAST);
        long elapsed = level.getGameTime() - cast.getLong("Start");
        if (elapsed < 0 || elapsed > 45 || !caster.isAlive() || !cast.hasUUID("Target")
                || !level.dimension().location().toString().equals(cast.getString("World"))
                || !(level.getEntity(cast.getUUID("Target")) instanceof LivingEntity target)
                || !target.isAlive() || target.isSpectator() || caster.distanceToSqr(target) > 324
                || !caster.hasLineOfSight(target) || (caster instanceof VenusResident r
                && (r.isTrading() || r.isSleeping() || r.getHealth() <= r.getMaxHealth() * .35f))
                || (caster instanceof Mob m && m.getTarget() != target && caster != target)) {
            data.remove(CAST);
            return;
        }
        Resonance spell;
        try { spell = valueOf(cast.getString("Spell")); }
        catch (IllegalArgumentException invalid) { data.remove(CAST); return; }
        if (spell.advance(level, caster, target, cast, (int)elapsed)) data.remove(CAST);
    }

    private boolean advance(ServerLevel level, LivingEntity caster, LivingEntity target, CompoundTag cast, int age) {
        if (this == WARD) return true;
        Vec3 aim = point(cast, "Aim");
        Vec3 source = point(cast, "Source");
        if (this == BELL) {
            Vec3 across = aim.subtract(source).multiply(1,0,1).normalize().yRot(1.5708f);
            for (int i = 0; i < 3; i++) {
                int fire = 18 + i * 9;
                Vec3 center = aim.add(across.scale((i == 0 ? 0 : i == 1 ? -1 : 1) * 2.25)).add(0,.15,0);
                if (age < fire && age % 4 == 0) ring(level, center, 1.25, dust);
                if (age == fire) {
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z, 28, .65, .6, .65, .04);
                    if (target.position().distanceToSqr(center) < 2.25) impact(level, caster, target, 6);
                }
            }
            return age >= 36;
        }
        if (this == SEAL && age > 14 && age % 3 == 0) {
            ring(level, source.add(0,-.9,0), .42, dust);
            level.sendParticles(ParticleTypes.SOUL, source.x, source.y, source.z, 3, .2, .35, .2, .01);
        }
        int fire = this == LENS ? 14 : age <= 16 ? 16 : 34;
        if (age < fire && age % 3 == 0) ring(level, aim.add(0,.2,0), .83, dust);
        if (age == fire) {
            Vec3 origin = age > 16 ? source : caster.getEyePosition();
            for (int i = 0; i <= 18; i++) {
                Vec3 p = origin.lerp(aim.add(0, .65, 0), i / 18.0);
                level.sendParticles(dust, p.x, p.y, p.z, 1, 0,0,0,0);
            }
            if (target.position().distanceToSqr(aim) < 3.24) {
                if (this == LENS) {
                    target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100));
                    if (target instanceof VenusActor actor) actor.reveal();
                }
                impact(level, caster, target, age > 16 ? 3 : 5);
            }
        }
        return age >= (this == LENS ? 14 : 34);
    }

    static void impact(ServerLevel level, LivingEntity caster, LivingEntity target, float amount) {
        var guard = level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(3),
                ally -> ally.getPersistentData().getLong(WARD_UNTIL) > level.getGameTime()
                        && (ally == target || ally.isAlliedTo(target) || (ally instanceof VenusActor a && a.kind.friendly()
                        && (target instanceof VenusResident || target instanceof Player))));
        if (!guard.isEmpty()) {
            guard.get(0).getPersistentData().remove(WARD_UNTIL);
            level.playSound(null, target.blockPosition(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.NEUTRAL, 1, .6f);
            return;
        }
        target.hurt(level.damageSources().indirectMagic(caster, caster), amount);
    }

    static void ring(ServerLevel level, Vec3 center, double radius, DustParticleOptions color) {
        for (int i = 0; i < 18; i++) {
            double angle = Math.PI * i / 9;
            level.sendParticles(color, center.x + radius * Math.cos(angle), center.y,
                    center.z + radius * Math.sin(angle), 1, 0, 0, 0, 0);
        }
    }
}
