package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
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

    @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                                          java.util.List<Component> lines, net.minecraft.world.item.TooltipFlag flags) {
        lines.add(Component.translatable("immersiveastra.workflow.linker.custody"));
    }

    @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level) || context.getPlayer() == null
                || context.getPlayer().isSpectator()) return InteractionResult.PASS;
        var actor = context.getPlayer();
        var ledger = TelemetryAssets.get(level.getServer());
        var reference = ledger.registered(level, context.getClickedPos());
        if (reference != null && TelemetryAssets.centerType(reference.type()) && reference.owner().equals(actor.getUUID())) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.putUUID("WorkflowCenter", reference.id()));
            actor.displayClientMessage(Component.translatable("immersiveastra.workflow.linker.selected"), true);
            return InteractionResult.CONSUME;
        }
        var endpoint = SignalEndpoint.clicked(level, context.getClickedPos(), actor);
        var machine = MetaMachine.getMachine(level, context.getClickedPos());
        var selectedTag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var selectedCenter = selectedTag != null && selectedTag.hasUUID("WorkflowCenter")
                ? ledger.registered(selectedTag.getUUID("WorkflowCenter")) : null;
        if (actor.isShiftKeyDown() && (endpoint != null || machine instanceof WorkflowExtension || selectedCenter != null)) {
            boolean detached;
            if (endpoint != null) detached = endpoint.detach(actor.getUUID());
            else if (machine instanceof WorkflowExtension extension) detached = extension.detach(level, actor.getUUID());
            else {
                var id = WorkflowStore.get(level.getServer()).endpointAt(selectedCenter.id(), level, context.getClickedPos());
                if (id == null) detached = false;
                else {
                    WorkflowStore.get(level.getServer()).unbind(selectedCenter.id(), id);
                    detached = true;
                }
            }
            actor.displayClientMessage(Component.translatable("immersiveastra.workflow.wire."
                    + (detached ? "detached" : "unavailable")), true);
            return detached ? InteractionResult.CONSUME : InteractionResult.FAIL;
        }
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var center = tag != null && tag.hasUUID("WorkflowCenter") ? ledger.registered(tag.getUUID("WorkflowCenter")) : null;
        if (center == null || !TelemetryAssets.centerType(center.type())) return InteractionResult.PASS;
        var tile = level.getBlockEntity(context.getClickedPos());
        boolean result;
        if (machine instanceof WorkflowExtension extension) result = extension.bind(level, center, actor.getUUID());
        else if (machine instanceof cn.minerealms.ImmersiveAstra.station.StationCustodyHatch hatch) {
            result = cn.minerealms.ImmersiveAstra.freight.FreightData.get(level.getServer())
                    .bindIndustrial(hatch, level, center.id(), actor.getUUID());
        }
        else if (machine != null) result = WorkflowStore.get(level.getServer())
                .bindMachine(level, context.getClickedPos(), actor.getUUID(), center.id());
        else if (endpoint != null) result = endpoint.bind(center, actor.getUUID());
        else if (tile instanceof cn.minerealms.ImmersiveAstra.freight.FreightPortBlockEntity) {
            var change = cn.minerealms.ImmersiveAstra.freight.FreightData.get(level.getServer())
                    .bindBus(level, context.getClickedPos(), actor.getUUID(), center.id(), actor.isShiftKeyDown());
            actor.displayClientMessage(Component.translatable("immersiveastra.workflow.linker.bus."
                    + change.name().toLowerCase(java.util.Locale.ROOT)), true);
            return change.changed() ? InteractionResult.CONSUME : InteractionResult.FAIL;
        } else return InteractionResult.PASS;
        actor.displayClientMessage(Component.translatable("immersiveastra.workflow.linker." + (result ? "bound" : "rejected")), true);
        return result ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }
}
