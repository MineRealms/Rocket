package cn.minerealms.ImmersiveAstra.station;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

final class CabinCore extends Item {
    CabinCore(){super(new Properties().stacksTo(1));}
    @Override public Component getName(ItemStack stack){
        try {
            var t=CabinPlatform.data(stack);
            return Component.literal(CabinDesign.read(t).title()+"  ·  "+t.getUUID("coreId").toString().substring(0,8));
        } catch(IllegalArgumentException ex){return super.getName(stack);}
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player p,InteractionHand hand){
        if(p instanceof ServerPlayer player){
            if(player.isShiftKeyDown()){
                var t=CabinPlatform.data(p.getItemInHand(hand));
                if(t.hasUUID("coreId")){
                    for(String filter:java.util.List.of("core:"+t.getUUID("coreId"),CabinYard.specKey(p.getItemInHand(hand)))){
                    if(filter.isEmpty())continue;
                    player.sendSystemMessage(Component.literal(filter).withStyle(s->s.withClickEvent(
                            new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.COPY_TO_CLIPBOARD,filter))));
                    }
                }
            } else CabinPlatform.open(player);
        }
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand),level.isClientSide);
    }
}
