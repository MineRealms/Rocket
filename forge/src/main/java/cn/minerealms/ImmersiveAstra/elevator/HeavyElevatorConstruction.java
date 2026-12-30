package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.rocket.S50ConstructionLedger;
import cn.minerealms.ImmersiveAstra.station.StationBlocks;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.lighting.StationLighting;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Builds the heavy station's real pressure decks without replacing player blocks. */
public final class HeavyElevatorConstruction extends SavedData {
    private static final int SCHEMA = 1;
    public static final int PRICE = S50ConstructionLedger.PRICE;
    private static final String DATA_ID = "immersiveastra_heavy_station_construction";
    private static final int PLACEMENTS_PER_TICK = 640;
    private static final int DECK_MIN_Y = -13;
    private static final int DECK_MAX_Y = 67; // Legacy construction order
    private static final int KEPLER_MAX_Y = 69;
    private static final int[] LAMP_DECKS = {44, 65};
    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final ResourceLocation GTCA_CASING =
            ResourceLocation.fromNamespaceAndPath("gtca", "space_elevator_base_casing");
    private static final TicketType<UUID> BUILD_TICKET = TicketType.create(
            "astra_heavy_elevator_build", Comparator.<UUID>naturalOrder(), 40);
    private static final ThreadLocal<BlockPos.MutableBlockPos> WORK_POSITION =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private enum Material {
        FLOOR, CASING, GLASS, LAMP, LADDER_NORTH, LADDER_SOUTH, LADDER_EAST, LADDER_WEST, WALKWAY,
        STEEL, DECK, ROBUST, ZPM, UVH, ZB, ASSEMBLY, COIL, COLD, CONTROL, CPU, FRAME, POWER, VENT;

        static Material kepler(String id) {
            return switch (id) {
                case "north" -> LADDER_NORTH;
                case "south" -> LADDER_SOUTH;
                case "west" -> LADDER_WEST;
                case "east" -> LADDER_EAST;
                default -> valueOf(id.toUpperCase(java.util.Locale.ROOT));
            };
        }

        private BlockState cached;

        BlockState state() {
            return switch (this) {
                case FLOOR -> StationBlocks.FLOOR.get().defaultBlockState();
                case WALKWAY -> GTBlocks.CASING_STAINLESS_CLEAN.get().defaultBlockState();
                case CASING -> StationBlocks.CASING.get().defaultBlockState();
                case GLASS -> StationBlocks.WINDOW.get().defaultBlockState();
                case LAMP -> StationLighting.DECK.get().facing(Direction.DOWN);
                case LADDER_NORTH -> ladder(Direction.NORTH);
                case LADDER_SOUTH -> ladder(Direction.SOUTH);
                case LADDER_EAST -> ladder(Direction.EAST);
                case LADDER_WEST -> ladder(Direction.WEST);
                case STEEL -> GTBlocks.CASING_STEEL_SOLID.get().defaultBlockState();
                default -> {
                    if (cached == null) cached = TitanFitout.casing(name().toLowerCase(java.util.Locale.ROOT));
                    yield cached;
                }
            };
        }

        private static BlockState ladder(Direction direction) {
            return ElevatorTrips.SERVICE_LADDER.get().defaultBlockState().setValue(LadderBlock.FACING, direction);
        }
    }

    private record BuildChunk(int x, int z, int[] placements) {}

    private static final class Ticket {
        // Keep old construction cursors attached to their original chunk order.
        boolean kepler = true;
        List<BuildChunk> sections() { return kepler ? Plans.KEPLER : Plans.ORBITAL; }

        int chunk;
        int block;
        int walkwayChunk;
        int terminalCell;
        boolean operational;
        boolean verifyDeck;
        BlockPos obstruction;
    }

    // Deferred until the first request. No GT or Forge registry references are
    // consulted while the immutable relative plan is being assembled.
    private static final class Plans {
        static final List<BuildChunk> KEPLER = KeplerPlan.sections(id -> Material.kepler(id).ordinal(), BuildChunk::new);
        static final List<BuildChunk> ORBITAL = createPlan();
        static final Material[] MATERIALS = Material.values();
        static final List<BuildChunk> WALKWAYS = ORBITAL.stream()
                .map(chunk -> new BuildChunk(chunk.x, chunk.z, Arrays.stream(chunk.placements)
                        .filter(cell -> MATERIALS[cell >>> 24] == Material.WALKWAY).toArray()))
                .filter(chunk -> chunk.placements.length > 0)
                .toList();
    }

