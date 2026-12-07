var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if(server==null||!System.getProperty("user.dir").replace('\\','/').endsWith("/.local-cache/gcyr-client"))throw new IllegalStateException("Isolated profile required");
String action=String.valueOf(args[0]);
var front=net.minecraft.core.Direction.valueOf(String.valueOf(args[1]));
if(front==net.minecraft.core.Direction.UP||front==net.minecraft.core.Direction.DOWN)throw new IllegalArgumentException("Horizontal only");
var answer=new java.util.concurrent.CompletableFuture<String>();
Runnable task=()->{try {
 var level=server.overworld();var player=server.getPlayerList().getPlayers().get(0);
 var anchor=new net.minecraft.core.BlockPos(front==net.minecraft.core.Direction.WEST?1331:1031,206,front==net.minecraft.core.Direction.SOUTH?1300:1000);
 var right=front.getClockWise();var back=front.getOpposite();
 java.util.function.Function<cn.minerealms.ImmersiveAstra.launch.FoundationLayout.Cell,net.minecraft.core.BlockPos> position=cell->anchor.relative(right,cell.x()-31).above(cell.y()-6).relative(back,cell.z());
 if(action.equals("prepare")) {
  var center=anchor.relative(right,1).relative(back,28).relative(front,90);
  player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);player.teleportTo(level,center.getX(),268,center.getZ(),front.toYRot()+180,6);player.getAbilities().flying=true;player.onUpdateAbilities();
  answer.complete("{\"prepared\":true}");return;
 }
 for(var cell:cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells())if(level.getChunkSource().getChunkNow(position.apply(cell).getX()>>4,position.apply(cell).getZ()>>4)==null){
  var result=new com.google.gson.JsonObject();result.addProperty("pending",true);
  var casing=position.apply(new cn.minerealms.ImmersiveAstra.launch.FoundationLayout.Cell(0,7,0,'C'));
  result.addProperty("casingHidden",cn.minerealms.ImmersiveAstra.launch.SiteMasks.hidden(level,casing,com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get().m_49966_()));
  var feet=new net.minecraft.world.phys.Vec3(anchor.getX()+.5+right.getStepX()*22.1+back.getStepX()*29.5,208.55,anchor.getZ()+.5+right.getStepZ()*22.1+back.getStepZ()*29.5);
  result.addProperty("liftSupport",cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.supported(level,player,feet,1));
  answer.complete(result.toString());return;
 }
 var machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,anchor);
 if(action.equals("build")&&machine==null) {
  for(var cell:cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells())if(!level.m_46859_(position.apply(cell)))throw new IllegalStateException("Occupied orientation test cell "+position.apply(cell));
  for(var cell:cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells()) {
   if(cell.symbol()=='S')continue;
   net.minecraft.world.level.block.Block block;
   switch(cell.symbol()) {
    case 'E':block=com.gregtechceu.gtceu.common.data.GTMachines.ENERGY_INPUT_HATCH[4].getBlock();break;
    case 'I':block=com.gregtechceu.gtceu.common.data.GTMachines.ITEM_IMPORT_BUS[4].getBlock();break;
    case 'F':block=com.gregtechceu.gtceu.common.data.GTMachines.FLUID_IMPORT_HATCH[4].getBlock();break;
    case 'O':block=com.gregtechceu.gtceu.common.data.GTMachines.ITEM_EXPORT_BUS[4].getBlock();break;
    case 'D':block=com.gregtechceu.gtceu.common.data.GTMachines.FLUID_EXPORT_HATCH[4].getBlock();break;
    default:block=com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get();
   }
   level.setBlockAndUpdate(position.apply(cell),block.m_49966_());
  }
  level.setBlockAndUpdate(anchor,cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration.LAUNCH_COMPLEX.getBlock().m_49966_());
  machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,anchor);machine.setFrontFacing(front);
  for(var cell:cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells())if(cell.port())com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,position.apply(cell)).setFrontFacing(front);
 }
 var site=(cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine)machine;
 if(action.equals("retry")&&site!=null)site.setFrontFacing(front);
 if(site==null){answer.complete("{\"pending\":true}");return;}
 var result=new com.google.gson.JsonObject();result.addProperty("facing",front.name());result.addProperty("formed",site.foundationReady());result.addProperty("commissioned",site.commissioned());result.addProperty("ports",site.getParts().size());
 if(site.pad()!=null&&site.commissioned()) {
  var pad=site.pad();var feet=pad.local(new net.minecraft.world.phys.Vec3(21.6,pad.elevatorY()+.3,2));
  result.addProperty("liftSupport",cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.supported(level,player,feet,1));
  var empty=pad.local(new net.minecraft.world.phys.Vec3(21.6,25,2));
  result.addProperty("openShaft",cn.minerealms.ImmersiveAstra.launch.physics.LaunchCollisions.clearSpace(level,player,new net.minecraft.world.phys.AABB(empty,empty.m_82520_(.5,1.8,.5))));
  var casing=position.apply(new cn.minerealms.ImmersiveAstra.launch.FoundationLayout.Cell(0,7,0,'C'));
  result.addProperty("casingHidden",cn.minerealms.ImmersiveAstra.launch.SiteMasks.hidden(level,casing,level.getBlockState(casing)));
  result.addProperty("portVisible",!cn.minerealms.ImmersiveAstra.launch.SiteMasks.hidden(level,anchor,level.getBlockState(anchor)));
 }
 answer.complete(result.toString());
}catch(Throwable error){error.printStackTrace();answer.completeExceptionally(error);}};
if(server.isSameThread())task.run();else server.execute(task);
return answer.get(45,java.util.concurrent.TimeUnit.SECONDS);
