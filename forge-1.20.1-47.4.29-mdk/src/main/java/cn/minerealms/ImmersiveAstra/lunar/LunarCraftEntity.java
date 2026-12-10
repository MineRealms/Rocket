package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.station.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.network.NetworkHooks;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Vacuum lander with separate descent/ascent budgets and a persistent home station. */
public final class LunarCraftEntity extends Entity {
    public enum Phase { DOCKED, DESCENT_BURN, DESCENDING, LANDED, ASCENT_BURN, ASCENDING, APPROACH, FAILED }
    private static final EntityDataAccessor<CompoundTag> STATE=SynchedEntityData.defineId(LunarCraftEntity.class,EntityDataSerializers.COMPOUND_TAG);
    private static final TicketType<UUID> APPROACH_TICKET =
            TicketType.create("immersiveastra_lander_approach", Comparator.<UUID>naturalOrder(), 40);
    private UUID owner,station;
    private Phase phase=Phase.DOCKED;
    private double altitude=100000,vertical,elapsed,phaseTime,propellant=4563.2,used,energy=200000,oxygen=900;
    private int transfers,exitTicks,lastExit=-100;
    private int preparationWait,transferFailures;
    private boolean descentDetached,sampled,free;
    private double groundY=80,landingX,landingZ;
    private Vec3 cabin=new Vec3(0,.75,-.35),input=Vec3.ZERO,interpolation=Vec3.ZERO;
    private int interpolationSteps;
    private String failure="";
    private List<CompletableFuture<?>> preparation=List.of();
    public LunarCraftEntity(EntityType<? extends LunarCraftEntity> type,Level level){super(type,level);noPhysics=true;noCulling=true;setNoGravity(true);}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void initialize(UUID station,UUID owner,Vec3 berth){this.station=station;this.owner=owner;setPos(berth);var s=StationData.get(((ServerLevel)level()).getServer()).station(station);landingX=(s.slot%64)*512;landingZ=(s.slot/64)*512;sync();}
    public static LunarCraftEntity forStation(ServerLevel level,UUID station){
        var data=StationData.get(level.getServer());
        var home=data.station(station);
        if(home==null)return null;
        for(ServerLevel world:level.getServer().getAllLevels()){
            if(home.lander!=null){
                if(world.getEntity(home.lander) instanceof LunarCraftEntity craft&&craft.belongsTo(home))return craft;
                continue;
            }
            for(Entity entity:world.getAllEntities()){
                if(entity instanceof LunarCraftEntity craft&&craft.belongsTo(home)){
                    home.lander=craft.getUUID();data.setDirty();return craft;
                }
            }
        }
        return null;
    }
    private boolean belongsTo(StationData.Station home){return home.id.equals(station)&&home.owns(owner);}
    @Override public void remove(RemovalReason reason){
        if(reason.shouldDestroy()&&level() instanceof ServerLevel level){
            var data=StationData.get(level.getServer());
            var home=data.station(station);
            if(home!=null&&getUUID().equals(home.lander)){
                home.lander=null;data.setDirty();
            }
        }
        super.remove(reason);
    }
    public UUID stationId(){return station;}
    public UUID owner(){return owner;}
    public Phase phase(){return level().isClientSide?Phase.valueOf(state().getString("Phase")):phase;}
    public CompoundTag state(){CompoundTag t=entityData.get(STATE);if(!t.contains("Phase")){t=t.copy();t.putString("Phase","DOCKED");}return t;}
    public boolean detached(){return level().isClientSide?state().getBoolean("Detached"):descentDetached;}
    public boolean isCabinFree(){return level().isClientSide?state().getBoolean("Free"):free;}
    public boolean habitableCabin(){return oxygen>0&&energy>0&&phase!=Phase.FAILED;}
    public int transfers(){return transfers;}
    public boolean sampled(){return sampled;}
    public double altitude(){return altitude;}
    public double propellantUsed(){return used;}
    public Vec3 renderEye(float partial){return new Vec3(net.minecraft.util.Mth.lerp(partial,xo,getX()),net.minecraft.util.Mth.lerp(partial,yo,getY()),net.minecraft.util.Mth.lerp(partial,zo,getZ())).add(level().isClientSide?new Vec3(state().getDouble("CabinX"),state().getDouble("CabinY")+1.5,state().getDouble("CabinZ")):cabin.add(0,1.5,0));}
    public boolean action(Player actor,int action){
        if(!(level() instanceof ServerLevel level)||actor.level()!=level||!actor.isAlive()||!actor.getUUID().equals(owner))return false;
        var s=StationData.get(level.getServer()).station(station);if(s==null||!belongsTo(s)||s.lander!=null&&!getUUID().equals(s.lander))return false;
        if(action!=4&&actor.getVehicle()!=this)return false;
        if(action==2&&(phase==Phase.LANDED||phase==Phase.DOCKED&&s.travel==StationData.Travel.IDLE)){free=!free;cabin=free?Vec3.ZERO:new Vec3(0,.75,-.35);sync();return true;}
        if(action==1&&phase==Phase.DOCKED&&s.orbiting("moon")&&s.status==StationData.Status.READY){
            if(!prepareMoon(level))return false;
            phase=Phase.DESCENT_BURN;phaseTime=0;preparationWait=0;transferFailures=0;failure="";seatCabin();sync();return true;
        }
        if(action==3&&phase==Phase.LANDED){
            var stage=LunarEntities.DESCENT_STAGE.get().create(level);if(stage==null)return false;stage.setPos(position());if(!level.addFreshEntity(stage))return false;
            phase=Phase.ASCENT_BURN;phaseTime=0;seatCabin();descentDetached=true;sync();return true;
        }
        if(action==4&&phase==Phase.LANDED&&!sampled&&!actor.isPassenger()){
            Vec3 access=surfaceAccess(level,actor);
            if(access==null||actor.distanceToSqr(access)>16||Math.abs(actor.getY()-access.y)>2
                    ||!CapsuleSafety.clearExit(level,actor,actor.position(),true))return false;
            // Unique provenance needs an empty slot; reserve it before creating the world record.
            if(actor.getInventory().getFreeSlot()<0)return false;
            ItemStack stack=LunarResearchData.get(level.getServer()).issue(this,actor.getUUID());if(stack.isEmpty())return false;
            if(!actor.getInventory().add(stack))spawnAtLocation(stack);
            sampled=true;sync();return true;
        }
        return false;
    }
    public void control(ServerPlayer actor,int action,float x,float y,float z,boolean exit){
        if(actor.getVehicle()!=this||!actor.getUUID().equals(owner))return;action(actor,action);
        input=new Vec3(clamp(x),0,clamp(z));if(exit&&safeEgress())lastExit=tickCount;else {exitTicks=0;lastExit=-100;}
    }
    private boolean safeEgress(){return free&&(phase==Phase.LANDED||phase==Phase.DOCKED)&&cabin.distanceTo(new Vec3(1.55,0,0))<1.5;}
    Vec3 surfaceAccess(ServerLevel level,Player player){
        if(phase!=Phase.LANDED||player.level()!=level||!level.dimension().equals(StationService.moon(level.getServer())))return null;
        // The outer leg envelope is 4.425 blocks from the lander center. Start outside it.
        for(int offset:new int[]{0,-2,2}){
            BlockPos column=BlockPos.containing(getX()+5.5,groundY,getZ()+offset);
            if(!level.hasChunkAt(column))continue;
            int height=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            if(Math.abs(height-groundY)>3)continue;
            Vec3 feet=new Vec3(column.getX()+.5,height,column.getZ()+.5);
            if(CapsuleSafety.clearExit(level,player,feet,true))return feet;
        }
        return null;
    }

