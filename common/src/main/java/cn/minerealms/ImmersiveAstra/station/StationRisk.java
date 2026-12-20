package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.shipyard.DriveBayMachine;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.Set;

/** The station owns the incident, its dedicated maintenance inventory and its occupied-time clocks. */
public final class StationRisk {
    static final int CHECK_INTERVAL = 1_200, FIRST_CHECK = 24_000, REPAIR_COOLDOWN = 36_000;
    static final int IMPACT_WARNING = 200, PARTICLE_WARNING = 900, PARTICLE_DURATION = 1_800;
    static final int MANUAL_TICKS = 200, DRONE_TICKS = 800, DRONE_EUT = 128;
    static final int ENERGY_RESERVE = 128_000;
    private static final String PREFIX = "immersiveastra.station.risk.";
    private static final String DIAGNOSTIC = "station_diagnostic";
    private static final String DRONE = "repair_drone";
    private static final Map<MinecraftServer, Set<State>> OCCUPIED = new WeakHashMap<>();

    enum Material {
        HULL("hull_patch", "hull"),
        ARRAY("hv_pv_string", "array");

        final String item;
        final String name;
        Material(String item, String name) { this.item = item; this.name = name; }
    }

    record Part(BlockPos local, String block, Direction face, Material material) {
        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("Local", local.asLong());
            tag.putString("Block", block);
            tag.putString("Face", face.getName());
            tag.putString("Material", material.name());
            return tag;
        }

