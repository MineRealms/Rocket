package cn.minerealms.ImmersiveAstra.station.lighting;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

import java.util.Comparator;
import java.util.List;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class DimmerItem extends Item {
    DimmerItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @SubscribeEvent
    public static void firstCorner(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getItemStack().is(StationLighting.DIMMER.get())) return;
        event.setCanceled(true);
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || player.isSpectator()) return;
        LightSelection.select(event.getItemStack(), player.level().dimension().location(), event.getPos(), true);
        player.getInventory().setChanged();
        player.displayClientMessage(Component.translatable("immersiveastra.lighting.point.first", event.getPos().toShortString()), true);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() instanceof ServerPlayer player) {
            if (player.isShiftKeyDown()) {
                open(player, context.getHand());
            } else {
                LightSelection.select(context.getItemInHand(), player.level().dimension().location(), context.getClickedPos(), false);
                player.getInventory().setChanged();
                player.displayClientMessage(Component.translatable("immersiveastra.lighting.point.second",
                        context.getClickedPos().toShortString()), true);
            }
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) open(server, hand);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    private static void open(ServerPlayer player, InteractionHand hand) {
        var selection = LightSelection.read(player.getItemInHand(hand));
        if (selection == null || !selection.mayAdjust(player)) {
            player.displayClientMessage(Component.translatable("immersiveastra.lighting.selection.invalid"), true);
            return;
        }

        var fixtures = selection.fixtures(player);
        var nearest = fixtures.values().stream().min(Comparator.comparingDouble(lamp ->
                player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(lamp.getBlockPos())))).orElse(null);
        var initial = new DimmerMenu.Settings(nearest == null ? FixtureEntity.DEFAULT_COLOR : nearest.color(),
                nearest == null ? FixtureEntity.MAX_LEVEL : nearest.target(), fixtures.size());
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (id, inventory, actor) -> new DimmerMenu(id, hand, selection, initial),
                Component.translatable("item.immersiveastra.lighting_dimmer")),
                buffer -> DimmerMenu.write(buffer, hand, selection, initial));
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("immersiveastra.lighting.dimmer.hint"));
    }
}
