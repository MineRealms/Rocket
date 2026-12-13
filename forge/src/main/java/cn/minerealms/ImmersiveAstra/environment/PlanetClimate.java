package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.fauna.VenusFireBatVent;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.station.StationService;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class PlanetClimate extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TagKey<Item> HEAT_PROTECTION = equipmentTag("heat_protection");
    private static final TagKey<Item> COLD_PROTECTION = equipmentTag("cold_protection");
    private static final TagKey<Item> ORBITAL_INSULATION = equipmentTag("orbital_insulation");
    private static volatile Map<ResourceLocation, Profile> profiles = Map.of();

    private enum Regime { HOT, COLD, TEMPERATE }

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

    public static boolean controlsTemperature(Level level) {
        return SpaceEnvironment.inSpace(level) || profiles.containsKey(level.dimension().location());
    }

    public static boolean lacksOxygen(Level level) {
        var profile = profiles.get(level.dimension().location());
        return profile != null && !profile.oxygen();
    }

    static Habitats.Snapshot expeditionAmbient(Level level) {
        if (!Expeditions.isOuterWorld(level)) return null;
        var profile = profiles.get(level.dimension().location());
        if (profile == null) return null;
        int temperature = switch (profile.regime()) {
            case HOT -> 55;
            case COLD -> -60;
            case TEMPERATE -> 20;
        };
        return new Habitats.Snapshot(null, profile.oxygen(), temperature, profile.oxygen(),
                profile.oxygen() ? 101 : 0, false);
    }

    @SubscribeEvent public static void preventFireDamage(LivingAttackEvent event) {
        var entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !event.getSource().is(DamageTypeTags.IS_FIRE)) return;
        if ((entity instanceof Player player && wearsHeatProtection(player))
                || VenusFireBatVent.toleratesVenus(entity, level)) {
            entity.clearFire();
            event.setCanceled(true);
        }
    }

    private static boolean wearsHeatProtection(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).is(HEAT_PROTECTION);
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || !player.isAlive()) return;
        if (player.getRemainingFireTicks() > 0 && wearsHeatProtection(player)) player.clearFire();
        if (player.isCreative() || player.isSpectator() || player.tickCount % 10 != 0) return;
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
        if (hot) player.setSecondsOnFire(2);
        else freeze(player);
    }

    private static void freeze(ServerPlayer player) {
        player.setTicksFrozen(Math.max(player.getTicksFrozen(), player.getTicksRequiredToFreeze() + 20));
    }

    private static boolean exposed(ServerPlayer player, Profile profile) {
        if ((player.getVehicle() instanceof RocketEntity rocket && rocket.habitableCabin()) || StationService.habitable(player))
            return false;
        if (cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.thermalProtected(player))
            return false;
        var climate = Habitats.local(player.serverLevel(), player.blockPosition());
        if (climate != null && climate.temperate() && (climate.active() || climate.pressure() > 10)) return false;
        if (profile.shelterDepth() == 0) return true;
        var pos = player.blockPosition();
        var level = player.serverLevel();
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())
                - player.getEyeY() < profile.shelterDepth();
    }

    private static TagKey<Item> equipmentTag(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(IA.MODID, path));
    }
}
