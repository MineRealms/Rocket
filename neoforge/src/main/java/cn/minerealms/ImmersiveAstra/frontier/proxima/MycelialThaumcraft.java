package cn.minerealms.ImmersiveAstra.frontier.proxima;

import dev.tc4port.thaumcraft.api.aspect.AspectId;
import dev.tc4port.thaumcraft.api.aspect.VisAction;
import dev.tc4port.thaumcraft.api.aspect.VisCost;
import dev.tc4port.thaumcraft.api.vis.VisAccess;
import dev.tc4port.thaumcraft.api.vis.VisChangeRequest;
import dev.tc4port.thaumcraft.api.vis.VisStorageCapabilities;
import dev.tc4port.thaumcraft.api.wand.WandCapabilities;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** Referenced only when Thaumcraft is loaded. */
final class MycelialThaumcraft {
    private static final AspectId EARTH = AspectId.parse("thaumcraft:terra");
    private static final AspectId ENTROPY = AspectId.parse("thaumcraft:perditio");
    private static final VisChangeRequest BLOOM = VisChangeRequest.extract(ProximaFrontier.id("mycelial_scepter"),
            VisCost.ofCentivis(Map.of(EARTH, 300, ENTROPY, 200)));

    static boolean pay(ServerPlayer player) {
        var wand = player.getOffhandItem();
        if (wand.getCapability(WandCapabilities.TOOL) == null) return false;
        var storage = wand.getCapability(VisStorageCapabilities.ITEM);
        if (storage == null) return false;
        var result = storage.change(VisAccess.player(player), BLOOM, VisAction.EXECUTE, false, false,
                plan -> plan.settled(EARTH) == 300 && plan.settled(ENTROPY) == 200);
        if (result.executed()) player.getInventory().setChanged();
        return result.executed() && result.complete();
    }

    private MycelialThaumcraft() {}
}
