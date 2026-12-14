package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import com.gregtechceu.gtceu.data.tag.CustomTags;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;

import static com.gregtechceu.gtceu.api.GTValues.*;
import static com.gregtechceu.gtceu.api.tag.TagPrefix.plate;

/** Compact expansion bays for the saved 32 m S-0 cells. All offsets stay inside the original claim. */
final class StationModules {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("immersiveastra");
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("immersiveastra");
    private static final DeferredBlock<Block> PORT = BLOCKS.registerSimpleBlock("station_transfer_port",
            BlockBehaviour.Properties.of().strength(-1, 3600000).sound(SoundType.METAL).lightLevel(s -> 9)
                    .pushReaction(PushReaction.BLOCK).noLootTable());
    static final DeferredBlock<Block> MACHINE = BLOCKS.registerSimpleBlock("station_process_console",
            BlockBehaviour.Properties.of().strength(-1, 3600000).sound(SoundType.METAL).lightLevel(s -> 5)
                    .pushReaction(PushReaction.BLOCK).noLootTable());
    enum Bay {
        WORKSHOP("hv_workshop", HV, 9, 0, 0, null),
        UPGRADE("ev_workshop", EV, 9, 0, 0, WORKSHOP),
        ASSEMBLY("iv_orbital_assembly", IV, 0, 0, -9, UPGRADE),
        GRAVITY("iv_gravity_chamber", IV, 0, 0, 9, ASSEMBLY),
        SMELTER("iv_orbital_smeltery", IV, 9, 0, -9, ASSEMBLY),
        VACUUM("luv_vacuum_chamber", LuV, 9, 12, 0, GRAVITY),
        MATERIALS("luv_orbital_materials", LuV, 0, 12, 9, VACUUM),
        CONTROL("luv_gravity_control", LuV, 0, 12, -9, GRAVITY),
        CLEAN("zpm_cleanroom", ZPM, 0, -12, -9, MATERIALS),
        PRECISION("zpm_precision_assembly", ZPM, 0, -12, 9, CLEAN);

        final int tier;
        final BlockPos offset;
        final Bay prerequisite;
        final DeferredItem<Item> kit;
        StationModule module() {
            return switch (this) {
                case WORKSHOP -> StationModule.HV_WORKSHOP;
                case UPGRADE -> StationModule.EV_WORKSHOP;
                case CONTROL -> StationModule.GRAVITY_CONTROL;
                case SMELTER -> StationModule.SMELTERY;
                case CLEAN -> StationModule.CLEANROOM;
                default -> StationModule.valueOf(name());
            };
        }
        Bay(String id, int tier, int x, int y, int z, Bay prerequisite) {
            this.tier = tier;
            offset = new BlockPos(x, y, z);
            this.prerequisite = prerequisite;
            kit = ITEMS.registerSimpleItem("station_" + id, new Item.Properties().stacksTo(1));
        }
        boolean built(StationService data) { return (data.modules & (1 << ordinal())) != 0; }
        BlockPos center(StationService data) { return data.center.offset(offset); }
        boolean active(StationService data) { return built(data) && (this != WORKSHOP || !UPGRADE.built(data)); }
    }

    private static final Bay[] BAYS = Bay.values();
    static final DeferredItem<Item> MOUNT = ITEMS.registerSimpleItem("orbital_mount");
    static final DeferredItem<Item> RAIL = ITEMS.registerSimpleItem("orbital_calibrated_rail");
    static final DeferredItem<Item> SUBSTRATE = ITEMS.registerSimpleItem("orbital_microgravity_substrate");
    static final DeferredItem<Item> FEED = ITEMS.registerSimpleItem("station_precision_feed");
    static final DeferredItem<Item> MATRIX = ITEMS.registerSimpleItem("station_laminated_matrix");
    static final DeferredItem<Item> ALLOY = ITEMS.registerSimpleItem("orbital_refined_alloy");
    private static final List<java.util.function.Supplier<Item>> PRODUCTS = List.of(MOUNT, RAIL, SUBSTRATE, () -> AstraIndustryRecipes.LINEAR_DRIVE.get(), ALLOY);
    private static final String ROUTE = "immersiveastra:stationBay";

