package cn.minerealms.ImmersiveAstra.environment.weather;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.PlanetClimate;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Server-authoritative weather. Only active observers sample the world, never whole regions. */
public final class PlanetWeather {
    private PlanetWeather() {}
    private static final Map<MinecraftServer, Session> SESSIONS = new WeakHashMap<>();
    private record Plume(BlockPos center, long start) {}
    private record Drill(SpaceWeather front, long start) {}
    private static final class Session {
        final Map<UUID,Plume> dust = new HashMap<>();
        final Map<UUID,Drill> drills = new HashMap<>();
    }

    private static Session session(MinecraftServer server) {
        return SESSIONS.computeIfAbsent(server, ignored -> new Session());
    }

    public static void stop(MinecraftServer server) { SESSIONS.remove(server); }

    public static void mined(ServerPlayer p, ServerLevel level, BlockPos at, BlockState state) {
        if (p.isCreative() || p.isSpectator() || !level.dimension().location().toString().equals("gcyr:luna")) return;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!(id.getNamespace().equals("gcyr") && (id.getPath().contains("lunar") || id.getPath().contains("moon"))
                || id.getNamespace().equals("immersiveastra") && id.getPath().startsWith("geo_luna_0"))) return;
        long now = level.getGameTime()/20;
        session(level.getServer()).dust.compute(p.getUUID(), (actor,last) ->
                last != null && last.center.closerThan(at,6) && now-last.start < 6
                        ? last : new Plume(at.immutable(),now));
    }

    private static SpaceWeather.Window window(ServerLevel level, SpaceWeather event, BlockPos at) {
        long now = level.getGameTime()/20;
        var state = SESSIONS.get(level.getServer());
        if (state != null) {
            if (event == SpaceWeather.DUST) {
                Plume nearest = null;
                for (var plume : state.dust.values()) {
                    if (now >= plume.start && now < plume.start + event.duration && plume.center.closerThan(at, 16)
                            && (nearest == null || plume.center.distSqr(at) < nearest.center.distSqr(at))) nearest = plume;
                }
                if (nearest != null)
                    return new SpaceWeather.Window((int)(now-nearest.start), (int)Math.sqrt(nearest.center.distSqr(at)));
            }
        }
        return event.at(level.getSeed(), now);
    }

    private static Exposure sample(ServerLevel level, BlockPos pos, SpaceWeather front, SpaceWeather.Window time, boolean vent) {
        int ceiling = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ());
        String biome = level.getBiome(pos).unwrapKey().map(k -> k.location().getPath()).orElse("");
        boolean wet = !level.getFluidState(pos).isEmpty();
        // A shallow surface pool is not a roof. Never scan down a deep ocean.
        if (wet && ceiling > pos.getY() && ceiling <= pos.getY()+3) {
            int y = pos.getY();
            while (y < ceiling && !level.getFluidState(pos.atY(y)).isEmpty()
                    && level.getBlockState(pos.atY(y)).getCollisionShape(level,pos.atY(y)).isEmpty()) y++;
            if (y == ceiling) ceiling = pos.getY();
        }
        int depth = Math.max(0,ceiling - pos.getY());
        return new Exposure(pos.getX(),pos.getY(),pos.getZ(),time.second(),front.duration,time.phase(),depth,
                biome,wet,depth == 0,vent || front == SpaceWeather.DUST);
    }

    /** Called at the array, independent of player presence. No sky or eclipse attenuation is counted twice. */
    public static double transmission(ServerLevel level, BlockPos at) {
        var event = SpaceWeather.of(level.dimension().location().toString());
        if (event == null || event.transmission(3) == 1 || !level.hasChunkAt(at)) return 1;
        var time = window(level,event,at);
        if (time == null || !time.active()) return 1;
        int strength = event.intensity(sample(level,at.above(),event,time,false));
        return event.transmission(adjusted(level, at, event, strength));
    }

    private static int adjusted(ServerLevel level, BlockPos pos, SpaceWeather event, int intensity) {
        if (event != SpaceWeather.SAND || intensity == 0) return intensity;
        return Math.max(0, intensity - cn.minerealms.ImmersiveAstra.environment.industry.Biosphere.shield(level, pos));
    }

    /** Local weather can change the second field sample, never the base output or mining reserves. */
    public static int sampling(ServerLevel level, BlockPos instrument) {
        var event = SpaceWeather.of(level.dimension().location().toString());
        if (event == null || !level.hasChunkAt(instrument)) return 0;
        var time = window(level,event,instrument);
        if (time == null || !time.active()) return 0;
        var at = instrument.above();
        var vent = WeatherEffects.vent(level,at,event);
        var intensity = event.intensity(sample(level,at,event,time,vent != null));
        if (intensity < 2) return 0;
        return switch (event) {
            case METHANE, ASH, PLUME, VAPOUR -> vent == null ? 0 : 1;
            case AURORA, QUAKE, RADIATION, SAND, FLARE, SOLAR_WIND -> -1;
            default -> 0;
        };
    }

    /** A local observer may miss the moving dust band but still witnesses its weather cycle. */
    public static boolean inMarsStorm(long seed, long second) {
        return SpaceWeather.SAND.at(seed, second).active();
    }

    public record Forecast(int seconds, int intensity, int minimumLight, int light) {}

    /** Sample actual local exposure. Reuse one terrain read for the entire forecast, no time or RNG mutation. */
    public static Forecast forecast(ServerLevel level, BlockPos at) {
        var event = SpaceWeather.of(level.dimension().location().toString());
        if (event == null || !level.hasChunkAt(at)) return new Forecast(-1,0,100,100);
        var time = window(level,event,at);
        if (time == null) return new Forecast(-1,0,100,100);
        var e = sample(level,at,event,time,time.active() && WeatherEffects.vent(level,at,event)!=null);
        int intensity = time.active()?event.intensity(e):0;
        int peak = intensity;
        if (event.transmission(3)<1 && peak<3) {
            for (int t=Math.max(0,time.second());t<event.duration && peak<3;t++) {
                var point=new Exposure(e.x(),e.y(),e.z(),t,e.duration(),e.phase(),e.depth(),e.biome(),e.wet(),e.sky(),e.nearVent());
                peak=Math.max(peak,event.intensity(point));
            }
        }
        peak = adjusted(level, at, event, peak);
        intensity = adjusted(level, at, event, intensity);
        return new Forecast(Math.max(0,-time.second()),intensity,(int)Math.round(event.transmission(peak)*100),
                (int)Math.round(event.transmission(intensity)*100));
    }

    private static boolean sheltered(ServerPlayer player) {
        if (PlanetClimate.pressurizedCabin(player)) return true;
        var room = Habitats.local(player.serverLevel(),BlockPos.containing(player.getEyePosition()));
        return room != null && room.temperate() && room.breathable() && (room.active() || room.pressure() > 10);
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("ia.weather."+key,args);
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount()%20 != 0) return;
        var state = SESSIONS.get(server);
        if (state != null) {
            long now = server.overworld().getGameTime()/20;
            state.dust.values().removeIf(p -> now >= p.start + SpaceWeather.DUST.duration);
            state.drills.entrySet().removeIf(e -> now >= e.getValue().start + e.getValue().front.duration);
        }
        for (var player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) continue;
            var level = player.serverLevel();
            var front = SpaceWeather.of(level.dimension().location().toString());
            if (front == null) continue;
            var at = player.blockPosition();
            var time = window(level,front,at);
            var preview = state == null ? null : state.drills.get(player.getUUID());
            if (preview != null && preview.front == front && level.hasChunkAt(at)) {
                WeatherEffects.render(player,front,3,WeatherEffects.vent(level,at,front));
                if ((level.getGameTime()/20-preview.start)%5 == 0)
                    player.displayClientMessage(text("demo",text(front.id),3,
                            front.duration - (level.getGameTime()/20-preview.start),text(front.id+".tip")),true);
            }
            if (time == null) continue;
            if (time.warning() && -time.second()%10 == 0 && front != SpaceWeather.GEOMAGNETIC)
                player.displayClientMessage(text("warning",text(front.id),-time.second(),text(front.id+".tip")),true);
            if (!time.active() || !level.hasChunkAt(at) || sheltered(player)) continue;
            var vent = WeatherEffects.vent(level,at,front);
            var local = sample(level,at,front,time,vent != null);
            int intensity = adjusted(level, at, front, front.intensity(local));
            if (intensity == 0) continue;
            if (preview == null || preview.front != front) WeatherEffects.render(player,front,intensity,vent);
            if (front == SpaceWeather.GEOMAGNETIC) continue;
            if (time.second()%5 == 0)
                player.displayClientMessage(text("live",text(front.id),intensity,
                        front.duration-time.second(),text(front.id+".tip")),true);
            if (!player.isCreative()) affect(player,front,intensity,time.second());
        }
    }

    private static void affect(ServerPlayer player, SpaceWeather event, int strength, int second) {
        if (event == SpaceWeather.AURORA) return; // Instrument drift, not a radiation dose.
        var shield = player.getOffhandItem();
        if (shield.is(WeatherGeology.screen())) {
            if (strength >= 2 && second%6 == 0) {
                int wear = shield.getDamageValue()+1;
                if (wear >= shield.getMaxDamage()) shield.shrink(1);
                else shield.setDamageValue(wear);
            }
            strength = Math.max(0,strength-2);
        }
        if (strength == 0) return;
        if (strength >= 2 && second%3 == 0) {
            var effect = switch (event) {
                case DUST, SAND, ASH, TIDE -> MobEffects.DIG_SLOWDOWN;
                case RADIATION, SOLAR_WIND, FLARE -> MobEffects.WEAKNESS;
                default -> MobEffects.MOVEMENT_SLOWDOWN;
            };
            player.addEffect(new MobEffectInstance(effect,70,strength-2,false,false,true));
        }
        switch (event) {
            case RADIATION, SOLAR_WIND, FLARE -> {
                if (second%5 == 0 && strength >= 2) player.hurt(player.damageSources().magic(),strength-1);
            }
            case SHARDS, ASH, SULFUR, PLUME, VAPOUR, TIDE -> {
                if (strength == 3 && second%4 == 0) player.hurt(player.damageSources().generic(),2);
            }
            case QUAKE -> {
                if (strength >= 2 && player.onGround() && second%3 == 0 && !player.isShiftKeyDown()) {
                    player.push(.09*Math.sin(second),.12,.09*Math.cos(second));
                    player.hurtMarked = true;
                }
            }
            case METHANE, FROST -> {
                if (strength == 3 && second%6 == 0) player.hurt(player.damageSources().freeze(),1);
            }
            default -> {}
        }
    }

    public static void commands(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher,
                                LiteralArgumentBuilder<CommandSourceStack> root) {
        root.then(Commands.literal("weather").executes(c -> report(c.getSource().getPlayerOrException(),0)));
        IaCommands.mount(dispatcher,IaCommands.admin().then(Commands.literal("expedition").then(Commands.literal("weather")
                .then(Commands.literal("preview").requires(s -> s.hasPermission(2))
                        .executes(c -> report(c.getSource().getPlayerOrException(),1)))
                .then(Commands.literal("clear").requires(s -> s.hasPermission(2))
                        .executes(c -> report(c.getSource().getPlayerOrException(),-1))))));
    }

    private static int report(ServerPlayer player, int action) {
        var level = player.serverLevel();
        var front = SpaceWeather.of(level.dimension().location().toString());
        if (front == null) { player.sendSystemMessage(text("none")); return 0; }
        var at = player.blockPosition();
        if (action != 0) {
            var drills = session(level.getServer()).drills;
            if (action > 0) drills.put(player.getUUID(),new Drill(front,level.getGameTime()/20));
            else drills.remove(player.getUUID());
            player.sendSystemMessage(text(action > 0 ? "preview" : "resume"));
        }
        var time = window(level,front,at);
        if (time == null) player.sendSystemMessage(text("quiet",text(front.id),text(front.id+".tip")));
        else if (!time.active()) player.sendSystemMessage(text("warning",text(front.id),-time.second(),text(front.id+".tip")));
        else {
            var exposure = sample(level,at,front,time,WeatherEffects.vent(level,at,front)!=null);
            player.sendSystemMessage(text("live",text(front.id),
                    sheltered(player) ? 0 : front.intensity(exposure), front.duration-time.second(),text(front.id+".tip")));
        }
        return 1;
    }
}
