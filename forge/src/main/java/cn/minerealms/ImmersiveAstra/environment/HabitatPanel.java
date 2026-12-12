package cn.minerealms.ImmersiveAstra.environment;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkHooks;

/** Uses Forge's menu handshake and vanilla data slots on every supported modpack. */
public final class HabitatPanel extends AbstractContainerMenu {
    public enum Control { POWER, IRRIGATION, ELECTROLYSIS, SHARE }
    private static final int LENGTH = 10;
    private static final int ENABLED = 1, IRRIGATING = 2, ELECTROLYSING = 4, SHARING = 8, HUMID = 16, BREACH = 32;

    private final HabitatController tile;
    private final BlockPos pos;
    private final boolean editable, district;
    private final int pylonDistance;
    private final ContainerData data;

    private HabitatPanel(int id, HabitatController tile, BlockPos pos, boolean editable, boolean district,
                         int pylonDistance, ContainerData data) {
        super(HabitatBlocks.PANEL.get(), id);
        this.tile = tile;
        this.pos = pos;
        this.editable = editable;
        this.district = district;
        this.pylonDistance = pylonDistance;
        this.data = data;
        addDataSlots(data);
    }

    static HabitatPanel read(int id, Inventory inventory, FriendlyByteBuf buf) {
        return new HabitatPanel(id, null, buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(),
                buf.readUnsignedByte(), new SimpleContainerData(LENGTH));
    }

    static HabitatPanel forPlayer(int id, HabitatController tile, Player player) {
        return new HabitatPanel(id, tile, tile.getBlockPos(), tile.canConfigure(player),
                tile.kind() == HabitatController.Kind.DISTRICT, tile.kind().needsSeal() ? 0 : tile.radius() - 2,
                new Readings(tile));
    }

    static void open(HabitatController tile, ServerPlayer player) {
        var name = tile.getBlockState().getBlock().getName();
        boolean editable = tile.canConfigure(player);
        boolean district = tile.kind() == HabitatController.Kind.DISTRICT;
        NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inv, viewer) -> forPlayer(id, tile, viewer), name),
                buf -> {
                    buf.writeBlockPos(tile.getBlockPos());
                    buf.writeBoolean(editable);
                    buf.writeBoolean(district);
                    buf.writeByte(tile.kind().needsSeal() ? 0 : tile.radius() - 2);
                });
    }

    @Override public boolean stillValid(Player player) {
        return tile == null || !tile.isRemoved() && player.level() == tile.getLevel()
                && pos.closerToCenterThan(player.position(), 8);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override public boolean clickMenuButton(Player player, int action) {
        if (!(player instanceof ServerPlayer) || tile == null || !stillValid(player) || !tile.canConfigure(player))
            return false;
        switch (action) {
            case 0 -> tile.toggleEnabled();
            case 1 -> tile.toggleIrrigation();
            case 2 -> tile.toggleElectrolysis();
            case 3 -> {
                if (!district) return false;
                tile.toggleSharing();
            }
            default -> { return false; }
        }
        return true;
    }

    public boolean editable() { return editable; }
    public boolean district() { return district; }
    public int pylonDistance() { return pylonDistance; }
    public int pressure() { return data.get(0); }
    public int temperature() { return data.get(1); }
    public int energy() { return data.get(2) & 0xffff | data.get(3) << 16; }
    public int oxygen() { return data.get(4); }
    public int water() { return data.get(5); }
    public boolean enabled() { return has(ENABLED); }
    public boolean irrigating() { return has(IRRIGATING); }
    public boolean electrolysing() { return has(ELECTROLYSING); }
    public boolean sharing() { return has(SHARING); }
    public boolean humid() { return has(HUMID); }
    public BlockPos breach() { return has(BREACH) ? pos.offset(data.get(7), data.get(8), data.get(9)) : null; }
    private boolean has(int flag) { return (data.get(6) & flag) != 0; }

    private record Readings(HabitatController tile) implements ContainerData {
        @Override public int get(int index) {
            var pressure = tile.snapshot();
            var breach = tile.breach();
            var origin = tile.getBlockPos();
            return switch (index) {
                case 0 -> pressure.pressure();
                case 1 -> pressure.temperature();
                case 2 -> tile.storedPower() & 0xffff;
                case 3 -> tile.storedPower() >>> 16;
                case 4 -> tile.storedOxygen();
                case 5 -> tile.storedWater();
                case 6 -> (tile.enabled() ? ENABLED : 0) | (tile.irrigation() ? IRRIGATING : 0)
                        | (tile.electrolysing() ? ELECTROLYSING : 0) | (tile.sharing() ? SHARING : 0)
                        | (pressure.humid() ? HUMID : 0) | (breach != null ? BREACH : 0);
                case 7 -> breach == null ? 0 : breach.getX() - origin.getX();
                case 8 -> breach == null ? 0 : breach.getY() - origin.getY();
                case 9 -> breach == null ? 0 : breach.getZ() - origin.getZ();
                default -> 0;
            };
        }
        @Override public void set(int index, int value) {}
        @Override public int getCount() { return LENGTH; }
    }
}