    static void init(IEventBus bus) {
        ITEMS.register(bus);
        BLOCKS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                for (Bay bay : BAYS) event.accept(bay.kit.get());
                for (var item : List.of(MOUNT, RAIL, SUBSTRATE, ALLOY, FEED, MATRIX)) event.accept(item.get());
            }
        });
    }

    static void addRecipes(RecipeOutput output) {
        GTRecipeBuilder.of(FEED.getId(), GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                .inputItems(AstraIndustryRecipes.CRYOGENIC_MANIFOLD.get(), 2)
                .inputItems(GTItems.ELECTRIC_MOTOR_ZPM.get(), 2).inputItems(GTItems.SENSOR_ZPM.get(), 2)
                .inputItems(CustomTags.ZPM_CIRCUITS, 2).inputFluids(GTMaterials.SolderingAlloy.getFluid(576))
                .outputItems(FEED.get()).duration(1400).EUt(VA[ZPM]).save(output);
        GTRecipeBuilder.of(MATRIX.getId(), GTRecipeTypes.ASSEMBLY_LINE_RECIPES)
                .scannerResearch(RAIL.get().getDefaultInstance())
                .inputItems(plate, GTMaterials.NiobiumTitanium, 4)
                .inputItems(RAIL.get(), 2).inputFluids(GTMaterials.Polybenzimidazole.getFluid(576))
                .outputItems(MATRIX.get()).duration(700).EUt(VA[LuV]).save(output);
        for (var bay : BAYS) {
            var material = switch (bay.tier) {
                case HV -> GTMaterials.StainlessSteel;
                case EV -> GTMaterials.Titanium;
                case IV -> GTMaterials.TungstenSteel;
                case LuV -> GTMaterials.RhodiumPlatedPalladium;
                default -> GTMaterials.NaquadahAlloy;
            };
            var part = switch (bay) {
                case WORKSHOP -> GTItems.ELECTRIC_MOTOR_HV.get();
                case UPGRADE -> GTItems.ROBOT_ARM_EV.get();
                case ASSEMBLY -> GTItems.ROBOT_ARM_IV.get();
                case GRAVITY -> GTItems.FIELD_GENERATOR_IV.get();
                case SMELTER -> GTItems.ELECTRIC_PUMP_IV.get();
                case CONTROL -> GTItems.FIELD_GENERATOR_LuV.get();
                case VACUUM -> GTItems.ELECTRIC_PUMP_LuV.get();
                case MATERIALS -> GTItems.ROBOT_ARM_LuV.get();
                case CLEAN -> GTItems.ELECTRIC_PUMP_ZPM.get();
                case PRECISION -> GTItems.ROBOT_ARM_ZPM.get();
            };
            var recipe = GTRecipeBuilder.of(bay.kit.getId(), bay.tier >= LuV
                    ? GTRecipeTypes.ASSEMBLY_LINE_RECIPES : GTRecipeTypes.ASSEMBLER_RECIPES)
                    .inputItems(StationSystems.FRAME.get(), 8)
                    .inputItems(Propulsion.SEAL.get(), 8).inputItems(plate, material, 8)
                    .inputItems(part, 2).outputItems(bay.kit.get()).EUt(VA[bay.tier]).duration(800);
            if (bay.tier < LuV) recipe.circuitMeta(11 + bay.ordinal());
            else {
                recipe.inputItems(RAIL.get(), 2).inputFluids(GTMaterials.SolderingAlloy.getFluid(576));
                if (bay.tier == LuV) {
                    var sample = switch (bay) {
                        case VACUUM -> MOUNT.get();
                        case MATERIALS -> MATRIX.get();
                        case CONTROL -> Bay.GRAVITY.kit.get();
                        default -> throw new IllegalArgumentException("Missing research for " + bay);
                    };
                    recipe.scannerResearch(sample.getDefaultInstance());
                }
                if (bay.tier >= ZPM) recipe.inputItems(SUBSTRATE.get(), 2);
            }
            recipe.save(output);
        }
    }

    static boolean inRoom(Level level, BlockPos center, BlockPos pos) {
        for (Bay bay : BAYS) {
            BlockPos room = center.offset(bay.offset);
            if (!StationSystems.interior(room, pos)) continue;
            var console = room.offset(0, 1, -3);
            return level.hasChunkAt(console) && level.getBlockState(console).is(MACHINE.get());
        }
        return false;
    }

    private static Bay at(StationService s, BlockPos pos) {
        for (Bay bay : BAYS) if (bay.active(s)) {
            var center = bay.center(s);
            if (Math.abs(pos.getX() - center.getX()) <= 3 && Math.abs(pos.getZ() - center.getZ()) <= 3
                    && pos.getY() >= center.getY() - 1 && pos.getY() <= center.getY() + 3) return bay;
        }
        return null;
    }

    static boolean workshop(StationService s, BlockPos pos) {
        var bay = at(s, pos);
        return bay == Bay.WORKSHOP || bay == Bay.UPGRADE;
    }

    static boolean claimed(StationService s, BlockPos pos) { return at(s, pos) != null; }

    static boolean sealed(ServerLevel level, StationService s, BlockPos pos) {
        Bay bay = at(s, pos);
        return bay != null && complete(level, bay.center(s));
    }

    static boolean isDoor(BlockState state) { return state.is(PORT.get()); }

    static Block part(int x, int y, int z) {
        if (y == -1) return StationSystems.HULL.get();
        if (y == 3) return Math.abs(x) == 1 && Math.abs(z) <= 2 ? StationSystems.LAMP.get() : StationSystems.HULL.get();
        if (z == -3 && x == 0 && y == 1) return MACHINE.get();
        if (z == 3 && x == 0 && y == 1) return PORT.get();
        if (Math.abs(x) != 3 && Math.abs(z) != 3) return null;
        return y == 1 && Math.abs(z) <= 1 ? StationSystems.WINDOW.get() : StationSystems.HULL.get();
    }

    static boolean fixed(StationService s, BlockPos pos) {
        Bay bay = at(s, pos);
        if (bay == null) return false;
        var v = pos.subtract(bay.center(s));
        return part(v.getX(), v.getY(), v.getZ()) != null;
    }

    private static boolean complete(ServerLevel level, BlockPos center) {
        for (int x = -3; x <= 3; ++x) for (int z = -3; z <= 3; ++z) for (int y = -1; y <= 3; ++y) {
            Block expected = part(x, y, z);
            if (expected == null) continue;
            var pos = center.offset(x, y, z);
            if (!level.hasChunkAt(pos) || !StationSkin.matches(level.getBlockState(pos), expected)) return false;
        }
        return true;
    }

    private static boolean install(ServerLevel level, ServerPlayer player, StationService s, Bay bay) {
        // Only finish existing compact installations. New stations start with the industrial backbone.
        if (s.modules == 0 || s.deck >= 0 || s.orbit.moving() || !s.online || bay.built(s) || bay.prerequisite != null && !operational(level, s, bay.prerequisite)) return false;
        BlockPos center = bay.center(s);
        if (bay == Bay.UPGRADE) return complete(level, center);
        var box = new AABB(Vec3.atLowerCornerOf(center.offset(-3,-1,-3)), Vec3.atLowerCornerOf(center.offset(4,4,4)));
        if (!level.getEntities(null, box).isEmpty()) return false;
        for (var pos : BlockPos.betweenClosed(center.offset(-3,-1,-3), center.offset(3,3,3))) {
            if (!level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(player, pos)
                    || !level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) return false;
        }
        var snapshots = new ArrayList<BlockSnapshot>();
        boolean success = false;
        try {
            for (int x = -3; x <= 3; ++x) for (int z = -3; z <= 3; ++z) for (int y = -1; y <= 3; ++y) {
                var block = part(x, y, z);
                if (block == null) continue;
                var pos = center.offset(x, y, z);
                snapshots.add(BlockSnapshot.create(level.dimension(), level, pos));
                if (!level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS)) return false;
            }
            success = !EventHooks.onMultiBlockPlace(player, snapshots, Direction.UP) && complete(level, center);
            return success;
        } finally {
            if (!success) for (var snap : snapshots) snap.restore(Block.UPDATE_CLIENTS);
        }
    }

    static boolean use(ServerLevel level, ServerPlayer player, StationService s,
                       BlockPos pos, BlockState block, boolean engineer) {
        if (pos.equals(s.center.below())) {
            for (Bay bay : BAYS) if (player.getMainHandItem().is(bay.kit.get())) {
                if (s.modules == 0 || s.deck >= 0) return StationWing.message(player,"order");
                if (engineer && install(level, player, s, bay)) {
                    s.modules |= 1 << bay.ordinal();
                    s.index.setDirty();
                    if (!player.hasInfiniteMaterials()) player.getMainHandItem().shrink(1);
                    player.displayClientMessage(Component.translatable("astra.station.installed", bay.kit.get().getDescription()), false);
                } else player.displayClientMessage(Component.translatable("astra.station.requires",
                        bay.prerequisite == null ? "S-0" : bay.prerequisite.kit.get().getDescription()), true);
                return true;
            }
            if (!player.getMainHandItem().isEmpty() || s.modules == 0) return false;
            var data = player.getPersistentData();
            if (player.isShiftKeyDown()) {
                int start = data.getInt(ROUTE);
                for (int i = 0; i < BAYS.length; i++) {
                    Bay bay = BAYS[Math.floorMod(start + i, BAYS.length)];
                    if (!bay.active(s)) continue;
                    data.putInt(ROUTE, bay.ordinal() + 1);
                    player.displayClientMessage(Component.translatable("astra.station.selected", bay.kit.get().getDescription()), true);
                    return true;
                }
            }
            int selected = data.getInt(ROUTE) - 1;
            if (selected < 0 || selected >= BAYS.length || !BAYS[selected].active(s)) return false;
            var destination = BAYS[selected].center(s);
            if (s.online && complete(level, destination)) travel(player, level, destination);
            return true;
        }
        if (isDoor(block)) {
            travel(player, level, s.center);
            return true;
        }
        if (!block.is(MACHINE.get()) || !engineer) return false;
        Bay bay = at(s, pos);
        if (bay != null) process(level, player, s, bay);
        return true;
    }

    private static void travel(ServerPlayer player, ServerLevel level, BlockPos center) {
        for (int x : new int[]{0,1,-1}) {
            var point = StationSystems.safe(player, level, center.offset(x,0,0));
            if (point != null) {
                StationSystems.move(player, point);
                return;
            }
        }
        player.displayClientMessage(Component.translatable("astra.station.blocked"), true);
    }

    static boolean canRun(ServerLevel level, StationService s) {
        if (!operational(level, s, Bay.UPGRADE) || !operational(level, s, Bay.ASSEMBLY)) return false;
        return switch (s.pending) {
            case 1 -> true;
            case 2 -> operational(level, s, Bay.GRAVITY);
            case 3 -> operational(level, s, Bay.MATERIALS) && operational(level, s, Bay.VACUUM);
            case 4 -> operational(level, s, Bay.MATERIALS) && operational(level, s, Bay.PRECISION) && operational(level, s, Bay.CLEAN)
                    && operational(level, s, Bay.GRAVITY);
            case 5 -> operational(level, s, Bay.SMELTER);
            default -> false;
        };
    }

    private static boolean operational(ServerLevel level, StationService station, Bay bay) {
        return bay.active(station) && complete(level, bay.center(station));
    }

    // The station holds a single sealed production chamber. Inputs and energy are reserved together.
    private static void process(ServerLevel level, ServerPlayer player, StationService s, Bay bay) {
        if (!s.online || !complete(level, bay.center(s))) {
            player.displayClientMessage(Component.translatable("astra.station.offline"), true);
            return;
        }
        if (bay == Bay.CONTROL && player.getMainHandItem().isEmpty()) {
            int cost = 2048 * 20;
            if (s.energy < cost + 640 || !s.draw(cost)) {
                player.displayClientMessage(Component.translatable("astra.station.energy", cost), true);
                return;
            }
            s.gravityDisabled = !s.gravityDisabled;
            StationSystems.syncField(level, s.center, !s.gravityDisabled);
            player.displayClientMessage(Component.translatable(
                    s.gravityDisabled ? "astra.station.zeroGravity" : "astra.station.gravity"), true);
            return;
        }
        if (s.pending > 0) {
            if (s.remainingTicks == 0) {
                var stack = new ItemStack(PRODUCTS.get(s.pending - 1).get(), s.batchSize);
                s.pending = 0;
                s.index.setDirty();
                if (!player.addItem(stack)) player.drop(stack, false);
            } else player.displayClientMessage(Component.translatable("astra.station.remaining",
                    (s.remainingTicks + 19) / 20), true);
            return;
        }
        var main = player.getMainHandItem();
        var off = player.getOffhandItem();
        int product, quantity, duration, costs, thermal;
        ItemStack a, b;
        if (bay == Bay.ASSEMBLY && main.is(MOUNT.get())) {
            if (!working(level, s, Bay.GRAVITY, player)) return;
            product = 2; quantity = 4; duration = 480; costs = 512; thermal = 72;
            a = new ItemStack(MOUNT.get(), 2);
            b = plates(GTMaterials.Titanium, 4);
        } else if (bay == Bay.ASSEMBLY) {
            product = 1; quantity = 4; duration = 300; costs = 0; thermal = 45;
            a = plates(GTMaterials.TungstenSteel, 4);
            b = new ItemStack(AstraIndustryRecipes.PRESSURE_LAMINATE.get(), 2);
        } else if (bay == Bay.SMELTER) {
            product = 5; quantity = 2; duration = 400; costs = 0; thermal = 120;
            a = plates(GTMaterials.Titanium, 2);
            b = new ItemStack(cn.minerealms.ImmersiveAstra.lunar.SurveyTools.CONCENTRATE.get(),2);
        } else if (bay == Bay.MATERIALS) {
            if (!working(level, s, Bay.VACUUM, player)) return;
            product = 3; quantity = 4; duration = 700; costs = 2048; thermal = 210;
            a = new ItemStack(MATRIX.get());
            b = new ItemStack(Propulsion.SEAL.get(), 2);
        } else if (bay == Bay.PRECISION) {
            if (!working(level, s, Bay.GRAVITY, player) || !working(level, s, Bay.CLEAN, player)) return;
            product = 4; quantity = 3; duration = 1400; costs = 8704; thermal = 360;
            a = new ItemStack(SUBSTRATE.get(), 2);
            b = new ItemStack(FEED.get());
        } else {
            s.status(player);
            return;
        }
        if (a.isEmpty() || b.isEmpty() || !main.is(a.getItem()) || !off.is(b.getItem())
                || main.getCount() < a.getCount() || off.getCount() < b.getCount()) {
            player.displayClientMessage(Component.translatable("astra.station.inputs", a.getCount(), a.getHoverName(),
                    b.getCount(), b.getHoverName()), false);
            return;
        }
        if (!working(level, s, Bay.UPGRADE, player) || !working(level, s, Bay.ASSEMBLY, player)
                || bay == Bay.PRECISION && !working(level, s, Bay.MATERIALS, player)) return;
        int total = (costs + (bay.tier == ZPM ? 128 : bay.tier == LuV ? 96 : 64)) * duration;
        if (s.heat + thermal > 2400 || s.energy < total + 640 || !s.draw(total)) {
            player.displayClientMessage(Component.translatable("astra.station.energy", total), true);
            return;
        }
        main.shrink(a.getCount());
        off.shrink(b.getCount());
        s.pending = product;
        s.batchSize = quantity;
        s.heat += thermal;
        s.remainingTicks = duration;
        s.index.setDirty();
        player.displayClientMessage(Component.translatable("astra.station.remaining", duration / 20), true);
    }

    private static boolean working(ServerLevel level, StationService station, Bay bay, ServerPlayer player) {
        if (operational(level, station, bay)) return true;
        player.displayClientMessage(Component.translatable("astra.station.requires", bay.kit.get().getDescription()), true);
        return false;
    }

    private static ItemStack plates(com.gregtechceu.gtceu.api.material.material.Material material, int count) {
        return com.gregtechceu.gtceu.api.material.ChemicalHelper.get(plate, material, count);
    }
}
