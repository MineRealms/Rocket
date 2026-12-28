package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

class MaintenanceKit extends Item {
    MaintenanceKit(Properties properties) {
        super(properties);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer actor) || !actor.mayBuild()) return InteractionResult.FAIL;
        var pos = context.getClickedPos();
        if (!server.mayInteract(actor, pos) || actor.blockPosition().distSqr(pos) > 36) return InteractionResult.FAIL;
        boolean repaired = Industry.service(server, pos, actor.getUUID(), 4);
        if (repaired && !actor.getAbilities().instabuild) context.getItemInHand().shrink(1);
        actor.displayClientMessage(Component.translatable("immersiveastra.service." + (repaired ? "repaired" : "unavailable")), true);
        return InteractionResult.CONSUME;
    }
}
