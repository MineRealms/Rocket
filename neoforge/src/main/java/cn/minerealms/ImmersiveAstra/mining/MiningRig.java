package cn.minerealms.ImmersiveAstra.mining;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import java.util.Locale;

public enum MiningRig {
    EV(GTValues.EV, 5, 5, 240, 500, 1, "stable_titanium"),
    IV(GTValues.IV, 15, 7, 200, 750, 2, "robust_tungstensteel"),
    LUV(GTValues.LuV, 25, 9, 160, 1000, 4, "sturdy_hsse"),
    ZPM(GTValues.ZPM, 35, 13, 120, 1500, 8, "palladium_substation"),
    UV(GTValues.UV, 35, 15, 100, 2000, 10, "palladium_substation");

    public final int tier, width, height, duration, mud, yieldMultiplier;
    public final String id;
    public final String casingTexture;

    MiningRig(int tier, int width, int height, int duration, int mud, int yieldMultiplier, String casingTexture) {
        this.tier = tier;
        this.width = width;
        this.height = height;
        this.duration = duration;
        this.mud = mud;
        this.yieldMultiplier = yieldMultiplier;
        id = "space_miner_" + name().toLowerCase(Locale.ROOT);
        this.casingTexture = casingTexture;
    }

    public BlockPos cell(BlockPos controller, Direction facing, int x, int y, int depth) {
        return controller.relative(facing.getClockWise(), x - width / 2)
                .relative(facing.getOpposite(), depth).above(y - 1);
    }

    public char symbol(int x, int y, int z) {
        int center = width / 2;
        int dx = Math.abs(x - center), dz = Math.abs(z - center);
        if (z == 0 && y == 1 && dx <= 2) return "EISOF".charAt(x - center + 2);
        if (y <= 1 && (x == 0 || z == 0 || x == width - 1 || z == width - 1)) return 'C';
        if (y == 0 && (dx <= 1 || dz <= 1)) return 'C';
        if (dx == 0 && dz == 0) return y >= 2 && y < height - 1 ? 'D' : 'C';
        if (dx == center - 1 && dz == center - 1 && y >= 1 && y < height) return 'C';
        if (y == height - 1 && ((dx == center - 1 && dz < center) || (dz == center - 1 && dx < center))) return 'C';
        return ' ';
    }

    public Block block(char symbol) {
        return switch (symbol) {
            case 'E' -> GTMachines.ENERGY_INPUT_HATCH[tier].getBlock();
            case 'I' -> GTMachines.FLUID_IMPORT_HATCH[tier].getBlock();
            case 'O' -> GTMachines.ITEM_EXPORT_BUS[tier].getBlock();
            case 'F' -> GTMachines.FLUID_EXPORT_HATCH[tier].getBlock();
            case 'D' -> (this == EV ? GTBlocks.CASING_TITANIUM_PIPE : GTBlocks.CASING_TUNGSTENSTEEL_PIPE).get();
            case 'C' -> switch (this) {
                case EV -> GTBlocks.CASING_TITANIUM_STABLE.get();
                case IV -> GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get();
                case LUV -> GTBlocks.CASING_HSSE_STURDY.get();
                case ZPM, UV -> GTBlocks.CASING_PALLADIUM_SUBSTATION.get();
            };
            default -> throw new IllegalArgumentException("No mining rig block for " + symbol);
        };
    }
}
