package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;

public final class FreightRecovery {
    private FreightRecovery() {}

    public static void install(CommandDispatcher<CommandSourceStack> dispatcher) {
        IaCommands.mount(dispatcher, Commands.literal("refund")
                .executes(ctx -> {
                    var player=ctx.getSource().getPlayerOrException();
                    var pending=FreightData.get(player.serverLevel().getServer()).refunds(player.getUUID());
                    pending.forEach((id,detail)->player.sendSystemMessage(Component.translatable("ia.actions.refund.entry",id.toString(),detail)));
                    player.sendSystemMessage(Component.translatable(pending.isEmpty()?
                            "ia.actions.refund.empty":"ia.actions.refund.help"));
                    return pending.size();
                })
                .then(Commands.literal("redirect").then(Commands.argument("order",UuidArgument.uuid())
                    .suggests((ctx,b)->{
                        var player=ctx.getSource().getPlayer();
                        if(player!=null)FreightData.get(player.server).refunds(player.getUUID()).forEach((id,detail)->{
                            if(id.toString().startsWith(b.getRemainingLowerCase()))b.suggest(id.toString(),Component.literal(detail));
                        });
                        return b.buildFuture();
                    }).executes(ctx->{
                        var player=ctx.getSource().getPlayerOrException();
                        boolean ok=FreightData.get(player.serverLevel().getServer())
                                .redirectRefund(player,UuidArgument.getUuid(ctx,"order"));
                        player.sendSystemMessage(Component.translatable(ok?"ia.actions.refund.ok":"ia.actions.refund.denied"));
                        return ok?1:0;
                    }))));
    }
}
