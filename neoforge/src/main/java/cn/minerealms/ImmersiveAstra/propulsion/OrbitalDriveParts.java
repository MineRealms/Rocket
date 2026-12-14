package cn.minerealms.ImmersiveAstra.propulsion;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class OrbitalDriveParts {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");

    public static final DeferredBlock<Block> RCS_CHEMICAL = BLOCKS.register("rcs_chemical", OrbitalRcsBlock::new);
    public static final DeferredBlock<Block> RCS_ELECTRIC = BLOCKS.register("rcs_electric", OrbitalRcsBlock::new);
    public static final DeferredItem<BlockItem> RCS_CHEMICAL_ITEM = ITEMS.registerSimpleBlockItem(RCS_CHEMICAL);
    public static final DeferredItem<BlockItem> RCS_ELECTRIC_ITEM = ITEMS.registerSimpleBlockItem(RCS_ELECTRIC);
    public static final DeferredItem<Item> FISSION_ENGINE_MK1 = ITEMS.registerSimpleItem("fission_engine_mk1", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> FISSION_ENGINE_MK2 = ITEMS.registerSimpleItem("fission_engine_mk2", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> FUSION_ENGINE_MK1 = ITEMS.registerSimpleItem("fusion_engine_mk1", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> FUSION_ENGINE_MK2 = ITEMS.registerSimpleItem("fusion_engine_mk2", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> WARP_ENGINE = ITEMS.registerSimpleItem("warp_engine", new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> FISSION_CARTRIDGE = ITEMS.registerSimpleItem("fission_cartridge");
    public static final DeferredItem<Item> FUSION_CARTRIDGE = ITEMS.registerSimpleItem("fusion_cartridge");
    public static final DeferredItem<Item> WARP_CELL = ITEMS.registerSimpleItem("warp_cell");
    public static final DeferredItem<Item> SPENT_CARTRIDGE = ITEMS.registerSimpleItem("spent_cartridge");
    public static final DeferredItem<Item> REPAIR_DRONE = ITEMS.registerSimpleItem("repair_drone");
    public static final DeferredItem<Item> HULL_PATCH = ITEMS.registerSimpleItem("hull_patch");
    public static final DeferredItem<Item> DRIVE_NOZZLE_LINER = ITEMS.registerSimpleItem("drive_nozzle_liner");
    public static final DeferredItem<Item> CRYOGENIC_FLOW_MANIFOLD = ITEMS.registerSimpleItem("cryogenic_flow_manifold");
    public static final DeferredItem<Item> MAGNETIC_CONFINEMENT_COIL = ITEMS.registerSimpleItem("magnetic_confinement_coil");
    public static final DeferredItem<Item> EXPANDABLE_RADIATOR = ITEMS.registerSimpleItem("expandable_radiator");
    public static final DeferredItem<Item> WARP_FIELD_RING = ITEMS.registerSimpleItem("warp_field_ring");
    public static final DeferredItem<Item> DRIVE_CARTRIDGE_SHELL = ITEMS.registerSimpleItem("drive_cartridge_shell");

    private OrbitalDriveParts() {}

    public static void init(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(OrbitalDriveParts::creative);
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            ITEMS.getEntries().forEach(entry -> event.accept(entry.get()));
        }
    }
}
