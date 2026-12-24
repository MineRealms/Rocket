package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Geometry only. No building jobs, inventory, cabin serials or per-block data cross the wire. */
public record StationTrimSnapshot(StationLayout layout, int decks, boolean openPassages, boolean compositeShell,
                                  boolean solarPedestals, int modules, List<Annex> annexes) {
    private static final byte VERSION = 1;
    private static final int MAX_ANNEXES = 32, HEADER_BYTES = 8, MAX_ANNEX_BYTES = 15;
    private static final StationAnnex.Kind[] KINDS = StationAnnex.Kind.values();

    public StationTrimSnapshot {
        annexes = List.copyOf(annexes);
    }

    public boolean has(StationModule module) {
        return (modules & (1 << module.ordinal())) != 0;
    }

    Port dock() {
        return layout.stacked() ? StationTopology.TERMINAL_HATCH : null;
    }

    public record Annex(StationAnnex.Kind kind, Port parent, boolean openPassages, CabinDesign design, int roll) {
        CabinDesign.Shape geometry() {
            if (design != null) return design.generate(parent, roll);
            var annex = new StationAnnex(kind, parent, openPassages);
            return new CabinDesign.Shape(annex.entrance(), annex.exits(), annex.trimWalls(), Set.of());
        }
    }

    static void write(CompoundTag packet, BlockPos origin, StationLayout layout, int decks, boolean openPassages,
                      boolean compositeShell, boolean solarPedestals, Predicate<StationModule> formed,
                      List<StationAnnex> annexes) {
        int modules = 0;
        for (var module : StationModule.values()) {
            if (module.supported(layout) && (layout != StationLayout.PHASED || module.requiredDeck() <= decks)
                    && formed.test(module)) modules |= 1 << module.ordinal();
        }
        // An upgraded EV workshop also satisfies Forge's HV formation test at the same socket.
        if ((modules & (1 << StationModule.EV_WORKSHOP.ordinal())) != 0)
            modules &= ~(1 << StationModule.HV_WORKSHOP.ordinal());

        // Parent sockets are local to the site (X/Z ±64, Y ±45), so each axis fits a signed byte.
        int count = Math.min(MAX_ANNEXES, annexes.size());
        var out = ByteBuffer.allocate(HEADER_BYTES + count * MAX_ANNEX_BYTES);
        int flags = (openPassages ? 1 : 0) | (compositeShell ? 2 : 0) | (solarPedestals ? 4 : 0);
        out.put(VERSION).put((byte)layout.id).put((byte)decks).put((byte)flags).putInt(modules);
        for (int i = 0; i < count; i++) {
            var annex = annexes.get(i).trim();
            Port port = annex.parent();
            var pos = port.lower();
            out.put((byte)annex.kind().ordinal()).put((byte)pos.getX()).put((byte)pos.getY()).put((byte)pos.getZ());
            out.put((byte)port.outward().get3DDataValue()).put((byte)(port.single() ? 1 : 0));
            out.put((byte)(annex.openPassages() ? 1 : 0)).put((byte)annex.roll());
            var design = annex.design();
            if (design != null) {
                out.put((byte)design.radius()).put((byte)design.depth()).put((byte)(design.box() ? 1 : 0));
                out.put((byte)design.tier()).put((byte)design.kind()).put((byte)design.generation());
                out.put((byte)(design.throughTail() ? 1 : 0));
            }
        }
        packet.putLong("TrimOrigin", origin.asLong());
        packet.putByteArray("Trim", Arrays.copyOf(out.array(), out.position()));
    }

    public static StationTrimSnapshot read(CompoundTag packet) {
        byte[] bytes = packet.getByteArray("Trim");
        if (bytes.length < HEADER_BYTES || bytes.length > HEADER_BYTES + MAX_ANNEXES * MAX_ANNEX_BYTES) return null;
        var in = ByteBuffer.wrap(bytes);
        if (in.get() != VERSION) return null;
        try {
            var layout = StationLayout.byId(in.get());
            int decks = in.get(), flags = in.get(), modules = in.getInt();
            if (decks < 0 || decks > 2) return null;
            var annexes = new ArrayList<Annex>();
            while (in.hasRemaining()) {
                int kind = in.get();
                var pos = new BlockPos(in.get(), in.get(), in.get());
                int face = in.get();
                if (annexes.size() >= MAX_ANNEXES || kind < 0 || kind >= KINDS.length
                        || !StationAnnex.withinSite(pos) || face < 0 || face >= 6) return null;
                var port = new Port(pos, Direction.from3DDataValue(face), in.get() != 0);
                boolean open = in.get() != 0;
                int roll = in.get();
                if (roll < 0 || roll > 3 || KINDS[kind] == StationAnnex.Kind.CARGO
                        && port.outward().getAxis().isVertical()) return null;
                CabinDesign design = KINDS[kind] == StationAnnex.Kind.CUSTOM
                        ? new CabinDesign(in.get(), in.get(), in.get() != 0, in.get(), in.get(), in.get(), in.get() != 0)
                        : null;
                annexes.add(new Annex(KINDS[kind], port, open, design, roll));
            }
            return new StationTrimSnapshot(layout, decks, (flags & 1) != 0, (flags & 2) != 0,
                    (flags & 4) != 0, modules, annexes);
        } catch (BufferUnderflowException | IllegalArgumentException | IllegalStateException malformed) {
            return null;
        }
    }
}
