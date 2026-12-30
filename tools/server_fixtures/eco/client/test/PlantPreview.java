package test;

import cn.minerealms.ImmersiveAstra.environment.industry.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.*;

/** Only for an opt-in, disposable integrated-server save. */
public class PlantPreview {
    static final TreatmentPlant[] INDUSTRY = {
            ENGINE5, GENERATOR, CULTURE, DISTRICT,
            ENGINE4, ENGINE3, ENGINE2, ENGINE1,
            FREIGHT, OASIS, GRAVITY, COOLING,
            DEFENSE, ASTRAL, RIFT
    };
    static boolean industry;

    static BlockPos site(int slot) {
        return BASE.east(14*(slot%4)).north(23*(slot/4));
    }

    static int slot(int picture) {
        return picture==4 ? 0 : picture>4 ? picture-1 : picture;
    }
    static final String[] NAMES = {"tower","works","well","atmosphere","gauges"};
    static final BlockPos BASE = new BlockPos(408,198,488);
    static final Direction FACE = Direction.SOUTH;
    static final List<TreatmentMachine> controllers = new ArrayList<>();
    static volatile Throwable error;
    static volatile int ready;
    static int index;
    static boolean joined;
    static long due;
    static boolean moving;

    static void place(ServerPlayer p, TreatmentPlant kind, int idx) {
        var l = p.getServer().overworld();
        var at = site(idx);
        String tier = com.gregtechceu.gtceu.api.GTValues.VN[kind.tier].toLowerCase(java.util.Locale.ROOT)+"_";
        var hatches = new ArrayList<>(List.of(tier+"input_bus",tier+(kind==GENERATOR?"energy_output_hatch":"energy_input_hatch"),tier+"input_hatch"));
        if (kind.itemOut()) hatches.add(tier+"output_bus");
        if (kind.fluidOut()) hatches.add(tier+"output_hatch");
        if (kind.fluids()==2) hatches.add(tier+"input_hatch");
        if (TreatmentMachines.maintenance()) hatches.add("maintenance_hatch");
        for(int y=0;y<kind.height;y++)for(int z=0;z<kind.depth;z++)for(int x=0;x<kind.width;x++){
            var pos=kind.cell(at,FACE,x,y,z);
            char symbol=kind.symbol(x,y,z);
            if (symbol=='H' && hatches.isEmpty())symbol='C';
            var block=switch(symbol){
                case 'S' -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("immersiveastra:"+kind.id)).orElseThrow();
                case 'H' -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("gtceu:"+hatches.remove(0))).orElseThrow();
                case '.', ' ' -> Blocks.AIR;
                default -> TreatmentMachines.part(kind,symbol);
            };
            l.setBlockAndUpdate(pos,block.defaultBlockState());
            var machine=MetaMachine.getMachine(l,pos);
            if(machine!=null) {
                machine.setOwnerUUID(p.getUUID());
                machine.setFrontFacing(z==0?FACE:x==0?Direction.EAST:Direction.WEST);
                if (machine instanceof TreatmentMachine t) controllers.add(t);
            }
        }
        if (kind==GROUT)for(int i=2;i<10;i++)l.setBlockAndUpdate(at.north(2).below(i),TreatmentMachines.part(kind,'T').defaultBlockState());
    }

    static void camera(ServerPlayer p,int i){
        var l=p.getServer().overworld();
        if(i==0){
            p.setGameMode(GameType.SPECTATOR);
            l.setDayTime(3800);
            int depth=industry?83:14;
            for(int x=-15;x<=56;x++)for(int z=-depth;z<=18;z++){
                boolean stripe=industry && (Math.floorMod(x-7,14)==0 || Math.floorMod(z-3,23)==0);
                l.setBlock(BASE.offset(x,-2,z),TreatmentMachines.part(stripe?GROUT:industry?SCRUBBER:PRESS,'C').defaultBlockState(),2);
            }
            var stages=industry?INDUSTRY:TreatmentPlant.values();
            for(int j=0;j<(industry?INDUSTRY.length:4);j++)place(p,stages[j],j);
        } else {
            for(var controller:controllers) System.out.println("IA_PRESENT "+controller.getPos()+" formed="+controller.isFormed());
        }
        var at=site(slot(i));
        if (i>4) i=0;
        double dist=new double[]{7.1,6.8,6,9,1.55}[i];
        double dx=i==4?0:dist*0.61;
        double dy=new double[]{5,4.5,4,6,0.55}[i];
        float pitch=new float[]{16,20,16,15,0}[i];
        p.teleportTo(l,at.getX()+.5+dx,at.getY()+dy-p.getEyeHeight(),at.getZ()+1+dist,i==4?180f:155f,pitch);
    }

    static void tick(Minecraft mc, net.minecraft.server.MinecraftServer s) throws Exception {
        var dir=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if(!Files.isRegularFile(dir.resolve("ia-plant-qa.flag")) ||
                !s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize()
                        .equals(dir.resolve("saves/IA-Cabin")))return;
        if(error!=null)throw new AssertionError(error);
        mc.options.hideGui=true;
        if(System.currentTimeMillis()<due)return;
        if (!joined) {
            joined=true;
            industry=Files.isRegularFile(s.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("ia-industry-qa.flag"));
            s.execute(()->{
                var p=s.getPlayerList().getPlayers().get(0);
                p.setGameMode(GameType.SPECTATOR);
                p.teleportTo(s.overworld(),BASE.getX()+5.0,BASE.getY()+4.5,BASE.getZ()+10,155,16);
            });
            due=System.currentTimeMillis()+8500;
            return;
        }
        int shots=industry?INDUSTRY.length+1:NAMES.length;
        if (industry && index==shots && ready==shots) {
            ready=-1;
            s.execute(()->{
                var player=s.getPlayerList().getPlayers().get(0);
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(s.overworld(),BASE.getX()+1.5,BASE.getY()-1,BASE.getZ()+7.5,170,-5);
                ready=shots+1;
            });
            due=System.currentTimeMillis()+2500;
            return;
        }
        if(index==shots && ready!=-1){
            System.out.println("ECO_CLIENT COMPLETE");
            mc.stop();
            index++;
            return;
        }
        if(index>=shots)return;
        if(!moving){
            moving=true;
            int i=index;
            s.execute(()->{try{
                camera(s.getPlayerList().getPlayers().get(0),i);
                due=System.currentTimeMillis()+(i==0?9500:3200);
                ready=i+1;
            }catch(Throwable t){error=t;}});
        }else if(ready==index+1 && mc.screen==null && System.currentTimeMillis()>=due){
            var pos=site(slot(index));
            var part=MetaMachine.getMachine(mc.level,pos);
            if (!(part instanceof TreatmentMachine machine) || !machine.isFormed())
                throw new AssertionError("No client controller at "+pos+" "+part);
            System.out.println("IA_CLIENT_FORMED "+pos);
            EcoPreview.shot(mc,index<NAMES.length ? NAMES[index] : INDUSTRY[slot(index)].id);
            index++;
            moving=false;
            due=System.currentTimeMillis()+1200;
        }
    }
}
