package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.core.Direction;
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
    private static void aim(ServerPlayer p, BlockPos target, double distance) {
        p.setPos(Vec3.atCenterOf(target).add(0,-p.getEyeHeight(),distance));
        p.setYRot(180);p.setXRot(0);p.setOldPosAndRot();
    }
    private static void window(ServerLevel outside, ServerLevel inner, VesselLedger.Ship s) {
        var pane=s.plot.west().south();
        var target=CORE.west();
        var barrel=(BarrelBlockEntity)inner.getBlockEntity(s.plot.west());
        aim(guest,target,4);
        check(!CabinCargo.open(guest,s,null),"unlisted window access");
        check(VesselCommands.roster(captain,guest,true)==1,"add crew");
        inner.setBlockAndUpdate(pane,Blocks.IRON_BLOCK.defaultBlockState());
        check(!CabinCargo.open(guest,s,null),"opaque bulkhead");
        inner.setBlockAndUpdate(pane,Blocks.GLASS.defaultBlockState());
        aim(guest,target,6);
        check(!CabinCargo.open(guest,s,null),"window reach");
        aim(guest,target,4);
        check(CabinCargo.open(guest,s,null),"guest window open eye="+guest.getEyePosition()+" look="+guest.getLookAngle()
                +" head="+guest.getViewVector(1)+" ship="+s.origin+" pinned="+s.pinned);
        check(guest.containerMenu.stillValid(guest),"guest window invalid on opening");
        aim(captain,target,4);
        check(!CabinCargo.open(guest,s,null)&&!CabinCargo.open(captain,s,null),"duplicate window");
        check(!Vessels.restore(captain,s.id),"restore while window is open");
        guest.containerMenu.getSlot(1).set(new ItemStack(Items.AMETHYST_SHARD,3));
        check(barrel.getItem(1).getCount()==3&&barrel.removeItem(1,2).getCount()==2
                &&guest.containerMenu.getSlot(1).getItem().getCount()==1,"live inventory");
        check(VesselCommands.roster(captain,guest,false)==1&&!guest.containerMenu.stillValid(guest),"window revocation");
        guest.closeContainer();
        check(!CabinCargo.occupied(s)&&VesselCommands.roster(captain,guest,true)==1,"release window and restore crew");
        check(CabinCargo.open(captain,s,null)&&captain.containerMenu.getSlot(1).remove(1).getCount()==1
                &&barrel.isEmpty(),"one inventory");
        outside.setBlockAndUpdate(target.south(2),Blocks.IRON_BLOCK.defaultBlockState());
        check(!captain.containerMenu.stillValid(captain),"exterior obstruction");
        captain.closeContainer();
        outside.removeBlock(target.south(2),false);
        inner.removeBlock(pane,false);

        var left=s.plot.above();
        var right=left.east();
        var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
        inner.setBlock(left,chest.setValue(ChestBlock.TYPE,ChestType.LEFT),VesselTransfer.FLAGS);
        check(VesselTransfer.chestMate(inner,left,inner.getBlockState(left),s.min(),s.max())==null,"dangling half");
        inner.setBlock(right,chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),VesselTransfer.FLAGS);
        check(VesselTransfer.chestMate(inner,left,inner.getBlockState(left),s.min(),left)==null,"split volume");
        check(Vessels.show(outside,s,Vessels.read(inner,s)),"refresh double chest");
        aim(captain,CORE.above(),4);
        aim(guest,CORE.east().above(),4);
        check(CabinCargo.open(captain,s,null)&&captain.containerMenu.stillValid(captain)
                &&captain.containerMenu.slots.size()==90&&!CabinCargo.open(guest,s,null),"two halves one menu");
        s.view.sampleLids(inner,s.plot);
        var signals=s.view.getEntityData().get(VesselView.WORKING);
        check(signals.getLongArray("open").length==2&&signals.getAllKeys().size()==1,"public hinges only");
        aim(captain,CORE.above(),7);
        check(!captain.containerMenu.stillValid(captain),"moving out of reach");
        captain.closeContainer();
        s.view.sampleLids(inner,s.plot);
        check(!s.view.getEntityData().get(VesselView.WORKING).contains("open"),"stale lid");
        inner.removeBlock(left,false);
        inner.removeBlock(right,false);
        check(Vessels.show(outside,s,Vessels.read(inner,s)),"refresh after window");
        System.out.println("VESSEL WINDOW PASS reach, obstruction, exclusive real slots, revocation, paired chest, public lids");
    }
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
            window(l,inner,Vessels.log(server).ships.get(id));
            check(Vessels.enter(captain,id)&&Vessels.enter(guest,id),"two players boarding");
            var plot=Vessels.plot(server,id);
            check(!Vessels.allowed(guest,plot.east(),true)&&Vessels.allowed(guest,plot.west(),false),"guest permissions");
            check(!Vessels.control(guest,id,Vec3.ZERO,Vec3.ZERO,false),"guest stole helm");
            check(!Vessels.allowed(captain,plot,true)&&!Vessels.allowed(captain,plot.east(8),true),"core or bounds editable");
            var pane=plot.west().south();
            var before=guest.position();
            inner.setBlockAndUpdate(pane,Blocks.GLASS.defaultBlockState());
            aim(guest,plot.west(),4);
            check(CabinCargo.open(guest,Vessels.aboard(guest),pane)
                    &&!Vessels.allowed(captain,plot.west(),false),"inside window and local lock");
            guest.closeContainer();
            inner.removeBlock(pane,false);
            guest.setPos(before);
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
