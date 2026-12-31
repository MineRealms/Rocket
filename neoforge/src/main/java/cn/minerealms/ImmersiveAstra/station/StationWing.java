package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.station.StationModule.*;
import static cn.minerealms.ImmersiveAstra.station.StationLayout.PHASED;
import static cn.minerealms.ImmersiveAstra.station.StationEngineering.*;

/** The original PHASED coordinates start beyond the south wall of the compact docking vestibule. */
final class StationWing {
    private static final StationModule[] MODULES = StationModule.values();
    // A compact gravity room extends to Z+12. Preserve every old bay, with a
    // gap to the new wing's north port (Z-3). No extra flag is needed since
    // compact modules cannot be added or removed while the wing is present.
    static final int STANDARD_Z = 7, RETROFIT_Z = 16;
    static BlockPos anchor(StationService s) {
        return s.center.offset(-2,-1,s.modules == 0 ? STANDARD_Z : RETROFIT_Z);
    }

    static StationService find(ServerLevel level, BlockPos pos) {
        return SpaceRuntime.inSpace(level) ? StationIndex.get(level).wing(pos) : null;
    }

    static boolean has(StationService s, StationModule m) {
        return (s.installed & (1 << m.ordinal())) != 0;
    }

    static boolean contains(StationService s, BlockPos pos) {
        return plan(s,pos,false) != null;
    }

    static boolean room(StationService s, BlockPos pos) {
        return s.deck >= 0 && s.backbone && plan(s,pos,true) != null;
    }

    static boolean fixed(StationService s, BlockPos pos) {
        var plan = plan(s,pos,false);
        return plan != null && plan.walls().containsKey(pos.subtract(anchor(s)));
    }

    private static StationPlan plan(StationService s, BlockPos pos, boolean roomOnly) {
        if (s.deck < 0 || !pos.closerThan(s.center, 115)) return null;
        var offset = pos.subtract(anchor(s));
        for (int d = 0; d <= s.deck; d++) {
            var p = StationPlan.deck(s,d);
            if (p.rooms().contains(offset) || !roomOnly && p.walls().containsKey(offset)) return p;
        }
        for (var m : MODULES) if (has(s,m)) {
            var p = StationPlan.MODULES.get(m);
            if (p.rooms().contains(offset) || !roomOnly && p.walls().containsKey(offset)) return p;
        }
        for (var annex : s.annexes) {
            var p = annex.plan();
            if (p.rooms().contains(offset) || !roomOnly && p.walls().containsKey(offset)) return p;
        }
        return null;
    }

    static StationTopology.Port freePort(StationService s, BlockPos local) {
        for (var a : s.annexes) if (a.parent().panels().contains(local)) return null;
        for (var port:CabinYard.STARTER)if(port.lower().equals(local))return port;
        for (var a : s.annexes) for (var port : a.exits()) if (port.panels().contains(local)) return port;
        for (var port : StationTopology.phased().freePorts()) {
            if (!port.panels().contains(local) || StationTopology.deck(PHASED,port.lower()) > s.deck) continue;
            if (port.equals(StationTopology.rearPort(PHASED,SMELTERY)) && !has(s,SMELTERY)) continue;
            if (port.equals(StationTopology.rearPort(PHASED,GRAVITY_CONTROL)) && !has(s,GRAVITY_CONTROL)) continue;
            return port;
        }
        return null;
    }

    static boolean reserved(BlockPos local) {
        if (!StationAnnex.withinSite(local)) return true;
        for (var plan : StationPlan.DECKS)
            if (plan.walls().containsKey(local) || plan.rooms().contains(local)) return true;
        for (var plan : StationPlan.MODULES.values())
            if (plan.walls().containsKey(local) || plan.rooms().contains(local)) return true;
        return false;
    }

