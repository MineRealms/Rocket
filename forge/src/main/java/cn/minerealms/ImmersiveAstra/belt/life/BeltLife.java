package cn.minerealms.ImmersiveAstra.belt.life;

import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;

public final class BeltLife {
    private BeltLife() {}
    private static final EnumMap<BeltSpecies, Supplier<EntityType<BeltActor>>> TYPES =
            new EnumMap<>(BeltSpecies.class);

    public static void register(IEventBus bus) {
        DeferredRegister<EntityType<?>> registry = DeferredRegister.create(Registries.ENTITY_TYPE, "immersiveastra");
        for (var kind : BeltSpecies.values()) TYPES.put(kind, registry.register(kind.name, kind::type));
        registry.register(bus);
        bus.addListener(BeltLife::attributes);
    }

    static EntityType<BeltActor> type(BeltSpecies species) {
        return TYPES.get(species).get();
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        TYPES.forEach((species, supplier) -> event.put(supplier.get(), species.attributes()));
    }
}
