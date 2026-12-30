package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import java.util.*;

import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.*;

/** One world-thread handoff. Moving a live machine by destroying it runs inventory-drop callbacks. */
final class VesselTransfer {
    // Pack authors can opt portable third-party machines in after testing their save/load cycle.
    private static final net.minecraft.tags.TagKey<Block> PORTABLE=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK,net.minecraft.resources.ResourceLocation.parse("immersiveastra:vessel_portable"));
    static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    final Map<BlockPos,BlockState> cells=new LinkedHashMap<>();
    final Map<BlockPos,CompoundTag> payload=new LinkedHashMap<>();
    final ServerLevel source;
    final BlockPos root;
    private Rotation back=Rotation.NONE;
    private BlockPos atSource(BlockPos key){return root.offset(key.rotate(back));}
    void orient(Direction forward){
        var turn=cn.minerealms.ImmersiveAstra.docking.DockLayout.rotation(forward);
        back=switch(turn){case CLOCKWISE_90->Rotation.COUNTERCLOCKWISE_90;case COUNTERCLOCKWISE_90->Rotation.CLOCKWISE_90;default->turn;};
        var original=new LinkedHashMap<>(cells);cells.clear();
        var tags=new LinkedHashMap<>(payload);payload.clear();
        original.forEach((p,st)->cells.put(p.rotate(turn),st.rotate(turn)));
        tags.forEach((p,t)->payload.put(p.rotate(turn),t));
    }
    private VesselTransfer(ServerLevel source,BlockPos root){this.source=source;this.root=root;}
    static boolean portable(BlockState state,ServerLevel l,BlockPos at){
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(state.getDestroySpeed(l,at)<0||state.is(Blocks.MOVING_PISTON)||state.is(Blocks.PISTON_HEAD)
                ||state.is(Blocks.NETHER_PORTAL)||state.is(Blocks.END_PORTAL)||state.is(Blocks.END_GATEWAY)
                ||state.is(Blocks.RESPAWN_ANCHOR)||state.is(Blocks.TNT)||state.is(Blocks.ENDER_CHEST)
                ||state.getBlock() instanceof BedBlock||state.getBlock() instanceof LiquidBlock)return false;
        if(id.getNamespace().equals("immersiveastra")&&state.hasBlockEntity()
                &&!id.getPath().startsWith("vessel_core_mk"))return false;
        if(state.hasBlockEntity()&&!id.getNamespace().equals("minecraft")&&!state.is(PORTABLE)
                &&!(l.getBlockEntity(at) instanceof com.gregtechceu.gtceu.api.machine.IMachineBlockEntity)
                &&!id.getNamespace().equals("gtceu"))return false;
        return !state.is(SalvagePlatform.CLAMP.get());
    }
    static boolean connected(Set<BlockPos> cells){
        if(cells.isEmpty())return false;
        var start=cells.contains(BlockPos.ZERO)?BlockPos.ZERO:cells.iterator().next();
        var seen=new HashSet<BlockPos>();var open=new ArrayDeque<BlockPos>();
        open.add(start);seen.add(start);
        while(!open.isEmpty()){
            var pos=open.removeFirst();
            for(var d:Direction.values()){
                var other=pos.relative(d);
                if(cells.contains(other)&&seen.add(other))open.addLast(other);
            }
        }
        return seen.size()==cells.size();
    }
    // Adjoining compartments and chunk seams share one plot. Accept only a reciprocal
    // pair wholly inside that plot, never a fallback single inventory from a broken pair.
    static BlockPos chestMate(ServerLevel l,BlockPos at,BlockState state,BlockPos min,BlockPos max) {
        if(!(state.getBlock() instanceof ChestBlock)||!within(at,min,max))return null;
        var type=state.getValue(ChestBlock.TYPE);
        if(type==net.minecraft.world.level.block.state.properties.ChestType.SINGLE)return at;
        var side=ChestBlock.getConnectedDirection(state);
        var other=at.relative(side);
        if(!within(other,min,max)||!l.hasChunkAt(other))return null;
        var peer=l.getBlockState(other);
        return peer.is(state.getBlock())&&peer.getValue(ChestBlock.TYPE)==type.getOpposite()
                &&peer.getValue(ChestBlock.FACING)==state.getValue(ChestBlock.FACING)
                &&other.relative(ChestBlock.getConnectedDirection(peer)).equals(at)?other:null;
    }
    static VesselTransfer scan(ServerLevel l,ServerPlayer p,BlockPos core,BlockPos min,BlockPos max,boolean lifting){
        var paired=!lifting&&l.dimension().equals(Vessels.WORLD)?Vessels.log(p.server).reserved(core):null;
        if(paired!=null&&(!paired.paired()||paired.phase!=Phase.LIVE&&paired.phase!=Phase.WRECK))paired=null;
        if((paired==null&&!l.getBlockState(core).is(Blocks.LODESTONE))||!VesselMachines.containsStructures(l,min,max))return null;
        var job=new VesselTransfer(l,core);
        for(var pos:BlockPos.betweenClosed(min,max)){
            if(!l.hasChunkAt(pos)||!l.isInWorldBounds(pos))return null;
            var at=pos.immutable();var state=l.getBlockState(at);
            if(state.isAir())continue;
            if(job.cells.size()>=(paired==null?1536:paired.limit())||!portable(state,l,at))return null;
            if(lifting&&VesselDocks.lockedBlock(l,at,state))return null;
            if(lifting&&(!Vessels.build(p,at)||!SalvagePlatform.breakAllowed(p,at,state)))return null;
            var be=l.getBlockEntity(at);
            if(state.hasBlockEntity()!=(be!=null))return null;
            if(be!=null&&!VesselMachines.portable(be,p,min,max))return null;
            if(be instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity box&&!box.canOpen(p))return null;
            if(state.getBlock() instanceof ChestBlock&&chestMate(l,at,state,min,max)==null)return null;
            job.cells.put(at.subtract(core),state);
        }
        if(!connected(job.cells.keySet()))return null;
        // Finish all permission callbacks before reading a single slot.
        for(var cell:job.cells.entrySet()){
            var at=core.offset(cell.getKey());
            if(!cell.getValue().equals(l.getBlockState(at)))return null;
            if(cell.getValue().hasBlockEntity()){
                var be=l.getBlockEntity(at);
                if(be==null||be.isRemoved())return null;
                var tag=SalvagePlatform.capture(be,l);
                if(tag.contains("LootTable"))return null;
                job.payload.put(cell.getKey(),tag);
            }
        }
        return job;
    }
    static boolean within(BlockPos v,BlockPos a,BlockPos b){
        return v.getX()>=a.getX()&&v.getY()>=a.getY()&&v.getZ()>=a.getZ()
                &&v.getX()<=b.getX()&&v.getY()<=b.getY()&&v.getZ()<=b.getZ();
    }
    CompoundTag journal(Ship s){
        var t=s.data();var blocks=new ListTag();
        for(var entry:cells.entrySet()){
            var c=new CompoundTag();c.putLong("Offset",entry.getKey().asLong());
            c.put("State",NbtUtils.writeBlockState(entry.getValue()));
            if(payload.containsKey(entry.getKey()))c.put("BE",payload.get(entry.getKey()));
            blocks.add(c);
        }
        t.put("Blocks",blocks);
        return t;
    }
    boolean clear(ServerLevel l,BlockPos to,ServerPlayer p,Ship s){
        for(var key:cells.keySet()){
            var at=to.offset(key);
            if(!l.isInWorldBounds(at)||!l.hasChunkAt(at)||!l.getWorldBorder().isWithinBounds(at)
                ||!l.getBlockState(at).isAir()||l.getBlockEntity(at)!=null
                ||cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.material(l,at)!=0)return false;
            if(l==p.level()&&!Vessels.build(p,at))return false;
        }
        var area=new AABB(to).inflate(s.paired()?s.front()+2:7);
        if(l==p.level()&&ExternalHulls.blocked(l,area))return false;
        for(var player:l.players()){
            if(player.isSpectator()||!player.getBoundingBox().intersects(area))continue;
            for(var key:cells.keySet())if(player.getBoundingBox().intersects(new AABB(to.offset(key))))return false;
        }
        for(var e:l.getEntities(s.view,area,e->!e.isSpectator()&&e.isAlive())){
            for(var key:cells.keySet())if(e.getBoundingBox().intersects(new AABB(to.offset(key))))return false;
        }
        return true;
    }
    /** Stage only blank states, so a rejected place event can't expose a second inventory. */
    boolean stage(ServerLevel l,BlockPos to,ServerPlayer player){
        var staged=new ArrayList<BlockPos>();
        for(var entry:cells.entrySet()){
            var at=to.offset(entry.getKey());
            var snapshot=SalvagePlatform.snapshot(l,at,FLAGS);
            if(l.getBlockState(at).isAir()&&l.setBlock(at,entry.getValue(),FLAGS)){
                staged.add(entry.getKey());
                if((player.level()!=l||SalvagePlatform.placeAllowed(player,snapshot))
                        &&l.getBlockState(at).is(entry.getValue().getBlock()))continue;
            }
            for(int i=staged.size()-1;i>=0;i--){
                var key=staged.get(i);var pos=to.offset(key);
                if(!l.getBlockState(pos).is(cells.get(key).getBlock()))throw new IllegalStateException("Staging conflict "+pos);
                l.removeBlockEntity(pos);l.setBlock(pos,Blocks.AIR.defaultBlockState(),FLAGS);
            }
            return false;
        }
        for(var key:payload.keySet())if(l.getBlockEntity(to.offset(key))==null)throw new IllegalStateException("Missing destination BE");
        return true;
    }
    void move(ServerLevel dest,BlockPos to){
        // A protection or placement callback may change an earlier cell. Check both
        // halves in full before invalidating any machine or removing any inventory.
        for(var entry:cells.entrySet()){
            var key=entry.getKey();
            if(!source.getBlockState(atSource(key)).equals(entry.getValue().rotate(back))
                    ||!dest.getBlockState(to.offset(key)).is(entry.getValue().getBlock()))
                throw new IllegalStateException("Hull changed while staging "+key);
        }
        for(var key:payload.keySet()){
            var be=source.getBlockEntity(atSource(key));
            if(be==null||!SalvagePlatform.capture(be,source).equals(payload.get(key)))
                throw new IllegalStateException("Payload changed while staging "+key);
        }
        for(var key:payload.keySet())VesselMachines.beforeRemoval(source.getBlockEntity(atSource(key)));
        for(var key:payload.keySet())source.removeBlockEntity(atSource(key));
        for(var key:cells.keySet()){
            var at=atSource(key);
            if(!source.getBlockState(at).is(cells.get(key).getBlock())||!source.setBlock(at,Blocks.AIR.defaultBlockState(),FLAGS))
                throw new IllegalStateException("Source removal failed "+at);
        }
        for(var entry:payload.entrySet()){
            var at=to.offset(entry.getKey());
            var be=Objects.requireNonNull(dest.getBlockEntity(at));
            SalvagePlatform.apply(be,entry.getValue(),dest);
            var state=dest.getBlockState(at);
            dest.sendBlockUpdated(at,state,state,Block.UPDATE_CLIENTS);
        }
        for(var key:payload.keySet())VesselMachines.afterPlacement(dest.getBlockEntity(to.offset(key)));
        for(var key:cells.keySet()){
            source.updateNeighborsAt(atSource(key),cells.get(key).getBlock());
            var at=to.offset(key);
            dest.updateNeighborsAt(at,dest.getBlockState(at).getBlock());
        }
    }
}
