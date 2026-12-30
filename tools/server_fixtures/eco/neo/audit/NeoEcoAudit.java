package audit;

import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Only for the marked disposable server. */
@EventBusSubscriber(modid="immersiveastra")
public final class NeoEcoAudit {
    private static boolean ran;
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (ran || !Boolean.getBoolean("ia.eco.check")) return;
        ran = true;
        var server = event.getServer();
        cn.minerealms.ImmersiveAstra.environment.industry.EcoChecks.run(server, FakePlayerFactory::getMinecraft);
    }
}
