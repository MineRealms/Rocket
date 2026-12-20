package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.station.HeavyCargoBerth;
import cn.minerealms.ImmersiveAstra.station.LoopStation;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.storage.LevelResource;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = IA.MODID)
public final class S50SupplyFixture {
    private static final UUID OWNER = UUID.fromString("c66ed61a-6ddf-405b-bd0f-9d41ee62c338");
    private static S50CommissioningPad pad;
    private static StationData.Station station;
    private static boolean finished;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || event.phase != TickEvent.Phase.END
                || !"s50supply".equals(System.getProperty("astra.loop.stage"))) return;
        var server = event.getServer();
        if (server.getTickCount() < 45) return;
        var ground = server.overworld();
        var orbit = server.getLevel(StationService.host(server));
        try {
            check(orbit != null && server.getTickCount() < 10_000, "S-50 supply flight timed out");
            if (pad == null) {
                station = StationData.get(server).reserve(OWNER, "S-50 Supply Depot");
                LoopStation.build(orbit, station);
                var collar = HeavyCargoBerth.collar(station);
                orbit.getChunk(collar);
                for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                    if (y == 0 && z == 0) continue;
                    orbit.setBlockAndUpdate(collar.offset(0, y, z), GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get().defaultBlockState());
                }
                check(HeavyCargoBerth.ready(orbit, station), "S-50 fixture has a functional H1 berth");
                pad = new S50CommissioningPad(ground, new ServerPlayer(server, ground, new GameProfile(OWNER, "S50 dispatch")));
            }
            if (!pad.tick(station, orbit)) return;
            var owner = receiver(server, orbit, new GameProfile(OWNER, "S50 recipient"));
            var stranger = receiver(server, orbit, new GameProfile(UUID.randomUUID(), "S50 access test"));
            var core = station.core();
            owner.setPos(core.getX() + .5, core.getY() + 1, core.getZ() + .5);
            stranger.setPos(owner.position());
            check(server.getCommands().performPrefixedCommand(stranger.createCommandSourceStack(), "ia s50 collect") == 0,
                    "foreign player took station cargo");
            check(server.getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "ia s50 collect") == 32,
                    "station owner did not receive the full shipment");
            var received = owner.getInventory().getItem(0);
            check(received.is(Items.PAPER) && received.getCount() == 32 && received.getTag() != null
                    && received.getTag().getString("Manifest").equals("S-50 station supplies"), "returned stack count or NBT changed");
            var saved = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(OWNER + ".dat");
            var snapshot = NbtIo.readCompressed(saved.toFile());
            var persisted = net.minecraft.world.item.ItemStack.of(snapshot.getList("Inventory", Tag.TAG_COMPOUND).getCompound(0));
            check(persisted.getCount() == 32 && persisted.getTag() != null
                    && persisted.getTag().getString("Manifest").equals("S-50 station supplies"), "vanilla player save lost the S-50 cargo");
            var reconnected = receiver(server, orbit, owner.getGameProfile());
            reconnected.load(snapshot);
            check(server.getCommands().performPrefixedCommand(reconnected.createCommandSourceStack(), "ia s50 collect") == 0
                    && S50Supply.signed(server, pad.recoveredShip(), OWNER), "reloaded player repeated collection or lost receipt");
            finished = true;
            LogUtils.getLogger().info("S50 PASS s50supply formed launch, authorized handoff, exact NBT, landed recovery");
            server.halt(false);
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("S50 FAIL s50supply", error);
            server.halt(false);
        }
    }

    private static ServerPlayer receiver(MinecraftServer server, ServerLevel level, GameProfile profile) {
        var player = new ServerPlayer(server, level, profile);
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel channel = new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return channel; }
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        }, player) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        return player;
    }

    private static void check(boolean result, String label) {
        if (!result) throw new IllegalStateException(label);
    }
}
