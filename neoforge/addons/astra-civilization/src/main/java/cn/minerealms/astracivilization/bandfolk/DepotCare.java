package cn.minerealms.astracivilization.bandfolk;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** Only use the controller's own saved readings and public input capabilities. */
final class DepotCare {
    static final Set<String> FACILITIES=Set.of("值守站","避难点","应急箱");
    private DepotCare() {}

    static String register(ServerPlayer player,Band band,CompoundTag base,String op,BlockHitResult hit) {
        var at=hit.getBlockPos();
        var level=player.serverLevel();
        if (!player.getUUID().equals(band.commander) || PlanetSupply.claimed(level,at)) return "请由队长登记独立设施";
        if (op.equals("应急箱") && PlanetSupply.store(level,band,at)==null) return "请对准独立应急木桶";
        if (op.equals("值守站") && read(level,band,at).isEmpty()) return "请对准本队供氧控制器";
        if (op.equals("避难点") && (!level.isEmptyBlock(at.above()) || !level.isEmptyBlock(at.above(2))
                || !level.getBlockState(at).isFaceSturdy(level,at,Direction.UP)
                || !CrewSpace.call("environment",level,at.above(),null,band.commander).getBoolean("Safe")))
            return "需有支撑和安全空气的避难点";
        CrewOrders.bind(base,op,level,at,hit.getDirection());
        base.getCompound(op).putUUID("Issuer",player.getUUID());
        if (op.equals("值守站")) {
            base.remove("Checked");
            base.remove("Air");
            base.remove("Recovery");
            base.remove("Runway");
            base.remove("FluidTrend");
            base.remove("ApproachAt");
            base.remove("ApproachSeconds");
            base.putBoolean("Suspended",true);
        }
        return null;
    }

    private static CompoundTag read(ServerLevel level,Band band,BlockPos at) {
        if (!level.hasChunkAt(at) || !CrewSpace.mayUse(level,at,band.commander)) return new CompoundTag();
        var tile=level.getBlockEntity(at);
        if (tile==null || !tile.getClass().getName().equals("cn.minerealms.ImmersiveAstra.environment.HabitatController"))
            return new CompoundTag();
        var live=CrewSpace.call("read",level,at,null,band.commander);
        if (live.getBoolean("Known")) {
            live.putInt("Energy",live.getInt("Power"));
            live.putBoolean("Safe",live.getBoolean("Breathable") && live.getBoolean("Active")
                    && !live.contains("Breach") && live.getString("Need").isEmpty()
                    && live.getInt("Power")>=live.getInt("MinPower"));
            return live;
        }
        // Compatibility with hosts predating the live station inspection endpoint.
        var state=tile.saveWithoutMetadata(level.registryAccess());
        if (!state.hasUUID("Owner") || !band.commander.equals(state.getUUID("Owner"))) return new CompoundTag();
        var air=CrewSpace.call("environment",level,at,null,band.commander);
        state.putBoolean("Safe",air.getBoolean("Safe"));
        return state;
    }

    static boolean hold(ServerLevel level,Band band,CompoundTag base) {
        if (!base.contains("值守站")) return false;
        var at=CrewOrders.site(level,band,base.getCompound("值守站"));
        if (at==null) return true;
        long now=level.getGameTime();
        if (!base.contains("Checked") || now<base.getLong("Checked") || now-base.getLong("Checked")>=20)
            sample(base,read(level,band,at),now);
        return base.getBoolean("Suspended");
    }

    static void sample(CompoundTag base,CompoundTag state,long now) {
        int pressure=state.getInt("Pressure");
        boolean falling=base.contains("Air") && pressure<base.getInt("Air");
        boolean good=state.getBoolean("Enabled") && state.getInt("Energy")>0 && pressure>=65 && !falling && state.getBoolean("Safe");
        if (!good) {
            base.remove("Recovery");
            base.putBoolean("Suspended",true);
        } else if (base.getBoolean("Suspended")) {
            if (!base.contains("Recovery") || now-base.getLong("Checked")>60) base.putLong("Recovery",now);
            if (now-base.getLong("Recovery")>=40) {
                base.putBoolean("Suspended",false);
                base.putInt("Recovered",base.getInt("Recovered")+1);
                base.remove("Recovery");
            }
        }
        base.putLong("Checked",now);
        long age=now-base.getLong("ApproachAt");
        int travel=age>=0 && age<=60?base.getInt("ApproachSeconds"):0;
        var forecast=LifeSupportPlan.forecast(base,state,now,travel);
        base.putString("Supplies",forecast.warning());
        base.putBoolean("FuelWatch",forecast.preparePower());
        base.putBoolean("LiquidFirst",forecast.prepareFluid() && forecast.fluidCycles()<forecast.powerCycles());
        base.putString("FluidWatch",forecast.prepareFluid()?forecast.fluid():"");
        if (forecast.late(travel)) {
            base.putBoolean("Suspended",true);
            base.remove("Recovery");
        }
        base.putInt("Air",pressure);
        base.putInt("Energy",state.getInt("Energy"));
        var need=state.getString("Need");
        base.putString("Health",state.isEmpty()?"设备离线":state.contains("Breach")?
                "舱体破损 "+BlockPos.of(state.getLong("Breach")).toShortString()+"，请玩家修复":
                (!state.getBoolean("Enabled")?"手动关闭":state.getInt("Energy")<=0?"供氧断电":falling?"气压下降":
                        base.getBoolean("Suspended")?"等待供氧恢复":"运行")+(need.isEmpty()?"":"，缺"+need));
    }

