package cn.minerealms.ImmersiveAstra.docking.gt;

import cn.minerealms.ImmersiveAstra.belt.vessel.VesselDocks;
import cn.minerealms.ImmersiveAstra.belt.vessel.Vessels;
import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.docking.DockContent;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.FactoryBlockPattern;
import com.gregtechceu.gtceu.api.pattern.MultiblockWorldSavedData;
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.machines.GTResearchMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.*;
import static com.gregtechceu.gtceu.api.pattern.Predicates.*;

public final class DockMachines {
    private static final int TIERS = 5;
    private static final MultiblockMachineDefinition[] STATION = new MultiblockMachineDefinition[TIERS + 1];
    private static final MultiblockMachineDefinition[] CORE = new MultiblockMachineDefinition[TIERS + 1];
    private static final Map<String, BlockPos> STATION_PORTS = interfaces(DockLayout.station());
    private static final Map<String, BlockPos> SHIP_PORTS = interfaces(DockLayout.hull());
    private static final String[] MARKS = {"", "I", "II", "III", "IV", "V"};
    private static final ResourceLocation TYPE = id("vessel_docking");
    private static GTRecipeType recipeType;

    private DockMachines() {}

    public static void init(IEventBus bus) {
        bus.addGenericListener(GTRecipeType.class, DockMachines::registerType);
        bus.addGenericListener(MachineDefinition.class, DockMachines::registerMachines);
        MinecraftForge.EVENT_BUS.addListener(DockMachines::interact);
    }

