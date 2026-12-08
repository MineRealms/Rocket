net.minecraft.server.MinecraftServer server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if(server==null||!System.getProperty("user.dir").replace('\\','/').endsWith("/.local-cache/gcyr-client"))throw new IllegalStateException("Isolated GCYR profile required");
String action=args.length==0?"status":String.valueOf(args[0]);
java.util.concurrent.CompletableFuture<String> answer=new java.util.concurrent.CompletableFuture<>();
Runnable operation=()->{
 try {
  net.minecraft.server.level.ServerLevel level=server.overworld();
  net.minecraft.server.level.ServerPlayer player=server.getPlayerList().getPlayers().get(0);
  net.minecraft.core.BlockPos anchor=new net.minecraft.core.BlockPos(31,206,0);
  Object machine=com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,anchor);
  if(!(machine instanceof cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine))throw new IllegalStateException("Missing test foundation");
  cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine site=(cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine)machine;
  cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity pad=site.pad();
  cn.minerealms.ImmersiveAstra.rocket.RocketEntity rocket=site.rocket();
  if(action.equals("seed")) {
   var bus=(com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(25,206,0));
   if(bus.getInventory().getStackInSlot(1).m_41619_())bus.getInventory().insertItemInternal(1,new net.minecraft.world.item.ItemStack(cn.minerealms.ImmersiveAstra.ExampleMod.LAUNCH_VEHICLE_KIT.get()),false);
   for(int x:new int[]{27,29}) {
    var hatch=(com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(x,206,0));
    var fluid=net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(new net.minecraft.resources.ResourceLocation("gtceu",x==27?"rocket_fuel":"liquid_oxygen"));
    hatch.tank.fillInternal(new net.minecraftforge.fluids.FluidStack(fluid,32000),net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
   }
   var power=(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(33,206,0));
   power.energyContainer.changeEnergy(4_000_000);
  }
  if(action.equals("assemble"))site.action(1);
  if(action.equals("load"))site.action(2);
  if(action.equals("power")) {
   var power=(com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(33,206,0));
   com.gregtechceu.gtceu.api.machine.TickableSubscription[] subscription=new com.gregtechceu.gtceu.api.machine.TickableSubscription[1];
   subscription[0]=power.subscribeServerTick(()->{if(site.rocket()==null||site.rocket().groundLoaded())subscription[0].unsubscribe();else power.energyContainer.changeEnergy(65536);});
  }
  if(action.equals("hold"))site.action(3);
  if(action.equals("launch"))site.action(4);
  if(action.equals("deorbit")&&rocket!=null)rocket.deorbit();
  if(action.equals("survival"))player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
  if(action.equals("creative"))player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
  if(action.equals("seat")&&rocket!=null)rocket.seat();
  if(action.equals("damage-watch")) {
   Object watcher=new Object(){@net.minecraftforge.eventbus.api.SubscribeEvent public void hurt(net.minecraftforge.event.entity.living.LivingHurtEvent event){
    if(event.getEntity()!=player)return;
    System.setProperty("immersiveastra.launch.damage",event.getSource().toString()+" amount="+event.getAmount());
    player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(this);
   }};
   net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(watcher);
  }
  if(action.equals("cabin-check")) {
   if(rocket==null||player.getVehicle()!=rocket)throw new IllegalStateException("Boarded vehicle required");
   player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
   float before=player.getHealth();
   argent_matter.gcyr.common.entity.data.EntityOxygenSystem.oxygenTick(player,(net.minecraft.server.level.ServerLevel)player.level());
   argent_matter.gcyr.common.entity.data.EntityTemperatureSystem.temperatureTick(player,(net.minecraft.server.level.ServerLevel)player.level());
   if(player.getHealth()<before)throw new IllegalStateException("Sealed crew exposed to environment");
   var pig=net.minecraft.world.entity.EntityType.PIG.m_20615_(player.level());pig.setPos(player.getX(),player.getY(),player.getZ());
   float outside=pig.getHealth();argent_matter.gcyr.common.entity.data.EntityOxygenSystem.oxygenTick(pig,(net.minecraft.server.level.ServerLevel)player.level());
   argent_matter.gcyr.common.entity.data.EntityTemperatureSystem.temperatureTick(pig,(net.minecraft.server.level.ServerLevel)player.level());
   if(pig.getHealth()>=outside)throw new IllegalStateException("Exposure comparison did not damage unprotected entity");
  }
  if(action.equals("lift-up"))site.action(5);
  if(action.equals("lift-down"))site.action(6);
  if(action.equals("bridge"))site.action(7);
  if(action.equals("recover"))site.action(8);
  if(action.equals("retire")) {if(rocket!=null&&rocket.getPassengers().size()==0)rocket.discard();}
  if(action.equals("gcyr-target")) {
   if(rocket==null)throw new IllegalStateException("No rocket");
   var planet=argent_matter.gcyr.data.loader.PlanetData.getPlanetFromLevel(level.dimension()).orElseThrow();
   var chip=new net.minecraft.world.item.ItemStack(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("gcyr:id_chip")));
   chip.m_41784_().putString("gcyr:current_planet",planet.orbitDimension().location().toString());
   var bus=(com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(25,206,0));
   if(!bus.getInventory().insertItemInternal(2,chip,false).m_41619_())throw new IllegalStateException("Target chip slot occupied");
   site.action(2);
  }
  if(action.equals("hatch-interact")) {
   var hatch=level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.rocket.RocketHatchEntity.class,rocket.getBoundingBoxForCulling()).stream().findFirst().orElseThrow();
   hatch.interact(player,net.minecraft.world.InteractionHand.MAIN_HAND);
  }
  if(action.equals("lift-panel")) {
   var panel=level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.rocket.SiteControlEntity.class,pad.getBoundingBoxForCulling()).stream().filter(c->c.siteId().equals(site.siteId())&&c.station()==2).findFirst().orElseThrow();
   panel.interact(player,net.minecraft.world.InteractionHand.MAIN_HAND);
  }
  if(action.equals("view")) {
   player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
   player.teleportTo(level,110,268,-90,35,0);player.getAbilities().flying=true;player.onUpdateAbilities();player.setNoGravity(false);level.setDayTime(6000);level.setWeatherParameters(6000,0,false,false);
  }
  if(action.equals("lower")||action.equals("upper")||action.equals("ready")) {
   if(pad==null)throw new IllegalStateException("No pad");
   boolean lower=!action.equals("upper");
   var position=pad.local(new net.minecraft.world.phys.Vec3(lower?21.6:19.2,lower?pad.elevatorY()+.2:119.5,2));
   player.teleportTo(level,position.x,position.y,position.z,action.equals("ready")?-106:90,action.equals("ready")?19:0);player.getAbilities().flying=false;player.onUpdateAbilities();player.setNoGravity(false);player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
   if(action.equals("ready")){level.setDayTime(6000);level.setWeatherParameters(24000,0,false,false);}
  }
  if(action.equals("board")||action.equals("at-hatch")) {
   if(rocket==null)throw new IllegalStateException("No rocket");
   var p=rocket.localToWorld(cn.minerealms.ImmersiveAstra.rocket.RocketEntity.HATCH);
   player.teleportTo(level,p.x,p.y+.15,p.z,90,0);if(action.equals("board"))rocket.board(player);
  }
  if(action.equals("shift"))player.stopRiding();
  if(action.equals("exit-hatch")) {
   if(rocket==null||player.getVehicle()!=rocket)throw new IllegalStateException("Boarded vehicle required");
   if(!rocket.isCabinFree())rocket.toggleCabin();
   player.getAbilities().flying=false;player.onUpdateAbilities();
   var field=rocket.getClass().getDeclaredField("cabinPosition");field.setAccessible(true);field.set(rocket,new net.minecraft.world.phys.Vec3(2.3,-1.95,.85));
  }
  if(action.equals("break"))level.removeBlock(new net.minecraft.core.BlockPos(0,207,0),false);
  if(action.equals("restore"))level.setBlockAndUpdate(new net.minecraft.core.BlockPos(0,207,0),com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get().m_49966_());
  com.google.gson.JsonObject result=new com.google.gson.JsonObject();
  result.addProperty("formed",site.foundationReady());result.addProperty("commissioned",site.commissioned());result.addProperty("revision",site.structureRevision());
  result.addProperty("player",player.position().toString());result.addProperty("ground",player.onGround());result.addProperty("vehicle",String.valueOf(player.getVehicle()));
  result.addProperty("flying",player.getAbilities().flying);result.addProperty("gravity",player.isNoGravity());result.addProperty("velocity",player.getDeltaMovement().toString());
  result.addProperty("health",player.getHealth());result.addProperty("maxHealth",player.getMaxHealth());result.addProperty("air",player.getAirSupply());result.addProperty("serverTickMs",server.getAverageTickTime());
  result.addProperty("damageProbe",System.getProperty("immersiveastra.launch.damage",""));
  net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getInstance();
  result.addProperty("clientPosition",mc.player.position().toString());result.addProperty("clientFlying",mc.player.getAbilities().flying);result.addProperty("clientScreen",String.valueOf(mc.screen));
  for(String fieldName:new String[]{"status","loading","pendingLaunch","fuelMb","oxidizerMb","energyEu","cargoStacks","destination"}) {
   var field=site.getClass().getDeclaredField(fieldName);field.setAccessible(true);result.addProperty(fieldName,String.valueOf(field.get(site)));
  }
  if(pad!=null) { result.addProperty("pad",pad.position().toString());result.addProperty("active",pad.active());result.addProperty("lift",pad.elevatorY());result.addProperty("bridge",pad.bridge());result.addProperty("release",pad.releaseRender(1)); }
  if(rocket!=null) { result.addProperty("phase",rocket.phase().name());result.addProperty("parts",rocket.parts());result.addProperty("fuel",rocket.loadedFuel());result.addProperty("oxidizer",rocket.loadedOxidizer());result.addProperty("energy",rocket.loadedEnergy());result.addProperty("rocket",rocket.position().toString()); }
  if(rocket!=null) { result.addProperty("dimension",rocket.level().dimension().location().toString());result.addProperty("rocketId",rocket.getUUID().toString());result.addProperty("flightId",rocket.flightId().toString());result.addProperty("phaseTicks",rocket.telemetry().getInt("PhaseTicks")); }
  if(rocket!=null) { result.addProperty("cargo",rocket.cargo().serializeNBT().toString());result.addProperty("transfer",cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.status(player)); }
  if(rocket!=null) { result.addProperty("exitStatus",rocket.telemetry().getString("ExitStatus"));result.addProperty("exitTicks",rocket.telemetry().getInt("ExitTicks"));result.addProperty("cabinFree",rocket.isCabinFree()); }
  if(rocket!=null) { result.addProperty("cabin",rocket.cabinPosition().toString());result.addProperty("throttle",rocket.engineThrottle(1)); }
  if(rocket!=null) { for(String name:new String[]{"driver","lastInputTick"}){var field=rocket.getClass().getDeclaredField(name);field.setAccessible(true);result.addProperty(name,String.valueOf(field.get(rocket)));}result.addProperty("rocketTick",rocket.f_19797_);result.addProperty("playerId",player.getUUID().toString()); }
  var output=(com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(35,206,0));
  if(output!=null){com.google.gson.JsonArray items=new com.google.gson.JsonArray();for(int slot=0;slot<output.getInventory().getSlots();slot++)if(!output.getInventory().getStackInSlot(slot).m_41619_())items.add(output.getInventory().getStackInSlot(slot).toString());result.add("output",items);}
  com.google.gson.JsonObject fits=new com.google.gson.JsonObject();
  for(var meta:cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.all())if(meta.collision())fits.addProperty(meta.part(),cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.boxes(level,meta.part()).size());
  result.add("fits",fits);answer.complete(result.toString());
 }catch(Throwable error){answer.completeExceptionally(error);}
};
if(server.isSameThread())operation.run();else server.execute(operation);
return answer.get(45,java.util.concurrent.TimeUnit.SECONDS);
