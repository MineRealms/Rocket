package cn.minerealms.ImmersiveAstra.client.rocket;

import cn.minerealms.ImmersiveAstra.gui.ConsoleSkin;
import cn.minerealms.ImmersiveAstra.hv.HvRocketEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.text.NumberFormat;
import java.util.Locale;

import static cn.minerealms.ImmersiveAstra.client.rocket.CockpitButton.Symbol.*;

public final class LunarFlightScreen extends FlightConsole {
    private final Entity ship;
    private final boolean c20;
    private CockpitButton restraints, primary, lunarPort, cargo, exchange;

    public LunarFlightScreen(Entity ship) {
        super(Component.translatable(ship instanceof HvRocketEntity
                ? "immersiveastra.console.vehicle.c20" : "immersiveastra.console.vehicle.lander"), 219);
        this.ship = ship;
        c20 = ship instanceof HvRocketEntity;
    }

    @Override
    protected void init() {
        super.init();
        int column = (panelWidth - 26) / 2;
        restraints = control(10, 165, column, "immersiveastra.restraints", HARNESS, false, b -> {
            LunarFlightClient.action(2);
            onClose();
        });
        primary = control(16 + column, 165, column, "immersiveastra.lunar.flight.descent", LAUNCH, true, b -> {
            LunarFlightClient.action(primaryAction());
            onClose();
        });
        if (c20) {
            lunarPort = control(10, 190, column, "immersiveastra.lunar.carrier.transfer", COCKPIT, false, b -> {
                LunarFlightClient.action(4);
                onClose();
            });
        }
        cargo = control(c20 ? 16 + column : 10, 190, column, c20 ? "immersiveastra.cargo.title"
                : "immersiveastra.lunar.cargo.title", COCKPIT, false, b -> {
            LunarFlightClient.action(5);
            onClose();
        });
        if (!c20) exchange = control(16 + column, 190, column, "immersiveastra.lunar.cargo.from_carrier",
                COCKPIT, false, b -> {
                    LunarFlightClient.action(6);
                    onClose();
                });
        refreshControls();
    }

    private int primaryAction() {
        String phase = LunarFlightClient.state(ship).getString("Phase");
        return c20 ? phase.equals("PAD") ? 1 : 3 : phase.equals("FAILED") ? 7 : phase.equals("LANDED") ? 3 : 1;
    }

    private void refreshControls() {
        CompoundTag telemetry = LunarFlightClient.state(ship);
        String phase = telemetry.getString("Phase");
        boolean pad = phase.equals("PAD");
        boolean landed = phase.equals("LANDED");
        boolean owner = minecraft != null && minecraft.player != null && telemetry.hasUUID("Owner")
                && telemetry.getUUID("Owner").equals(minecraft.player.getUUID());
        if (lunarPort != null) {
            lunarPort.visible = telemetry.getBoolean("LunarPort");
            lunarPort.active = owner && LunarFlightClient.free(ship);
        }
        cargo.active = owner && (c20 ? pad || landed || telemetry.getInt("Docking") == 3
                : landed || phase.equals("DOCKED") || phase.equals("FAILED"));
        if (exchange != null) {
            exchange.visible = phase.equals("DOCKED") && telemetry.hasUUID("Carrier");
            exchange.active = owner && exchange.visible;
            exchange.setMessage(Component.translatable(telemetry.getBoolean("ReturnedFromSurface")
                    ? "immersiveastra.lunar.cargo.to_carrier" : "immersiveastra.lunar.cargo.from_carrier"));
        }
        restraints.active = owner && LunarFlightClient.exitPhase(ship);
        String command = c20 ? pad ? "immersiveastra.hv.action.launch" : "immersiveastra.station.action.earth"
                : phase.equals("FAILED") ? "immersiveastra.lunar.cargo.evacuate"
                : landed ? "immersiveastra.lunar.flight.ascent" : "immersiveastra.lunar.flight.descent";
        primary.setMessage(Component.translatable(command));
        primary.setSymbol((c20 ? pad : landed) ? LAUNCH : RETURN);
        primary.active = owner && (c20 ? (pad && telemetry.getBoolean("Loaded") && !telemetry.getBoolean("Free"))
                || telemetry.getInt("Docking") == 3 : phase.equals("DOCKED") || landed || phase.equals("FAILED"));
        primary.setTooltip(!c20 && landed && !telemetry.getBoolean("Sampled")
                ? Tooltip.create(Component.translatable("immersiveastra.lunar.surface.sample_hint")) : null);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.player.getVehicle() != ship || ship.isRemoved()) {
            onClose();
            return;
        }
        refreshControls();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        CompoundTag t = LunarFlightClient.state(ship);
        String phase = t.getString("Phase");
        String failure = t.getString("Failure");
        frame(g, phase.isEmpty() ? Component.literal("--")
                : Component.translatable("immersiveastra.lunar.flight.phase." + phase.toLowerCase(Locale.ROOT)),
                !failure.isEmpty());

