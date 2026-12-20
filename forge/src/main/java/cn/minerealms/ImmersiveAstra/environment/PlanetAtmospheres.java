package cn.minerealms.ImmersiveAstra.environment;

import cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Resolves the planetary ambient atmosphere to registered Minecraft fluids. */
public final class PlanetAtmospheres {
    private static final double MINIMUM_COLLECTOR_PRESSURE_PA = 100;
    private static final double STANDARD_PRESSURE_PA = 101_325;
    private static final int AMBIENT_INTAKE_MB = 512_000;
    private static final int MAX_STANDARD_OUTPUT_MB = 4_000;

    private PlanetAtmospheres() {}

    /** Returns the dimension's ambient atmosphere, independent of local habitats. */
    public static Optional<Atmosphere> ambient(Level level) {
        return ambient(level.dimension().location());
    }

    /** An unknown pressure is represented by -1 Pa. Vacuum has a pressure of 0 Pa. */
    public static Optional<Atmosphere> ambient(ResourceLocation dimension) {
        var profile = PlanetEnvironment.profile(dimension.toString());
        if (profile == null) return Optional.empty();

        Map<Fluid, Double> gases = new HashMap<>();
        profile.gases().forEach((fluidId, fraction) -> {
            if (!Double.isFinite(fraction) || fraction <= 0 || fraction > 1) return;
            resolveGas(fluidId).ifPresent(gas -> gases.put(gas, fraction));
        });
        return Optional.of(new Atmosphere(profile.pressurePa(), gases));
    }

    /** Resolves a namespaced atmosphere component without creating or substituting a fluid. */
    public static Optional<Fluid> resolveGas(String fluidId) {
        if (fluidId == null || !fluidId.contains(":")) return Optional.empty();
        ResourceLocation id = ResourceLocation.tryParse(fluidId);
        if (id == null) return Optional.empty();
        return Optional.ofNullable(ForgeRegistries.FLUIDS.getValue(id)).filter(fluid -> fluid != Fluids.EMPTY);
    }

    public record Atmosphere(double pressurePa, Map<Fluid, Double> gases) {
        public Atmosphere {
            gases = Map.copyOf(gases);
        }

        /**
         * Returns one collector batch's pure component yield in mB at reference pressure.
         * Fractions are kept relative to the complete atmosphere, including unresolved gases.
         */
        public int collectorYield(Fluid gas) {
            if (!Double.isFinite(pressurePa) || pressurePa < MINIMUM_COLLECTOR_PRESSURE_PA) return 0;
            double standardVolume = Math.min(MAX_STANDARD_OUTPUT_MB,
                    AMBIENT_INTAKE_MB * (pressurePa / STANDARD_PRESSURE_PA));
            return (int) Math.floor(standardVolume * gases.getOrDefault(gas, 0.0));
        }
    }
}
