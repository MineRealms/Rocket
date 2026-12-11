package cn.minerealms.ImmersiveAstra.telemetry;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;

import java.util.List;
import java.util.function.Consumer;

public final class TelemetryScreenNetwork {
    public static final List<String> SCREENS = List.of("pad", "flight", "station", "satellite");
    private static final String VERSION = "1";
    private static final net.minecraftforge.network.simple.SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    cn.minerealms.ImmersiveAstra.ExampleMod.MODID, "telemetry_screens"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static Consumer<CompoundTag> receiver = ignored -> {};

    private TelemetryScreenNetwork() {}

    public static void register() {
        CHANNEL.messageBuilder(Snapshot.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((packet, buffer) -> buffer.writeNbt(packet.data))
                .decoder(buffer -> new Snapshot(buffer.readNbt()))
                .consumerMainThread((packet, context) -> { if (packet.data != null) receiver.accept(packet.data); }).add();
    }

    public static void receive(Consumer<CompoundTag> callback) { receiver = callback; }

    static void publish(ServerLevel level, TelemetryCenterMachine machine) {
        if (!machine.powered()) return;
        var storage = TelemetryAssets.get(level.getServer());
        var center = storage.at(machine.address());
        if (center == null) return;
        var near = level.players().stream().filter(player -> player.blockPosition().closerThan(machine.getPos(), 52)
                && TelemetryAssets.mayView(center, player.getUUID())).toList();
        if (near.isEmpty()) return;
        var packet = new CompoundTag();
        packet.putLong("Controller", machine.getPos().asLong());
        packet.putString("Dimension", level.dimension().location().toString());
        var rows = storage.rows(level.getServer(), center, center.owner);
        for (var category : java.util.stream.Stream.concat(SCREENS.stream(), java.util.stream.Stream.of("freight")).toList()) {
            var selected = rows.stream().filter(row -> row.category().equals(category)).toList();
            var lines = new ListTag();
            packet.putInt(category + "Total", selected.size());
            for (var row : selected.stream().limit(3).toList()) {
                lines.add(StringTag.valueOf(Component.Serializer.toJson(row.label())));
                lines.add(StringTag.valueOf(Component.Serializer.toJson(row.status())));
            }
            packet.put(category, lines);
        }
        var task = TelemetryAssets.focused(center, storage.tasks(level.getServer(), center, center.owner));
        if (task != null) {
            var lines = new ListTag();
            var details = new java.util.ArrayList<Component>();
            details.add(Component.literal(task.name() + " · " + task.id().toString().substring(0, 8)));
            details.add(Component.literal(task.phase() + "  T+" + (long) task.elapsed() + "s"));
            details.add(task.height());
            details.add(Component.literal(shorten(task.dimension().toString())));
            if (!task.failure().isBlank()) details.add(Component.literal(shorten(task.failure())));
            for (var detail : details) lines.add(StringTag.valueOf(Component.Serializer.toJson(detail)));
            packet.put("Focus", lines);
            packet.put("Procedure", task.procedure().save());
        }
        for (var player : near) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Snapshot(packet));
    }

    private static String shorten(String line) { return line.length() > 100 ? line.substring(0, 100) : line; }
    private record Snapshot(CompoundTag data) {}
}
