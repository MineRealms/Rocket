package cn.minerealms.ImmersiveAstra.core.body;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

public record BodyId(ResourceLocation location) {
    public static final BodyId EARTH = of("immersiveastra:earth");
    public static final BodyId MOON = of("immersiveastra:moon");
    public static final BodyId MARS = of("immersiveastra:mars");

    public BodyId { Objects.requireNonNull(location); }

    public static BodyId of(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) throw new IllegalArgumentException("Invalid body id: " + value);
        return new BodyId(id);
    }

    @Override public String toString() { return location.toString(); }
}
