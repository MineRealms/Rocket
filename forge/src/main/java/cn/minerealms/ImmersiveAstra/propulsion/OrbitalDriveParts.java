package cn.minerealms.ImmersiveAstra.propulsion;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.world.item.BlockItem;
import net.minecraftforge.registries.RegistryObject;

public final class OrbitalDriveParts {
    public static final RegistryObject<Block> RCS_CHEMICAL = IA.BLOCKS.register("rcs_chemical", OrbitalRcsBlock::new);
    public static final RegistryObject<Block> RCS_ELECTRIC = IA.BLOCKS.register("rcs_electric", OrbitalRcsBlock::new);
    public static final RegistryObject<Item> RCS_CHEMICAL_ITEM = IA.ITEMS.register("rcs_chemical",
            () -> new BlockItem(RCS_CHEMICAL.get(), new Item.Properties()));
    public static final RegistryObject<Item> RCS_ELECTRIC_ITEM = IA.ITEMS.register("rcs_electric",
            () -> new BlockItem(RCS_ELECTRIC.get(), new Item.Properties()));
    public static final RegistryObject<Item> FISSION_ENGINE_MK1 = part("fission_engine_mk1", 1);
    public static final RegistryObject<Item> FISSION_ENGINE_MK2 = part("fission_engine_mk2", 1);
    public static final RegistryObject<Item> FUSION_ENGINE_MK1 = part("fusion_engine_mk1", 1);
    public static final RegistryObject<Item> FUSION_ENGINE_MK2 = part("fusion_engine_mk2", 1);
    public static final RegistryObject<Item> WARP_ENGINE = part("warp_engine", 1);
    public static final RegistryObject<Item> FISSION_CARTRIDGE = part("fission_cartridge", 64);
    public static final RegistryObject<Item> FUSION_CARTRIDGE = part("fusion_cartridge", 64);
    public static final RegistryObject<Item> WARP_CELL = part("warp_cell", 64);
    public static final RegistryObject<Item> SPENT_CARTRIDGE = part("spent_cartridge", 64);
    public static final RegistryObject<Item> REPAIR_DRONE = part("repair_drone", 64);
    public static final RegistryObject<Item> HULL_PATCH = part("hull_patch", 64);
    public static final RegistryObject<Item> DRIVE_NOZZLE_LINER = part("drive_nozzle_liner", 64);
    public static final RegistryObject<Item> CRYOGENIC_FLOW_MANIFOLD = part("cryogenic_flow_manifold", 64);
    public static final RegistryObject<Item> MAGNETIC_CONFINEMENT_COIL = part("magnetic_confinement_coil", 64);
    public static final RegistryObject<Item> EXPANDABLE_RADIATOR = part("expandable_radiator", 64);
    public static final RegistryObject<Item> WARP_FIELD_RING = part("warp_field_ring", 64);
    public static final RegistryObject<Item> DRIVE_CARTRIDGE_SHELL = part("drive_cartridge_shell", 64);

    private OrbitalDriveParts() {}

    /** Trigger registration with IA.ITEMS and IA.BLOCKS during mod construction. */
    public static void init() {}

    private static RegistryObject<Item> part(String name, int stackSize) {
        return IA.ITEMS.register(name, () -> new Item(new Item.Properties().stacksTo(stackSize)));
    }
}
