package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector4f;

/** Local pilot only. Read-only targeting, no inputs, entity creation or client-side firing. */
@EventBusSubscriber(modid = Astra.MOD_ID, value = Dist.CLIENT)
public final class WeaponSight {
    private static final int CYAN = 0xff65faff, GOLD = 0xffffcf65, RED = 0xffff6656;
    private static final int WHITE = 0xfffcffff, INK = 0xc00b1722;
    private static final int BLUE = 0xff4199ff, ICE = 0xffa4d6ff, AZURE = 0xff64b3ff;
    private static long sampledAt;
    private static int mountId = -1;
    private static boolean target, projected;
    private static int distance;
    private static float u, v;
    private static ImpactBomb.Prediction prediction;

    private WeaponSight() {}

    private static boolean active(Minecraft mc) {
        var p = mc.player;
        return p != null && mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson()
                && !mc.options.hideGui && mc.screen == null && p.isAlive() && !p.isSpectator()
                && MountControls.occupied(p) && p.getVehicle().getFirstPassenger() == p;
    }

    @SubscribeEvent
    public static void crosshair(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.CROSSHAIR) && active(Minecraft.getInstance()))
            event.setCanceled(true);
    }

    private static boolean outsideArc(Entity mount, float pitch) {
        return mount instanceof MountedGun gun && !MountedGun.inArc(gun.antiAir(), pitch)
                || mount instanceof ArmoredVehicle && !ArmoredVehicle.inArc(pitch)
                || mount instanceof Aircraft plane && !plane.inArc(pitch);
    }

    // Do at most one collision query per game tick. Do not retain any level or entity references.
    private static void sample(Player pilot, Entity mount) {
        long now = mount.level().getGameTime();
        if (mountId == mount.getId() && sampledAt == now) return;
        mountId = mount.getId();
        sampledAt = now;
        if (mount instanceof Aircraft plane && plane.bomber()) {
            prediction = ImpactBomb.predict(plane);
            return;
        }
        if (outsideArc(mount, pilot.getXRot())) {
            target = false;
            distance = -1;
            return;
        }
        int range = mount instanceof MountedGun gun ? gun.range()
                : mount instanceof ArmoredVehicle ? AirWeapons.FIELD_RANGE : AirWeapons.RANGE;
        var aim = AirWeapons.aim(mount.level(), mount, pilot, pilot.getLookAngle(), range);
        target = aim.hit() != null;
        distance = target || aim.terrain() ? Math.round((float) pilot.getEyePosition().distanceTo(aim.end())) : -1;
    }

    // Reproject each frame using the world pass, including camera roll, aspect ratio and FOV.
    @SubscribeEvent
    public static void project(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        projected = false;
        var mc = Minecraft.getInstance();
        if (!active(mc) || !(mc.player.getVehicle() instanceof Aircraft plane) || !plane.bomber()) return;
        sample(mc.player, plane);
        if (prediction.impact() == null) return;
        var delta = prediction.impact().subtract(event.getCamera().getPosition());
        var clip = new Vector4f((float) delta.x, (float) delta.y, (float) delta.z, 1)
                .mul(event.getPoseStack().last().pose()).mul(event.getProjectionMatrix());
        if (clip.w <= 0 || Math.abs(clip.x) >= clip.w || Math.abs(clip.y) >= clip.w) return;
        u = .5f + .5f * clip.x / clip.w;
        v = .5f - .5f * clip.y / clip.w;
        projected = true;
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (mc.player != null && mc.player.getVehicle() instanceof ArmoredVehicle tank
                && mc.getCameraEntity() == mc.player && !mc.options.hideGui && mc.screen == null
                && mc.player.isAlive() && tank.getFirstPassenger() == mc.player) {
            var gui = event.getGuiGraphics();
            gui.drawManaged(() -> TankDashboard.draw(gui, mc.player, tank, partial));
        }
        if (!active(mc)) {
            mountId = -1;
            return;
        }
        var player = mc.player;
        var mount = player.getVehicle();
        sample(player, mount);
        var g = event.getGuiGraphics();
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2;
        long ready = mount instanceof Aircraft a ? a.readyAt()
                : mount instanceof ArmoredVehicle tank ? tank.readyAt() : ((MountedGun) mount).readyAt();
        float delay = Math.max(0, ready - mount.level().getGameTime() - partial);
        int reload = mount instanceof Aircraft a ? a.reloadTicks()
                : mount instanceof ArmoredVehicle ? ArmoredVehicle.RELOAD_TICKS : AirWeapons.SHOT_TICKS;
        float charge = Mth.clamp(1 - delay / reload, 0, 1);
        g.drawManaged(() -> {
            if (mount instanceof Aircraft plane && plane.getY() >= Aircraft.MAX_ALTITUDE - .001)
                label(g, x, y - 45, "ceiling", ICE, Aircraft.MAX_ALTITUDE);
            if (mount instanceof Aircraft plane && plane.bomber()) {
                bomb(g, player, plane, x, y, charge);
            } else {
                sight(g, player, mount, x, y, charge);
            }
        });
    }

    private static void sight(GuiGraphics g, Player pilot, Entity mount, int x, int y, float charge) {
        boolean blocked = outsideArc(mount, pilot.getXRot());
        boolean fighter = mount instanceof Aircraft;
        int color = fighter ? (target ? ICE : BLUE) : blocked ? RED : target ? GOLD : CYAN;
        for (int sign = -1; sign <= 1; sign += 2) {
            line(g, x + sign * 10 - 3, y, 7, 1, color);
            line(g, x + sign * 7, y - 2, 1, 5, color);
        }
        line(g, x, y - 10, 1, 5, color);
        line(g, x, y + 6, 1, 3, color);
        line(g, x, y, 1, 1, fighter ? ICE : blocked ? RED : WHITE);
        if (fighter && blocked) {
            label(g, x, y + 17, "lower", ICE, Aircraft.FIGHTER_ELEVATION);
            return;
        }
        if (blocked) {
            boolean raise = mount instanceof MountedGun gun ? gun.antiAir() : pilot.getXRot() > 0;
            int limit = mount instanceof ArmoredVehicle
                    ? (raise ? -ArmoredVehicle.MAX_DEPRESSION : ArmoredVehicle.MAX_ELEVATION)
                    : (raise ? MountedGun.AA_MIN_ELEVATION : MountedGun.FIELD_MAX_ELEVATION);
            label(g, x, y + 17, raise ? "raise" : "lower", RED, limit);
            return;
        }
        bar(g, x, y + 13, charge, color);
        if (fighter && target) {
            // Keep the target clear. Corner ticks distinguish a hit solution even against a blue sky.
            for (int i = -1; i <= 1; i += 2) for (int j = -1; j <= 1; j += 2) {
                line(g, x + i * 9 - 2, y + j * 9, 5, 1, BLUE);
                line(g, x + i * 11, y + j * 7, 1, 4, BLUE);
            }
        }
        if (distance >= 0) label(g, x, y + 18, "range", fighter ? ICE : color, distance);
    }

    private static void bomb(GuiGraphics g, Player pilot, Aircraft plane, int x, int y, float charge) {
        boolean empty = !pilot.getAbilities().instabuild && AirWeapons.bombAmmo(pilot).isEmpty();
        boolean blocked = prediction.obstructed();
        int color = blocked || empty ? RED : BLUE;
        int px = Math.round(u * g.guiWidth()), py = Math.round(v * g.guiHeight());
        boolean visible = projected && px > 9 && px < g.guiWidth() - 9 && py > 9 && py < g.guiHeight() - 10;
        // Paint all shadows first so adjacent pixels of the diagonal stay bright.
        int radius = visible ? 6 : 4;
        for (int pad = 1; pad >= 0; pad--) {
            int tint = pad == 1 ? INK : color;
            for (int i = -radius; i <= radius; i++) {
                int dy = radius - Math.abs(i);
                int col = (visible ? px : x) + i, row = (visible ? py : y) + dy;
                g.fill(col - pad, row - pad, col + 1 + pad, row + 1 + pad, tint);
                if (visible && dy > 0)
                    g.fill(col - pad, py - dy - pad, col + 1 + pad, py - dy + 1 + pad, tint);
            }
        }
        if (visible) line(g, px, py, 1, 1, ICE);
        // Keep text clear of the moving impact mark when looking down.
        int offset = visible && Math.abs(px - x) < 58 && py > y + 4 && py < y + 38 ? -1 : 1;
        bar(g, x, y + 14 * offset, charge, color);
        int textY = y + (offset > 0 ? 19 : -28);
        if (blocked || empty) label(g, x, textY, blocked ? "bay" : "empty", RED);
        else if (prediction.impact() == null) label(g, x, textY, "unknown", AZURE);
        else label(g, x, textY, visible ? "impact" : "below", ICE,
                Math.round(plane.getY() - prediction.impact().y));
    }

    private static void label(GuiGraphics g, int x, int y, String key, int rgb, Object... args) {
        var text = Component.translatable("sight.immersiveastra." + key, args);
        var font = Minecraft.getInstance().font;
        int left = x - font.width(text) / 2;
        g.fill(left - 3, y - 2, x * 2 - left + 3, y + font.lineHeight + 1, INK);
        g.drawString(font, text, left, y, rgb, false);
    }

    private static void bar(GuiGraphics g, int x, int y, float charge, int color) {
        g.fill(x - 11, y - 1, x + 12, y + 2, INK);
        g.fill(x - 10, y, x - 10 + Math.round(21 * charge), y + 1, color);
    }

    private static void line(GuiGraphics g, int x, int y, int width, int height, int color) {
        g.fill(x - 1, y - 1, x + width + 1, y + height + 1, INK);
        g.fill(x, y, x + width, y + height, color);
    }
}
