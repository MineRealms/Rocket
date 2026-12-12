package cn.minerealms.ImmersiveAstra.venus;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

final class WellProbe extends Item {
    private static final int RANGE = 80;

    WellProbe() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        if (level instanceof ServerLevel server && !player.isSpectator() && !player.getCooldowns().isOnCooldown(this)) {
            player.getCooldowns().addCooldown(this, 80);
            BlockPos origin = player.blockPosition();
            if (!level.dimension().equals(VenusContent.VENUS)) {
                player.displayClientMessage(Component.translatable("glaze.immersiveastra.planet"), true);
            } else {
                var found = nearest(server, origin, player.isShiftKeyDown());
                if (found == null) {
                    player.displayClientMessage(Component.translatable("glaze.immersiveastra.silent"), true);
                } else {
                    player.displayClientMessage(Component.translatable("glaze.immersiveastra.echo",
                            found.site.getName(), found.pos.getX(), found.pos.getY(), found.pos.getZ()), true);
                    server.playSound(null, origin, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .5f, 1.25f);
                }
            }
        }
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    record Echo(BlockPos pos, Block site) {}

    // WellChamber always places its anchor in the central column. Never request a missing chunk.
    @Nullable static Echo nearest(ServerLevel level, BlockPos origin, boolean skipCleared) {
        int minY = Math.max(origin.getY() - RANGE, level.getMinBuildHeight());
        int maxY = Math.min(origin.getY() + RANGE, level.getMaxBuildHeight() - 1);
        double best = RANGE * RANGE;
        Echo found = null;
        var cursor = new BlockPos.MutableBlockPos();
        for (int cx = (origin.getX() - RANGE) >> 4; cx <= (origin.getX() + RANGE) >> 4; cx++) {
            for (int cz = (origin.getZ() - RANGE) >> 4; cz <= (origin.getZ() + RANGE) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                int x = cx * 16 + 8;
                int z = cz * 16 + 8;
                double horizontal = cursor.set(x, origin.getY(), z).distSqr(origin);
                if (horizontal > best) continue;
                for (int y = minY; y <= maxY; y++) {
                    int dy = y - origin.getY();
                    if (horizontal + dy * dy > best) continue;
                    var state = chunk.getBlockState(cursor.set(x, y, z));
                    if (!(state.is(DeepVenus.SURVEY.get()) || state.is(DeepVenus.CHOIR.get())
                            || state.is(DeepVenus.ALTAR.get()))) continue;
                    if (skipCleared && state.getValue(Resonator.CLEARED)) continue;
                    best = horizontal + dy * dy;
                    found = new Echo(cursor.immutable(), state.getBlock());
                }
            }
        }
        return found;
    }
}
