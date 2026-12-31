package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class Banking {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, Astra.MOD_ID);
    private static final TagKey<Structure> MARKETS = TagKey.create(Registries.STRUCTURE, id("interstellar_markets"));
    private static final int VISIT_INTERVAL = 100;
    private static final long HOME_VISIT_COOLDOWN = 5 * 60 * 20L;
    private static final int HOME_VISIT_CHANCE = 4;
    private static final int HOME_RANGE = 24;

    public static final DeferredHolder<EntityType<?>, EntityType<InterstellarBanker>> BANKER = ENTITIES.register("interstellar_banker",
            () -> EntityType.Builder.of(InterstellarBanker::new, MobCategory.CREATURE).sized(.66f, 1.87f)
                    .fireImmune().clientTrackingRange(9).build(id("interstellar_banker").toString()));
    private static final DeferredHolder<Item, Item> EGG = ITEMS.register("interstellar_banker_spawn_egg",
            () -> new DeferredSpawnEggItem(BANKER, 0x323c55, 0xe3c379, new Item.Properties()));

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, name); }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(BANKER.get(), InterstellarBanker.attributes().build()));
    }

    @SubscribeEvent public static void visit(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.isAlive()
                || (player.tickCount + player.getId()) % VISIT_INTERVAL != 0) return;
        var level = player.serverLevel();
        var pos = player.blockPosition();
        if (!level.hasChunkAt(pos)) return;
        var market = level.structureManager().getStructureWithPieceAt(pos, MARKETS);
        if (market.isValid()) openPost(level, player, market.getChunkPos().toLong(), market.getBoundingBox());
        else visitHome(level, player);
    }

    private static void visitHome(ServerLevel level, ServerPlayer player) {
        var home = player.getRespawnPosition();
        if (home == null || !level.dimension().equals(player.getRespawnDimension())
                || !home.closerThan(player.blockPosition(), HOME_RANGE) || !level.hasChunkAt(home)) return;
        var bed = level.getBlockState(home);
        if (!bed.is(BlockTags.BEDS) && !bed.is(Blocks.RESPAWN_ANCHOR)) return;
        var posts = Posts.get(level);
        if (!posts.beginHomeVisit(home, level.getGameTime())) return;
        if (level.getRandom().nextInt(HOME_VISIT_CHANCE) == 0) openHomePost(level, home);
    }

    static boolean openHomePost(ServerLevel level, BlockPos home) {
        var nearby = new AABB(home).inflate(HOME_RANGE, 8, HOME_RANGE);
        if (!level.getEntities(BANKER.get(), nearby, InterstellarBanker::isAlive).isEmpty()) return false;
        var banker = BANKER.get().create(level);
        if (banker == null) return false;
        return placePost(level, banker, home, Vec3.atBottomCenterOf(home).add(0, 1.6, 0), 10, 25, pos -> true, false);
    }

    static boolean openPost(ServerLevel level, ServerPlayer visitor, long site, BoundingBox bounds) {
        var posts = Posts.get(level);
        if (posts.opened.contains(site)) return false;
        var banker = BANKER.get().create(level);
        if (banker == null) return false;
        if (!placePost(level, banker, visitor.blockPosition(), visitor.getEyePosition(), 7, 4, bounds::isInside, true)) return false;
        posts.opened.add(site);
        posts.setDirty();
        return true;
    }

    private record PostSpot(BlockPos pos, double score) {}

    private static boolean placePost(ServerLevel level, InterstellarBanker banker, BlockPos anchor, Vec3 eyes,
                                     int range, int minDistance, Predicate<BlockPos> allowed, boolean market) {
        var spots = new ArrayList<PostSpot>();
        for (var pos : BlockPos.withinManhattan(anchor, range, market ? 1 : 2, range)) {
            double distance = pos.distSqr(anchor);
            if (distance < minDistance || distance > range * range || !allowed.test(pos) || !clearFloor(level, pos)) continue;
            int walkways = 0;
            for (var side : Direction.Plane.HORIZONTAL) {
                var neighbor = pos.relative(side);
                if (clearFloor(level, neighbor) && clearFloor(level, neighbor.relative(side))) walkways++;
            }
            if (walkways < 2) continue;
            var sight = level.clip(new ClipContext(eyes, Vec3.atBottomCenterOf(pos).add(0, 1.4, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, banker));
            boolean visible = sight.getType() == HitResult.Type.MISS;
            if (market && !visible) continue;
            double openAir = !market && level.canSeeSky(pos) ? 15 : 0;
            spots.add(new PostSpot(pos.immutable(), walkways * 16 + openAir + (visible ? 12 : 0)
                    - distance * .3 - Math.abs(pos.getY() - anchor.getY()) * 8));
        }
        spots.sort(Comparator.comparingDouble(PostSpot::score).reversed());
        var arrivals = new HashSet<BlockPos>();
        if (clearFloor(level, anchor)) arrivals.add(anchor);
        for (var side : Direction.Plane.HORIZONTAL) {
            var threshold = anchor.relative(side);
            if (clearFloor(level, threshold)) arrivals.add(threshold);
        }
        if (arrivals.isEmpty()) return false;
        for (var spot : spots.stream().limit(12).toList()) {
            var pos = spot.pos();
            banker.setPos(Vec3.atBottomCenterOf(pos));
            banker.setOnGround(true);
            if (!level.noCollision(banker) || !level.isUnobstructed(banker)) continue;
            var path = banker.getNavigation().createPath(arrivals, 0);
            if (path == null || !path.canReach()) continue;
            banker.restrictTo(pos, 5);
            return level.addFreshEntity(banker);
        }
        return false;
    }

    private static boolean clearFloor(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    private static final class Posts extends SavedData {
        private final Set<Long> opened = new HashSet<>();
        private final Map<Long, Long> homeVisits = new HashMap<>();

        boolean beginHomeVisit(BlockPos home, long time) {
            long key = home.asLong();
            if (homeVisits.getOrDefault(key, 0L) > time) return false;
            homeVisits.put(key, time + HOME_VISIT_COOLDOWN);
            setDirty();
            return true;
        }

        static Posts get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Posts::new, Posts::load), "immersiveastra_bank_posts");
        }

        static Posts load(CompoundTag data, net.minecraft.core.HolderLookup.Provider registry) {
            var result = new Posts();
            for (long site : data.getLongArray("Markets")) result.opened.add(site);
            var homes = data.getLongArray("HomeVisits");
            for (int i = 0; i + 1 < homes.length; i += 2) result.homeVisits.put(homes[i], homes[i + 1]);
            return result;
        }

        @Override public CompoundTag save(CompoundTag data, net.minecraft.core.HolderLookup.Provider registry) {
            data.putLongArray("Markets", opened.stream().mapToLong(Long::longValue).toArray());
            var homes = new long[homeVisits.size() * 2];
            int index = 0;
            for (var entry : homeVisits.entrySet()) {
                homes[index++] = entry.getKey();
                homes[index++] = entry.getValue();
            }
            data.putLongArray("HomeVisits", homes);
            return data;
        }
    }

    private Banking() {}
}
