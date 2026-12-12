package cn.minerealms.ImmersiveAstra.launch;

import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import java.util.ArrayList;
import java.util.List;

/** Ports remain on the accessible front wall; the foundation has a hollow service interior. */
public record HvLayout(int width,int depth,int height,boolean fluids,boolean solar) {
    public record Cell(int x,int y,int z,char symbol) {}
    public static HvLayout pad(HvVehicle vehicle){return new HvLayout(vehicle.foundationWidth(),vehicle==HvVehicle.C20?25:vehicle.foundationWidth(),vehicle.foundationHeight(),true,false);}
    public static HvLayout testStand(){return new HvLayout(9,5,3,true,false);}
    public static HvLayout telemetry(){return new HvLayout(5,3,3,false,false);}
    public static HvLayout photovoltaic(){return new HvLayout(9,9,2,false,true);}
    public int controllerX(){return width/2;}
    public char symbol(int x,int y,int z){
        if(z==0&&y==1){
            if(x==controllerX())return 'S';
            if(x==0)return 'I';
            if(x==width-1)return 'O';
            if(x==width-2)return 'E';
            if(fluids&&(x==1||x==2))return 'F';
        }
        if(solar&&y==height-1&&x>0&&x<width-1&&z>0&&z<depth-1)return 'P';
        return y==0||x==0||z==0||x==width-1||z==depth-1?'C':' ';
    }
    public List<Cell> cells(){var result=new ArrayList<Cell>();for(int z=0;z<depth;z++)for(int y=0;y<height;y++)for(int x=0;x<width;x++)result.add(new Cell(x,y,z,symbol(x,y,z)));return List.copyOf(result);}
    public String[] aisle(int z){String[] rows=new String[height];for(int y=0;y<height;y++){StringBuilder row=new StringBuilder(width);for(int x=0;x<width;x++)row.append(symbol(x,y,z));rows[y]=row.toString();}return rows;}
}
