package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** One opt-in, bounded replenishment path per order. No loading remote chunks. */
public final class CabinSupply {
    UUID id;
    // Never reconnect an arbitrary machine at an old position after a reload.
    ItemBusPartMachine gt;
    private UUID shipment;
    private UUID priorLoad;
    private boolean auto;
    private long next;

    void save(CompoundTag t){
        if(id!=null)t.putUUID("ReceiverId",id);
        if(shipment!=null)t.putUUID("PendingLoad",shipment);
        if(priorLoad!=null)t.putUUID("PriorLoad",priorLoad);
        t.putBoolean("OrderMaterials",auto);
        t.putLong("NextOrder",next);
    }
    void load(CompoundTag t){
        if(t.hasUUID("ReceiverId"))id=t.getUUID("ReceiverId");
        if(t.hasUUID("PendingLoad"))shipment=t.getUUID("PendingLoad");
        if(t.hasUUID("PriorLoad"))priorLoad=t.getUUID("PriorLoad");
        auto=id!=null && t.getBoolean("OrderMaterials");
        next=t.getLong("NextOrder");
    }
    void stop(CabinPlatform site,CabinYard.Job j){
        if(!auto && shipment==null)return;
        auto=false;
        if(shipment!=null){
            var server=site.level.getServer();
            var data=FreightData.get(server);
            data.cancelShipment(server,shipment,j.builder);
            if(data.constructionPending(shipment))priorLoad=shipment;
            // In-flight loads finish at the original owner's bus, never at a replacement.
            shipment=null;
        }
        site.dirty();
    }
    boolean awaitingPriorLoad(CabinPlatform site){
        if(priorLoad==null)return false;
        if(FreightData.get(site.level.getServer()).constructionPending(priorLoad))return true;
        priorLoad=null;
        site.dirty();
        return false;
    }
    void clear(CabinPlatform site,CabinYard.Job j){
        stop(site,j);
        gt=null;id=null;next=0;
    }
    private static boolean usable(CabinPlatform site,ServerPlayer p,ItemBusPartMachine bus){
        var at=bus.getPos();
        return bus.getClass()==ItemBusPartMachine.class && bus.getLevel()==site.level
                && site.level.hasChunkAt(at) && MetaMachine.getMachine(site.level,at)==bus
                && p.getUUID().equals(bus.getOwnerUUID()) && bus.getControllers().isEmpty()
                && bus.isWorkingEnabled() && site.level.mayInteract(p,at);
    }
    private int fromGT(Item item,int n){
        var inv=gt.getInventory();
        var sample=new ItemStack(item);
        int left=n;
        for(int i=0;i<inv.getSlots() && left>0;i++){
            var stack=inv.getStackInSlot(i);
            if(stack.is(item) && ItemStack.matches(sample,stack.copyWithCount(1)))
                left-=inv.extractItemInternal(i,left,false).getCount();
        }
        return n-left;
    }
    public static boolean authorizes(ServerPlayer player,UUID request,UUID receiver,
                                     cn.minerealms.ImmersiveAstra.freight.FreightFilter filter,int amount){
        if(player==null || !player.isAlive())return false;
        var site=CabinPlatform.current(player);
        if(site==null || !site.ready())return false;
        var job=site.yard.job;
        if(job==null || job.paused || !job.input.auto || !request.equals(job.input.shipment)
                || !player.getUUID().equals(job.builder) || !receiver.equals(job.input.id) || job.supply==null
                || !receiver.equals(FreightData.get(site.level.getServer()).constructionPortId(player,job.supply)))return false;
        for(var e:job.missing.entrySet())
            if(e.getValue()>=amount && filter.matches(new ItemStack(e.getKey())))return true;
        return false;
    }
    void tick(CabinPlatform site,CabinYard.Job j,ServerPlayer builder){
        if(j.supply==null && gt==null)return;
        var data=FreightData.get(site.level.getServer());
        if(gt!=null){
            if(!usable(site,builder,gt)){clear(site,j);j.revision++;site.dirty();return;}
        }else{
            var actual=data.constructionPortId(builder,j.supply);
            if(actual==null || !actual.equals(id)){
                // Old saves did not store a port identity. Require one fresh bind.
                clear(site,j);j.supply=null;j.revision++;site.dirty();return;
            }
        }
        j.missing.replaceAll((item,n)->{
            if(n<=0)return 0;
            int got=gt!=null?fromGT(item,n):data.supplyConstruction(builder,j.supply,item,n);
            if(got>0){j.paid.merge(item,got,Integer::sum);site.dirty();}
            return n-got;
        });
        if(!auto || j.supplied() || awaitingPriorLoad(site))return;
        long now=site.level.getGameTime();
        if(shipment!=null){
            var receipt=data.shipment(shipment,j.builder);
            if(receipt!=null && !receipt.closed())return;
            boolean applied=data.constructionApplied(shipment,j.builder,j.missing);
            shipment=null;site.dirty();
            if(!applied){auto=false;j.revision++;return;}
        }
        if(now<next)return;
        next=now+200;
        shipment=data.orderConstruction(builder,j.supply,id,j.missing);
        if(shipment!=null)site.dirty();
    }

