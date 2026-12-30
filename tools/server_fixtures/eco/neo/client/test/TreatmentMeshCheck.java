package test;

import cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachines;
import cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.client.Minecraft;

import static cn.minerealms.ImmersiveAstra.environment.industry.TreatmentPlant.CLIMATE;
import static test.PlantPreview.BASE;
import static test.PlantPreview.FACE;

/** NeoForge client only. Run against the four physical structures assembled by PlantPreview. */
public final class TreatmentMeshCheck {
    private TreatmentMeshCheck() {}

    static void verify(Minecraft mc, int i) {
        var kind=TreatmentPlant.values()[i];
        var l=mc.level;
        var at=BASE.east(14*i);
        int inspected=0;
        for(int y=0;y<=1;y++)for(int x=0;x<kind.width;x++)for(int z=0;z<kind.depth;z++){
            var pp=kind.cell(at,FACE,x,y,z);
            var gt=MetaMachine.getMachine(l,pp);
            if(gt==null)continue;
            var face=gt.getFrontFacing();
            var state=l.getBlockState(pp);
            var model=mc.getBlockRenderer().getBlockModel(state);
            var data=model.getModelData(l,pp,state,net.neoforged.neoforge.client.model.data.ModelData.EMPTY);
            var rng=l.getRandom();
            var faces=new java.util.ArrayList<String>();
            for(var layer:model.getRenderTypes(state,rng,data)){
                for(var quad:model.getQuads(state,face,rng,data,layer))faces.add(quad.getSprite().contents().name().toString());
                for(var quad:model.getQuads(state,null,rng,data,layer))if(quad.getDirection()==face)faces.add(quad.getSprite().contents().name().toString());
            }
            if(faces.stream().noneMatch(s->s.contains("machine_casing_"+kind.texture))
                    || faces.stream().noneMatch(s->s.contains("overlay")))
                throw new AssertionError("Wrong hatch or controller face "+pp+" "+state+" "+faces);
            inspected++;
        }
        int expected=1+(kind.outputs()?5:kind==CLIMATE?4:3)+(TreatmentMachines.maintenance()?1:0);
        if(inspected!=expected)throw new AssertionError("Expected "+expected+" machines for "+kind+" but saw "+inspected);
        System.out.println("IA_MESH "+kind+" parts="+inspected);
    }
}
