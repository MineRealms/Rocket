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
    private static Component text(String key, Object... args) {
        return Component.translatable("ia.outreach.envoy." + key, args);
    }
    static int say(ServerPlayer player, boolean success, String key, Object... args) {
        player.sendSystemMessage(text("message", text(key, args)));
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
        if (envoy==null) return say(p,false,"contact");
        String g=faction(envoy);
        if (peace) {
            if (!war(data,g,now(p)) || !pay(p,Items.GOLD_INGOT,4))
                return say(p,false,"reparations");
            data.remove("War."+g);
            data.putLong("Peace."+g, now(p)+12000);
            if (envoy.getTarget()==p) envoy.setTarget(null);
            return say(p,true,"ceasefire",text("group."+g));
        }
        if (data.getBoolean("Pact."+g) || war(data,g,now(p)) || data.getInt("Trust."+g)<2
                || !pay(p,Items.EMERALD,2)) return say(p,false,"pact_cost");
        data.putBoolean("Pact."+g,true);
        return say(p,true,"signed",text("group."+g));
    }

    private static int register(ServerPlayer p, CompoundTag data, String key) {
        var world=p.serverLevel();
        var pos=p.blockPosition();
        if (!p.mayBuild() || !world.mayInteract(p,pos.below()) || !clear(world,pos)) return say(p,false,"clearance");
        var port=new CompoundTag();
        if (MissionLog.orbital(world)) {
            UUID site=MissionLog.station(world,pos,p.getUUID());
            if (site==null || HOME.equals(key)) return say(p,false,"station");
            port.putUUID("Station",site);
            port.putString("Group","orbit");
        } else {
            var envoy=contact(world,pos,"");
            if (envoy==null) return say(p,false,"local");
            port.putString("Group",faction(envoy));
        }
        port.putString("World",world.dimension().location().toString());
        port.putLong("Pos",pos.asLong());
        data.put(key,port);
        return say(p,true,"registered",text(HOME.equals(key)?"home":"away"),text("group."+port.getString("Group")));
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
                    case BOARDING -> "boarding";
                    case TRANSIT -> "transit";
                    case VISIT -> "visit";
                    default -> "idle";
                };
                return say(p,true,"status",text(state),relation(data,a,now(p)),relation(data,b,now(p)),
                        Math.max(0,data.getLong("Due")-now(p))/20);
            }
            case "cancel" -> {
                if (phase==IDLE) return 0;
                cancel(p,data);
                return say(p,true,"cancelled");
            }
            case "ceasefire","treaty" -> { return negotiate(p,data,action.equals("ceasefire")); }
            case "claim","settle" -> {
                if (phase!=VISIT || now(p)>=data.getLong("Due") || !authorized(p,dest)
                        || !BlockPos.of(dest.getLong("Pos")).closerThan(p.blockPosition(),6)
                        || !Delegation.present(p)) return say(p,false,"authority");
                boolean pact=data.getBoolean("Pact."+a);
                if (action.equals("settle")) {
                    if (!pact || b.equals("orbit") || !Delegation.settle(p,dest))
                        return say(p,false,"settlement");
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
                return say(p,true,action.equals("claim") ? "claimed":"settled");
            }
            default -> { }
        }
        if (phase!=IDLE) return say(p,false,"busy");
        if (action.equals("origin") || action.equals("destination"))
            return register(p,data,action.equals("origin")?HOME:AWAY);
        var home=data.getCompound(HOME);
        if (a.isEmpty() || b.isEmpty() || home.getString("World").equals(dest.getString("World"))
                || war(data,a,now(p)) || war(data,b,now(p)) || !authorized(p,home))
            return say(p,false,"departure");
        data.putInt(PHASE,BOARDING);
        data.putLong("Due",now(p)+LEG);
        data.putLong("Expires",now(p)+48000);
        return say(p,true,"dispatch");
    }

    private static Component relation(CompoundTag data, String g, long now) {
        if (g.isEmpty()) return text("unregistered");
        String state = war(data,g,now) ? "war" : data.getBoolean("Pact."+g) ? "pact" :
                data.getLong("Peace."+g)>now ? "truce" : "peace";
        return text("relation", text("group."+g), text(state), data.getInt("Trust."+g));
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
