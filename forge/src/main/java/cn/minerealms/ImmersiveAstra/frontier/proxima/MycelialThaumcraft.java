package cn.minerealms.ImmersiveAstra.frontier.proxima;

import dev.tc4port.thaumcraft.api.aspect.VisAction;
import dev.tc4port.thaumcraft.api.aspect.VisChannel;
import dev.tc4port.thaumcraft.api.aspect.VisCost;
import dev.tc4port.thaumcraft.api.wand.WandApi;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** Referenced only when Thaumcraft is loaded. */
final class MycelialThaumcraft {
    private static final VisCost BLOOM = VisCost.ofCentivis(Map.of(VisChannel.TERRA, 300, VisChannel.PERDITIO, 200));

    static boolean pay(ServerPlayer player) {
        var wand = player.getOffhandItem();
        return WandApi.extract(player, wand, BLOOM, VisAction.SIMULATE).complete()
                && WandApi.extract(player, wand, BLOOM, VisAction.EXECUTE).complete();
    }

    private MycelialThaumcraft() {}
}
