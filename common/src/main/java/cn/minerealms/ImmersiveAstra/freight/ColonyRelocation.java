package cn.minerealms.ImmersiveAstra.freight;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** A preview is local to one online player session. Cargo and the new station share the freight save. */
final class ColonyRelocation {
    private ColonyRelocation() {}

    private record Selection(ColonyPanel.Focus focus, UUID oldStation, FreightAddress landing,
                             String destination, int production, Map<String, Integer> paid) {}
    private record Offer(UUID token, Selection selection, long expires) {}
    private static final Map<ServerPlayer, Offer> OFFERS = new WeakHashMap<>();

    static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("relocate")
                .then(Commands.literal("preview").executes(ctx -> preview(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("confirm").then(Commands.argument("token", UuidArgument.uuid())
                        .executes(ctx -> confirm(ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx, "token"))))));
    }

    static List<ItemStack> price() {
        return ColonyPlan.Phase.EXPEDITION.needs.stream()
                .filter(need -> !need.item().equals("immersiveastra:environmental_service"))
                .map(need -> new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(need.item()))
                        .orElseThrow(), need.count())).toList();
    }

    private static Selection eligible(ServerPlayer player, ColonyPanel panel) {
        var port = panel.relocationPort();
        if (port == null) return null;
        var focus = panel.focus();
        var charter = panel.charter;
        var plan = charter.plan;
        var site = focus.site();
        var server = player.serverLevel().getServer();
        if (!plan.canRelocate(site.station(), site.body()) || !port.containsShipment(price())
                || !FreightData.get(server).permitsColonyRelocation(server, player.getUUID(),
                        plan.secondary, site, charter.receivers)) return null;
        return new Selection(focus, plan.secondary, charter.landing, plan.destination, plan.production, Map.copyOf(plan.paid));
    }

    // An active ship can use its home berth without either cargo bus being there.
    static boolean usesStation(InterplanetaryFreight.RoutePlan plan, UUID old, UUID next) {
        return plan != null && (old.equals(plan.home()) || next.equals(plan.home())
                || old.equals(plan.source().station()) || old.equals(plan.target().station())
                || next.equals(plan.source().station()) || next.equals(plan.target().station()));
    }

    private static int denied(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable("ia.colony.changed"));
        return 0;
    }

    private static int preview(ServerPlayer player) {
        OFFERS.remove(player);
        var panel = new ColonyPanel(player);
        var selection = eligible(player, panel);
        if (selection == null) return denied(player);
        var token = UUID.randomUUID();
        OFFERS.put(player, new Offer(token, selection, player.serverLevel().getGameTime() + 1200));
        var message = Component.literal(selection.oldStation() + " → " + selection.focus().site().station());
        for (var item : price()) message.append("  ").append(item.getHoverName()).append(" ×" + item.getCount());
        player.sendSystemMessage(message);
        player.sendSystemMessage(Component.literal("/ia colony relocate confirm " + token));
        return 1;
    }

    private static int confirm(ServerPlayer player, UUID token) {
        var offer = OFFERS.remove(player);
        if (offer == null || !offer.token().equals(token) || player.serverLevel().getGameTime() > offer.expires())
            return denied(player);
        var panel = new ColonyPanel(player);
        var selection = eligible(player, panel);
        if (!offer.selection().equals(selection)) return denied(player);
        var data = FreightData.get(player.serverLevel().getServer());
        if (!commit(data, player.getUUID(), panel.relocationPort(), selection.oldStation(), selection.focus().site()))
            return denied(player);
        player.sendSystemMessage(Component.literal(selection.oldStation() + " → " + selection.focus().site().station()));
        return 1;
    }

    // Called on the server thread after both live station and freight checks. No equipment is refunded.
    static boolean commit(FreightData data, UUID owner, FreightPort port, UUID previous, InterplanetaryFreight.Endpoint site) {
        var charter = data.colonies.owners.get(owner);
        if (charter == null || port == null || !owner.equals(port.owner) || port.sending || !port.industrial.isEmpty()
                || !port.publicAccess() || !charter.receivers.contains(port.id)
                || !previous.equals(charter.plan.secondary) || !charter.plan.canRelocate(site.station(), site.body())) return false;
        var cost = price();
        if (!port.containsShipment(cost)) return false;
        port.take(cost);
        charter.plan.secondary = site.station();
        if (charter.plan.phase == ColonyPlan.Phase.EXPEDITION) charter.plan.production = 0;
        data.setDirty();
        return true;
    }
}
