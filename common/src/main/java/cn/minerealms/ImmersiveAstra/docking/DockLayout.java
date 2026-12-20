package cn.minerealms.ImmersiveAstra.docking;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import java.util.*;

/** Frame coordinates are shared with art/vessel_dock/layout.py. +Z is forward. */
public final class DockLayout {
    public static final BlockPos CORE = new BlockPos(0,-2,-4);
    public static final BlockPos CONTROL = new BlockPos(0,2,-12);
    private static final Map<BlockPos,String> HULL = new LinkedHashMap<>(), PORT = new LinkedHashMap<>();
    private static final Map<BlockPos,Direction> JETS = new LinkedHashMap<>();
    static {
        for (int z=-6;z<=4;z++) for (int y=-4;y<=4;y++) for (int x=-4;x<=4;x++) {
            int a=Math.abs(x),b=Math.abs(y),r=Math.max(a,b),d=x*x+y*y;
            if(d>20||z==-6&&r<=1)continue;
            String kind=z==4&&r<=2?"glass":z==-6&&r==2?"mate":z==-6&&a==3&&b==2?"drive":
                    z==-6||z==4||d>12?"frame":z>=-5&&z<=-3&&r==2?"machine":null;
            if(kind!=null)HULL.put(new BlockPos(x,y,z),kind);
        }
        for(int i:new int[]{-1,1})for(int a:new int[]{-1,1}){
            JETS.put(new BlockPos(4*i,a,-1),i>0?Direction.EAST:Direction.WEST);
            JETS.put(new BlockPos(0,4*i,-1+3*a),i>0?Direction.UP:Direction.DOWN);
            JETS.put(new BlockPos(3*a,0,-1+5*i),i>0?Direction.SOUTH:Direction.NORTH);
        }
        JETS.keySet().forEach(p->HULL.put(p,"rcs"));
        HULL.put(CORE,"core");
        HULL.put(new BlockPos(2,0,-4),"import_item");HULL.put(new BlockPos(-2,0,-4),"export_item");
        HULL.put(new BlockPos(2,-1,-4),"import_fluid");HULL.put(new BlockPos(-2,-1,-4),"export_fluid");
        HULL.put(new BlockPos(0,2,-4),"energy");HULL.put(new BlockPos(0,-1,2),"helm");
        HULL.put(new BlockPos(0,-2,2),"base");HULL.put(new BlockPos(0,-3,2),"base");
        for(int z=-12;z<=-8;z++)for(int y=-5;y<=5;y++)for(int x=-6;x<=6;x++){
            int a=Math.abs(x),b=Math.abs(y),r=Math.max(a,b);
            if(r<=1||a+b>9)continue;
            String kind=r==2?"sleeve":Math.max(a-1,b)==5&&z%2==0?"rib":
                    a==6&&(b==0||b==2)||b==5&&(a==0||a==3)?"rail":
                    z==-10&&(x==0||y==0||Math.abs(a-b)<=1)?"web":(a==4||a==5)&&b<=1?"arm_base":null;
            if(kind!=null)PORT.put(new BlockPos(x,y,z),kind);
        }
        PORT.put(CONTROL,"controller");PORT.put(new BlockPos(-2,0,-12),"export_item");
        PORT.put(new BlockPos(2,0,-12),"import_item");PORT.put(new BlockPos(-2,-1,-12),"export_fluid");
        PORT.put(new BlockPos(2,-1,-12),"import_fluid");PORT.put(new BlockPos(0,-2,-12),"energy");
        PORT.put(new BlockPos(-1,-2,-12),"maintenance");PORT.put(new BlockPos(1,-2,-12),"data");
        if(HULL.size()!=468||PORT.size()!=294)throw new IllegalStateException("Broken vessel layout");
    }
    public static Map<BlockPos,String> hull(){return Collections.unmodifiableMap(HULL);}
    public static Map<BlockPos,String> station(){return Collections.unmodifiableMap(PORT);}
    public static Map<BlockPos,Direction> jets(){return Collections.unmodifiableMap(JETS);}
    public static Rotation rotation(Direction forward){
        return switch(forward){
            case SOUTH->Rotation.NONE;case NORTH->Rotation.CLOCKWISE_180;
            case WEST->Rotation.CLOCKWISE_90;case EAST->Rotation.COUNTERCLOCKWISE_90;
            default->throw new IllegalArgumentException("Horizontal ports only");
        };
    }
    public static BlockPos rotate(BlockPos pos,Direction forward){return pos.rotate(rotation(forward));}
    public static BlockPos origin(BlockPos controller,Direction forward){return controller.subtract(rotate(CONTROL,forward));}
    private DockLayout(){}
}
