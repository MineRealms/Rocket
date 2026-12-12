package cn.minerealms.ImmersiveAstra.frontier.biology;

import dev.tc4port.thaumcraft.api.aspect.VisAction;
import dev.tc4port.thaumcraft.api.aspect.VisChannel;
import dev.tc4port.thaumcraft.api.aspect.VisCost;
import dev.tc4port.thaumcraft.api.wand.WandApi;
import java.util.EnumMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Only reached when Thaumcraft is present. */
final class ThaumWandCharge {
    private static final int DOSE = 8000;

    static int restore(ServerPlayer player) {
        int restored = fill(player, player.getOffhandItem(), DOSE);
        for (int slot = 0; slot < player.getInventory().items.size() && restored < DOSE; slot++)
            restored += fill(player, player.getInventory().items.get(slot), DOSE - restored);
        if (restored > 0) player.getInventory().setChanged();
        return restored;
    }

    private static int fill(ServerPlayer player, ItemStack stack, int remaining) {
        var view = WandApi.view(stack).orElse(null);
        if (view == null) return 0;
        var requested = new EnumMap<VisChannel, Integer>(VisChannel.class);
        for (var channel : VisChannel.values()) {
            int missing = view.capacityCentivis().getOrDefault(channel, 0) - view.visCentivis().getOrDefault(channel, 0);
            int grant = Math.min(missing, remaining);
            if (grant <= 0) continue;
            requested.put(channel, grant);
            remaining -= grant;
            if (remaining == 0) break;
        }
        if (requested.isEmpty()) return 0;
        var result = WandApi.insert(player, stack, VisCost.ofCentivis(requested), VisAction.EXECUTE);
        return result.transferredCentivis().values().stream().mapToInt(Integer::intValue).sum();
    }

    private ThaumWandCharge() {}
}
