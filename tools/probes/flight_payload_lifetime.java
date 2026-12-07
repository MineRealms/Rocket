net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
java.util.concurrent.CompletableFuture<String> result = new java.util.concurrent.CompletableFuture<>();
client.execute(() -> {
    var connection = client.getConnection();
    String originalBrand = client.player.m_108629_();
    cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.setPreparing(true);
    Thread worker = new Thread(() -> {
        net.minecraft.network.FriendlyByteBuf wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            wire.m_130070_("minecraft:brand");
            wire.m_130070_("rocket-barrier-lifetime-probe");
            var packet = new net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket(wire);
            java.lang.reflect.Field dataField = java.util.Arrays.stream(packet.getClass().getDeclaredFields())
                    .filter(field -> field.getType() == net.minecraft.network.FriendlyByteBuf.class).findFirst().orElseThrow();
            dataField.setAccessible(true);
            net.minecraft.network.FriendlyByteBuf original = (net.minecraft.network.FriendlyByteBuf) dataField.get(packet);
            packet.m_5797_(connection);
            int referencesAfterHandle = original.refCnt();
            client.execute(() -> {
                cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.setPreparing(false);
                boolean handled = "rocket-barrier-lifetime-probe".equals(client.player.m_108629_());
                client.player.m_108748_(originalBrand);
                if (!handled) result.completeExceptionally(new AssertionError("Deferred payload was not processed successfully"));
                else if (referencesAfterHandle != 0) result.completeExceptionally(new AssertionError("Decoded packet did not release original buffer"));
                else result.complete("{\"result\":\"PASS\",\"originalReferencesAfterHandle\":0,\"deferredHandlerCompleted\":true}");
            });
        } catch (Throwable error) {
            client.execute(() -> cn.minerealms.ImmersiveAstra.client.flight.FlightPacketBarrier.setPreparing(false));
            result.completeExceptionally(error);
        } finally { wire.release(); }
    }, "rocket-payload-lifetime-probe");
    worker.setDaemon(true);
    worker.start();
});
return result.get(30, java.util.concurrent.TimeUnit.SECONDS);
