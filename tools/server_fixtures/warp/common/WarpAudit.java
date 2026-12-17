package cn.minerealms.ImmersiveAstra.station;
import cn.minerealms.ImmersiveAstra.elevator.*;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMaintenanceMachine;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.minecraft.world.item.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.elevator.WarpLayout.*;

public final class WarpAudit {
    static int t;
    static BlockPos base;
    static ServerLevel world;
    static WarpMachine machine;
    static UUID owner=UUID.fromString("a755ab39-941c-4979-b5a3-e0a534836eb1");
    static final List<EnergyHatchPartMachine> dynamos=new ArrayList<>();
    static EnergyHatchPartMachine input;
    static IMaintenanceMachine service;
    static long hold;
    static boolean done, resume;
    static java.nio.file.Path marker=java.nio.file.Path.of("warp-credit.test");
    static Object read(String name)throws Exception {
        var field=WarpMachine.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(machine);
    }
    static void check(boolean test,String msg){
        if(!test)throw new AssertionError(msg);
        System.out.println("WARP PASS "+msg);
    }
    static Block block(String key){return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:"+key));}
    static void setup(){
        int count=0;
        for(int x=0;x<32;x++)for(int z=0;z<32;z++)for(int y=0;y<4;y++){
            char id=cell(x,y,z);
            if(id==' ')continue;
            var p=base.offset(x,y,z);
            var b=switch(id){
                case 'D','E','I','M','T','H' -> WarpTestSite.part(id);
                case 'N' -> block("warp_node");
                case 'P' -> block("warp_pillar");
                case 'C' -> block("warp_cooler");
                case 'W' -> block("warp_coil");
                case 'S' -> block("warp_field_generator");
                default -> throw new AssertionError(id);
            };
            if(b==Blocks.AIR)throw new AssertionError("air "+id);
            world.setBlock(p,b.defaultBlockState(),3);
            var m=MetaMachine.getMachine(world,p);
            if(id=='S'){machine=(WarpMachine)m;m.setFrontFacing(Direction.NORTH);}
            if(id=='D')dynamos.add((EnergyHatchPartMachine)m);
            if(id=='E')input=(EnergyHatchPartMachine)m;
            if(id=='M'){
                service=(IMaintenanceMachine)m;
                for(int i=0;i<6;i++)service.setMaintenanceFixed(i);
            }
            if(id=='I' && x==8 && z==8)((ItemBusPartMachine)m).getInventory().setStackInSlot(0,
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("immersiveastra:phase_cartridge")),2));
            count++;
        }
        check(count==528,"528 blocks");
        System.out.println("WARP ports="+dynamos.size()+" output A="+dynamos.get(0).energyContainer.getOutputAmperage()
                +" service="+service.getMaintenanceProblems()+" facing="+machine.getFrontFacing()+" owner="+machine.getOwnerUUID());
    }
    static void tick(net.minecraft.server.MinecraftServer server){
        if(done)return;
        try{
            if(++t<10)return;
            if(t==10){
                var recipes=server.getRecipeManager().getRecipeIds().map(Object::toString).filter(s -> s.contains("/warp/") || s.contains("uv_heliostat")).sorted().toList();
                System.out.println("WARP RECIPES "+recipes);
                check(recipes.stream().anyMatch(s -> s.endsWith("/warp/cartridge")) &&
                      recipes.stream().anyMatch(s -> s.endsWith("/warp/node")),"orbital recipes");
                if(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("mrarmory:uv_heliostat")))
                    check(recipes.stream().anyMatch(s -> s.endsWith("/warp/legacy_core")) &&
                          recipes.stream().noneMatch(s -> s.endsWith("/uv_heliostat")),"legacy migration");
                resume=java.nio.file.Files.exists(marker);
                var c=WarpTestSite.prepare(server);
                base=new BlockPos((c.getX()&~15)+128,180,c.getZ()&~15);
                for(int x=0;x<2;x++)for(int z=0;z<2;z++){
                    var p=base.offset(x*16,0,z*16);
                    world.setChunkForced(p.getX()>>4,p.getZ()>>4,true);
                    world.getChunkAt(p);
                }
                if(!resume)setup();
            }
            if(resume){
                if(t==30){
                    hold=Long.parseLong(java.nio.file.Files.readString(marker));
                    machine=(WarpMachine)MetaMachine.getMachine(world,base.offset(15,0,0));
                    check(machine!=null && !machine.isFormed(),"missing maintenance stays offline");
                    check((long)read("credit")==hold && (long)read("primed")==BOOT,"persisted balance and boot");
                    for(int x=0;x<2;x++)for(int z=0;z<2;z++)world.setChunkForced((base.getX()>>4)+x,(base.getZ()>>4)+z,false);
                }
                if(t==180){
                    check(!world.hasChunkAt(base),"footprint unloaded");
                    world.getChunkAt(base);
                    machine=(WarpMachine)MetaMachine.getMachine(world,base.offset(15,0,0));
                    check((long)read("credit")==hold,"credit after chunk reload");
                    done=true;System.out.println("WARP RESUME COMPLETE");server.halt(false);
                }
                return;
            }
            WarpTestSite.online();
            input.energyContainer.addEnergy(PACKET);
            if(t%50==0)System.out.println("WARP "+t+" formed="+machine.isFormed()+" parts="+machine.getParts().size()+" state="+read("state")+" boot="+read("primed")+" fuel="+read("credit"));
            if(t==150)check(machine.isFormed(),"GT formed");
            if(t==360)world.setBlock(base.offset(16,30,15),Blocks.IRON_BLOCK.defaultBlockState(),3);
            if(t==385){
                check(read("state").equals("clearance"),"blocked shaft pauses");
                hold=(long)read("credit");
            }
            if(t==395){
                check(hold==(long)read("credit"),"blocked shaft retains balance");
                world.removeBlock(base.offset(16,30,15),false);
            }
            if(t==450){
                var total=dynamos.stream().mapToLong(h -> h.energyContainer.getEnergyStored()).sum();
                hold=(long)read("credit");
                check(total>0 && total+hold==CARTRIDGE,"balanced EU="+total);
                for(var h:dynamos)h.energyContainer.addEnergy(h.energyContainer.getEnergyCanBeInserted());
                check(dynamos.stream().allMatch(h -> h.energyContainer.getEnergyCanBeInserted()==0),"four outputs full");
            }
            if(t==462){
                service.setMaintenanceProblems((byte)0);
                dynamos.get(1).energyContainer.removeEnergy(PACKET);
            }
            if(t==469){
                check(hold==(long)read("credit") && read("state").equals("service"),"service fault pauses");
                dynamos.get(1).energyContainer.addEnergy(PACKET);
                for(int i=0;i<6;i++)service.setMaintenanceFixed(i);
            }
            if(t==480){
                check(hold==(long)read("credit"),"full outputs pause");
                dynamos.get(0).energyContainer.removeEnergy(PACKET);
            }
            if(t==485){
                check(hold-PACKET==(long)read("credit"),"one packet");
                world.removeBlock(base.offset(16,0,0),false);
                dynamos.get(0).energyContainer.removeEnergy(PACKET);
            }
            if(t==505){
                check(!machine.isFormed() && hold-PACKET==(long)read("credit"),"maintenance removed stops");
                java.nio.file.Files.writeString(marker,read("credit").toString());
                done=true;System.out.println("WARP COMPLETE");server.halt(false);
            }
        }catch(Throwable ex){done=true;System.out.println("WARP FAILURE "+ex);ex.printStackTrace();server.halt(false);}
    }
}
