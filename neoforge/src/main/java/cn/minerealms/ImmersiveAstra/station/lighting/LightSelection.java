package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

public record LightSelection(ResourceLocation dimension, BlockPos minimum, BlockPos maximum) {
    private static final String KEY = "AstraLighting";

    static void select(ItemStack tool, ResourceLocation dimension, BlockPos pos, boolean first) {
        var tag = tool.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var points = tag.getCompound(KEY);
        if (!dimension.toString().equals(points.getString("Dimension"))) {
            points = new CompoundTag();
            points.putString("Dimension", dimension.toString());
        }
        points.putLong(first ? "First" : "Second", pos.asLong());
        tag.put(KEY, points);
        tool.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static LightSelection read(ItemStack tool) {
        if (!tool.has(DataComponents.CUSTOM_DATA)) return null;
        var points = tool.get(DataComponents.CUSTOM_DATA).copyTag().getCompound(KEY);
        var dimension = ResourceLocation.tryParse(points.getString("Dimension"));
        if (dimension == null || !points.contains("First") || !points.contains("Second")) return null;
        var a = BlockPos.of(points.getLong("First"));
        var b = BlockPos.of(points.getLong("Second"));
        return new LightSelection(dimension,
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ())));
    }

    public boolean bounded() {
        long x = (long) maximum.getX() - minimum.getX() + 1;
        long y = (long) maximum.getY() - minimum.getY() + 1;
        long z = (long) maximum.getZ() - minimum.getZ() + 1;
        return x > 0 && y > 0 && z > 0 && x <= 32 && y <= 32 && z <= 32 && x * y * z <= 8192;
    }

    boolean mayAdjust(ServerPlayer player) {
        return bounded() && player.getAbilities().mayBuild && !player.isSpectator()
                && player.level().dimension().location().equals(dimension)
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(minimum)) <= 48 * 48
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(maximum)) <= 48 * 48;
    }

    Map<BlockPos, FixtureEntity> fixtures(ServerPlayer player) {
        Map<BlockPos, FixtureEntity> result = new HashMap<>();
        if (!mayAdjust(player)) return result;
        var level = player.serverLevel();
        for (var pos : BlockPos.betweenClosed(minimum, maximum)) {
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)
                    || !(level.getBlockEntity(pos) instanceof FixtureEntity segment)) continue;
            FixtureEntity root = segment.controller();
            if (root == null || result.containsKey(root.getBlockPos())) continue;
            var location = root.getBlockPos();
            if (!StationLightPower.canAdjust(player, root)) continue;
            boolean permitted = true;
            for (int part = 0; part < root.size(); part++) {
                BlockPos fixture = location.relative(FixtureBlock.axis(root.getBlockState()), part);
                if (!level.hasChunkAt(fixture) || !level.mayInteract(player, fixture)) {
                    permitted = false;
                    break;
                }
            }
            if (permitted) result.put(location, root);
        }
        return result;
    }
}
