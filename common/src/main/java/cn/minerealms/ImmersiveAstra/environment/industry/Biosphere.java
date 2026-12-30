package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatController.Kind;
import cn.minerealms.ImmersiveAstra.environment.HabitatExports;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.industry.BiosphereStore.Plot;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import cn.minerealms.ImmersiveAstra.frontier.agriculture.HydroponicCrops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static cn.minerealms.ImmersiveAstra.environment.industry.BiosphereStore.*;

/** Surface succession and the two-site atmospheric project. All changes run on the server thread. */
public final class Biosphere {
    private static final Set<String> NATIVE = Set.of("gcyr:luna", "gcyr:mercury", "gcyr:venus",
            "gcyr:proxima_centauri_b", "immersiveastra:ceres", "immersiveastra:io", "immersiveastra:europa",
            "immersiveastra:ganymede", "immersiveastra:enceladus", "immersiveastra:titan",
            "immersiveastra:pluto", "immersiveastra:barnarda_c");
    private static final int AIR = 1000, WATER = 1000, POWER = 64000;
    private static final int MAX_OBSERVATIONS = 16;

    private Biosphere() {}

    private static boolean mars(ServerLevel level) {
        return level.dimension().location().toString().equals("gcyr:mars") && Habitats.isMars(level);
    }

    private static boolean nativeWorld(ServerLevel level) {
        return NATIVE.contains(level.dimension().location().toString());
    }

    public static int baseline(ServerLevel level, BlockPos pos) {
        if (!mars(level)) return 0;
        var data = BiosphereData.of(level);
        var plot = data.at(pos);
        return plot != null && plot.protect ? 0 : data.baseline;
    }

    public static int stage(ServerLevel level, BlockPos pos) {
        if (!mars(level) && !nativeWorld(level)) return 0;
        var data = BiosphereData.of(level);
        var plot = data.at(pos);
        if (data.baseline == 100 && (plot == null || !plot.protect)) return 4;
        return plot == null ? 0 : plot.stage();
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && pos.getY() >= level.getHeight(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 1;
    }

    private static int burden(ServerLevel level, BlockPos pos, String channel) {
        return EcoGrid.surface(level, pos, channel);
    }

    private static boolean soil(ServerLevel level, BlockPos pos) {
        return burden(level, pos, "water") < 40 && burden(level, pos, "soil") < 40;
    }

    private static boolean clean(ServerLevel level, BlockPos pos) {
        return burden(level, pos, "dust") < 40 && burden(level, pos, "acid") < 30
                && burden(level, pos, "heat") < 50 && burden(level, pos, "stress") < 60 && soil(level, pos);
    }

    /** An orbital mirror heats the surface. Only a sufficiently vegetated area produces breathable air. */
    public static Habitats.Snapshot climate(ServerLevel level, BlockPos pos) {
        if (!mars(level)) return null;
        var data = BiosphereData.of(level);
        var plot = data.at(pos);
        int progress = plot != null && plot.protect ? 0 : data.baseline;
        if (plot != null && plot.orbit > 0) progress = Math.max(progress, 70);
        if (plot != null && plot.certified) progress = 100;
        if (progress == 0 || !open(level, pos)) return null;
        int pressure = 1 + progress;
        int temperature = Math.min(20, -60 + progress);
        boolean oxygen = progress == 100 || plot != null && plot.cover >= 30 && plot.seeds > 0;
        boolean safe = pressure >= 65 && oxygen && burden(level, pos, "dust") < 40 && burden(level, pos, "acid") < 30;
        if (burden(level, pos, "heat") >= 50) temperature += 35;
        boolean fertile = progress == 100 || plot != null && plot.fertility >= 30;
        return new Habitats.Snapshot(null, safe, temperature, fertile && soil(level, pos), pressure, false);
    }

    public static boolean liquid(ServerLevel level, BlockPos pos) {
        var outside = climate(level, pos);
        return outside != null && outside.temperate() && outside.pressure() >= 30;
    }

    public static int shield(ServerLevel level, BlockPos pos) {
        if (!mars(level)) return 0;
        var plot = BiosphereData.of(level).at(pos);
        return plot != null && plot.orbit > 0 && open(level, pos) ? 2 : 0;
    }

    private static boolean farm(ServerLevel level, BlockPos pos) {
        var outside = climate(level, pos);
        return outside != null && outside.humid();
    }

    public static void describe(ServerPlayer player, CompoundTag out) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        boolean nativeWorld = nativeWorld(level);
        out.putBoolean("bioNative", nativeWorld);
        out.putInt("bioCycle", nativeWorld ? RESERVE : CYCLE);
        if (!mars(level) && !nativeWorld) return;
        var data = BiosphereData.of(level);
        var plot = data.at(pos);
        out.putBoolean("bioEnabled", data.enabled);
        out.putBoolean("bioPaused", data.paused);
        out.putInt("bioGlobal", data.baseline);
        out.putInt("bioStage", stage(level, pos));
        out.putInt("bioVotes", (int) data.plots.values().stream().filter(p -> p.vote).count());
        var outside = climate(level, pos);
        out.putBoolean("bioSafe", outside != null && outside.breathable() && outside.temperate());
        out.putBoolean("bioLiquid", liquid(level, pos));
        if (plot == null) return;
        out.putBoolean("bioProtected", plot.protect);
        out.putBoolean("bioMine", plot.owner.equals(player.getUUID()));
        out.putInt("bioSeeds", plot.seeds);
        out.putInt("bioCover", plot.cover);
        out.putInt("bioFertility", plot.fertility);
        out.putInt("bioSeconds", plot.seconds);
        out.putInt("bioReserve", plot.nativeReserve ? plot.seconds : 0);
        out.putInt("bioOrbit", plot.orbit);
        out.putInt("bioOxygen", plot.batches * AIR);
        out.putInt("bioWater", plot.batches * WATER);
        out.putInt("bioHeat", plot.batches * POWER);
        out.putBoolean("bioVote", plot.vote);
        out.putBoolean("bioStorm", plot.storm);
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("ia.biosphere." + key, args);
    }

