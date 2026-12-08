package cn.minerealms.ImmersiveAstra.compat.builtin;

import cn.minerealms.ImmersiveAstra.core.body.*;
import cn.minerealms.ImmersiveAstra.dimension.FlightEnvironment;
import cn.minerealms.ImmersiveAstra.dimension.SpaceDimension;
import cn.minerealms.ImmersiveAstra.flight.FlightMath;
import net.minecraft.world.level.Level;

import java.util.List;

public final class BuiltinPlanetProvider implements PlanetProvider {
    @Override public String id() { return "builtin"; }

    @Override public List<DimensionBinding> discover() {
        BodyDefinition earth = new BodyDefinition(BodyId.EARTH, FlightEnvironment.EARTH_RADIUS,
                FlightEnvironment.EARTH_MU, 9.806, true, true, 293, false);
        return List.of(new DimensionBinding(id(), earth, Level.OVERWORLD, SpaceDimension.SPACE_DIMENSION,
                        true, true, FlightMath.SPACE_ENTRY_HEIGHT, 0, true),
                new DimensionBinding(id(), earth, SpaceDimension.SPACE_DIMENSION, Level.OVERWORLD,
                        false, true, FlightMath.SPACE_ENTRY_HEIGHT, 0, true));
    }
}