        String docking = c20 ? switch (t.getInt("Docking")) {
            case 1 -> "approach";
            case 2 -> "capture";
            case 3 -> "docked";
            default -> "free";
        } : phase.equals("DOCKED") ? "docked" : "free";

        inset(g, 10, 36, panelWidth - 20, 32);
        text(g, Component.translatable("immersiveastra.lunar.flight.altitude", number(t, "Altitude")),
                18, 42, panelWidth - 36, ConsoleSkin.TEXT);
        text(g, Component.translatable("immersiveastra.lunar.flight.docking." + docking),
                18, 54, panelWidth - 36, ConsoleSkin.TEAL);

        metric(g, 0, 73, Component.translatable("immersiveastra.console.metric.fuel"),
                quantity(t, "Propellant", " kg"), Double.NaN, ConsoleSkin.AMBER);
        metric(g, 1, 73, Component.translatable("immersiveastra.console.metric.power"),
                quantity(t, "Energy", " EU"), Double.NaN, ConsoleSkin.TEAL);
        metric(g, 2, 73, Component.translatable("immersiveastra.console.metric.oxygen"),
                number(t, c20 ? "CabinOxygen" : "Oxygen"), Double.NaN, ConsoleSkin.TEAL);

        inset(g, 10, 113, panelWidth - 20, 46);
        boolean free = LunarFlightClient.free(ship);
        text(g, Component.translatable(free ? "immersiveastra.free" : "immersiveastra.seated"),
                18, 119, panelWidth - 36, ConsoleSkin.TEXT);
        if (free) {
            text(g, LunarFlightClient.exitMessage(ship), 18, 130, panelWidth - 36, ConsoleSkin.MUTED);
        }
        int alertY = free ? 143 : 132;
        if (!failure.isEmpty()) {
            text(g, Component.translatable("immersiveastra.lunar.flight.failure", failure),
                    18, alertY, panelWidth - 36, ConsoleSkin.FAULT);
        }
        super.render(g, mouseX, mouseY, partial);
        if (!failure.isEmpty() && mouseX >= left + 10 && mouseX < left + panelWidth - 10
                && mouseY >= top + alertY - 2 && mouseY < top + alertY + 11) {
            g.renderTooltip(font, Component.translatable("immersiveastra.lunar.flight.failure", failure), mouseX, mouseY);
        }
    }

    private static String quantity(CompoundTag t, String key, String units) {
        return t.contains(key) && Double.isFinite(t.getDouble(key)) ? number(t, key) + units : "--";
    }

    private static String number(CompoundTag t, String key) {
        double value = t.getDouble(key);
        if (!t.contains(key) || !Double.isFinite(value)) {
            return "--";
        }
        NumberFormat format = NumberFormat.getNumberInstance(Locale.ROOT);
        format.setMaximumFractionDigits(1);
        return format.format(value);
    }
}
