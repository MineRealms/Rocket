package cn.minerealms.ImmersiveAstra.frontier.biology;

import dev.tc4port.thaumcraft.api.aspect.AspectId;
import dev.tc4port.thaumcraft.api.aspect.VisAction;
import dev.tc4port.thaumcraft.api.aspect.VisCost;
import dev.tc4port.thaumcraft.api.vis.*;
import dev.tc4port.thaumcraft.api.wand.WandCapabilities;
import java.util.LinkedHashMap;
import net.minecraft.resources.ResourceLocation;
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
        var wand = stack.getCapability(WandCapabilities.TOOL);
        var storage = stack.getCapability(VisStorageCapabilities.ITEM);
        if (wand == null || storage == null) return 0;
        var view = wand.view().orElse(null);
        if (view == null) return 0;
        var requested = new LinkedHashMap<AspectId, Integer>();
        for (var channel : view.capacityCentivis().keySet()) {
            int missing = view.capacityCentivis().getOrDefault(channel, 0) - view.visCentivis().getOrDefault(channel, 0);
            int grant = Math.min(missing, remaining);
            if (grant <= 0) continue;
            requested.put(channel, grant);
            remaining -= grant;
            if (remaining == 0) break;
        }
        if (requested.isEmpty()) return 0;
        var request = VisChangeRequest.insert(ResourceLocation.parse("immersiveastra:magic_sulfur"),
                VisCost.ofCentivis(requested));
        var result = storage.change(VisAccess.player(player), request, VisAction.EXECUTE, false, false, plan -> true);
        return result.executed() ? requested.keySet().stream().mapToInt(result::settled).sum() : 0;
    }

    private ThaumWandCharge() {}
}
