package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

public final class SurveyReader extends Item {
    private static final int RANGE = 8;

    public SurveyReader() {
        super(new Properties().stacksTo(1));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level instanceof ServerLevel server) {
            var sites = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
            var origin = player.chunkPosition();
            BlockPos nearest = null;
            FieldSite nearestSite = null;
            ItemStack journal = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            boolean skipRecorded = journal.is(Civilization.JOURNAL.get());
            for (ChunkPos pos : ChunkPos.rangeClosed(origin, RANGE).toList()) {
                var chunk = server.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null) continue;
                for (var start : chunk.getAllStarts().values()) {
                    if (!start.isValid()) continue;
                    FieldSite site = FieldSite.forStructure(sites.getKey(start.getStructure()));
                    if (site == null || (skipRecorded && FieldJournal.has(journal, site.id))) continue;
                    BlockPos center = start.getBoundingBox().getCenter();
                    if (nearest == null || center.distSqr(player.blockPosition()) < nearest.distSqr(player.blockPosition())) {
                        nearest = center;
                        nearestSite = site;
                    }
                }
            }
            var message = nearest == null ? Component.translatable(skipRecorded ? "field.immersiveastra.no_new_signal" : "site.immersiveastra.no_signal")
                    : Component.translatable("field.immersiveastra.signal", nearestSite.title(),
                    nearest.getX(), nearest.getZ());
            player.displayClientMessage(message, true);
            player.getCooldowns().addCooldown(this, 40);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }
}
