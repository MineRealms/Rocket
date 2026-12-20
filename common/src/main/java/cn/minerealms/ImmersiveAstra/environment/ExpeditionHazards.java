package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Server-authoritative exposure outside the surveyed destinations' controlled habitats. */
final class ExpeditionHazards {
    private static final String AIR = "AstraExpeditionAir";
    private static final String FROST = "AstraExpeditionFrost";
    private static final ResourceKey<DamageType> SUFFOCATION = damage("expedition_suffocation");
    private static final ResourceKey<DamageType> FREEZING = damage("expedition_cold");
    private static final ResourceKey<DamageType> HEAT = damage("expedition_heat");
    private static final TagKey<Item> COLD_SUIT = gear("cold_protection");
    private static final TagKey<Item> HOT_SUIT = gear("heat_protection");
    private static final TagKey<Item> ORBITAL_INSULATION = gear("orbital_insulation");

    private ExpeditionHazards() {}

    static void tick(ServerPlayer player, PlanetClimate.Regime regime, boolean ambientOxygen, boolean pressurizedCabin) {
        var level = player.serverLevel();
        var eye = BlockPos.containing(player.getEyePosition());
        var local = Habitats.local(level, eye);
        var suit = player.getItemBySlot(EquipmentSlot.CHEST);
        boolean supplied = ambientOxygen || pressurizedCabin || local != null && local.breathable()
                || HabitatEquipment.oxygenProtected(player);
        if (!player.isEyeInFluid(FluidTags.WATER)) {
            if (!supplied && NativeOxygen.bubble(level, eye)) supplied = true;
            if (!supplied && LunarEVA.remainingSeconds(suit) > 0 && EvaSuitPower.charged(suit)) {
                if (player.tickCount % 20 == 0) LunarEVA.consumeAirSecond(player);
                supplied = true;
            }
            if (!supplied) supplied = NativeOxygen.suit(player);
            tickAir(player, supplied);
        }

        // Stagger exposure pulses so normal damage immunity cannot hide one hazard behind the other.
        if (player.tickCount % 10 != 0 || !player.isAlive()) return;
        boolean sheltered = pressurizedCabin || HabitatEquipment.thermalProtected(player)
                || local != null && local.temperate() && (local.active() || local.pressure() > 10);
        boolean orbital = Expeditions.isExpeditionOrbit(level);
        boolean insulated = suit.is(COLD_SUIT)
                || orbital && (suit.is(ORBITAL_INSULATION) || suit.getItem() instanceof EvaSuitItem)
                || SpaceFields.heated(level, player.blockPosition());
        boolean cold = regime == PlanetClimate.Regime.COLD && !sheltered && !insulated;
        if (cold) {
            player.getPersistentData().putBoolean(FROST, true);
            player.setTicksFrozen(Math.max(player.getTicksFrozen(), player.getTicksRequiredToFreeze()));
            if (player.tickCount % 20 == 10) hurt(player, FREEZING, 1);
        } else {
            clearFrost(player);
        }

        if (regime == PlanetClimate.Regime.HOT && !sheltered && !suit.is(HOT_SUIT)) {
            // A short flame provides the heat cue. Longer fire from lava and burning blocks is left to vanilla.
            if (!player.isInWaterOrBubble() && player.getRemainingFireTicks() < 12) player.setRemainingFireTicks(12);
            if (player.tickCount % 20 == 10) hurt(player, HEAT, 1);
        }
    }

    private static void tickAir(ServerPlayer player, boolean supplied) {
        if (supplied) {
            clearAir(player);
            return;
        }
        var data = player.getPersistentData();
        int max = player.getMaxAirSupply();
        int stored = data.contains(AIR) ? Math.min(data.getInt(AIR), player.getAirSupply()) : player.getAirSupply();
        // Vanilla refills its own counter in ordinary air. Store the vacuum reserve separately.
        int next = Math.max(0, Math.min(max, stored) - 1);
        data.putInt(AIR, next);
        player.setAirSupply(next);
        if (next == 0 && player.tickCount % 20 == 0) hurt(player, SUFFOCATION, 2);
    }

    static void clear(ServerPlayer player) {
        clearAir(player);
        clearFrost(player);
    }

    private static void clearAir(ServerPlayer player) {
        if (player.getPersistentData().contains(AIR)) {
            player.getPersistentData().remove(AIR);
            if (!player.isEyeInFluid(FluidTags.WATER)) player.setAirSupply(player.getMaxAirSupply());
        }
    }

    private static void clearFrost(ServerPlayer player) {
        if (atmosphericFrost(player)) {
            player.getPersistentData().remove(FROST);
            if (!player.isInPowderSnow) player.setTicksFrozen(0);
        }
    }

    static boolean atmosphericFrost(ServerPlayer player) { return player.getPersistentData().getBoolean(FROST); }

    private static void hurt(ServerPlayer player, ResourceKey<DamageType> type, float damage) {
        var registry = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        player.hurt(new DamageSource(registry.getHolderOrThrow(type)), damage);
    }

    private static ResourceKey<DamageType> damage(String id) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("immersiveastra", id));
    }

    private static TagKey<Item> gear(String id) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("immersiveastra", id));
    }

    /** Resolve the optional GCYR API once. Its ambient query treats unregistered dimensions as breathable. */
    private static final class NativeOxygen {
        private static final String SUIT = "argent_matter.gcyr.common.item.armor.SpaceSuitArmorItem";
        private static final Method BUBBLE = find("argent_matter.gcyr.common.entity.data.EntityOxygenSystem",
                "inDistributorBubble", Level.class, BlockPos.class);
        private static final Method FULL_SET = find(SUIT, "hasFullSet", LivingEntity.class);
        private static final Method FILLED = find(SUIT, "hasOxygenatedSpaceSuit", LivingEntity.class);
        private static final Method SPEND = find(SUIT, "consumeSpaceSuitOxygen", LivingEntity.class, int.class);

        static boolean bubble(ServerLevel level, BlockPos pos) {
            return BUBBLE != null && Boolean.TRUE.equals(invoke(BUBBLE, level, pos));
        }

        static boolean suit(ServerPlayer player) {
            if (FULL_SET == null || FILLED == null || SPEND == null
                    || !Boolean.TRUE.equals(invoke(FULL_SET, player)) || !Boolean.TRUE.equals(invoke(FILLED, player))) return false;
            if (player.tickCount % 3 != 0) return true;
            try {
                SPEND.invoke(null, player, 1);
                return true;
            } catch (ReflectiveOperationException | LinkageError unsupported) {
                return false;
            }
        }

        private static Method find(String owner, String method, Class<?>... parameters) {
            try {
                return Class.forName(owner, false, ExpeditionHazards.class.getClassLoader()).getMethod(method, parameters);
            } catch (ReflectiveOperationException | LinkageError unsupported) {
                return null;
            }
        }

        private static Object invoke(Method method, Object... arguments) {
            try {
                return method.invoke(null, arguments);
            } catch (ReflectiveOperationException | LinkageError unsupported) {
                return null;
            }
        }
    }
}
