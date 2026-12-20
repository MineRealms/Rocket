net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if (s == null) return "no integrated server";
String action = args.length == 0 ? "state" : String.valueOf(args[0]);
java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
Runnable task = () -> {
    try {
        net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().get(0);
        cn.minerealms.ImmersiveAstra.rocket.RocketEntity r = p.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity craft ? craft : null;
        if(action.equals("assemblies")){
            com.google.gson.JsonObject result=new com.google.gson.JsonObject();
            com.google.gson.JsonArray entries=new com.google.gson.JsonArray();
            for(net.minecraft.server.level.ServerLevel level:s.getAllLevels())for(net.minecraft.world.entity.Entity entity:level.getAllEntities()){
                if(!(entity instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity)&&!(entity instanceof cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity))continue;
                com.google.gson.JsonObject entry=new com.google.gson.JsonObject();
                entry.addProperty("id",entity.getUUID().toString());entry.addProperty("dimension",level.dimension().location().toString());
                entry.addProperty("position",entity.position().toString());
                entry.addProperty("kind",entity instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity?((cn.minerealms.ImmersiveAstra.rocket.RocketEntity)entity).phase().name():"PAD_MODEL");
                entries.add(entry);
            }
            result.add("loadedAssemblies",entries);answer.complete(result.toString());return;
        }
        if(action.startsWith("prepare-setup:")){
            if (r != null) {
                cn.minerealms.ImmersiveAstra.network.RocketNetwork.confirmEgress(p,r.flightId());
                cn.minerealms.ImmersiveAstra.rocket.RocketEvents.withAuthorizedDismount(r,p::stopRiding);
            }
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            s.overworld().setDayTime(6000);
            s.overworld().setWeatherParameters(6000,0,false,false);
            int site=Integer.parseInt(action.substring(14));
            if(site<0||site>=32)throw new IllegalArgumentException("Invalid validation site index");
            double siteX=128+site*256;
            System.setProperty("immersiveastra.test.site",Double.toString(siteX));
            p.teleportTo(s.overworld(),siteX,120,128,180,0);
            answer.complete("{\"preparingSite\":"+site+"}");return;
        }
        if (action.equals("setup")) {
            String prepared=System.getProperty("immersiveastra.test.site");
            if(prepared==null)throw new IllegalStateException("Prepare and load a validation site first");
            double siteX=Double.parseDouble(prepared);
            if(p.level()!=s.overworld()||Math.abs(p.getX()-siteX)>1||Math.abs(p.getZ()-128)>1)throw new IllegalStateException("Validation player moved away from the prepared site");
            for(int cx=((int)siteX-48)>>4;cx<=((int)siteX+80)>>4;cx++)for(int cz=4;cz<=12;cz++){
                if(s.overworld().getChunkSource().getChunkNow(cx,cz)==null){answer.complete("{\"siteReady\":false}");return;}
            }
            r=null;
            boolean occupied=false;
            for(net.minecraft.world.entity.Entity entity:s.overworld().getAllEntities()) {
                if(entity instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity candidate && candidate.phase()==cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD && !candidate.getPassengers().iterator().hasNext() && Math.abs(candidate.getX()-(siteX+24))<1 && Math.abs(candidate.getY()-241.1)<1 && Math.abs(candidate.getZ()-128)<1)r=candidate;
                if(entity instanceof cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity && Math.abs(entity.getX()-(siteX+24))<64 && Math.abs(entity.getZ()-128)<64)occupied=true;
            }
            if(r==null&&occupied){answer.complete("{\"siteOccupied\":true}");return;}
            if(r==null){
                s.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4),"ia op flight site");
                for(net.minecraft.world.entity.Entity entity:s.overworld().getAllEntities())if(entity instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity candidate && candidate.phase()==cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD && !candidate.getPassengers().iterator().hasNext() && Math.abs(candidate.getX()-(siteX+24))<1 && Math.abs(candidate.getY()-241.1)<1)r=candidate;
            }
            if(r==null || !r.board(p))throw new IllegalStateException("Test pad boarding failed");
            System.setProperty("immersiveastra.test.craft",r.getUUID().toString());
        }
        if(r==null && System.getProperty("immersiveastra.test.craft")!=null) {
            java.util.UUID id=java.util.UUID.fromString(System.getProperty("immersiveastra.test.craft"));
            for(net.minecraft.server.level.ServerLevel level:s.getAllLevels())if(level.getEntity(id) instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity craft)r=craft;
        }
        if(r==null) { answer.complete("no craft"); return; }
        if(action.equals("dedupe-current-test-pad")){
            if(!r.getUUID().toString().equals(System.getProperty("immersiveastra.test.craft"))||r.phase()!=cn.minerealms.ImmersiveAstra.rocket.MissionPhase.PAD)throw new IllegalStateException("Not the current validation pad");
            boolean kept=false;
            java.util.List<net.minecraft.world.entity.Entity> duplicates=new java.util.ArrayList<>();
            for(net.minecraft.world.entity.Entity entity:s.overworld().getAllEntities()){
                if(!(entity instanceof cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity)||Math.abs(entity.getX()-r.getX())>.01||Math.abs(entity.getY()-120)>.01||Math.abs(entity.getZ()-r.getZ())>.01)continue;
                if(kept)duplicates.add(entity);else kept=true;
            }
            for(net.minecraft.world.entity.Entity duplicate:duplicates)duplicate.discard();
        }
        if(action.equals("board"))r.board(p);
        if(action.equals("launch"))r.launch();
        if(action.equals("deorbit"))r.deorbit();
        if(action.equals("cabin"))r.toggleCabin();
        if(action.equals("seat"))r.seat();
        if(action.equals("shift"))p.stopRiding();
        if(action.equals("debug-off"))cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight=false;
        if(action.equals("debug-on"))cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight=true;
        if(action.startsWith("test:"))r.testState(action.substring(5));
        if(action.startsWith("ticks:")) {
            var field=cn.minerealms.ImmersiveAstra.rocket.RocketEntity.class.getDeclaredField("phaseTicks");field.setAccessible(true);field.setInt(r,Integer.parseInt(action.substring(6)));
        }
        if(action.equals("hatch")) {
            r.toggleCabin();
            var field=cn.minerealms.ImmersiveAstra.rocket.RocketEntity.class.getDeclaredField("cabinPosition");field.setAccessible(true);field.set(r,new net.minecraft.world.phys.Vec3(2.3,-1.95,.4));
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
        j.addProperty("exitStatus",r.telemetry().getString("ExitStatus"));
        j.addProperty("radarValid",r.telemetry().getBoolean("RadarValid"));j.addProperty("radarAltitude",r.telemetry().getDouble("RadarAltitude"));
        j.addProperty("worldSpeed",r.telemetry().getDouble("WorldSpeed"));j.addProperty("worldVerticalSpeed",r.telemetry().getDouble("WorldVerticalSpeed"));
        j.addProperty("navigationValid",r.telemetry().getBoolean("NavigationValid"));j.addProperty("orbitAvailable",r.telemetry().getBoolean("OrbitAvailable"));
        j.addProperty("transfer",cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.status(p));
        j.addProperty("leases",cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.leaseCount());
        j.addProperty("serverTickMs",s.getAverageTickTime());
        java.util.List<String> pieces=new java.util.ArrayList<>();
        for(net.minecraft.server.level.ServerLevel level:s.getAllLevels())for(net.minecraft.world.entity.Entity e:level.getAllEntities())
            if(e instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity piece && !piece.isPrimaryCraft() && piece.flightId().equals(r.flightId()))pieces.add(piece.parts()+":"+piece.position());
        j.addProperty("debris",pieces.toString());
        answer.complete(j.toString());
    }catch(Throwable error){answer.completeExceptionally(error);}
};
if(s.isSameThread())task.run();else s.execute(task);
return answer.get(30,java.util.concurrent.TimeUnit.SECONDS);
