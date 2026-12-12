package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.bus.api.IEventBus;

import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class SpaceDevices {
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, Astra.MOD_ID);
    static final DeferredHolder<MenuType<?>,MenuType<FieldMenu>> MENU = MENUS.register("orbital_field",
            () -> IMenuTypeExtension.create((id, inventory, buf) -> new FieldMenu(id, inventory, buf.readBlockPos())));

    private static final List<DeferredHolder<Block,Block>> BLOCKS = new ArrayList<>();
    public static final DeferredHolder<Block,Block> HEATER = device("space_heater", FieldTier.HV, true);
    public static final DeferredHolder<Block,Block> GRAVITY_GENERATOR = device("gravity_generator", FieldTier.HV, false);
    public static final DeferredHolder<Block,Block> HEATER_EV = device("space_heater_ev", FieldTier.EV, true);
    public static final DeferredHolder<Block,Block> GRAVITY_EV = device("gravity_generator_ev", FieldTier.EV, false);
    public static final DeferredHolder<Block,Block> HEATER_IV = device("space_heater_iv", FieldTier.IV, true);
    public static final DeferredHolder<Block,Block> GRAVITY_IV = device("gravity_generator_iv", FieldTier.IV, false);
    public static final DeferredHolder<Block,Block> HEATER_LUV = device("space_heater_luv", FieldTier.LuV, true);
    public static final DeferredHolder<Block,Block> GRAVITY_LUV = device("gravity_generator_luv", FieldTier.LuV, false);
    public static final DeferredHolder<Item,? extends Item> GRAVITY_CHIP = part("gravity_chip");
    public static final DeferredHolder<Item,? extends Item> CONTROL_MATRIX = part("field_control_matrix");
    public static final DeferredHolder<Item,? extends Item> PHASE_ARRAY = part("superconducting_phase_array");
    public static final DeferredHolder<Item,? extends Item> THERMAL_BUS = part("cryogenic_thermal_bus");
    static final DeferredHolder<BlockEntityType<?>,BlockEntityType<FieldDevice>> TYPE =
            ENTITIES.register("space_field_device", () -> BlockEntityType.Builder.of(FieldDevice::new,
                    BLOCKS.stream().map(DeferredHolder::get).toArray(Block[]::new)).build(null));

    private SpaceDevices() {}

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        MENUS.register(bus);
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) ->
                event.registerBlockEntity(com.gregtechceu.gtceu.api.capability.GTCapability.CAPABILITY_ENERGY_CONTAINER,
                        TYPE.get(), (device, side) -> device.input));
        bus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) displayItems(event);
        });
    }

    public static void displayItems(CreativeModeTab.Output output) {
        for (var block : BLOCKS) output.accept(block.get());
        for (var item : List.of(GRAVITY_CHIP, CONTROL_MATRIX, PHASE_ARRAY, THERMAL_BUS)) output.accept(item.get());
    }

    private static DeferredHolder<Item,? extends Item> part(String id) {
        return Astra.ITEMS.register(id, () -> new Item(new Item.Properties()));
    }

    private static DeferredHolder<Block,Block> device(String id, FieldTier tier, boolean heating) {
        DeferredHolder<Block,Block> block = Astra.BLOCKS.register(id, () -> new DeviceBlock(tier, heating));
        BLOCKS.add(block);
        Astra.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()) {
            @Override public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
                lines.add(Component.translatable("field.astra.power", tier.name(), tier.voltage));
                int base = tier.demand(heating, 100, 0);
                lines.add(Component.translatable(tier.width == 0 ? "field.astra.central" : "field.astra.local", base, tier.width));
                lines.add(Component.translatable("field.astra.mount"));
            }
        });
        return block;
    }

    static final class DeviceBlock extends BaseEntityBlock {
        @Override protected com.mojang.serialization.MapCodec<DeviceBlock> codec() {
            return com.mojang.serialization.MapCodec.unit(this);
        }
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
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof FieldDevice device) {
                if (!device.canControl(server)) return InteractionResult.FAIL;
                device.assign(server.getUUID());
                server.openMenu(new SimpleMenuProvider((id, inv, p) -> new FieldMenu(id, inv, pos), getName()), pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
