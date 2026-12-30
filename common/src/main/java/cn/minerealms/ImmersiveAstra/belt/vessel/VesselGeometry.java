package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

/** An immutable, public snapshot. No block entities, inventories, owner data or machine NBT. */
final class VesselGeometry implements BlockGetter {
    static final int MAX_CELLS = 16384;
    final Map<BlockPos,BlockState> cells;
    final List<AABB> solid;
    final Set<BlockPos> lids;
    final AABB bounds;
    record Cluster(AABB bounds,List<AABB> pieces) {}
    final List<Cluster> clusters;

    VesselGeometry(Map<BlockPos,BlockState> input) {
        if (input.size()>MAX_CELLS) throw new IllegalArgumentException("Oversize vessel projection");
        var copy=new TreeMap<BlockPos,BlockState>();
        for (var entry:input.entrySet()) {
            var pos=entry.getKey();
            pack(pos);
            if (!entry.getValue().isAir()) copy.put(pos.immutable(),entry.getValue());
        }
        cells=Collections.unmodifiableMap(copy);
        // Only public, built-in moving parts. Bound per-frame model work on large freighters.
        var animated=new LinkedHashSet<BlockPos>();
        for(var entry:cells.entrySet()){
            var state=entry.getValue();
            if(state.is(Blocks.CHEST)||state.is(Blocks.TRAPPED_CHEST)
                    ||state.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
                animated.add(entry.getKey());
                if(animated.size()==256)break;
            }
        }
        lids=Collections.unmodifiableSet(animated);
        var boxes=new ArrayList<AABB>();
        var full=new HashSet<BlockPos>();
        AABB extent=null;
        for (var entry:cells.entrySet()) {
            var p=entry.getKey();
            var cell=new AABB(p).move(-.5,-.5,-.5);
            extent=extent==null ? cell : extent.minmax(cell);
            try {
                var shape=entry.getValue().getCollisionShape(this,p);
                if (shape.isEmpty()) continue;
                var parts=shape.toAabbs();
                // Keep pathological dynamic mod shapes from multiplying the physics budget.
                if (parts.size()>16 || parts.size()==1 && parts.get(0).equals(UNIT)) {
                    full.add(p);
                } else for (var part:parts) {
                    var piece=part.move(p.getX()-.5,p.getY()-.5,p.getZ()-.5);
                    boxes.add(piece);
                    extent=extent.minmax(piece);
                }
            } catch (RuntimeException incompatible) {
                // Some machines expect their private block entity, which never exists outside.
                full.add(p);
            }
        }
        for (var p:cells.keySet()) {
            if (!full.contains(p)) continue;
            int w=1,h=1,d=1;
            while (full.contains(p.offset(w,0,0))) w++;
            depth:while (true) {
                for (int x=0;x<w;x++) if (!full.contains(p.offset(x,0,d))) break depth;
                d++;
            }
            height:while (true) {
                for (int x=0;x<w;x++) for (int z=0;z<d;z++) if (!full.contains(p.offset(x,h,z))) break height;
                h++;
            }
            for (int x=0;x<w;x++) for (int y=0;y<h;y++) for (int z=0;z<d;z++) full.remove(p.offset(x,y,z));
            boxes.add(new AABB(p.getX()-.5,p.getY()-.5,p.getZ()-.5,p.getX()+w-.5,p.getY()+h-.5,p.getZ()+d-.5));
        }
        bounds=extent==null ? UNIT.move(-.5,-.5,-.5) : extent;
        solid=List.copyOf(boxes);
        clusters=divide();
    }

