package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class LunarAnalysisCell extends Item {
    LunarAnalysisCell() {
        super(new Properties());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack cell = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(cell);
        if (!(player instanceof ServerPlayer pilot) || !pilot.isAlive() || pilot.isSpectator() || pilot.isPassenger()
                || !level.dimension().equals(Level.OVERWORLD)
                || !HvProgramData.get(pilot.server).mayCrew(pilot.getUUID())) {
            player.displayClientMessage(Component.translatable("immersiveastra.lunar.analysis_unavailable"), true);
            return InteractionResultHolder.fail(cell);
        }
        var ledger = LunarResearchData.get(pilot.server);
        var inventory = pilot.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack sample = inventory.getItem(slot);
            if (!ledger.validSample(sample, pilot.getUUID())) continue;
            int output = sample.getCount() == 1 ? slot : inventory.getFreeSlot();
            if (output < 0) {
                pilot.displayClientMessage(Component.translatable("immersiveastra.hv.state.output_full"), true);
                return InteractionResultHolder.fail(cell);
            }
            ItemStack data = ledger.analyze(sample, pilot.getUUID());
            if (data.isEmpty()) break;
            inventory.removeItem(slot, 1);
            inventory.setItem(output, data);
            cell.shrink(1);
            return InteractionResultHolder.consume(cell);
        }
        pilot.displayClientMessage(Component.translatable("immersiveastra.lunar.analysis_no_sample"), true);
        return InteractionResultHolder.fail(cell);
    }
}
