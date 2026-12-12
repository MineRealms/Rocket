package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SpaceDevices {
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, ExampleMod.MODID);
    static final RegistryObject<MenuType<FieldMenu>> MENU = MENUS.register("orbital_field",
            () -> IForgeMenuType.create((id, inventory, buf) -> new FieldMenu(id, inventory, buf.readBlockPos())));

    private static final List<RegistryObject<Block>> BLOCKS = new ArrayList<>();
    public static final RegistryObject<Block> HEATER = device("space_heater", FieldTier.HV, true);
    public static final RegistryObject<Block> GRAVITY_GENERATOR = device("gravity_generator", FieldTier.HV, false);
    public static final RegistryObject<Block> HEATER_EV = device("space_heater_ev", FieldTier.EV, true);
    public static final RegistryObject<Block> GRAVITY_EV = device("gravity_generator_ev", FieldTier.EV, false);
    public static final RegistryObject<Block> HEATER_IV = device("space_heater_iv", FieldTier.IV, true);
    public static final RegistryObject<Block> GRAVITY_IV = device("gravity_generator_iv", FieldTier.IV, false);
    public static final RegistryObject<Block> HEATER_LUV = device("space_heater_luv", FieldTier.LuV, true);
    public static final RegistryObject<Block> GRAVITY_LUV = device("gravity_generator_luv", FieldTier.LuV, false);
    public static final RegistryObject<Item> GRAVITY_CHIP = part("gravity_chip");
    public static final RegistryObject<Item> CONTROL_MATRIX = part("field_control_matrix");
    public static final RegistryObject<Item> PHASE_ARRAY = part("superconducting_phase_array");
    public static final RegistryObject<Item> THERMAL_BUS = part("cryogenic_thermal_bus");
    static final RegistryObject<BlockEntityType<FieldDevice>> TYPE =
            ENTITIES.register("space_field_device", () -> BlockEntityType.Builder.of(FieldDevice::new,
                    BLOCKS.stream().map(RegistryObject::get).toArray(Block[]::new)).build(null));

    private SpaceDevices() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        MENUS.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        for (var block : BLOCKS) output.accept(block.get());
        for (var item : List.of(GRAVITY_CHIP, CONTROL_MATRIX, PHASE_ARRAY, THERMAL_BUS)) output.accept(item.get());
    }

    private static RegistryObject<Item> part(String id) {
        return ExampleMod.ITEMS.register(id, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Block> device(String id, FieldTier tier, boolean heating) {
        RegistryObject<Block> block = ExampleMod.BLOCKS.register(id, () -> new DeviceBlock(tier, heating));
        BLOCKS.add(block);
        ExampleMod.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("field.astra.power", tier.name(), tier.voltage));
                int base = tier.demand(heating, 100, 0);
                lines.add(Component.translatable(tier.width == 0 ? "field.astra.central" : "field.astra.local", base, tier.width));
                lines.add(Component.translatable("field.astra.mount"));
            }
        });
        return block;
    }

    static final class DeviceBlock extends BaseEntityBlock {
        final FieldTier tier;
        final SpaceFields.Kind kind;

        DeviceBlock(FieldTier tier, boolean heating) {
            super(Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3.5f, 6f)
                    .requiresCorrectToolForDrops().lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? (heating ? 10 : 5) : 0));
            this.tier = tier;
            this.kind = heating ? SpaceFields.Kind.HEAT : SpaceFields.Kind.GRAVITY;
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }
        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FieldDevice(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide ? null : createTickerHelper(type, TYPE.get(), (world, pos, s, device) -> device.tick());
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            if (placer instanceof Player && level.getBlockEntity(pos) instanceof FieldDevice device) device.assign(placer.getUUID());
        }
        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof FieldDevice device) {
                if (!device.canControl(server)) return InteractionResult.FAIL;
                device.assign(server.getUUID());
                NetworkHooks.openScreen(server, new SimpleMenuProvider((id, inv, p) -> new FieldMenu(id, inv, pos), getName()), pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
