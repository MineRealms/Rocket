package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.common.data.GTItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Optional power outlets attached to the face of an existing, intact station wall. */
public final class StationWallPower extends SavedData {
    private static final int MAX_PANELS = 4096;
    private static final int MAX_PER_STATION = 32;
    private static final int GRID_RATE = 128;
    private static final int RESERVE_EU = 2400;
    private final List<Panel> panels = new ArrayList<>();
    private int cursor;
    // Transient measurements. Only actual accepted packets are counted, never a machine's nominal rating.
    private final Map<UUID, Meter> meters = new HashMap<>();
    private static final class Meter {
        private final int[] loads = new int[20];
        private final long[] ticks = new long[20];
        void add(long now, int amount) {
            int i = Math.floorMod(now, 20);
            loads[i] = (ticks[i] == now ? loads[i] : 0) + amount;
            ticks[i] = now;
        }
        int total(long now, int span) {
            int sum = 0;
            for (int i = 0; i < 20; i++) {
                if (now >= ticks[i] && now - ticks[i] < span) sum += loads[i];
            }
            return sum;
        }
    }
    static TerminalService.Power reading(ServerLevel level, UUID id) {
        Meter meter = get(level).meters.get(id);
        long tick = level.getServer().getTickCount() - 1L;
        return meter == null ? new TerminalService.Power(0,0,GRID_RATE)
                : new TerminalService.Power(meter.total(tick,1),meter.total(tick,20),GRID_RATE);
    }

    private record Panel(UUID station, BlockPos backing, Direction face) {
        BlockPos machine() {
            return backing.relative(face);
        }
    }

    private static StationWallPower get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(StationWallPower::load, StationWallPower::new,
                "immersiveastra_station_wall_power");
    }

    static void init() {
        MinecraftForge.EVENT_BUS.register(StationWallPower.class);
    }

    /** Installs an outlet using the same checks as the engineer's data stick. */
    public static boolean install(ServerLevel level, StationData.Station station, BlockPos backing, Direction towardMachine) {
        if (!level.dimension().equals(StationService.host(level.getServer()))
                || !eligible(station) || !StationTemplate.isLightingMount(level, station, backing)) return false;
        var bank = get(level);
        var panel = new Panel(station.id, backing.immutable(), towardMachine);
        if (!station.contains(panel.machine().getX(), panel.machine().getZ())) return false;
        if (bank.panels.contains(panel)) return true;
        if (bank.panels.size() >= MAX_PANELS
                || bank.panels.stream().filter(existing -> existing.station().equals(station.id)).count() >= MAX_PER_STATION) {
            return false;
        }
        bank.panels.add(panel);
        bank.setDirty();
        return true;
    }

    @SubscribeEvent
    public static void configure(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isShiftKeyDown()
                || event.getFace() == null || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(GTItems.TOOL_DATA_STICK.get())) return;
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(StationService.host(level.getServer()))) return;
        BlockPos backing = event.getPos();
        var station = StationData.get(level.getServer()).at(backing.getX(), backing.getZ());
        if (station == null || !StationTemplate.isLightingMount(level, station, backing)) return;
        var bank = get(level);
        var panel = new Panel(station.id, backing.immutable(), event.getFace());
        String result;
        if (!station.canBuild(player.getUUID())) {
            result = "denied";
        } else if (bank.panels.remove(panel)) {
            bank.setDirty();
            result = "removed";
        } else {
            result = install(level, station, backing, event.getFace()) ? "installed" : "unavailable";
        }
        player.displayClientMessage(Component.translatable("immersiveastra.wall_power." + result), true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        var level = server.getLevel(StationService.host(server));
        if (level == null) return;
        var bank = get(level);
        int count = bank.panels.size();
        if (count == 0) return;
        var stations = StationData.get(server);
        var remaining = new HashMap<UUID, Integer>();
        var powered = new HashSet<BlockPos>();
        // Rotate the first outlet so multiple machines sharing a budget get turns.
        bank.cursor = (bank.cursor + 1) % count;
        for (int index = 0; index < count; index++) {
            var panel = bank.panels.get((bank.cursor + index) % count);
            var station = stations.station(panel.station());
            int budget = remaining.getOrDefault(panel.station(), GRID_RATE);
            if (budget <= 0 || station == null || station.energy <= RESERVE_EU || powered.contains(panel.machine())
                    || !level.hasChunkAt(panel.machine()) || !online(level, station)
                    || !StationTemplate.isLightingMount(level, station, panel.backing())) continue;
            long used = deliver(level, station, panel, budget);
            if (used == 0) continue;
            powered.add(panel.machine());
            bank.meters.computeIfAbsent(station.id, unused -> new Meter()).add(server.getTickCount(), (int) used);
            remaining.put(panel.station(), remaining.getOrDefault(panel.station(), GRID_RATE) - (int) used);
            station.wake();
            stations.setDirty();
        }
    }

    private static boolean eligible(StationData.Station station) {
        return !station.archived && !station.isElevator() && station.status == StationData.Status.READY
                && station.travel == StationData.Travel.IDLE;
    }

    private static boolean online(ServerLevel level, StationData.Station station) {
        return eligible(station) && level.hasChunkAt(station.core())
                && MetaMachine.getMachine(level, station.core()) instanceof StationMachine core && core.isFormed();
    }

    private static long deliver(ServerLevel level, StationData.Station station, Panel panel, int budget) {
        var pos = panel.machine();
        if (!(MetaMachine.getMachine(level, pos) instanceof WorkableTieredMachine)) return 0;
        var side = panel.face().getOpposite();
        var target = GTCapabilityHelper.getEnergyContainer(level, pos, side);
        if (target == null || !target.inputsEnergy(side) || target.getInputAmperage() < 1) return 0;
        long voltage = target.getInputVoltage();
        if (voltage <= 0 || voltage > budget || voltage > station.energy - RESERVE_EU
                || target.getEnergyCanBeInserted() < voltage) return 0;

        station.energy -= voltage;
        long accepted = target.acceptEnergyFromNetwork(side, voltage, 1);
        if (accepted > 0) return voltage;
        station.energy += voltage;
        return 0;
    }

    private static StationWallPower load(CompoundTag root) {
        var bank = new StationWallPower();
        for (Tag entry : root.getList("Panels", Tag.TAG_COMPOUND)) {
            if (bank.panels.size() >= MAX_PANELS) break;
            var tag = (CompoundTag) entry;
            int face = tag.getInt("Face");
            if (!tag.hasUUID("Station") || !tag.contains("Wall", Tag.TAG_LONG)
                    || !tag.contains("Face", Tag.TAG_INT) || face < 0 || face >= Direction.values().length) continue;
            var panel = new Panel(tag.getUUID("Station"), BlockPos.of(tag.getLong("Wall")), Direction.from3DDataValue(face));
            if (!bank.panels.contains(panel)) bank.panels.add(panel);
        }
        return bank;
    }

    @Override
    public CompoundTag save(CompoundTag root) {
        var list = new ListTag();
        for (var panel : panels) {
            var tag = new CompoundTag();
            tag.putUUID("Station", panel.station());
            tag.putLong("Wall", panel.backing().asLong());
            tag.putInt("Face", panel.face().get3DDataValue());
            list.add(tag);
        }
        root.put("Panels", list);
        return root;
    }
}
