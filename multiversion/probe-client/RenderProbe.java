package test;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import java.io.File;
import java.util.ArrayList;

@EventBusSubscriber(modid="gcyr", value=Dist.CLIENT)
public class RenderProbe {
    static int frames;
    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        var mc = Minecraft.getInstance();
        if (!(event.getScreen() instanceof TitleScreen) || mc.getOverlay()!=null || ++frames < 10) return;
        var gui=event.getGuiGraphics();
        gui.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
        var ids = new ArrayList<ResourceLocation>();
        BuiltInRegistries.ITEM.keySet().stream().filter(k -> k.getNamespace().equals("immersiveastra")).sorted().forEach(ids::add);
        gui.fill(0,0,gui.guiWidth(),gui.guiHeight(),0xff111b26);
        gui.drawString(mc.font,"ASTRA   /   1.21.1     ORBITAL FLIGHT    +    "+ids.size()+" ITEMS",16,14,0xff88e9cb);
        var screen = new cn.minerealms.ImmersiveAstra.hv.client.LaunchScreen(
                new cn.minerealms.ImmersiveAstra.hv.MissionControl.Panel(new net.minecraft.core.BlockPos(8,225,-4), 1, "C-20", "CHEMICAL", true));
        screen.init(mc,gui.guiWidth(), gui.guiHeight());
        gui.pose().pushPose();
        gui.pose().translate(161, -25, 0);
        screen.render(gui,0,0,0);
        gui.pose().popPose();
        gui.flush();
        gui.pose().pushPose();gui.pose().scale(.64f,.64f,1);int ix=0;
        for (var id: ids) {
            int x=16+(ix%24)*19, y=54+ix/24*19;
            gui.fill(x,y,x+18,y+18,0xff203446);
            var stack=BuiltInRegistries.ITEM.get(id).getDefaultInstance();
            gui.renderItem(stack,x+1,y+1);
            if(frames==15 && stack.isEmpty()) System.out.println("MISSING_ITEM "+id);
            if(frames==15 && mc.getItemRenderer().getModel(stack,null,null,0)==mc.getModelManager().getMissingModel())
                System.out.println("MISSING_ITEM_MODEL "+id);
            ix++;
        }
        gui.flush();
        gui.pose().popPose();if (frames==20) {
            try (var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                shot.writeToFile(new File(mc.gameDirectory,"astra-modules.png"));
                System.out.println("ASTRA_RENDER_OK "+ids.size());
            } catch(Exception e){ e.printStackTrace(); }
        }
        if (frames==22) {
            try {
                var data = new net.minecraft.nbt.CompoundTag();
                var specs = new net.minecraft.nbt.ListTag();
                for (var n : cn.minerealms.ImmersiveAstra.workflow.WorkflowNodes.all()) specs.add(n.view());
                data.put("Palette",specs);
                data.putBoolean("CanEdit",true);
                data.putString("Graph", """
                {"schema":1,"name":"C-20  /  轨道补给","nodes":[
                  {"id":"a","type":"manual","x":0,"y":0,"params":{}},
                  {"id":"b","type":"freight_request","x":185,"y":0,"params":{"value":32,"timeout":24000}},
                  {"id":"c","type":"freight_wait","x":370,"y":0,"params":{"milestone":"complete","timeout":36000}}],
                 "links":[{"from":"a","out":"next","to":"b","in":"in"},{"from":"b","out":"next","to":"c","in":"in"},
                          {"from":"b","out":"request","to":"c","in":"request"}]}
                """);
                var ctor=cn.minerealms.ImmersiveAstra.client.workflow.WorkflowScreen.class.getDeclaredConstructor(net.minecraft.nbt.CompoundTag.class);
                ctor.setAccessible(true);
                var panel=ctor.newInstance(data);
                panel.init(mc,gui.guiWidth(),gui.guiHeight());
                gui.flush();
                com.mojang.blaze3d.systems.RenderSystem.clear(256, Minecraft.ON_OSX);
                gui.fill(0,0,gui.guiWidth(),gui.guiHeight(),0xff101922);
                gui.flush();
                panel.render(gui,0,0,0);
                gui.flush();
                try(var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
                    shot.writeToFile(new File(mc.gameDirectory,"astra-workflow.png"));
                    System.out.println("ASTRA_WORKFLOW_RENDER_OK");
                }
            } catch(Exception ex){ex.printStackTrace();}
        }
        if(frames>23) mc.stop();
    }
}
