package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.environment.industry.Industry;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import static cn.minerealms.ImmersiveAstra.freight.ColonyPlan.Phase;

/** Opt-in destination projects. Project payments and cargo share FreightData's save boundary. */
public final class ColonyNetwork {
    static final int MAX_BUSES=32;
    static final class Charter {
        final ColonyPlan plan;
        FreightAddress landing;
        final Set<UUID> receivers=new LinkedHashSet<>();
        Charter(ColonyPlan plan) {this.plan=plan;}
    }
    private final FreightData freight;
    final Map<UUID,Charter> owners=new HashMap<>();
    ColonyNetwork(FreightData freight) {this.freight=freight;}

    // Called only from authorized outbound unloading. Refunds, route reservations and GUI moves never enter here.
    void accepted(InterplanetaryFreight.RoutePlan route,FreightPort port,ItemStack stack,int received) {
        Charter charter=owners.get(port.owner);
        if(charter==null || port.sending || !port.publicAccess() || received<=0)return;
        var plan=charter.plan;
        var from=route.source();
        var to=route.target();
        if(plan.importFromEarth(to.station(),from.body()))freight.setDirty();
        if(stack.isEmpty() || !charter.receivers.contains(port.id)
                || !plan.accepts(from.station(),from.body(),to.station(),to.body()))return;
        String key=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        int wanted=Math.min(received,plan.due(key));
        if(wanted==0 || !FreightData.sameCargo(stack,stack.getItem().getDefaultInstance()))return;
        if(plan.phase==Phase.EXPEDITION) {
            if(!route.home().equals(plan.secondary) || !atLanding(charter,port.address))return;
            charter.landing=charter.landing==null ? port.address : charter.landing;
        }
        // The service station must actually be placed, powered and commissioned here before completion.
        int paid=0;
        if(key.equals("immersiveastra:environmental_service")) {
            paid=wanted;
        } else for(int i=0;i<port.stock.getSlots() && paid<wanted;i++) {
            if(!FreightData.sameCargo(stack,port.stock.getStackInSlot(i)))continue;
            paid+=port.stock.extractItem(i,wanted-paid,false).getCount();
        }
        if(paid>0) {
            plan.record(key,paid,to.body());
            freight.setDirty();
        }
    }

    static boolean atLanding(Charter c,FreightAddress site) {
        return c.landing==null || c.landing.dimension().equals(site.dimension())
                && c.landing.pos().distSqr(site.pos())<=32*32;
    }

    public static void generated(ServerLevel level,BlockPos pos,UUID owner,long delivered) {
        if(owner==null || delivered<=0 || !level.getServer().isSameThread())return;
        var data=FreightData.get(level.getServer());
        var charter=data.colonies.owners.get(owner);
        if(charter==null || charter.plan.phase!=Phase.RESILIENCE || !charter.plan.trial
                || charter.plan.eu>=ColonyPlan.REQUIRED_EU)return;
        var station=OrbitalFreight.industrialSite(level,pos,owner);
        if(station!=null && charter.plan.generate(station.station(),delivered))data.setDirty();
    }

    public static void produced(ServerLevel level,BlockPos pos,UUID owner,ResourceLocation recipe) {
        if(owner==null || recipe==null || !level.getServer().isSameThread()
                || !"immersiveastra".equals(recipe.getNamespace()))return;
        var data=FreightData.get(level.getServer());
        var charter=data.colonies.owners.get(owner);
        if(charter==null || charter.plan.phase!=Phase.EXPEDITION && charter.plan.phase!=Phase.RESILIENCE)return;
        var station=OrbitalFreight.industrialSite(level,pos,owner);
        if(station!=null && (charter.plan.phase!=Phase.EXPEDITION || charter.plan.secondBody.equals(station.body()))
                && charter.plan.made(station.station(),recipe.getPath()))data.setDirty();
    }

    // Only loaded receivers in walking range. No chunk tickets or cross-world pulls.
    public static void supply(ServerLevel level,BlockPos center,UUID owner,
                              java.util.function.Consumer<FreightPortBlockEntity> pull) {
        var data=FreightData.get(level.getServer());
        var charter=data.colonies.owners.get(owner);
        if(charter==null || charter.plan.crew()==0)return;
        int range=charter.plan.crew()*4;
        for(UUID id:charter.receivers) {
            var port=data.port(id);
            if(port==null || !owner.equals(port.owner) || !port.publicAccess() || port.sending
                    || !level.dimension().equals(port.address.dimension()))continue;
            BlockPos pos=port.address.pos();
            if(!pos.closerThan(center,range+ColonyWorkforce.MAX_BONUS+0.01) || pos.distSqr(center)<=1 || !FreightData.online(level.getServer(),port))continue;
            var station=InterplanetaryFreight.endpoint(level.getServer(),port.address,owner);
            if(station==null || station.station()!=null && !station.equals(OrbitalFreight.industrialSite(level,center,owner)))continue;
            if(level.getBlockEntity(pos) instanceof FreightPortBlockEntity tile)
                ColonyWorkforce.dispatch(level,center,owner,charter.plan.crew(),port,tile,pull);
        }
    }

