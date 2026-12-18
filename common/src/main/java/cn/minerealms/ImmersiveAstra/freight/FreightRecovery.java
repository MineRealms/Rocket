package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;

public final class FreightRecovery {
    private FreightRecovery() {}

    public static void install(CommandDispatcher<CommandSourceStack> dispatcher) {
        IaCommands.mount(dispatcher, Commands.literal("refund")
                .executes(ctx -> {
                    var player=ctx.getSource().getPlayerOrException();
                    var pending=FreightData.get(player.serverLevel().getServer()).refunds(player.getUUID());
                    pending.forEach((id,detail)->player.sendSystemMessage(Component.literal(id+"  "+detail)));
                    player.sendSystemMessage(Component.literal(pending.isEmpty()?"没有待处理的普通总线退款":
                            "站在原址 16 格内自己的发货总线上，使用 /ia refund redirect <运单>"));
                    return pending.size();
                })
                .then(Commands.literal("redirect").then(Commands.argument("order",UuidArgument.uuid())
                    .suggests((ctx,b)->{
                        var player=ctx.getSource().getPlayerOrException();
                        var pending=FreightData.get(player.serverLevel().getServer()).refunds(player.getUUID());
                        return SharedSuggestionProvider.suggest(pending.keySet().stream().map(Object::toString),b);
                    }).executes(ctx->{
                        var player=ctx.getSource().getPlayerOrException();
                        boolean ok=FreightData.get(player.serverLevel().getServer())
                                .redirectRefund(player,UuidArgument.getUuid(ctx,"order"));
                        player.sendSystemMessage(Component.literal(ok?"已改投，等待正常返货入库":
                                "无法改投，请检查货权、运单阶段、距离、总线类型和剩余容量"));
                        return ok?1:0;
                    }))));
    }
}
