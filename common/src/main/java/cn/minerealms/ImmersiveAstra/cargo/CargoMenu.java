package cn.minerealms.ImmersiveAstra.cargo;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;

import java.util.function.BiConsumer;

/** A distinct wire type per capacity. Preserve the original inventory, lifecycle and transfer rules. */
public class CargoMenu extends ChestMenu {
    private static final MenuType<CargoMenu> SMALL = type(9);
    private static final MenuType<CargoMenu> STANDARD = type(27);
    private static final MenuType<CargoMenu> DOUBLE = type(54);

    private static MenuType<CargoMenu> type(int size) {
        return new MenuType<>((id, inventory) -> new CargoMenu(id, inventory, new SimpleContainer(size)),
                FeatureFlags.VANILLA_SET);
    }

    public static void register(BiConsumer<ResourceLocation, MenuType<CargoMenu>> register) {
        register.accept(ResourceLocation.fromNamespaceAndPath("immersiveastra", "cargo_9"), SMALL);
        register.accept(ResourceLocation.fromNamespaceAndPath("immersiveastra", "cargo_27"), STANDARD);
        register.accept(ResourceLocation.fromNamespaceAndPath("immersiveastra", "cargo_54"), DOUBLE);
    }

    public CargoMenu(int id, Inventory inventory, Container storage) {
        super(switch (storage.getContainerSize()) {
            case 9 -> SMALL;
            case 27 -> STANDARD;
            case 54 -> DOUBLE;
            default -> throw new IllegalArgumentException("Unsupported cargo capacity: " + storage.getContainerSize());
        }, id, inventory, storage, storage.getContainerSize() / 9);
    }
}
