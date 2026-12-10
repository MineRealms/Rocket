package cn.minerealms.ImmersiveAstra.station;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.List;

/** Dockside slots are fixed relative to the S-0 anchor, independent of world coordinates. */
public enum StationModule {
    HV_WORKSHOP("hv_workshop", "HV Station Workshop", GTValues.HV, 2, -10, 0),
    EV_WORKSHOP("ev_workshop", "EV Station Workshop", GTValues.EV, 2, -10, 0),
    ASSEMBLY("iv_orbital_assembly", "IV Orbital Assembly Bay", GTValues.IV, 9, -10, 0),
    GRAVITY("iv_gravity_chamber", "IV Gravity Chamber", GTValues.IV, 16, -10, 512),
    VACUUM("luv_vacuum_chamber", "LuV Vacuum Chamber", GTValues.LuV, 23, -10, 2048),
    MATERIALS("luv_orbital_materials", "LuV Orbital Materials Bay", GTValues.LuV, 9, 9, 0),
    CLEANROOM("zpm_cleanroom", "ZPM Station Cleanroom", GTValues.ZPM, 16, 9, 8192),
    PRECISION("zpm_precision_assembly", "ZPM Orbital Precision Bay", GTValues.ZPM, 23, 9, 0);

    public final String id;
    final String name;
    public final int tier;
    final int x;
    final int z;
    final int serviceEUt;
    final List<BlockPos> links;

    StationModule(String id, String name, int tier, int x, int z, int serviceEUt) {
        this.id = "station_" + id;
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
        links = List.copyOf(path);
    }

    public BlockPos position(BlockPos anchor) { return anchor.offset(x, 1, z); }
    public Direction facing() { return z < 0 ? Direction.SOUTH : Direction.NORTH; }
    public boolean isProcessor() { return this == ASSEMBLY || this == MATERIALS || this == PRECISION; }
    boolean workshop() { return this == HV_WORKSHOP || this == EV_WORKSHOP; }

    BlockPos cell(BlockPos anchor, int column, int y, int depth) {
        return position(anchor).relative(facing().getClockWise(), column - 2)
                .relative(facing().getOpposite(), depth).offset(0, y - 1, 0);
    }

    public char symbol(int column, int y, int depth) {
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
