package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

/** Same colony ledger as the flight, with a separate ground mine and a lunar pressure incident. */
final class ColonyTrial {
    private final BandData.Band band;
    private final ServerLevel earth,moon;
    private final BlockPos b,at=new BlockPos(712,224,712);
    private final Container local;
    private final boolean growth=Boolean.getBoolean("astra.growthTrial");
    private boolean produced,repaired,replaced,resupplied;
    private long before;
    private Container reserve;

    ColonyTrial(BandData.Band band,ServerLevel moon,BlockPos b) {
        this(band,moon,b,false);
    }

    ColonyTrial(BandData.Band band,ServerLevel moon,BlockPos b,boolean airOnly) {
        this.band=band;
        this.moon=moon;
        this.b=b;
        earth=moon.getServer().overworld();
        if (airOnly) { local=null; outage(); return; }
        earth.setChunkForced(at.getX()>>4,at.getZ()>>4,true);
        for(var p:BlockPos.betweenClosed(at.offset(-5,-1,-4),at.offset(5,-1,4)))
            earth.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var box=at.west(2);
        var ore=at.north(2);
        earth.setBlockAndUpdate(box,Blocks.BARREL.defaultBlockState());
        local=(Container)earth.getBlockEntity(box);
        local.setItem(0,new ItemStack(Items.COAL,8));
        local.setItem(1,new ItemStack(Items.IRON_PICKAXE));
        earth.setBlockAndUpdate(ore,Blocks.COAL_ORE.defaultBlockState());
        earth.setBlockAndUpdate(ore.east(),Blocks.COAL_ORE.defaultBlockState());
        earth.setBlockAndUpdate(at,GTMachines.COMPRESSOR[1].defaultBlockState());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(earth,at);
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        CrewOrderTests.hand(earth,band,box.south(2),BandData.Profession.FARMHAND);
        mark(earth,box,"仓库",Items.COAL);
        mark(earth,at,"机器",Items.COAL);
        // Eight in stock is above the trigger. Only a shortfall request should wake this miner.
        mark(earth,ore,"采集 1 9 7",Items.COAL);
        mark(earth,box,"生产 1 1 8",Items.COAL_BLOCK);
    }

