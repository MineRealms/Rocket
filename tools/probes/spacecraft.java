net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if (s == null) return "no integrated server";
String action = args.length == 0 ? "state" : String.valueOf(args[0]);
java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
Runnable task = () -> {
    try {
        net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().get(0);
        com.example.examplemod.rocket.RocketEntity r = p.getVehicle() instanceof com.example.examplemod.rocket.RocketEntity craft ? craft : null;
        if (action.equals("setup")) {
            if (r != null) {
                com.example.examplemod.network.RocketNetwork.confirmEgress(p,r.flightId());
                com.example.examplemod.rocket.RocketEvents.withAuthorizedDismount(r,p::stopRiding);
            }
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            p.teleportTo(s.overworld(),128,120,128,180,0);
            s.overworld().setDayTime(6000);
            s.overworld().setWeatherParameters(6000,0,false,false);
            var source = p.createCommandSourceStack().withPermission(4);
            r=null;
            for(net.minecraft.world.entity.Entity entity:s.overworld().getAllEntities()) {
                if(entity instanceof com.example.examplemod.rocket.RocketEntity candidate && candidate.phase()==com.example.examplemod.rocket.MissionPhase.PAD && candidate.driverId()==null && Math.abs(candidate.getX()-152)<1 && Math.abs(candidate.getY()-241.1)<1)r=candidate;
            }
            if(r==null){
                s.getCommands().performPrefixedCommand(source,"rocket site");
                for(net.minecraft.world.entity.Entity entity:s.overworld().getAllEntities())if(entity instanceof com.example.examplemod.rocket.RocketEntity candidate && candidate.phase()==com.example.examplemod.rocket.MissionPhase.PAD && candidate.driverId()==null && Math.abs(candidate.getX()-152)<1 && Math.abs(candidate.getY()-241.1)<1)r=candidate;
            }
            if(r==null || !r.board(p))throw new IllegalStateException("Test pad boarding failed");
            System.setProperty("rocketmod.test.craft",r.getUUID().toString());
        }
        if(r==null && System.getProperty("rocketmod.test.craft")!=null) {
            java.util.UUID id=java.util.UUID.fromString(System.getProperty("rocketmod.test.craft"));
            for(net.minecraft.server.level.ServerLevel level:s.getAllLevels())if(level.getEntity(id) instanceof com.example.examplemod.rocket.RocketEntity craft)r=craft;
        }
        if(r==null) { answer.complete("no craft"); return; }
        if(action.equals("launch"))r.launch();
        if(action.equals("deorbit"))r.deorbit();
        if(action.equals("cabin"))r.toggleCabin();
        if(action.equals("seat"))r.seat();
        if(action.equals("shift"))p.stopRiding();
        if(action.equals("debug-off"))com.example.examplemod.Config.debugElytraSpaceFlight=false;
        if(action.equals("debug-on"))com.example.examplemod.Config.debugElytraSpaceFlight=true;
        if(action.startsWith("test:"))r.testState(action.substring(5));
        if(action.startsWith("ticks:")) {
            var field=com.example.examplemod.rocket.RocketEntity.class.getDeclaredField("phaseTicks");field.setAccessible(true);field.setInt(r,Integer.parseInt(action.substring(6)));
        }
        if(action.equals("hatch")) {
            r.toggleCabin();
            var field=com.example.examplemod.rocket.RocketEntity.class.getDeclaredField("cabinPosition");field.setAccessible(true);field.set(r,new net.minecraft.world.phys.Vec3(2.3,-1.95,.4));
        }
        if(action.equals("sequence-attack"))r.control(p,Integer.MAX_VALUE,3,0,0,0,0,0,0,true);
        com.google.gson.JsonObject j=new com.google.gson.JsonObject();
        j.addProperty("dimension",p.level().dimension().location().toString());
        j.addProperty("rootDimension",r.level().dimension().location().toString());
        j.addProperty("root",r.getUUID().toString());j.addProperty("flight",r.flightId().toString());
        j.addProperty("mounted",p.getVehicle()==r);j.addProperty("phase",r.phase().name());j.addProperty("parts",r.parts());
        j.addProperty("x",r.getX());j.addProperty("y",r.getY());j.addProperty("z",r.getZ());j.addProperty("vy",r.getDeltaMovement().y);
        j.addProperty("playerY",p.getY());j.addProperty("eyeOffset",r.eyePosition().subtract(r.position()).toString());
        j.addProperty("telemetry",r.telemetry().toString());j.addProperty("fuel",r.telemetry().getDouble("Fuel"));
        j.addProperty("phaseTicks",r.telemetry().getInt("PhaseTicks"));j.addProperty("cabinFree",r.isCabinFree());
        j.addProperty("safeOrbit",r.telemetry().getBoolean("SafeOrbit"));j.addProperty("heat",r.telemetry().getDouble("Heat"));
        j.addProperty("exitTicks",r.telemetry().getInt("ExitTicks"));
        j.addProperty("transfer",com.example.examplemod.transition.FlightTransferCoordinator.status(p));
        j.addProperty("leases",com.example.examplemod.transition.FlightTransferCoordinator.leaseCount());
        j.addProperty("serverTickMs",s.getAverageTickTime());
        java.util.List<String> pieces=new java.util.ArrayList<>();
        for(net.minecraft.server.level.ServerLevel level:s.getAllLevels())for(net.minecraft.world.entity.Entity e:level.getAllEntities())
            if(e instanceof com.example.examplemod.rocket.RocketEntity piece && !piece.isPrimaryCraft() && piece.flightId().equals(r.flightId()))pieces.add(piece.parts()+":"+piece.position());
        j.addProperty("debris",pieces.toString());
        answer.complete(j.toString());
    }catch(Throwable error){answer.completeExceptionally(error);}
};
if(s.isSameThread())task.run();else s.execute(task);
return answer.get(30,java.util.concurrent.TimeUnit.SECONDS);
