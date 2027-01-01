package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.crew.CrewSystems;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.lang.reflect.Method;

public final class LunarEVA {
    public static final int CAPACITY_SECONDS = 1800;

    private LunarEVA() {}

    public static int remainingSeconds(ItemStack suit) {
        if (!(suit.getItem() instanceof EvaSuitItem)) return 0;
        var tag = suit.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return CAPACITY_SECONDS - Math.clamp(tag.getInt("UsedSeconds"), 0, CAPACITY_SECONDS);
    }

    public static boolean equipped(LivingEntity entity) {
        ItemStack suit = entity.getItemBySlot(EquipmentSlot.CHEST);
        return remainingSeconds(suit) > 0 && EvaSuitPower.charged(suit);
    }

    /**
     * Returns whether an entity has a real pressure source at its current position.
     * This deliberately accepts mobs as well as players: the civilization bridge
     * uses the same vacuum rule for residents walking through an orbital station.
     */
    public static boolean protectedEntity(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel)) return false;
        if (entity.getVehicle() instanceof LunarCraftEntity craft && craft.habitableCabin()) return true;
        return exposed(entity) && equipped(entity);
    }

    // GCYR is optional. Query its actual oxygen map so distributor bubbles preserve the cartridge.
    private static final class Oxygen {
        static final Method QUERY = find();

        private static Method find() {
            if (!ModList.get().isLoaded("gcyr")) return null;
            try {
                return Class.forName("argent_matter.gcyr.common.entity.data.EntityOxygenSystem")
                        .getMethod("entityHasOxygen", Level.class, LivingEntity.class);
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }
    }

    private static boolean exposed(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return false;
        if (StationSystems.breathable(level, entity.blockPosition())) return false;
        var eye = BlockPos.containing(entity.getEyePosition());
        if (Expeditions.isOuterWorld(level)) return !Habitats.sample(level, eye).breathable();
        var local = Habitats.local(level, eye);
        if (local != null && local.breathable()) return false;
        if (Oxygen.QUERY != null) {
            try {
                return !Boolean.TRUE.equals(Oxygen.QUERY.invoke(null, level, entity));
            } catch (ReflectiveOperationException ignored) {
                // A missing provider must not grant protection in unrelated dimensions.
            }
        }
        return SpaceRuntime.inSpace(level) || level.dimension().equals(LunarSystems.MOON)
                || cn.minerealms.ImmersiveAstra.environment.PlanetClimate.lacksOxygen(level);
    }

    static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0
                || !player.isAlive() || player.isSpectator() || CrewSystems.supplied(player)
                || cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment.oxygenProtected(player)) return;
        if (PlanetClimate.managesExpeditionHazards(player.level())
                || player.getVehicle() instanceof LunarCraftEntity craft && craft.habitableCabin() || !exposed(player)) return;
        consumeAirSecond(player);
    }

    public static void consumeAirSecond(ServerPlayer player) {
        var suit = player.getItemBySlot(EquipmentSlot.CHEST);
        int left = remainingSeconds(suit);
        if (left == 0 || !EvaSuitPower.consumeSecond(suit)) return;
        CustomData.update(DataComponents.CUSTOM_DATA, suit, tag -> tag.putInt("UsedSeconds", CAPACITY_SECONDS - left + 1));
        player.setAirSupply(player.getMaxAirSupply());
        long seconds = Math.min(left - 1, EvaSuitPower.get(suit) / EvaSuitPower.CONSUMPTION_PER_SECOND);
        if (seconds == 60 || seconds == 10 || seconds == 0) {
            player.sendSystemMessage(Component.translatable("astra.lunar.warning", seconds));
        }
    }

    static void surface(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || !(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || !player.serverLevel().dimension().equals(LunarSystems.MOON)) return;
        for (var lander : player.serverLevel().getEntitiesOfClass(LunarCraftEntity.class, new AABB(event.getPos()).inflate(12))) {
            if (lander.useSurface(player, event.getPos())) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
                return;
            }
        }
    }
}
