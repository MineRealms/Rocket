package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import cn.minerealms.ImmersiveAstra.environment.industry.IndustryMap.Site;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.environment.industry.IndustrialLoad.*;

/** Main-thread only. A completed recipe and a sampled working second are separate inputs. */
public final class Industry {
    private Industry() {}
    static final PlanetWeather.Forecast EMPTY=new PlanetWeather.Forecast(-1,0,100,100);
    static IndustryMap map(ServerLevel level) {return data(level).map;}
    static void dirty(ServerLevel level) {data(level).setDirty();}
    private static final Map<ServerLevel,IndustryData> CACHE=new IdentityHashMap<>();
    static IndustryData cached(ServerLevel level) {return CACHE.get(level);}
    static IndustryData data(ServerLevel l) {return CACHE.computeIfAbsent(l,IndustryData::of);}
    private static boolean mars(ServerLevel l) {return l.dimension().location().toString().equals("gcyr:mars");}

    public static void record(ServerLevel level,BlockPos pos,UUID owner,boolean mining,boolean completion,long eut) {
        record(level, pos, owner, mining, completion, eut, 1);
    }

    public static void record(ServerLevel level, BlockPos pos, UUID owner, boolean mining, boolean completion,
                              long eut, int runs) {
        if (owner == null || !level.getServer().isSameThread() || !level.hasChunkAt(pos)) return;
        map(level).touch(pos, owner, level.getGameTime()).record(mining, completion, eut, runs);
    }

    /** Report once per second. This is local production potential, not a probe of the cable network. */
    public static double solar(ServerLevel level,BlockPos panel,UUID owner,double watts,long stored) {
        if(owner==null || !level.getServer().isSameThread() || !level.hasChunkAt(panel))return watts;
        Site site=data(level).map.touch(panel,owner,level.getGameTime());
        double clean=cleanliness(level,panel);
        long generated=(long)Math.min(480,Math.max(0,watts*clean/20));
        site.generation+=generated;
        site.solar+=generated;
        if(stored>=0) {
            site.storage+=Math.min(Long.MAX_VALUE-site.storage,stored);
            site.metered=true;
        }
        return watts*clean;
    }
    // Plumes cross ownership boundaries. Wear, threat, charges and maintenance stay on the source ledger.
    private static double[] exposure(ServerLevel level, BlockPos pos) {
        double[] local = new double[2];
        map(level).around(level, pos, null, RANGE, source -> {
            double weight = influence(source.pos.distSqr(pos));
            local[0] = Math.max(local[0], weight * source.load.dust);
            local[1] = Math.max(local[1], weight * source.load.heat);
        });
        var grid=data(level).grid;
        long cell=EcoGrid.key(level,pos);
        local[0]=Math.max(local[0],grid.read(cell,0));
        local[1]=Math.max(local[1],grid.read(cell,1));
        return local;
    }

    private static double cleanliness(ServerLevel level, BlockPos pos) {
        Mode mode = IndustryData.mode();
        if (mode == Mode.EXPLORATION) return 1;
        return IndustrialLoad.cleanliness(mode, exposure(level, pos)[0]);
    }

    public static int delay(ServerLevel level,BlockPos pos,UUID owner) {
        if (owner == null || !level.getServer().isSameThread() || !level.hasChunkAt(pos)) return 0;
        Site site = map(level).get(pos, owner);
        if (site == null) return 0;
        double[] local = exposure(level, pos);
        return site.load.extraDelay(IndustryData.mode(), site.load.stress(local[0], local[1]));
    }

