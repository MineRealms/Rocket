package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;

/** Canonical integer geometry. The client never sends coordinates of individual blocks. */
record CabinDesign(int radius, int depth, boolean box, int tier, int kind, int generation) {
    CabinDesign(int radius,int depth,boolean box,int tier,int kind){
        this(radius,depth,box,tier,kind,3);
    }
    static final int SERVICE=0, THROUGH=1, FACTORY=2;
    static final String[] TIERS={"EV","IV","LuV"};
    static final String[] TYPES={"服务舱","贯通舱","加工舱"};
    static final String KEY="immersiveastra:module";
    CabinDesign {
        if(generation<1 || generation>3 || radius<3 || radius>8 || depth<7 || depth>31 || tier<0 || tier>2 || kind<0 || kind>2)
            throw new IllegalArgumentException("Invalid cabin specification");
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("schema",1); t.putInt("gen",generation);
        t.putInt("radius",radius); t.putInt("depth",depth); t.putBoolean("box",box);
        t.putInt("tier",tier); t.putInt("kind",kind);
        return t;
    }
    static CabinDesign read(CompoundTag t){
        if(t.getInt("schema")!=1 || !t.contains("gen",3) || !t.contains("kind",3)
                || !t.contains("tier",3) || !t.contains("box",1)) throw new IllegalArgumentException("Unsupported cabin");
        return new CabinDesign(t.getInt("radius"),t.getInt("depth"),t.getBoolean("box"),t.getInt("tier"),t.getInt("kind"),t.getInt("gen"));
    }
    String title(){ return TIERS[tier]+" "+TYPES[kind]+"  "+(box?"方":"Ø")+(2*radius+1)+" × "+depth; }
    boolean inside(int x,int y){
        return box ? Math.max(Math.abs(x),Math.abs(y))<=radius : 4*(x*x+y*y)<=(2*radius+1)*(2*radius+1);
    }
    boolean hollow(int x,int y){return inside(Math.abs(x)+1,Math.abs(y)+1);}
    record Count(int wall,int rib,int cap,int clear) {
        int total(){return wall+rib+cap+1;}
    }
    Count count(){
        int s=0,b=0;
        for(int x=-radius;x<=radius;x++) for(int y=-radius;y<=radius;y++) if(inside(x,y)){
            s++; if(!hollow(x,y)) b++;
        }
        return new Count(b*(depth-2-depth/4),b*(depth/4),2*s-1,(s-b)*(depth-2));
    }
    /** Fittings are extra items and never contribute to the quoted shell volume. */
    Map<BlockPos,Character> fittings(Port parent,int roll,int arms){
        var result=new LinkedHashMap<BlockPos,Character>();
        Direction axis=parent.outward();
        boolean vertical=axis.getAxis().isVertical();
        Direction side=vertical?Direction.EAST:axis.getClockWise();
        Direction across=vertical?Direction.NORTH:Direction.UP;
        var center=parent.lower().relative(axis,4);
        for(int i=0;i<arms;i++){
            var p=parent.lower().relative(axis,i==2?1:2).relative(i==1?side.getOpposite():side,2);
            result.put(p,'M');
        }
        var light=(roll%2==0?across:side);
        if(roll>=2)light=light.getOpposite();
        for(int z=2;z<=depth-2;z+=5)for(var face:List.of(light,light.getOpposite()))
            result.put(center.relative(axis,z).relative(face,radius-1),(char)('0'+face.getOpposite().ordinal()));
        if(kind==SERVICE){
            for(var dir:List.of(side,side.getOpposite()))for(int i=1;i<=3;i++)for(int j=-1;j<=1;j++){
                var p=center.relative(axis,depth/2).relative(dir,radius+i).relative(vertical?across:axis,j);
                result.put(p,'V');
            }
        }
        return result;
    }
    record Shape(Port entrance,List<Port> exits,Map<BlockPos,Character> walls,Set<BlockPos> rooms){}
    // The parent may have a legacy two-high hatch. The new end cap always has a one-block opening.
    Shape generate(Port parent,int roll){
        Direction axis=parent.outward();
        Direction u=axis.getAxis().isVertical()?Direction.EAST:axis.getClockWise();
        Direction v=axis.getAxis().isVertical()?(axis==Direction.UP?Direction.NORTH:Direction.SOUTH):Direction.UP;
        for(int i=0;i<roll;i++){ Direction old=u; u=v; v=old.getOpposite(); }
        var start=parent.lower().relative(axis,4);
        var cells=new LinkedHashMap<BlockPos,Character>();
        var rooms=new HashSet<BlockPos>();
        for(int z=1;z<=3;z++) for(int x=-1;x<=1;x++) for(int y=-1;y<=(axis.getAxis().isVertical()?1:2);y++){
            var p=parent.lower().relative(axis,z);
            p=axis.getAxis().isVertical()?p.offset(x,0,y):p.relative(axis.getClockWise(),x).above(y);
            if(x==0 && (y==0 || y==1 && axis.getAxis().isHorizontal())) rooms.add(p);
            else cells.put(p,generation>=3?'B':'R');
        }
        var entry=new Port(start,axis.getOpposite(),true);
        var tail=new Port(start.relative(axis,depth-1),axis,true);
        for(int z=0;z<depth;z++){
            var center=start.relative(axis,z);
            for(int x=-radius;x<=radius;x++) for(int y=-radius;y<=radius;y++){
                if(!inside(x,y)) continue;
                var p=center.relative(u,x).relative(v,y);
                if(z==0 || z==depth-1){
                    if(x==0 && y==0 && (z==0 || kind==THROUGH)) cells.put(p,'P');
                    else if(x==0 && y==0 && kind==FACTORY) cells.put(p,(char)('a'+tier));
                    else cells.put(p,'C');
                } else if(hollow(x,y)) rooms.add(p);
                else if(z%4==2) cells.put(p,generation>=3?'B':(char)('t'+tier));
                else if(x==radius && (generation==1 ? z==3 && y==0 :
                        (z>=3 && z<=5 && Math.abs(y)<=1 && hollow(x-1,y)))) cells.put(p,'W');
                else if(generation>=3 && z==1) cells.put(p,'T');
                else if(generation>=3 && z==depth-2 && tier>0) cells.put(p,'Z');
                else cells.put(p,'C');
            }
        }
        return new Shape(entry,kind==THROUGH?List.of(tail):List.of(),
                Collections.unmodifiableMap(cells),Set.copyOf(rooms));
    }
}
