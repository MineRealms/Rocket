package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.raid.Sin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Keep both hands off personal weapons, tools and consumables while operating the mount. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class MountControls {
    private MountControls() {}

    private static boolean combatMount(Entity entity) {
        return entity instanceof Aircraft || entity instanceof MountedGun || entity instanceof ArmoredVehicle;
    }

    public static boolean occupied(Player player) {
        return combatMount(player.getVehicle());
    }

    // Cover ordinary interactions and direct startRiding calls, without blocking dismounts or civilian transport.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void boarding(EntityMountEvent event) {
        if (event.isMounting() && event.getEntityMounting() instanceof ServerPlayer player
                && combatMount(event.getEntityBeingMounted()) && Sin.blocksBoarding(player, event.getEntityBeingMounted()))
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hands(PlayerInteractEvent event) {
        if (event.isCancelable() && occupied(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(AttackEntityEvent event) {
        if (occupied(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void use(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof Player player && occupied(player)) event.setCanceled(true);
    }
}
