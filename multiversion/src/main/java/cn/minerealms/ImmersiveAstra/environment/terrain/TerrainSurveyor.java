package cn.minerealms.ImmersiveAstra.environment.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

import java.util.List;

final class TerrainSurveyor extends Item {
    private static final Vector3f PREVIEW_COLOR = new Vector3f(0.20F, 0.89F, 0.68F);

    TerrainSurveyor() {
        super(new Properties().stacksTo(1));
    }

    static void select(ServerPlayer player, ItemStack stack, BlockPos pos, boolean first) {
        if (player.isSpectator() || !player.mayBuild()) return;
        var level = player.serverLevel();
        if (!player.canInteractWithBlock(pos, 1.5) || !level.getWorldBorder().isWithinBounds(pos) || !level.hasChunkAt(pos)) return;
        if (!TerrainPlan.supported(level)) {
            tell(player, "unsupported");
            return;
        }
        if (!TerrainSelection.select(stack, level.dimension(), pos, first)) {
            tell(player, "first_required");
            return;
        }
        TerrainData.of(player.server).resetPreview(player.getUUID());
        player.getInventory().setChanged();
        tell(player, first ? "first" : "second", pos.toShortString());
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player && player.mayBuild()) {
            var data = TerrainData.of(player.server);
            if (player.isShiftKeyDown() && data.hasJob(player.getUUID())) data.cancel(player);
            else select(player, stack, context.getClickedPos(), false);
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer user && level instanceof ServerLevel server && user.mayBuild()) {
            var data = TerrainData.of(server.getServer());
            if (user.isShiftKeyDown()) {
                var next = mode(stack).next();
                var settings = TerrainSelection.settings(stack);
            settings.putInt("Mode", next.ordinal());
            TerrainSelection.write(stack,settings);
                data.resetPreview(user.getUUID());
                user.getInventory().setChanged();
                tell(user, "mode", Component.translatable(next.key()));
            } else if (data.hasJob(user.getUUID())) data.status(user);
            else inspect(server, user, stack, data);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static void inspect(ServerLevel level, ServerPlayer player, ItemStack stack, TerrainData data) {
        var area = TerrainSelection.read(stack);
        if (area == null || !area.dimension().equals(level.dimension()) || !TerrainPlan.supported(level)
                || player.distanceToSqr(area.first().getX() + .5, area.first().getY() + .5, area.first().getZ() + .5) > 96 * 96
                || player.distanceToSqr(area.second().getX() + .5, area.second().getY() + .5, area.second().getZ() + .5) > 96 * 96) {
            tell(player, "invalid_area", TerrainSelection.MAX_WIDTH, TerrainSelection.MAX_WIDTH);
            return;
        }
        var plan = TerrainPlan.survey(level, data, player, area, mode(stack));
        if (plan == null) {
            tell(player, "waiting_chunk");
            return;
        }
        outline(level, player, area);
        data.inspectOrStart(player, plan);
    }

    private static void outline(ServerLevel level, ServerPlayer player, TerrainSelection area) {
        var mark = new DustParticleOptions(PREVIEW_COLOR, 1.1F);
        double height = area.first().getY() + 1.2;
        for (int x = area.minX(); x <= area.maxX() + 1; x += 2) {
            level.sendParticles(player, mark, true, x, height, area.minZ(), 1, 0, 0, 0, 0);
            level.sendParticles(player, mark, true, x, height, area.maxZ() + 1, 1, 0, 0, 0, 0);
        }
        for (int z = area.minZ(); z <= area.maxZ() + 1; z += 2) {
            level.sendParticles(player, mark, true, area.minX(), height, z, 1, 0, 0, 0, 0);
            level.sendParticles(player, mark, true, area.maxX() + 1, height, z, 1, 0, 0, 0, 0);
        }
    }

    private static TerrainPlan.Mode mode(ItemStack tool) {
        var settings = TerrainSelection.settings(tool);
        var modes = TerrainPlan.Mode.values();
        return settings == null ? modes[0] : modes[Math.floorMod(settings.getInt("Mode"), modes.length)];
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("immersiveastra.terrain.hint"));
        tip.add(Component.translatable("immersiveastra.terrain.mode", Component.translatable(mode(stack).key())));
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("immersiveastra.terrain." + key, args), true);
    }
}