    private record LegacyChunk(ServerLevel level, ChunkPos pos) {}
    private static final java.util.Queue<LegacyChunk> LEGACY =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    private final Map<UUID, Ticket> tickets = new LinkedHashMap<>();
    private int turn;
    private final S50ConstructionLedger cargo = new S50ConstructionLedger();

    public static Item casingItem() {
        return ForgeRegistries.ITEMS.containsKey(GTCA_CASING)
                ? ForgeRegistries.ITEMS.getValue(GTCA_CASING) : StationBlocks.CASING_ITEM.get();
    }
    public static boolean signed(ServerLevel level, UUID station, UUID owner, UUID ship) {
        if(level==null || station==null || owner==null || ship==null)return false;
        var route=StationData.get(level.getServer()).station(station);
        return route != null && route.owns(owner) && storage(level).cargo.signed(ship, station, owner);
    }

    public static void reconcile(ServerLevel level, cn.minerealms.ImmersiveAstra.rocket.RocketEntity ship,
                                 UUID station, UUID owner) {
        var remaining = storage(level).cargo.replay(ship.getUUID(), station, owner, ship.cargo().serializeNBT());
        if (remaining != null) ship.cargo().deserializeNBT(remaining);
    }

    public static int delivered(ServerLevel level,StationData.Station route) {
        var data=storage(level);
        return data.tickets.containsKey(route.id)?PRICE:data.cargo.delivered(route.id);
    }
    /** Withdraw a partial shipment into the owner's inventory while visiting this elevator berth. */
    public static int withdrawFreight(ServerPlayer player,StationData.Station route) {
        ServerLevel level=player.serverLevel();
        if(route==null || !route.owns(player.getUUID()) || !route.isHeavyElevator()
                || !level.dimension().equals(StationService.host(level.getServer()))
                || !route.contains(player.getX(),player.getZ()))return 0;
        var data=storage(level);int available=data.cargo.delivered(route.id);
        int left=available;
        while(left>0){
            var stack=new net.minecraft.world.item.ItemStack(casingItem(),Math.min(left,casingItem().getMaxStackSize()));
            int before=stack.getCount();player.getInventory().add(stack);
            int inserted=before-stack.getCount();if(inserted==0)break;left-=inserted;
        }
        if(left!=available){
            data.cargo.setBalance(route.id, left);
            data.setDirty();player.getInventory().setChanged();
        }
        return available-left;
    }
    public static boolean accepts(ServerLevel level,StationData.Station route,UUID actor) {
        if(route==null || route.archived || !route.isHeavyElevator() || !route.owns(actor) || !ElevatorTerminals.groundPresent(route,level.getServer()))return false;
        var host=level.getServer().getLevel(StationService.host(level.getServer()));
        return host!=null && route.anchor().getY()+DECK_MIN_Y>=host.getMinBuildHeight()
                && route.anchor().getY() + KEPLER_MAX_Y < host.getMaxBuildHeight() && delivered(level,route)<PRICE;
    }
    public static void receive(ServerLevel level,cn.minerealms.ImmersiveAstra.rocket.RocketEntity craft,
                               StationData.Station route,UUID actor) {
        var data=storage(level);
        if(route==null || level!=craft.level() || level.getEntity(craft.getUUID())!=craft
                || !craft.freightFor(actor,route.id) || !level.dimension().equals(StationService.host(level.getServer()))
                || craft.position().distanceToSqr(route.berth())>16)return;
        UUID vehicle = craft.getUUID();
        if (data.cargo.signed(vehicle, route.id, actor)) {
            reconcile(level, craft, route.id, actor);
            return;
        }
        if (route.elevatorGround() == null) return;
        level.getServer().overworld().getChunkAt(route.elevatorGround());
        if (!accepts(level, route, actor)) return;
        int old = data.cargo.delivered(route.id), limit = data.cargo.allowance(route.id), count = 0;
        var before = craft.cargo().serializeNBT();
        var staged = new net.minecraftforge.items.ItemStackHandler(craft.cargo().getSlots());
        staged.deserializeNBT(before.copy());
        for (int i = 0; i < staged.getSlots() && count < limit; i++) {
            if (staged.getStackInSlot(i).is(casingItem()))
                count += staged.extractItem(i, limit - count, false).getCount();
        }
        var remaining = staged.serializeNBT();
        if (!data.cargo.receive(vehicle, route.id, actor, count, before, remaining)) return;
        if (old + count == PRICE) data.schedule(route.id);
        if (!S50ConstructionLedger.commit(level.getServer().overworld(), DATA_ID, data.save(new CompoundTag()))) {
            data.tickets.remove(route.id);
            data.cargo.rollback(vehicle, route.id, old);
            return;
        }
        craft.cargo().deserializeNBT(remaining);
        data.setDirty();
    }
    private void schedule(UUID route) {
        Ticket ticket=new Ticket();ticket.walkwayChunk=Plans.WALKWAYS.size();
        tickets.put(route,ticket);cargo.setBalance(route, 0);setDirty();
    }

