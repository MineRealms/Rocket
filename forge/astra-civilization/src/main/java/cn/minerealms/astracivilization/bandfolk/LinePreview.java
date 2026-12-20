package cn.minerealms.astracivilization.bandfolk;

import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A local ghost view. No fake block entities or client-side world writes. */
@Mod.EventBusSubscriber(modid=Bandfolk.ID,value=Dist.CLIENT)
public final class LinePreview {
    private record Ghost(BandNetwork.Marker mark,ItemStack item,Direction face) {}
    private static List<Ghost> ghosts = List.of();
    private static ClientLevel world;
    private static long until;

    static void show(BandNetwork.Preview packet) {
        var level=Minecraft.getInstance().level;
        if (level==null || !level.dimension().location().equals(packet.dimension())) return;
        world=packet.cells().isEmpty()?null:level;
        until=level.getGameTime()+2400;
        ghosts=packet.cells().stream().limit(LinePlan.LIMIT).map(mark -> {
            Direction front = Direction.UP;
            for (var key:mark.state().getProperties())
                if (key instanceof DirectionProperty facing && key.getName().equals("facing")) front=mark.state().getValue(facing);
            return new Ghost(mark,new ItemStack(mark.state().getBlock()),front);
        }).toList();
    }

    @SubscribeEvent
    public static void logout(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        ghosts=List.of();
        world=null;
    }

    @SubscribeEvent
    public static void label(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (ghosts.isEmpty() || mc.level!=world || mc.player==null || mc.options.hideGui || mc.screen!=null) return;
        var eye=mc.player.getEyePosition();
        var end=eye.add(mc.player.getLookAngle().scale(10));
        double distance=Double.POSITIVE_INFINITY;
        Ghost selected=null;
        for (var ghost:ghosts) {
            var hit=new AABB(ghost.mark.pos()).clip(eye,end);
            if (hit.isPresent() && eye.distanceToSqr(hit.get())<distance) {
                selected=ghost;
                distance=eye.distanceToSqr(hit.get());
            }
        }
        if (selected==null) return;
        var gui=event.getGuiGraphics();
        var text=selected.item.getHoverName().copy().append("  "+selected.mark.pos().toShortString());
        int x=gui.guiWidth()/2, y=gui.guiHeight()-63, r=mc.font.width(text)/2+5;
        gui.fill(x-r,y-3,x+r,y+11,0xbb11191e);
        gui.drawCenteredString(mc.font,text,x,y,0xff000000|selected.mark.color());
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || ghosts.isEmpty()) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.level!=world || world.getGameTime()>until) {
            ghosts=List.of(); world=null; return;
        }
        if (mc.options.hideGui) return;
        var camera=event.getCamera().getPosition();
        var pose=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-camera.x,-camera.y,-camera.z);
        for (var ghost:ghosts) {
            var pos=ghost.mark.pos();
            if (!pos.closerToCenterThan(camera,48)) continue;
            pose.pushPose();
            pose.translate(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5);
            pose.scale(.76f,.76f,.76f);
            // GT's untransformed inventory model faces north. The pipe inventory model runs along Z.
            int links=ghost.mark.links();
            if (links!=0) {
                if ((links & (LinePlan.bit(Direction.EAST)|LinePlan.bit(Direction.WEST)))!=0)
                    pose.mulPose(Axis.YP.rotationDegrees(90));
                else if ((links & (LinePlan.bit(Direction.NORTH)|LinePlan.bit(Direction.SOUTH)))==0)
                    pose.mulPose(Axis.XP.rotationDegrees(90));
            } else if (ghost.face.getAxis().isHorizontal())
                pose.mulPose(Axis.YP.rotationDegrees(180-ghost.face.toYRot()));
            mc.getItemRenderer().renderStatic(ghost.item,ItemDisplayContext.NONE,LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
            pose.popPose();
        }
        buffers.endBatch();
        var lines=buffers.getBuffer(RenderType.lines());
        for (var ghost:ghosts) {
            var pos=ghost.mark.pos();
            if (!pos.closerToCenterThan(camera,48)) continue;
            int color=ghost.mark.color();
            LevelRenderer.renderLineBox(pose,lines,new AABB(pos).inflate(.002),
                    (color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,.95f);
            for (var side:Direction.values()) {
                if ((ghost.mark.links() & LinePlan.bit(side))==0) continue;
                var center=pos.getCenter();
                var branch=new AABB(center,center.relative(side,.5)).inflate(.07);
                LevelRenderer.renderLineBox(pose,lines,branch,.82f,.97f,1f,1f);
            }
            if (ghost.face.getAxis().isHorizontal()) {
                var tip=pos.getCenter().relative(ghost.face,.5);
                LevelRenderer.renderLineBox(pose,lines,AABB.ofSize(tip,.15,.15,.15),1f,1f,1f,1f);
            }
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}
