package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.hv.HvBlocks;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** A real 5x5x7 pressure vessel. Its bill of materials is derived from the placed cells. */
public final class StationTemplate {
    private static final int DECK_MIN_X=-2,DECK_MAX_X=19,DECK_MIN_Z=-6,DECK_MAX_Z=-1;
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
        for(int x=DECK_MIN_X;x<=DECK_MAX_X;x++)for(int z=DECK_MIN_Z;z<=DECK_MAX_Z;z++)
            list.add(new Cell(new BlockPos(x,0,z),StationBlocks.FLOOR.get().defaultBlockState()));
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
    static BlockPos hatch(StationData.Station station){
        return station.anchor().offset(2,1,0);
    }

    static boolean hatchClosed(ServerLevel level,StationData.Station station){
        BlockPos lower=hatch(station);
        BlockState bottom=level.getBlockState(lower);
        BlockState top=level.getBlockState(lower.above());
        return isHatchHalf(bottom,DoubleBlockHalf.LOWER)&&isHatchHalf(top,DoubleBlockHalf.UPPER)
                &&!bottom.getValue(DoorBlock.OPEN)&&!top.getValue(DoorBlock.OPEN);
    }

    private static boolean isHatchHalf(BlockState state,DoubleBlockHalf half){
        return state.is(Blocks.IRON_DOOR)&&state.getValue(DoorBlock.HALF)==half;
    }

    public static boolean supportsDockExit(ServerLevel level,StationData.Station station,Vec3 feet){
        BlockPos anchor=station.anchor();
        BlockPos floor=BlockPos.containing(feet.x,anchor.getY(),feet.z);
        BlockPos local=floor.subtract(anchor);
        return local.getX()>=DECK_MIN_X&&local.getX()<=DECK_MAX_X
                &&local.getZ()>=DECK_MIN_Z&&local.getZ()<=DECK_MAX_Z
                &&cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level,floor,net.minecraft.core.Direction.UP);
    }

    public static boolean isHullPanel(BlockPos relative) {
        int x = relative.getX(), y = relative.getY(), z = relative.getZ();
        if (y == 0 && x >= DECK_MIN_X && x <= DECK_MAX_X && z >= DECK_MIN_Z && z <= DECK_MAX_Z) return true;
        if (x < 0 || x >= 5 || y < 0 || y >= 5 || z < 0 || z >= 7) return false;
        char material = symbol(x, y, z);
        return material == 'C' || material == 'D' || material == 'W';
    }

    static void installLights(ServerLevel level, StationData.Station station) {
        var panel = cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.PANEL.get().facing(net.minecraft.core.Direction.DOWN);
        for (var local : List.of(new BlockPos(2, 3, 2), new BlockPos(2, 3, 4))) {
            var pos = station.anchor().offset(local);
            if (level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos, panel);
        }
    }

    public static boolean matches(ServerLevel level,StationData.Station station){
        return structureIntact(level,station)&&hatchClosed(level,station);
    }

    static boolean structureIntact(ServerLevel level,StationData.Station station){
        for(Cell c:cells()){
            BlockPos p=station.anchor().offset(c.local());
            if(!level.hasChunkAt(p))return false;
            var placed=level.getBlockState(p);
            if(!placed.is(c.state().getBlock())){
                if(c.local().getZ()>=0||c.local().getY()!=0||!c.state().is(StationBlocks.FLOOR.get())
                        ||!cn.minerealms.ImmersiveAstra.station.airlock.PressureSeal.seals(level,p,net.minecraft.core.Direction.UP))return false;
            }
            if(c.state().is(Blocks.IRON_DOOR)&&!isHatchHalf(placed,c.state().getValue(DoorBlock.HALF)))return false;
        }
        for(int x=1;x<4;x++)for(int y=1;y<4;y++)for(int z=1;z<6;z++){
            var state=level.getBlockState(station.anchor().offset(x,y,z));
            if(!state.isAir() && !cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.isMountedLight(state))return false;
        }
        return true;
    }
}
