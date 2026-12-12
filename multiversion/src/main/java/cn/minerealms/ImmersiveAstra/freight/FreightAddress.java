package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public record FreightAddress(ResourceKey<Level> dimension, BlockPos pos) {
    public FreightAddress {
        pos = pos.immutable();
    }

    public FreightAddress(ServerLevel level, BlockPos pos) {
        this(level.dimension(), pos);
    }

    public ServerLevel level(MinecraftServer server) {
        return server.getLevel(dimension);
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("Dimension", dimension.location().toString());
        tag.putLong("Pos", pos.asLong());
        return tag;
    }

    public static FreightAddress read(CompoundTag tag) {
        var id = ResourceLocation.tryParse(tag.getString("Dimension"));
        return id == null ? null : new FreightAddress(ResourceKey.create(Registries.DIMENSION, id),
                BlockPos.of(tag.getLong("Pos")));
    }
}