    static void report(CompoundTag office,StringBuilder report) {
        var bases=office.getCompound("Bases");
        for (var name:bases.getAllKeys()) {
            var base=bases.getCompound(name);
            if (base.contains("值守站")) report.append("\n").append(name).append(" 电量 ").append(base.getInt("Energy"))
                    .append(" 气压 ").append(base.getInt("Air")).append(" ").append(base.getString("Health"))
                    .append(" ").append(base.getString("Supplies"));
        }
    }

    static boolean respond(ServerLevel level,Band band,HandEntity hand) {
        var base=PlanetSupply.base(band,level);
        if (base.contains("值守站")) {
            var point=CrewOrders.site(level,band,base.getCompound("值守站"));
            if (point!=null) {
                int lead=Math.min(18,hand.blockPosition().distManhattan(point)/3);
                if (level.getGameTime()!=base.getLong("ApproachAt") || lead<base.getInt("ApproachSeconds")) {
                    base.putLong("ApproachAt",level.getGameTime());
                    base.putInt("ApproachSeconds",lead);
                }
            }
        }
        boolean emergency=hold(level,band,base);
        if (!emergency && (!base.contains("值守站") || base.getString("Supplies").isEmpty()
                || base.getLong("NextService")>level.getGameTime() || !CrewSpace.safe(level,hand.blockPosition(),hand)))
            return false;
        var station=CrewOrders.site(level,band,base.getCompound("值守站"));
        var chest=CrewOrders.site(level,band,base.getCompound("应急箱"));
        var box=chest==null?null:PlanetSupply.store(level,band,chest);
        var refuge=CrewOrders.site(level,band,base.getCompound("避难点"));
        if (box!=null && station!=null && chest.distManhattan(station)==1 && HandStorage.inReach(level,hand,chest)
                && HandStorage.inReach(level,hand,station)) {
            var live=read(level,band,station);
            if (live.getBoolean("Enabled") && !live.contains("Breach")) {
                var plan=LifeSupportPlan.inspect(live);
                boolean power=live.getInt("Power")<live.getInt("MinPower") || plan.preparePower() || base.getBoolean("FuelWatch");
                String liquid=live.getString("Need").isEmpty()?(plan.prepareFluid()?plan.fluid():base.getString("FluidWatch")):live.getString("Need");
                if (!emergency) base.putLong("NextService",level.getGameTime()+20);
                // Do not let the lower slot number decide which shortage to
                // treat. A genuine outage still overrides a prior forecast.
                boolean first=live.getBoolean("Known") && power && live.getInt("Power")>=live.getInt("MinPower")
                        && !liquid.isEmpty() && (!live.getString("Need").isEmpty() || base.getBoolean("LiquidFirst"));
                boolean served;
                if (!live.getBoolean("Known")) served=supply(level,station,box,true,null);
                else if (first) served=supply(level,station,box,false,liquid) || supply(level,station,box,true,"");
                else served=power && supply(level,station,box,true,"")
                        || !liquid.isEmpty() && supply(level,station,box,false,liquid);
                if (served) {
                    base.remove("Checked");
                    return true;
                }
            }
        }
        if (!emergency && (box==null || station==null || HandStorage.inReach(level,hand,chest))) return false;
        if (box!=null && station!=null && chest.distManhattan(station)==1 && CrewSpace.safe(level,station,hand)
                && !HandStorage.inReach(level,hand,chest) && hand.walkTo(chest,1.05)) return true;
        if (!emergency) return false;
        if (refuge!=null && CrewSpace.safe(level,refuge.above(),hand) && CrewSpace.mayUse(level,refuge,band.commander)
                && hand.brain.follow.safeLanding(level,refuge.above())) {
            if (!refuge.above().closerToCenterThan(hand.position(),2)) hand.walkTo(refuge.above(),1.1);
        }
        return true;
    }

    static boolean supply(ServerLevel level,BlockPos station,Container box) {
        return supply(level,station,box,true,null);
    }

    private static boolean supply(ServerLevel level,BlockPos station,Container box,boolean power,String liquid) {
        var energy=power?level.getCapability(Capabilities.EnergyStorage.BLOCK,station,Direction.UP):null;
        var tank=level.getCapability(Capabilities.FluidHandler.BLOCK,station,Direction.UP);
        for (int i=0;i<box.getContainerSize();i++) {
            var item=box.getItem(i);
            if (item.isEmpty() || item.getCount()!=1) continue;
            var cell=item.getCapability(Capabilities.EnergyStorage.ITEM);
            if (cell!=null && energy!=null && (liquid!=null || energy.getEnergyStored()<energy.getMaxEnergyStored()/4)) {
                int n=energy.receiveEnergy(cell.extractEnergy(4096,true),true);
                if (n>0) {
                    int extracted=cell.extractEnergy(n,false);
                    int accepted=energy.receiveEnergy(extracted,false);
                    if (accepted<extracted) cell.receiveEnergy(extracted-accepted,false);
                    box.setChanged();
                    return accepted>0;
                }
            }
            if (tank==null || "".equals(liquid)) continue;
            var fluid=FluidUtil.getFluidContained(item.copy()).orElse(null);
            if (fluid==null || fluid.isEmpty()) continue;
            if (liquid!=null) {
                int index="水".equals(liquid)?1:0;
                if (index>=tank.getTanks() || !tank.isFluidValid(index,fluid)) continue;
            }
            if (tank.fill(fluid,IFluidHandler.FluidAction.SIMULATE)!=fluid.getAmount()) continue;
            var result=FluidUtil.tryEmptyContainer(item,tank,fluid.getAmount(),null,true);
            if (!result.isSuccess()) continue;
            box.setItem(i,result.getResult());
            box.setChanged();
            return true;
        }
        return false;
    }
}
