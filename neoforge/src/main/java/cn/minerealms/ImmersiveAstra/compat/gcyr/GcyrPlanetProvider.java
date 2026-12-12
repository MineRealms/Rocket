package cn.minerealms.ImmersiveAstra.compat.gcyr;



import cn.minerealms.ImmersiveAstra.core.body.*;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class GcyrPlanetProvider implements PlanetProvider {
    public static final double ORBIT_ENTRY_Y = 600;

    @Override public String id() { return "gcyr"; }

    @Override public List<DimensionBinding> discover() {
        List<DimensionBinding> result = new ArrayList<>();
        for (Planet planet : planets().stream()
                .sorted(Comparator.comparing(value -> value.dimension().location().toString())).toList()) {
            BodyId bodyId = bodyId(planet);
            // Preserve D0's existing orbital dynamics; per-body SI calibration is D1.
            BodyDefinition body = new BodyDefinition(bodyId, FlightEnvironment.EARTH_RADIUS,
                    FlightEnvironment.EARTH_MU, planet.gravity(), planet.hasAtmosphere(), planet.hasOxygen(),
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

    private record Planet(ResourceKey<Level> dimension, ResourceKey<Level> orbitDimension, float gravity,
                          boolean hasAtmosphere, boolean hasOxygen, float temperature) {}

    @SuppressWarnings("unchecked")
    private List<Planet> planets() {
        try {
            var type = Class.forName("argent_matter.gcyr.data.loader.PlanetData");
            var data = (java.util.Map<?,?>) type.getMethod("planets").invoke(null);
            List<Planet> list = new ArrayList<>();
            for (var planet : data.values()) {
                var p = planet.getClass();
                list.add(new Planet((ResourceKey<Level>) p.getMethod("dimension").invoke(planet),
                        (ResourceKey<Level>) p.getMethod("orbitDimension").invoke(planet),
                        (float) p.getMethod("gravity").invoke(planet),
                        (boolean) p.getMethod("hasAtmosphere").invoke(planet),
                        (boolean) p.getMethod("hasOxygen").invoke(planet),
                        (float) p.getMethod("temperature").invoke(planet)));
            }
            return list;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("GCYR planet API unavailable", e);
        }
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
                .equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return null;
        CompoundTag tag = stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        ResourceLocation id = tag == null ? null : ResourceLocation.tryParse(tag.getString("gcyr:current_planet"));
        return id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
    }
}
