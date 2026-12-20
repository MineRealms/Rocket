package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.station.StationLayout.PHASED;

/** Shared cell coordinates for construction, GT previews, access control and pressure checks. */
record StationPlan(Map<BlockPos, Character> walls, Set<BlockPos> rooms) {
    static final List<StationPlan> DECKS = List.of(deck(0, true), deck(1, true), deck(2, true));
    static final List<StationPlan> LEGACY_DECKS = List.of(deck(0, false), deck(1, false), deck(2, false));

    static StationPlan deck(StationService station, int deck) {
        return (station.openPassages ? DECKS : LEGACY_DECKS).get(deck);
    }
    static final Map<StationModule, StationPlan> MODULES = new EnumMap<>(StationModule.class);
    static {
        for (var m : StationModule.values()) MODULES.put(m, module(m));
    }

    private static StationPlan deck(int deck, boolean passage) {
        Map<BlockPos,Character> walls = new LinkedHashMap<>();
        if (deck == 0) {
            for (int z = 0; z < PHASED.serviceLength; z++)
                for (int y = StationTemplate.coreMin(PHASED); y <= StationTemplate.coreMax(PHASED); y++)
                    for (int x = StationTemplate.coreMin(PHASED); x <= StationTemplate.coreMax(PHASED); x++) {
                        char symbol = StationTemplate.symbol(x, y, z, PHASED);
                        if (symbol != ' ' && symbol != 'A') walls.put(new BlockPos(x,y,z),symbol);
                    }
            for (int x : new int[]{-3,-2,6,7}) for (int z = 2; z < 6; z++) walls.put(new BlockPos(x,1,z),'V');
        }
        var topology = StationTopology.phased();
        topology.blocks().forEach((pos, ch) -> {
            if (StationTopology.deck(PHASED,pos) == deck) walls.put(pos,ch);
        });
        Set<BlockPos> rooms = new HashSet<>();
        for (var pos : topology.interior()) if (StationTopology.deck(PHASED,pos) == deck) rooms.add(pos);
        if (passage) {
            walls.entrySet().removeIf(cell -> cell.getValue() == 'J' || StationTopology.ladderSupport(cell.getKey()));
            if (deck == 0) {
                for (int y = 1; y <= 2; y++) {
                    var entrance = new BlockPos(2,y,0);
                    walls.remove(entrance);
                    rooms.add(entrance);
                }
                for (int z = PHASED.serviceLength - 1; z <= PHASED.nodeZ - 2; z++) {
                    var lower = new BlockPos(2,1,z);
                    walls.remove(lower);
                    walls.put(lower.above(),'R');
                    rooms.add(lower);
                }
            }
        }
        rooms.removeIf(pos -> walls.containsKey(pos) && walls.get(pos) != 'J');
        return new StationPlan(Collections.unmodifiableMap(walls), Set.copyOf(rooms));
    }

    private static StationPlan module(StationModule m) {
        Map<BlockPos,Character> walls = new LinkedHashMap<>();
        for (int d = m.startDepth(PHASED); d < m.length(PHASED); d++)
            for (int y = m.min(PHASED); y <= m.max(PHASED); y++)
                for (int x = m.min(PHASED); x <= m.max(PHASED); x++) {
                    char symbol = m.symbol(x, y, d, PHASED);
                    if (symbol != ' ' && symbol != 'A') walls.put(m.cell(BlockPos.ZERO,x,y,d,PHASED), symbol);
                }
        Set<BlockPos> rooms = new HashSet<>();
        m.addInterior(rooms, PHASED);
        return new StationPlan(Collections.unmodifiableMap(walls), Set.copyOf(rooms));
    }
}
