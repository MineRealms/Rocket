package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

/** Independent acceptance world only. All actual work goes through regular ticks and physical inventories. */
public final class LunarDisruption {
    private final ServerLevel orbit,moon;
    private final BlockPos a,b;
    private final BandData.Band team;
    private final Container stock;
    private final SimpleTieredMachine mill;
    private static final Item WIRE=item("copper_single_wire"), PUMP=item("lv_electric_pump");
    private static Item item(String path) {
        var result=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:"+path));
        if (result==null || result==Items.AIR) throw new AssertionError(path);
        return result;
    }
    private static final BlockPos GROUND=new BlockPos(900,195,904);
    private boolean injured,shift;
    private static SimpleTieredMachine mill(ServerLevel world,BlockPos pos) {
        world.setBlockAndUpdate(pos,GTMachines.WIREMILL[1].defaultBlockState());
        var m=(SimpleTieredMachine)MetaMachine.getMachine(world,pos);
        m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
        circuit(m,1);
        return m;
    }
    private static void circuit(SimpleTieredMachine mill,int n) {
        mill.getCircuitInventory().setStackInSlot(0,IntCircuitIngredient.of(n).getItems()[0].copy());
    }
    private static void pad(ServerLevel world,BlockPos site) {
        for (var p:BlockPos.betweenClosed(site.offset(-6,-1,-4),site.offset(10,-1,7))) {
            world.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int dy=1;dy<=4;dy++) if (!site.equals(p.above(dy))) world.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
        }
    }
    private static Container barrel(ServerLevel world,BlockPos at) {
        world.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        return (Container)world.getBlockEntity(at);
    }
    private void mark(ServerLevel world,BlockPos p,String option) {
        var player=new FakePlayer(world,new GameProfile(team.commander,"LunarBoss"));
        player.moveTo(p.above(),0,90);
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(WIRE));
        var result=PlanetSupply.register(player,team,("基地 "+option).split(" "),
                new BlockHitResult(p.getCenter(),Direction.UP,p,false));
        if (!result.startsWith("基地已登记") && !result.startsWith("工厂运行")) throw new AssertionError(option+result);
    }
    private HandEntity hire(ServerLevel world,BlockPos at) {
        var h=CrewOrderTests.hand(world,team,at,BandData.Profession.FARMHAND);
        h.setItemSlot(EquipmentSlot.CHEST,MoonOrderCheck.suit());
        return h;
    }

    public LunarDisruption(ServerLevel space,ServerLevel lunar,UUID id,BlockPos source,BlockPos dest) {
        orbit=space; moon=lunar; a=source; b=dest;
        team=new BandData.Band(id);
        BandData.get(space).add(team);
        var earth=space.getServer().overworld();
        earth.setChunkForced(GROUND.getX()>>4,GROUND.getZ()>>4,true);
        barrel(earth,GROUND).setItem(0,new ItemStack(PUMP));
        team.workOrder.putBoolean("KeepPump",true);
        mark(earth,GROUND,"仓库");
        pad(space,a);
        pad(moon,b);
        stock=barrel(space,a.west(4));
        stock.setItem(0,new ItemStack(WIRE,11));
        stock.setItem(1,new ItemStack(Items.COPPER_INGOT,3));
        mill=mill(space,a.west(2));
        hire(space,a.south(2)); hire(space,a.north(2));
        barrel(moon,b.west());
        hire(moon,b.south(2));
        mark(space,a.west(4),"仓库");
        mark(space,a.west(2),"机器");
        mark(space,a,"外运 1 8");
        mark(moon,b.west(),"仓库");
        mark(moon,b,"入库 1 16 8");
        new ColonyTrial(team,moon,b,true);
        LogUtils.getLogger().info("LUNAR_START team={} wire=11 copper=3 pump=1 airSuspended=true",id);
    }
    private static CompoundTag export(BandData.Band team) {
        var rules=team.workOrder.getCompound("Office").getList("Rules",10);
        if (rules.size()!=2 || !rules.getCompound(0).contains("Freight")) throw new AssertionError("rules changed");
        return rules.getCompound(0);
    }
    private static void status(BandData.Band team) {
        var book=team.workOrder;
        LogUtils.getLogger().info("LUNAR_OFFICE {} / {} / {}",FactoryOffice.report(book.getCompound("Office")),
                FactoryFleet.summary(book.getCompound("Job")),book.getCompound("ResponseLog"));
    }
    public boolean interrupted(int tick,int staged) {
        if (tick%200==0) status(team);
        if (!injured) {
            for (var job:FactoryFleet.jobs(team.workOrder.getCompound("Job"))) {
                if (!job.getBoolean("Active") || !job.contains("Freight") || !OfficeRelief.clean(job)) continue;
                var hand=(HandEntity)orbit.getEntity(job.getCompound("A").getUUID("Worker"));
                if (!hand.jobs.freight.isEmpty() || stock.removeItem(1,3).getCount()!=3) throw new AssertionError("stock");
                stock.setChanged();
                hand.setHealth(3);
                mill.energyContainer.setEnergyStored(0);
                circuit(mill,2);
                for (int dy=0;dy<3;dy++) orbit.setBlockAndUpdate(a.west(3).above(dy),Blocks.GLASS.defaultBlockState());
                injured=true;
                team.workOrder.putUUID("DrillOrder",job.getUUID("Id"));
                BandData.get(orbit).setDirty();
                LogUtils.getLogger().info("LUNAR_FAILURE order={} removed=3 road=blocked EU=0 health=3 circuit=2",job.getUUID("Id"));
                break;
            }
        }
        if (!shift && export(team).hasUUID("Relief")) {
            shift=true;
            var box=(Container)moon.getBlockEntity(b.east(2));
            box.setItem(0,ResponseChecks.cell());
            box.setItem(1,new ItemStack(Items.WATER_BUCKET));
            box.setItem(2,ResponseChecks.cell()); // Reserve for the full return flight.
            box.setChanged();
            LogUtils.getLogger().info("LUNAR_HANDOVER from={} to={}",export(team).getUUID("Relieved"),export(team).getUUID("Relief"));
        }
        if (staged>10 || stock.countItem(Items.COPPER_INGOT)>0 && injured) throw new AssertionError("unearned stock");
        return shift && staged==10 && !ColonyCare.hold(moon,team)
                && team.workOrder.getCompound("ResponseLog").getInt("Fluid")==1000;
    }

    public static boolean resume(ServerLevel orbit,ServerLevel moon,UUID id,BlockPos a,BlockPos b,int tick) {
        var team=BandData.get(orbit).owned(id);
        var rule=export(team);
        if (!rule.hasUUID("Relief") || rule.getUUID("Relieved").equals(rule.getUUID("Relief")))
            throw new AssertionError("handover lost");
        var stock=(Container)orbit.getBlockEntity(a.west(4));
        var out=(Container)moon.getBlockEntity(b.west());
        var machine=a.west(2);
        if (tick%200==0) status(team);
        if (!orbit.getBlockState(a.west(3)).is(Blocks.GLASS)) throw new AssertionError("wall removed");
        if (tick==110) {
            if (stock.countItem(Items.COPPER_INGOT)!=0 || stock.countItem(WIRE)!=1 || !out.isEmpty())
                throw new AssertionError("stock changed on reload");
            stock.setItem(1,new ItemStack(Items.COPPER_INGOT,3));
            stock.setChanged();
            LogUtils.getLogger().info("LUNAR_PARTIAL returned=3 machine=still_off");
        }
        if (tick==240) {
            var old=(SimpleTieredMachine)MetaMachine.getMachine(orbit,machine);
            if (old.energyContainer.getEnergyStored()!=0 || orbit.getBlockEntity(machine).getPersistentData().contains("BandfolkLot"))
                throw new AssertionError("unsettled machine");
            orbit.setBlockAndUpdate(machine,Blocks.AIR.defaultBlockState());
            mill(orbit,machine);
            LogUtils.getLogger().info("LUNAR_REPLACED machine=wiremill circuit=1");
        }
        if (out.countItem(WIRE)!=16) return false;
        if (!rule.hasUUID("LastCompletedOrder") || !rule.getUUID("LastCompletedOrder").equals(team.workOrder.getUUID("DrillOrder")))
            throw new AssertionError("order identity changed "+rule);
        var ground=(Container)orbit.getServer().overworld().getBlockEntity(GROUND);
        var stats=team.workOrder.getCompound("ResponseLog");
        var state=CrewSpace.call("read",moon,b.east(5),null,id);
        if (ground.countItem(PUMP)!=1 || !team.workOrder.getBoolean("KeepPump") || stock.countItem(WIRE)!=1
                || stock.countItem(Items.COPPER_INGOT)!=0 || stats.getInt("Fluid")!=1000)
            throw new AssertionError("inventory/pressure "+state);
        if (!state.getBoolean("Active") || !state.getBoolean("Breathable") || ColonyCare.hold(moon,team)) return false;
        if (!team.workOrder.getBoolean("CheckedBalance")) {
            LogUtils.getLogger().info("LUNAR_BALANCE team={} order={} stored=16 copper=0 groundPump=1 water=1000 pressure={} EU={}",
                    id,rule.getUUID("LastCompletedOrder"),state.getInt("Pressure"),state.getInt("Power"));
            team.workOrder.putBoolean("CheckedBalance",true);
        }
        return true;
    }
}
