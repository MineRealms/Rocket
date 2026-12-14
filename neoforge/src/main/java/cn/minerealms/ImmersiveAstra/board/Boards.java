package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.board.shared.BoardStore;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.codec.*;

public final class Boards extends BoardStore {
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(
            net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, "immersiveastra");
    private static final Supplier<Block> BASIC = panel("whiteboard", false);
    private static final Supplier<Block> DIGITAL = panel("digital_whiteboard", true);
    static final Supplier<BlockEntityType<Panel.Tile>> TYPE = TYPES.register("whiteboard",
            () -> BlockEntityType.Builder.of(Panel.Tile::new, BASIC.get(), DIGITAL.get()).build(null));
    static Consumer<CompoundTag> client = data -> {};

    private static Supplier<Block> panel(String name, boolean digital) {
        Supplier<Block> block = Astra.BLOCKS.register(name, () -> new Panel(digital));
        Astra.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static boolean access(ServerPlayer player, net.minecraft.core.BlockPos pos, boolean write) {
        return cn.minerealms.ImmersiveAstra.station.StationSystems.boardAccess(player,pos,write);
    }

    public static boolean telemetry() { return true; }

    public static void display(CreativeModeTab.Output output) {
        output.accept(BASIC.get());
        output.accept(DIGITAL.get());
    }

    public static Boards get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(Boards::new, (tag, registries) -> {
            var boards = new Boards();
            boards.loadBoards(tag);
            return boards;
        }, null), "ia_whiteboards");
    }

    @Override public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider provider) {
        return saveBoards(tag);
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(Boards::payloads);
    }

    private static void payloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(View.TYPE, View.CODEC, (p,c) -> client.accept(p.data));
        registrar.playToServer(Edit.TYPE, Edit.CODEC, (p,c) -> {
            if (c.player() instanceof ServerPlayer player) handle(player, p.data);
        });
    }

    private record View(CompoundTag data) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra","whiteboard/view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, View::data, View::new);
        @Override public Type<View> type() { return TYPE; }
    }

    private record Edit(CompoundTag data) implements CustomPacketPayload {
        static final Type<Edit> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("immersiveastra","whiteboard/edit"));
        static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, Edit::data, Edit::new);
        @Override public Type<Edit> type() { return TYPE; }
    }

    public static void send(CompoundTag data) { PacketDistributor.sendToServer(new Edit(data)); }
    public static void show(ServerPlayer player, CompoundTag data) { PacketDistributor.sendToPlayer(player, new View(data)); }
}