    private static void registerType(GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event) {
        recipeType = new GTRecipeType(TYPE, GTRecipeTypes.MULTIBLOCK).setMaxIOSize(0, 0, 0, 0);
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, TYPE, recipeType);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, TYPE, new GTRecipeSerializer());
        event.register(TYPE, recipeType);
    }

    private static void registerMachines(GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event) {
        for (int tier = 1; tier <= TIERS; tier++) {
            STATION[tier] = register(tier, false);
            CORE[tier] = register(tier, true);
        }
    }

    private static MultiblockMachineDefinition register(int tier, boolean ship) {
        return LaunchComplexRegistration.REGISTRATE.multiblock(
                        (ship ? "vessel_core_mk" : "vessel_dock_mk") + tier,
                        holder -> new DockController(holder, tier, ship))
                .langValue((ship ? "Vessel Core Mk " : "Vessel Docking Controller Mk ") + MARKS[tier])
                .tier(voltageTier(tier)).recipeType(recipeType)
                .rotationState(RotationState.NON_Y_AXIS).allowFlip(false).allowExtendedFacing(false)
                .pattern(definition -> pattern(definition, tier, ship))
                .workableCasingModel(id("block/vessel_shell_mk" + tier),
                        ResourceLocation.parse("gtceu:block/multiblock/assembly_line"))
                .register();
    }

    private static BlockPattern pattern(MultiblockMachineDefinition definition, int tier, boolean ship) {
        var builder = FactoryBlockPattern.start(RelativeDirection.RIGHT, RelativeDirection.UP, RelativeDirection.BACK);
        int halfWidth = ship ? 2 : 6;
        int halfHeight = ship ? 2 : 5;
        Map<BlockPos, String> layout = ship ? DockLayout.hull() : DockLayout.station();
        for (int z = ship ? -5 : -12; z <= (ship ? -3 : -8); z++) {
            String[] rows = new String[halfHeight * 2 + 1];
            for (int y = -halfHeight; y <= halfHeight; y++) {
                StringBuilder row = new StringBuilder(halfWidth * 2 + 1);
                for (int x = -halfWidth; x <= halfWidth; x++) {
                    if (Math.abs(x) < 2 && Math.abs(y) < 2) row.append('V');
                    else row.append(symbol(layout.get(new BlockPos(x, y, z))));
                }
                rows[y + halfHeight] = row.toString();
            }
            builder.aisle(rows);
        }

        Block casing = namedBlock("vessel_shell_mk" + tier);
        builder.where('V', air()).where('.', any())
                .where('S', controller(blocks(definition.getBlock())))
                .where('C', blocks(casing))
                .where('I', blocks(port("import_item", tier, ship).getBlock()))
                .where('O', blocks(port("export_item", tier, ship).getBlock()))
                .where('F', blocks(port("import_fluid", tier, ship).getBlock()))
                .where('G', blocks(port("export_fluid", tier, ship).getBlock()))
                .where('E', blocks(port("energy", tier, ship).getBlock()));
        if (!ship) {
            Block[] frames = new Block[TIERS + 1 - tier];
            for (int i = tier; i <= TIERS; i++) frames[i - tier] = namedBlock("vessel_frame_mk" + i);
            builder.where('T', blocks(frames)).where('A', blocks(namedBlock("vessel_arm_base")))
                    .where('M', abilities(PartAbility.MAINTENANCE))
                    .where('D', blocks(GTResearchMachines.BASIC_DATA_ACCESS_HATCH.getBlock(),
                            GTResearchMachines.DATA_ACCESS_HATCH.getBlock(), GTResearchMachines.ADVANCED_DATA_ACCESS_HATCH.getBlock()));
        }
        return builder.build();
    }

    private static char symbol(String type) {
        if (type == null) return '.';
        return switch (type) {
            case "controller", "core" -> 'S';
            case "machine", "sleeve" -> 'C';
            case "rib", "rail", "web" -> 'T';
            case "arm_base" -> 'A';
            case "import_item" -> 'I';
            case "export_item" -> 'O';
            case "import_fluid" -> 'F';
            case "export_fluid" -> 'G';
            case "energy" -> 'E';
            case "maintenance" -> 'M';
            case "data" -> 'D';
            default -> '.';
        };
    }

    private static Map<String, BlockPos> interfaces(Map<BlockPos, String> layout) {
        Map<String, BlockPos> result = new LinkedHashMap<>();
        layout.forEach((pos, type) -> {
            if ("IOFGE".indexOf(symbol(type)) >= 0) result.put(type, pos);
        });
        return Map.copyOf(result);
    }

    private static int voltageTier(int tier) {
        return GTValues.IV + tier - 1;
    }

    private static MachineDefinition port(String type, int tier, boolean ship) {
        int v = voltageTier(tier);
        return switch (type) {
            case "controller" -> STATION[tier];
            case "core" -> CORE[tier];
            case "import_item" -> ship ? GTMachines.ITEM_EXPORT_BUS[v] : GTMachines.ITEM_IMPORT_BUS[v];
            case "export_item" -> ship ? GTMachines.ITEM_IMPORT_BUS[v] : GTMachines.ITEM_EXPORT_BUS[v];
            case "import_fluid" -> ship ? GTMachines.FLUID_EXPORT_HATCH[v] : GTMachines.FLUID_IMPORT_HATCH[v];
            case "export_fluid" -> ship ? GTMachines.FLUID_IMPORT_HATCH[v] : GTMachines.FLUID_EXPORT_HATCH[v];
            case "energy" -> ship ? GTMachines.ENERGY_OUTPUT_HATCH[v] : GTMachines.ENERGY_INPUT_HATCH[v];
            case "maintenance" -> GTMachines.MAINTENANCE_HATCH;
            case "data" -> GTResearchMachines.BASIC_DATA_ACCESS_HATCH;
            default -> null;
        };
    }

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("immersiveastra", key);
    }

    private static Block namedBlock(String key) {
        return "s0_window".equals(key) ? BuiltInRegistries.BLOCK.get(id(key)) : DockContent.block(key);
    }

    private static Item namedItem(String key) {
        return DockContent.item(key);
    }

    public static BlockState shipBlock(ServerLevel inner, BlockPos local, String type, int tier) {
        MachineDefinition port = port(type, tier, true);
        if (port != null) {
            Direction facing = switch (type) {
                case "import_item", "import_fluid" -> Direction.WEST;
                case "export_item", "export_fluid" -> Direction.EAST;
                case "energy" -> Direction.DOWN;
                default -> Direction.NORTH;
            };
            return facing(port, facing);
        }
        String name = switch (type) {
            case "frame" -> "vessel_frame_mk" + tier;
            case "machine" -> "vessel_shell_mk" + tier;
            case "glass" -> "s0_window";
            case "rcs" -> tier >= 4 ? "vessel_plasma_rcs" : tier >= 2 ? "vessel_electric_rcs" : "vessel_rcs";
            default -> "vessel_" + type;
        };
        return namedBlock(name).defaultBlockState();
    }

    public static BlockState stationBlock(String type, int tier, Direction forward) {
        MachineDefinition port = port(type, tier, false);
        if (port != null) return facing(port, forward.getOpposite());
        String name = switch (type) {
            case "rib", "rail", "web" -> "vessel_frame_mk" + tier;
            case "sleeve" -> "vessel_shell_mk" + tier;
            case "arm_base" -> "vessel_arm_base";
            default -> throw new IllegalArgumentException("Unknown vessel dock part " + type);
        };
        return namedBlock(name).defaultBlockState();
    }

    private static BlockState facing(MachineDefinition machine, Direction facing) {
        BlockState state = machine.getBlock().defaultBlockState();
        var property = machine.getRotationState().property;
        return property != null && state.hasProperty(property) && property.getPossibleValues().contains(facing)
                ? state.setValue(property, facing) : state;
    }

    private static DockController findController(ServerLevel level, BlockPos pos, boolean ship) {
        if (level.hasChunkAt(pos) && MetaMachine.getMachine(level, pos) instanceof DockController dock
                && dock.ship == ship && dock.usableHere()) {
            return dock;
        }
        return null;
    }

    public static UUID serial(ServerLevel level, BlockPos pos) {
        DockController dock = findController(level, pos, false);
        return dock == null ? null : dock.serial();
    }

    public static boolean bindPort(ServerLevel level, BlockPos pos, UUID serial) {
        DockController dock = findController(level, pos, false);
        return dock != null && serial != null && serial.equals(dock.serial()) && dock.bind(serial);
    }

    public static boolean bindCore(ServerLevel inner, BlockPos origin, UUID serial) {
        if (!inner.dimension().equals(Vessels.WORLD)) return false;
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        return core != null && core.bind(serial);
    }

    public static UUID coreSerial(ServerLevel inner, BlockPos origin) {
        if (!inner.dimension().equals(Vessels.WORLD)) return null;
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        return core == null ? null : core.boundSerial();
    }

    public static Direction forward(ServerLevel level, BlockPos pos) {
        DockController dock = findController(level, pos, false);
        return dock == null ? Direction.SOUTH : dock.getFrontFacing().getOpposite();
    }

    public static boolean ready(ServerLevel level, BlockPos pos, int tier) {
        DockController dock = findController(level, pos, false);
        if (dock == null || dock.tier != tier || !dock.getRecipeLogic().isWorkingEnabled()) return false;
        Direction forward = dock.getFrontFacing().getOpposite();
        return loaded(level, DockLayout.origin(pos, forward), forward, false) && formed(level, dock);
    }

    public static boolean portPowered(ServerLevel level, BlockPos pos, int tier) {
        if (!ready(level, pos, tier)) return false;
        var dock = findController(level, pos, false);
        return part(dock, "energy") instanceof EnergyHatchPartMachine power && power.isWorkingEnabled()
                && power.getControllers().size() == 1 && power.getControllers().contains(dock)
                && power.energyContainer.getEnergyStored() > 0;
    }

    public static boolean shipReady(ServerLevel inner, BlockPos origin, int tier) {
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        return core != null && core.tier == tier && core.getFrontFacing() == Direction.NORTH
                && loaded(inner, origin, Direction.SOUTH, true) && formed(inner, core);
    }

    private static boolean loaded(ServerLevel level, BlockPos origin, Direction forward, boolean ship) {
        int halfWidth = ship ? 2 : 6;
        int minZ = ship ? -5 : -12;
        int maxZ = ship ? -3 : -8;
        for (int x : new int[]{-halfWidth, halfWidth}) {
            for (int z : new int[]{minZ, maxZ}) {
                if (!level.hasChunkAt(origin.offset(DockLayout.rotate(new BlockPos(x, 0, z), forward)))) return false;
            }
        }
        return true;
    }

    private static boolean formed(ServerLevel level, DockController machine) {
        if (machine.isFormed() && !machine.getMultiblockState().hasError()) return true;
        if (!level.getServer().isSameThread()) return false;
        var lock = machine.getPatternLock();
        if (!lock.tryLock()) return false;
        try {
            if (!machine.checkPattern()) return false;
            machine.setFlipped(machine.getMultiblockState().isNeededFlip());
            machine.onStructureFormed();
            var data = MultiblockWorldSavedData.getOrCreate(level);
            data.addMapping(machine.getMultiblockState());
            data.removeAsyncLogic(machine);
            return true;
        } finally {
            lock.unlock();
        }
    }

    static MetaMachine part(DockController machine, String type) {
        var level = (ServerLevel) machine.getLevel();
        Direction forward = machine.ship ? Direction.SOUTH : machine.getFrontFacing().getOpposite();
        BlockPos origin = machine.ship
                ? machine.getPos().subtract(DockLayout.CORE) : DockLayout.origin(machine.getPos(), forward);
        var parts = machine.ship ? SHIP_PORTS : STATION_PORTS;
        BlockPos pos = origin.offset(DockLayout.rotate(parts.get(type), forward));
        if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(port(type, machine.tier, machine.ship).getBlock())) return null;
        return MetaMachine.getMachine(level, pos);
    }

    public static boolean consumeKit(ServerLevel level, BlockPos pos, int tier, ServerPlayer player, boolean simulate) {
        return consumeKit(level, pos, tier, player, simulate, null);
    }

    public static boolean consumeKit(ServerLevel level, BlockPos pos, int tier, ServerPlayer player, boolean simulate,
                                     java.util.function.Predicate<net.minecraft.nbt.ListTag> record) {
        if (!ready(level, pos, tier)) return false;
        DockController dock = findController(level, pos, false);
        if (dock.bound()) return false;
        if (player.isCreative()) return true;
        if (!portPowered(level, pos, tier)) return false;

        Map<Item, Integer> need = new LinkedHashMap<>();
        DockLayout.hull().forEach((local, type) -> need.merge(shipBlock(level, local, type, tier).getBlock().asItem(), 1, Integer::sum));
        need.merge(namedItem("vessel_small_engine_mk" + tier), 1, Integer::sum);
        if (need.containsKey(Blocks.AIR.asItem())) return false;

        MetaMachine feed = part(dock, "import_item");
        var bus = feed instanceof ItemBusPartMachine input && input.isWorkingEnabled()
                && input.getControllers().size() == 1 && input.getControllers().contains(dock) ? input.getInventory() : null;
        var inventory = player.getInventory();
        ArrayList<Debit> debits = new ArrayList<>();
        if (bus != null) {
            for (int slot = 0; slot < bus.getSlots(); slot++) reserve(bus.getStackInSlot(slot), slot, true, need, debits);
        }
        for (int slot = 0; slot < inventory.items.size(); slot++) reserve(inventory.getItem(slot), slot, false, need, debits);
        if (!need.isEmpty()) return false;
        if (!simulate) {
            if (record != null) {
                var entries = new net.minecraft.nbt.ListTag();
                for (Debit debit : debits) {
                    var row = new net.minecraft.nbt.CompoundTag();
                    row.putBoolean("Bus", debit.bus);
                    row.putInt("Slot", debit.slot);
                    row.putString("Item", BuiltInRegistries.ITEM.getKey(debit.original.getItem()).toString());
                    row.putInt("Before", debit.original.getCount());
                    row.putInt("Debit", debit.count);
                    entries.add(row);
                }
                if (!record.test(entries)) return false;
            }
            for (Debit debit : debits) {
                var current = debit.bus ? bus.getStackInSlot(debit.slot) : inventory.getItem(debit.slot);
                if (!ItemStack.isSameItemSameTags(current, debit.original)
                        || current.getCount() != debit.original.getCount())
                    throw new IllegalStateException("Commissioning material changed during debit");
                if (debit.bus) {
                    ItemStack stack = bus.getStackInSlot(debit.slot).copy();
                    stack.shrink(debit.count);
                    bus.setStackInSlot(debit.slot, stack);
                } else {
                    inventory.removeItem(debit.slot, debit.count);
                }
            }
            inventory.setChanged();
            for (Debit debit : debits) {
                var after = debit.bus ? bus.getStackInSlot(debit.slot) : inventory.getItem(debit.slot);
                if (after.getCount() != debit.original.getCount() - debit.count
                        || !after.isEmpty() && !ItemStack.isSameItemSameTags(after, debit.original))
                    throw new IllegalStateException("Unconfirmed commissioning debit");
            }
        }
        return true;
    }

    private static void reserve(ItemStack stack, int slot, boolean bus, Map<Item, Integer> need, ArrayList<Debit> debits) {
        if (stack.isEmpty() || !ItemStack.isSameItemSameTags(stack, new ItemStack(stack.getItem()))) return;
        Integer count = need.get(stack.getItem());
        if (count == null) return;
        int used = Math.min(count, stack.getCount());
        debits.add(new Debit(slot, used, bus, stack.copy()));
        if (count == used) need.remove(stack.getItem());
        else need.put(stack.getItem(), count - used);
    }

    private record Debit(int slot, int count, boolean bus, ItemStack original) {}

    public static int service(ServerLevel level, BlockPos pos, ServerLevel inner, BlockPos origin, int tier, int maxEU) {
        return service(level, pos, inner, origin, tier, maxEU, Integer.MAX_VALUE);
    }

    public static int service(ServerLevel level, BlockPos pos, ServerLevel inner, BlockPos origin,
                              int tier, int maxEU, int cargoLanes) {
        if (!ready(level, pos, tier) || !shipReady(inner, origin, tier)) return 0;
        DockController dock = findController(level, pos, false);
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        if (!core.getRecipeLogic().isWorkingEnabled()) return 0;
        return DockLogistics.service(level.getGameTime(), dock, core, maxEU,
                Math.max(0, Math.min(1 << (tier - 1), cargoLanes)));
    }

    public static void invalidateGrid(ServerLevel inner, BlockPos origin) {
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        if (core != null) core.grid.invalidate();
    }

    public static void feedGrid(ServerLevel inner, BlockPos origin, int tier, List<BlockPos> localMachineCells) {
        if (!shipReady(inner, origin, tier)) return;
        DockController core = findController(inner, origin.offset(DockLayout.CORE), true);
        if (core.boundSerial() != null && core.getRecipeLogic().isWorkingEnabled()) {
            core.grid.feed(inner, origin, core, localMachineCells);
        }
    }

    private static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || !player.isAlive() || player.isSpectator() || player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()
                || !(MetaMachine.getMachine(player.serverLevel(), event.getPos()) instanceof DockController dock)
                || dock.ship || !dock.usableHere()) return;
        VesselDocks.openPort(player, event.getPos(), dock.tier);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    public static void addRecipes(Consumer<FinishedRecipe> output) {
        for (int tier = 1; tier <= TIERS; tier++) {
            manufacture(tier, false, output);
            manufacture(tier, true, output);
            frameRecipes(tier, output);
        }
    }

    private static void manufacture(int tier, boolean ship, Consumer<FinishedRecipe> output) {
        int v = voltageTier(tier);
        var kind = tier == 1 ? GTRecipeTypes.ASSEMBLER_RECIPES : GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
        String key = (ship ? "vessel_core_mk" : "vessel_dock_mk") + tier;
        var variant = ship ? CORE : STATION;
        var recipe = kind.recipeBuilder(id("vessel_docking/" + key))
                .inputItems(GTMachines.HULL[Math.min(v, GTValues.UV)].asStack())
                .inputItems(CustomTags.CIRCUITS_ARRAY[v], ship ? 2 : 4)
                .inputItems(namedItem("vessel_shell_mk" + tier), ship ? 4 : 8)
                .inputItems(plate, alloy(tier), ship ? 4 : 8)
                .inputItems(wireGtDouble, conductor(tier), ship ? 2 : 4)
                .inputItems(sensor(tier), ship ? 1 : 2)
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(288 * tier))

                .duration(480 + 240 * tier)
                .EUt(GTValues.VA[Math.min(v, GTValues.UV)])
                .outputItems(variant[tier]);
        if (tier > 1) recipe.inputFluids(GTMaterials.Polybenzimidazole.getFluid(144 * tier));
        if (ship) recipe.inputItems(foil, GTMaterials.Polybenzimidazole, 4);
        else recipe.inputItems(actuator(tier), 2).inputItems(field(tier));
        if (tier == 1) recipe.circuitMeta(ship ? 25 : 24);
        else if (tier < 4) recipe.scannerResearch(r -> r.researchStack(variant[tier - 1].asStack())
                .researchId("immersiveastra/vessel_docking/" + key).EUt(GTValues.VA[v - 2]).duration(1200));
        else recipe.stationResearch(r -> r.researchStack(variant[tier - 1].asStack())
                .researchId("immersiveastra/vessel_docking/" + key).EUt(GTValues.VA[v - 1]).CWUt(tier == 5 ? 96 : 32));
        recipe.save(output);
    }

    private static void frameRecipes(int tier, Consumer<FinishedRecipe> output) {
        int voltage = voltageTier(tier);
        String suffix = "_mk" + tier;
        String frame = "vessel_frame" + suffix;
        var frameRecipe = baseRecipe(frame, tier, tier == 1 ? 240 : 320 + 160 * tier)
                .inputItems(plate, alloy(tier), 4)
                .inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 8)
                .inputItems(foil, GTMaterials.Polybenzimidazole, 8)
                .inputItems(tier == 5 ? wireGtDouble : cableGtDouble, conductor(tier), 2)
                .outputItems(namedItem(frame), 8);
        if (tier == 1) frameRecipe.circuitMeta(26);
        else {
            frameRecipe.inputFluids((tier == 5 ? GTMaterials.NaquadahEnriched : GTMaterials.Polybenzimidazole)
                    .getFluid(tier == 5 ? 144 : tier * 144));
            sample(frameRecipe, frame, tier, namedItem("vessel_frame_mk" + (tier - 1)));
        }
        frameRecipe.save(output);

        String shell = "vessel_shell" + suffix;
        var shellRecipe = baseRecipe(shell, tier, 120 + (tier - 1) * 80)
                .inputItems(namedItem(frame), 4).inputItems(plate, alloy(tier), 2)
                .inputItems(foil, GTMaterials.Polybenzimidazole, 4).outputItems(namedItem(shell), 4);
        if (tier == 1) shellRecipe.circuitMeta(27);
        else sample(shellRecipe, shell, tier, namedItem("vessel_shell_mk" + (tier - 1)));
        shellRecipe.save(output);

        String small = "vessel_small_engine" + suffix;
        var engine = baseRecipe(small, tier, 320)
                .inputItems(BuiltInRegistries.ITEM.get(id(TransitPlan.ENGINES[tier])))
                .inputItems(namedItem(frame), 2).inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 1)
                .inputItems(plate, alloy(tier), 2).outputItems(namedItem(small));
        if (tier == 1) engine.circuitMeta(28);
        else sample(engine, small, tier, namedItem("vessel_small_engine_mk" + (tier - 1)));
        engine.save(output);

        String auxiliary = "vessel_engine" + suffix;
        var extension = baseRecipe(auxiliary, tier, 380)
                .inputItems(namedItem(small)).inputItems(namedItem(frame), 4)
                .inputItems(actuator(tier), 2).inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 2)
                .outputItems(namedItem(auxiliary));
        if (tier == 1) extension.circuitMeta(29);
        else sample(extension, auxiliary, tier, namedItem("vessel_engine_mk" + (tier - 1)));
        extension.save(output);

        String cargo = "vessel_cargo_module" + suffix;
        var cargoRecipe = baseRecipe(cargo, tier, 180 + tier * 80)
                .inputItems(namedItem(frame), 4).inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 2)
                .inputItems(actuator(tier)).inputItems(plate, alloy(tier), 2)
                .outputItems(namedItem(cargo));
        if (tier == 1) cargoRecipe.circuitMeta(30);
        else sample(cargoRecipe, cargo, tier, namedItem("vessel_cargo_module_mk" + (tier - 1)));
        cargoRecipe.save(output);

        if (tier == 1) {
            baseRecipe("vessel_arm_base", 1, 240).inputItems(namedItem(frame), 4)
                    .inputItems(actuator(1), 2).inputItems(plate, alloy(1), 4).circuitMeta(21)
                    .outputItems(namedItem("vessel_arm_base"), 8).save(output);
            baseRecipe("vessel_mate", 1, 160).inputItems(namedItem(frame), 2)
                    .inputItems(foil, GTMaterials.Polybenzimidazole, 4).circuitMeta(22)
                    .outputItems(namedItem("vessel_mate"), 4).save(output);
            baseRecipe("vessel_drive", 1, 180).inputItems(namedItem(frame), 2)
                    .inputItems(GTItems.ELECTRIC_PISTON_IV.get()).circuitMeta(23)
                    .outputItems(namedItem("vessel_drive"), 4).save(output);
            baseRecipe("vessel_helm", 1, 240).inputItems(namedItem(frame), 2)
                    .inputItems(CustomTags.CIRCUITS_ARRAY[voltage], 2).inputItems(sensor(1))
                    .circuitMeta(20).outputItems(namedItem("vessel_helm")).save(output);
            baseRecipe("vessel_base", 1, 120).inputItems(namedItem(frame), 2)
                    .inputItems(plate, alloy(1), 2).circuitMeta(19)
                    .outputItems(namedItem("vessel_base"), 4).save(output);
            baseRecipe("vessel_rcs", 1, 140).inputItems(namedItem(frame), 2)
                    .inputItems(GTItems.ELECTRIC_PUMP_IV.get()).inputItems(GTItems.ELECTRIC_PISTON_IV.get())
                    .circuitMeta(18).outputItems(namedItem("vessel_rcs"), 4).save(output);
        } else if (tier == 2 || tier == 4) {
            String key = tier == 2 ? "vessel_electric_rcs" : "vessel_plasma_rcs";
            String old = tier == 2 ? "vessel_rcs" : "vessel_electric_rcs";
            var jet = baseRecipe(key, tier, 420).inputItems(namedItem(frame), 2)
                    .inputItems(namedItem(old), 4).inputItems(field(tier)).outputItems(namedItem(key), 4);
            sample(jet, key, tier, namedItem(old));
            jet.save(output);
        }
    }

    private static GTRecipeBuilder baseRecipe(String key, int tier, int duration) {
        var type = tier == 1 ? GTRecipeTypes.ASSEMBLER_RECIPES : GTRecipeTypes.ASSEMBLY_LINE_RECIPES;
        return type.recipeBuilder(id("vessel_docking/" + key)).duration(duration)
                .EUt(GTValues.VA[Math.min(voltageTier(tier), GTValues.UV)])
                .inputFluids(GTMaterials.SolderingAlloy.getFluid(288 * tier));
    }

    private static void sample(GTRecipeBuilder recipe, String key, int tier, Item old) {
        int v = voltageTier(tier);
        String research = "immersiveastra/vessel_docking/" + key;
        if (tier < 4) recipe.scannerResearch(r -> r.researchStack(new ItemStack(old))
                .researchId(research).EUt(GTValues.VA[v - 2]).duration(1200));
        else recipe.stationResearch(r -> r.researchStack(new ItemStack(old))
                .researchId(research).EUt(GTValues.VA[v - 1]).CWUt(tier == 5 ? 96 : 32));
    }

    private static Material alloy(int tier) {
        return switch (tier) {
            case 1 -> GTMaterials.TungstenSteel;
            case 2 -> GTMaterials.RhodiumPlatedPalladium;
            case 3 -> GTMaterials.NaquadahAlloy;
            case 4 -> GTMaterials.Darmstadtium;
            case 5 -> GTMaterials.Neutronium;
            default -> throw new IllegalArgumentException("Invalid vessel tier " + tier);
        };
    }

    private static Material conductor(int tier) {
        return switch (tier) {
            case 1 -> GTMaterials.Platinum;
            case 2 -> GTMaterials.NiobiumTitanium;
            case 3 -> GTMaterials.VanadiumGallium;
            case 4 -> GTMaterials.YttriumBariumCuprate;
            case 5 -> GTMaterials.RutheniumTriniumAmericiumNeutronate;
            default -> throw new IllegalArgumentException("Invalid vessel tier " + tier);
        };
    }

    private static Item sensor(int tier) {
        return switch (tier) {
            case 1 -> GTItems.SENSOR_IV.get();
            case 2 -> GTItems.SENSOR_LuV.get();
            case 3 -> GTItems.SENSOR_ZPM.get();
            default -> GTItems.SENSOR_UV.get();
        };
    }

    private static Item actuator(int tier) {
        return switch (tier) {
            case 1 -> GTItems.ROBOT_ARM_IV.get();
            case 2 -> GTItems.ROBOT_ARM_LuV.get();
            case 3 -> GTItems.ROBOT_ARM_ZPM.get();
            default -> GTItems.ROBOT_ARM_UV.get();
        };
    }

    private static Item field(int tier) {
        return switch (tier) {
            case 1 -> GTItems.FIELD_GENERATOR_IV.get();
            case 2 -> GTItems.FIELD_GENERATOR_LuV.get();
            case 3 -> GTItems.FIELD_GENERATOR_ZPM.get();
            default -> GTItems.FIELD_GENERATOR_UV.get();
        };
    }
}
