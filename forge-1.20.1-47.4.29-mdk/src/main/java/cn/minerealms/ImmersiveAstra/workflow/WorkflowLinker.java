package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

final class WorkflowLinker extends Item {
    WorkflowLinker() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level) || context.getPlayer() == null) return InteractionResult.PASS;
        var actor = context.getPlayer();
        var ledger = TelemetryAssets.get(level.getServer());
        var reference = ledger.registered(level, context.getClickedPos());
        if (reference != null && TelemetryAssets.centerType(reference.type()) && reference.owner().equals(actor.getUUID())) {
            stack.getOrCreateTag().putUUID("WorkflowCenter", reference.id());
            actor.displayClientMessage(Component.translatable("immersiveastra.workflow.linker.selected"), true);
            return InteractionResult.CONSUME;
        }
        var tag = stack.getTag();
        var center = tag != null && tag.hasUUID("WorkflowCenter") ? ledger.registered(tag.getUUID("WorkflowCenter")) : null;
        if (center == null || !TelemetryAssets.centerType(center.type())) return InteractionResult.PASS;
        var machine = MetaMachine.getMachine(level, context.getClickedPos());
        var tile = level.getBlockEntity(context.getClickedPos());
        boolean result;
        if (machine instanceof WorkflowExtension extension) result = extension.bind(level, center, actor.getUUID());
        else if (tile instanceof WorkflowSignalPort.Port port) result = port.bind(center, actor.getUUID());
        else return InteractionResult.PASS;
        actor.displayClientMessage(Component.translatable("immersiveastra.workflow.linker." + (result ? "bound" : "rejected")), true);
        return result ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }
}
