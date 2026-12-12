package cn.minerealms.ImmersiveAstra.compat.gcyr;

import argent_matter.gcyr.api.space.planet.Planet;
import argent_matter.gcyr.data.loader.PlanetData;
import cn.minerealms.ImmersiveAstra.core.body.*;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class GcyrPlanetProvider implements PlanetProvider {
    public static final double ORBIT_ENTRY_Y = 600;

    @Override public String id() { return "gcyr"; }

    @Override public List<DimensionBinding> discover() {
        List<DimensionBinding> result = new ArrayList<>();
        for (Planet planet : PlanetData.planets().values().stream()
                .sorted(Comparator.comparing(value -> value.dimension().location().toString())).toList()) {
            BodyId bodyId = bodyId(planet);
            // Preserve D0's existing orbital dynamics; per-body SI calibration is D1.
            double gravity = PlanetRegistry.LUNAR_SURFACE.equals(planet.dimension())
                    ? FlightEnvironment.overworld().gravity() * PlanetRegistry.LUNAR_GRAVITY_SCALE : planet.gravity();
            BodyDefinition body = new BodyDefinition(bodyId, FlightEnvironment.EARTH_RADIUS,
                    FlightEnvironment.EARTH_MU, gravity, planet.hasAtmosphere(), planet.hasOxygen(),
                    planet.temperature(), !bodyId.equals(BodyId.EARTH));
            boolean earth = bodyId.equals(BodyId.EARTH);
            result.add(new DimensionBinding(id(), body, planet.dimension(), planet.orbitDimension(),
                    true, false, ORBIT_ENTRY_Y, ORBIT_ENTRY_Y, earth));
            result.add(new DimensionBinding(id(), body, planet.orbitDimension(), planet.dimension(),
                    false, false, ORBIT_ENTRY_Y, ORBIT_ENTRY_Y, earth));
        }
        if (result.isEmpty()) throw new IllegalStateException("GCYR planet data is not ready");
        return List.copyOf(result);
    }

    private BodyId bodyId(Planet planet) {
        if (planet.dimension().equals(Level.OVERWORLD)) return BodyId.EARTH;
        return switch (planet.dimension().location().toString()) {
            case "gcyr:luna" -> BodyId.MOON;
            case "gcyr:mars" -> BodyId.MARS;
            default -> new BodyId(planet.dimension().location());
        };
    }

    @Override public ResourceKey<Level> destination(ItemStack stack) {
        if (stack.isEmpty() || !ResourceLocation.fromNamespaceAndPath("gcyr", "id_chip")
                .equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) return null;
        CompoundTag tag = stack.getTag();
        ResourceLocation id = tag == null ? null : ResourceLocation.tryParse(tag.getString("gcyr:current_planet"));
        return id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}
