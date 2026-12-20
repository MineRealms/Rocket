package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import java.util.*;

public final class VesselCrewAudit {
    static ServerPlayer captain,guest;
    static final BlockPos CORE=new BlockPos(6,219,6);
    static int start,finished;
    static UUID id;
    static BlockPos retiredPlot;
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static boolean tick(MinecraftServer server) {
        var l=server.getLevel(Expeditions.BELT);
        var inner=Vessels.interior(server);
        if(finished!=0){
            if(server.getTickCount()-finished<100)return false;
            if(inner.hasChunkAt(retiredPlot)&&server.getTickCount()-finished<400)return false;
            check(!inner.hasChunkAt(retiredPlot),"retired interior still loaded");
            System.out.println("VESSEL CREW PASS retired interior unloaded");
            return true;
        }
        if(captain==null){
            captain=SalvageAudit.make(l,"HullPilot");
            guest=SalvageAudit.make(l,"HullGuest");
            audit.VesselMotionAudit.run(l,captain,guest);
            for(var p:List.of(captain,guest)){
                p.setGameMode(GameType.CREATIVE);p.getAbilities().flying=true;
                p.setPos(Vec3.atCenterOf(CORE).add(p==captain?1:-1,1,4));
            }
            l.setBlock(CORE,Blocks.LODESTONE.defaultBlockState(),3);
            l.setBlock(CORE.east(),Blocks.IRON_BLOCK.defaultBlockState(),3);
            l.setBlock(CORE.west(),Blocks.BARREL.defaultBlockState(),3);
            l.setBlock(CORE.west().above(),Blocks.HOPPER.defaultBlockState(),3);
            l.setBlock(CORE.north(6),Blocks.GOLD_BLOCK.defaultBlockState(),3);
            id=Vessels.assemble(captain,CORE,CORE.west(),CORE.east().above());
            check(id!=null,"crew assembly");
            check(!Vessels.enter(guest,id),"unlisted player entered");
            check(VesselCommands.roster(captain,guest,true)==1,"add crew");
            check(Vessels.enter(captain,id)&&Vessels.enter(guest,id),"two players boarding");
            var plot=Vessels.plot(server,id);
            check(!Vessels.allowed(guest,plot.east(),true)&&Vessels.allowed(guest,plot.west(),false),"guest permissions");
            check(!Vessels.control(guest,id,Vec3.ZERO,Vec3.ZERO,false),"guest stole helm");
            check(!Vessels.allowed(captain,plot,true)&&!Vessels.allowed(captain,plot.east(8),true),"core or bounds editable");
            var hopper=(HopperBlockEntity)inner.getBlockEntity(plot.west().above());
            hopper.setItem(0,new ItemStack(Items.EMERALD,2));
            var extension=plot.east(2);
            inner.setBlock(extension,Blocks.COPPER_BLOCK.defaultBlockState(),3);
            check(Vessels.place(inner,captain,extension),"owner cannot extend ship");
            start=server.getTickCount();
            return false;
        }
        if(server.getTickCount()-start<26)return false;
        var plot=Vessels.plot(server,id);
        var s=Vessels.log(server).ships.get(id);
        check(s.view.geometry.cells.size()==5&&s.connected,"projection did not follow edit");
        var box=new AABB(plot).inflate(20);
        var images=inner.getEntitiesOfClass(VesselView.class,box);
        check(images.stream().anyMatch(v->!v.isPickable()&&!v.intersects(box)&&v.geometry.cells.containsValue(Blocks.GOLD_BLOCK.defaultBlockState())),
            "no non-interactive gold marker visible through viewport");
        var barrel=(BarrelBlockEntity)inner.getBlockEntity(plot.west());
        var age=server.getTickCount()-start;
        if(barrel.getItem(0).getCount()<2&&age<160)return false;
        var hopper=(HopperBlockEntity)inner.getBlockEntity(plot.west().above());
        System.out.println("VESSEL CREW hopper age="+age+" ticking="+inner.isPositionEntityTicking(plot)
            +" hopper="+hopper.getItem(0)+" barrel="+barrel.getItem(0));
        check(barrel.getItem(0).is(Items.EMERALD)&&barrel.getItem(0).getCount()==2&&hopper.isEmpty(),"hopper didn't transfer");
        check(Vessels.exit(captain)&&!Vessels.restore(captain,id),"restore while guest remains aboard");
        check(Vessels.exit(guest)&&VesselCommands.roster(captain,guest,false)==1&&!Vessels.enter(guest,id),"revocation");
        captain.setPos(Vec3.atCenterOf(CORE).add(1,1,4));
        guest.setPos(Vec3.atCenterOf(CORE).add(-1,1,4));
        check(Vessels.restore(captain,id),"crew restore");
        check(l.getBlockState(CORE.east(2)).is(Blocks.COPPER_BLOCK)&&
            ((BarrelBlockEntity)l.getBlockEntity(CORE.west())).getItem(0).getCount()==2,"edit or payload lost");
        check(images.stream().allMatch(VesselView::isRemoved),"viewport leaked");
        System.out.println("VESSEL CREW PASS two players, access and revocation, hopper x2, hull edit, private viewport, occupied restore guard");
        retiredPlot=plot;
        finished=server.getTickCount();
        for(var player:List.of(captain,guest))l.removePlayerImmediately(player,net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        return false;
    }
}
