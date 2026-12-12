package cn.minerealms.ImmersiveAstra.hv.gt;

import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import java.util.ArrayList;
import java.util.List;

/** Launch foundations and their GT service positions in local right/up/back coordinates. */
public record HvLayout(int width,int depth,int height,boolean fluids,boolean solar, Apron side) {
    public enum Apron { NONE, LEFT, RIGHT }
    public record Cell(int x,int y,int z,char symbol) {}
    public static HvLayout pad(HvVehicle vehicle){return new HvLayout(vehicle.foundationWidth(),vehicle.foundationDepth(),vehicle.foundationHeight(),true,false,vehicle.orbitalDelivery() ? Apron.LEFT : Apron.RIGHT);}
    public static HvLayout testStand(){return new HvLayout(9,5,3,true,false,Apron.NONE);}
    public static HvLayout telemetry(){return new HvLayout(5,3,3,false,false,Apron.NONE);}
    public static HvLayout photovoltaic(){return new HvLayout(9,9,2,false,true,Apron.NONE);}
    public HvLayout legacy() { return new HvLayout(width, depth, height, fluids, solar, Apron.NONE); }
    public HvLayout rightApron() { return new HvLayout(width, depth, height, fluids, solar, Apron.RIGHT); }
    public boolean apron() { return side != Apron.NONE; }
    public int controllerX() {
        return switch (side) {
            case LEFT -> 1;
            case RIGHT -> width - 2;
            case NONE -> width / 2;
        };
    }
    public int controllerZ() { return apron() ? -2 : 0; }
    public int startZ() { return controllerZ(); }
    public char symbol(int x,int y,int z){
        if (z < 0) {
            if (!apron()) return ' ';
            int serviceX = side == Apron.LEFT ? width - 1 - x : x;
            if (serviceX < width - 9 || serviceX > width - 2) return ' ';
            if (y == 0) return 'C';
            if (y != 1 || z != -2) return ' ';
            if (x == controllerX()) return 'S';
            return "IOFFEHH".charAt(serviceX - (width - 9));
        }
        if (!apron() && z == 0 && y == 1) {
            if(x==controllerX())return 'S';
            if(x==0)return 'I';
            if(x==width-1)return 'O';
            if(x==width-2)return 'E';
            if(fluids&&(x==1||x==2))return 'F';
            return 'H';
        }
        if (width == HvVehicle.H40.foundationWidth()) {
            int dx = Math.abs(x - width / 2), dz = Math.abs(z - depth / 2);
            if (dx >= 7 && dx <= 8 && dz <= 5) return 'C';
            if (dx >= 6 && dx <= 7 && dz <= 3 && y == height - 1) return 'C';
        }
        if(solar&&y==height-1&&x>0&&x<width-1&&z>0&&z<depth-1)return 'P';
        return y==0||x==0||z==0||x==width-1||z==depth-1?'C':' ';
    }
    public List<Cell> cells(){var result=new ArrayList<Cell>();for(int z=startZ();z<depth;z++)for(int y=0;y<height;y++)for(int x=0;x<width;x++)result.add(new Cell(x,y,z,symbol(x,y,z)));return List.copyOf(result);}
    public String[] aisle(int z){String[] rows=new String[height];for(int y=0;y<height;y++){StringBuilder row=new StringBuilder(width);for(int x=0;x<width;x++)row.append(symbol(x,y,z));rows[y]=row.toString();}return rows;}
}
