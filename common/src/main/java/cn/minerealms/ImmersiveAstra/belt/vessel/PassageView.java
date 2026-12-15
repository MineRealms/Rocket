package cn.minerealms.ImmersiveAstra.belt.vessel;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL30;

/** Hold the last composited color frame across the short vanilla level replacement.
 * Keep the vanilla readiness screen ticking, including its timeout and server handshake. */
final class PassageView {
    private static final String CABIN="immersiveastra:vessel_interiors";
    private static RenderTarget frame;
    private static ClientPacketListener connection;
    private static String source, destination;
    private static BlockPos at;
    private static long started;
    private static int rendered;
    private static boolean arrived;

    static void begin(CompoundTag tag){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getConnection()==null||!mc.player.isAlive())return;
        String from=tag.getString("passageFrom"),to=tag.getString("passageTo");
        if(!from.equals(mc.level.dimension().location().toString())||from.equals(to)
                || !(CABIN.equals(from)||CABIN.equals(to)))return;
        clear();
        var main=mc.getMainRenderTarget();
        if(main.width<1||main.height<1)return;
        int read=GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try{
            frame=new TextureTarget(main.width,main.height,false,Minecraft.ON_OSX);
            copy(main,frame);
            connection=mc.getConnection();
            source=from;destination=to;at=BlockPos.of(tag.getLong("passageAt"));
            started=System.nanoTime();
        }catch(RuntimeException failure){
            clear();
            com.mojang.logging.LogUtils.getLogger().warn("Dock frame unavailable",failure);
        }finally{
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
        }
    }

    private static void copy(RenderTarget from,RenderTarget to){
        boolean scissor=GL30.glIsEnabled(GL30.GL_SCISSOR_TEST);
        int read=GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw=GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        try{
            if(scissor)GL30.glDisable(GL30.GL_SCISSOR_TEST);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,from.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,to.frameBufferId);
            GL30.glBlitFramebuffer(0,0,from.width,from.height,0,0,to.width,to.height,
                    GL30.GL_COLOR_BUFFER_BIT,GL30.GL_NEAREST);
        }finally{
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);
            if(scissor)GL30.glEnable(GL30.GL_SCISSOR_TEST);
        }
    }

    private static boolean active(){
        if(frame==null)return false;
        var mc=Minecraft.getInstance();
        if(mc.level!=null&&mc.getConnection()==connection&&System.nanoTime()-started<3_000_000_000L){
            String here=mc.level.dimension().location().toString();
            if(destination.equals(here)){arrived=true;return true;}
            if(!arrived&&source.equals(here))return true;
        }
        clear();
        return false;
    }

    static void tick(){active();}

    static boolean screen(Screen screen){
        if(!(screen instanceof ReceivingLevelScreen || screen instanceof ProgressScreen)||!active())return false;
        copy(frame,Minecraft.getInstance().getMainRenderTarget());
        return true;
    }

    static void render(){
        if(!active()||!arrived)return;
        var mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.player==null)return;
        if(mc.player.position().distanceToSqr(Vec3.atCenterOf(at))<64 && mc.level.hasChunkAt(at)){
            if(++rendered>=2 && (VesselRendering.ready(at)||System.nanoTime()-started>800_000_000L)){
                clear();return;
            }
        }
        copy(frame,mc.getMainRenderTarget());
    }

    private static void clear(){
        if(frame!=null){
            int read=GL30.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int draw=GL30.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int id=frame.frameBufferId;
            try{frame.destroyBuffers();}
            finally{
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read==id?0:read);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw==id?0:draw);
            }
        }
        frame=null;connection=null;source=null;destination=null;at=null;rendered=0;arrived=false;
    }

    private PassageView(){}
}