    public static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root=Commands.literal("colony").executes(ctx->command(ctx.getSource().getPlayerOrException(),"status"));
        root.then(Commands.literal("gui").executes(ctx -> {
            ColonyPanel.open(ctx.getSource().getPlayerOrException());
            return 1;
        }));
        for (String action : ColonyPanel.ACTIONS)
            root.then(Commands.literal(action).executes(ctx -> command(ctx.getSource().getPlayerOrException(), action)));
        ColonyRelocation.register(root);
        IaCommands.mount(dispatcher,root);
    }
    private static Component msg(String key,Object... args) {
        return Component.translatable("ia.colony."+key,args);
    }
    private static int fail(ServerPlayer p,String reason) {p.sendSystemMessage(msg(reason));return 0;}
    private static int command(ServerPlayer player, String action) {
        var panel = new ColonyPanel(player);
        String error = panel.apply(action);
        if (error != null) return fail(player, error);
        if (action.equals("subscribe")) player.sendSystemMessage(msg("subscribed", panel.target.pos().toShortString()));
        return show(player, panel.charter);
    }
    boolean commission(ServerLevel level, UUID owner, BlockPos pos) {
        var charter = owners.get(owner);
        if (charter == null || charter.plan.phase != Phase.COMMISSION || charter.landing == null
                || !atLanding(charter, new FreightAddress(level, pos))
                || !Industry.commissioned(level, pos, owner)) return false;
        charter.plan.phase = Phase.SETTLED;
        freight.setDirty();
        return true;
    }

    private static int show(ServerPlayer player,Charter charter) {
        if(charter==null)return fail(player,"help");
        var plan=charter.plan;
        var phase=plan.phase;
        player.sendSystemMessage(msg("summary",msg("phase."+phase.name().toLowerCase(Locale.ROOT)),
                plan.crew(),plan.crew()*4,charter.receivers.size()));
        for(var need:phase.needs) {
            var item=BuiltInRegistries.ITEM.get(ResourceLocation.parse(need.item()));
            player.sendSystemMessage(msg("bill",item.getDescription(),need.count()-plan.due(need.item()),need.count()));
        }
        if(phase==Phase.RESILIENCE)player.sendSystemMessage(msg(plan.trial?"power":"ready",
                plan.eu,ColonyPlan.REQUIRED_EU,plan.production&1,(plan.production>>1)&1,(plan.production>>2)&1));
        if(phase==Phase.EXPEDITION)player.sendSystemMessage(msg("manufacture",plan.secondBody,
                (plan.production&1), (plan.production>>1)&1, (plan.production>>2)&1,
                plan.destination.isEmpty()?"—":plan.destination));
        if(charter.landing!=null)player.sendSystemMessage(msg("landing",plan.destination,charter.landing.pos().toShortString()));
        var level=player.serverLevel();
        int stress=Industry.metric(level,player.blockPosition(),player.getUUID(),"env_stress");
        int reserve=Industry.metric(level,player.blockPosition(),player.getUUID(),"env_reserve");
        player.sendSystemMessage(msg("local",stress<0?"—":stress,reserve<0?"—":reserve));
        return 1;
    }

    ListTag save() {
        var list=new ListTag();
        owners.forEach((owner,charter)->{
            var p=charter.plan;
            var tag=new CompoundTag();
            tag.putUUID("Owner",owner);
            tag.putUUID("Home",p.home);
            if(charter.landing!=null)tag.put("Landing",charter.landing.save());
            if(p.secondary!=null)tag.putUUID("Second",p.secondary);
            tag.putString("Body",p.secondBody);
            tag.putString("Destination",p.destination);
            tag.putString("Phase",p.phase.name());
            tag.putBoolean("Trial",p.trial);
            tag.putLong("EU",p.eu);
            tag.putInt("Made",p.production);
            var paid=new CompoundTag();
            p.paid.forEach(paid::putInt);
            tag.put("Paid",paid);
            var receivers=new ListTag();
            for(var id:charter.receivers) {
                var entry=new CompoundTag();
                entry.putUUID("Port",id);
                receivers.add(entry);
            }
            tag.put("Receivers",receivers);
            list.add(tag);
        });
        return list;
    }
    void load(ListTag list) {
        for(int i=0;i<list.size();i++) {
            var tag=list.getCompound(i);
            if(!tag.hasUUID("Owner") || !tag.hasUUID("Home"))continue;
            var p=new ColonyPlan(tag.getUUID("Home"));
            try {p.phase=Phase.valueOf(tag.getString("Phase"));}catch(IllegalArgumentException e){continue;}
            if(tag.hasUUID("Second"))p.secondary=tag.getUUID("Second");
            if((p.phase==Phase.EXPEDITION || p.phase==Phase.SETTLED || p.phase==Phase.COMMISSION) && p.secondary==null)continue;
            p.secondBody=tag.getString("Body");
            p.destination=tag.getString("Destination");
            p.trial=tag.getBoolean("Trial") && p.phase==Phase.RESILIENCE;
            p.eu=Math.max(0,Math.min(ColonyPlan.REQUIRED_EU,tag.getLong("EU")));
            p.production=Math.max(0,Math.min(7,tag.getInt("Made")));
            var paid=tag.getCompound("Paid");
            for(var need:p.phase.needs) {
                int amount=Math.min(need.count(),paid.getInt(need.item()));
                if(amount>0)p.paid.put(need.item(),amount);
            }
            var charter=new Charter(p);
            if(tag.contains("Landing"))charter.landing=FreightAddress.read(tag.getCompound("Landing"));
            for(Tag entry:tag.getList("Receivers",Tag.TAG_COMPOUND))
                if(entry instanceof CompoundTag bus && bus.hasUUID("Port") && charter.receivers.size()<MAX_BUSES)
                    charter.receivers.add(bus.getUUID("Port"));
            owners.put(tag.getUUID("Owner"),charter);
        }
    }
}
