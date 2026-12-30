package audit;

import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only for the marked disposable server. */
@Mod.EventBusSubscriber(modid="immersiveastra")
public final class EcoAudit {
    private static boolean ran;
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (ran || !Boolean.getBoolean("ia.eco.check") || event.phase != TickEvent.Phase.END) return;
        ran = true;
        var server = event.getServer();
        cn.minerealms.ImmersiveAstra.environment.industry.EcoChecks.run(server, FakePlayerFactory::getMinecraft);
    }
}
