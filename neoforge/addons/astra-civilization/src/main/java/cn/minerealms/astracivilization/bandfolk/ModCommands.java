package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcTask;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class ModCommands {
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ia").then(Commands.literal("crew")
                .executes(ctx -> CrewOrders.command(ctx.getSource().getPlayerOrException(), "帮助"))
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .suggests((ctx,builder) -> SharedSuggestionProvider.suggest(java.util.List.of("帮助","对话","思考","人生","怎么了","我能帮忙吗","需要什么","打算做什么","刚才发生了什么","心声","蓝图","预览","框选","记录","建材箱","材料","协作箱","熔炉","协作","主办","协办","交付箱","补货","月球","进度","仓库","取消","发电机","发电机2","发电机3","机器","机器2","机器3","机器4","工厂","基地","联产","并线","流体","流体交付罐","共享仓口","批次上限","值守站","避难点","互助","互助供料","收回互助","协作借料","教学","常备","采购","停供"),builder))
                        .executes(ctx ->
                        CrewOrders.command(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "message"))))));
        event.getDispatcher().register(Commands.literal("ia").then(Commands.literal("errand")
                .executes(ctx -> ErrandCommand.issue(ctx.getSource().getPlayerOrException(), "帮助"))
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .suggests((ctx,builder) -> SharedSuggestionProvider.suggest(java.util.List.of("帮助"),builder))
                        .executes(ctx ->
                        ErrandCommand.issue(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "message"))))));
        event.getDispatcher().register(Commands.literal("ia").then(Commands.literal("op").requires(src -> src.hasPermission(2))
                .then(Commands.literal("bandfolk").requires(src -> src.hasPermission(2))
                .then(Commands.literal("decision").then(Commands.argument("target", EntityArgument.entity())
                        .executes(ctx -> {
                            var target = EntityArgument.getEntity(ctx, "target");
                            var d = target.getPersistentData().getCompound(NpcTask.KEY);
                            long n = d.getLong("Decisions");
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.bandfolk.decision",
                                    target.getDisplayName(), NpcTask.report(target), d.getLong("RepeatFailures"),
                                    d.getLong("INTERVENED"), d.getLong("INTERRUPTED"), n,
                                    d.getLong("DecisionNanos") / Math.max(1, n) / 1000, d.getLong("PeakNanos") / 1000), false);
                            return 1;
                        })))
                .then(Commands.literal("spawn").then(Commands.argument("profession", StringArgumentType.word())
                        .suggests((ctx, suggestions) -> SharedSuggestionProvider.suggest(Arrays.stream(BandData.Profession.values())
                                .map(job -> job.name().toLowerCase(Locale.ROOT)), suggestions))
                        .executes(ctx -> {
                            var player = ctx.getSource().getPlayerOrException();
                            String value = StringArgumentType.getString(ctx, "profession");
                            BandData.Profession job;
                            try { job = BandData.Profession.valueOf(value.toUpperCase(Locale.ROOT)); }
                            catch (IllegalArgumentException ex) {
                                ctx.getSource().sendFailure(Component.translatable("command.bandfolk.unknown_job"));
                                return 0;
                            }
                            var level = player.serverLevel();
                            var pos = player.blockPosition();
                            if (VillageTerritories.at(level, pos) == null) {
                                ctx.getSource().sendFailure(Component.translatable("village.bandfolk.hire_in_village"));
                                return 0;
                            }
                            var hand = (HandEntity)EntityType.VILLAGER.create(level);
                            if (hand == null) return 0;
                            hand.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
                            hand.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.COMMAND, null, null);
                            hand.setProfession(job);
                            hand.setHealth(hand.getMaxHealth());
                            return level.addFreshEntity(hand) ? 1 : 0;
                        })))
                .then(Commands.literal("payday").executes(ctx -> {
                    return BandService.payday(ctx.getSource().getPlayerOrException()) ? 1 : 0;
                }))
                .then(Commands.literal("loyalty").then(Commands.argument("target", EntityArgument.entity())
                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 100)).executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            if (!(EntityArgument.getEntity(ctx, "target") instanceof HandEntity hand)
                                    || hand.level() != player.level() || hand.distanceToSqr(player) > 32 * 32) return 0;
                            return BandService.loyalty(player, hand.getUUID(), IntegerArgumentType.getInteger(ctx, "value")) ? 1 : 0;
                        }))))
                .then(Commands.literal("list").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var band = BandData.get(player.serverLevel()).owned(player.getUUID());
                    if (band == null) {
                        ctx.getSource().sendSuccess(() -> Component.translatable("ledger.bandfolk.empty_list"), false);
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.bandfolk.list",
                            band.playerMembers.size(), band.hands.size(), band.missedDays), false);
                    band.hands.values().forEach(hand -> ctx.getSource().sendSuccess(() -> Component.translatable(
                            "command.bandfolk.hand",hand.name,Component.translatable("profession.bandfolk." +
                                    hand.profession.name().toLowerCase(Locale.ROOT)),hand.loyalty),false));
                    return band.hands.size();
                })))));
    }
}
