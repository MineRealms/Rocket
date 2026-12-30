package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.network.chat.Component;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import cn.minerealms.ImmersiveAstra.station.StationTopology.Port;

/** Canonical integer geometry. The client never sends coordinates of individual blocks. */
record CabinDesign(int radius, int depth, boolean box, int tier, int kind, int generation, boolean throughTail) {
    CabinDesign(int radius,int depth,boolean box,int tier,int kind,int generation){
        this(radius,depth,box,tier,kind,generation,kind==THROUGH);
    }
    CabinDesign(int radius,int depth,boolean box,int tier,int kind){
        this(radius,depth,box,tier,kind,3);
    }
    static final int SERVICE=0, THROUGH=1, FACTORY=2;
    static final String[] TIERS={"EV","IV","LuV"};
    static Component type(int kind) {
        return Component.translatable(switch(kind) {
            case 0 -> "ia.ui.yard.service";
            case 1 -> "ia.ui.yard.passage";
            default -> "ia.ui.yard.process";
        });
    }
    static final String KEY="immersiveastra:module";
    CabinDesign {
        if(generation<1 || generation>4 || radius<3 || radius>8 || depth<7 || depth>31 || tier<0 || tier>2 || kind<0 || kind>2 || generation<4 && throughTail!=(kind==THROUGH))
            throw new IllegalArgumentException("Invalid cabin specification");
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("schema",1); t.putInt("gen",generation);
        t.putInt("radius",radius); t.putInt("depth",depth); t.putBoolean("box",box);
        t.putInt("tier",tier); t.putInt("kind",kind);
        if (wide()) t.putBoolean("throughTail", throughTail);
        return t;
    }
    static CabinDesign read(CompoundTag t){
        if(t.getInt("schema")!=1 || !t.contains("gen",3) || !t.contains("kind",3)
                || !t.contains("tier",3) || !t.contains("box",1)) throw new IllegalArgumentException("Unsupported cabin");
        return new CabinDesign(t.getInt("radius"),t.getInt("depth"),t.getBoolean("box"),t.getInt("tier"),t.getInt("kind"),t.getInt("gen"),
                t.getInt("gen") >= 4 && t.contains("throughTail",1) ? t.getBoolean("throughTail") : t.getInt("kind")==THROUGH);
    }
    Component title(){ return Component.translatable("ia.ui.yard.design", TIERS[tier], type(kind), box?Component.translatable("ia.ui.yard.box"):Component.literal("Ø"), 2*radius+1, depth); }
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
        if (wide() && kind == FACTORY && throughTail) result.remove(factoryRack(parent));
        return result;
    }

    private BlockPos factoryRack(Port parent) {
        var direction = parent.outward();
        var side = direction.getAxis().isVertical() ? Direction.EAST : direction.getClockWise();
        return parent.lower().relative(direction, depth + 1).relative(side, radius - 1);
    }

    record Shape(Port entrance,List<Port> exits,Map<BlockPos,Character> walls,Set<BlockPos> rooms){}
    static int frameIndex(char role) {
        return role > 256 && role <= 272 ? role - 256 : 0;
    }

    static Map<BlockPos,Character> aperture(BlockPos center, Direction.Axis axis, boolean door) {
        Direction u = axis == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        Direction v = axis == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
        var result = new LinkedHashMap<BlockPos,Character>();
        int piece = door ? 8 : 0;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            if (i == 0 && j == 0) {
                if (door) result.put(center, 'P');
            } else {
                result.put(center.relative(u, i).relative(v, j), (char)(256 + ++piece));
            }
        }
        return result;
    }

    static Map<BlockPos,Character> starterAdapter(Port starter) {
        return aperture(starter.lower(), starter.outward().getAxis(), true);
    }

    boolean wide() { return generation >= 4; }
    Shape generate(Port parent,int roll){
        Direction axis=parent.outward();
        Direction u=axis.getAxis().isVertical()?Direction.EAST:axis.getClockWise();
        Direction v=axis.getAxis().isVertical()?(axis==Direction.UP?Direction.NORTH:Direction.SOUTH):Direction.UP;
        for(int i=0;i<roll;i++){ Direction old=u; u=v; v=old.getOpposite(); }
        var start=parent.lower().relative(axis,4);
        var cells=new LinkedHashMap<BlockPos,Character>();
        var rooms=new HashSet<BlockPos>();
        if (wide()) for (int z = 1; z <= 3; z++) {
            var center = parent.lower().relative(axis, z);
            cells.putAll(aperture(center, axis.getAxis(), false));
            rooms.add(center);
        }
        else for(int z=1;z<=3;z++) for(int x=-1;x<=1;x++) for(int y=-1;y<=(axis.getAxis().isVertical()?1:2);y++){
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
                    if(x==0 && y==0 && (z==0 || throughTail)) cells.put(p,'P');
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
        if (wide()) {
            cells.putAll(aperture(entry.lower(), axis.getAxis(), true));
            if (throughTail) cells.putAll(aperture(tail.lower(), axis.getAxis(), true));
            if (kind == FACTORY && throughTail) {
                var machine = factoryRack(parent);
                cells.put(machine, (char)('a' + tier));
                rooms.remove(machine);
            }
        }
        return new Shape(entry,throughTail?List.of(tail):List.of(),
                Collections.unmodifiableMap(cells),Set.copyOf(rooms));
    }
}
