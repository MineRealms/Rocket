package cn.minerealms.ImmersiveAstra.belt.salvage;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

/** A single component, in anchor-relative coordinates. Never store the barrel contents in the render palette. */
final class Hull {
    static final int LIMIT=256;
    record Cell(BlockPos pos,BlockState state) {}
    final List<Cell> cells;
    final List<AABB> boxes;
    final AABB bounds;
    final BlockPos crate;
    final BlockPos pivot;
    final boolean natural;
    Hull(List<Cell> input) { this(input, false); }

    static Hull natural(List<Cell> input) { return new Hull(input, true); }

    private Hull(List<Cell> input, boolean natural) {
        this.natural = natural;
        if (natural && input.size() > 189+32)
            throw new IllegalArgumentException("Invalid natural fragment size");
        if(input.isEmpty() || input.size()>LIMIT)throw new IllegalArgumentException("Invalid hull size");
        var map=new LinkedHashMap<BlockPos,BlockState>();
        BlockPos cargo=null,clamp=null;
        for(var c:input){
            var p=c.pos;
            if(Math.abs((long)p.getX())>6||Math.abs((long)p.getZ())>6||p.getY()<0||p.getY()>=(natural ? 9 : 6)
                    ||map.put(p,c.state)!=null||!Salvage.allowed(c.state))throw new IllegalArgumentException("Invalid salvage cell "+p);
            if (natural && (!Salvage.naturalMaterial(input.get(0).state) ||
                    !c.state.equals(input.get(0).state) && !Salvage.frameMaterial(c.state)))
                throw new IllegalArgumentException("Invalid natural chip material");
            if(c.state.is(Blocks.BARREL)){
                if(cargo!=null)throw new IllegalArgumentException("Duplicate cargo");
                cargo=p;
            }
            if(c.state.is(SalvagePlatform.CLAMP.get())){
                if(clamp!=null)throw new IllegalArgumentException("Duplicate clamp");
                clamp=p;
            }
        }
        if(!natural&&(clamp==null||cargo==null))throw new IllegalArgumentException("Incomplete salvage module");
        pivot=clamp;
        crate=cargo;
        cells=List.copyOf(input);
        // Greedy cuboid merging. Only done on assembly, edit or quarter-turn, never while moving.
        var remaining=new HashSet<>(map.keySet());
        var result=new ArrayList<AABB>();
        AABB union=null;
        for(var p:map.keySet()){
            if(!remaining.contains(p))continue;
            int w=1,h=1,d=1;
            while(remaining.contains(p.offset(w,0,0)))w++;
            depth:while(true){
                for(int x=0;x<w;x++)if(!remaining.contains(p.offset(x,0,d)))break depth;
                d++;
            }
            height:while(true){
                for(int x=0;x<w;x++)for(int z=0;z<d;z++)if(!remaining.contains(p.offset(x,h,z)))break height;
                h++;
            }
            for(int x=0;x<w;x++)for(int z=0;z<d;z++)for(int y=0;y<h;y++)remaining.remove(p.offset(x,y,z));
            AABB box=new AABB(Vec3.atLowerCornerOf(p),Vec3.atLowerCornerOf(p.offset(w,h,d))).move(-.5,0,-.5);
            result.add(box);
            union=union==null?box:union.minmax(box);
        }
        boxes=List.copyOf(result);
        bounds=union;
    }
    Hull turn(){
        if (natural) throw new IllegalStateException("Natural fragments use their own axis");
        return new Hull(cells.stream().map(c->new Cell(c.pos.rotate(Rotation.CLOCKWISE_90),
                c.state.rotate(Rotation.CLOCKWISE_90))).toList());
    }

    Hull tumble(int radius) {
        return natural(cells.stream().map(cell -> {
            var pos = cell.pos();
            return new Cell(new BlockPos(pos.getX(), radius - pos.getZ(), pos.getY() - radius), cell.state());
        }).toList());
    }

    boolean intersects(Vec3 origin,AABB test) {
        if(!bounds.move(origin).intersects(test))return false;
        for(var box:boxes)if(box.move(origin).intersects(test))return true;
        return false;
    }
    CompoundTag encode(){
        var t=new CompoundTag();
        if (natural) t.putBoolean("Natural", true);
        var palette=new ListTag();
        var index=new LinkedHashMap<BlockState,Integer>();
        int[] packed=new int[cells.size()];
        int i=0;
        for(var c:cells){
            int id=index.computeIfAbsent(c.state,k->{palette.add(NbtUtils.writeBlockState(k));return palette.size()-1;});
            var p=c.pos;
            packed[i++]=id<<16 | (p.getX()+8)<<8 | p.getY()<<4 | (p.getZ()+8);
        }
        t.put("Palette",palette);
        t.putIntArray("Cells",packed);
        return t;
    }
    static Hull decode(CompoundTag t){
        var palette=t.getList("Palette",Tag.TAG_COMPOUND);
        var packed=t.getIntArray("Cells");
        if(palette.size()>LIMIT||packed.length>LIMIT)throw new IllegalArgumentException("Oversize salvage data");
        var states=new ArrayList<BlockState>();
        for(int i=0;i<palette.size();i++){
            var value=palette.getCompound(i);
            var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),value);
            if(!NbtUtils.writeBlockState(state).equals(value))throw new IllegalStateException("Unavailable salvage state "+value);
            states.add(state);
        }
        var cells=new ArrayList<Cell>();
        for(int key:packed) cells.add(new Cell(new BlockPos(((key>>8)&15)-8,(key>>4)&15,(key&15)-8),states.get(key>>>16)));
        return new Hull(cells, t.getBoolean("Natural"));
    }
}
