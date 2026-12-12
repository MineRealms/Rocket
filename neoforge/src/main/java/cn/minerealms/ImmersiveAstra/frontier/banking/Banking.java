package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class Banking {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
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

    public static void displayItems(CreativeModeTab.Output out) { out.accept(EGG.get()); }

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
        for (var pos : BlockPos.withinManhattan(home, 10, 3, 10)) {
            double distance = pos.distSqr(home);
            if (distance >= 25 && distance <= 100 && place(level, banker, pos)) return true;
        }
        return false;
    }

    static boolean openPost(ServerLevel level, ServerPlayer visitor, long site, BoundingBox bounds) {
        var posts = Posts.get(level);
        if (posts.opened.contains(site)) return false;
        var banker = BANKER.get().create(level);
        if (banker == null) return false;
        for (var pos : BlockPos.withinManhattan(visitor.blockPosition(), 5, 2, 5)) {
            if (pos.distSqr(visitor.blockPosition()) < 4 || !bounds.isInside(pos) || !place(level, banker, pos)) continue;
            posts.opened.add(site);
            posts.setDirty();
            return true;
        }
        return false;
    }

    private static boolean place(ServerLevel level, InterstellarBanker banker, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        banker.setPos(Vec3.atBottomCenterOf(pos));
        if (!level.noCollision(banker) || !level.isUnobstructed(banker)) return false;
        banker.restrictTo(pos.immutable(), 5);
        return level.addFreshEntity(banker);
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
            return level.getDataStorage().computeIfAbsent(new Factory<>(Posts::new, Posts::load), "immersiveastra_bank_posts");
        }

        static Posts load(CompoundTag data, HolderLookup.Provider registry) {
            var result = new Posts();
            for (long site : data.getLongArray("Markets")) result.opened.add(site);
            var homes = data.getLongArray("HomeVisits");
            for (int i = 0; i + 1 < homes.length; i += 2) result.homeVisits.put(homes[i], homes[i + 1]);
            return result;
        }

        @Override public CompoundTag save(CompoundTag data, HolderLookup.Provider registry) {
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
