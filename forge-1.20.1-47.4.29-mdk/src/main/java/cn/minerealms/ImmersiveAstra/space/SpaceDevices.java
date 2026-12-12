package cn.minerealms.ImmersiveAstra.space;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SpaceDevices {
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    public static final RegistryObject<Block> HEATER = ExampleMod.BLOCKS.register("space_heater",
            () -> new DeviceBlock(SpaceFields.Kind.HEAT, 10));
    public static final RegistryObject<Block> GRAVITY_GENERATOR = ExampleMod.BLOCKS.register("gravity_generator",
            () -> new DeviceBlock(SpaceFields.Kind.GRAVITY, 0));
    public static final RegistryObject<Item> HEATER_ITEM = registerBlockItem(HEATER);
    public static final RegistryObject<Item> GRAVITY_GENERATOR_ITEM = registerBlockItem(GRAVITY_GENERATOR);
    public static final RegistryObject<Item> GRAVITY_CHIP = ExampleMod.ITEMS.register("gravity_chip",
            () -> new Item(new Item.Properties()));
    private static final RegistryObject<BlockEntityType<DeviceEntity>> DEVICE_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("space_field_device", () -> BlockEntityType.Builder.of(DeviceEntity::new,
                    HEATER.get(), GRAVITY_GENERATOR.get()).build(null));

    private SpaceDevices() {}

    public static void register(IEventBus bus) {
        BLOCK_ENTITIES.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        output.accept(HEATER_ITEM.get());
        output.accept(GRAVITY_GENERATOR_ITEM.get());
        output.accept(GRAVITY_CHIP.get());
    }

    private static RegistryObject<Item> registerBlockItem(RegistryObject<Block> block) {
        return ExampleMod.ITEMS.register(block.getId().getPath(),
                () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static final class DeviceBlock extends BaseEntityBlock {
        private final SpaceFields.Kind kind;

        private DeviceBlock(SpaceFields.Kind kind, int light) {
            super(Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL).strength(3.5f, 6f)
                    .requiresCorrectToolForDrops().lightLevel(state -> light));
            this.kind = kind;
        }

        @Override public RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new DeviceEntity(pos, state);
        }

        @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
            super.onPlace(state, level, pos, oldState, moved);
            if (!state.is(oldState.getBlock())) SpaceFields.add(level, kind, pos);
        }

        @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
            if (state.is(replacement.getBlock())) {
                super.onRemove(state, level, pos, replacement, moved);
                return;
            }
            SpaceFields.remove(level, kind, pos);
            super.onRemove(state, level, pos, replacement, moved);
            if (kind == SpaceFields.Kind.HEAT) SpaceEnvironment.exposeField(level, pos);
        }
    }

    private static final class DeviceEntity extends BlockEntity {
        private final SpaceFields.Kind kind;

        private DeviceEntity(BlockPos pos, BlockState state) {
            super(DEVICE_BLOCK_ENTITY.get(), pos, state);
            kind = ((DeviceBlock) state.getBlock()).kind;
        }

        @Override public void onLoad() {
            super.onLoad();
            if (level != null) SpaceFields.add(level, kind, worldPosition);
        }

        @Override public void setRemoved() {
            if (level != null) SpaceFields.remove(level, kind, worldPosition);
            super.setRemoved();
        }

        @Override public void onChunkUnloaded() {
            if (level != null) SpaceFields.remove(level, kind, worldPosition);
            super.onChunkUnloaded();
        }
    }
}
