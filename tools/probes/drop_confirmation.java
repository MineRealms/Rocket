java.util.concurrent.CompletableFuture<String> installed = new java.util.concurrent.CompletableFuture<>();
net.minecraft.client.Minecraft c = net.minecraft.client.Minecraft.getInstance();
c.execute(() -> {
    try {
        java.lang.reflect.Field receiver = cn.minerealms.ImmersiveAstra.network.FlightNetwork.class.getDeclaredField("clientReceiver");
        java.lang.reflect.Field gate = cn.minerealms.ImmersiveAstra.network.FlightNetwork.class.getDeclaredField("clientGate");
        receiver.setAccessible(true); gate.setAccessible(true);
        java.util.function.Consumer<cn.minerealms.ImmersiveAstra.network.FlightNetwork.ServerMessage> original =
            (java.util.function.Consumer<cn.minerealms.ImmersiveAstra.network.FlightNetwork.ServerMessage>) receiver.get(null);
        java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>> originalGate =
            (java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>>) gate.get(null);
        System.getProperties().put("immersiveastra.test.receiver", original);
        System.getProperties().put("immersiveastra.test.gate", originalGate);
        java.util.concurrent.atomic.AtomicInteger dropped = new java.util.concurrent.atomic.AtomicInteger();
        System.getProperties().put("immersiveastra.test.confirmDropped", dropped);
        cn.minerealms.ImmersiveAstra.network.FlightNetwork.setClientHandlers(message -> {
            if (message.kind() == cn.minerealms.ImmersiveAstra.network.FlightNetwork.Kind.CONFIRM) dropped.incrementAndGet();
            else original.accept(message);
        }, originalGate);
        java.util.function.Consumer<net.minecraftforge.event.TickEvent.ClientTickEvent> hover = event -> {
            if (event.phase == net.minecraftforge.event.TickEvent.Phase.END && c.player != null && c.player.isFallFlying()
                    && c.player.level().dimension().equals(cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION))
                c.player.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, 0.25, 0));
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,
            false, net.minecraftforge.event.TickEvent.ClientTickEvent.class, hover);
        System.getProperties().put("immersiveastra.test.confirmHover", hover);
        installed.complete("confirmation drop fixture installed");
    } catch (Throwable error) { installed.completeExceptionally(error); }
});
return installed.get(5, java.util.concurrent.TimeUnit.SECONDS);
