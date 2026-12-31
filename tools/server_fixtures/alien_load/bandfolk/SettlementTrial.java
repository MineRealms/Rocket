package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

/** Physical settlement, live supply substitution, hazard stand-down and commissioning. */
public final class SettlementTrial {
    private static final UUID OWNER=new UUID(44118,1);
    private static final BlockPos C=new BlockPos(-1288,224,1288), DEPOT=C.north(5), FAR=C.south(2), NEAR=C.north(2);
    // The builder can place four bricks before the miner returns. Keep the
    // eruption inside the same hazard radius, away from both ore and stores.
    private static final BlockPos VENT=DEPOT.east(2).north(2);
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(OWNER);
    private final CompoundTag town,line;
    private final FakePlayer captain;
    private final HandEntity worker;
    private final Container stock,buffer;
    private int ticks,risk,snapshot;
    private boolean diverted,cleared,stopped;

    public SettlementTrial(ServerLevel level) {
        this.level=level;
        BandData.get(level).add(band);
        force(true);
        for (var p:BlockPos.betweenClosed(C.offset(-7,-1,-7),C.offset(7,2,7))) {
            if (p.getY()<C.getY() || Math.abs(p.getX()-C.getX())==7 || Math.abs(p.getZ()-C.getZ())==7)
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        for (int x=-2;x<=2;x++) level.setBlockAndUpdate(FAR.south().offset(x,-1,0),Blocks.IRON_ORE.defaultBlockState());
        level.setBlockAndUpdate(DEPOT,Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(DEPOT.west(2),Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(DEPOT.east(2),Blocks.COAL_ORE.defaultBlockState());
        stock=(Container)level.getBlockEntity(DEPOT);
        buffer=(Container)level.getBlockEntity(DEPOT.west(2));
        stock.setItem(0,new ItemStack(Items.STONE_BRICKS,51));
        stock.setItem(1,new ItemStack(Items.IRON_PICKAXE));
        stock.setItem(2,new ItemStack(GTMachines.COMPRESSOR[1].getBlock()));
        stock.setItem(3,new ItemStack(LinePlan.resolve("gtceu:tin_double_cable")));
        worker=CrewOrderTests.hand(level,band,DEPOT.east(),BandData.Profession.FARMHAND);
        captain=new FakePlayer(level,new GameProfile(OWNER,"FrontierQA"));
        captain.moveTo(C.east(5),0,0);
        level.addNewPlayer(captain);
        mark(DEPOT,Items.COAL,"仓库");
        mark(DEPOT.east(2),Items.COAL,"采集 2 3 9");
        mark(DEPOT.west(2),Items.COAL,"采收 1 3 5");
        mark(NEAR.below(),Items.STONE_BRICKS,"厂址");
        mark(FAR.below(),Items.STONE_BRICKS,"厂址");
        mark(DEPOT,Items.STONE_BRICKS,"开拓 聚落 1 7");
        mark(DEPOT,Items.IRON_BLOCK,"扩产 自动 LV 1 9");
        captain.moveTo(C.east(5),0,0);
        var rules=band.workOrder.getCompound("Office").getList("Rules",10);
        town=rules.getCompound(2);
        line=rules.getCompound(3);
        if (town.getInt("Target")!=51) throw new IllegalStateException("village bill");
    }

    private void mark(BlockPos p,Item item,String command) {
        captain.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        captain.moveTo(p.above(),0,90);
        String result=PlanetSupply.register(captain,band,("基地 "+command).split(" "),
                new BlockHitResult(p.getCenter(),Direction.UP,p,false));
        if (!result.startsWith("基地已登记") && !result.startsWith("工厂运行")) throw new IllegalStateException(result);
    }
    private void force(boolean value) { level.setChunkForced(C.getX()>>4,C.getZ()>>4,value); }
    public String status() {
        return ColonyCharter.report(band.workOrder.getCompound("Office"))+" "+town.getString("Note")+" "+line.getString("Note")
                +" coal="+stock.countItem(Items.COAL)+" worker="+worker.blockPosition()+" "+FactoryFleet.summary(band.workOrder.getCompound("Job"));
    }

    public boolean finished() {
        if (++ticks>3050) throw new IllegalStateException("settlement timeout "+status());
        if (!town.getBoolean("Done") && line.getInt("Placed")!=0) throw new IllegalStateException("industry before charter");
        if (!diverted && town.getString("Shortage").contains("转采收")) {
            if (stock.countItem(Items.COAL)!=1 || !level.isEmptyBlock(DEPOT.east(2))) throw new IllegalStateException("early depletion "+level.getBlockState(DEPOT.east(2))+" "+status());
            diverted=true;
            buffer.setItem(0,new ItemStack(Items.COAL,2));
            LogUtils.getLogger().info("SETTLEMENT18_REDIRECT_OK seam=0 mined=1 substitute=collector");
        }
        if (!stopped && risk==0 && town.getInt("Placed")>=4) {
            if (town.getLong("Center")!=FAR.asLong()) throw new IllegalStateException("ore not considered");
            var vent=VENT;
            for (var side:Direction.values()) if (side!=Direction.UP)
                level.setBlockAndUpdate(vent.relative(side),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(vent,Blocks.LAVA.defaultBlockState());
            risk=ticks;
        }
        if (risk>0 && !cleared) {
            if (ticks-risk==45) {
                if (!ColonyCare.hold(level,band)) throw new IllegalStateException("missed eruption");
                stopped=true;
                snapshot=town.getInt("Placed");
            }
            if (ticks-risk>=105) {
                if (snapshot!=town.getInt("Placed")) throw new IllegalStateException("building in hazard");
                level.setBlockAndUpdate(VENT,Blocks.STONE.defaultBlockState());
                cleared=true;
                LogUtils.getLogger().info("SETTLEMENT18_DISASTER_OK pausedAt={} noProgressTicks=60",snapshot);
            }
        }
        if (!line.getBoolean("Done") || !diverted || stock.countItem(Items.COAL)!=3) return false;
        int blocks=0;
        for (var p:BlockPos.betweenClosed(FAR.offset(-3,0,-2),FAR.offset(3,2,2))) if (level.getBlockState(p).is(Blocks.STONE_BRICKS)) blocks++;
        if (!cleared || blocks!=51 || !buffer.isEmpty() || stock.countItem(Items.STONE_BRICKS)!=0 ||
                !level.getBlockState(NEAR).is(GTMachines.COMPRESSOR[1].getBlock()) || town.getInt("Placed")!=51)
            throw new IllegalStateException("bad settlement ledger "+status());
        LogUtils.getLogger().info("SETTLEMENT18_TOWN_OK orePlot=true blocks={} coal=3 compressor=true cable=true ticks={}",blocks,ticks);
        return true;
    }
    public void close() { level.removePlayerImmediately(captain,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);force(false); }
    public static void reloaded(ServerLevel level) {
        var office=BandData.get(level).owned(OWNER).workOrder.getCompound("Office");
        var town=office.getList("Rules",10).getCompound(2);
        if (town.getInt("Placed")!=51 || !town.getBoolean("Done") || !office.getList("Rules",10).getCompound(3).getBoolean("Done")
                || level.hasChunkAt(C)) throw new IllegalStateException("lost charter or leaked ticket");
        LogUtils.getLogger().info("SETTLEMENT18_TOWN_RELOAD_OK blocks=51 line=true loaded=false");
    }
}
