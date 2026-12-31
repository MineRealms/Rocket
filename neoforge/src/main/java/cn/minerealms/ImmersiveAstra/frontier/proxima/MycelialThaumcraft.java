package cn.minerealms.ImmersiveAstra.frontier.proxima;

import dev.tc4port.thaumcraft.api.aspect.BuiltinAspects;
import dev.tc4port.thaumcraft.api.aspect.VisCost;
import dev.tc4port.thaumcraft.api.vis.VisAccess;
import dev.tc4port.thaumcraft.api.wand.WandCapabilities;
import dev.tc4port.thaumcraft.api.wand.WandVisStorage;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** Referenced only when Thaumcraft is loaded. */
final class MycelialThaumcraft {
    private static final VisCost BLOOM = VisCost.ofCentivis(Map.of(BuiltinAspects.TERRA, 300, BuiltinAspects.PERDITIO, 200));

    static boolean pay(ServerPlayer player) {
        var wand = player.getOffhandItem();
        if (wand.getCapability(WandCapabilities.TOOL) == null) return false;
        return new WandVisStorage(wand).executeExactPayment(VisAccess.player(player), BLOOM, plan -> true).consumed();
    }

    private MycelialThaumcraft() {}
}
