package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.AstraGTAddon;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IDisplayUIMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.multiblock.BlockPattern;
import com.gregtechceu.gtceu.api.multiblock.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.EnumMap;
import static com.gregtechceu.gtceu.api.multiblock.Predicates.*;
import static cn.minerealms.ImmersiveAstra.station.StationLayout.PHASED;

final class StationMachines {
    static MultiblockMachineDefinition core;
    static final EnumMap<StationModule, MultiblockMachineDefinition> machines = new EnumMap<>(StationModule.class);
    static final EnumMap<StationModule, GTRecipeType> recipes = new EnumMap<>(StationModule.class);

    static void register(RegisterEvent event) {
        if (core != null) return;
        StationCustodyParts.register();
        for (var m : StationModule.values()) if (m.isProcessor())
            recipes.put(m, GTRecipeTypes.register(m.id, "immersiveastra")
                    .setMaxIOSize(5, 1, m == StationModule.MATERIALS ? 1 : 0, 0).setEUIO(IO.IN));
        var model = ResourceLocation.parse("immersiveastra:block/machine/base/station_command");
        core = AstraGTAddon.REGISTRATE.multiblock("s0_orbital_command_core", Core::new)
                .langValue("S-0 Orbital Command Core").rotationState(RotationState.NON_Y_AXIS)
                .allowFlip(false).allowExtendedFacing(false).tier(GTValues.HV)
                .pattern(def -> pattern(def, PHASED)).simpleModel(model).register();
        for (var m : StationModule.values()) {
            var builder = AstraGTAddon.REGISTRATE.multiblock(m.controllerId(true),
                    holder -> m.isProcessor() ? new StationIndustrialBay(holder, m) : new StationServiceModule(holder, m))
                    .langValue(m.name).tier(m.tier).rotationState(RotationState.NON_Y_AXIS)
                    .allowFlip(false).allowExtendedFacing(false).pattern(def -> pattern(m, def, PHASED))
                    .simpleModel(model);
            if (m.isProcessor()) builder.recipeType(recipes.get(m));
            machines.put(m, builder.register());
        }
    }

    static final class Core extends MultiblockControllerMachine implements IDisplayUIMachine {
        Core(IMachineBlockEntity holder) { super(holder); }
    }

    static MultiblockControllerMachine at(ServerLevel level, StationService s, StationModule m) {
        var anchor = StationWing.anchor(s);
        var pos = m == null ? anchor.offset(1,1,0) : m.position(anchor, PHASED);
        if (!level.hasChunkAt(pos) || !(MetaMachine.getMachine(level,pos) instanceof MultiblockControllerMachine machine)
                || !machine.isFormed() || machine.getDefinition() != (m == null ? core : machines.get(m))) return null;
        return machine;
    }

    static BlockPattern pattern(MultiblockMachineDefinition def, StationLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int min = StationTemplate.coreMin(layout);
        int max = StationTemplate.coreMax(layout);
        for (int depth = 0; depth < layout.serviceLength; depth++) {
            String[] rows = new String[max - min + 1];
            for (int y = min; y <= max; y++) {
                var row = new StringBuilder(rows.length);
                for (int x = min; x <= max; x++) {
                    char symbol = StationTemplate.symbol(x, y, depth, layout);
                    if (layout==StationLayout.PHASED && (x==-1 || x==5) && y>=1 && y<=3 && Math.abs(depth-15)<=1)
                        symbol = symbol=='W'?'Q':'q';
                    row.append(symbol);
                }
                rows[y - min] = row.toString();
            }
            pattern.aisle(rows);
        }
        return pattern.where('S', controller(blocks(def.getBlock())))
                .where('Q', blocks(StationSystems.WINDOW.get(),StationSystems.LOCK.get()))
                .where('q', blocks(StationSkin.panels()).or(blocks(StationSkin.ribs())).or(blocks(StationSystems.LOCK.get())))
                .where('D', blocks(StationSkin.decks())).where('W', blocks(StationSystems.WINDOW.get()))
                .where('C', blocks(StationSkin.panels())).where('H', blocks(Blocks.IRON_DOOR))
                .where('R', blocks(StationSkin.ribs()))
                .where('P', any())
                .where('I', blocks(GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock()))
                .where('O', blocks(GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock()))
                .where('F', blocks(GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock()))
                .where('E', blocks(GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock()))
                .where('A', any()).where(' ', any()).build();
    }
    static BlockPattern pattern(StationModule module, MultiblockMachineDefinition definition, StationLayout layout) {
        var pattern = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int min = module.min(layout);
        int max = module.max(layout);
        for (int depth = module.startDepth(layout); depth < module.length(layout); depth++) {
            String[] rows = new String[max - min + 1];
            for (int y = min; y <= max; y++) {
                var row = new StringBuilder(rows.length);
                for (int column = min; column <= max; column++) row.append(module.symbol(column, y, depth, layout));
                rows[y - min] = row.toString();
            }
            pattern.aisle(rows);
        }
        return pattern.where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(StationSkin.panels())).where('F', blocks(StationSkin.decks()))
                .where('W', blocks(StationSystems.WINDOW.get())).where('D', blocks(Blocks.IRON_DOOR))
                .where('R', blocks(StationSkin.ribs()))
                .where('P', blocks(StationSystems.LOCK.get()))
                .where('G', blocks(StationSystems.FIELD.get()))
                .where('E', blocks(StationCustodyParts.alternatives(module, 'E'))).where('I', blocks(StationCustodyParts.alternatives(module, 'I')))
                .where('O', blocks(StationCustodyParts.alternatives(module, 'O'))).where('L', blocks(StationCustodyParts.alternatives(module, 'L')))
                .where('A', any()).where(' ', any()).build();
    }

    static Block part(StationModule module, char symbol) {
        return switch (symbol) {
            case 'E' -> GTMachines.ENERGY_INPUT_HATCH[module.tier].getBlock();
            case 'I' -> GTMachines.ITEM_IMPORT_BUS[module.tier].getBlock();
            case 'O' -> GTMachines.ITEM_EXPORT_BUS[module.tier].getBlock();
            case 'L' -> GTMachines.FLUID_IMPORT_HATCH[module.tier].getBlock();
            default -> throw new IllegalArgumentException("Unknown station hatch " + symbol);
        };
    }

}
