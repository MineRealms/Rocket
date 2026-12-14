package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Dockside slots are fixed relative to the S-0 anchor, independent of world coordinates. */
public enum StationModule {
    HV_WORKSHOP(StationBayId.HV_WORKSHOP, "HV Station Workshop", GTValues.HV, 2, -10, 0),
    EV_WORKSHOP(StationBayId.EV_WORKSHOP, "EV Station Workshop", GTValues.EV, 2, -10, 0),
    ASSEMBLY(StationBayId.ASSEMBLY, "IV Orbital Assembly Bay", GTValues.IV, 9, -10, 0),
    GRAVITY(StationBayId.GRAVITY, "IV Gravity Chamber", GTValues.IV, 16, -10, 512),
    VACUUM(StationBayId.VACUUM, "LuV Vacuum Chamber", GTValues.LuV, 23, -10, 2048),
    MATERIALS(StationBayId.MATERIALS, "LuV Orbital Materials Bay", GTValues.LuV, 9, 9, 0),
    CLEANROOM(StationBayId.CLEANROOM, "ZPM Station Cleanroom", GTValues.ZPM, 16, 9, 8192),
    PRECISION(StationBayId.PRECISION, "ZPM Orbital Precision Bay", GTValues.ZPM, 23, 9, 0),
    SMELTERY(StationBayId.SMELTERY, "IV Orbital Smelting Factory", GTValues.IV, 33, -10, 0),
    GRAVITY_CONTROL(StationBayId.GRAVITY_CONTROL, "LuV Gravity Adjustment Chamber", GTValues.LuV, 33, 9, 2048);

    public final String id;
    private final StationBayId registryId;
    final String name;
    public final int tier;
    final int x;
    final int z;
    final int serviceEUt;
    private final List<BlockPos> legacyLinks;
    private final List<BlockPos> cylindricalLinks;

    StationModule(StationBayId registryId, String name, int tier, int x, int z, int serviceEUt) {
        this.registryId = registryId;
        this.id = registryId.id;
        this.name = name;
        this.tier = tier;
        this.x = x;
        this.z = z;
        this.serviceEUt = serviceEUt;
        var path = new ArrayList<BlockPos>();
        path.add(new BlockPos(2, 0, -6));
        for (int i = 2; i <= (z < 0 ? x : 26); i++) path.add(new BlockPos(i, 0, -7));
        if (z > 0) {
            for (int i = -6; i <= 7; i++) path.add(new BlockPos(26, 0, i));
            for (int i = 25; i >= x; i--) path.add(new BlockPos(i, 0, 7));
        } else path.add(new BlockPos(x, 0, -8));
        path.add(new BlockPos(x, 0, z < 0 ? -9 : 8));
        legacyLinks = List.copyOf(path);
        cylindricalLinks = buildCylindricalLinks();
    }

    public String controllerId(boolean separateKitItem) {
        return registryId.controllerId(separateKitItem);
    }

    public BlockPos position(BlockPos anchor) { return anchor.offset(x, 1, z); }
    public Direction facing() { return z < 0 ? Direction.SOUTH : Direction.NORTH; }
    BlockPos position(BlockPos anchor, StationLayout layout) {
        if (!layout.stacked()) return position(anchor);
        var port = StationTopology.moduleEntrance(layout, this);
        return anchor.offset(port.lower()).relative(port.outward().getCounterClockWise());
    }

    Direction facing(StationLayout layout) {
        return layout.stacked() ? StationTopology.moduleEntrance(layout, this).outward() : facing();
    }

    public boolean isProcessor() { return this == ASSEMBLY || this == MATERIALS || this == PRECISION || this == SMELTERY; }
    boolean workshop() { return this == HV_WORKSHOP || this == EV_WORKSHOP; }
    boolean supported(StationLayout layout) { return this != SMELTERY && this != GRAVITY_CONTROL || layout == StationLayout.PHASED; }

    int requiredDeck() {
        return switch (this) {
            case VACUUM, MATERIALS, GRAVITY_CONTROL -> 1;
            case CLEANROOM, PRECISION -> 2;
            default -> 0;
        };
    }

    boolean rearHatch(StationLayout layout) {
        return layout == StationLayout.PHASED && (this == ASSEMBLY || this == SMELTERY || this == GRAVITY_CONTROL);
    }

    boolean large(StationLayout layout) { return layout == StationLayout.PHASED && (this == SMELTERY || this == GRAVITY_CONTROL); }
    int min(StationLayout layout) { return large(layout) ? -3 : layout.cylindrical() ? StationCylinder.MIN : 0; }
    int max(StationLayout layout) { return large(layout) ? 7 : layout.cylindrical() ? StationCylinder.MAX : 4; }

    int length(StationLayout layout) {
        if (!layout.cylindrical()) return 5;
        if (layout.elongated()) {
            return switch (this) {
                case SMELTERY -> 18;
                case GRAVITY_CONTROL -> 15;
                case GRAVITY, CLEANROOM -> 11;
                case VACUUM -> 12;
                case MATERIALS -> 13;
                case PRECISION -> 16;
                default -> 14;
            };
        }
        return switch (this) {
            case GRAVITY, CLEANROOM -> 6;
            case PRECISION -> 8;
            default -> 7;
        };
    }

