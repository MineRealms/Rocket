package cn.minerealms.ImmersiveAstra.belt.salvage;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.*;
import cn.minerealms.ImmersiveAstra.belt.vessel.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.station.*;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.IEventBus;

public final class SalvagePlatform {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(Registries.BLOCK,"immersiveastra");
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(Registries.ENTITY_TYPE,"immersiveastra");
    public static final Supplier<Block> CLAMP=BLOCKS.register("salvage_clamp",()->new Block(Block.Properties.of()
            .strength(4,12).sound(SoundType.METAL).lightLevel(s->7).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    static final Supplier<EntityType<MovingHull>> TYPE=ENTITIES.register("moving_hull",()->EntityType.Builder
            .of(MovingHull::new,MobCategory.MISC).sized(5,4).clientTrackingRange(8).updateInterval(2).fireImmune().build("immersiveastra:moving_hull"));
    static final IEventBus EVENTS=net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
    public static void register(IEventBus bus){
        BLOCKS.register(bus);ENTITIES.register(bus);
        cn.minerealms.ImmersiveAstra.docking.DockContent.register(Astra.BLOCKS::register, Astra.ITEMS::register);
        cn.minerealms.ImmersiveAstra.belt.vessel.VesselHooks.register(bus);
        VesselViews.register(bus);
        EVENTS.addListener((RegisterCommandsEvent e)->Vessels.commands(e.getDispatcher()));
        EVENTS.addListener((ServerStoppedEvent e)->Vessels.stop(e.getServer()));
        EVENTS.addListener((net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e)->{
            if(e.getEntity() instanceof ServerPlayer p&&!Vessels.allowed(p,e.getPos(),false))e.setCanceled(true);
        });
        EVENTS.addListener((BlockEvent.BreakEvent e)->{
            // A cabin operator can issue a virtual terrain edit in the belt. Check the event's world.
            if(e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel world
                    && world.dimension().equals(Vessels.WORLD)
                    && (p.serverLevel()!=world || !Vessels.allowed(p,e.getPos(),true)))e.setCanceled(true);
        });
        EVENTS.addListener((BlockEvent.EntityPlaceEvent e)->{
            if(!(e.getLevel() instanceof ServerLevel l))return;
            if(!Vessels.place(l,e.getEntity(),e.getPos())||e instanceof BlockEvent.EntityMultiPlaceEvent multi
                    &&multi.getReplacedBlockSnapshots().stream().anyMatch(t->!Vessels.place(l,e.getEntity(),t.getPos())))e.setCanceled(true);
        });
        EVENTS.addListener((net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e)->{
            if(e.getLevel() instanceof ServerLevel l&&l.dimension().equals(Vessels.WORLD))
                e.getAffectedBlocks().removeIf(t->!Vessels.validEdit(l,t));
        });
        EVENTS.addListener((net.neoforged.neoforge.event.level.PistonEvent.Pre e)->{
            if(!(e.getLevel() instanceof ServerLevel l)||!l.dimension().equals(Vessels.WORLD))return;
            var v=e.getStructureHelper();
            if(!Vessels.validEdit(l,e.getFaceOffsetPos())||v.resolve()&&v.getToPush().stream().anyMatch(t->
                    !Vessels.validEdit(l,t)||!Vessels.validEdit(l,t.relative(v.getPushDirection()))))e.setCanceled(true);
        });
        EVENTS.addListener((RegisterCommandsEvent e)->Salvage.commands(e.getDispatcher()));
        EVENTS.addListener((ServerStoppedEvent e)->SalvageBook.stop(e.getServer()));
        EVENTS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->{Salvage.tick(e.getServer());Vessels.tick(e.getServer());});
        EVENTS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e)->{
            if(e.getEntity() instanceof ServerPlayer user&&user.level().getBlockState(e.getPos()).is(Blocks.BARREL)
                    &&!Salvage.mayBreak(user,e.getPos())){
                e.setCanceled(true);return;
            }
            if(e.getUseBlock()!=net.neoforged.neoforge.common.util.TriState.FALSE&&e.getEntity() instanceof ServerPlayer p&&Salvage.shortcut(p,e.getPos(),e.getHand())){
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
            }
        });
        EVENTS.addListener((net.neoforged.neoforge.event.level.PistonEvent.Pre e)->{
            if(!(e.getLevel() instanceof ServerLevel l))return;
            var b=SalvageBook.BOOKS.get(l.getServer());
            if(b==null||b.rows.isEmpty())return;
            if(Salvage.mechanicalConflict(l,e.getFaceOffsetPos())){e.setCanceled(true);return;}
            var resolver=e.getStructureHelper();
            if(!resolver.resolve())return;
            var d=resolver.getPushDirection();
            if(resolver.getToPush().stream().anyMatch(p->Salvage.mechanicalConflict(l,p)||Salvage.mechanicalConflict(l,p.relative(d)))
                    ||resolver.getToDestroy().stream().anyMatch(p->Salvage.mechanicalConflict(l,p)))e.setCanceled(true);
        });
        EVENTS.addListener((net.neoforged.neoforge.event.level.ExplosionEvent.Detonate e)->{
            if(e.getLevel() instanceof ServerLevel l){
                var b=SalvageBook.BOOKS.get(l.getServer());
                if(b!=null&&!b.rows.isEmpty())e.getAffectedBlocks().removeIf(p->Salvage.mechanicalConflict(l,p));
            }
        });
        EVENTS.addListener((BlockEvent.BreakEvent e)->{
            if(e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel world
                    && !Salvage.mayBreak(world,p,e.getPos()))e.setCanceled(true);
        });
        EVENTS.addListener((BlockEvent.EntityPlaceEvent e)->{
            if(!(e.getLevel() instanceof ServerLevel l))return;
            if(Salvage.obstructs(l,e.getPos())||e instanceof BlockEvent.EntityMultiPlaceEvent multi&&
                    multi.getReplacedBlockSnapshots().stream().anyMatch(s->Salvage.obstructs(l,s.getPos())))e.setCanceled(true);
        });
        EVENTS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (BlockEvent.EntityPlaceEvent e)->{
            if(e.isCanceled() || !(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof ServerPlayer))return;
            if(e instanceof BlockEvent.EntityMultiPlaceEvent multi)
                multi.getReplacedBlockSnapshots().forEach(snapshot->Salvage.markRuinPlacement(level,snapshot.getPos()));
            else Salvage.markRuinPlacement(level,e.getPos());
        });
    }
    public static boolean loaded(String id){return net.neoforged.fml.ModList.get().isLoaded(id);}
    public static boolean flightArea(ServerLevel l,BlockPos source,net.minecraft.world.phys.AABB bounds,java.util.UUID owner){
        if(l.dimension().equals(Expeditions.BELT))return true;
        var site=StationSystems.claimAt(l,source);
        return site!=null&&site.canBuild(owner)&&StationSystems.claimAt(l,BlockPos.containing(bounds.minX,source.getY(),bounds.minZ))==site
            &&StationSystems.claimAt(l,BlockPos.containing(bounds.maxX,source.getY(),bounds.maxZ))==site;
    }
    public static boolean canExit(ServerLevel l,BlockPos source,BlockPos pos,ServerPlayer p){
        if(l.dimension().equals(Expeditions.BELT))return true;
        var site=StationSystems.claimAt(l,source);
        return site!=null&&site.ready()&&site.visit(p.getUUID())&&StationSystems.claimAt(l,pos)==site;
    }
    public static boolean destination(ServerPlayer p){
        return p.level().dimension().equals(Expeditions.BELT)||StationSystems.claimAt(p.serverLevel(),p.blockPosition())!=null;
    }
    public static boolean access(ServerPlayer p,BlockPos pos){
        if(p.level().dimension().equals(Expeditions.BELT))return true;
        var site=StationSystems.claimAt(p.serverLevel(),pos);
        return site!=null&&site==StationSystems.claimAt(p.serverLevel(),p.blockPosition())&&site.canBuild(p.getUUID());
    }
    public static boolean breakAllowed(ServerPlayer p,BlockPos pos,BlockState s){
        return breakAllowed(p.serverLevel(),p,pos,s);
    }
    public static boolean breakAllowed(ServerLevel world,ServerPlayer p,BlockPos pos,BlockState s){
        var e=new BlockEvent.BreakEvent(world,pos,s,p);
        return !EVENTS.post(e).isCanceled();
    }
    public static BlockSnapshot snapshot(ServerLevel l,BlockPos pos,int flags){
        return BlockSnapshot.create(l.dimension(),l,pos,flags);
    }
    public static boolean placeAllowed(ServerPlayer p,BlockSnapshot snap){
        return !net.neoforged.neoforge.event.EventHooks.onBlockPlace(p,snap,Direction.UP);
    }
    public static CompoundTag capture(BlockEntity be,ServerLevel l){
        return be.saveWithFullMetadata(l.registryAccess());
    }
    public static void apply(BlockEntity be,CompoundTag saved,ServerLevel l){
        var tag=saved.copy();
        var pos=be.getBlockPos();
        tag.putInt("x",pos.getX());tag.putInt("y",pos.getY());tag.putInt("z",pos.getZ());
        be.loadWithComponents(tag,l.registryAccess());
        be.setChanged();
    }
    static CompoundTag save(BarrelBlockEntity barrel,ServerLevel l){
        var t=barrel.saveWithFullMetadata(l.registryAccess());
        t.remove("x");t.remove("y");t.remove("z");return CargoMetadata.portable(t);
    }
    static void load(BarrelBlockEntity barrel,CompoundTag tag,ServerLevel l){
        long grace=barrel.getPersistentData().getLong(CargoMetadata.GRACE);
        CargoMetadata.portable(tag);
        var at=barrel.getBlockPos();
        tag.putInt("x",at.getX());tag.putInt("y",at.getY());tag.putInt("z",at.getZ());
        barrel.loadWithComponents(tag,l.registryAccess());
        if(grace>0)barrel.getPersistentData().putLong(CargoMetadata.GRACE,grace);
    }
    static boolean matches(BarrelBlockEntity barrel,CompoundTag t,ServerLevel l){return save(barrel,l).equals(CargoMetadata.portable(t.copy()));}
}