    private static boolean attach(ServerLevel level, ServerPlayer player, StationService s, BlockPos pos, ItemStack held) {
        var socket = freePort(s,pos.subtract(anchor(s)));
        boolean cargo = held.is(CARGO_KIT.get());
        if (s.cabins.job != null || s.annexes.size() >= 32 || s.orbit.moving() || socket == null || !s.online || !s.backbone || !player.mayBuild()
                || cargo && socket.outward().getAxis().isVertical()) return message(player,"order");
        var annex = new StationAnnex(cargo ? StationAnnex.Kind.CARGO : StationAnnex.Kind.NODE,socket);
        var plan = annex.plan();
        if (plan.walls().keySet().stream().anyMatch(StationWing::reserved)
                || plan.rooms().stream().anyMatch(StationWing::reserved)) return message(player,"blocked");
        int packs = StationMaterials.packsForBlocks(plan.walls().size());
        if (!player.hasInfiniteMaterials() && player.getInventory().countItem(PACK.get()) < packs) {
            player.displayClientMessage(Component.translatable("astra.station.bill",packs,PACK.get().getDescription()),false);
            return true;
        }
        if (!place(level,player,s,plan,null)) return message(player,"blocked");
        if (!player.hasInfiniteMaterials()) {
            player.getInventory().clearOrCountMatchingItems(stack -> stack.is(PACK.get()),packs,player.inventoryMenu.getCraftSlots());
            held.shrink(1);
        }
        s.annexes.add(annex);
        s.index.setDirty();
        return message(player,"annex");
    }

    private static BlockPos landing(StationTopology.Port port) {
        return switch (port.outward()) {
            case UP -> port.lower().below(3).north();
            case DOWN -> port.lower().above().north();
            default -> port.lower().relative(port.outward().getOpposite());
        };
    }

    static Block block(StationModule m, char c) {
        int tier = m == null ? GTValues.HV : m.tier;
        return switch (c) {
            case 'S' -> (m == null ? StationMachines.core : StationMachines.machines.get(m)).getBlock();
            case 'W' -> StationSystems.WINDOW.get();
            case 'C' -> StationSystems.HULL.get();
            case 'D' -> StationSystems.HULL.get();
            case 'F' -> m == null ? GTMachines.FLUID_IMPORT_HATCH[tier].getBlock() : StationSystems.HULL.get();
            case 'L' -> GTMachines.FLUID_IMPORT_HATCH[tier].getBlock();
            case 'P' -> StationSystems.LOCK.get();
            case 'E' -> GTMachines.ENERGY_INPUT_HATCH[tier].getBlock();
            case 'I' -> GTMachines.ITEM_IMPORT_BUS[tier].getBlock();
            case 'O' -> GTMachines.ITEM_EXPORT_BUS[tier].getBlock();
            case 'G' -> StationSystems.FIELD.get();
            case 'J' -> Blocks.LADDER;
            case 'R' -> StationSystems.RIB.get();
            case 't','u','v','a','b','c','B','T','Z' -> CabinPlatform.block(c);
            case 'V' -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:hv_photovoltaic_panel")).orElseThrow();
            default -> throw new IllegalArgumentException("Unknown cell " + c);
        };
    }

    private static boolean intact(ServerLevel level, BlockPos anchor, StationPlan p, StationModule m, int connectedDecks) {
        for (var entry : p.walls().entrySet()) {
            BlockPos pos = anchor.offset(entry.getKey());
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            if (m==null && state.is(StationSystems.LOCK.get()) &&
                    CabinYard.STARTER.stream().anyMatch(c->c.lower().equals(entry.getKey())))continue;
            if (m == null && state.is(StationSystems.LOCK.get())
                    && state.getValue(StationBulkhead.FRAME) > 8
                    && CabinYard.STARTER.stream().anyMatch(c ->
                    CabinDesign.starterAdapter(c).containsKey(entry.getKey()))) continue;
            if (entry.getValue() == 'P' && state.isAir() && deckOpening(entry.getKey(), connectedDecks)) continue;
            if (!StationSkin.matches(state, block(m,entry.getValue())) && !StationCustodyParts.accepts(m, entry.getValue(), state.getBlock())) return false;
        }
        return true;
    }

