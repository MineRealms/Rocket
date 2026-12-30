package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import com.mojang.brigadier.CommandDispatcher;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;

/** Surface umbilicals. Each binding identifies a specific owned port, never an arbitrary nearby inventory. */
public final class LunarHandling {
    private UUID inbound, outbound;

    public static void install(CommandDispatcher<CommandSourceStack> dispatcher){
        IaCommands.mount(dispatcher,Commands.literal("lunar").then(Commands.literal("bus")
                .executes(ctx->bind(ctx.getSource().getPlayerOrException(),false))
                .then(Commands.literal("clear").executes(ctx->bind(ctx.getSource().getPlayerOrException(),true)))));
    }

    private static int bind(ServerPlayer player,boolean clear){
        var level=player.serverLevel();
        var craft=level.getEntitiesOfClass(LunarCraftEntity.class,player.getBoundingBox().inflate(16),
                lander->lander.phase()==LunarCraftEntity.Phase.LANDED && player.getUUID().equals(lander.owner())
                        && lander.distanceToSqr(player)<=256);
        if(player.isSpectator() || !player.mayBuild() || craft.size()!=1){
            player.sendSystemMessage(Component.translatable("ia.actions.bus.lander"));
            return 0;
        }
        var handling=craft.get(0).handling();
        if(clear){
            handling.inbound=handling.outbound=null;
            player.sendSystemMessage(Component.translatable("ia.actions.bus.cleared"));
            return 1;
        }
        var port=FreightData.get(level.getServer()).port(new FreightAddress(level,player.blockPosition().below()));
        if(!valid(level,craft.get(0),port) || !level.mayInteract(player,port.address.pos())){
            player.sendSystemMessage(Component.translatable("ia.actions.bus.required"));
            return 0;
        }
        if(port.sending)handling.outbound=port.id;
        else handling.inbound=port.id;
        player.sendSystemMessage(Component.translatable(port.sending?"ia.actions.bus.out":"ia.actions.bus.in"));
        return 1;
    }

    private static boolean valid(ServerLevel level,LunarCraftEntity lander,FreightPort port){
        return port!=null && port.present && port.owner.equals(lander.owner())
                && port.industrial.isEmpty() && !port.sealed && port.address.dimension().equals(level.dimension())
                && port.address.pos().closerToCenterThan(lander.position(),16) && FreightData.online(level.getServer(),port);
    }

    public void save(CompoundTag tag){
        if(inbound!=null)tag.putUUID("LunarSupplyBus",inbound);
        if(outbound!=null)tag.putUUID("LunarSampleBus",outbound);
    }

    public void load(CompoundTag tag){
        inbound=tag.hasUUID("LunarSupplyBus")?tag.getUUID("LunarSupplyBus"):null;
        outbound=tag.hasUUID("LunarSampleBus")?tag.getUUID("LunarSampleBus"):null;
    }

    public void tick(LunarCraftEntity lander,IntFunction<ItemStack> slot,BiConsumer<Integer,ItemStack> write,BooleanSupplier reserve){
        if((inbound==null && outbound==null) || !(lander.level() instanceof ServerLevel level)
                || lander.phase()!=LunarCraftEntity.Phase.LANDED || lander.tickCount%20!=0)return;
        var data=FreightData.get(level.getServer());
        if(inbound!=null){
            var target=data.port(inbound);
            if(valid(level,lander,target) && !target.sending){
                for(int i=0;i<9;i++){
                    var stack=slot.apply(i);
                    if(!is(stack,"lunar_support_kit"))continue;
                    var rest=stack.copy();
                    for(int j=0;j<FreightPort.SLOTS && !rest.isEmpty();j++)
                        rest=target.stock.insertItem(j,rest,false);
                    if(rest.getCount()!=stack.getCount()){write.accept(i,rest);break;}
                }
            }
        }
        if(outbound!=null){
            var source=data.port(outbound);
            if(!valid(level,lander,source) || !source.sending)return;
            for(int i=0;i<FreightPort.SLOTS;i++){
                var sample=source.stock.getStackInSlot(i);
                if(!is(sample,"lunar_ice_sample") && !is(sample,"lunar_ilmenite_concentrate"))continue;
                for(int j=0;j<9;j++){
                    var previous=slot.apply(j);
                    if(!previous.isEmpty() && !FreightData.sameCargo(previous,sample))continue;
                    if(previous.getCount()>=sample.getMaxStackSize())continue;
                    write.accept(j,sample.copyWithCount(previous.getCount()+1));
                    if(!reserve.getAsBoolean()){write.accept(j,previous);return;}
                    if(source.stock.extractItem(i,1,false).isEmpty())write.accept(j,previous);
                    return;
                }
            }
        }
    }

    private static boolean is(ItemStack stack,String path){
        if(stack.isEmpty())return false;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        return "immersiveastra".equals(id.getNamespace()) && path.equals(id.getPath());
    }
}
