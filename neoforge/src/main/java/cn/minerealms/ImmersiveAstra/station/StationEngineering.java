package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorModules;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;
import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

final class StationEngineering {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    static final DeferredItem<Item> NODE_KIT = ITEMS.registerSimpleItem("station_node_kit");
    static final DeferredItem<Item> CARGO_KIT = ITEMS.registerSimpleItem("station_cargo_kit");
    static final DeferredItem<Item> DIAGNOSTIC = ITEMS.register("station_diagnostic", Diagnostic::new);
    static final DeferredItem<BlockItem> FIELD_PANEL_ITEM = ITEMS.registerSimpleBlockItem(StationSystems.FIELD);
    static final DeferredItem<Item> KIT = ITEMS.registerSimpleItem("s0_station_kit");
    static final DeferredItem<Item> PACK = ITEMS.registerSimpleItem(StationMaterials.STRUCTURAL_PACK);
    static final DeferredItem<Item> UPPER_DECK = ITEMS.registerSimpleItem("upper_deck_kit");
    static final DeferredItem<Item> LOWER_DECK = ITEMS.registerSimpleItem("lower_deck_kit");
    static final DeferredItem<Item> VACUUM_BLANK = ITEMS.registerSimpleItem("vacuum_brazed_blank");
    static final DeferredItem<Item> BERTH_GUIDE = ITEMS.registerSimpleItem("orbital_berth_guide");
    static final DeferredBlock<Block> RADIATOR = BLOCKS.registerSimpleBlock("station_radiator", metal());
    static final DeferredBlock<Block> COUPLER = BLOCKS.registerSimpleBlock("station_power_coupler", metal());
    static final DeferredItem<BlockItem> RADIATOR_ITEM = ITEMS.registerSimpleBlockItem(RADIATOR);
    static final DeferredItem<BlockItem> POWER_COUPLER_ITEM = ITEMS.registerSimpleBlockItem(COUPLER);

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(5,15).pushReaction(PushReaction.BLOCK).sound(SoundType.METAL);
    }

    static final DeferredBlock<Block> RIB_T = BLOCKS.register("cabin_frame_t", () -> new CabinFrame('t'));
    static final DeferredBlock<Block> RIB_U = BLOCKS.register("cabin_frame_u", () -> new CabinFrame('u'));
    static final DeferredBlock<Block> RIB_V = BLOCKS.register("cabin_frame_v", () -> new CabinFrame('v'));
    static final DeferredBlock<Block> MANIPULATOR = BLOCKS.register("cabin_manipulator", CabinArm::new);
    static void init(IEventBus bus) {
        BLOCKS.register(bus);
        bus.addListener(CabinPlatform::register);
        ITEMS.register(bus);
    }

    static GTRecipeBuilder assembler(String name, int tier, int duration) {
        return GTRecipeBuilder.of(ResourceLocation.parse("immersiveastra:station_engineering/" + name),
                GTRecipeTypes.ASSEMBLER_RECIPES).duration(duration).EUt(VA[tier]);
    }

    static GTRecipeBuilder line(String name, int tier, int duration) {
        return GTRecipeBuilder.of(ResourceLocation.parse("immersiveastra:station_engineering/" + name),
                GTRecipeTypes.ASSEMBLY_LINE_RECIPES).duration(duration).EUt(VA[tier])
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(576));
    }

    static final DeferredItem<Item> CABIN_CORE = ITEMS.register("cabin_core", CabinCore::new);

    static final class Diagnostic extends Item {
        Diagnostic() { super(new Properties().stacksTo(1)); }

        @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
                net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
            if (player instanceof net.minecraft.server.level.ServerPlayer actor) {
                if (player.isShiftKeyDown()) {
                    CabinPlatform.open(actor);
                    return net.minecraft.world.InteractionResultHolder.consume(player.getItemInHand(hand));
                }
                var s = StationSystems.stationAt(actor.serverLevel(), actor.blockPosition());
                if (s == null) StationWing.message(actor,"not_available");
                else {
                    if (!s.visit(player.getUUID())) StationWing.message(actor,"private");
                    else {
                        s.status(actor);
                        actor.displayClientMessage(net.minecraft.network.chat.Component.translatable("astra.station.diagnostic",
                                StationSystems.breathable(actor.serverLevel(),actor.blockPosition()) ? 101 : 0, s.solar,
                                s.coolers, Math.max(0,s.deck+1), StationGravity.scale(actor)),false);
                    }
                }
            }
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
        }
    }

    static void recipes(RecipeOutput provider) {
        assembler("airlock_controller", HV, 240)
                .inputItems(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME_ITEM.get(),4)
                .inputItems(GTItems.ELECTRIC_PISTON_HV.get()).inputItems(CustomTags.HV_CIRCUITS,1)
                .outputItems(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER_ITEM.get()).save(provider);
        assembler("annex_node", EV, 280).inputItems(StationSystems.CASING_ITEM.get(), 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(GTItems.SENSOR_EV.get()).outputItems(NODE_KIT.get()).save(provider);
        assembler("annex_cargo", EV, 320).inputItems(StationSystems.CASING_ITEM.get(), 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(GTItems.CONVEYOR_MODULE_EV.get()).outputItems(CARGO_KIT.get()).save(provider);
        line("field_panel", LuV, 670).scannerResearch(POWER_COUPLER_ITEM.get().getDefaultInstance())
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get())
                .inputItems(GTItems.FIELD_GENERATOR_LuV.get()).inputItems(GTItems.SENSOR_LuV.get())
                .inputItems(plate, GTMaterials.NiobiumTitanium,4).outputItems(FIELD_PANEL_ITEM.get()).save(provider);
        assembler("diagnostic", HV, 240).inputItems(GTItems.SENSOR_HV.get()).inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(plate, GTMaterials.Aluminium, 2).outputItems(DIAGNOSTIC.get()).save(provider);
        assembler("hull_pack", HV, 480).inputItems(StationSystems.CASING_ITEM.get(), 16)
                .inputItems(StationSystems.RIB_ITEM.get(), 16)
                .inputItems(plate, GTMaterials.Steel, 8).inputItems(Blocks.GLASS.asItem(), 2)
                .inputItems(StationSystems.BULKHEAD_ITEM.get(), 1).outputItems(PACK.get()).save(provider);
        assembler("spine", HV, 900).inputItems(StationSystems.FRAME.get(), 8)
                .inputItems(StationParts.CORE.get())
                .inputItems(GTMachines.HULL[HV].asStack()).inputItems(GTItems.SENSOR_HV.get(), 2)
                .inputItems(CustomTags.HV_CIRCUITS, 4).outputItems(KIT.get()).save(provider);
        line("deck_upper", LuV, 600).researchWithoutRecipe(HeavyElevatorModules.LOAD_RING_RESEARCH)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 2)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get())
                .inputItems(GTItems.ELECTRIC_PISTON_LuV.get(), 2).outputItems(UPPER_DECK.get()).save(provider);
        line("deck_lower", ZPM, 800).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 4)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ROBOT_ARM_ZPM.get()).outputItems(LOWER_DECK.get()).save(provider);
        assembler("radiator", IV, 480).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2).inputItems(plate, GTMaterials.Aluminium, 4)
                .outputItems(RADIATOR_ITEM.get(), 3).save(provider);
        assembler("power_coupler", IV, 500).inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(GTItems.VOLTAGE_COIL_IV.get(), 2).inputItems(GTItems.SENSOR_IV.get())
                .inputItems(plate, GTMaterials.TungstenSteel, 4).outputItems(POWER_COUPLER_ITEM.get()).save(provider);
        craft(StationMachines.recipes.get(ASSEMBLY), "mount", ASSEMBLY, 300)
                .circuitMeta(1).inputItems(plate, GTMaterials.TungstenSteel, 4)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .outputItems(StationModules.MOUNT.get(), 4).save(provider);
        craft(StationMachines.recipes.get(ASSEMBLY), "calibrated_rail", ASSEMBLY, 480).circuitMeta(1)
                .addData("gravity", true)
                .inputItems(StationModules.MOUNT.get(), 2).inputItems(plate, GTMaterials.Titanium, 4)
                .outputItems(StationModules.RAIL.get(), 4).save(provider);
        loadRing("load_ring", 600).inputItems(plate, GTMaterials.Titanium, 4).save(provider);
        var inconel = AstraIndustryRecipes.optionalPlate(ResourceLocation.parse("gtca:inconel_690"));
        if (inconel != null) {
            loadRing("load_ring_inconel_690", 480).inputItems(inconel, 4).save(provider);
        }

        thermalPanel("thermal_panel", 460).inputItems(plate, GTMaterials.Aluminium, 4).save(provider);
        var kaolinite = AstraIndustryRecipes.optionalItem("gtnn", ResourceLocation.parse("gtceu:kaolinite_dust"));
        var wollastonite = AstraIndustryRecipes.optionalItem("gtnn", ResourceLocation.parse("gtceu:wollastonite_dust"));
        if (kaolinite != null && wollastonite != null) {
            thermalPanel("thermal_panel_ceramic", 380)
                    .inputItems(kaolinite, 4).inputItems(wollastonite, 2).save(provider);
        }
        craft(StationMachines.recipes.get(ASSEMBLY), "bulkhead_batch", ASSEMBLY, 320)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(StationSystems.CASING_ITEM.get(), 4)
                .inputItems(plate, GTMaterials.Rubber, 4)
                .outputItems(StationSystems.BULKHEAD_ITEM.get(), 8).save(provider);
        craft(StationMachines.recipes.get(MATERIALS), "vacuum_baffles", MATERIALS, 600)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 4)
                .inputItems(plate, GTMaterials.TungstenSteel, 4).inputItems(plate, GTMaterials.Iridium, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(AstraIndustryRecipes.VACUUM_BAFFLE.get(), 8).save(provider);
        craft(StationMachines.recipes.get(MATERIALS), "microgravity_substrate", MATERIALS, 700)
                .inputItems(StationModules.RAIL.get(), 2).inputItems(plate, GTMaterials.NiobiumTitanium, 4)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(StationModules.SUBSTRATE.get(), 4).save(provider);
        craft(StationMachines.recipes.get(MATERIALS), "microgravity_substrate_from_matrix", MATERIALS, 700)
                .inputItems(StationModules.MATRIX.get()).inputItems(Propulsion.SEAL.get(), 2)
                .outputItems(StationModules.SUBSTRATE.get(), 4).save(provider);
        craft(StationMachines.recipes.get(MATERIALS), "cryogenic_manifolds", MATERIALS, 780)
                .inputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get())
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2)
                .inputItems(GTItems.ELECTRIC_PUMP_LuV.get(), 2)
                .inputItems(plate, GTMaterials.NiobiumTitanium, 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2).save(provider);
        craft(StationMachines.recipes.get(PRECISION), "precision_linear_drive", PRECISION, 1400)
                .inputItems(StationModules.SUBSTRATE.get(), 2).inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get(), 2).inputItems(GTItems.SENSOR_ZPM.get(), 2)
                .inputItems(CustomTags.ZPM_CIRCUITS, 2)
                .outputItems(AstraIndustryRecipes.LINEAR_DRIVE.get(), 3).save(provider);
        craft(StationMachines.recipes.get(PRECISION), "precision_linear_drive_from_feed", PRECISION, 1400)
                .inputItems(StationModules.SUBSTRATE.get(), 2).inputItems(StationModules.FEED.get())
                .outputItems(AstraIndustryRecipes.LINEAR_DRIVE.get(), 3).save(provider);
        craft(StationMachines.recipes.get(SMELTERY), "refined_alloy", SMELTERY, 680)
                .inputItems(cn.minerealms.ImmersiveAstra.lunar.SurveyTools.CONCENTRATE.get(),2)
                .inputItems(plate, GTMaterials.Titanium,2).inputItems(plate, GTMaterials.Molybdenum, 2).outputItems(StationModules.ALLOY.get(), 2).save(provider);
        craft(StationMachines.recipes.get(MATERIALS), "brazed_blank", MATERIALS, 740).inputItems(StationModules.ALLOY.get(), 2)
                .inputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 2)
                .inputFluids(GTMaterials.Polybenzimidazole.getFluid(288))
                .outputItems(VACUUM_BLANK.get(), 2).save(provider);
        craft(StationMachines.recipes.get(PRECISION), "berth_guide", PRECISION, 1060).inputItems(VACUUM_BLANK.get(), 2)
                .inputItems(AstraIndustryRecipes.LINEAR_DRIVE.get()).inputItems(GTItems.SENSOR_ZPM.get())
                .outputItems(BERTH_GUIDE.get()).save(provider);

    }

    private static GTRecipeBuilder loadRing(String path, int duration) {
        return craft(StationMachines.recipes.get(ASSEMBLY), path, ASSEMBLY, duration)
                .addData("gravity", true)
                .inputItems(StationModules.MOUNT.get(), 2)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .outputItems(AstraIndustryRecipes.ORBITAL_LOAD_RING.get(), 2);
    }

    private static GTRecipeBuilder thermalPanel(String path, int duration) {
        return craft(StationMachines.recipes.get(ASSEMBLY), path, ASSEMBLY, duration)
                .inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2)
                .inputItems(plate, GTMaterials.Copper, 4)
                .outputItems(AstraIndustryRecipes.ORBITAL_THERMAL_PANEL.get(), 4);
    }

    private static GTRecipeBuilder craft(GTRecipeType type, String path, StationModule module, int duration) {
        var batch = GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath("immersiveastra", "station_modules/" + path), type)
                .duration(duration);
        // The LuV materials bay runs four IV channels at a combined 30,720 EU/t.
        return module == MATERIALS ? batch.EUt(VA[IV], 4) : batch.EUt(VA[module.tier]);
    }

}