    static void inspect(ServerLevel level, StationService s) {
        if (s.inspectedAt == level.getGameTime()) return;
        s.inspectedAt = level.getGameTime();
        BlockPos root = anchor(s);
        s.solar = s.coolers = 0;
        s.backbone = StationMachines.at(level,s,null) != null && intact(level,root,StationPlan.deck(s,0),null,s.openPassages ? s.deck : 0);
        if (!s.backbone) return;
        var part = MetaMachine.getMachine(level,root.offset(4,2,0));
        if (part instanceof EnergyHatchPartMachine hatch && hatch.isWorkingEnabled()) {
            long eu = Math.min(Math.max(0,s.capacity() - s.energy), Math.min(40960,hatch.energyContainer.getEnergyStored()));
            if (eu > 0) s.changeEnergy(hatch.energyContainer.removeEnergy(eu));
        }
        var fluid = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK,
                root.offset(0,2,0), Direction.SOUTH);
        if (fluid != null && s.oxygen < StationService.OXYGEN) {
            var oxygen = com.gregtechceu.gtceu.data.material.GTMaterials.Oxygen.getFluid(StationService.OXYGEN - s.oxygen);
            s.fill(fluid.drain(oxygen, FluidAction.EXECUTE), FluidAction.EXECUTE);
        }
        for (int x : new int[]{-3,-2,6,7}) for (int z = 2; z < 6; z++) {
            var panel = root.offset(x,1,z);
            if (level.hasChunkAt(panel) && level.getBlockState(panel).is(block(null, 'V'))
                    && !StationRisk.arrayFault(level, s.risk, s.anchor(), panel)
                    && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,panel.getX(),panel.getZ()) <= panel.getY()+1)
                s.solar++;
        }
        for (int x : new int[]{-4,8}) for (int z = 7; z < 12; z++) {
            var radiator = root.offset(x,2,z);
            if (level.hasChunkAt(radiator) && level.getBlockState(radiator).is(RADIATOR.get())
                    && level.isEmptyBlock(radiator.above())) s.coolers++;
        }
    }

    static boolean ready(ServerLevel level, StationService s, StationModule m) {
        if (s.orbit.moving() || !s.online || !s.backbone || !has(s,m) || s.deck < m.requiredDeck()
                || StationMachines.at(level,s,m) == null || StationMachines.at(level,s,null) == null) return false;
        if (m.workshop()) return true;
        if (StationMachines.at(level,s,EV_WORKSHOP) == null) return false;
        if (m != ASSEMBLY && StationMachines.at(level,s,ASSEMBLY) == null) return false;
        return m != PRECISION && m != CLEANROOM || StationMachines.at(level,s,MATERIALS) != null;
    }

    static void loadRoomForRespawn(ServerLevel level, StationService station, BlockPos pos) {
        var room = plan(station, pos, true);
        if (room == null) return;
        for (var module : MODULES) {
            if (StationPlan.MODULES.get(module) == room) {
                level.getChunkAt(module.position(anchor(station), PHASED));
                return;
            }
        }
    }

    private static boolean deckOpening(BlockPos local, int connectedDecks) {
        for (int deck = 1; deck <= connectedDecks; deck++) {
            if (StationTopology.deckConnection(deck).panels().contains(local)) return true;
        }
        return false;
    }

    static boolean breathable(ServerLevel level, StationService s, BlockPos pos) {
        if (!s.online || !s.backbone || s.oxygen == 0) return false;
        var p = plan(s,pos,true);
        if (p == null) {
            var local = pos.subtract(anchor(s));
            if (s.openPassages && deckOpening(local, s.deck) && level.isEmptyBlock(pos)) return true;
            var state = level.getBlockState(pos);
            if (!state.is(StationSystems.LOCK.get()) || !state.getValue(BlockStateProperties.OPEN)) return false;
            return s.annexes.stream().anyMatch(annex -> physicalGate(s, annex).containsKey(local)
                    && sealedFrames(level,s,annex));
        }
        for (var m : MODULES) if (StationPlan.MODULES.get(m) == p)
            return StationMachines.at(level,s,m) != null;
        for (var annex : s.annexes) {
            if (annex.plan() == p && annex.design != null && annex.design.wide()) return sealedFrames(level,s,annex);
        }
        return true;
    }

    // Inverse coordinates keep client movement in sync without replicating the claim database.
    private record Room(BlockPos offset, StationModule module, int deck, int anchorZ) {}
    private static final class LocalRooms {
        static final Map<Integer,List<Room>> INDEX = new HashMap<>();
        static {
            for (int i=0;i<3;i++) add(StationPlan.DECKS.get(i),null,i);
            StationPlan.MODULES.forEach((m,p) -> add(p,m,m.requiredDeck()));
        }
        static void add(StationPlan p, StationModule m, int d) {
            for (int z : new int[]{STANDARD_Z, RETROFIT_Z}) for (var pos : p.rooms()) {
                var offset = pos.offset(-2,-1,z);
                INDEX.computeIfAbsent(key(offset),k -> new ArrayList<>()).add(new Room(offset,m,d,z));
            }
        }
        static int key(BlockPos p) { return (p.getX() & 31) | (p.getY() & 31) << 5 | (p.getZ() & 31) << 10; }
    }

    static boolean gravity(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            var s = find(server,pos);
            return s != null && !StationTopology.inShaft(pos.subtract(anchor(s)))
                    && room(s,pos) && s.online && !s.gravityDisabled;
        }
        var candidates = LocalRooms.INDEX.get(LocalRooms.key(pos.subtract(StationSystems.cell(pos))));
        if (candidates == null) return false;
        for (var candidate : candidates) {
            BlockPos center = pos.subtract(candidate.offset);
            if (!level.hasChunkAt(center)) continue;
            var field = level.getBlockState(center.below());
            if (!field.is(StationSystems.FIELD.get()) || !field.getValue(BlockStateProperties.POWERED)) continue;
            var anchor = center.offset(-2,-1,candidate.anchorZ);
            if (!level.hasChunkAt(anchor) || !level.getBlockState(anchor.offset(1,1,0)).is(block(null,'S'))
                    || StationTopology.inShaft(pos.subtract(anchor))) continue;
            if (candidate.module != null) {
                var machine = candidate.module.position(anchor,PHASED);
                if (!level.hasChunkAt(machine) || !level.getBlockState(machine).is(block(candidate.module,'S'))) continue;
            } else if (candidate.deck != 0) {
                var roof = anchor.offset(1,candidate.deck == 1 ? 18 : -10,24);
                if (!level.hasChunkAt(roof) || !StationSkin.rib(level.getBlockState(roof))) continue;
            }
            return true;
        }
        return false;
    }

    static boolean portal(StationService s, BlockPos pos) {
        return s.deck >= 0 && (pos.equals(s.center.south(3)) || pos.equals(s.center.south(3).above()));
    }

    static boolean use(ServerLevel level, ServerPlayer player, StationService s, BlockPos pos, boolean engineer) {
        var held = player.getMainHandItem();
        if (engineer && pos.equals(s.center.below()) && !held.isEmpty()) return build(level,player,s,held);
        if (s.deck < 0) return false;
        if (engineer && (held.is(NODE_KIT.get()) || held.is(CARGO_KIT.get()))
                && level.getBlockState(pos).is(StationSystems.LOCK.get())) return attach(level,player,s,pos,held);
        if (engineer && held.is(BERTH_GUIDE.get()) && pos.equals(anchor(s).offset(1,1,0))) {
            if (!s.backbone || s.berthGuide) return message(player,"order");
            s.berthGuide = true;
            if (!player.hasInfiniteMaterials()) held.shrink(1);
            s.index.setDirty();
            return message(player,"guide");
        }
        if (!held.isEmpty()) return false;
        var root = anchor(s);
        var local = pos.subtract(root);
        if (portal(s,pos)) {
            if (!s.online || !s.backbone) return message(player,"offline");
            return transfer(level,player,root.offset(2,1,2));
        }
        if (engineer && level.getBlockState(pos).is(StationSystems.FIELD.get()) && fixed(s,pos)) {
            if (!(StationMachines.at(level,s,GRAVITY_CONTROL) instanceof StationServiceModule controller)
                    || !controller.supply(true)) return message(player,"offline");
            return StationGravity.change(player,s);
        }
        if (!level.getBlockState(pos).is(StationSystems.LOCK.get()) || !fixed(s,pos)) return false;
        for (var annex : s.annexes) {
            var parts = physicalGate(s, annex);
            if (parts.containsKey(local)) {
                boolean open = !level.getBlockState(pos).getValue(BlockStateProperties.OPEN);
                return cyclePhysical(level, s, annex, parts, open) || message(player,"blocked");
            }
            if (annex.parent().panels().contains(local)) {
                if (!s.online || !s.backbone) return message(player,"offline");
                return transfer(level,player,root.offset(landing(annex.entrance())));
            }
            if (annex.entrance().panels().contains(local))
                return transfer(level,player,root.offset(landing(annex.parent())));
        }
        if (local.getX() == 2 && (local.getZ() == 0 || local.getZ() == -3)) return transfer(level,player,s.center);
        for (var gate : StationTopology.phased().gates()) {
            if (!gate.panels().contains(local)) continue;
            if (!s.online || !s.backbone || !gate.connected()) return message(player,"offline");
            if (gate.axis() == Direction.Axis.Y) {
                boolean upper = local.getY() >= 4;
                if (s.deck < (upper ? 1 : 2)) return message(player,"order");
                int targetY = local.getY() == 4 ? 15 : local.getY() == 0 ? -13 : 1;
                return transfer(level,player,root.offset(2,targetY,24));
            }
            var m = gate.module();
            if (m == HV_WORKSHOP && has(s,EV_WORKSHOP)) m = EV_WORKSHOP;
            if (m != null && (!has(s,m) || StationMachines.at(level,s,m) == null)) return message(player,"order");
            var first = gate.panels().getFirst();
            var second = gate.panels().get(2);
            boolean forward = gate.panels().indexOf(local) < 2;
            var target = forward ? second : first;
            var delta = target.subtract(forward ? first : second);
            return transfer(level,player,root.offset(target).offset(Integer.signum(delta.getX()),0,Integer.signum(delta.getZ())));
        }
        return message(player,"blocked");
    }

    static void closeUnpoweredCabinGates(ServerLevel level, StationService s) {
        if (s.online && s.oxygen > 0) return;
        var root = anchor(s);
        for (var annex : s.annexes) {
            var parts = physicalGate(s, annex);
            var at = root.offset(annex.entrance().lower());
            if (!parts.isEmpty() && level.hasChunkAt(at)) {
                var state = level.getBlockState(at);
                if (state.is(StationSystems.LOCK.get()) && state.getValue(BlockStateProperties.OPEN))
                    cyclePhysical(level,s,annex,parts,false);
            }
        }
    }

    private static boolean sealedFrames(ServerLevel level, StationService s, StationAnnex annex) {
        var direction = annex.parent().outward();
        var axis = direction.getAxis();
        var root = anchor(s);
        for (int step = 1; step <= 3; step++) {
            var center = annex.parent().lower().relative(direction,step);
            if (!sealedFrame(level,root,center,axis,false)) return false;
        }
        if (!sealedFrame(level,root,annex.entrance().lower(),axis,true)) return false;
        for (var exit : annex.exits()) {
            if (!sealedFrame(level,root,exit.lower(),axis,true)) return false;
        }
        return !CabinYard.STARTER.contains(annex.parent())
                || sealedFrame(level,root,annex.parent().lower(),axis,true);
    }

    private static boolean sealedFrame(ServerLevel level, BlockPos root, BlockPos center, Direction.Axis axis, boolean door) {
        var middle = root.offset(center);
        if (!level.hasChunkAt(middle)) return false;
        var middleState = level.getBlockState(middle);
        boolean open = door && middleState.is(StationSystems.LOCK.get())
                && middleState.getValue(BlockStateProperties.OPEN);
        for (var part : CabinDesign.aperture(center,axis,door).entrySet()) {
            var at = root.offset(part.getKey());
            if (!level.hasChunkAt(at)) return false;
            var state = level.getBlockState(at);
            if (!state.is(StationSystems.LOCK.get()) || state.getValue(BlockStateProperties.AXIS) != axis
                    || state.getValue(StationBulkhead.FRAME) != CabinDesign.frameIndex(part.getValue())
                    || state.getValue(BlockStateProperties.OPEN) != open) return false;
        }
        return true;
    }

    static Map<BlockPos,Character> physicalGate(StationService s, StationAnnex annex) {
        if (annex.design == null || !annex.design.wide()) return Map.of();
        var parent = annex.parent();
        var axis = parent.outward().getAxis();
        var parts = new LinkedHashMap<BlockPos,Character>();
        if (CabinYard.STARTER.contains(parent) || s.annexes.stream().anyMatch(other ->
                other.design != null && other.design.wide() && other.exits().contains(parent))) {
            parts.putAll(CabinDesign.aperture(parent.lower(), axis, true));
        } else {
            for (var position : parent.panels()) parts.put(position, 'P');
        }
        parts.putAll(CabinDesign.aperture(annex.entrance().lower(), axis, true));
        return parts;
    }

    static boolean cyclePhysical(ServerLevel level, StationService s, StationAnnex annex,
                                 Map<BlockPos,Character> parts, boolean open) {
        if (parts.isEmpty() || open && (!s.online || !s.backbone || s.oxygen == 0 || s.orbit.moving())) return false;
        var root = anchor(s);
        var axis = annex.parent().outward().getAxis();
        for (var part : parts.entrySet()) {
            var at = root.offset(part.getKey());
            if (!level.hasChunkAt(at)) return false;
            var state = level.getBlockState(at);
            if (!state.is(StationSystems.LOCK.get()) || state.getValue(StationBulkhead.FRAME) != CabinDesign.frameIndex(part.getValue())
                    || part.getValue() != 'P' && state.getValue(BlockStateProperties.AXIS) != axis) return false;
            if (!open && !level.getEntities((net.minecraft.world.entity.Entity)null,
                    new net.minecraft.world.phys.AABB(at), e -> !e.isSpectator()).isEmpty()) return false;
        }
        if (open && (!intact(level,root,annex.plan(),null,0) || !sealedFrames(level,s,annex))) return false;
        for (var local : parts.keySet()) {
            var at = root.offset(local);
            level.setBlockAndUpdate(at, level.getBlockState(at).setValue(BlockStateProperties.OPEN,open));
        }
        return true;
    }

    private static boolean transfer(ServerLevel level, ServerPlayer player, BlockPos target) {
        if (level.hasChunkAt(target)) {
            var point = StationSystems.safe(player,level,target);
            if (point != null) {
                StationSystems.move(player,point);
                return true;
            }
        }
        return message(player,"blocked");
    }

    static boolean build(ServerLevel level, ServerPlayer player, StationService s, ItemStack held) {
        StationModule module = null;
        int next = s.deck + 1;
        if (held.is(KIT.get()) || held.is(UPPER_DECK.get()) || held.is(LOWER_DECK.get())) {
            if (next > 2 || !held.is((next == 0 ? KIT : next == 1 ? UPPER_DECK : LOWER_DECK).get())
                    || next > 0 && !ready(level,s,next == 1 ? GRAVITY : MATERIALS))
                return message(player,"order");
        } else {
            if (s.deck < 0) return false;
            for (var bay : StationModules.Bay.values()) if (held.is(bay.kit.get())) {
                module = bay.module();
                if (has(s,module) || module == HV_WORKSHOP && has(s,EV_WORKSHOP) || module.requiredDeck() > s.deck
                        || bay.prerequisite != null && !ready(level,s,bay.prerequisite.module()))
                    return message(player,"order");
            }
            if (module == null) return false;
        }
        if (s.orbit.moving() || !s.online || s.deck >= 0 && !s.backbone || !player.mayBuild()) return message(player,"offline");
        var plan = module == null ? StationPlan.deck(s,next) : StationPlan.MODULES.get(module);
        var bill = bill(held.getItem(),plan,module);
        if (!player.hasInfiniteMaterials()) {
            boolean enough = true;
            for (var e : bill.entrySet()) if (player.getInventory().countItem(e.getKey()) < e.getValue()) {
                player.displayClientMessage(Component.translatable("astra.station.bill",e.getValue(),e.getKey().getDescription()),false);
                enough = false;
            }
            if (!enough) return true;
        }
        if (!place(level,player,s,plan,module)) return message(player,"blocked");
        if (!player.hasInfiniteMaterials()) bill.forEach((item,count) ->
                player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item),count,player.inventoryMenu.getCraftSlots()));
        if (module == null) {
            s.deck = next;
            if (next > 0 && s.openPassages) openDeckConnection(level,s,next);
            if (next == 0) cn.minerealms.ImmersiveAstra.station.interior.CabinInterior.furnish(level, anchor(s), plan.rooms(), StationTopology.doors());
        }
        else {
            if (module == EV_WORKSHOP) s.installed &= ~(1 << HV_WORKSHOP.ordinal());
            s.installed |= 1 << module.ordinal();
        }
        s.index.setDirty();
        return message(player,"built");
    }

    private static void openDeckConnection(ServerLevel level, StationService s, int deck) {
        var positions = StationTopology.deckConnection(deck).panels().stream().map(anchor(s)::offset).toList();
        for (var pos : positions) {
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).is(StationSystems.LOCK.get())
                    || !level.getEntities((Entity)null, new AABB(pos), e -> !e.isSpectator()).isEmpty()) return;
        }
        for (var pos : positions) level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
    }

    static Map<Item,Integer> bill(Item kit, StationPlan plan, StationModule module) {
        var bill = new LinkedHashMap<Item,Integer>();
        bill.put(kit,1);
        if (module != EV_WORKSHOP) {
            bill.put(PACK.get(), StationMaterials.packsForBlocks(plan.walls().size()));
            if (module == GRAVITY_CONTROL) bill.put(FIELD_PANEL_ITEM.get(),1);
            for (char ch : plan.walls().values()) if ("IEOLV".indexOf(ch) >= 0 || module == null && ch == 'F')
                bill.merge(block(module,ch).asItem(),1,Integer::sum);
        }
        return bill;
    }

    private static boolean place(ServerLevel level, ServerPlayer player, StationService s, StationPlan plan, StationModule m) {
        BlockPos root = anchor(s);
        boolean upgrade = m == EV_WORKSHOP;
        var changes = new LinkedHashMap<BlockPos,BlockState>();
        for (var entry : plan.walls().entrySet()) {
            char ch = entry.getValue();
            if (upgrade && ch != 'S') continue;
            var pos = root.offset(entry.getKey());
            var state = block(m,ch).defaultBlockState();
            if (ch == 'J') state = state.setValue(LadderBlock.FACING,Direction.NORTH);
            changes.put(pos,state);
        }
        Set<BlockPos> volume = new HashSet<>(changes.keySet());
        if (!upgrade) for (var room : plan.rooms()) volume.add(root.offset(room));
        AABB box = null;
        for (var pos : volume) {
            if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.hasChunkAt(pos) || !level.mayInteract(player,pos)) return false;
            if (upgrade ? !level.getBlockState(pos).is(block(HV_WORKSHOP,'S'))
                    : !level.isEmptyBlock(pos) || StationSystems.owner(level,pos) != null) return false;
            box = box == null ? new AABB(pos) : box.minmax(new AABB(pos));
        }
        if (box == null || !level.getEntities((Entity)null,box,e -> !e.isSpectator()
                && BlockPos.betweenClosedStream(e.getBoundingBox()).anyMatch(volume::contains)).isEmpty()) return false;
        List<BlockSnapshot> snapshots = new ArrayList<>();
        boolean done = false;
        try {
            for (var entry : changes.entrySet()) {
                var pos = entry.getKey();
                snapshots.add(BlockSnapshot.create(level.dimension(),level,pos));
                if (!level.setBlock(pos,entry.getValue(),Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS)) return false;
                if (level.getBlockEntity(pos) != null && MetaMachine.getMachine(level,pos) instanceof MetaMachine machine)
                    machine.setFrontFacing(m == null ? Direction.NORTH : m.facing(PHASED));
            }
            done = !EventHooks.onMultiBlockPlace(player,snapshots,Direction.UP) && intact(level,root,plan,m,s.openPassages ? s.deck : 0);
            return done;
        } finally {
            if (!done) for (var snapshot : snapshots.reversed()) snapshot.restore(Block.UPDATE_CLIENTS);
        }
    }

    static boolean disassemble(ServerLevel level, ServerPlayer actor, StationService s) {
        return StationSalvage.strip(level, actor, s);
    }

    static boolean message(ServerPlayer player, String id) {
        player.displayClientMessage(Component.translatable("astra.station." + id),true);
        return true;
    }
}
