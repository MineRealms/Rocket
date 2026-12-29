package cn.minerealms.ImmersiveAstra.diplomacy;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustrialSecurity;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Landing rights belong to the sponsoring player, never to the first player in a chunk. */
public final class Envoys {
    private Envoys() {}
    static final int IDLE=0, BOARDING=1, TRANSIT=2, VISIT=3;
    static final int LEG=100, CRUISE=1200, VISIT_TIME=2400;
    static final String HOME="Home", AWAY="Away", PHASE="Phase";
    static MissionBook book(MinecraftServer server) { return MissionLog.book(server.overworld()); }

    public static String faction(Mob mob) {
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        if (!id.getNamespace().equals("immersiveastra")) return "";
        return switch (id.getPath()) {
            case "lunar_villager", "lunar_ward" -> "luna";
            case "mars_city_grower", "mars_city_waymaster", "mars_city_ceramist",
                 "mars_city_brinemaster", "mars_city_warden" -> "ares";
            case "mercury_solar_clerk", "mercury_drill_walker" -> "solar";
            case "venus_resident", "well_patrol", "light_gatherer" -> "ishtar";
            case "europa_medusan", "europa_medusan_leader" -> "medusa";
            case "proxima_grove_tender", "proxima_night_guide" -> "grove";
            case "outer_artisan" -> "titan";
            case "pump_engineer", "ice_porter", "seam_mender", "ice_factor", "vent_mechanic" -> "guild";
            case "interstellar_trader", "interstellar_banker", "exchange_guard" -> "exchange";
            default -> "";
        };
    }