    static String upgrade(CabinPlatform site,ServerPlayer p,StationAnnex a,int slot){
        if(!site.ready() || !a.operational || !CabinYard.intact(site,a.cabinShape().walls()))
            return "请检查空间站与舱壁";
        int from=slot<0?a.battery:a.cells.tier(slot,a.battery);
        if(from>=a.design.tier()+2)return "电池已达此舱上限";
        int count=slot<0?(int)Arrays.stream(a.cells.save(a.battery)).filter(v->v==from).count():1;
        var sensor=CabinPlatform.sensor(from-1);
        var battery=CabinPlatform.battery();
        if(!CabinYard.canPay(p,sensor,1)||!CabinYard.canPay(p,battery,count))
            return "升级需要 "+count+" 枚 HV 锂电池与 1 枚目标等级传感器";
        CabinYard.take(p,sensor,1);CabinYard.take(p,battery,count);
        a.battery=a.cells.upgrade(slot,a.battery);
        site.dirty();
        return "四槽等级 "+Arrays.toString(a.cells.save(a.battery))+" · "+a.cells.capacity(a.battery)+" EU";
    }
    public static void commands(CommandDispatcher<CommandSourceStack> dispatcher){
        var root=Commands.literal("yard").executes(ctx->manage(ctx.getSource().getPlayerOrException(),"status",0,0));
        for(String action:new String[]{"status","gt","order","stop"})
            root.then(Commands.literal(action).executes(ctx->manage(ctx.getSource().getPlayerOrException(),action,0,0)));
        root.then(Commands.literal("upgrade")
                .then(Commands.argument("bank",IntegerArgumentType.integer(1,32))
                .then(Commands.argument("slot",IntegerArgumentType.integer(1,4))
                .executes(ctx->manage(ctx.getSource().getPlayerOrException(),"upgrade",
                        IntegerArgumentType.getInteger(ctx,"bank"),IntegerArgumentType.getInteger(ctx,"slot"))))));
        IaCommands.mount(dispatcher,root);
    }
    private static int tell(ServerPlayer p,String text,int result){
        p.sendSystemMessage(Component.literal(text));return result;
    }
    private static int manage(ServerPlayer p,String action,int bank,int slot){
        var site=CabinPlatform.current(p);
        if(site==null)return tell(p,"需要本站建造权限",0);
        var j=site.yard.job;
        int index=0;
        for(var wing:site.wings)if(wing.battery>0){
            index++;
            if(action.equals("status"))tell(p,"#"+index+" "+wing.design.title()+" "+Arrays.toString(wing.cells.save(wing.battery)),1);
            if(action.equals("upgrade") && index==bank){
                int before=wing.cells.tier(slot-1,wing.battery);
                String result=upgrade(site,p,wing,slot-1);
                return tell(p,result,wing.cells.tier(slot-1,wing.battery)>before?1:0);
            }
        }
        if(action.equals("upgrade"))return tell(p,"请用 /ia yard 核对服务舱编号",0);
        if(j==null)return tell(p,"当前没有施工单",action.equals("status")?1:0);
        var in=j.input;
        if(action.equals("status"))return tell(p,j.cursor+"/"+j.work.size()+" · 缺 "+j.missing.values().stream().mapToInt(Integer::intValue).sum()
                +" · "+(j.paused?"暂停":j.status)+" · "+(in.gt!=null?"GT 总线":in.auto?"自动订货":in.id!=null?"收货总线":"手动供料"),1);
        if(!j.builder.equals(p.getUUID()))return tell(p,"仅当前施工员可调整供料",0);
        if(action.equals("stop")){
            in.clear(site,j);j.supply=null;
        }else if(action.equals("gt")){
            if(!(MetaMachine.getMachine(site.level,p.blockPosition().below()) instanceof ItemBusPartMachine bus) || !usable(site,p,bus))
                return tell(p,"请站在自己未连接多方块、已启用的普通 GT 物品总线上",0);
            in.clear(site,j);j.supply=null;in.gt=bus;
        }else{
            if(in.awaitingPriorLoad(site))return tell(p,"前一批材料仍在途，请等待原总线结算后再启用",0);
            if(j.paused || !site.ready() || j.supply==null || in.id==null || j.supplied()
                    || !in.id.equals(FreightData.get(site.level.getServer()).constructionPortId(p,j.supply)))
                return tell(p,"先绑定自有收货总线并恢复未齐料的工单",0);
            in.auto=true;
        }
        j.revision++;site.dirty();
        return tell(p,in.auto?"自动订货已启用，使用接收端的手动精确物品线路":in.gt!=null?"已绑定 GT 物品总线":"已停止供料，在途货物仍交付原总线",1);
    }
}