    boolean useSurface(ServerPlayer player,BlockPos clicked){
        if(!(level() instanceof ServerLevel level)||!player.getUUID().equals(owner)||player.isPassenger())return false;
        Vec3 access=surfaceAccess(level,player);
        if(access==null||player.distanceToSqr(access)>16)return false;
        BlockPos step=BlockPos.containing(access).below();
        if(clicked.distSqr(step)>4||level.getBlockState(clicked).isAir())return false;
        return player.isShiftKeyDown()?action(player,4):board(player);
    }

    private boolean board(Player player){
        if(!(level() instanceof ServerLevel level)||player.level()!=level||!player.isAlive()||player.isSpectator()
                ||!player.getUUID().equals(owner)||player.isPassenger())return false;
        var home=StationData.get(level.getServer()).station(station);
        if(home==null||!home.owns(owner)||phase!=Phase.LANDED&&(phase!=Phase.DOCKED||home.travel!=StationData.Travel.IDLE))return false;
        if(!player.startRiding(this,true))return false;
        seatCabin();sync();return true;
    }

    public boolean boardFromStation(Player player, StationData.Station home) {
        return level() instanceof ServerLevel level && phase == Phase.DOCKED && home.id.equals(station)
                && player.distanceToSqr(Vec3.atCenterOf(home.core())) <= 16
                && StationTemplate.dockTransfer(level, home, player) != null && board(player);
    }