    public static boolean commissioned(ServerLevel level,BlockPos pos,UUID owner) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ServiceStation service
                && service.availableTo(owner) && !level.hasNeighborSignal(pos);
    }

    public static void anchor(ServerLevel level,BlockPos pos,UUID owner) {
        if(owner==null)return;
        var map=data(level).map;
        map.terminals.put(pos.immutable(),owner);
        map.touch(pos,owner,level.getGameTime());
    }
    public static void unanchor(ServerLevel level, BlockPos pos) {
        data(level).map.terminals.remove(pos);
    }

    /** One consumable treats the same owner's loaded cells in range. Spent only for a real intervention. */
    public static boolean service(ServerLevel level,BlockPos pos,UUID owner,int action) {
        if(owner==null || !level.getServer().isSameThread() || !level.hasChunkAt(pos))return false;
        IndustryData store=data(level);
        var map=store.map;
        if(action!=4 && !owner.equals(map.terminals.get(pos)))return false;
        if(action==3) {
            if(!mars(level) || !level.canSeeSky(pos.above()))return false;
            long region=ChunkPos.asLong(pos.getX()>>6,pos.getZ()>>6);
            long now=level.getGameTime();
            if(map.harvest.getOrDefault(region,0L)>now || PlanetWeather.forecast(level,pos.above()).intensity()<2)return false;
            map.harvest.put(region,now+600);
            store.setDirty();
            return true;
        }
        List<Site> list=new ArrayList<>();
        map.around(level,pos,owner,action==4?6:RANGE,list::add);
        boolean changed=false;
        if(action==2 || action==4) {
            Site worst=null;
            for(Site s:list) if(s.load.damage>=1 && (worst==null||s.load.damage>worst.load.damage))worst=s;
            if(worst==null || (action==2 && worst.load.damage<25))return false;
            worst.load.damage=Math.max(0,worst.load.damage-50);
            changed=true;
        } else {
            Map<Long, Double> scrubbed = new HashMap<>();
            for (Site s : list) {
                var a = s.load;
                if (action == 0 && a.controls < 5 && (a.dust >= 20 || a.exhaust >= 20)) {
                    a.clean();
                    if (map.exclusive(s.chunk, owner)) scrubbed.computeIfAbsent(s.chunk, key ->
                            PollutionBridge.scrub(level, s.pos, 4) > 0 ? PollutionBridge.sample(level, s.pos) : -1);
                    changed = true;
                } else if (action == 1 && a.cooling < 5 && (a.heat >= 25 || a.instability >= 25)) {
                    a.cool();
                    changed = true;
                }
            }
            if (!scrubbed.isEmpty()) for (Site s : list) {
                double remaining = scrubbed.getOrDefault(s.chunk, -1.0);
                if (remaining >= 0) s.load.exhaust = clamp(remaining * 4);
            }
        }
        if(changed)store.setDirty();
        return changed;
    }

    public static boolean raidsEnabled() {return IndustryData.patrols() && !Ecology.iiic() && IndustryData.mode()!=Mode.EXPLORATION;}
    public static boolean canDefend(ServerLevel level,BlockPos source,ServerPlayer owner,BlockPos at) {
        if(owner==null || !owner.isAlive() || owner.isSpectator() || owner.level()!=level
                || !level.hasChunkAt(source) || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at)
                || !level.mayInteract(owner,source) || !level.mayInteract(owner,at))return false;
        if(data(level).map.get(source,owner.getUUID())==null)return false;
        return map(level).exclusive(ChunkPos.asLong(at), owner.getUUID())
                && IndustryClaims.allowed(level,owner,source) && IndustryClaims.allowed(level,owner,at);
    }

    static void resumeChunk(ServerLevel level, long chunk) {
        if (!level.getServer().isSameThread()) return;
        var cached = CACHE.get(level);
        if (cached != null) {
            cached.map.resume(chunk);
            cached.grid.resume(chunk,level.getGameTime());
        }
    }

    public static void stop(MinecraftServer server) {
        CACHE.keySet().removeIf(level->level.getServer()==server);
        IndustrialSecurity.stop(server);
        EnvironmentPanel.stop(server);
    }

    public static void transport(MinecraftServer server) { EcoGrid.tick(server); }

    public static void tick(MinecraftServer server) {
        IndustrialSecurity.tick(server);
        for(ServerLevel level:server.getAllLevels()) {
            var store=data(level);
            var map=store.map;
            long now=level.getGameTime();
            if(map.harvest.values().removeIf(time->time<=now))store.setDirty();
            if(!map.terminals.isEmpty())map.terminals.keySet().removeIf(p->!level.hasChunkAt(p));
            RoomClimate.tick(level);
            Biosphere.tick(level);
            Ecology.tick(level);
            if(map.active.isEmpty())continue;
            boolean red=mars(level), moon=level.dimension().location().toString().equals("gcyr:luna");
            boolean observe=server.getTickCount()%200==0;
            Map<UUID,Site> notice=observe?new HashMap<>():null;
            var flows = map.distribute(level::hasChunkAt);
            var pollution = new HashMap<Long, Double>();
            for(Iterator<Site> it=map.active.iterator();it.hasNext();) {
                Site site=it.next();
                if(site.sky==EMPTY
                        || site.sky.seconds()<=1 && site.sky.seconds()>=0 || (server.getTickCount()/20+site.chunk)%5==0)
                    site.sky=PlanetWeather.forecast(level,site.pos.above());
                else if(site.sky.seconds()>1)site.sky=new PlanetWeather.Forecast(site.sky.seconds()-1,0,site.sky.minimumLight(),site.sky.light());
                var a=site.load;
                double external = pollution.computeIfAbsent(site.chunk, key -> Ecology.sample(level, site.pos));
                var flow = flows.get(site);
                if (flow == null) a.step(0, 0, 0, 0, 0, red, moon, site.sky.intensity(), external, IndustryData.mode());
                else flow.step(a, red, moon, site.sky.intensity(), external, IndustryData.mode());
                EcoGrid.source(level,site,external>=0);
                site.finishMeter();
                site.clearSample();
                if(a.canRetire(++site.idle)) {
                    it.remove();
                    site.measured = false;
                    if(a.idle() && site.nextPatrol<=now)map.forget(site);
                    continue;
                }
                if(observe && site.idle<30) {
                    var owner=server.getPlayerList().getPlayer(site.owner);
                    if(owner==null || owner.level()!=level || !site.pos.closerToCenterThan(owner.position(),80))continue;
                    notice.merge(site.owner,site,(first,next)->first.load.threat>=next.load.threat?first:next);
                }
            }
            if(observe)for(Site site:notice.values()) {
                ServerPlayer player=server.getPlayerList().getPlayer(site.owner);
                if(player==null)continue;
                int band=site.load.stress()>=80?2:site.load.stress()>=55?1:0;
                if(band>site.load.warningBand && (site.lastMessage==0 || now-site.lastMessage>600)) {
                    player.sendSystemMessage(text("alarm",site.pos.toShortString(),reason(site),site.load.stress()));
                    site.lastMessage=now;
                }
                site.load.warningBand=band;
                IndustrialSecurity.check(level,site.pos,player);
            }
            store.setDirty();
        }
    }

    public static int metric(ServerLevel level,BlockPos pos,String key) {return metric(level,pos,null,key);}
    public static int metric(ServerLevel level,BlockPos pos,UUID owner,String key) {
        int none="env_net".equals(key)?Integer.MIN_VALUE:-1;
        if(level==null || pos==null || !level.hasChunkAt(pos) || !level.getServer().isSameThread())return none;
        if(key.startsWith("env_grid_")) {
            String channel=key.substring(9);
            if(channel.equals("stage"))return Biosphere.stage(level,pos);
            if(EcoGrid.CHANNELS.contains(channel))return EcoGrid.value(level,pos,channel);
        }
        IndustryMap map=map(level);
        Site site=owner==null?null:map.get(pos,owner);
        if(site==null) {
            Site[] closest={null};
            map.around(level,pos,owner,RANGE,s->{
                if(closest[0]==null||s.pos.distSqr(pos)<closest[0].pos.distSqr(pos))closest[0]=s;
            });
            site=closest[0];
        }
        if(site==null)return none;
        if(key.equals("env_net")||key.equals("env_deficit")||key.equals("env_reserve")) {
            long[] energy={0,0,0,-1,0};
            map.around(level,pos,site.owner,RANGE,s->{
                if (!s.measured) return;
                energy[4]++;
                energy[0]+=s.net;
                energy[1]+=s.predicted;
                if(s.reserveEU>=0){energy[2]+=Math.min(Long.MAX_VALUE-energy[2],s.reserveEU); energy[3]=0;}
            });
            if (energy[4] == 0) return none;
            if(key.equals("env_net"))return (int)Math.max(Integer.MIN_VALUE+1L,Math.min(Integer.MAX_VALUE,energy[0]));
            long gap=Math.max(0,-energy[1]);
            if(key.equals("env_deficit"))return (int)Math.min(Integer.MAX_VALUE,gap);
            return energy[3]<0||gap==0?-1:(int)Math.min(Integer.MAX_VALUE,energy[2]/20/gap);
        }
        var a=site.load;
        return switch(key) {
            case "env_dust" -> percent(exposure(level, pos)[0]);
            case "env_heat" -> percent(exposure(level, pos)[1]);
            case "env_pollution" -> percent(a.exhaust);
            case "env_stress" -> {
                double[] local = exposure(level, pos);
                yield a.stress(local[0], local[1]);
            }
            case "env_threat" -> percent(a.threat);
            case "env_filter" -> percent(a.controls);
            case "env_service" -> percent(a.damage);
            case "env_stability" -> 100-percent(a.instability);
            case "env_relations" -> a.relations();
            case "env_recovery" -> percent(a.recovery);
            case "env_reason" -> a.reason(site.sky.intensity());
            case "env_weather" -> site.sky.intensity();
            case "env_warning" -> site.sky.seconds();
            case "env_low" -> percent(site.sky.minimumLight()*cleanliness(level,pos));
            case "env_light" -> percent(site.sky.light()*cleanliness(level,pos));
            default -> none;
        };
    }
    static Component text(String key,Object...args){return Component.translatable("ia.industry."+key,args);}
    static Component reason(Site site){return text("reason."+site.load.reason(site.sky.intensity()));}
    public static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        IaCommands.mount(dispatcher,Commands.literal("environment")
                .executes(ctx->report(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("panel").executes(ctx->EnvironmentPanel.open(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("forecast").executes(ctx->forecast(ctx.getSource().getPlayerOrException()))));
    }
    private static int forecast(ServerPlayer player) {
        var e=PlanetWeather.forecast(player.serverLevel(),player.blockPosition());
        player.sendSystemMessage(text("forecast",e.intensity(),e.light(),e.minimumLight(),
                e.seconds()<0?text("none"):e.seconds()==0?text("active"):text("in",e.seconds())));
        return 1;
    }
    static int report(ServerPlayer player) {
        forecast(player);
        var level=player.serverLevel();
        var pos=player.blockPosition();
        var owner=player.getUUID();
        List<Site> local=new ArrayList<>();
        map(level).around(level,pos,owner,RANGE,local::add);
        if(local.isEmpty()){player.sendSystemMessage(text("empty"));return 1;}
        local.sort(Comparator.comparingInt((Site s)->s.load.stress()).reversed());
        int gap=metric(level,pos,owner,"env_deficit");
        int seconds=metric(level,pos,owner,"env_reserve");
        Component reserve=gap==0 ? text("balanced") : seconds<0 ? text("unknown") : text("reserve",seconds);
        int net = metric(level, pos, owner, "env_net");
        player.sendSystemMessage(text("report",text("mode."+IndustryData.mode().name().toLowerCase(Locale.ROOT)),
                local.size(), net == Integer.MIN_VALUE ? text("unknown") : net, gap < 0 ? text("unknown") : gap, reserve));
        for(Site s:local.subList(0,Math.min(4,local.size()))) {
            var a=s.load;
            player.sendSystemMessage(text("area",s.pos.toShortString(),reason(s),percent(a.dust),percent(a.heat),
                    percent(a.exhaust),100-percent(a.instability),percent(a.damage),percent(a.controls),
                    percent(a.threat),a.relations(),percent(a.recovery)));
        }
        return local.size();
    }
}
