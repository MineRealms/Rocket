package audit;

import cn.minerealms.ImmersiveAstra.hv.HvVerification;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="immersiveastra")
public final class LaunchAudit {
    private static String last="";
    private static int interrupted;
    private static net.minecraft.core.BlockPos broken;
    private static net.minecraft.world.level.block.state.BlockState original;
    private static java.util.UUID rocketId;
    private static void interruptCountdown(MinecraftServer server,int t) {
        var world=server.overworld();
        var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(world,new net.minecraft.core.BlockPos(40,81,0));
        if (!(machine instanceof cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine pad)) return;
        if (interrupted==0 && pad.status().equals("retracting") && pad.craft()!=null) {
            var rocket=pad.craft();
            rocketId=rocket.getUUID();
            if(pad.action("hold",java.util.UUID.randomUUID())) throw new AssertionError("stranger stopped pad");
            broken=pad.world(0,0,1);
            original=world.getBlockState(broken);
            if(original.isAir()) throw new AssertionError("pad fixture has no frame");
            world.removeBlock(broken,false);
            if(rocket.launch(rocket.owner()))throw new AssertionError("ignited after frame break");
            interrupted=t;
            System.out.println("DOCK_LAUNCH PASS unauthorized hold and broken countdown rejected");
        } else if(interrupted>0 && t==interrupted+70) {
            if(pad.isFormed()||pad.craft()==null||!pad.craft().loaded()||pad.craft().missionId()!=null)
                throw new AssertionError("pad interruption lost stock or launched");
            world.setBlockAndUpdate(broken,original);
            pad.checkPatternWithLock();
            System.out.println("DOCK_LAUNCH PASS 70 ticks disabled without supply loss");
        } else if(interrupted>0 && t>interrupted+70 && pad.isFormed()) {
            if(!rocketId.equals(pad.craft().getUUID())||!pad.action("launch",pad.craft().owner()))
                throw new AssertionError("repaired pad cannot relaunch "+pad.status());
            interrupted=-1;
            System.out.println("DOCK_LAUNCH PASS repaired pad restarts original rocket");
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        String mode=System.getProperty("astra.audit.mode","");
        if (!mode.startsWith("hv") || event.phase!=TickEvent.Phase.END) return;
        MinecraftServer server=event.getServer();
        int t=server.getTickCount();
        if (t<24) return;
        try {
            if(t==24){
                var commands=server.getCommands();
                var source=server.createCommandSourceStack();
                if(mode.equals("hv"))commands.performPrefixedCommand(source,"astra hv fixture");
                commands.performPrefixedCommand(source,"astra hv verify "+(mode.equals("hv")?"start":"resume"));
            }
            if(mode.equals("hv") && interrupted>=0) interruptCountdown(server,t);
            if(t%10!=0)return;
            var read=HvVerification.class.getDeclaredMethod("get",MinecraftServer.class);
            read.setAccessible(true);
            var nbt=((HvVerification)read.invoke(null,server)).save(new CompoundTag());
            String state=nbt.getString("Result")+" "+nbt.getString("Stage");
            if (!last.equals(state))System.out.println("DOCK_HV "+t+" "+state);
            last=state;
            if(t%400==0 && state.contains("MANUFACTURE")) {
                var f=HvVerification.class.getDeclaredField("manufacturing");f.setAccessible(true);
                var fixture=(cn.minerealms.ImmersiveAstra.hv.gt.HvManufacturingFixture)f.get(read.invoke(null,server));
                if(fixture!=null)System.out.println("DOCK_HV supplier "+fixture.audit().get("waiting"));
            }
            if(!state.startsWith("RUNNING")||t>9000){
                System.out.println("DOCK_HV_CHECKS "+nbt.getString("Checks"));
                server.halt(false);
            }
        } catch(Throwable ex){ex.printStackTrace();server.halt(false);}
    }
}
