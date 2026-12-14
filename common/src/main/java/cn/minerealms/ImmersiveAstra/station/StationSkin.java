package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Interchangeable pressure skins. Ribs, machinery, glazing and hatches have separate seats. */
public final class StationSkin {
    private StationSkin() {}

    static Block[] panels() {
        return new Block[]{CabinPlatform.block('C'), CabinPlatform.block('T'), CabinPlatform.block('Z')};
    }

    static Block[] decks() {
        return new Block[]{CabinPlatform.block('C'), CabinPlatform.block('T'), CabinPlatform.block('Z'), CabinPlatform.block('D')};
    }

    static Block[] ribs() {
        return new Block[]{CabinPlatform.block('B'), CabinPlatform.block('R')};
    }

    public static boolean panel(BlockState state) {
        return state.is(CabinPlatform.block('C')) || state.is(CabinPlatform.block('T')) || state.is(CabinPlatform.block('Z'));
    }

    public static boolean rib(BlockState state) {
        return state.is(CabinPlatform.block('B')) || state.is(CabinPlatform.block('R'));
    }

    public static boolean deck(BlockState state) {
        return panel(state) || state.is(CabinPlatform.block('D'));
    }

    static boolean matches(BlockState state, Block expected) {
        if (state.is(expected)) return true;
        if (expected == CabinPlatform.block('C') || expected == CabinPlatform.block('D')) return deck(state);
        return expected == CabinPlatform.block('B') && rib(state);
    }
}
