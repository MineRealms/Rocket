package cn.minerealms.ImmersiveAstra.station.lighting;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public final class DimmerMenu extends AbstractContainerMenu {
    public record Settings(int color, int brightness, int fixtures) {}

    private final InteractionHand hand;
    private final LightSelection selection;
    private final Settings initial;

    DimmerMenu(int id, InteractionHand hand, LightSelection selection, Settings initial) {
        super(StationLighting.DIMMER_MENU.get(), id);
        this.hand = hand;
        this.selection = selection;
        this.initial = initial;
    }

    public Settings initial() {
        return initial;
    }

    public LightSelection selection() {
        return selection;
    }

    static DimmerMenu read(int id, Inventory inventory, FriendlyByteBuf buffer) {
        var hand = buffer.readEnum(InteractionHand.class);
        var selection = new LightSelection(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readBlockPos());
        return new DimmerMenu(id, hand, selection,
                new Settings(buffer.readInt(), buffer.readUnsignedByte(), buffer.readVarInt()));
    }

    static void write(FriendlyByteBuf buffer, InteractionHand hand, LightSelection selection, Settings settings) {
        buffer.writeEnum(hand);
        buffer.writeResourceLocation(selection.dimension());
        buffer.writeBlockPos(selection.minimum());
        buffer.writeBlockPos(selection.maximum());
        buffer.writeInt(settings.color());
        buffer.writeByte(settings.brightness());
        buffer.writeVarInt(settings.fixtures());
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!(player instanceof ServerPlayer server)) return true;
        var tool = server.getItemInHand(hand);
        return tool.is(StationLighting.DIMMER.get()) && selection.equals(LightSelection.read(tool))
                && selection.mayAdjust(server);
    }

    void apply(ServerPlayer player, int rgb, int brightness) {
        if (!stillValid(player) || rgb < 0 || rgb > 0xFFFFFF || brightness < 0 || brightness > FixtureEntity.MAX_LEVEL)
            return;
        var lamps = selection.fixtures(player);
        lamps.values().forEach(lamp -> lamp.tune(player.serverLevel(), rgb, brightness));
        player.displayClientMessage(Component.translatable("immersiveastra.lighting.applied", lamps.size()), true);
        player.closeContainer();
    }
}
