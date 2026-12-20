package cn.minerealms.armory;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

@Mod(Armory.ID)
public final class Platform {
    private static final DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Armory.ID);
    static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<Colossus>> COLOSSUS =
            ENTITIES.register("lighthouse_echo", () -> net.minecraft.world.entity.EntityType.Builder
                    .<Colossus>of(Projection::new, net.minecraft.world.entity.MobCategory.MISC)
                    .sized(2.6f, 3.6f).clientTrackingRange(6).fireImmune().build("mrarmory:lighthouse_echo"));

    private static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, Armory.ID);
    static final java.util.function.Supplier<net.minecraft.world.inventory.MenuType<AuroraMenu>> AURORA_MENU =
            MENUS.register("aurora", () -> net.minecraftforge.common.extensions.IForgeMenuType.create((id, inv, buf) -> new AuroraMenu(id, inv)));
    static final java.util.function.Supplier<net.minecraft.world.entity.EntityType<AuroraMissile>> AURORA =
            ENTITIES.register("aurora_missile", () -> net.minecraft.world.entity.EntityType.Builder
                    .<AuroraMissile>of(Aurora::new, net.minecraft.world.entity.MobCategory.MISC)
                    .sized(.92f, 4.2f).clientTrackingRange(8).updateInterval(2).fireImmune().build("mrarmory:aurora_missile"));

    static final java.util.function.Supplier<net.minecraft.world.inventory.MenuType<LaserMenu>> LASER_MENU =
            MENUS.register("laser_cannon", () -> net.minecraftforge.common.extensions.IForgeMenuType.create((id, inv, buf) -> new LaserMenu(id, inv)));
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Armory.ID);
    static final java.util.function.Supplier<BlockEntityType<LaserTile>> LASER_TILE =
            TILES.register("laser_cannon", () -> BlockEntityType.Builder.of(LaserTile::new,
                    Armory.BLOCKS.get(Gear.LASER_CANNON).get(), Armory.BLOCKS.get(Gear.LUV_LASER_CANNON).get()).build(null));
    static final java.util.function.Supplier<BlockEntityType<SolarPlant.Collector>> SOLAR =
            TILES.register("uv_heliostat", () -> BlockEntityType.Builder.of(SolarPlant.Collector::new,
                    Armory.BLOCKS.get(Gear.UV_HELIOSTAT).get()).build(null));

    private static final class Aurora extends AuroraMissile {
        Aurora(net.minecraft.world.entity.EntityType<AuroraMissile> type, net.minecraft.world.level.Level level) {
            super(type, level);
        }

        @Override protected void defineSynchedData() {
            entityData.define(ORIGIN, net.minecraft.core.BlockPos.ZERO);
            entityData.define(ELAPSED, 0);
        }

        @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket() {
            return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
        }
    }

    private static final class Projection extends Colossus {
        Projection(net.minecraft.world.entity.EntityType<Colossus> type, net.minecraft.world.level.Level level) {
            super(type, level);
        }

        @Override public boolean canBeLeashed(net.minecraft.world.entity.player.Player player) { return false; }

        @Override protected void defineSynchedData() {
            super.defineSynchedData();
            entityData.define(CROWN, 0);
        }
    }

    private static void attributes(net.minecraftforge.event.entity.EntityAttributeCreationEvent event) {
        event.put(COLOSSUS.get(), Colossus.attributes());
    }

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Armory.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Armory.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Armory.ID);

    public Platform(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        for (Gear gear : Gear.values()) {
            if (gear.kind == Gear.Kind.BLOCK)
                Armory.BLOCKS.put(gear, BLOCKS.register(gear.id(), () -> switch (gear) {
                    case LASER_CANNON, LUV_LASER_CANNON -> new LaserBlock(gear);
                    case UV_HELIOSTAT -> new SolarBlock();
                    default -> new WorkshopBlock(gear);
                }));
            Armory.ITEMS.put(gear, ITEMS.register(gear.id(), () -> Armory.create(gear)));
        }
        TABS.register("equipment", Armory::tab);
        TILES.register(bus);
        MENUS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(Platform::attributes);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(Platform::attack);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(Platform::describe);
    }

    static boolean loaded(String id) { return ModList.get().isLoaded(id); }

    private static void describe(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        Armory.describe(event.getItemStack(), event.getToolTip());
    }

    private static void attack(AttackEntityEvent event) {
        if (event.getEntity().getMainHandItem().getItem() instanceof GearItem item && item.gear.closeRange()) {
            event.setCanceled(true);
            item.strike(event.getEntity(), event.getTarget());
        }
    }
}
