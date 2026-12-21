package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.station.StationService;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;

/** Two real endpoints and an unavailable launcher. An unsigned load must stay local. */
public final class FactorySupplyTrial {
    private final ServerLevel world,moon;
    private final UUID owner;
    private final FreightPort origin,target;
    private final boolean forced;
    private final ChunkPos chunk;
    private final FreightData data;
    private final FreightData.Route route;

    public FactorySupplyTrial(ServerLevel level,Object office) throws ReflectiveOperationException {
        world=level;
        owner=(UUID)office.getClass().getMethod("owner").invoke(office);
        data=FreightData.get(world.getServer());
        moon=world.getServer().getLevel(StationService.moon(world.getServer()));
        var pos=new BlockPos(555,221,406);
        chunk=new ChunkPos(pos);
        forced=moon.setChunkForced(chunk.x,chunk.z,true);
        origin=bus(level,pos,true);
        target=bus(moon,pos,false);
        origin.filter=FreightFilter.parse("minecraft:gold_ingot");
        origin.keep=1;
        target.stock.setStackInSlot(0,new ItemStack(Items.GOLD_INGOT));
        if (!data.link(origin,target,owner,new FreightAddress(level.dimension(),pos.north()),FreightData.Transport.ROCKET))
            throw new IllegalStateException("cannot link test buses");
        route=data.route(target.id);
        route.low=2;
        route.target=4;
        route.enabled=true;
        var sample=new ItemStack(Items.GOLD_INGOT);
        var quote=FreightData.factoryRoute(level,pos,owner,sample,new CompoundTag());
        if (quote.getInt("Need")!=4 || FreightData.factoryRoute(level,pos,UUID.randomUUID(),sample,new CompoundTag()).hasUUID("Route"))
            throw new IllegalStateException("bad route quote "+quote);
        office.getClass().getMethod("ship",BlockPos.class).invoke(office,pos);
    }

    private FreightPort bus(ServerLevel level,BlockPos pos,boolean send) {
        level.setBlockAndUpdate(pos,(send?FreightBlocks.SEND:FreightBlocks.RECEIVE).get().defaultBlockState());
        var tile=(FreightPortBlockEntity)level.getBlockEntity(pos);
        tile.claim(owner);
        return tile.port();
    }

    public void verify() {
        var q=FreightData.factoryRoute(world,origin.address.pos(),owner,new ItemStack(Items.GOLD_INGOT),new CompoundTag());
        if (origin.count(route.filter)!=4 || target.count(route.filter)!=1 || route.delivered!=0 || !q.getBoolean("Valid")
                || q.getInt("Need")!=0 || q.getBoolean("Ready")) throw new IllegalStateException("staging failed "+q);
        com.mojang.logging.LogUtils.getLogger().info("FACTORY13_FREIGHT_OK staged=4 keep=1 remote=1 signed=0 duplicate=0 wrongOwnerBlocked=1");
        route.enabled=false;
        if (forced) moon.setChunkForced(chunk.x,chunk.z,false);
    }
}