        static Part load(CompoundTag tag) {
            Direction face = Direction.byName(tag.getString("Face"));
            if (face == null || ResourceLocation.tryParse(tag.getString("Block")) == null) return null;
            for (Material material : Material.values()) if (material.name().equals(tag.getString("Material")))
                return new Part(BlockPos.of(tag.getLong("Local")), tag.getString("Block"), face, material);
            return null;
        }
    }

    record Surface(BlockPos local, Material material) {}

    static final class State {
        int untilCheck = FIRST_CHECK;
        long occupiedTicks, sequence, order, lastRepair;
        int warning, weather, cooldown, drift, droneTicks, pulseDelay;
        boolean pendingImpact, drone, auto;
        UUID droneOwner;
        final int[] parts = new int[Material.values().length];
        Part part;

        // A player's local input lease expires on disconnect/reload. The work order and drone progress survive.
        ServerPlayer manualActor, correctionActor;
        int manualTicks;


        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Check", untilCheck);
            tag.putLong("Occupied", occupiedTicks);
            tag.putLong("Sequence", sequence);
            tag.putLong("Order", order);
            tag.putLong("LastRepair", lastRepair);
            tag.putInt("Warning", warning);
            tag.putInt("Weather", weather);
            tag.putInt("Cooldown", cooldown);
            tag.putInt("Drift", drift);
            tag.putInt("DroneTicks", droneTicks);
            tag.putInt("PulseDelay", pulseDelay);
            tag.putBoolean("PendingImpact", pendingImpact);
            tag.putBoolean("Drone", drone);
            tag.putBoolean("Auto", auto);
            if (droneOwner != null) tag.putUUID("DroneOwner", droneOwner);
            tag.putIntArray("Spares", parts);
            if (part != null) tag.put("Part", part.save());
            return tag;
        }

        void load(CompoundTag tag) {
            untilCheck = tag.contains("Check") ? bounded(tag.getInt("Check"), FIRST_CHECK) : FIRST_CHECK;
            occupiedTicks = Math.max(0, tag.getLong("Occupied"));
            sequence = Math.max(0, tag.getLong("Sequence"));
            order = Math.max(0, tag.getLong("Order"));
            lastRepair = Math.max(0, tag.getLong("LastRepair"));
            warning = bounded(tag.getInt("Warning"), PARTICLE_WARNING);
            weather = bounded(tag.getInt("Weather"), PARTICLE_DURATION);
            cooldown = bounded(tag.getInt("Cooldown"), REPAIR_COOLDOWN);
            drift = bounded(tag.getInt("Drift"), 800);
            pulseDelay = bounded(tag.getInt("PulseDelay"), 80);
            drone = tag.getBoolean("Drone");
            auto = tag.getBoolean("Auto");
            droneOwner = tag.hasUUID("DroneOwner") ? tag.getUUID("DroneOwner") : null;
            pendingImpact = tag.getBoolean("PendingImpact");
            int[] stored = tag.getIntArray("Spares");
            for (Material material : Material.values()) {
                int i = material.ordinal();
                parts[i] = i < stored.length ? bounded(stored[i], 64) : 0;
            }
            part = tag.contains("Part") ? Part.load(tag.getCompound("Part")) : null;
            droneTicks = part == null || pendingImpact ? 0 : bounded(tag.getInt("DroneTicks"), DRONE_TICKS - 1);
            if (part == null) pendingImpact = false;
        }

        boolean tickClock(boolean occupied) {
            if (!occupied) return false;
            occupiedTicks++;
            if (cooldown > 0) cooldown--;
            if (untilCheck > 0) untilCheck--;
            if (untilCheck > 0) return false;
            untilCheck = CHECK_INTERVAL;
            sequence++;
            return true;
        }

        private static int bounded(int value, int max) { return Math.min(max, Math.max(0, value)); }

        boolean hasFault() { return part != null && !pendingImpact; }

        boolean hasMaintenance() {
            return part != null || drone || parts[Material.HULL.ordinal()] > 0 || parts[Material.ARRAY.ordinal()] > 0;
        }

        void finish() {
            lastRepair = order;
            part = null;
            cooldown = REPAIR_COOLDOWN;
            droneTicks = 0;
            manualActor = null;
            manualTicks = 0;
        }
    }

    private StationRisk() {}

    /** Stable posture is required by operations that undertake a new alignment-sensitive action. */
    public static boolean aligned(ServerLevel level, UUID station) {
        StationRiskHooks.Site site = StationRiskHooks.byId(level, station);
        return site == null || site.state().drift == 0;
    }

    static boolean precisionReady(State state) { return state.drift == 0 && state.weather == 0; }

    /** Production already counts this cell as exposed. Ignore the saved overlay until the part is loaded and matches. */
    static boolean arrayFault(ServerLevel level, State state, BlockPos anchor, BlockPos pos) {
        return state.hasFault() && state.part.material == Material.ARRAY && pos.equals(anchor.offset(state.part.local))
                && matching(level, pos, state.part);
    }

    static boolean workArea(Vec3 point, BlockPos center, double x, double y, double z) {
        return new AABB(center).inflate(x, y, z).contains(point);
    }

    static String blockId(ServerLevel level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("immersiveastra:" + path)).orElse(Items.AIR);
    }

    private static boolean real(ServerPlayer player) {
        return StationRiskHooks.real(player) && player.isAlive() && !player.isSpectator() && !player.isPassenger()
                && player.connection != null && player.connection.isAcceptingMessages()
                && player.serverLevel().getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static StationRiskHooks.Site current(ServerPlayer player) {
        if (!real(player)) return null;
        var site = StationRiskHooks.current(player);
        return site != null && site.visit(player.getUUID()) && site.near(player.position()) ? site : null;
    }

    static void tick(MinecraftServer server) {
        Map<State, Presence> nearby = new IdentityHashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            var site = current(player);
            if (site != null) nearby.computeIfAbsent(site.state(), state -> new Presence(site, new ArrayList<>())).players.add(player);
        }

        // A lease belongs to one connected player. Clear it even when the station's clocks are frozen.
        Set<State> previous = OCCUPIED.put(server, Set.copyOf(nearby.keySet()));
        if (previous != null) for (State state : previous) if (!nearby.containsKey(state)) {
            state.manualActor = null;
            state.correctionActor = null;
        }
        for (Presence presence : nearby.values()) {
            if (presence.site.operating()) advance(presence);
            else {
                presence.site.state().manualActor = null;
                presence.site.state().correctionActor = null;
            }
        }
    }

    static void stop(MinecraftServer server) {
        Set<State> previous = OCCUPIED.remove(server);
        if (previous != null) for (State state : previous) {
            state.manualActor = null;
            state.correctionActor = null;
        }
    }

    private record Presence(StationRiskHooks.Site site, List<ServerPlayer> players) {
        ServerPlayer player(ServerPlayer actor) {
            return actor != null && players.contains(actor) ? actor : null;
        }

        void announce(String key, Object... args) {
            Component message = text(key, args);
            for (ServerPlayer player : players) {
                player.displayClientMessage(message, false);
                player.playNotifySound(SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, .45f, .8f);
            }
        }
    }

    private static void advance(Presence present) {
        var site = present.site;
        State state = site.state();
        boolean check = state.tickClock(true);
        site.dirty();
        if (state.weather > 0 && --state.weather == 0) present.announce("weather_clear");
        if (state.warning > 0 && --state.warning == 0) resolveWarning(present);
        if (check && state.warning == 0 && state.weather == 0 && site.incidentsReady()) roll(present);
        aim(present);
        if (state.hasFault()) {
            if (state.occupiedTicks % 20 == 0 && targetAvailable(site, state.part)) {
                Vec3 mark = outside(site.anchor().offset(state.part.local), state.part.face, .65);
                site.level().sendParticles(ParticleTypes.ELECTRIC_SPARK, mark.x, mark.y, mark.z, 3, .10, .10, .10, .01);
            }
            repair(present);
        }
    }

    private static void roll(Presence present) {
        var site = present.site;
        var state = site.state();
        UUID id = site.id();
        Random sequence = new Random(site.level().getSeed() ^ id.getMostSignificantBits()
                ^ Long.rotateLeft(id.getLeastSignificantBits(), 23) ^ Long.rotateLeft(state.sequence * 0x9e3779b97f4a7c15L, 17));
        int result = sequence.nextInt(10_000);
        // Logical parent, never the Earth host dimension. Keep occupied-time gates and repair cooldown.
        int particles = switch (site.body()) {
            case "jupiter", "jupiter_orbit", "io", "europa", "proxima_centauri_b" -> 300;
            case "mercury", "ganymede" -> 225;
            default -> 150;
        };
        int debris = switch (site.body()) {
            case "saturn", "saturn_rings", "asteroid_belt" -> 150;
            case "luna", "moon", "enceladus" -> 100;
            default -> 75;
        };
        if (result < particles) {
            state.warning = PARTICLE_WARNING;
            present.announce("weather_warning", PARTICLE_WARNING / 20);
            return;
        }
        if (result >= particles + debris || state.part != null || state.cooldown > 0 || !canOpenOrder(present)) return;
        List<Surface> surfaces = new ArrayList<>(site.surfaces());
        Collections.shuffle(surfaces, sequence);
        if (sequence.nextInt(3) == 0)
            surfaces.sort(java.util.Comparator.comparing(surface -> surface.material != Material.ARRAY));
        for (Surface surface : surfaces) {
            Part target = inspect(site, surface, sequence);
            if (target == null) continue;
            state.part = target;
            state.order = state.sequence;
            state.pendingImpact = true;
            state.warning = IMPACT_WARNING;
            present.announce("impact_warning", IMPACT_WARNING / 20);
            return;
        }
    }

    private static boolean canOpenOrder(Presence present) {
        return present.players.stream().anyMatch(p -> present.site.build(p.getUUID())) || robotEnabled(present.site);
    }

    private static Part inspect(StationRiskHooks.Site site, Surface surface, Random sequence) {
        var level = site.level();
        var pos = site.anchor().offset(surface.local);
        if (!level.hasChunkAt(pos) || item(surface.material.item) == Items.AIR) return null;
        String block = blockId(level, pos);
        if (surface.material == Material.ARRAY && !block.equals("immersiveastra:hv_photovoltaic_panel")) return null;
        if (surface.material == Material.HULL && !StationRiskHooks.hull(block)) return null;
        int offset = sequence.nextInt(Direction.values().length);
        for (int i = 0; i < Direction.values().length; i++) {
            Direction face = Direction.values()[(i + offset) % Direction.values().length];
            if (surface.material == Material.ARRAY && face != Direction.UP) continue;
            if (site.interior(pos.relative(face))) continue;
            if (exposed(level, pos, face)) return new Part(surface.local, block, face, surface.material);
        }
        return null;
    }

    // A clear loaded outward corridor rules out sealed inner surfaces and obstructed approaches.
    private static boolean exposed(ServerLevel level, BlockPos pos, Direction face) {
        for (int n = 1; n <= 8; n++) {
            BlockPos check = pos.relative(face, n);
            if (level.isOutsideBuildHeight(check) || !level.hasChunkAt(check) || !level.isEmptyBlock(check)) return false;
        }
        return true;
    }

    private static Vec3 outside(BlockPos pos, Direction face, double distance) {
        return Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(distance));
    }

    private static boolean matching(ServerLevel level, BlockPos pos, Part part) {
        return !level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos) && blockId(level, pos).equals(part.block);
    }

    private static boolean targetAvailable(StationRiskHooks.Site site, Part part) {
        BlockPos pos = site.anchor().offset(part.local);
        return matching(site.level(), pos, part) && exposed(site.level(), pos, part.face)
                && !site.interior(pos.relative(part.face));
    }

    private static void resolveWarning(Presence present) {
        State state = present.site.state();
        if (!state.pendingImpact) {
            state.weather = PARTICLE_DURATION;
            present.announce("weather_active", PARTICLE_DURATION / 20);
            return;
        }
        state.pendingImpact = false;
        if (state.part == null || !canOpenOrder(present) || !targetAvailable(present.site, state.part)) {
            state.part = null;
            present.announce("impact_clear");
            return;
        }
        state.drift = 800;
        var part = state.part;
        BlockPos pos = present.site.anchor().offset(part.local);
        present.announce("impact", state.order, pos.getX(), pos.getY(), pos.getZ(), direction(part.face),
                item(part.material.item).getDescription());
    }

    private static void aim(Presence present) {
        var site = present.site;
        State state = site.state();
        if (state.drift == 0) return;

        int recovery = 1; // Unassisted flywheels recover eight degrees in 40 occupied seconds.
        int rcs = DriveBayMachine.rcs(site.level(), site.id());
        ServerPlayer actor = present.player(state.correctionActor);
        boolean ordered = actor != null && site.owns(actor.getUUID());
        if (!ordered) state.correctionActor = null;
        if (state.pulseDelay > 0) state.pulseDelay--;
        if (state.pulseDelay == 0 && state.weather == 0 && state.manualActor == null && state.droneTicks == 0
                && (rcs == 3 || ordered && rcs > 0) && !site.busy()
                && present.players.stream().allMatch(p -> site.interior(p.blockPosition()))) {
            if (DriveBayMachine.useRcs(site.level(), site.id())) {
                state.pulseDelay = rcs == 2 ? 80 : 20;
                recovery += rcs == 3 ? 180 : 80;
            } else if (ordered) {
                tell(actor, "align_supply");
                state.correctionActor = null;
            }
        }
        state.drift = Math.max(0, state.drift - recovery);
        if (state.drift == 0) {
            state.correctionActor = null;
            state.pulseDelay = 0;
            present.announce("aligned");
        }
    }

    static boolean useDiagnostic(ServerPlayer player, BlockPos clicked, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).is(item(DIAGNOSTIC))) return false;
        var site = current(player);
        if (site == null) return false;
        State state = site.state();
        if (clicked.equals(site.console()) && !player.isShiftKeyDown()) {
            status(player, site);
            return true;
        }
        if (!state.hasFault() || !site.anchor().offset(state.part.local).equals(clicked)) return false;
        if (!site.operating() || !site.build(player.getUUID())) return tell(player, "permission");
        if (state.weather > 0) return tell(player, "repair_weather");
        if (!canReach(player, site, state.part)) return tell(player, "repair_face");
        if (state.manualActor != null) return tell(player, "repair_busy");
        if (state.droneTicks > 0 && !player.isShiftKeyDown()) return tell(player, "repair_takeover");
        if (!hasPart(player, state.part.material)) return tell(player, "repair_spare", item(state.part.material.item).getDescription());
        state.manualActor = player;
        state.manualTicks = 0;
        state.droneTicks = 0;
        site.dirty();
        return tell(player, "repair_begin", MANUAL_TICKS / 20);
    }

    private static boolean canReach(ServerPlayer player, StationRiskHooks.Site site, Part part) {
        if (!StationRiskHooks.eva(player) || !targetAvailable(site, part)
                || site.interior(BlockPos.containing(player.getEyePosition()))) return false;
        BlockPos pos = site.anchor().offset(part.local);
        Vec3 eye = player.getEyePosition();
        Vec3 normal = Vec3.atLowerCornerOf(part.face.getNormal());
        if (eye.subtract(Vec3.atCenterOf(pos)).dot(normal) <= .501 || eye.distanceToSqr(Vec3.atCenterOf(pos)) > 25)
            return false;
        Vec3 end = eye.add(player.getLookAngle().scale(4.5));
        var hit = site.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getBlockPos().equals(pos) && hit.getDirection() == part.face
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
    }

    private static void repair(Presence present) {
        var site = present.site;
        State state = site.state();
        Part part = state.part;
        if (state.manualActor != null) {
            ServerPlayer actor = present.player(state.manualActor);
            if (actor == null || !site.build(actor.getUUID()) || state.weather > 0
                    || !actor.getMainHandItem().is(item(DIAGNOSTIC)) || !canReach(actor, site, part)) {
                if (actor != null) tell(actor, "repair_interrupted");
                state.manualActor = null;
                state.manualTicks = 0;
                return;
            }
            state.manualTicks++;
            if (state.manualTicks % 20 == 0) actor.displayClientMessage(text("repair_progress", state.manualTicks * 100 / MANUAL_TICKS), true);
            if (state.manualTicks < MANUAL_TICKS) return;
            if (!consumePart(actor, part.material)) {
                tell(actor, "repair_spare", item(part.material.item).getDescription());
                state.manualActor = null;
                state.manualTicks = 0;
                return;
            }
            finish(present);
            return;
        }

        if (!robotEnabled(site) || state.weather > 0 || state.pulseDelay > 0 || site.busy()
                || state.parts[part.material.ordinal()] == 0 || !targetAvailable(site, part)
                || site.energy() < (long) ENERGY_RESERVE + DRONE_EUT * (DRONE_TICKS - state.droneTicks)) return;
        if (state.droneTicks == 0) present.announce("drone_begin", state.order);
        site.draw(DRONE_EUT);
        state.droneTicks++;
        if (state.droneTicks == DRONE_TICKS) {
            state.parts[part.material.ordinal()]--;
            finish(present);
        } else if (state.droneTicks % 10 == 0) {
            Vec3 target = outside(site.anchor().offset(part.local), part.face, 1.1);
            double travel = Math.min(1, Math.min(state.droneTicks, DRONE_TICKS - state.droneTicks) / 160d);
            Vec3 shown = target.add(Vec3.atLowerCornerOf(part.face.getNormal()).scale((1 - travel) * 6));
            site.level().sendParticles(ParticleTypes.END_ROD, shown.x, shown.y, shown.z, 2, .12, .12, .12, .01);
        }
    }

    private static boolean robotEnabled(StationRiskHooks.Site site) {
        State state = site.state();
        return state.drone && state.auto && state.droneOwner != null && site.owns(state.droneOwner) && site.iv();
    }

    private static void finish(Presence present) {
        State state = present.site.state();
        state.finish();
        present.announce("repair_done", state.lastRepair);
    }

    private static boolean hasPart(ServerPlayer player, Material material) {
        return player.isCreative() || findPart(player, material) >= 0;
    }

    private static boolean consumePart(ServerPlayer player, Material material) {
        if (player.isCreative()) return true;
        int slot = findPart(player, material);
        if (slot < 0) return false;
        player.getInventory().removeItem(slot, 1);
        return true;
    }

    private static int findPart(ServerPlayer player, Material material) {
        Item item = item(material.item);
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++)
            if (player.getInventory().getItem(slot).is(item)) return slot;
        return -1;
    }

    static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("risk").executes(ctx -> command(ctx.getSource().getPlayerOrException(), "status"));
        for (String action : List.of("status", "align", "install", "enable", "disable", "deposit", "withdraw", "uninstall")) {
            root.then(Commands.literal(action).executes(ctx -> command(ctx.getSource().getPlayerOrException(), action)));
        }
        IaCommands.mount(dispatcher, Commands.literal("station").then(root));
    }

    private static int command(ServerPlayer player, String action) {
        var site = current(player);
        if (site == null) return fail(player, "near_station");
        State state = site.state();
        if (action.equals("status")) {
            status(player, site);
            return 1;
        }
        if (!site.owns(player.getUUID())) return fail(player, "permission");
        if (!site.operating() || !site.level().hasChunkAt(site.console())
                || player.distanceToSqr(Vec3.atCenterOf(site.console())) > 36) return fail(player, "near_console");

        ItemStack held = player.getMainHandItem();
        switch (action) {
            case "align" -> {
                if (state.drift == 0) return fail(player, "aligned");
                int rcs = DriveBayMachine.rcs(site.level(), site.id());
                if (rcs == 0) return fail(player, "align_basic");
                if (state.weather > 0 || site.busy() || state.manualActor != null || state.droneTicks > 0
                        || !site.interior(player.blockPosition()))
                    return fail(player, "align_hold");
                if (state.correctionActor != null) return fail(player, "align_ordered");
                state.correctionActor = player;
                tell(player, "align_begin");
            }
            case "install" -> {
                if (state.drone || !site.iv() || !held.is(item(DRONE))) return fail(player, "drone_install_require");
                if (!player.isCreative()) held.shrink(1);
                state.droneOwner = player.getUUID();
                state.drone = true;
                state.auto = false;
                tell(player, "drone_installed");
            }
            case "enable", "disable" -> {
                if (!state.drone) return fail(player, "drone_install_require");
                state.droneOwner = player.getUUID();
                state.auto = action.equals("enable");
                tell(player, state.auto ? "drone_enabled" : "drone_disabled");
            }
            case "deposit" -> {
                if (!state.drone) return fail(player, "drone_install_require");
                for (Material material : Material.values()) {
                    if (!held.is(item(material.item))) continue;
                    int i = material.ordinal();
                    int count = Math.min(64 - state.parts[i], held.getCount());
                    if (count == 0) return fail(player, "drone_store_full");
                    held.shrink(count);
                    state.parts[i] += count;
                    site.dirty();
                    tell(player, "drone_store", count, item(material.item).getDescription());
                    return 1;
                }
                return fail(player, "drone_store_spare");
            }
            case "withdraw", "uninstall" -> {
                for (Material material : Material.values()) {
                    int i = material.ordinal();
                    if (state.parts[i] > 0) give(player, new ItemStack(item(material.item), state.parts[i]));
                    state.parts[i] = 0;
                }
                if (state.drone && action.equals("uninstall")) {
                    state.drone = false;
                    state.auto = false;
                    state.droneOwner = null;
                    state.droneTicks = 0;
                    give(player, new ItemStack(item(DRONE)));
                }
                tell(player, "drone_withdrawn");
            }
        }
        site.dirty();
        return 1;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false);
    }

    private static void status(ServerPlayer player, StationRiskHooks.Site site) {
        State state = site.state();
        tell(player, "status", String.format(java.util.Locale.ROOT, "%.2f", state.drift / 100d),
                text("rcs." + DriveBayMachine.rcs(site.level(), site.id())));
        if (state.warning > 0) tell(player, state.pendingImpact ? "impact_warning" : "weather_warning", (state.warning + 19) / 20);
        if (state.weather > 0) tell(player, "weather_active", (state.weather + 19) / 20);
        if (state.hasFault()) {
            Part part = state.part;
            BlockPos pos = site.anchor().offset(part.local);
            tell(player, "work", state.order, text(part.material.name), pos.getX(), pos.getY(), pos.getZ(),
                    direction(part.face), Math.round(player.position().distanceTo(Vec3.atCenterOf(pos))),
                    item(part.material.item).getDescription());
            if (!targetAvailable(site, part)) tell(player, "work_target_unavailable");
        }
        if (state.drone && site.owns(player.getUUID())) tell(player, "drone_report",
                text(robotEnabled(site) ? "drone_on" : "drone_off"),
                state.parts[Material.HULL.ordinal()], state.parts[Material.ARRAY.ordinal()], state.droneTicks * 100 / DRONE_TICKS);
    }

    private static Component direction(Direction face) { return text("direction." + face.getName()); }
    private static Component text(String key, Object... args) { return Component.translatable(PREFIX + key, args); }
    private static boolean tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(text(key, args), false);
        return true;
    }
    private static int fail(ServerPlayer player, String key) { tell(player, key); return 0; }
}
