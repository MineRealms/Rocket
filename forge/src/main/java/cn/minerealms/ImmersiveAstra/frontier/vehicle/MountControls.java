package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.IA;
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

    static boolean occupied(Player player) {
        return player.getVehicle() instanceof Aircraft || player.getVehicle() instanceof MountedGun
                || player.getVehicle() instanceof ArmoredVehicle;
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
