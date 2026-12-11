package cn.minerealms.ImmersiveAstra.environment.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

record TerrainSelection(ResourceKey<Level> dimension, BlockPos first, BlockPos second) {
    static final int MAX_WIDTH = 48;
    private static final String KEY = "AstraTerrain";

    static CompoundTag settings(ItemStack tool) {
        return tool.getOrCreateTagElement(KEY);
    }

    static boolean select(ItemStack tool, ResourceKey<Level> dimension, BlockPos pos, boolean first) {
        var tag = settings(tool);
        if (first) {
            tag.putString("Dimension", dimension.location().toString());
            tag.putLong("First", pos.asLong());
            tag.remove("Second");
        } else {
            if (!dimension.location().toString().equals(tag.getString("Dimension")) || !tag.contains("First")) return false;
            tag.putLong("Second", pos.asLong());
        }
        return true;
    }

    static TerrainSelection read(ItemStack tool) {
        var tag = tool.getTagElement(KEY);
        return tag == null ? null : read(tag);
    }

    static TerrainSelection read(CompoundTag tag) {
        var dimension = ResourceLocation.tryParse(tag.getString("Dimension"));
        if (dimension == null || !tag.contains("First") || !tag.contains("Second")) return null;
        var selected = new TerrainSelection(ResourceKey.create(Registries.DIMENSION, dimension),
                BlockPos.of(tag.getLong("First")), BlockPos.of(tag.getLong("Second")));
        return selected.validSize() ? selected : null;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Dimension", dimension.location().toString());
        tag.putLong("First", first.asLong());
        tag.putLong("Second", second.asLong());
        return tag;
    }

    int minX() { return Math.min(first.getX(), second.getX()); }
    int maxX() { return Math.max(first.getX(), second.getX()); }
    int minZ() { return Math.min(first.getZ(), second.getZ()); }
    int maxZ() { return Math.max(first.getZ(), second.getZ()); }

    private boolean validSize() {
        return (long) maxX() - minX() < MAX_WIDTH && (long) maxZ() - minZ() < MAX_WIDTH;
    }

    boolean overlaps(TerrainSelection other) {
        return dimension.equals(other.dimension) && minX() <= other.maxX() && maxX() >= other.minX()
                && minZ() <= other.maxZ() && maxZ() >= other.minZ();
    }
}
