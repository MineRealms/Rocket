package cn.minerealms.ImmersiveAstra.core.body;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/** Resolves destination data only. Mission authorization remains a server responsibility. */
public final class DestinationResolver {
    private record State(BodyCatalog catalog, List<PlanetProvider> providers) {}
    private static volatile State state = new State(new BodyCatalog(List.of()), List.of());
    private DestinationResolver() {}

    public static void install(BodyCatalog catalog, List<PlanetProvider> providers) {
        state = new State(catalog, List.copyOf(providers));
    }

    public static ResourceKey<Level> fromItem(ItemStack stack) {
        if (stack.isEmpty()) return null;
        State current = state;
        for (PlanetProvider provider : current.providers()) {
            ResourceKey<Level> destination = provider.destination(stack);
            if (destination != null && current.catalog().binding(destination, provider.id()) != null) return destination;
        }
        return null;
    }
}
