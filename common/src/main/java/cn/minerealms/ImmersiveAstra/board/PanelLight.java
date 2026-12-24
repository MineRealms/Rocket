package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.board.shared.BoardClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;

/** Lightmap coordinates in the same orientation as the front of the canvas. */
record PanelLight(int bottomLeft, int bottomRight, int topRight, int topLeft) {
    private static final PanelLight DIGITAL = uniform(LightTexture.FULL_BRIGHT);

    private static PanelLight uniform(int light) {
        return new PanelLight(light, light, light, light);
    }

    static PanelLight sample(Panel.Tile tile, BoardClient.Slice slice, Direction face, int center) {
        if (((Panel) tile.getBlockState().getBlock()).digital) return DIGITAL;
        var level = tile.getLevel();
        if (level == null || (slice.columns() == 1 && slice.rows() == 1)) return uniform(center);

        // Clamp the sampling footprint to this canvas so the frame cannot darken its border.
        var pos = tile.getBlockPos();
        int column = slice.index() % slice.columns(), row = slice.index() / slice.columns();
        var left = pos.relative(face.getClockWise());
        var right = pos.relative(face.getCounterClockWise());
        boolean hasLeft = column > 0 && level.hasChunkAt(left);
        boolean hasRight = column + 1 < slice.columns() && level.hasChunkAt(right);
        boolean hasTop = row > 0, hasBottom = row + 1 < slice.rows();

        int l = hasLeft ? LevelRenderer.getLightColor(level, left) : center;
        int r = hasRight ? LevelRenderer.getLightColor(level, right) : center;
        int t = hasTop ? LevelRenderer.getLightColor(level, pos.above()) : center;
        int b = hasBottom ? LevelRenderer.getLightColor(level, pos.below()) : center;
        int tl = !hasTop ? l : !hasLeft ? t : LevelRenderer.getLightColor(level, left.above());
        int tr = !hasTop ? r : !hasRight ? t : LevelRenderer.getLightColor(level, right.above());
        int bl = !hasBottom ? l : !hasLeft ? b : LevelRenderer.getLightColor(level, left.below());
        int br = !hasBottom ? r : !hasRight ? b : LevelRenderer.getLightColor(level, right.below());

        // Both sides of a seam average the same four samples, including at a clamped edge.
        return new PanelLight(mean(center, l, b, bl), mean(center, r, b, br),
                mean(center, r, t, tr), mean(center, l, t, tl));
    }

    private static int mean(int a, int b, int c, int d) {
        // Each 16-bit lane holds 0..240. Retain fractional light levels for shader packs.
        return ((a + b + c + d) >>> 2) & 0x00FF00FF;
    }
}