    public static boolean busy(ServerLevel level, UUID route) {
        var data = storage(level);
        var ticket = data.tickets.get(route);
        return data.cargo.delivered(route) > 0 || ticket != null && (!ticket.operational
                || ticket.chunk < ticket.sections().size() || ticket.walkwayChunk < Plans.WALKWAYS.size());
    }

    private static HeavyElevatorConstruction storage(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                HeavyElevatorConstruction::load, HeavyElevatorConstruction::new,
                DATA_ID);
    }

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener(HeavyElevatorConstruction::tick);
        MinecraftForge.EVENT_BUS.addListener(HeavyElevatorConstruction::loadedChunk);
        MinecraftForge.EVENT_BUS.addListener(HeavyElevatorConstruction::stopped);
        HeavyElevatorGroundStructure.init();
    }

    public static boolean request(ServerLevel level, StationData.Station route, ServerPlayer actor) {
        if (level == null || actor == null || route == null || !route.isHeavyElevator() || route.elevatorGround() == null
                || !route.owns(actor.getUUID()) || !level.dimension().equals(StationService.host(level.getServer()))) {
            return false;
        }
        var data = storage(level);
        if (data.tickets.containsKey(route.id)) return true;
        if(actor.isShiftKeyDown() && data.cargo.delivered(route.id) > 0){
            int count=withdrawFreight(actor,route);
            actor.displayClientMessage(Component.translatableWithFallback("immersiveastra.workflow.freight_refunded","Recovered %s construction casings",count),false);
            return count>0;
        }
        BlockPos anchor = route.anchor();
        if (anchor.getY() + DECK_MIN_Y < level.getMinBuildHeight()
                || anchor.getY() + KEPLER_MAX_Y >= level.getMaxBuildHeight()) {
            actor.displayClientMessage(Component.translatable("ia.outreach.lift.low"), false);
            return false;
        }
        Item casing = ForgeRegistries.ITEMS.containsKey(GTCA_CASING)
                ? ForgeRegistries.ITEMS.getValue(GTCA_CASING) : StationBlocks.CASING_ITEM.get();
        if (!actor.isCreative() && !consumeMaterial(actor.getInventory(), casing,PRICE-delivered(level,route))) {
            actor.displayClientMessage(Component.translatable("ia.outreach.lift.materials", PRICE-delivered(level,route), casing.getDescription()), false);
            return false;
        }
        data.schedule(route.id);
        actor.displayClientMessage(Component.translatable("ia.outreach.lift.queued"), false);
        return true;
    }

    private static boolean consumeMaterial(Inventory inventory, Item material,int price) {
        int available = 0;
        for (var stack : inventory.items) if (stack.is(material)) available += stack.getCount();
        if (available < price) return false;
        int remaining = price;
        for (var stack : inventory.items) {
            if (!stack.is(material)) continue;
            int amount = Math.min(remaining, stack.getCount());
            stack.shrink(amount);
            remaining -= amount;
            if (remaining == 0) break;
        }
        inventory.setChanged();
        return true;
    }

    public static boolean complete(ServerLevel level, StationData.Station route) {
        var ticket = storage(level).tickets.get(route.id);
        return ticket != null && ticket.operational;
    }

    public static BlockPos obstruction(ServerLevel level, StationData.Station route) {
        var ticket = storage(level).tickets.get(route.id);
        return ticket == null ? null : ticket.obstruction;
    }

    public static double progress(ServerLevel level, StationData.Station route) {
        Ticket ticket = storage(level).tickets.get(route.id);
        if (ticket == null) return 0.0;
        if (ticket.operational) return 1.0;
        if (ticket.chunk >= ticket.sections().size()) {
            var layout = route.isHeavyElevator() ? ElevatorTerminalLayout.HEAVY_ORBIT : ElevatorTerminalLayout.ORBIT;
            double terminal = Math.min(1, (double) ticket.terminalCell / (layout.depth * layout.width * layout.height));
            return route.isHeavyElevator() ? 0.95 + 0.045 * terminal : 0.995 * terminal;
        }
        return 0.95 * (ticket.chunk + (double) ticket.block / ticket.sections().get(ticket.chunk).placements.length)
                / ticket.sections().size();
    }

    public static boolean lampPosition(StationData.Station route, BlockPos pos) {
        var local = pos.subtract(route.anchor());
        return KeplerPlan.type(local.getX(), local.getY(), local.getZ()).equals("lamp")
                || orbitalCell(local.getX(), local.getY(), local.getZ()) == Material.LAMP;
    }

    public static boolean isHull(StationData.Station route, BlockPos pos) {
        var local = pos.subtract(route.anchor());
        Material cell = orbitalCell(local.getX(), local.getY(), local.getZ());
        return !KeplerPlan.type(local.getX(), local.getY(), local.getZ()).isEmpty()
                || cell == Material.FLOOR || cell == Material.WALKWAY || cell == Material.CASING
                || cell == Material.GLASS || cell == Material.LAMP;
    }

    private static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        LEGACY.removeIf(chunk -> chunk.level().getServer() == event.getServer());
    }

    private static void loadedChunk(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level
                && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk
                && level.dimension().equals(StationService.host(level.getServer()))) {
            LEGACY.add(new LegacyChunk(level, event.getChunk().getPos()));
        }
    }

    private static void upgradeLegacyHardware(ServerLevel level) {
        for (int budget = 0; budget < 8; budget++) {
            LegacyChunk next = LEGACY.poll();
            if (next == null) return;
            if (next.level() != level || level.getChunkSource().getChunkNow(next.pos().x, next.pos().z) == null)
                continue;
            int minX = next.pos().getMinBlockX(), minZ = next.pos().getMinBlockZ();
            var route = StationData.get(level.getServer()).at(minX + 8, minZ + 8);
            if (route == null || !route.isHeavyElevator()) continue;
            var anchor = route.anchor();
            var pos = new BlockPos.MutableBlockPos();
            for (int x = minX; x < minX + 16; x++) for (int z = minZ; z < minZ + 16; z++) {
                // Only the four planned ladder columns can be upgraded. Leave water and other fittings alone.
                var rung = orbitalCell(x - anchor.getX(), -12, z - anchor.getZ());
                if (rung != null && rung.state().getBlock() instanceof ElevatorServiceLadder) {
                    var target = rung.state();
                    for (int y = -12; y <= 49; y++) {
                        pos.set(x, anchor.getY() + y, z);
                        if (ElevatorAccessPlan.oldRung(level.getBlockState(pos), target))
                            level.setBlock(pos, target, UPDATE_FLAGS);
                    }
                }
                for (int deck : LAMP_DECKS) {
                    if (orbitalCell(x - anchor.getX(), deck, z - anchor.getZ()) != Material.LAMP) continue;
                    pos.set(x, anchor.getY() + deck, z);
                    if (level.getBlockState(pos).is(Blocks.SEA_LANTERN)) level.setBlock(pos, Material.LAMP.state(), UPDATE_FLAGS);
                }
            }
        }
    }

    private static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        ServerLevel level = server.getLevel(StationService.host(server));
        if (level == null) return;
        upgradeLegacyHardware(level);
        var data = storage(level);
        if (data.tickets.isEmpty()) return;
        var stations = StationData.get(server);
        var active = data.tickets.entrySet().stream()
                .filter(entry -> entry.getValue().chunk < entry.getValue().sections().size()
                        || entry.getValue().walkwayChunk < Plans.WALKWAYS.size()
                        || !entry.getValue().operational).toList();
        if (active.isEmpty()) return;
        var entry = active.get(Math.floorMod(data.turn++, active.size()));
        var route = stations.station(entry.getKey());
        if (route == null || route.archived || !route.isElevator() || route.elevatorGround() == null) return;
        var ground = server.overworld();
        if (!ground.hasChunkAt(route.elevatorGround())) {
            ground.getChunkSource().addRegionTicket(BUILD_TICKET, new ChunkPos(route.elevatorGround()), 1, route.id);
            return;
        }
        if (!ElevatorTerminals.groundPresent(route, server)) return;
        Ticket ticket = entry.getValue();
        if (ticket.verifyDeck) {
            if (route.isHeavyElevator() && route.status != StationData.Status.READY) ticket.chunk = ticket.block = 0;
            ticket.verifyDeck = false;
            data.setDirty();
        }
        level.resetEmptyTime();
        if (route.isHeavyElevator() && ticket.chunk < ticket.sections().size()) {
            data.buildOneChunk(level, route, ticket);
        } else if (ticket.walkwayChunk < Plans.WALKWAYS.size()) {
            data.replaceWalkwayChunk(level, route, ticket);
        } else {
            data.buildTerminal(level, route, ticket);
        }
    }

    private void replaceWalkwayChunk(ServerLevel level, StationData.Station station, Ticket ticket) {
        BuildChunk batch = Plans.WALKWAYS.get(ticket.walkwayChunk);
        BlockPos anchor = station.anchor();
        ChunkPos wanted = new ChunkPos(Math.floorDiv(anchor.getX(), 16) + batch.x,
                Math.floorDiv(anchor.getZ(), 16) + batch.z);
        level.getChunkSource().addRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        if (level.getChunkSource().getChunkNow(wanted.x, wanted.z) == null) return;

        var position = WORK_POSITION.get();
        BlockState previous = Material.FLOOR.state();
        BlockState walkway = Material.WALKWAY.state();
        for (int cell : batch.placements) {
            position.set(anchor.getX() + (byte) cell,
                    anchor.getY() + (byte) (cell >>> 8), anchor.getZ() + (byte) (cell >>> 16));
            if (level.getBlockState(position) == previous) level.setBlock(position, walkway, UPDATE_FLAGS);
        }
        level.getChunkSource().removeRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        ticket.walkwayChunk++;
        setDirty();
    }

    private void buildOneChunk(ServerLevel level, StationData.Station station, Ticket ticket) {
        BlockPos anchor = station.anchor();
        BuildChunk batch = ticket.sections().get(ticket.chunk);
        ChunkPos wanted = new ChunkPos(Math.floorDiv(anchor.getX(), 16) + batch.x,
                Math.floorDiv(anchor.getZ(), 16) + batch.z);
        level.getChunkSource().addRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        var loaded = level.getChunkSource().getChunkNow(wanted.x, wanted.z);
        if (loaded == null) return;
        var position = WORK_POSITION.get();
        int start = ticket.block;
        int end = Math.min(start + PLACEMENTS_PER_TICK, batch.placements.length);
        while (ticket.block < end) {
            int cell = batch.placements[ticket.block];
            position.set(anchor.getX() + (byte) cell,
                    anchor.getY() + (byte) (cell >>> 8), anchor.getZ() + (byte) (cell >>> 16));
            var expected = Plans.MATERIALS[cell >>> 24].state();
            var actual = level.getBlockState(position);
            if (ElevatorAccessPlan.oldRung(actual, expected)) {
                if (!level.setBlock(position, expected, UPDATE_FLAGS)) break;
            } else if (actual != expected && !actual.isAir()) {
                blocked(ticket, position);
                break;
            }
            if (actual.isAir()) {
                AABB block = new AABB(position);
                if (level.players().stream().anyMatch(player -> player.getBoundingBox().intersects(block))) {
                    blocked(ticket, position);
                    break;
                }
                if (!level.setBlock(position, expected, UPDATE_FLAGS)) break;
            }
            blocked(ticket, null);
            ticket.block++;
        }
        if (ticket.block == start) return;
        if (ticket.block == batch.placements.length) {
            ticket.block = 0;
            ticket.chunk++;
            level.getChunkSource().removeRegionTicket(BUILD_TICKET, wanted, 1, station.id);
        }
        setDirty();
    }

    private void blocked(Ticket ticket, BlockPos position) {
        if (java.util.Objects.equals(ticket.obstruction, position)) return;
        ticket.obstruction = position == null ? null : position.immutable();
        setDirty();
    }

    private void buildTerminal(ServerLevel level, StationData.Station station, Ticket ticket) {
        boolean heavy = station.isHeavyElevator();
        var layout = heavy ? ElevatorTerminalLayout.HEAVY_ORBIT : ElevatorTerminalLayout.ORBIT;
        var controller = ElevatorTerminalLayout.orbitalController(station.anchor(), heavy);
        var controllerBlock = ElevatorTerminals.orbitalControllerBlock(heavy);
        if (controllerBlock == Blocks.AIR) return;
        var first = new ChunkPos(controller.offset(-layout.controllerX(), 0, 0));
        var last = new ChunkPos(controller.offset(layout.width - 1 - layout.controllerX(), 0, layout.depth - 1));
        boolean loaded = true;
        for (int z = first.z; z <= last.z; z++) for (int x = first.x; x <= last.x; x++) {
            var chunk = new ChunkPos(x, z);
            level.getChunkSource().addRegionTicket(BUILD_TICKET, chunk, 1, station.id);
            loaded &= level.getChunkSource().getChunkNow(x, z) != null;
        }
        if (!loaded) return;
        var existing = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, controller);
        if (existing instanceof ElevatorTerminalMachine terminal && terminal.getFrontFacing() == Direction.NORTH
                && (terminal.isFormed() || ElevatorFormation.tryForm(terminal))) {
            if (!terminal.isFormed()) return;
            blocked(ticket, null);
            ticket.operational = true;
            station.status = StationData.Status.READY;
            station.revision++;
            StationData.get(level.getServer()).setDirty();
            setDirty();
            return;
        }
        int layer = layout.width * layout.height;
        if (ticket.terminalCell >= layout.depth * layer && level.getGameTime() % 40 == 0) ticket.terminalCell = 0;
        int end = Math.min(ticket.terminalCell + 128, layout.depth * layer);
        while (ticket.terminalCell < end) {
            int cell = ticket.terminalCell;
            int x = cell % layout.width, y = cell / layout.width % layout.height, z = cell / layer;
            char symbol = layout.symbol(x, y, z);
            if (symbol != ' ') {
                var pos = controller.offset(x - layout.controllerX(), y - 1, z);
                var block = terminalBlock(layout, symbol, z, x, y);
                var state = level.getBlockState(pos);
                if (state.is(block) || symbol == 'P' && ElevatorTerminals.acceptsExistingPort(layout, state.getBlock())) {
                    if (symbol == 'S' && existing instanceof ElevatorTerminalMachine terminal
                            && terminal.getFrontFacing() != Direction.NORTH) {
                        blocked(ticket, pos);
                        return;
                    }
                } else {
                    var local = pos.subtract(station.anchor());
                    var shell = heavy ? orbitalCell(local.getX(), local.getY(), local.getZ()) : null;
                    if (heavy && ticket.kepler) {
                        String id = KeplerPlan.type(local.getX(), local.getY(), local.getZ());
                        shell = id.isEmpty() ? null : Material.kepler(id);
                    }
                    if (!state.isAir() && (shell == null || shell.state() != state)) {
                        blocked(ticket, pos);
                        return;
                    }
                    if (level.players().stream().anyMatch(player -> player.getBoundingBox().intersects(new AABB(pos)))) return;
                    if (!level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS)) return;
                    var part = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, pos);
                    if (part != null) part.setFrontFacing(Direction.NORTH);
                }
            }
            blocked(ticket, null);
            ticket.terminalCell++;
            setDirty();
        }
    }

    private static Block terminalBlock(ElevatorTerminalLayout layout, char symbol, int z, int x, int y) {
        if (symbol == 'S') return ElevatorTerminals.orbitalControllerBlock(layout.heavy);
        if (symbol == 'C') return layout.heavy ? ElevatorTerminals.heavyShell() : GTBlocks.CASING_STEEL_SOLID.get();
        if (layout.heavy && symbol == 'P' && z == 0 && x == 1) {
            var part = y == 2 ? com.gregtechceu.gtceu.common.data.GTMachines.ITEM_IMPORT_BUS[com.gregtechceu.gtceu.api.GTValues.UHV]
                    : com.gregtechceu.gtceu.common.data.GTMachines.ITEM_EXPORT_BUS[com.gregtechceu.gtceu.api.GTValues.UHV];
            if (part != null) return part.getBlock();
        }
        return layout.heavy ? ElevatorTerminals.heavyFrame() : GTBlocks.CASING_STAINLESS_CLEAN.get();
    }

    static boolean commissionStandard(ServerLevel ground, StationData.Station route, ServerPlayer actor) {
        if (!route.owns(actor.getUUID()) || route.isHeavyElevator() || route.status == StationData.Status.READY) return false;
        var data = storage(ground);
        if (data.tickets.containsKey(route.id)) return true;
        var layout = ElevatorTerminalLayout.ORBIT;
        Map<Item, Integer> materials = new LinkedHashMap<>();
        for (int z = 0; z < layout.depth; z++) for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            char symbol = layout.symbol(x, y, z);
            if (symbol != ' ') materials.merge(terminalBlock(layout, symbol, z, x, y).asItem(), 1, Integer::sum);
        }
        if (!actor.isCreative()) {
            var missing = materials.entrySet().stream().filter(entry -> actor.getInventory().items.stream()
                    .filter(stack -> stack.is(entry.getKey())).mapToInt(net.minecraft.world.item.ItemStack::getCount).sum() < entry.getValue())
                    .map(entry -> Component.literal(entry.getValue() + " × ").append(entry.getKey().getDescription()))
                    .toList();
            if (!missing.isEmpty()) {
                actor.displayClientMessage(Component.translatable("immersiveastra.elevator.control.missing_materials",
                        net.minecraft.network.chat.ComponentUtils.formatList(missing, Component.literal(", "))), false);
                return false;
            }
            materials.forEach((item, count) -> consumeMaterial(actor.getInventory(), item, count));
        }
        var ticket = new Ticket();
        ticket.kepler = false;
        ticket.chunk = Plans.ORBITAL.size();
        ticket.walkwayChunk = Plans.WALKWAYS.size();
        data.tickets.put(route.id, ticket);
        data.setDirty();
        return true;
    }

    private static List<BuildChunk> createPlan() {
        List<BuildChunk> sections = new ArrayList<>();
        for (int cz = -8; cz < 8; cz++) {
            for (int cx = -8; cx < 8; cx++) {
                List<Integer> placements = new ArrayList<>();
                for (int y = DECK_MIN_Y; y <= DECK_MAX_Y; y++) {
                    for (int z = cz * 16; z < cz * 16 + 16; z++) {
                        for (int x = cx * 16; x < cx * 16 + 16; x++) {
                            Material material = orbitalCell(x, y, z);
                            if (material != null) {
                                placements.add((x & 255) | ((y & 255) << 8) | ((z & 255) << 16)
                                        | (material.ordinal() << 24));
                            }
                        }
                    }
                }
                if (!placements.isEmpty()) sections.add(new BuildChunk(cx, cz,
                        placements.stream().mapToInt(Integer::intValue).toArray()));
            }
        }
        // Start around the south boarding bridge and work outwards.
        sections.sort(Comparator.comparingInt(chunk -> Math.abs(chunk.x) + Math.abs(chunk.z + 6)));
        return List.copyOf(sections);
    }

    private static Material orbitalCell(int x, int y, int z) {
        int ax = radius(x), az = radius(z);
        boolean zFace = az >= ax;
        int outward = zFace ? az : ax;
        int tangent = zFace ? x : z;
        boolean lift = tangent == 0 && outward == 87;
        if (lift && y >= -12 && y <= 49) {
            return zFace ? z < 0 ? Material.LADDER_NORTH : Material.LADDER_SOUTH
                    : x < 0 ? Material.LADDER_WEST : Material.LADDER_EAST;
        }
        if (tangent == 0 && outward == 86 && y >= -12 && y < 49) return Material.CASING;
        if (y == -13 && (outward >= 50 && outward < 86 && near(tangent, 17, 4)
                || outward >= 81 && outward < 89 && inside(tangent, 22))) return Material.WALKWAY;
        if (y == 25 && z >= -121 && z < -92 && x >= -5 && x < 6) return Material.FLOOR;
        if (y == 48 && outward >= 64 && outward < 95 && inside(tangent, 5)) return Material.WALKWAY;

        if (outward < 96 && Math.min(ax, az) < 78 && outward >= 56) {
            if (y >= 24 && y < 26 || y >= 44 && y < 46) {
                if (y == 45) return Material.WALKWAY;
                return y == 44 && x % 8 == 0 && z % 8 == 0 ? Material.LAMP : Material.FLOOR;
            }
            if (y >= 26 && y < 44) {
                boolean outerWall = outward >= 93 || Math.min(ax, az) >= 75 && outward >= 78;
                boolean innerWall = outward < 59;
                if (outerWall) {
                    boolean moduleDoor = outward >= 93 && y < 34
                            && (inside(tangent, 5) || near(tangent, 56, 5));
                    if (moduleDoor) return null;
                    boolean glazing = y >= 34 && y < 38 && outward >= 93
                            && (near(tangent, 13, 3) || near(tangent, 28, 3)
                            || near(tangent, 44, 3) || near(tangent, 70, 3));
                    return glazing ? Material.GLASS : Material.CASING;
                }
                if (innerWall || outward >= 67 && outward < 93
                        && (tangent == -47 || tangent == -21 || tangent == 21 || tangent == 47)) {
                    return Material.CASING;
                }
            }
        }

        if (outward < 64 && (y >= 46 && y < 49 || y >= 65 && y < 68)) {
            return y == 65 && x % 16 == 0 && z % 16 == 0 ? Material.LAMP : Material.FLOOR;
        }
        if (outward >= 64 && outward < 67 && y >= 49 && y < 65) {
            if (inside(tangent, 5) && y < 57) return null;
            return y >= 54 && y < 61 && (near(tangent, 20, 4)
                    || near(tangent, 33, 4) || near(tangent, 46, 4)) ? Material.GLASS : Material.CASING;
        }
        return null;
    }

    private static boolean near(int coordinate, int centre, int radius) {
        return inside(coordinate - centre, radius) || inside(coordinate + centre, radius);
    }

    private static boolean inside(int coordinate, int radius) {
        return coordinate >= -radius && coordinate < radius;
    }

    private static int radius(int coordinate) {
        return coordinate >= 0 ? coordinate : -coordinate - 1;
    }

    private static HeavyElevatorConstruction load(CompoundTag root) {
        if (root.getInt("Schema") != SCHEMA) throw new IllegalStateException("Unknown heavy station construction schema");
        var saved = new HeavyElevatorConstruction();
        for (Tag tag : root.getList("Tickets", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            Ticket ticket = new Ticket();
            ticket.kepler = entry.getBoolean("Kepler");
            ticket.chunk = entry.getInt("Chunk");
            ticket.block = entry.getInt("Block");
            ticket.walkwayChunk = entry.getInt("WalkwayChunk");
            ticket.terminalCell = Math.max(0, entry.getInt("TerminalCell"));
            ticket.operational = entry.getBoolean("Operational");
            ticket.verifyDeck = entry.getBoolean("RecheckLegacyDeck") || !entry.contains("TerminalCell", Tag.TAG_INT);
            if (entry.contains("Obstruction", Tag.TAG_LONG)) ticket.obstruction = BlockPos.of(entry.getLong("Obstruction"));
            if (ticket.chunk < 0 || ticket.chunk > ticket.sections().size() || ticket.block < 0
                    || ticket.walkwayChunk < 0 || ticket.walkwayChunk > Plans.WALKWAYS.size()
                    || ticket.chunk == ticket.sections().size() && ticket.block != 0
                    || ticket.chunk < ticket.sections().size()
                    && ticket.block >= ticket.sections().get(ticket.chunk).placements.length
                    || saved.tickets.putIfAbsent(entry.getUUID("Station"), ticket) != null) {
                throw new IllegalStateException("Invalid heavy station construction ticket");
            }
        }
        saved.cargo.load(root);
        return saved;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        root.putInt("Schema", SCHEMA);
        ListTag entries = new ListTag();
        tickets.forEach((station, ticket) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("Station", station);
            entry.putBoolean("Kepler", ticket.kepler);
            entry.putInt("Chunk", ticket.chunk);
            entry.putInt("Block", ticket.block);
            entry.putInt("WalkwayChunk", ticket.walkwayChunk);
            entry.putInt("TerminalCell", ticket.terminalCell);
            entry.putBoolean("Operational", ticket.operational);
            if (ticket.verifyDeck) entry.putBoolean("RecheckLegacyDeck", true);
            if (ticket.obstruction != null) entry.putLong("Obstruction", ticket.obstruction.asLong());
            entries.add(entry);
        });
        root.put("Tickets", entries);
        return cargo.save(root);
    }
}
