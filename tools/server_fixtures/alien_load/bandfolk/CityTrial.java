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
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

/** Independent city on a walled terrace. Verify physical blocks, route debits and real GT equipment. */
public final class CityTrial {
    static final UUID OWNER=new UUID(44119,1);
    static final BlockPos HUB=new BlockPos(56,207,56), PLANT=HUB.east(6), BLOCKED=HUB.north(6);
    final ServerLevel level;
    final BandData.Band band=new BandData.Band(OWNER);
    final FakePlayer player;
    final Container stock;
    final CompoundTag office,city,line;
    CompoundTag trade;
    int progressAt,progress=-1;
    int ticks,last=-1;
    boolean grew,started;

    public CityTrial(ServerLevel level) {
        this.level=level;
        BandData.get(level).add(band);
        for (int x=2;x<=4;x++) for (int z=2;z<=4;z++) level.setChunkForced(x,z,true);
        for (var p:BlockPos.betweenClosed(HUB.offset(-12,-1,-12),HUB.offset(12,1,12))) {
            int radius=Math.max(Math.abs(p.getX()-HUB.getX()),Math.abs(p.getZ()-HUB.getZ()));
            if (radius==12 || p.getY()<HUB.getY()) level.setBlock(p,Blocks.STONE.defaultBlockState(),2);
        }
        for (var p:BlockPos.betweenClosed(PLANT.offset(-2,-1,-2),PLANT.offset(2,-1,2)))
            level.setBlock(p,Blocks.IRON_ORE.defaultBlockState(),2);
        level.setBlockAndUpdate(BLOCKED,Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(HUB,Blocks.BARREL.defaultBlockState());
        stock=(Container)level.getBlockEntity(HUB);
        stock.setItem(0,new ItemStack(GTMachines.COMPRESSOR[1].getBlock(),2));
        stock.setItem(1,new ItemStack(LinePlan.resolve("gtceu:tin_double_cable"),2));
        stock.setItem(2,new ItemStack(Items.STONE_BRICKS,9));
        player=new FakePlayer(level,new GameProfile(OWNER,"CityQA"));
        level.addNewPlayer(player);
        CrewOrderTests.hand(level,band,HUB.east(),BandData.Profession.FARMHAND);
        register(HUB,"仓库",Items.STONE_BRICKS);
        register(HUB.south(3).below(),"厂址",Items.STONE_BRICKS);
        register(HUB,"开拓 平台 1 8",Items.STONE_BRICKS);
        register(HUB,"城市 12 6",Items.STONE_BRICKS);
        register(HUB,"市产 自动 LV 1 2 9",Items.IRON_BLOCK);
        player.moveTo(HUB.north(10),0,0);
        office=band.workOrder.getCompound("Office");
        city=office.getList("Rules",10).getCompound(1);
        line=office.getList("Rules",10).getCompound(2);
    }

    void register(BlockPos p,String command,Item item) {
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item));
        player.moveTo(p.above(),0,90);
        var result=PlanetSupply.register(player,band,("基地 "+command).split(" "),
                new BlockHitResult(p.getCenter(),Direction.UP,p,false));
        if (!result.startsWith("工厂运行") && !result.startsWith("基地已登记")) throw new IllegalStateException(result);
    }

    public String status() {
        return "worker="+level.getEntity(band.hands.keySet().iterator().next()).position()+" "+ColonyCharter.report(office)+" line="+line.getString("Note")+" stock="+stock.countItem(Items.STONE_BRICKS)
                +" "+FactoryFleet.summary(band.workOrder.getCompound("Job"));
    }

    private void arrivals() throws ReflectiveOperationException {
        var dock=HUB.north(10).east(3);
        Class.forName("cn.minerealms.ImmersiveAstra.freight.PlanetTrial")
                .getMethod("cityDock",ServerLevel.class,BlockPos.class,UUID.class).invoke(null,level,dock,OWNER);
        register(dock,"市贸 2 15 8",Items.EMERALD);
        trade=office.getList("Rules",10).getCompound(3);
        if (!trade.hasUUID("Port") || PlanetSupply.missing(band,trade,new ItemStack(Items.EMERALD),0)!=0)
            throw new IllegalStateException("premature market demand");
        var camp=HUB.north(16);
        for (var p:BlockPos.betweenClosed(camp.offset(-6,-1,-2),camp.offset(6,1,2)))
            if (p.getY()<camp.getY() || Math.abs(p.getZ()-camp.getZ())==2 || Math.abs(p.getX()-camp.getX())==6)
                level.setBlock(p,Blocks.STONE.defaultBlockState(),2);
        player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        for (int i=0;i<8;i++) {
            var resident=(net.minecraft.world.entity.PathfinderMob)net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES
                    .getValue(net.minecraft.resources.ResourceLocation.parse("immersiveastra:lunar_villager")).create(level);
            var p=camp.east(i-4);
            resident.moveTo(p,0,0);
            resident.restrictTo(camp,4);
            level.addFreshEntity(resident);
            player.moveTo(p,0,0);
            String status=Response.enlist(player,band,resident,true);
            if (!resident.getPersistentData().contains(Response.KEY)) throw new IllegalStateException(status);
        }
        player.moveTo(HUB.north(10),0,0);
    }

    public boolean finished() throws ReflectiveOperationException {
        ticks++;
        int actual=city.getInt("Placed")+100*city.getList("Districts",10).size();
        if (progress!=actual) { progress=actual;progressAt=ticks; }
        if (ticks>9600 || ticks-progressAt>1400) throw new IllegalStateException(status());
        if (!level.getBlockState(BLOCKED).is(Blocks.OBSIDIAN)) throw new IllegalStateException("demolished obstacle");
        if (!started && city.getString("Note").startsWith("等待建材")) {
            if (city.getInt("Placed")!=0 || !office.getList("Rules",10).getCompound(0).getBoolean("Done"))
                throw new IllegalStateException("free build");
            for (int i=3;i<10;i++) stock.setItem(i,new ItemStack(Items.STONE_BRICKS,64));
            started=true;
            LogUtils.getLogger().info("CITY19_SHORT_OK charter=9 zeroFreeBlocks=true added=448");
        }
        int n=city.getList("Districts",10).size();
        if (last!=n || ticks%400==0) {
            LogUtils.getLogger().info("CITY19_PROGRESS tick={} {}",ticks,status());
            last=n;
        }
        if (!grew && CityPlan.count(city,CityPlan.HOME)==1 && CityPlan.count(city,CityPlan.MARKET)==1
                && line.getInt("Lines")==1 && !band.workOrder.getCompound("Job").getBoolean("Active")) {
            if (n!=3 || CityPlan.count(city,CityPlan.PORT)!=0 || !level.getBlockState(PLANT.above()).is(GTMachines.COMPRESSOR[1].getBlock()))
                throw new IllegalStateException("bad demand or industrial site "+status());
            arrivals();
            grew=true;
            LogUtils.getLogger().info("CITY19_GROWTH_OK oneResident=3 increasedTo=9 oreFactory=true");
        }
        if (n<6 || line.getInt("Lines")<2 || band.workOrder.getCompound("Job").getBoolean("Active")) return false;
        if (city.getString("Planner").isEmpty() || city.getInt("Residents")!=9
                || PlanetSupply.missing(band,trade,new ItemStack(Items.EMERALD),4)!=11
                || PlanetSupply.missing(band,trade,new ItemStack(Items.EMERALD),15)!=0)
            throw new IllegalStateException("city demand or volunteer mismatch "+city);
        LogUtils.getLogger().info("CITY19_MARKET_OK residents=9 cap=15 stock=4 shortage=11 full=0 planner={}",city.getString("Planner"));
        int paved=city.getLongArray("Streets").length;
        int total=paved;
        for (var p:city.getLongArray("Streets"))
            if (!level.getBlockState(BlockPos.of(p)).is(Blocks.STONE_BRICKS)) throw new IllegalStateException("street gap");
        for (var raw:city.getList("Districts",10)) {
            var zone=(CompoundTag)raw;
            if (zone.getString("Type").equals(CityPlan.FACTORY) && (!zone.hasUUID("Installed")
                    || !level.getBlockState(PlanetSupply.pos(zone).above()).is(GTMachines.COMPRESSOR[1].getBlock())))
                throw new IllegalStateException("uncommissioned factory");
            for (var p:CityPlan.layout(zone.getString("Type"),PlanetSupply.pos(zone),Rotation.valueOf(zone.getString("Facing")))) {
                if (!level.getBlockState(p).is(Blocks.STONE_BRICKS)) throw new IllegalStateException("district gap "+p);
                total++;
            }
        }
        if (!started || !grew || paved<5 || CityPlan.count(city,CityPlan.HOME)!=2 || CityPlan.count(city,CityPlan.PORT)!=1
                || total+stock.countItem(Items.STONE_BRICKS)!=448 || line.getInt("Lines")!=2 || stock.countItem(GTMachines.COMPRESSOR[1].getBlock().asItem())!=0)
            throw new IllegalStateException("bad ledger "+status());
        LogUtils.getLogger().info("CITY19_BUILD_OK zones={} streets={} built={} stock={} ticks={} compressor=2",n,paved,total,stock.countItem(Items.STONE_BRICKS),ticks);
        return true;
    }

    public void close() { level.removePlayerImmediately(player,net.minecraft.world.entity.Entity.RemovalReason.DISCARDED); }

    public static void reloaded(ServerLevel level) {
        var office=BandData.get(level).owned(OWNER).workOrder.getCompound("Office");
        var city=office.getList("Rules",10).getCompound(1);
        if (city.getList("Districts",10).size()!=6 || city.contains("Cells") || office.getList("Rules",10).getCompound(2).getInt("Lines")!=2
                || !level.getBlockState(PLANT.above()).is(GTMachines.COMPRESSOR[1].getBlock()))
            throw new IllegalStateException("city did not persist");
        LogUtils.getLogger().info("CITY19_RELOAD_OK districts=6 line=2");
    }
}
