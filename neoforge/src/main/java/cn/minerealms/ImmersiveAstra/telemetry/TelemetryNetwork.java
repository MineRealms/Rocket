package cn.minerealms.ImmersiveAstra.telemetry;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static cn.minerealms.ImmersiveAstra.telemetry.TelemetryCenterMachine.message;

/** Server-authoritative one-way dashboard and display data. Actions use validated menu button IDs. */
public final class TelemetryNetwork {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU,"immersiveastra");
    public static final Supplier<MenuType<TelemetryMenu>> MENU = MENUS.register("telemetry_dashboard",
            () -> new MenuType<>(TelemetryMenu::new, FeatureFlags.VANILLA_SET));
    public static Consumer<CompoundTag> receiver = ignored -> {};

    private record Frame(CompoundTag data) implements CustomPacketPayload {
        static final Type<Frame> TYPE = new Type<>(TelemetrySystems.id("telemetry/frame"));
        static final StreamCodec<RegistryFriendlyByteBuf,Frame> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Frame::data, Frame::new);
        @Override public Type<Frame> type() { return TYPE; }
    }

    static void register(IEventBus bus) {
        MENUS.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(Frame.TYPE,Frame.CODEC,(frame,context) -> receiver.accept(frame.data)));
    }

    static void send(ServerPlayer viewer, CompoundTag tag) {
        PacketDistributor.sendToPlayer(viewer,new Frame(tag));
    }

    static void line(ListTag list, Component text, ServerLevel level) {
        String json = Component.Serializer.toJson(text,level.registryAccess());
        if (json.length() > 4096) json = Component.Serializer.toJson(
                Component.literal(text.getString(256)),level.registryAccess());
        list.add(StringTag.valueOf(json));
    }

    private static ListTag lines(ServerLevel level, String category, TelemetryReport report, int focus) {
        var lines = new ListTag();
        line(lines,message("group."+category),level);
        if (report == null) {
            line(lines,message("offline"),level);
            return lines;
        }
        var rows = report.group(category);
        if (rows.isEmpty()) line(lines,message("empty"),level);
        boolean flight = category.equals("flight");
        for (int i=0;i<Math.min(flight ? 1 : 3,rows.size());i++) {
            var row = rows.get(Math.floorMod((long)focus+i,rows.size()));
            line(lines,row.label(),level);
            if (flight) {
                line(lines,row.values().getFirst(),level);
                var procedure = row.procedure();
                for (int step=0;step<procedure.steps().size();step++) {
                    line(lines,Component.empty().append(procedure.steps().get(step).label()).append("  ")
                            .append(procedure.at(step).label()),level);
                }
            }
            else if (!row.values().isEmpty()) line(lines,row.values().getFirst(),level);
        }
        return lines;
    }

    static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime()%20 != 0 || level.players().isEmpty()) return;
        var ledger = TelemetryAssets.get(level.getServer());
        var cache = new HashMap<UUID,TelemetryReport>();
        for (var machine : TelemetryCenterMachine.loaded(level)) {
            if (!machine.powered() || machine.solar || machine.modularCore()) continue;
            var access = ledger.ensure(machine);
            if (access == null) continue;
            var viewers = level.players().stream().filter(p -> p.blockPosition().closerThan(machine.getPos(),52)
                    && TelemetryAssets.mayView(access,p.getUUID())).toList();
            if (viewers.isEmpty()) continue;
            var report = cache.computeIfAbsent(access.id,k -> TelemetryReport.collect(machine,access));
            var data = new CompoundTag();
            data.putString("dimension",level.dimension().location().toString());
            data.putUUID("id",access.id);
            data.putLong("controller",machine.getPos().asLong());
            data.putInt("facing",machine.getFrontFacing().get3DDataValue());
            var tasks = report.group("flight");
            int focus=0;
            for (int i=0; i<tasks.size();i++) if (tasks.get(i).id().equals(access.focus)) focus=i;
            for (var name : TelemetryWall.PAGES) data.put(name, lines(level,name,report,name.equals("flight") ? focus : 0));
            viewers.forEach(p -> send(p,data));
        }
        for (var wall : TelemetryWall.get(level).walls.values()) {
            var anchor = BlockPos.of(wall.getLong("anchor"));
            if (!level.hasChunkAt(anchor) || !TelemetryWall.tile(level,anchor) || !wall.hasUUID("center")) continue;
            UUID id = wall.getUUID("center");
            var viewers = level.players().stream().filter(p -> p.blockPosition().closerThan(anchor,56)
                    && ledger.canView(id,p.getUUID())).toList();
            if (viewers.isEmpty()) continue;
            var reference = ledger.registered(id);
            var source = level.getServer().getLevel(reference.dimension());
            TelemetryReport report = null;
            if (source != null && source.hasChunkAt(reference.pos())
                    && MetaMachine.getMachine(source,reference.pos()) instanceof TelemetryCenterMachine machine
                    && machine.powered() && !machine.solar && machine.isFormed()) {
                var access = ledger.ensure(machine);
                if (access!=null && access.id.equals(id))
                    report = cache.computeIfAbsent(id,key -> TelemetryReport.collect(machine,access));
            }
            var data = wall.copy();
            var category = TelemetryWall.PAGES.get(Math.floorMod(wall.getInt("page"),TelemetryWall.PAGES.size()));
            data.put("lines", lines(level,category,report,wall.getInt("focus")));
            data.putString("dimension",level.dimension().location().toString());
            viewers.forEach(p -> send(p,data));
        }
    }
}
