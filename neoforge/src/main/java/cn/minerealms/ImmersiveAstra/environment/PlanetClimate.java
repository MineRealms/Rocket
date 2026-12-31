package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent;
import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorCabinEntity;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import cn.minerealms.ImmersiveAstra.platform.neo.IntegrationService;
import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import cn.minerealms.ImmersiveAstra.space.SpaceFields;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.slf4j.Logger;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class PlanetClimate extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TagKey<Item> HEAT_PROTECTION = equipmentTag("heat_protection");
    private static final TagKey<Item> COLD_PROTECTION = equipmentTag("cold_protection");
    private static final TagKey<Item> ORBITAL_INSULATION = equipmentTag("orbital_insulation");
    private static volatile Map<ResourceLocation, Profile> profiles = Map.of();

    public enum Regime { HOT, COLD, TEMPERATE }

    private record Profile(Regime regime, boolean oxygen, int shelterDepth) {}

    private PlanetClimate() {
        super(new Gson(), "planet_climate");
    }

    @SubscribeEvent public static void register(AddReloadListenerEvent event) {
        event.addListener(new PlanetClimate());
    }

    @Override protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Profile> next = new HashMap<>();
        resources.forEach((id, raw) -> {
            try {
                // File path convention is planet_climate/<dimension namespace>/<dimension path>.json.
                String path = id.getPath();
                int slash = path.indexOf('/');
                if (slash < 1) throw new IllegalArgumentException("expected dimension namespace/path");
                var dimension = ResourceLocation.fromNamespaceAndPath(path.substring(0, slash), path.substring(slash + 1));
                var json = raw.getAsJsonObject();
                var regime = Regime.valueOf(GsonHelper.getAsString(json, "temperature").toUpperCase(Locale.ROOT));
                int shelterDepth = GsonHelper.getAsInt(json, "shelter_depth", 0);
                if (shelterDepth < 0 || shelterDepth > 64) throw new IllegalArgumentException("shelter_depth must be 0–64");
                next.put(dimension, new Profile(regime, GsonHelper.getAsBoolean(json, "oxygen", true), shelterDepth));
            } catch (RuntimeException error) {
                LOGGER.error("Invalid planetary climate {}: {}", id, error.getMessage());
            }
        });
        profiles = Map.copyOf(next);
    }

    public static Regime waterClimate(Level level) {
        if (Level.OVERWORLD.equals(level.dimension())) return Regime.TEMPERATE;
        var profile = profiles.get(level.dimension().location());
        if (profile != null) return profile.regime();

        var catalog = level.isClientSide ? IntegrationService.clientCatalog() : IntegrationService.serverCatalog();
        var binding = catalog.binding(level.dimension());
        if (binding == null || !binding.surface()) return Regime.TEMPERATE;
        double kelvin = binding.body().temperature();
        if (kelvin < 273.15) return Regime.COLD;
        return kelvin > 309.15 ? Regime.HOT : Regime.TEMPERATE;
    }

    public static boolean controlsTemperature(Level level) {
        return SpaceEnvironment.inSpace(level) || profiles.containsKey(level.dimension().location());
    }

    public static boolean lacksOxygen(Level level) {
        var profile = profiles.get(level.dimension().location());
        return profile != null && !profile.oxygen();
    }

    public static boolean managesExpeditionHazards(Level level) {
        return expeditionProfile(level) != null;
    }

    private static Profile expeditionProfile(Level level) {
        return Expeditions.BELT.equals(level.dimension()) || Expeditions.isOuterWorld(level)
                ? profiles.get(level.dimension().location()) : null;
    }

    static Habitats.Snapshot expeditionAmbient(Level level) {
        var profile = expeditionProfile(level);
        if (profile == null) return null;
        int temperature = switch (profile.regime()) {
            case HOT -> 55;
            case COLD -> -60;
            case TEMPERATE -> 20;
        };
        return new Habitats.Snapshot(null, profile.oxygen(), temperature, profile.oxygen(),
                profile.oxygen() ? 101 : 0, false);
    }

    @SubscribeEvent public static void preventFireDamage(LivingIncomingDamageEvent event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (entity instanceof ServerPlayer player && event.getSource().is(DamageTypes.FREEZE)
                && ExpeditionHazards.atmosphericFrost(player)) {
            event.setCanceled(true);
            return;
        }
        if (!event.getSource().is(DamageTypeTags.IS_FIRE)) return;
        if ((entity instanceof Player player && wearsHeatProtection(player))
                || VenusFireBatVent.toleratesVenus(entity, level)) {
            entity.clearFire();
            event.setCanceled(true);
        }
    }

    private static boolean wearsHeatProtection(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).is(HEAT_PROTECTION);
    }

    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive()) return;
        if (player.getRemainingFireTicks() > 0 && wearsHeatProtection(player)) player.clearFire();
        if (player.isCreative() || player.isSpectator()) {
            ExpeditionHazards.clear(player);
            return;
        }
        var expedition = expeditionProfile(player.level());
        if (expedition != null) {
            boolean cabin = pressurizedCabin(player) || cn.minerealms.ImmersiveAstra.frontier.europa.Europa
                    .dryHabitat(player.serverLevel(), BlockPos.containing(player.getEyePosition()));
            ExpeditionHazards.tick(player, expedition.regime(), expedition.oxygen(), cabin);
            return;
        }
        ExpeditionHazards.clear(player);
        if (player.tickCount % 10 != 0) return;
        if (!controlsTemperature(player.level()) || sheltered(player)) return;
        if (SpaceEnvironment.inSpace(player.level())) {
            var suit = player.getItemBySlot(EquipmentSlot.CHEST);
            if (suit.is(COLD_PROTECTION) || suit.is(ORBITAL_INSULATION) || suit.getItem() instanceof EvaSuitItem
                    || SpaceFields.heated(player.level(), player.blockPosition())) {
                if (!player.isInPowderSnow && player.getTicksFrozen() > 0) player.setTicksFrozen(0);
            } else {
                freeze(player);
            }
            return;
        }
        var profile = profiles.get(player.level().dimension().location());
        if (profile == null || profile.regime() == Regime.TEMPERATE) return;

        boolean hot = profile.regime() == Regime.HOT;
        var suit = player.getItemBySlot(EquipmentSlot.CHEST);
        if (suit.is(hot ? HEAT_PROTECTION : COLD_PROTECTION) || !exposed(player, profile)) return;
        if (hot) player.igniteForSeconds(2);
        else freeze(player);
    }

    public static void tickExposedResident(LivingEntity resident) {
        if (!(resident.level() instanceof ServerLevel level) || resident.tickCount % 10 != 0) return;
        var suit = resident.getItemBySlot(EquipmentSlot.CHEST);
        if (SpaceEnvironment.inSpace(level)) {
            if (!suit.is(COLD_PROTECTION) && !suit.is(ORBITAL_INSULATION) && !(suit.getItem() instanceof EvaSuitItem)
                    && !SpaceFields.heated(level, resident.blockPosition())) freeze(resident);
            return;
        }
        var profile = profiles.get(level.dimension().location());
        var regime = profile == null ? waterClimate(level) : profile.regime();
        if (regime == Regime.TEMPERATE || !exposedResident(resident, profile)) return;
        if (regime == Regime.HOT && !suit.is(HEAT_PROTECTION)) resident.igniteForSeconds(2);
        if (regime == Regime.COLD && !suit.is(COLD_PROTECTION) && !SpaceFields.heated(level, resident.blockPosition()))
            freeze(resident);
    }

    private static boolean exposedResident(LivingEntity resident, Profile profile) {
        var level = (ServerLevel) resident.level();
        if (StationSystems.breathable(level, resident.blockPosition())
                || cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.thermalProtected(resident)) return false;
        var climate = Habitats.local(level, resident.blockPosition());
        if (climate != null && climate.temperate() && (climate.active() || climate.pressure() > 10)) return false;
        return profile == null || profile.shelterDepth() == 0
                || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                resident.blockPosition().getX(), resident.blockPosition().getZ()) - resident.getEyeY() < profile.shelterDepth();
    }

    private static void freeze(LivingEntity player) {
        player.setTicksFrozen(Math.max(player.getTicksFrozen(), player.getTicksRequiredToFreeze() + 20));
    }

    public static boolean pressurizedCabin(ServerPlayer player) {
        return CrewSystems.supplied(player)
                || player.getVehicle() instanceof LunarCraftEntity craft && craft.habitableCabin()
                || player.getVehicle() instanceof ElevatorCabinEntity cabin && !cabin.cargo()
                || player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.freight.OrbitalFerry ferry && !ferry.freighter()
                || StationSystems.breathable(player.serverLevel(), player.blockPosition());
    }

    private static boolean sheltered(ServerPlayer player) {
        if (pressurizedCabin(player)
                || cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.thermalProtected(player)) return true;
        var climate = Habitats.local(player.serverLevel(), BlockPos.containing(player.getEyePosition()));
        return climate != null && climate.temperate() && (climate.active() || climate.pressure() > 10);
    }

    private static boolean exposed(ServerPlayer player, Profile profile) {
        if (profile.shelterDepth() == 0) return true;
        var pos = player.blockPosition();
        var level = player.serverLevel();
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())
                - player.getEyeY() < profile.shelterDepth();
    }

    private static TagKey<Item> equipmentTag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path));
    }
}
