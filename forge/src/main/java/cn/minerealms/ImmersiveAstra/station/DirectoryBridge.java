package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.core.station.StationDirectory;
import cn.minerealms.ImmersiveAstra.freight.ColonyPanel;
import cn.minerealms.ImmersiveAstra.core.station.StationDirectory.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid = "immersiveastra")
public final class DirectoryBridge {
    private DirectoryBridge() {}
    private record Page(CompoundTag tag) {}
    private record EcoAction(String action,long session) {}
    private record ColonyAction(String action, long session) {}
    private static final net.minecraftforge.network.simple.SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra", "directory"),
            () -> "2", "2"::equals, "2"::equals);

    public static void register() {
        CHANNEL.messageBuilder(Page.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((p,b) -> b.writeNbt(p.tag)).decoder(b -> new Page(b.readNbt()))
                .consumerMainThread((p,c) -> {
                    if (p.tag == null) return;
                    if (p.tag.getBoolean("EcoAir")) cn.minerealms.ImmersiveAstra.client.eco.AirView.sync(p.tag);
                    else if (p.tag.contains("EcoPanel")) cn.minerealms.ImmersiveAstra.client.eco.EnvironmentScreen.accept(p.tag);
                    else if (p.tag.contains("Actions", 8)) cn.minerealms.ImmersiveAstra.client.command.ActionScreen.show(p.tag.getString("Actions"));
                    else if (p.tag.getBoolean("Colony")) cn.minerealms.ImmersiveAstra.client.colony.ColonyScreen.show(p.tag);
                    else cn.minerealms.ImmersiveAstra.client.station.StationDirectoryScreen.show(p.tag, false);
                }).add();
        CHANNEL.messageBuilder(EcoAction.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p,b) -> b.writeUtf(p.action, 32).writeLong(p.session))
                .decoder(b -> new EcoAction(b.readUtf(32), b.readLong()))
                .consumerMainThread((p,c) -> {
                    ServerPlayer player=c.get().getSender();
                    if (player!=null) cn.minerealms.ImmersiveAstra.environment.industry.EnvironmentPanel.request(player,p.action,p.session);
                }).add();
        CHANNEL.messageBuilder(ColonyAction.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p,b) -> b.writeUtf(p.action, 12).writeLong(p.session))
                .decoder(b -> new ColonyAction(b.readUtf(12), b.readLong()))
                .consumerMainThread((p,c) -> {
                    ServerPlayer player = c.get().getSender();
                    if (player != null) ColonyPanel.request(player, p.action, p.session);
                }).add();
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        StationDirectory.register(event.getDispatcher());
    }

    public static String ecoText(net.minecraft.network.chat.Component message, net.minecraft.world.level.Level level) {
        return TerminalPlatform.encode(message,level);
    }
    public static String ecoResult(String message, net.minecraft.world.level.Level level) {
        return TerminalPlatform.decode(message,level);
    }

    public static void eco(String action,long session) {
        CHANNEL.sendToServer(new EcoAction(action,session));
    }

    public static void colony(String action, long session) {
        CHANNEL.sendToServer(new ColonyAction(action, session));
    }

    public static void sendColony(ServerPlayer player, CompoundTag tag) {
        tag.putBoolean("Colony", true);
        send(player, tag);
    }

    public static void send(ServerPlayer player, CompoundTag tag) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new Page(tag));
    }

    private static Entry entry(StationData.Station s, UUID actor) {
        if (s == null || s.isElevator() || (!s.owns(actor) && !s.accessible(actor))) return null;
        int personal = 0;
        for (var role : s.roles(actor)) personal |= 1 << StationDirectory.Role.valueOf(role.name()).ordinal();
        return new Entry(s.id, s.owns(actor), s.name, s.specialization, s.body,
                s.travel == StationData.Travel.IDLE ? s.status.name().toLowerCase(java.util.Locale.ROOT) : "moving",
                s.completedDecks, s.archived, s.canDock(actor) && s.canVisit() && s.orbiting("earth"), s.canAccessCargo(actor), s.sharedTeam() != null, s.teamOwned, !s.phased(),personal,
                !s.archived && StationParty.contains(s.sharedTeam(),actor),false);
    }

    public static Entry lookup(ServerPlayer player, UUID id) {
        return entry(StationData.get(player.server).station(id), player.getUUID());
    }

    public static Stream<Entry> visible(ServerPlayer player) {
        return StationData.get(player.server).all().stream().map(s -> entry(s, player.getUUID()))
                .filter(java.util.Objects::nonNull);
    }

    public static boolean configure(ServerPlayer player, UUID id, String type) {
        var data = StationData.get(player.server);
        var s = data.station(id);
        if (s == null || s.isElevator() || !s.owns(player.getUUID()) || s.archived) return false;
        s.specialization = type;
        s.revision++;
        data.setDirty();
        return true;
    }
}
