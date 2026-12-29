package cn.minerealms.ImmersiveAstra.station;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The old Battery field is a floor. Mixed cells may never upgrade a second time for free. */
final class CabinOrderAssertions {
    static void verify(){
        var port=new StationTopology.Port(BlockPos.ZERO,Direction.UP,true);
        var a=StationAnnex.custom(port,new CabinDesign(4,13,false,2,CabinDesign.SERVICE),0,UUID.randomUUID());
        var old=a.save();
        old.remove("BatterySlots");old.putInt("Battery",2);
        a=StationAnnex.load(old);
        if(a.cells.capacity(a.battery)!=16_000_000L)throw new AssertionError("legacy bank capacity");
        a.battery=a.cells.upgrade(2,a.battery);
        a=StationAnnex.load(a.save());
        if(a.battery!=2 || a.cells.capacity(a.battery)!=28_000_000L || a.cells.tier(2,a.battery)!=3)
            throw new AssertionError("single cell lost on reload");
        a.battery=a.cells.upgrade(-1,a.battery);
        if(a.battery!=3 || a.cells.capacity(a.battery)!=64_000_000L)throw new AssertionError("bulk rebilled upgraded cell");
        var broken=a.save();
        broken.putIntArray("BatterySlots",new int[]{0,-1,Integer.MAX_VALUE,3});
        a=StationAnnex.load(broken);
        if(a.cells.capacity(a.battery)!=112_000_000L)throw new AssertionError("bank limits");
        System.out.println("CABIN_CELLS PASS old save, single slot, bulk remainder, tier bounds");
        int layouts=0;
        for(var axis:Direction.values()) for(int radius:new int[]{3,6,8}) for(int depth=23;depth<=31;depth++)
            for(int roll=0;roll<4;roll++)for(int generation:new int[]{3,4}){
                var socket=new StationTopology.Port(BlockPos.ZERO,axis,true);
                var spec=new CabinDesign(radius,depth,roll%2==0,1,CabinDesign.SERVICE,generation);
                var wing=StationAnnex.custom(socket,spec,roll,a.serial);
                var path=CabinRail.path(wing);
                var shape=wing.cabinShape();
                var equipment=spec.fittings(socket,roll,3);
                if(equipment.get(path.get(0))!='M') throw new AssertionError("start");
                for(int i=1;i<path.size();i++){
                    var p=path.get(i);
                    if(path.get(i-1).distManhattan(p)!=1 || shape.walls().containsKey(p)
                            || equipment.containsKey(p) || !StationAnnex.withinSite(p))
                        throw new AssertionError("rail obstruction: "+axis+" "+spec+" "+p);
                }
                var side=axis.getAxis().isVertical()?Direction.EAST:axis.getClockWise();
                if(!Character.valueOf('B').equals(shape.walls().get(path.get(path.size()-1).relative(side.getOpposite()))))
                    throw new AssertionError("missing ring support");
                layouts++;
            }
        System.out.println("CABIN_RAIL PASS "+layouts+" paths, sides, supports and solar clearance");
    }
}
