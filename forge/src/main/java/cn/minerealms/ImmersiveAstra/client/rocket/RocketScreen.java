package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.gui.ConsoleSkin;
import cn.minerealms.ImmersiveAstra.rocket.MissionPhase;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static cn.minerealms.ImmersiveAstra.client.rocket.CockpitButton.Symbol.*;

public final class RocketScreen extends FlightConsole {
    private final RocketEntity rocket;
    private CockpitButton launch, hold, restraints, attitude, deorbit;

    public RocketScreen(RocketEntity rocket) {
        super(Component.translatable("immersiveastra.panel"), 228);
        this.rocket = rocket;
    }

    @Override
    protected void init() {
        super.init();
        int column = (panelWidth - 26) / 2;
        int right = 16 + column;
        launch = control(10, 151, column, "immersiveastra.launch", LAUNCH, true, b -> RocketClient.action(1));
        hold = control(right, 151, column, "immersiveastra.hold", HOLD, false, b -> RocketClient.action(7));
        restraints = control(10, 176, column, "immersiveastra.restraints", HARNESS, false, b -> {
            RocketClient.action(2);
            onClose();
        });
        attitude = control(right, 176, column, "immersiveastra.attitude", ATTITUDE, false, b -> RocketClient.action(4));
        deorbit = control(10, 201, column, "immersiveastra.deorbit", RETURN, true, b -> RocketClient.action(3));
        control(right, 201, column, "immersiveastra.lights", LIGHTS, false, b -> RocketClient.action(5));
        refreshControls();
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.player.getVehicle() != rocket) {
            onClose();
            return;
        }
        refreshControls();
    }

    private void refreshControls() {
        MissionPhase phase = rocket.phase();
        launch.active = phase == MissionPhase.PAD;
        hold.active = phase == MissionPhase.COUNTDOWN;
        restraints.active = phase == MissionPhase.PAD || phase == MissionPhase.LANDED || phase == MissionPhase.ORBIT;
        attitude.active = phase == MissionPhase.ORBIT;
        deorbit.active = phase == MissionPhase.ORBIT && rocket.telemetry().getBoolean("SafeOrbit");
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        CompoundTag telemetry = rocket.telemetry();
        MissionPhase phase = rocket.phase();
        frame(g, Component.translatable("immersiveastra.phase." + phase.name().toLowerCase(Locale.ROOT)),
                phase == MissionPhase.DEBRIS);

        String mode = telemetry.getString("TelemetryMode");
        boolean navigation = telemetry.getBoolean("NavigationValid");
        boolean safeOrbit = telemetry.getBoolean("SafeOrbit");
        Component position = position(telemetry, mode, navigation);
        Component orbit = orbit(telemetry, navigation);
        Component summary = Component.translatable(switch (mode) {
            case "RETURN" -> "immersiveastra.return_status";
            case "SURFACE" -> "immersiveastra.surface_status";
            default -> safeOrbit ? "immersiveastra.orbit_safe" : "immersiveastra.orbit_pending";
        });
        inset(g, 10, 36, panelWidth - 20, 48);
        text(g, position, 18, 42, panelWidth - 36, ConsoleSkin.TEXT);
        text(g, orbit, 18, 53, panelWidth - 36, ConsoleSkin.MUTED);
        text(g, summary, 18, 66, (panelWidth - 36) * 3 / 5, safeOrbit ? ConsoleSkin.TEAL : ConsoleSkin.MUTED);
        Component time = Component.translatable("immersiveastra.time", telemetry.getInt("MissionTicks") / 20);
        text(g, time, Math.max(panelWidth * 3 / 5, panelWidth - 18 - font.width(time)), 66,
                panelWidth * 2 / 5 - 18, ConsoleSkin.MUTED);

        drawResource(g, telemetry, 0, "Fuel", "fuel", ConsoleSkin.AMBER);
        drawResource(g, telemetry, 1, "Rcs", "rcs", ConsoleSkin.TEAL);
        drawResource(g, telemetry, 2, "Power", "power", ConsoleSkin.TEAL);

        text(g, Component.translatable("immersiveastra.environment", fixed(telemetry.getDouble("Pressure"), 1),
                fixed(telemetry.getDouble("Oxygen") * 100, 0), fixed(telemetry.getDouble("Heat") * 100, 0)),
                15, 127, panelWidth - 30, ConsoleSkin.TEXT);
        text(g, Component.translatable(rocket.isCabinFree() ? "immersiveastra.free" : "immersiveastra.seated"),
                15, 138, panelWidth - 30, ConsoleSkin.MUTED);
        super.render(g, mouseX, mouseY, partial);
    }

    private void drawResource(GuiGraphics g, CompoundTag telemetry, int column, String field, String label, int color) {
        double value = telemetry.contains(field) ? telemetry.getDouble(field) : Double.NaN;
        metric(g, column, 88, Component.translatable("immersiveastra.console.metric." + label),
                Double.isFinite(value) ? fixed(value * 100, 0) + "%" : "--", value, color);
    }

    private static Component position(CompoundTag t, String mode, boolean navigation) {
        if (navigation) {
            return Component.translatable("immersiveastra.navigation",
                    fixed(t.getDouble("Altitude") / 1000, 1), fixed(t.getDouble("Speed"), 0));
        }
        if ("ORBIT".equals(mode)) {
            return Component.translatable("immersiveastra.nav_unavailable");
        }
        double verticalSpeed = t.getDouble("WorldVerticalSpeed");
        String vertical = Double.isFinite(verticalSpeed) ? String.format(Locale.ROOT, "%+.1f", verticalSpeed) : "--";
        return t.getBoolean("RadarValid")
                ? Component.translatable("immersiveastra.radar", fixed(t.getDouble("RadarAltitude"), 1), vertical)
                : Component.translatable("immersiveastra.radar_unavailable", vertical);
    }

    private static Component orbit(CompoundTag t, boolean navigation) {
        if (t.getBoolean("OrbitAvailable")) {
            return Component.translatable("immersiveastra.orbit",
                    fixed(t.getDouble("Periapsis") / 1000, 1), fixed(t.getDouble("Apoapsis") / 1000, 1));
        }
        return navigation ? Component.translatable("immersiveastra.orbit_unavailable")
                : Component.translatable("immersiveastra.world_motion", fixed(t.getDouble("WorldSpeed"), 1));
    }
}
