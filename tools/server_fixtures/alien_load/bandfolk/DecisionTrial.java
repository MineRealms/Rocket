package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

/** Disposable server only. Leave both actors in the saved world for the next JVM. */
public final class DecisionTrial {
    private static final UUID TEAM=new UUID(54323,201);
    private static final UUID DONOR=new UUID(54323,202);
    private static final BlockPos PAD=new BlockPos(88,176,72);
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(TEAM);
    private final HandEntity lead;
    private final PathfinderMob donor;
    private final Container sink,bench;
    private final FakePlayer owner;
    private boolean approved;
    private final long started;

    public DecisionTrial(ServerLevel level) {
        this.level=level;
        started=level.getGameTime();
        BandData.get(level).add(band);
        for (var p:BlockPos.betweenClosed(PAD.offset(-7,-1,-7),PAD.offset(6,-1,6)))
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        bench=CrewOrderTests.box(level,band,Workshop.BOX,PAD,ItemStack.EMPTY);
        sink=CrewOrderTests.box(level,band,"交付箱",PAD.south(3),new ItemStack(Items.IRON_INGOT,3));
        CrewOrderTests.box(level,band,"仓库",PAD.west(4),ItemStack.EMPTY);
        lead=CrewOrderTests.hand(level,band,PAD.south(),BandData.Profession.FARMHAND);
        band.workOrder.putUUID("First",lead.getUUID());
        donor=(PathfinderMob)ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse("immersiveastra:lunar_villager")).create(level);
        donor.setUUID(DONOR);
        donor.moveTo(PAD.east(5),0,0);
        donor.restrictTo(PAD,7);
        donor.setPersistenceRequired();
        level.addFreshEntity(donor);
        owner=new FakePlayer(level,new GameProfile(TEAM,"Workshop20"));
        owner.moveTo(donor.position());
        owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT,9));
        String response=Response.enlist(owner,band,donor,true,8);
        if (owner.getMainHandItem().getCount()!=1) throw new IllegalStateException(response);
        CrewOrders.command(owner,"协作 8");
        if (!band.workOrder.getCompound("Job").getBoolean("Cooperate")) throw new IllegalStateException(status());
    }

    public String status() { return CrewOrders.summary(band.workOrder)+Response.report(band.workOrder); }

    private static int pledged(PathfinderMob m) {
        return ItemStack.of(m.getPersistentData().getCompound(Response.KEY).getCompound("Stock")).getCount();
    }

    public boolean finished() {
        var job=band.workOrder.getCompound("Job");
        int arrived=sink.countItem(Items.IRON_INGOT);
        if (!lead.isAlive() || !donor.isAlive() || arrived+bench.countItem(Items.IRON_INGOT)
                +lead.jobs.freight.countItem(Items.IRON_INGOT)+pledged(donor)!=11 || arrived>8)
            throw new IllegalStateException(status());
        if (!approved && job.getCompound("A").getString("Message").contains("协作借料")) {
            if (pledged(donor)!=8) throw new IllegalStateException("Unauthorized transfer");
            CrewOrders.command(owner,"协作借料 本单");
            approved=true;
        }
        if (job.getBoolean("Active")) return false;
        if (!approved || arrived!=8 || job.getInt("Assisted")!=5 || pledged(donor)!=3)
            throw new IllegalStateException(status());
        LogUtils.getLogger().info("DECISION20_AID_OK ticks={} visitor=lunar_villager authorized=5 delivered=8 reserve=3",
                level.getGameTime()-started);
        return true;
    }
    public void close() {}

    public static void reloaded(ServerLevel level) {
        var job=BandData.get(level).owned(TEAM).workOrder.getCompound("Job");
        if (job.getBoolean("Active") || job.getInt("Assisted")!=5
                || !(level.getEntity(DONOR) instanceof PathfinderMob visitor) || pledged(visitor)!=3
                || !(level.getEntity(job.getCompound("A").getUUID("Worker")) instanceof HandEntity worker)
                || !worker.jobs.freight.isEmpty()
                || ((Container)level.getBlockEntity(PAD.south(3))).countItem(Items.IRON_INGOT)!=8)
            throw new IllegalStateException("Lost or duplicated relief shipment");
        LogUtils.getLogger().info("DECISION20_RELOAD_OK delivered=8 reserve=3 emptyBag=true");
    }
}
