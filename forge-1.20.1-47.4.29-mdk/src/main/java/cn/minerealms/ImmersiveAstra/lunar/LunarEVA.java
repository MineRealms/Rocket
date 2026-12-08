package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A manufactured suit carries a finite oxygen/scrubber cartridge; no creative-mode exception. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class LunarEVA {
    private LunarEVA(){}
    public static boolean protectedEntity(LivingEntity entity){
        if(!(entity instanceof Player p))return false;
        for(var stack:p.getInventory().items)if(stack.is(LunarContent.EVA_KIT.get())&&(!stack.hasTag()||stack.getTag().getInt("UsedSeconds")<1800))return true;
        return false;
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e){
        Player p=e.player;if(e.phase!=TickEvent.Phase.END||p.level().isClientSide||p.tickCount%20!=0||StationService.habitable(p))return;
        boolean vacuum=cn.minerealms.ImmersiveAstra.platform.forge.IntegrationService.serverCatalog().bindings().stream().anyMatch(b->b.dimension().equals(p.level().dimension())&&(!b.surface()||b.body().id().toString().endsWith(":moon")));
        if(!vacuum)return;
        for(var stack:p.getInventory().items)if(stack.is(LunarContent.EVA_KIT.get())){var tag=stack.getOrCreateTag();int used=tag.getInt("UsedSeconds");if(used<1800){tag.putInt("UsedSeconds",used+1);break;}}
    }
}
