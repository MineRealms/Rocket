package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import java.util.*;

/** A real 5x5x7 pressure vessel. Its bill of materials is derived from the placed cells. */
public final class StationTemplate {
    public record Cell(BlockPos local,BlockState state){}
    private StationTemplate(){}
    public static char symbol(int x,int y,int z){
        if(y==0)return 'D';
        if(z==0){
            if(x==1&&y==1)return 'S';if(x==2&&(y==1||y==2))return 'H';
            if(x==0&&y==1)return 'I';if(x==4&&y==1)return 'O';
            if(x==0&&y==2)return 'F';if(x==4&&y==2)return 'E';
        }
        if((x==0||x==4)&&z>=2&&z<=4&&y==2)return 'W';
        return x==0||x==4||z==0||z==6||y==4?'C':' ';
    }
    public static BlockState state(char symbol,int y){return switch(symbol){
        case 'S'->StationMachines.CORE.getBlock().defaultBlockState();
        case 'D'->StationBlocks.FLOOR.get().defaultBlockState();case 'W'->StationBlocks.WINDOW.get().defaultBlockState();
        case 'C'->StationBlocks.CASING.get().defaultBlockState();
        case 'H'->Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF,y==1?DoubleBlockHalf.LOWER:DoubleBlockHalf.UPPER);
        case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock().defaultBlockState();
        case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock().defaultBlockState();
        case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock().defaultBlockState();
        case 'E'->GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock().defaultBlockState();
        default->Blocks.AIR.defaultBlockState();};}
    public static List<Cell> cells(){
        List<Cell> list=new ArrayList<>();
        for(int z=0;z<7;z++)for(int y=0;y<5;y++)for(int x=0;x<5;x++){char c=symbol(x,y,z);if(c!=' ')list.add(new Cell(new BlockPos(x,y,z),state(c,y)));}
        for(int x=-2;x<=19;x++)for(int z=-6;z<0;z++)list.add(new Cell(new BlockPos(x,0,z),StationBlocks.FLOOR.get().defaultBlockState()));
        for(int x:new int[]{-2,-1,5,6})for(int z=2;z<=5;z++)list.add(new Cell(new BlockPos(x,1,z),HvBlocks.PHOTOVOLTAIC_PANEL.get().defaultBlockState()));
        return List.copyOf(list);
    }
    public static Map<Item,Integer> bill(){
        Map<Item,Integer> bill=new LinkedHashMap<>();
        for(Cell cell:cells()){
            if(cell.state().is(Blocks.IRON_DOOR)&&cell.state().getValue(DoorBlock.HALF)==DoubleBlockHalf.UPPER)continue;
            bill.merge(cell.state().getBlock().asItem(),1,Integer::sum);
        }return Collections.unmodifiableMap(bill);
    }
    public static boolean matches(net.minecraft.server.level.ServerLevel level,StationData.Station station){
        for(Cell c:cells()){
            BlockPos p=station.anchor().offset(c.local());
            if(!level.hasChunkAt(p))return false;
            var placed=level.getBlockState(p);
            if(!placed.is(c.state().getBlock())){
                if(c.local().getZ()>=0||c.local().getY()!=0||!c.state().is(StationBlocks.FLOOR.get())
                        ||!cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level,p,net.minecraft.core.Direction.UP))return false;
            }
            if(c.state().is(Blocks.IRON_DOOR)&&level.getBlockState(p).getValue(DoorBlock.OPEN))return false;
        }
        for(int x=1;x<4;x++)for(int y=1;y<4;y++)for(int z=1;z<6;z++)if(!level.getBlockState(station.anchor().offset(x,y,z)).isAir())return false;
        return true;
    }
}
