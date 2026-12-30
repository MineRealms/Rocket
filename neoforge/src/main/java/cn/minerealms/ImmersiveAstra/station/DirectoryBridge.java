package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationDirectory;
import cn.minerealms.ImmersiveAstra.freight.ColonyPanel;
import cn.minerealms.ImmersiveAstra.core.station.StationDirectory.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class DirectoryBridge {
    private DirectoryBridge() {}

    private record Page(CompoundTag tag) implements CustomPacketPayload {
        static final Type<Page> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:directory"));
        static final StreamCodec<RegistryFriendlyByteBuf,Page> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Page::tag, Page::new);
        public Type<Page> type() { return TYPE; }
    }

    private record EcoAction(String action,long session) implements CustomPacketPayload {
        static final Type<EcoAction> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:environment_action"));
        static final StreamCodec<RegistryFriendlyByteBuf,EcoAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(32),EcoAction::action,ByteBufCodecs.VAR_LONG,EcoAction::session,EcoAction::new);
        public Type<EcoAction> type(){return TYPE;}
    }
    private record ColonyAction(String action, long session) implements CustomPacketPayload {
        static final Type<ColonyAction> TYPE = new Type<>(ResourceLocation.parse("immersiveastra:colony_action"));
        static final StreamCodec<RegistryFriendlyByteBuf, ColonyAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(12), ColonyAction::action, ByteBufCodecs.VAR_LONG, ColonyAction::session, ColonyAction::new);
        public Type<ColonyAction> type() { return TYPE; }
    }

    public static void register(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> StationDirectory.register(e.getDispatcher()));
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("2")
                .playToClient(Page.TYPE, Page.CODEC, (p,c) -> {
                    if (p.tag.getBoolean("EcoAir")) cn.minerealms.ImmersiveAstra.client.eco.AirView.sync(p.tag);
                    else if (p.tag.contains("EcoPanel")) cn.minerealms.ImmersiveAstra.client.eco.EnvironmentScreen.accept(p.tag);
                    else if (p.tag.contains("Actions", 8)) cn.minerealms.ImmersiveAstra.client.command.ActionScreen.show(p.tag.getString("Actions"));
                    else if (p.tag.getBoolean("Colony")) cn.minerealms.ImmersiveAstra.client.colony.ColonyScreen.show(p.tag);
                    else cn.minerealms.ImmersiveAstra.client.station.StationDirectoryScreen.show(p.tag, true);
                })
                .playToServer(EcoAction.TYPE, EcoAction.CODEC,(p,c) -> {
                    if(c.player() instanceof ServerPlayer player)
                        cn.minerealms.ImmersiveAstra.environment.industry.EnvironmentPanel.request(player,p.action,p.session);
                })
                .playToServer(ColonyAction.TYPE, ColonyAction.CODEC, (p,c) -> {
                    if (c.player() instanceof ServerPlayer player) ColonyPanel.request(player, p.action, p.session);
                }));
    }

    public static String ecoText(net.minecraft.network.chat.Component message, net.minecraft.world.level.Level level) {
        return TerminalPlatform.encode(message,level);
    }
    public static String ecoResult(String message, net.minecraft.world.level.Level level) {
        return TerminalPlatform.decode(message,level);
    }

    public static void eco(String action,long session) {
        PacketDistributor.sendToServer(new EcoAction(action,session));
    }

    public static void colony(String action, long session) {
        PacketDistributor.sendToServer(new ColonyAction(action, session));
    }

    public static void sendColony(ServerPlayer player, CompoundTag tag) {
        tag.putBoolean("Colony", true);
        send(player, tag);
    }

    public static void send(ServerPlayer player, CompoundTag tag) {
        PacketDistributor.sendToPlayer(player, new Page(tag));
    }

    private static Entry entry(StationService s, UUID actor) {
        if (s == null || (!s.owns(actor) && !s.visit(actor) && !s.pendingCaptain(actor))) return null;
        int personal = 0;
        if (s.roles.containsKey(actor)) for (var role : s.roles.get(actor)) {
            personal |= 1 << StationDirectory.Role.valueOf(role.name()).ordinal();
        }
        return new Entry(s.id, s.owns(actor), s.name(), s.specialization, s.orbit.body,
                s.orbit.moving() ? "moving" : s.online ? "ready" : "offline",
                s.deck, s.sealed, s.dock(actor), s.canAccessCargo(actor), s.team != null, s.teamOwned, !s.region,personal,
                !s.sealed && StationParty.contains(s.team,actor),
                s.pendingCaptain(actor));
    }

    public static Entry lookup(ServerPlayer player, UUID id) {
        return entry(StationSystems.byId(player.server, id), player.getUUID());
    }

    public static Stream<Entry> visible(ServerPlayer player) {
        return StationSystems.all(player.server).stream().map(s -> entry(s, player.getUUID()))
                .filter(java.util.Objects::nonNull);
    }

    public static boolean configure(ServerPlayer player, UUID id, String type) {
        var s = StationSystems.byId(player.server, id);
        if (s == null || !s.owns(player.getUUID()) || s.sealed) return false;
        s.specialization = type;
        s.index.setDirty();
        return true;
    }
}
