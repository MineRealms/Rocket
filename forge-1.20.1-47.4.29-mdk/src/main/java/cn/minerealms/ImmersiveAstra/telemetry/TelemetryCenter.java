package cn.minerealms.ImmersiveAstra.telemetry;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GlassBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.RegistryObject;

import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class TelemetryCenter {
    public static final RegistryObject<Block> SHELL = block("telemetry_shell", () -> new Block(metal()));
    public static final RegistryObject<Block> GLASS = block("telemetry_glass",
            () -> new GlassBlock(Block.Properties.of().noOcclusion().strength(.6f).sound(SoundType.GLASS)));
    public static final RegistryObject<Block> LIGHT = block("telemetry_light", () -> new Block(metal().lightLevel(state -> 13)));
    public static final RegistryObject<Block> DESK = block("telemetry_desk", DisplayBlock::new);
    public static final RegistryObject<Block> WALL_DISPLAY = block("telemetry_wall_display", DisplayBlock::new);
    public static final RegistryObject<Block> RACK = block("telemetry_rack", () -> new Block(metal()));
    public static final RegistryObject<Item> PAD = ExampleMod.ITEMS.register("telemetry_pad", TelemetryPad::new);
    static MultiblockMachineDefinition controller;

    private TelemetryCenter() {}
    public static void initBlocks() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(MachineDefinition.class, TelemetryCenter::registerMachine);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(TelemetryAssets.class);
    }

    public static java.util.List<net.minecraft.world.level.ItemLike> displayItems() {
        return java.util.List.of(controller.getBlock(), SHELL.get(), GLASS.get(), LIGHT.get(), DESK.get(),
                WALL_DISPLAY.get(), RACK.get(), PAD.get());
    }

    private static void registerMachine(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        controller = LaunchComplexRegistration.REGISTRATE.multiblock("telemetry_center", TelemetryCenterMachine::new)
                .langValue("Telemetry Center").tier(GTValues.EV).rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> {
                    var shape = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
                    for (int z = 0; z < TelemetryLayout.DEPTH; z++) shape.aisle(TelemetryLayout.aisle(z));
                    return shape.where('S', controller(blocks(definition.getBlock())))
                            .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.EV].getBlock()))
                            .where('C', blocks(SHELL.get())).where('G', blocks(GLASS.get()))
                            .where('L', blocks(LIGHT.get())).where('D', blocks(DESK.get()))
                            .where('M', blocks(WALL_DISPLAY.get())).where('R', blocks(RACK.get()))
                            .where('A', air()).where(' ', any()).build();
                }).workableCasingModel(ResourceLocation.parse("gtceu:block/casings/solid/machine_casing_solid_steel"),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
    }

    public static void recipes(Consumer<FinishedRecipe> recipes) {
        var assembler = GTRecipeTypes.ASSEMBLER_RECIPES;
        assembler.recipeBuilder(id("telemetry/controller")).inputItems(GTMachines.HULL[GTValues.EV].asStack())
                .inputItems(CustomTags.EV_CIRCUITS, 4).inputItems(GTItems.SENSOR_EV.asStack(2))
                .inputItems(cn.minerealms.ImmersiveAstra.hv.gt.HvMachines.TELEMETRY.asStack())
                .outputItems(controller.asStack()).EUt(GTValues.VA[GTValues.EV]).duration(560).save(recipes);
        assembler.recipeBuilder(id("telemetry/pad")).inputItems(CustomTags.EV_CIRCUITS, 1)
                .inputItems(GTItems.SENSOR_EV.asStack()).inputItems(GTItems.BATTERY_HV_LITHIUM.asStack())
                .inputItems(GTItems.TOOL_DATA_STICK.asStack()).outputItems(PAD.get().getDefaultInstance())
                .EUt(GTValues.VA[GTValues.EV]).duration(340).save(recipes);
        assembler.recipeBuilder(id("telemetry/shell")).inputItems(GTBlocks.CASING_STEEL_SOLID.asStack(4))
                .outputItems(SHELL.get().asItem(), 16).EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/glass")).inputItems(net.minecraft.world.item.Items.TINTED_GLASS, 8)
                .inputItems(GTBlocks.CASING_STEEL_SOLID.asStack()).outputItems(GLASS.get().asItem(), 12)
                .EUt(GTValues.VA[GTValues.HV]).duration(160).save(recipes);
        assembler.recipeBuilder(id("telemetry/lights")).inputItems(SHELL.get().asItem(), 4)
                .inputItems(net.minecraft.world.item.Items.GLOWSTONE, 2).outputItems(LIGHT.get().asItem(), 8)
                .EUt(GTValues.VA[GTValues.HV]).duration(140).save(recipes);
        assembler.recipeBuilder(id("telemetry/desks")).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(DESK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/displays")).inputItems(GLASS.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(WALL_DISPLAY.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(180).save(recipes);
        assembler.recipeBuilder(id("telemetry/racks")).inputItems(SHELL.get().asItem(), 6).inputItems(CustomTags.HV_CIRCUITS, 1)
                .outputItems(RACK.get().asItem(), 12).EUt(GTValues.VA[GTValues.HV]).duration(200).save(recipes);
    }

    public static Block expected(char symbol) {
        return switch (symbol) {
            case 'C' -> SHELL.get();
            case 'G' -> GLASS.get();
            case 'L' -> LIGHT.get();
            case 'D' -> DESK.get();
            case 'M' -> WALL_DISPLAY.get();
            case 'R' -> RACK.get();
            default -> null;
        };
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

    private static Block.Properties metal() {
        return Block.Properties.of().strength(4, 10).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> factory) {
        var block = ExampleMod.BLOCKS.register(name, factory);
        ExampleMod.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    private static final class DisplayBlock extends Block {
        private DisplayBlock() { super(metal()); }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (player instanceof ServerPlayer server) TelemetryPad.openConsole(server, pos, hand);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