    private static Mob contact(ServerLevel level, BlockPos pos, String required) {
        return level.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(12), m ->
                m.isAlive() && !m.isPassenger() && !m.isNoAi() && !faction(m).isEmpty()
                        && (required.isEmpty() || required.equals(faction(m))))
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(pos.getX(),pos.getY(),pos.getZ())))
                .orElse(null);
    }

    public static void assault(ServerPlayer player, Mob victim) {
        String group = faction(victim);
        if (group.isEmpty() || player.isSpectator()) return;
        var data = book(player.server).edit(player.getUUID());
        // Personal hostilities cannot be used to authorize a turret to attack bystanders.
        data.putLong("War."+group, now(player)+24000);
        data.remove("Pact."+group);
        data.remove("Trust."+group);
        if (data.getInt(PHASE)!=IDLE && (group.equals(group(data,HOME)) || group.equals(group(data,AWAY))))
            cancel(player, data);
    }

    private static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    static boolean war(CompoundTag data, String group, long clock) {
        return data.getLong("War."+group)>clock;
    }
    /** An active commercial pact grants local assistance. Temporary peace and visiting crews do not. */
    public static boolean hasPact(ServerLevel level, UUID sponsor, Mob mob) {
        var group = faction(mob);
        if (group.isEmpty()) return false;
        var server = level.getServer();
        var data = book(server).find(sponsor);
        return data != null && data.getBoolean("Pact."+group)
                && !war(data,group,server.overworld().getGameTime());
    }

    public static boolean protectedFrom(ServerPlayer player, Mob mob) {
        if (mob.getTags().contains(Delegation.CREW)) return true;
        var group = faction(mob);
        if (group.isEmpty()) return false;
        var data = book(player.server).find(player.getUUID());
        return data != null && !war(data,group,now(player))
                && (data.getBoolean("Pact."+group) || data.getLong("Peace."+group)>now(player));
    }

    public static void install(CommandDispatcher<CommandSourceStack> dispatcher) {
        var tree = Commands.literal("diplomacy").executes(ctx -> command(ctx.getSource().getPlayerOrException(),"status"));
        for (String action : List.of("status","origin","destination","dispatch","claim","settle","cancel","ceasefire","treaty"))
            tree.then(Commands.literal(action).executes(ctx -> command(ctx.getSource().getPlayerOrException(), action)));
        tree.then(Commands.literal("truce").executes(ctx -> IndustrialSecurity.truce(ctx.getSource().getPlayerOrException())));
        IaCommands.mount(dispatcher,tree);
    }

    private static String group(CompoundTag data, String key) { return data.getCompound(key).getString("Group"); }
    static int say(ServerPlayer player, boolean success, String message) {
        player.sendSystemMessage(Component.literal("[星际使团] "+message));
        return success ? 1 : 0;
    }
    private static boolean pay(ServerPlayer player, Item item, int amount) {
        var stack=player.getMainHandItem();
        if (!stack.is(item) || stack.getCount()<amount) return false;
        stack.shrink(amount);
        return true;
    }

    private static int negotiate(ServerPlayer p, CompoundTag data, boolean peace) {
        Mob envoy=contact(p.serverLevel(),p.blockPosition(),"");
        if (envoy==null) return say(p,false,"12 格内没有可谈判的代表。");
        String g=faction(envoy);
        if (peace) {
            if (!war(data,g,now(p)) || !pay(p,Items.GOLD_INGOT,4))
                return say(p,false,"仅限交战期间，手持 4 金锭赔偿。");
            data.remove("War."+g);
            data.putLong("Peace."+g, now(p)+12000);
            if (envoy.getTarget()==p) envoy.setTarget(null);
            return say(p,true,g+" 已停火，恢复通商。");
        }
        if (data.getBoolean("Pact."+g) || war(data,g,now(p)) || data.getInt("Trust."+g)<2
                || !pay(p,Items.EMERALD,2)) return say(p,false,"需完成两单贸易、处于和平且手持 2 绿宝石，已缔约无需重复签署。");
        data.putBoolean("Pact."+g,true);
        return say(p,true,g+" 商约生效。交付折价并允许工程人员定居。");
    }

    private static int register(ServerPlayer p, CompoundTag data, String key) {
        var world=p.serverLevel();
        var pos=p.blockPosition();
        if (!p.mayBuild() || !world.mayInteract(p,pos.below()) || !clear(world,pos)) return say(p,false,"请站在铜块上，留出 5×5、高 30 格的露天航道。");
        var port=new CompoundTag();
        if (MissionLog.orbital(world)) {
            UUID site=MissionLog.station(world,pos,p.getUUID());
            if (site==null || HOME.equals(key)) return say(p,false,"空间站只接受到访，需同时具有建造、停靠和货运权限。");
            port.putUUID("Station",site);
            port.putString("Group","orbit");
        } else {
            var envoy=contact(world,pos,"");
            if (envoy==null) return say(p,false,"港口 12 格内需要当地文明代表。");
            port.putString("Group",faction(envoy));
        }
        port.putString("World",world.dimension().location().toString());
        port.putLong("Pos",pos.asLong());
        data.put(key,port);
        return say(p,true,key+" · "+port.getString("Group")+" 已登记。");
    }

    static boolean clear(ServerLevel world, BlockPos pos) {
        if (pos.getY()+30>=world.getMaxBuildHeight() || pos.getY()<=world.getMinBuildHeight()
                || !world.getWorldBorder().isWithinBounds(pos.offset(-2,0,-2))
                || !world.getWorldBorder().isWithinBounds(pos.offset(2,0,2))
                || !world.hasChunksAt(pos.offset(-2,-1,-2),pos.offset(2,30,2))
                || !world.isPositionEntityTicking(pos)
                || !world.getBlockState(pos.below()).is(Blocks.COPPER_BLOCK)
                || ExchangeLaw.protectedBlock(world,pos)) return false;
        for (var q:BlockPos.betweenClosed(pos.offset(-2,0,-2),pos.offset(2,29,2)))
            if (!world.isEmptyBlock(q)) return false;
        return true;
    }
    static boolean authorized(ServerPlayer p, CompoundTag port) {
        var world=p.serverLevel();
        if (!world.dimension().location().toString().equals(port.getString("World"))) return false;
        var pos=BlockPos.of(port.getLong("Pos"));
        if (!p.mayBuild() || !pos.closerThan(p.blockPosition(),32)
                || !world.mayInteract(p,pos.below()) || !clear(world,pos)) return false;
        if (MissionLog.orbital(world)) return port.hasUUID("Station")
                && port.getUUID("Station").equals(MissionLog.station(world,pos,p.getUUID()));
        return !port.hasUUID("Station") && contact(world,pos,port.getString("Group"))!=null;
    }

    static int command(ServerPlayer p, String action) {
        if (!p.isAlive() || p.isSpectator()) return 0;
        var data=book(p.server).edit(p.getUUID());
        int phase=data.getInt(PHASE);
        String a=group(data,HOME), b=group(data,AWAY);
        var dest=data.getCompound(AWAY);
        switch (action) {
            case "status" -> {
                String state=switch (phase) {
                    case BOARDING -> "升空";
                    case TRANSIT -> "航行中，抵达后请到目的港 32 格内接船";
                    case VISIT -> "到访，主手持铜锭交付或申请定居";
                    default -> "待命";
                };
                return say(p,true,state+" · "+relation(data,a,now(p))+" → "+relation(data,b,now(p))
                        +" · 剩余 "+Math.max(0,data.getLong("Due")-now(p))/20+" 秒");
            }
            case "cancel" -> {
                if (phase==IDLE) return 0;
                cancel(p,data);
                return say(p,true,"任务已撤销。");
            }
            case "ceasefire","treaty" -> { return negotiate(p,data,action.equals("ceasefire")); }
            case "claim","settle" -> {
                if (phase!=VISIT || now(p)>=data.getLong("Due") || !authorized(p,dest)
                        || !BlockPos.of(dest.getLong("Pos")).closerThan(p.blockPosition(),6)
                        || !Delegation.present(p)) return say(p,false,"须在有效访问期内靠近使团并保有目的港授权。");
                boolean pact=data.getBoolean("Pact."+a);
                if (action.equals("settle")) {
                    if (!pact || b.equals("orbit") || !Delegation.settle(p,dest))
                        return say(p,false,"定居需要始发地商约、地面空位和当地人员名额。");
                } else {
                    int price = (pact ? 6 : 8) + IndustrialSecurity.surcharge(p, b);
                    if (!pay(p, Items.COPPER_INGOT, price)) {
                        p.sendSystemMessage(Component.translatable("industry.immersiveastra.security.price", price));
                        return 0;
                    }
                    var reward=new ItemStack(b.equals("orbit") ? Items.REDSTONE : Items.IRON_INGOT, b.equals("orbit")?6:2);
                    if (!p.getInventory().add(reward)) p.drop(reward,false);
                }
                data.putInt("Trust."+a,Math.min(10,data.getInt("Trust."+a)+1));
                if (!b.equals(a)) data.putInt("Trust."+b,Math.min(10,data.getInt("Trust."+b)+1));
                cancel(p,data);
                return say(p,true,action.equals("claim") ? "订单已结算。":"领航员已加入当地聚落。");
            }
            default -> { }
        }
        if (phase!=IDLE) return say(p,false,"已有航班，请先交付或取消。");
        if (action.equals("origin") || action.equals("destination"))
            return register(p,data,action.equals("origin")?HOME:AWAY);
        var home=data.getCompound(HOME);
        if (a.isEmpty() || b.isEmpty() || home.getString("World").equals(dest.getString("World"))
                || war(data,a,now(p)) || war(data,b,now(p)) || !authorized(p,home))
            return say(p,false,"需要两个不同维度的有效港口、和平关系，并在始发港附近。");
        data.putInt(PHASE,BOARDING);
        data.putLong("Due",now(p)+LEG);
        data.putLong("Expires",now(p)+48000);
        return say(p,true,"领航员准备升空。约 65 秒后请在目的地接船。");
    }

    private static String relation(CompoundTag data, String g, long now) {
        return g.isEmpty()?"未登记":g+" "+(war(data,g,now)?"交战":data.getBoolean("Pact."+g)?"商约":
                data.getLong("Peace."+g)>now?"停火":"和平")+" 信任 "+data.getInt("Trust."+g);
    }
    static void cancel(ServerPlayer p, CompoundTag data) {
        data.remove(PHASE);
        data.remove("Due");
        data.remove("Expires");
        Delegation.clear(p.server,p.getUUID());
    }

    public static void tick(MinecraftServer server) { Delegation.tick(server); }
    public static void stop(MinecraftServer server) { Delegation.stop(server); }
}
