package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import net.minecraft.core.BlockPos;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import cn.minerealms.ImmersiveAstra.rocket.RocketEntity;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A manufactured suit carries a finite oxygen/scrubber cartridge; no creative-mode exception. */
@Mod.EventBusSubscriber(modid=IA.MODID)
public final class LunarEVA {
    public static final int CAPACITY_SECONDS=1800;
    private LunarEVA(){}
    public static int remainingSeconds(ItemStack stack){
        if(!(stack.getItem() instanceof EvaSuitItem))return 0;
        int used=stack.hasTag()?stack.getTag().getInt("UsedSeconds"):0;
        return CAPACITY_SECONDS-Math.max(0,Math.min(CAPACITY_SECONDS,used));
    }
    public static boolean protectedEntity(LivingEntity entity){
        ItemStack suit=entity.getItemBySlot(EquipmentSlot.CHEST);
        return remainingSeconds(suit)>0&&EvaSuitPower.charged(suit);
    }
    @SubscribeEvent public static void useLunarSurface(PlayerInteractEvent.RightClickBlock event){
        if(event.getHand()!=InteractionHand.MAIN_HAND||!event.getItemStack().isEmpty()
                ||!(event.getEntity() instanceof ServerPlayer player)||player.isSpectator())return;
        var level=player.serverLevel();
        if(!level.dimension().equals(StationService.moon(player.server)))return;
        for(var lander:level.getEntitiesOfClass(LunarCraftEntity.class,new AABB(event.getPos()).inflate(10))){
            if(!lander.useSurface(player,event.getPos()))continue;
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        Player p=e.player;if(e.phase!=TickEvent.Phase.END||p.level().isClientSide||p.tickCount%20!=0||StationService.habitable(p)
                ||p.getVehicle() instanceof RocketEntity rocket && rocket.habitableCabin())return;
        if (!(p instanceof ServerPlayer player) || HabitatEquipment.oxygenProtected(player)) return;
        var level = player.serverLevel();
        if (PlanetClimate.managesExpeditionHazards(level)) return;
        var eye = BlockPos.containing(p.getEyePosition());
        var climate = Habitats.controlled(level, eye);
        if (Expeditions.isOuterWorld(level)) {
            if (p.isCreative() || p.isSpectator() || climate.breathable()) return;
        } else if ((!PlanetClimate.lacksOxygen(level) && !Habitats.needsProtection(level, eye))
                || (climate.breathable() && climate.temperate())) return;
        consumeAirSecond(player);
    }

    public static void consumeAirSecond(ServerPlayer player) {
        ItemStack suit=player.getItemBySlot(EquipmentSlot.CHEST);
        int remaining=remainingSeconds(suit);
        if(remaining>0&&EvaSuitPower.consumeSecond(suit))suit.getOrCreateTag().putInt("UsedSeconds",CAPACITY_SECONDS-remaining+1);
    }
}
