package cn.minerealms.armory;

import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

@Mod(Armory.ID)
public final class Platform {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Armory.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Armory.ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Armory.ID);

    public Platform(net.neoforged.bus.api.IEventBus bus) {
        for (Gear gear : Gear.values()) {
            if (gear.kind == Gear.Kind.BLOCK)
                Armory.BLOCKS.put(gear, BLOCKS.register(gear.id(), () -> new WorkshopBlock(gear)));
            Armory.ITEMS.put(gear, ITEMS.register(gear.id(), () -> Armory.create(gear)));
        }
        TABS.register("equipment", Armory::tab);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Platform::attack);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Platform::describe);
    }

    static boolean loaded(String id) { return ModList.get().isLoaded(id); }

    private static void describe(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) {
        Armory.describe(event.getItemStack(), event.getToolTip());
    }

    private static void attack(AttackEntityEvent event) {
        if (event.getEntity().getMainHandItem().getItem() instanceof GearItem item && item.gear.closeRange()) {
            event.setCanceled(true);
            item.strike(event.getEntity(), event.getTarget());
        }
    }
}
