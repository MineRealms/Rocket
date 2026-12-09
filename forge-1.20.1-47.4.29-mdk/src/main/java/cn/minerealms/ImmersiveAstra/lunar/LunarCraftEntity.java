package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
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
    private boolean descentDetached,sampled,free;
    private double groundY=80,landingX,landingZ;
    private Vec3 cabin=new Vec3(0,.75,-.35),input=Vec3.ZERO,interpolation=Vec3.ZERO;
    private int interpolationSteps;
    private String failure="";
    private List<CompletableFuture<?>> preparation=List.of();
    public LunarCraftEntity(EntityType<? extends LunarCraftEntity> type,Level level){super(type,level);noPhysics=true;noCulling=true;setNoGravity(true);}
    @Override protected void defineSynchedData(){entityData.define(STATE,new CompoundTag());}
    public void initialize(UUID station,UUID owner,Vec3 berth){this.station=station;this.owner=owner;setPos(berth);var s=StationData.get(((ServerLevel)level()).getServer()).station(station);landingX=(s.slot%64)*512;landingZ=(s.slot/64)*512;sync();}
    public static LunarCraftEntity forStation(ServerLevel level,UUID station){for(ServerLevel world:level.getServer().getAllLevels())for(Entity e:world.getAllEntities())if(e instanceof LunarCraftEntity c&&Objects.equals(c.station,station))return c;return null;}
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
        if(!(level() instanceof ServerLevel level)||!actor.getUUID().equals(owner))return false;
        var s=StationData.get(level.getServer()).station(station);if(s==null||!s.owns(owner))return false;
        if(action==2&&(phase==Phase.DOCKED||phase==Phase.LANDED)){free=!free;cabin=free?new Vec3(0,0,0):new Vec3(0,.75,-.35);sync();return true;}
        if(action==1&&phase==Phase.DOCKED&&s.orbiting("moon")&&s.status==StationData.Status.READY&&getFirstPassenger()!=null){phase=Phase.DESCENT_BURN;phaseTime=0;seatCabin();prepareMoon(level);sync();return true;}
        if(action==3&&phase==Phase.LANDED&&getFirstPassenger()!=null){
            var stage=LunarEntities.DESCENT_STAGE.get().create(level);if(stage==null)return false;stage.setPos(position());if(!level.addFreshEntity(stage))return false;
            phase=Phase.ASCENT_BURN;phaseTime=0;seatCabin();descentDetached=true;sync();return true;
        }
        if(action==4&&phase==Phase.LANDED&&!sampled&&actor.distanceToSqr(this)<100){
            BlockPos surface=BlockPos.containing(landingX,groundY-1,landingZ);if(level.getBlockState(surface).isAir())return false;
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
    private void seatCabin(){free=false;cabin=new Vec3(0,.75,-.35);input=Vec3.ZERO;exitTicks=0;lastExit=-100;}
    private static float clamp(float n){return Float.isFinite(n)?Math.max(-1,Math.min(1,n)):0;}
    private void prepareMoon(ServerLevel level){
        var key=StationService.moon(level.getServer());if(key==null){failure="Moon surface unavailable";phase=Phase.FAILED;return;}
        ServerLevel moon=level.getServer().getLevel(key);var c=new net.minecraft.world.level.ChunkPos(BlockPos.containing(landingX,0,landingZ));
        ForgeChunkManager.forceChunk(moon,ExampleMod.MODID,getUUID(),c.x,c.z,true,true);
        List<CompletableFuture<?>> futures=new ArrayList<>();for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)futures.add(moon.getChunkSource().getChunkFuture(c.x+x,c.z+z,ChunkStatus.FULL,true));preparation=futures;
    }
    private boolean burn(double dv){double needed=(1400+propellant)*(1-Math.exp(-dv/(345*9.80665)));if(needed>propellant)return false;propellant-=needed;used+=needed;return true;}
    @Override public void tick(){
        if(isRemoved())return;
        super.tick();if(level().isClientSide){if(interpolationSteps>0)setPos(position().add(interpolation.subtract(position()).scale(1d/interpolationSteps--)));LunarMeshData.collision(this,detached(),false,isCabinFree());return;}
        if(free){cabin=cabin.add(input.scale(.08));cabin=new Vec3(Math.max(-1.4,Math.min(1.75,cabin.x)),0,Math.max(-1.1,Math.min(1.1,cabin.z)));}
        // Controls arrive at 20 Hz; brief network/render stalls must not restart a deliberate hold.
        if(tickCount-lastExit<=10&&safeEgress()){exitTicks++;if(exitTicks>=60&&getFirstPassenger() instanceof ServerPlayer p){Vec3 exit=position().add(2.85,0,0);SpaceTransit.authorized(p::stopRiding);p.teleportTo(exit.x,exit.y,exit.z);free=false;exitTicks=0;lastExit=-100;}}
        else exitTicks=0;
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
            if(preparation.isEmpty())prepareMoon(level);if(preparation.stream().anyMatch(f->!f.isDone()||f.isCompletedExceptionally())){phaseTime=0;return false;}
            if(!burn(1850*dt/30)){phase=Phase.FAILED;failure="Descent fuel exhausted";return false;}
            if(phaseTime>=30){ServerLevel moon=level.getServer().getLevel(StationService.moon(level.getServer()));groundY=moon.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,(int)landingX,(int)landingZ);phase=Phase.DESCENDING;phaseTime=0;
                Entity next=SpaceTransit.move(this,moon,new Vec3(landingX,8000,landingZ));if(next instanceof LunarCraftEntity r){r.transfers++;r.sync();}return false;}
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
                phase=Phase.APPROACH;phaseTime=0;Entity next=SpaceTransit.move(this,host,arrival);if(next instanceof LunarCraftEntity r){r.transfers++;r.sync();}return false;}
        }else if(phase==Phase.APPROACH){Vec3 target=s.berth().add(12,0,0),delta=target.subtract(position());if(delta.length()<.2){setPos(target);phase=Phase.DOCKED;}else setPos(position().add(delta.normalize().scale(Math.min(delta.length(),dt*5))));}
        return true;
    }

    private void keepApproach(ServerLevel level, ChunkPos chunk) {
        // Keep the next chunk entity-ticking before the lander crosses into it.
        level.getChunkSource().addRegionTicket(APPROACH_TICKET, chunk, 3, getUUID());
        // Region tickets load chunks without resetting the empty-dimension entity tick timeout.
        level.resetEmptyTime();
    }
    @Override public InteractionResult interact(Player player,InteractionHand hand){if(!level().isClientSide&&player.getUUID().equals(owner)&&(phase==Phase.DOCKED||phase==Phase.LANDED)){if(player.isShiftKeyDown())action(player,4);else if(player.startRiding(this,true)){seatCabin();sync();}}return InteractionResult.sidedSuccess(level().isClientSide);}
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