    /** Coarse bins keep a player sweep local on heavily detailed hulls. Each piece appears once.
     * The union (not the nominal bin) is tested so straddling and oversized shapes remain solid. */
    private List<Cluster> divide() {
        if (solid.size()<=48) return List.of(new Cluster(bounds,solid));
        var bins=new LinkedHashMap<BlockPos,List<AABB>>();
        for (var part:solid) {
            var c=part.getCenter();
            var key=BlockPos.containing(c.x/4,c.y/4,c.z/4);
            bins.computeIfAbsent(key,k->new ArrayList<>()).add(part);
        }
        var groups=new ArrayList<Cluster>();
        for (var parts:bins.values()) {
            var span=parts.get(0);
            for (int i=1;i<parts.size();i++) span=span.minmax(parts.get(i));
            groups.add(new Cluster(span,List.copyOf(parts)));
        }
        return List.copyOf(groups);
    }

    private static final AABB UNIT=new AABB(0,0,0,1,1,1);

    private static int pack(BlockPos p) {
        int x=p.getX(), y=p.getY(), z=p.getZ();
        if (x< -15||x>15||y< -15||y>15||z< -7||z>31) throw new IllegalArgumentException("Vessel cell "+p);
        return (x+15)<<11 | (y+15)<<6 | z+7;
    }

    static final int REGIONS=12;
    static int region(BlockPos pos){
        return ((pos.getZ()+7)/13)*4+(pos.getX()>=0?1:0)+(pos.getY()>=0?2:0);
    }
    List<Map<BlockPos,BlockState>> split(){
        var parts=new ArrayList<Map<BlockPos,BlockState>>(REGIONS);
        for(int i=0;i<REGIONS;i++)parts.add(new LinkedHashMap<>());
        for(var e:cells.entrySet())parts.get(region(e.getKey())).put(e.getKey(),e.getValue());
        return parts;
    }
    CompoundTag encode(){return encode(cells);}
    static CompoundTag encode(Map<BlockPos,BlockState> cells) {
        var data=new CompoundTag();
        var palette=new ListTag();
        var ids=new HashMap<BlockState,Integer>();
        int[] packed=new int[cells.size()];
        int i=0;
        for (var e:cells.entrySet()) {
            int index=ids.computeIfAbsent(e.getValue(),state->{
                palette.add(NbtUtils.writeBlockState(state));
                return palette.size()-1;
            });
            packed[i++]=index<<16 | pack(e.getKey());
        }
        data.putInt("Format",2);
        data.put("Palette",palette);
        data.putIntArray("Cells",packed);
        return data;
    }

    static VesselGeometry decode(CompoundTag data) {return new VesselGeometry(decodeCells(data));}
    static Map<BlockPos,BlockState> decodeCells(CompoundTag data) {
        var palette=data.getList("Palette",Tag.TAG_COMPOUND);
        var packed=data.getIntArray("Cells");
        if (packed.length>MAX_CELLS||palette.size()>packed.length)
            throw new IllegalArgumentException("Bad vessel palette size");
        var states=new BlockState[palette.size()];
        for (int i=0;i<states.length;i++) {
            var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),palette.getCompound(i));
            states[i]=state.isAir() ? Blocks.IRON_BLOCK.defaultBlockState() : state;
        }
        var map=new HashMap<BlockPos,BlockState>();
        for (int key:packed) {
            boolean wide=data.getInt("Format")==2;
            int index=key>>>(wide?16:12);
            var pos=wide?new BlockPos(((key>>11)&31)-15,((key>>6)&31)-15,(key&63)-7):new BlockPos(((key>>8)&15)-7,((key>>4)&15)-7,(key&15)-7);
            if (index>=states.length||map.put(pos,states[index])!=null)
                throw new IllegalArgumentException("Bad vessel palette entry");
        }
        return map;
    }

    @Override public BlockEntity getBlockEntity(BlockPos pos) {return null;}
    @Override public BlockState getBlockState(BlockPos pos) {return cells.getOrDefault(pos,Blocks.AIR.defaultBlockState());}
    @Override public FluidState getFluidState(BlockPos pos) {return getBlockState(pos).getFluidState();}
    @Override public int getHeight() {return 39;}
    @Override public int getMinBuildHeight() {return -7;}
}
