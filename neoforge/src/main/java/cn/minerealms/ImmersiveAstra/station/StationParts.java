package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.Astra;
import net.neoforged.bus.api.IEventBus;

public final class StationParts {
    static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> CORE =
            Astra.ITEMS.registerSimpleItem("s0_station_core_item");

    private StationParts() {}

    public static void init(IEventBus bus) {
        Astra.ITEMS.registerSimpleBlockItem(StationSystems.DECK);
        Astra.ITEMS.registerSimpleBlockItem(StationSystems.WINDOW);
    }
}
