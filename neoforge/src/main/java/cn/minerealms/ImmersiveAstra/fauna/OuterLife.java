package cn.minerealms.ImmersiveAstra.fauna;

import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.minecraft.world.entity.SpawnPlacementTypes;
import java.util.EnumMap;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

public final class OuterLife {
    private OuterLife() {}
    private static final EnumMap<OuterKind, Supplier<EntityType<OuterMob>>> TYPES =
            new EnumMap<>(OuterKind.class);

    public static void register(IEventBus bus) {
        DeferredRegister<EntityType<?>> registry = DeferredRegister.create(Registries.ENTITY_TYPE, "immersiveastra");
        for (var kind : OuterKind.values()) TYPES.put(kind, registry.register(kind.id, kind::build));
        registry.register(bus);
        bus.addListener(OuterLife::attributes);
        bus.addListener(OuterLife::placements);
    }

    private static void placements(RegisterSpawnPlacementsEvent event) {
        TYPES.forEach((kind, supplier) -> event.register(supplier.get(), SpawnPlacementTypes.ON_GROUND,
                net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, level, reason, pos, random) -> kind.habitat(level,reason,pos,random), RegisterSpawnPlacementsEvent.Operation.REPLACE));
    }

    public static EntityType<OuterMob> type(OuterKind species) {
        return TYPES.get(species).get();
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        TYPES.forEach((species, supplier) -> event.put(supplier.get(), species.attributes()));
    }
}
