package audit;

import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Check the actual event bus merge, permission predicates and server completion providers. */
@Mod.EventBusSubscriber(modid="immersiveastra")
public final class CommandAudit {
    private static boolean ran;
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if (ran || !Boolean.getBoolean("ia.commands.check") || event.phase != TickEvent.Phase.END) return;
        ran = true;
        var server = event.getServer();
        CommandChecks.run(server, FakePlayerFactory.getMinecraft(server.overworld()), false);
    }
}