    int startDepth(StationLayout layout) {
        if (layout.stacked()) return 1 - layout.moduleOffset;
        return layout.cylindrical() ? -1 : 0;
    }

    List<BlockPos> links(boolean cylindrical) {
        return cylindrical ? cylindricalLinks : legacyLinks;
    }

    private List<BlockPos> buildCylindricalLinks() {
        var path = new LinkedHashSet<BlockPos>();
        int doorX = cell(BlockPos.ZERO, 3, 1, 0).getX();
        for (int center = Math.min(2, doorX); center <= (z < 0 ? Math.max(2, doorX) : 26); center++) {
            for (int width = -1; width <= 1; width++) path.add(new BlockPos(center, 0, -7 + width));
        }
        if (z > 0) {
            for (int along = -7; along <= 7; along++) {
                for (int width = -1; width <= 1; width++) path.add(new BlockPos(26 + width, 0, along));
            }
            for (int center = doorX; center <= 26; center++) {
                for (int width = -1; width <= 1; width++) path.add(new BlockPos(center, 0, 7 + width));
            }
        }
        for (int width = -1; width <= 1; width++) path.add(new BlockPos(doorX + width, 0, z + facing().getStepZ()));
        return List.copyOf(path);
    }

    BlockPos cell(BlockPos anchor, int column, int y, int depth) {
        return cell(anchor, column, y, depth, StationLayout.LEGACY);
    }

    BlockPos cell(BlockPos anchor, int column, int y, int depth, StationLayout layout) {
        var facing = facing(layout);
        return position(anchor, layout).relative(facing.getClockWise(), column - 2)
                .relative(facing.getOpposite(), depth).offset(0, y - 1, 0);
    }

    char symbol(int column, int y, int depth, StationLayout layout) {
        if (!layout.cylindrical()) return legacySymbol(column, y, depth);
        if (depth < 0) {
            if (layout.stacked()) {
                if (column < 2 || column > 4 || y < 0 || y > 3) return ' ';
                if (y == 0) return 'F';
                return column != 3 || y == 3 ? 'R' : 'A';
            }
            // The entry frame leaves three clear columns between the piers.
            if (column < 1 || column > 5 || y < 0 || y > 3) return ' ';
            if (y == 0) return 'F';
            return column == 1 || column == 5 || y == 3 ? 'R' : 'A';
        }
        if (depth == 0) {
            char port = legacySymbol(column, y, depth);
            if (layout.stacked() && port == 'D') return 'P';
            if (port == 'S' || port == 'D' || port == 'E' || port == 'I' || port == 'O' || port == 'L') return port;
        }
        if (rearHatch(layout) && depth == length(layout) - 1 && column == 3 && (y == 1 || y == 2)) return 'P';
        if (large(layout)) {
            if (this == GRAVITY_CONTROL && column == 0 && y == 1 && depth == 6) return 'G';
            if (depth > 1 && depth < length(layout) - 2 && Math.abs(column - 2) == 3 && y == 1 && depth % 3 == 0) {
                return 'R';
            }
            return StationCylinder.serviceCell(column, y, depth, length(layout));
        }
        return StationCylinder.cell(column, y, depth, length(layout), layout);
    }

    boolean containsInterior(BlockPos anchor, BlockPos point) {
        var delta = point.subtract(position(anchor));
        int depth = -(delta.getX() * facing().getStepX() + delta.getZ() * facing().getStepZ());
        var across = facing().getClockWise();
        int column = 2 + delta.getX() * across.getStepX() + delta.getZ() * across.getStepZ();
        var layout = StationLayout.CYLINDRICAL;
        return depth > 0 && depth < length(layout) - 1 && symbol(column, delta.getY() + 1, depth, layout) == 'A';
    }

    void addInterior(Set<BlockPos> volume, StationLayout layout) {
        for (int depth = startDepth(layout); depth < length(layout) - 1; depth++) {
            for (int y = min(layout); y <= max(layout); y++) {
                for (int x = min(layout); x <= max(layout); x++) {
                    if (symbol(x, y, depth, layout) == 'A') volume.add(cell(BlockPos.ZERO, x, y, depth, layout));
                }
            }
        }
    }

    BlockPos toLocal(BlockPos anchor, BlockPos point, StationLayout layout) {
        var delta = point.subtract(position(anchor, layout));
        var across = facing(layout).getClockWise();
        var along = facing(layout).getOpposite();
        return new BlockPos(2 + delta.getX() * across.getStepX() + delta.getZ() * across.getStepZ(), delta.getY() + 1,
                delta.getX() * along.getStepX() + delta.getZ() * along.getStepZ());
    }

    private char legacySymbol(int column, int y, int depth) {
        if (depth == 0) {
            if (column == 2 && y == 1) return 'S';
            if (column == 3 && (y == 1 || y == 2)) return 'D';
            if (column == 0 && y == 1 && !workshop()) return 'E';
            if (isProcessor() && y == 1 && column == 1) return 'I';
            if (isProcessor() && y == 1 && column == 4) return 'O';
            if (this == MATERIALS && y == 2 && column == 1) return 'L';
        }
        if (y == 0) return 'F';
        if (y == 4 || depth == 0 || depth == 4 || column == 0 || column == 4) {
            return y == 2 && (column == 0 || column == 4) && depth > 0 && depth < 4 ? 'W' : 'C';
        }
        return ' ';
    }
}
