package cn.minerealms.ImmersiveAstra.telemetry.client;

import cn.minerealms.ImmersiveAstra.telemetry.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

import java.util.*;

@EventBusSubscriber(modid = "immersiveastra", value = Dist.CLIENT)
public final class TelemetryDisplay {
    private record Frame(CompoundTag data, long received, Object world) {}
    private static final Map<UUID,Frame> FRAMES = new HashMap<>();
    private static final List<String> GROUPS = List.of("pad","flight","station","satellite");

    @SubscribeEvent public static void setup(RegisterMenuScreensEvent event) {
        event.register(TelemetryNetwork.MENU.get(), TelemetryDashboard::new);
        TelemetryNetwork.receiver = TelemetryDisplay::receive;
    }

    private static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (data.contains("menu")) {
            if (mc.player.containerMenu instanceof TelemetryMenu menu && menu.containerId == data.getInt("menu"))
                menu.display = data;
        } else if (data.hasUUID("id") && data.getString("dimension").equals(mc.level.dimension().location().toString())) {
            FRAMES.put(data.getUUID("id"), new Frame(data,System.nanoTime(),mc.level));
        }
    }

    static Component decode(ListTag list, int index) {
        var mc = Minecraft.getInstance();
        return Component.Serializer.fromJson(list.getString(index), mc.level.registryAccess());
    }

    @SubscribeEvent public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { FRAMES.clear(); }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FRAMES.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        long now = System.nanoTime();
        FRAMES.values().removeIf(frame -> now - frame.received > 2_200_000_000L || frame.world != mc.level);
        for (var frame : FRAMES.values()) {
            var data = frame.data;
            var pose = event.getPoseStack();
            if (data.contains("controller")) drawCenter(data,camera,pose);
            else drawWall(data,camera,pose);
        }
    }

    private static void drawCenter(CompoundTag data, Vec3 camera, PoseStack pose) {
        var controller = BlockPos.of(data.getLong("controller"));
        var front = Direction.from3DDataValue(data.getInt("facing"));
        var origin = TelemetryLayout.origin(controller,front);
        var start = Vec3.atCenterOf(origin.relative(front.getOpposite(),23))
                .add(Vec3.atLowerCornerOf(front.getNormal()).scale(.602)).add(0,3.42,0);
        if (camera.subtract(start).dot(Vec3.atLowerCornerOf(front.getNormal())) < 0) return;
        pose.pushPose();
        pose.translate(start.x-camera.x,start.y-camera.y,start.z-camera.z);
        pose.mulPose(Axis.YP.rotationDegrees(-front.toYRot()));
        // The viewing direction is opposite the controller's outward normal.
        pose.translate(-14.4,1.45,0);
        for (int i=0; i<GROUPS.size(); i++) {
            drawLines(pose,data.getList(GROUPS.get(i),Tag.TAG_STRING),3.55f,3.8f,false);
            pose.translate(3.75,0,0);
        }
        pose.translate(1.6,-1.45,0);
        drawLines(pose,data.getList("freight",Tag.TAG_STRING),8.6f,2.8f,false);
        pose.popPose();
    }

    private static void drawWall(CompoundTag data, Vec3 camera, PoseStack pose) {
        var a = BlockPos.of(data.getLong("anchor"));
        boolean east = data.getBoolean("east");
        int w = data.getInt("width"), h = data.getInt("height");
        boolean positive = east ? camera.z>a.getZ()+.5 : camera.x>a.getX()+.5;
        double x = a.getX() + (east ? (positive?1:w-1) : (positive?1.006:-.006));
        double z = a.getZ() + (east ? (positive?1.006:-.006) : (positive?w-1:1));
        pose.pushPose();
        pose.translate(x-camera.x,a.getY()+h-1-camera.y,z-camera.z);
        pose.mulPose(Axis.YP.rotationDegrees(east ? (positive?0:180) : (positive?90:-90)));
        drawLines(pose,data.getList("lines",Tag.TAG_STRING),w-2,h-2,true);
        pose.popPose();
    }

    private static void drawLines(PoseStack pose,ListTag lines,float w,float h,boolean footer) {
        var mc = Minecraft.getInstance();
        float scale = Math.min(h/(12*(lines.size()+2)),w/163);
        pose.pushPose();
        pose.scale(scale,-scale,scale);
        for (int i=0;i<lines.size();i++) {
            Component line = decode(lines,i);
            if (line == null) continue;
            String text = mc.font.plainSubstrByWidth(line.getString(),(int)(w/scale)-4);
            mc.font.drawInBatch(text,2,2+12*i,i==0?0xff78e3f5:0xffd4e8e9,false,pose.last().pose(),
                    mc.renderBuffers().bufferSource(),Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
        }
        if (footer) mc.font.drawInBatch(Component.translatable("astra.telemetry.pointer_help"),
                2,(int)(h/scale)-10,0xff78e3f5,false,pose.last().pose(),mc.renderBuffers().bufferSource(),
                Font.DisplayMode.NORMAL,0,LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