    public static Component action(ServerPlayer player, String action) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        if (!player.isAlive() || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, pos)
                || !level.hasChunkAt(pos)) return message("denied");
        if (!mars(level) && !nativeWorld(level)) return message("world");
        var data = BiosphereData.of(level);
        var plot = data.at(pos);
        String result = switch (action) {
            case "bio_enable", "bio_pause", "bio_revert", "bio_protect" -> admin(player, data, plot, action);
            case "bio_reserve" -> reserve(player, data, plot);
            case "bio_seed" -> seed(player, data, plot);
            case "bio_orbit" -> orbit(player, plot);
            case "bio_vote" -> vote(player, data, plot);
            case "bio_supply" -> supply(player, data, plot);
            default -> "denied";
        };
        if (result.equals("ok")) {
            data.setDirty();
            return message("done", message("action." + action.substring(4)));
        }
        return message(result);
    }

    private static String admin(ServerPlayer player, BiosphereStore data, Plot plot, String action) {
        if (!player.hasPermissions(2)) return "denied";
        if (!mars(player.serverLevel())) return "world";
        if (action.equals("bio_protect")) {
            if (plot != null && plot.stage() > 0) return "occupied";
            if (plot == null) {
                if (data.plots.size() >= MAX_PLOTS) return "full";
                plot = new Plot(player.blockPosition(), player.getUUID(), false);
                data.plots.put(key(plot.site), plot);
            }
            plot.protect = !plot.protect;
            if (!plot.protect) data.plots.remove(key(plot.site));
            return "ok";
        }
        if (action.equals("bio_enable")) {
            data.enabled = !data.enabled;
            data.elapsed = 0;
            if (!data.enabled) data.plots.values().forEach(p -> p.vote = false);
        } else if (action.equals("bio_pause")) {
            data.paused = !data.paused;
        } else {
            if (!data.paused || data.baseline == 0) return "rollback";
            data.baseline -= 10;
            data.elapsed = 0;
        }
        return "ok";
    }

    private static String reserve(ServerPlayer player, BiosphereStore data, Plot plot) {
        if (!nativeWorld(player.serverLevel())) return "world";
        if (plot != null) return "occupied";
        if (data.plots.size() >= MAX_PLOTS) return "full";
        var pos = player.blockPosition();
        if (!open(player.serverLevel(), pos) || !clean(player.serverLevel(), pos)) return "clean";
        if (!take(player, "maintenance_kit", 1)) return "kit";
        data.plots.put(key(pos), new Plot(pos, player.getUUID(), true));
        return "ok";
    }

    private static boolean mature(ServerLevel level, BlockPos pos) {
        var crop = level.getBlockState(pos);
        return crop.is(BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:martian_lantern_crop")))
                && HydroponicCrops.mature(crop);
    }

    private static String seed(ServerPlayer player, BiosphereStore data, Plot plot) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        if (!mars(level)) return "world";
        if (plot != null && (plot.protect || !plot.owner.equals(player.getUUID()))) return "occupied";
        if (plot != null && plot.seeds >= 8) return "full";
        if (plot == null && data.plots.size() >= MAX_PLOTS) return "full";
        boolean source = false;
        for (var crop : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 1, 2))) {
            if (key(crop) == key(pos) && level.hasChunkAt(crop) && mature(level, crop)
                    && HabitatExports.supports(player, crop, Kind.GREENHOUSE)) {
                source = true;
                break;
            }
        }
        if (!source) return "greenhouse";
        if (!take(player, "martian_lantern_seeds", 8)) return "seeds";
        if (plot == null) {
            plot = new Plot(pos, player.getUUID(), false);
            data.plots.put(key(pos), plot);
        }
        plot.seeds = Math.min(8, plot.seeds + 4);
        plot.fertility = Math.max(30, plot.fertility);
        return "ok";
    }

    private static String orbit(ServerPlayer player, Plot plot) {
        var level = player.serverLevel();
        var pos = player.blockPosition();
        if (!mars(level)) return "world";
        if (plot == null || plot.seeds == 0 || !plot.owner.equals(player.getUUID())) return "owner";
        if (plot.orbit > CYCLE) return "full";
        if (!open(level, pos) || !clean(level, pos)) return "clean";
        if (!HabitatExports.supports(player, pos, Kind.OASIS)
                || !HabitatExports.supports(player, pos, Kind.DISTRICT)) return "field";
        var parts = List.of("magnetic_shield_pack", "krypton_cell", "maintenance_kit");
        if (parts.stream().anyMatch(name -> count(player, name) < 1)) return "parts";
        parts.forEach(name -> take(player, name, 1));
        if (!plot.certified && plot.seconds == 0) plot.site = pos.immutable();
        plot.orbit = ORBIT;
        return "ok";
    }

    private static String vote(ServerPlayer player, BiosphereStore data, Plot plot) {
        if (!data.enabled) return "disabled";
        if (!eligible(player, plot)) return "owner";
        plot.vote = !plot.vote;
        data.elapsed = 0;
        return "ok";
    }

    private static boolean eligible(ServerPlayer player, Plot plot) {
        return plot != null && plot.certified && !plot.nativeReserve && plot.owner.equals(player.getUUID());
    }

    private static String supply(ServerPlayer player, BiosphereStore data, Plot plot) {
        if (!data.enabled) return "disabled";
        if (!eligible(player, plot) || !plot.vote) return "owner";
        if (plot.batches >= MAX_BATCHES || data.baseline == 100) return "full";
        if (count(player, "heavy_elevator_rail_laminate") < 1) return "rail";
        if (!HabitatExports.supply(player, AIR, WATER, POWER)) return "supply";
        take(player, "heavy_elevator_rail_laminate", 1);
        plot.batches++;
        return "ok";
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse("immersiveastra:" + name));
    }

    private static int count(ServerPlayer player, String name) {
        Item target = item(name);
        if (target == net.minecraft.world.item.Items.AIR) return 0;
        int total = 0;
        for (var stack : player.getInventory().items) if (stack.is(target)) total += stack.getCount();
        return total;
    }

    private static boolean take(ServerPlayer player, String name, int quantity) {
        if (count(player, name) < quantity) return false;
        var target = item(name);
        for (var stack : player.getInventory().items) {
            if (!stack.is(target)) continue;
            int amount = Math.min(quantity, stack.getCount());
            stack.shrink(amount);
            quantity -= amount;
            if (quantity == 0) break;
        }
        player.getInventory().setChanged();
        return true;
    }

    public static void tick(ServerLevel level) {
        if (!mars(level) && !nativeWorld(level)) return;
        var data = BiosphereData.of(level);
        long second = level.getGameTime() / 20;
        if (data.lastTick == second || data.plots.isEmpty()) return;
        data.lastTick = second;
        var sites = new ArrayList<>(data.plots.values());
        int work = Math.min(MAX_OBSERVATIONS, sites.size());
        for (int i = 0; i < work; i++) {
            data.cursor %= sites.size();
            var plot = sites.get(data.cursor++);
            if (plot.protect || !level.hasChunkAt(plot.site)) {
                plot.lastObserved = Long.MIN_VALUE;
                continue;
            }
            int dt = plot.lastObserved == Long.MIN_VALUE ? 1 : (int) Math.min((sites.size() + work - 1) / work, second - plot.lastObserved);
            plot.lastObserved = second;
            if (dt > 0) observe(level, plot, dt, !plot.nativeReserve && PlanetWeather.inMarsStorm(level.getSeed(), second));
            if (plot.certified && !plot.nativeReserve && second >= plot.nextVisit) {
                plot.nextVisit = second + 120;
                migrate(level, plot);
            }
        }
        if (data.enabled && !data.paused && data.baseline < 100) {
            if (++data.elapsed >= 60) {
                data.elapsed = 0;
                settle(level, data);
            }
        }
        data.setDirty();
    }

    /** An unpowered field, liquid water and an exposed living crop are required for the whole trial. */
    private static boolean garden(ServerLevel level, BlockPos site) {
        if (!open(level, site)) return false;
        boolean crop = false;
        boolean water = false;
        for (var pos : BlockPos.betweenClosed(site.offset(-2, -1, -2), site.offset(2, 0, 2))) {
            if (!level.hasChunkAt(pos)) return false;
            var state = level.getBlockState(pos);
            if (!water && state.is(Blocks.WATER) && state.getFluidState().isSource() && liquid(level, pos)) water = true;
            if (!crop && HydroponicCrops.supports(state) && level.getBlockState(pos.below()).is(Blocks.FARMLAND)
                    && open(level, pos) && farm(level, pos)) crop = true;
            if (water && crop) return true;
        }
        return false;
    }

    private static boolean unassisted(ServerLevel level, BlockPos pos) {
        var local = Habitats.local(level, pos);
        return local == null || !local.active() && local.regionId() != null
                && cn.minerealms.ImmersiveAstra.environment.HabitatRooms.local(level, pos) == null;
    }

    static void observe(ServerLevel level, Plot plot, int dt, boolean storm) {
        var pos = plot.site;
        if (plot.nativeReserve) {
            if (open(level, pos) && clean(level, pos)) {
                plot.seconds = Math.min(RESERVE, plot.seconds + dt);
                plot.certified = plot.seconds == RESERVE;
            } else {
                plot.seconds = 0;
                plot.certified = false;
            }
            return;
        }
        if (plot.orbit == 0 && !plot.certified) return;
        boolean viable = clean(level, pos) && garden(level, pos);
        if (plot.orbit > 0) plot.orbit = Math.max(0, plot.orbit - dt);
        if (viable && plot.seeds > 0) {
            plot.cover = Math.min(100, plot.cover + dt * plot.seeds / 4);
            plot.fertility = Math.min(100, plot.fertility + dt);
        } else {
            plot.cover = Math.max(0, plot.cover - dt);
            plot.fertility = Math.max(0, plot.fertility - dt);
        }
        if (plot.certified) {
            if (plot.cover == 0) {
                plot.certified = false;
                plot.vote = false;
                plot.seconds = 0;
            }
            return;
        }
        var outdoor = climate(level, pos);
        if (!viable || outdoor == null || !outdoor.growing() || !unassisted(level, pos)) {
            plot.seconds = 0;
            plot.storm = false;
            return;
        }
        plot.storm |= storm;
        plot.seconds = Math.min(CYCLE, plot.seconds + dt);
        plot.certified = plot.seconds == CYCLE && plot.storm;
    }

    private static boolean ready(ServerLevel level, Plot plot) {
        return plot.vote && plot.certified && plot.batches > 0 && level.hasChunkAt(plot.site)
                && clean(level, plot.site) && garden(level, plot.site);
    }

    static boolean settle(ServerLevel level, BiosphereStore data) {
        if (!data.enabled || data.paused || data.baseline >= 100) return false;
        var suppliers = data.plots.values().stream().filter(p -> ready(level, p)).toList();
        for (var first : suppliers) {
            for (var second : suppliers) {
                if (first == second || first.owner.equals(second.owner) && level.getServer().isDedicatedServer()) continue;
                long x = (long) first.site.getX() - second.site.getX();
                long z = (long) first.site.getZ() - second.site.getZ();
                if (x * x + z * z < 64 * 64) continue;
                first.batches--;
                second.batches--;
                data.baseline += 10;
                return true;
            }
        }
        return false;
    }

    /** Leave managed animals alone. Only sample a surface column near an active observer. */
    private static void migrate(ServerLevel level, Plot plot) {
        if (!level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING)
                || !wildlife(level, plot.site) || !garden(level, plot.site)) return;
        var site = plot.site;
        var player = level.getNearestPlayer(site.getX(), site.getY(), site.getZ(), 48, true);
        if (player == null || player.isCreative()) return;
        var column = site.offset(level.random.nextInt(31) - 15, 0, level.random.nextInt(31) - 15);
        if (key(site) != key(column) || !level.hasChunkAt(column)) return;
        var pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        if (!wildlife(level, pos) || level.getNearestPlayer(pos.getX(), pos.getY(), pos.getZ(), 24, false) != null
                || !level.getWorldBorder().isWithinBounds(pos) || !level.getBlockState(pos).isAir()
                || !level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK)) return;
        var bounds = new AABB(pos).inflate(32);
        if (level.getEntitiesOfClass(Animal.class, bounds).size() >= 2) return;
        if (SpawnPlacements.checkSpawnRules(EntityType.RABBIT, level, MobSpawnType.NATURAL, pos, level.random)
                && level.noCollision(new AABB(pos)))
            EntityType.RABBIT.spawn(level, pos, MobSpawnType.NATURAL);
    }

    /** A local food web requires exposed, unpolluted forage and water. Native reserves retain their climate. */
    public static boolean wildlife(ServerLevel level, BlockPos pos) {
        if (!mars(level) && !nativeWorld(level)) return false;
        var plot = BiosphereData.of(level).at(pos);
        if (plot == null || !plot.certified || !clean(level, pos)) return false;
        if (plot.nativeReserve) return true;
        var outside = climate(level, pos);
        return outside != null && outside.growing() && plot.cover >= 60 && plot.seeds > 0;
    }
}
