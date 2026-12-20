package audit;

import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Check the actual event bus merge, permission predicates and server completion providers. */
@EventBusSubscriber(modid="immersiveastra")
public final class NeoCommandAudit {
    private static boolean ran;
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        if (ran || !Boolean.getBoolean("ia.commands.check")) return;
        ran = true;
        var server = event.getServer();
        CommandChecks.run(server, FakePlayerFactory.getMinecraft(server.overworld()), true);
    }
}
