package cn.minerealms.ImmersiveAstra.client.lighting;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.lighting.FixtureBlock;
import cn.minerealms.ImmersiveAstra.station.lighting.FixtureEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A fixed-cost list for the RocketFlow extension; Minecraft block light works independently. */
@Mod.EventBusSubscriber(modid = ExampleMod.MODID, value = Dist.CLIENT)
public final class LampShaderLights {
    public static final int MAX_LIGHTS = 6;
    private static final int RANGE = 14;
    private static List<Source> visible = List.of();
    private static net.minecraft.client.multiplayer.ClientLevel lastLevel;

    private record Source(Vec3 point, Vector3f color) {}

    private LampShaderLights() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level != lastLevel || mc.player == null) {
            lastLevel = level;
            visible = List.of();
        }
        if (level == null || mc.player == null || level.getGameTime() % 5 != 0
                || !cn.minerealms.ImmersiveAstra.client.render.ShaderpackBridge.isActive()) return;

        var eye = mc.gameRenderer.getMainCamera().getPosition();
        var candidates = new ArrayList<Source>();
        int minX = ((int) Math.floor(eye.x) - RANGE) >> 4, maxX = ((int) Math.floor(eye.x) + RANGE) >> 4;
        int minZ = ((int) Math.floor(eye.z) - RANGE) >> 4, maxZ = ((int) Math.floor(eye.z) + RANGE) >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            var chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            for (var entry : chunk.getBlockEntities().entrySet()) {
                if (!(entry.getValue() instanceof FixtureEntity lamp) || lamp.isRemoved()) continue;
                var state = lamp.getBlockState();
                if (!(state.getBlock() instanceof FixtureBlock) || state.getValue(FixtureBlock.LEVEL) == 0
                        || !FixtureBlock.root(entry.getKey(), state).equals(entry.getKey())) continue;
                var normal = state.getValue(FixtureBlock.FACING);
                var span = Vec3.atLowerCornerOf(FixtureBlock.axis(state).getNormal()).scale((lamp.size() - 1) * 0.5);
                var point = Vec3.atCenterOf(entry.getKey()).add(span).add(normal.getStepX() * 0.63,
                        normal.getStepY() * 0.63, normal.getStepZ() * 0.63);
                if (point.distanceToSqr(eye) > RANGE * RANGE) continue;
                int rgb = lamp.color();
                float intensity = state.getValue(FixtureBlock.LEVEL) / 4F;
                candidates.add(new Source(point, new Vector3f(energy(rgb >> 16 & 255),
                        energy(rgb >> 8 & 255), energy(rgb & 255)).mul(intensity)));
            }
        }

        candidates.sort(Comparator.comparingDouble(source -> source.point().distanceToSqr(eye)));
        var selected = new ArrayList<Source>(MAX_LIGHTS);
        var forward = mc.gameRenderer.getMainCamera().getLookVector();
        var ahead = eye.add(forward.x() * 8, forward.y() * 8, forward.z() * 8);
        var surface = level.clip(new ClipContext(eye, ahead, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        // Also test light reaching the visible wall/floor when the emitter is hidden around a corner.
        Vec3 receiver = surface.getType() == HitResult.Type.BLOCK
                ? surface.getLocation().add(Vec3.atLowerCornerOf(surface.getDirection().getNormal()).scale(0.05)) : null;
        for (int index = 0; index < Math.min(candidates.size(), 16) && selected.size() < MAX_LIGHTS; index++) {
            var source = candidates.get(index);
            var hit = level.clip(new ClipContext(eye, source.point(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mc.player));
            boolean reachesSurface = hit.getType() != HitResult.Type.MISS && receiver != null
                    && receiver.distanceToSqr(source.point()) < 81
                    && level.clip(new ClipContext(receiver, source.point(), ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
            if (hit.getType() == HitResult.Type.MISS || reachesSurface) selected.add(source);
        }
        visible = List.copyOf(selected);
    }

    private static float energy(int component) {
        return 0.14F + 0.86F * (component / 255F) * (component / 255F);
    }

    public static int count() {
        return visible.size();
    }

    public static Vector3f position(int index) {
        if (index >= visible.size()) return new Vector3f();
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        var offset = visible.get(index).point().subtract(eye);
        return new Vector3f((float) offset.x, (float) offset.y, (float) offset.z);
    }

    public static Vector3f color(int index) {
        return index < visible.size() ? visible.get(index).color() : new Vector3f();
    }
}
