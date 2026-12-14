package cn.minerealms.ImmersiveAstra.board;

import cn.minerealms.ImmersiveAstra.IA;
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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.network.*;

public final class Boards extends BoardStore {
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(
            net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, "immersiveastra");
    private static final Supplier<Block> BASIC = panel("whiteboard", false);
    private static final Supplier<Block> DIGITAL = panel("digital_whiteboard", true);
    static final Supplier<BlockEntityType<Panel.Tile>> TYPE = TYPES.register("whiteboard",
            () -> BlockEntityType.Builder.of(Panel.Tile::new, BASIC.get(), DIGITAL.get()).build(null));
    static Consumer<CompoundTag> client = data -> {};

    private static Supplier<Block> panel(String name, boolean digital) {
        Supplier<Block> block = IA.BLOCKS.register(name, () -> new Panel(digital));
        IA.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static boolean access(ServerPlayer player, net.minecraft.core.BlockPos pos, boolean write) {
        return cn.minerealms.ImmersiveAstra.station.StationVisibility.boardAccess(player,pos,write);
    }

    public static boolean telemetry() { return net.minecraftforge.fml.ModList.get().isLoaded("gtceu"); }

    public static void display(CreativeModeTab.Output output) {
        output.accept(BASIC.get());
        output.accept(DIGITAL.get());
    }

    public static Boards get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(tag -> {
            var boards = new Boards();
            boards.loadBoards(tag);
            return boards;
        }, Boards::new, "ia_whiteboards");
    }

    @Override public CompoundTag save(CompoundTag tag) {
        return saveBoards(tag);
    }

    private record View(CompoundTag data) {}
    private record Edit(CompoundTag data) {}
    private static final net.minecraftforge.network.simple.SimpleChannel NET = NetworkRegistry.newSimpleChannel(
            ResourceLocation.tryParse("immersiveastra:whiteboard"), () -> "1", "1"::equals, "1"::equals);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        NET.messageBuilder(Edit.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((p,b) -> b.writeNbt(p.data)).decoder(b -> new Edit(b.readNbt()))
                .consumerMainThread((p,c) -> {
                    var player = c.get().getSender();
                    if (player != null && p.data != null) handle(player, p.data);
                }).add();
        NET.messageBuilder(View.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((p,b) -> b.writeNbt(p.data)).decoder(b -> new View(b.readNbt()))
                .consumerMainThread((p,c) -> { if (p.data != null) client.accept(p.data); }).add();
    }

    public static void send(CompoundTag data) { NET.sendToServer(new Edit(data)); }
    public static void show(ServerPlayer player, CompoundTag data) { NET.send(PacketDistributor.PLAYER.with(() -> player), new View(data)); }
}
