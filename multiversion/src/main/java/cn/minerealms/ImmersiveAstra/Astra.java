package cn.minerealms.ImmersiveAstra;

import cn.minerealms.ImmersiveAstra.hv.AlfheimTravel;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.*;

@Mod(Astra.MOD_ID)
public final class Astra {
    public static final String MOD_ID = "immersiveastra";
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<FlightRocket>> ROCKET =
            TYPES.register("hv_rocket", () -> EntityType.Builder.of(FlightRocket::new, MobCategory.MISC)
                    .sized(2, 5).clientTrackingRange(12).updateInterval(1).build("immersiveastra:hv_rocket"));
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredItem<Item> NAVIGATOR = ITEMS.register("alfheim_navigator", () ->
            new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)) {
                @Override
                public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                    if (player instanceof ServerPlayer owner) AlfheimTravel.travel(owner);
                    return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
                }
            });

    public Astra(IEventBus bus) {
        AstraGTAddon.REGISTRATE.registerEventListeners(bus);
        TYPES.register(bus);
        ITEMS.register(bus);
        Propulsion.init(bus);
        SpaceRuntime.init(bus);
        cn.minerealms.ImmersiveAstra.hv.MissionControl.init(bus);
        cn.minerealms.ImmersiveAstra.station.StationSystems.init(bus);
        cn.minerealms.ImmersiveAstra.crew.CrewSystems.init(bus);
        cn.minerealms.ImmersiveAstra.ground.GroundSystems.init(bus);
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES && AlfheimTravel.enabled())
                event.accept(NAVIGATOR.get());
        });
    }
}