    private void mark(ServerLevel level,BlockPos p,String command,Item sample) {
        var player=new FakePlayer(level,new GameProfile(band.commander,"Supervisor"));
        player.moveTo(p.above(),0,90);
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(sample));
        var result=PlanetSupply.register(player,band,("基地 "+command).split(" "),
                new BlockHitResult(p.getCenter(),Direction.WEST,p,false));
        if (!result.startsWith("基地已登记") && !result.startsWith("工厂运行")) throw new IllegalStateException(result);
    }

    private void outage() {
        var base=b.east(5);
        var device=ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("immersiveastra:habitat_regulator"));
        for (var p:BlockPos.betweenClosed(base.offset(0,-1,-2),base.offset(5,3,2))) {
            if (p.getY()==base.getY()-1 || p.getY()==base.getY()+3 || p.getX()==base.getX()
                    || p.getX()==base.getX()+5 || Math.abs(p.getZ()-base.getZ())==2)
                moon.setBlockAndUpdate(p,Blocks.GLASS.defaultBlockState());
        }
        moon.setBlockAndUpdate(base,device.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,Direction.EAST));
        var controller=moon.getBlockEntity(base);
        var tag=controller.saveWithoutMetadata();
        tag.putUUID("Owner",band.commander);
        tag.putBoolean("Electrolysis",true);
        tag.putInt("Energy",0);
        controller.load(tag);
        var chest=b.east(2);
        moon.setBlockAndUpdate(chest,Blocks.BARREL.defaultBlockState());
        reserve=(Container)moon.getBlockEntity(chest);
        mark(moon,chest,"应急箱",Items.IRON_BLOCK);
        mark(moon,base,"值守站",Items.IRON_BLOCK);
        if (!ColonyCare.hold(moon,band) || ColonyCare.hold(earth,band)) throw new IllegalStateException("bad isolation");
        for (int z:new int[]{-1,1}) {
            var mob=(PathfinderMob)ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse("immersiveastra:pump_engineer")).create(moon);
            mob.moveTo(b.offset(3,0,z),0,0);
            mob.restrictTo(b.offset(3,0,z),1);
            mob.setPersistenceRequired();
            mob.setItemSlot(EquipmentSlot.CHEST,MoonOrderCheck.suit());
            moon.addFreshEntity(mob);
            var player=new FakePlayer(moon,new GameProfile(band.commander,"Supervisor"));
            player.moveTo(mob.position());
            String joined=Response.enlist(player,band,mob,true);
            if (!mob.getPersistentData().contains(Response.KEY)) throw new IllegalStateException(joined);
        }
        LogUtils.getLogger().info("COLONY16_OUTAGE_OK lowEnergy=true suspended=true remoteAllowed=true");
    }

    boolean step(int tick) {
        if (reserve==null && tick>=720) outage();
        if (tick==940) {
            if (!ColonyCare.hold(moon,band)) throw new IllegalStateException("recovered without supplies");
            var first=ResponseChecks.cell();
            if (growth) {
                var cap=first.getCapability(com.gregtechceu.gtceu.api.capability.forge.GTCapability.CAPABILITY_ELECTRIC_ITEM)
                        .orElseThrow(IllegalStateException::new);
                if (cap.discharge(32000,cap.getTier(),true,true,false)!=32000 || GridPower.available(first)!=8000)
                    throw new IllegalStateException("could not prepare partial cell");
                before=band.workOrder.getCompound("ResponseLog").getLong("EU");
            }
            reserve.setItem(0,first);
            reserve.setItem(1,new ItemStack(Items.WATER_BUCKET));
        }
        if (tick>940 && !repaired && tick%200==0) {
            var reading=CrewSpace.call("read",moon,b.east(5),null,band.commander);
            LogUtils.getLogger().info("COLONY16_RECHECK tick={} known={} enabled={} active={} power={} water={} pressure={} breach={}",
                    tick,reading.getBoolean("Known"),reading.getBoolean("Enabled"),reading.getBoolean("Active"),
                    reading.getInt("Power"),reading.getInt("Water"),reading.getInt("Pressure"),
                    reading.contains("Breach")?BlockPos.of(reading.getLong("Breach")):"none");
        }
        if (tick>940 && !repaired && !ColonyCare.hold(moon,band)) {
            var stats=band.workOrder.getCompound("ResponseLog");
            var state=CrewSpace.call("read",moon,b.east(5),null,band.commander);
            if (stats.getInt("Fluid")!=1000 || !reserve.isEmpty() || !state.getBoolean("Active") ||
                    !state.getBoolean("Breathable") || ColonyCycle.local(band.workOrder,moon).getInt("Recovered")<1)
                throw new IllegalStateException("unconfirmed recovery "+stats);
            repaired=true;
            if (growth) {
                reserve.setItem(0,ResponseChecks.cell());
                // The long construction drill can outlast one bucket of electrolysis.
                // Issue the spare only after proving the first recovery and debit.
                reserve.setItem(1,new ItemStack(Items.WATER_BUCKET));
            }
            LogUtils.getLogger().info("COLONY16_AIR_OK power={} pressure={} water=1000",state.getInt("Power"),state.getInt("Pressure"));
        }
        if (!produced && local.countItem(Items.COAL_BLOCK)==1) {
            if (!earth.isEmptyBlock(at.north(2)) || !earth.getBlockState(at.north(2).east()).is(Blocks.COAL_ORE)
                    || local.countItem(Items.COAL)!=0 || local.countItem(Items.IRON_PICKAXE)!=1)
                throw new IllegalStateException("mining scope or inventory");
            int damage=0;
            for (int i=0;i<local.getContainerSize();i++) if (local.getItem(i).is(Items.IRON_PICKAXE)) damage=local.getItem(i).getDamageValue();
            if (damage!=1) throw new IllegalStateException("wrong tool wear "+damage);
            produced=true;
            LogUtils.getLogger().info("COLONY16_MINE_OK authorized=1 adjacentUntouched=1 wear=1 coal=9 block=1");
        }
        if (growth && repaired && !replaced) {
            var stats=band.workOrder.getCompound("ResponseLog");
            long power=stats.getLong("EU")-before;
            if (power>8000 && stats.getInt("Refills")>=4 && GridPower.available(reserve.getItem(0))==0
                    && !ColonyCare.hold(moon,band)) {
                replaced=true;
                LogUtils.getLogger().info("GROWTH17_CELL_OK first=8000 restored=true refillCount={} totalEU={}",stats.getInt("Refills"),power);
            }
        }
        if (growth && repaired) {
            int water=band.workOrder.getCompound("ResponseLog").getInt("Fluid");
            if (water!=1000 && water!=2000) throw new IllegalStateException("unexpected water debit "+water);
            if (ColonyCare.hold(moon,band)) return false;
            if (water==2000 && !resupplied) {
                if (reserve.countItem(Items.WATER_BUCKET)!=0) throw new IllegalStateException("free second refill");
                var state=CrewSpace.call("read",moon,b.east(5),null,band.commander);
                if (!state.getBoolean("Active") || !state.getBoolean("Breathable")) return false;
                // More than one bucket after the second transfer proves that
                // the room was still consuming its first reserve on arrival.
                if (state.getInt("Water")<=1000 || state.getInt("Pressure")<90)
                    throw new IllegalStateException("late refill "+state);
                resupplied=true;
                LogUtils.getLogger().info("GROWTH17_AIR_RESUPPLY water={} pressure={} tank={} tick={}",
                        water,state.getInt("Pressure"),state.getInt("Water"),tick);
            }
        }
        return repaired && produced && (!growth || replaced && resupplied);
    }
}