    private Vec3 exitPosition(ServerLevel level,ServerPlayer player){
        if(phase==Phase.LANDED)return surfaceAccess(level,player);
        var home=StationData.get(level.getServer()).station(station);
        if(home==null||!home.owns(player.getUUID())||home.travel!=StationData.Travel.IDLE)return null;
        if (home.stacked()) return StationTemplate.dockTransfer(level, home, player);
        Vec3 exit=position().add(2.85,.2,0);
        return StationTemplate.supportsDockExit(level,home,exit)&&CapsuleSafety.clearExit(level,player,exit,true)?exit:null;
    }
    private void seatCabin(){free=false;cabin=new Vec3(0,.75,-.35);input=Vec3.ZERO;exitTicks=0;lastExit=-100;}
    private static float clamp(float n){return Float.isFinite(n)?Math.max(-1,Math.min(1,n)):0;}
    private boolean prepareMoon(ServerLevel level){
        var key=StationService.moon(level.getServer());
        ServerLevel moon=key==null?null:level.getServer().getLevel(key);
        if(moon==null){failure="Moon surface unavailable";sync();return false;}
        var c=new ChunkPos(BlockPos.containing(landingX,0,landingZ));
        ForgeChunkManager.forceChunk(moon,ExampleMod.MODID,getUUID(),c.x,c.z,true,true);
        List<CompletableFuture<?>> futures=new ArrayList<>();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)
            futures.add(moon.getChunkSource().getChunkFuture(c.x+x,c.z+z,ChunkStatus.FULL,true)
                    .thenAccept(result->result.left().orElseThrow(()->new IllegalStateException("Lunar chunk unavailable"))));
        preparation=futures;return true;
    }
    private void releaseMoon(ServerLevel moon){
        var c=new ChunkPos(BlockPos.containing(landingX,0,landingZ));
        ForgeChunkManager.forceChunk(moon,ExampleMod.MODID,getUUID(),c.x,c.z,false,true);
    }
    private boolean burn(double dv){double needed=(1400+propellant)*(1-Math.exp(-dv/(345*9.80665)));if(needed>propellant)return false;propellant-=needed;used+=needed;return true;}
    @Override public void tick(){
        if(isRemoved())return;
        super.tick();if(level().isClientSide){if(interpolationSteps>0)setPos(position().add(interpolation.subtract(position()).scale(1d/interpolationSteps--)));LunarMeshData.collision(this,detached(),false,isCabinFree());return;}
        if(free){cabin=cabin.add(input.scale(.08));cabin=new Vec3(Math.max(-1.4,Math.min(1.75,cabin.x)),0,Math.max(-1.1,Math.min(1.1,cabin.z)));}
        // Controls arrive at 20 Hz; brief network/render stalls must not restart a deliberate hold.
        if(tickCount-lastExit<=10&&safeEgress()&&getFirstPassenger() instanceof ServerPlayer p){
            if(++exitTicks>=60){
                Vec3 exit=exitPosition((ServerLevel)level(),p);
                if(exit==null){exitTicks=0;p.displayClientMessage(Component.translatable("immersiveastra.lunar.egress.blocked"),true);}
                else{
                    SpaceTransit.authorized(p::stopRiding);p.teleportTo(exit.x,exit.y,exit.z);
                    p.setDeltaMovement(Vec3.ZERO);p.fallDistance=0;seatCabin();sync();
                    if(phase==Phase.LANDED)p.displayClientMessage(Component.translatable("immersiveastra.lunar.surface.access"),true);
                }
            }
        }else exitTicks=0;
        if (phase == Phase.APPROACH) keepApproach((ServerLevel) level(), chunkPosition());
        int steps=Boolean.getBoolean("astra.lunar.fixture")?StationService.verificationSteps:1;
        for(int i=0;i<steps&&!isRemoved();i++)if(!advance(.05))break;
        if(isRemoved())return;
        if(tickCount%5==0)sync();
        LunarMeshData.collision(this,descentDetached,false,free);
    }
    private boolean advance(double dt){
        ServerLevel level=(ServerLevel)level();var s=StationData.get(level.getServer()).station(station);if(s==null)return false;
        energy=Math.max(0,energy-dt*25);if(!getPassengers().isEmpty())oxygen=Math.max(0,oxygen-dt*.02);
        if(phase==Phase.DOCKED||phase==Phase.LANDED||phase==Phase.FAILED)return false;
        if(energy<=0||oxygen<=0){failure="Life support depleted";phase=Phase.FAILED;return false;}
        elapsed+=dt;phaseTime+=dt;
        if(phase==Phase.DESCENT_BURN){
            var moonKey=StationService.moon(level.getServer());
            ServerLevel moon=moonKey==null?null:level.getServer().getLevel(moonKey);
            if(moon==null||preparation.isEmpty()&&!prepareMoon(level)
                    ||preparation.stream().anyMatch(CompletableFuture::isCompletedExceptionally)){
                if(moon!=null)releaseMoon(moon);
                return abortLunarPreparation("Moon landing chunks unavailable",dt);
            }
            if(preparation.stream().anyMatch(f->!f.isDone())){
                if(++preparationWait>600){releaseMoon(moon);return abortLunarPreparation("Moon landing preparation timed out",dt);}
                phaseTime=Math.max(0,phaseTime-dt);return false;
            }
            double burnTime=Math.min(dt,Math.max(0,30-(phaseTime-dt)));
            if(burnTime>0&&!burn(1850*burnTime/30)){phase=Phase.FAILED;failure="Descent fuel exhausted";releaseMoon(moon);return false;}
            if(phaseTime>=30){
                groundY=moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,(int)landingX,(int)landingZ);phase=Phase.DESCENDING;phaseTime=0;
                Entity next=SpaceTransit.move(this,moon,new Vec3(landingX,8000,landingZ));
                if(next instanceof LunarCraftEntity r){r.transfers++;r.sync();}
                else if(++transferFailures>=5){phase=Phase.FAILED;failure="Moon handoff rejected";releaseMoon(moon);}
                else {phase=Phase.DESCENT_BURN;phaseTime=30;}
                return false;
            }
        }else if(phase==Phase.DESCENDING){
            double gravity=4.9048695e12/Math.pow(1737400+altitude,2);double target=-Math.max(2,Math.min(1500,altitude*.08));
            vertical+=Math.max(-gravity,Math.min(8,(target-vertical)*.12))*dt;altitude=Math.max(0,altitude+vertical*dt);
            setPos(landingX,groundY+5+altitude*(8000-groundY-5)/100000,landingZ);
            if(altitude<=0){vertical=0;phase=Phase.LANDED;phaseTime=0;setPos(landingX,groundY+5,landingZ);}
        }else if(phase==Phase.ASCENT_BURN){if(!burn(1900*dt/25)){phase=Phase.FAILED;failure="Ascent fuel exhausted";return false;}if(phaseTime>=25){phase=Phase.ASCENDING;phaseTime=0;}}
        else if(phase==Phase.ASCENDING){
            vertical=Math.min(1300,vertical+10*dt);altitude=Math.min(100000,altitude+vertical*dt);setPos(landingX,groundY+5+altitude*(8000-groundY-5)/100000,landingZ);
            if(altitude>=100000){ServerLevel host=level.getServer().getLevel(StationService.host(level.getServer()));StationService.keep(level.getServer(),s,true);for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)host.getChunk((s.anchor().getX()>>4)+x,(s.anchor().getZ()>>4)+z);
                Vec3 arrival = s.approach();
                keepApproach(host, new ChunkPos(BlockPos.containing(arrival)));
                phase=Phase.APPROACH;phaseTime=0;Entity next=SpaceTransit.move(this,host,arrival);
                if(next instanceof LunarCraftEntity r){releaseMoon(level);r.transfers++;r.sync();}
                else if(++transferFailures>=5){phase=Phase.FAILED;failure="Return handoff rejected";}
                else phase=Phase.ASCENDING;
                return false;}
        }else if(phase==Phase.APPROACH){Vec3 target=s.berth().add(12,0,0),delta=target.subtract(position());if(delta.length()<.2){setPos(target);phase=Phase.DOCKED;}else setPos(position().add(delta.normalize().scale(Math.min(delta.length(),dt*5))));}
        return true;
    }

    private boolean abortLunarPreparation(String reason,double dt){
        phaseTime=Math.max(0,phaseTime-dt);
        phase=phaseTime>0?Phase.FAILED:Phase.DOCKED;
        failure=reason;preparation=List.of();sync();return false;
    }

    private void keepApproach(ServerLevel level, ChunkPos chunk) {
        // Keep the next chunk entity-ticking before the lander crosses into it.
        level.getChunkSource().addRegionTicket(APPROACH_TICKET, chunk, 3, getUUID());
        // Region tickets load chunks without resetting the empty-dimension entity tick timeout.
        level.resetEmptyTime();
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand){
        if(hand!=InteractionHand.MAIN_HAND||!player.getUUID().equals(owner())&&!level().isClientSide)return InteractionResult.PASS;
        if(level().isClientSide)return InteractionResult.SUCCESS;
        return (player.isShiftKeyDown()?action(player,4):board(player))?InteractionResult.CONSUME:InteractionResult.PASS;
    }
    @Override protected boolean canAddPassenger(Entity passenger){return passenger instanceof Player&&passenger.getUUID().equals(owner)&&getPassengers().isEmpty();}
    @Override protected void positionRider(Entity passenger,MoveFunction move){if(hasPassenger(passenger)){var t=state();Vec3 local=level().isClientSide?new Vec3(t.getDouble("CabinX"),t.getDouble("CabinY"),t.getDouble("CabinZ")):cabin;Vec3 p=position().add(local);move.accept(passenger,p.x,p.y,p.z);passenger.fallDistance=0;}}
    @Override public boolean isPickable(){return true;}
    @Override public boolean shouldRiderSit(){return !isCabinFree();}
    @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source){return true;}
    @Override public AABB getBoundingBoxForCulling(){return getBoundingBox().inflate(14);}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){interpolation=new Vec3(x,y,z);interpolationSteps=teleport?1:Math.max(1,Math.min(5,steps));}
    private void sync(){CompoundTag t=new CompoundTag();t.putString("Phase",phase.name());if(station!=null)t.putUUID("Station",station);if(owner!=null)t.putUUID("Owner",owner);t.putDouble("Altitude",altitude);t.putDouble("Propellant",propellant);t.putDouble("Used",used);t.putDouble("Oxygen",oxygen);t.putDouble("Energy",energy);t.putBoolean("Detached",descentDetached);t.putBoolean("Sampled",sampled);t.putBoolean("Free",free);t.putDouble("CabinX",cabin.x);t.putDouble("CabinY",cabin.y);t.putDouble("CabinZ",cabin.z);t.putInt("ExitTicks",exitTicks);t.putString("Failure",failure);entityData.set(STATE,t);}
    @Override protected void addAdditionalSaveData(CompoundTag t){sync();t.merge(state().copy());t.putInt("Schema",1);t.putDouble("Elapsed",elapsed);t.putDouble("PhaseTime",phaseTime);t.putDouble("Vertical",vertical);t.putDouble("GroundY",groundY);t.putDouble("LandingX",landingX);t.putDouble("LandingZ",landingZ);t.putInt("Transfers",transfers);}
    @Override protected void readAdditionalSaveData(CompoundTag t){try{if(t.getInt("Schema")!=1)throw new IllegalArgumentException();phase=Phase.valueOf(t.getString("Phase"));owner=t.getUUID("Owner");station=t.getUUID("Station");altitude=t.getDouble("Altitude");propellant=t.getDouble("Propellant");used=t.getDouble("Used");oxygen=t.getDouble("Oxygen");energy=t.getDouble("Energy");descentDetached=t.getBoolean("Detached");sampled=t.getBoolean("Sampled");free=t.getBoolean("Free");
        cabin=free?Vec3.ZERO:new Vec3(0,.75,-.35);
        if(free&&t.contains("CabinX",99)&&t.contains("CabinY",99)&&t.contains("CabinZ",99)){
            double x=t.getDouble("CabinX"),y=t.getDouble("CabinY"),z=t.getDouble("CabinZ");
            if(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z))cabin=new Vec3(Math.max(-1.4,Math.min(1.75,x)),Math.max(0,Math.min(.75,y)),Math.max(-1.1,Math.min(1.1,z)));
        }
        elapsed=t.getDouble("Elapsed");phaseTime=t.getDouble("PhaseTime");vertical=t.getDouble("Vertical");groundY=t.getDouble("GroundY");landingX=t.getDouble("LandingX");landingZ=t.getDouble("LandingZ");transfers=t.getInt("Transfers");failure=t.getString("Failure");if(!Double.isFinite(altitude+propellant+used+energy+oxygen+elapsed+groundY)||propellant<0||used<0||Math.abs(propellant+used-4563.2)>.1)throw new IllegalArgumentException();}catch(RuntimeException e){phase=Phase.FAILED;failure="Invalid saved lunar state";}sync();}
}
