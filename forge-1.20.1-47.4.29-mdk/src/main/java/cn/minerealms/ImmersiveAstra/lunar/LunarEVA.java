package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A manufactured suit carries a finite oxygen/scrubber cartridge; no creative-mode exception. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class LunarEVA {
    public static final int CAPACITY_SECONDS=1800;
    private LunarEVA(){}
    public static int remainingSeconds(ItemStack stack){
        if(!stack.is(LunarContent.EVA_KIT.get()))return 0;
        int used=stack.hasTag()?stack.getTag().getInt("UsedSeconds"):0;
        return CAPACITY_SECONDS-Math.max(0,Math.min(CAPACITY_SECONDS,used));
    }
    public static boolean protectedEntity(LivingEntity entity){
        ItemStack suit=entity.getItemBySlot(EquipmentSlot.CHEST);
        return remainingSeconds(suit)>0&&EvaSuitPower.charged(suit);
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        Player p=e.player;if(e.phase!=TickEvent.Phase.END||p.level().isClientSide||p.tickCount%20!=0||StationService.habitable(p))return;
        boolean vacuum=cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService.serverCatalog().bindings().stream().anyMatch(b->b.dimension().equals(p.level().dimension())&&(!b.surface()||b.body().id().toString().endsWith(":moon")));
        if(!vacuum)return;
        ItemStack suit=p.getItemBySlot(EquipmentSlot.CHEST);
        int remaining=remainingSeconds(suit);
        if(remaining>0&&EvaSuitPower.consumeSecond(suit))suit.getOrCreateTag().putInt("UsedSeconds",CAPACITY_SECONDS-remaining+1);
    }
}
