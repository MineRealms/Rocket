package cn.minerealms.ImmersiveAstra.frontier.banking;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class Banking {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final TagKey<Structure> MARKETS = TagKey.create(Registries.STRUCTURE, id("interstellar_markets"));
    private static final Set<String> PLANETS = Set.of("mars", "venus", "mercury", "proxima_centauri_b");

    public static final RegistryObject<EntityType<InterstellarBanker>> BANKER = ENTITIES.register("interstellar_banker",
            () -> EntityType.Builder.of(InterstellarBanker::new, MobCategory.CREATURE).sized(.66f, 1.87f)
                    .fireImmune().clientTrackingRange(9).build(id("interstellar_banker").toString()));
    private static final RegistryObject<Item> EGG = ITEMS.register("interstellar_banker_spawn_egg",
            () -> new ForgeSpawnEggItem(BANKER, 0x323c55, 0xe3c379, new Item.Properties()));

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, name); }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(BANKER.get(), InterstellarBanker.attributes().build()));
    }

    public static void displayItems(CreativeModeTab.Output out) { out.accept(EGG.get()); }

    @SubscribeEvent public static void visit(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.isSpectator() || !player.isAlive() || (player.tickCount + player.getId()) % 40 != 0) return;
        var level = player.serverLevel();
        var dimension = level.dimension().location();
        if (!dimension.getNamespace().equals("gcyr") || !PLANETS.contains(dimension.getPath())) return;
        var pos = player.blockPosition();
        if (!level.hasChunkAt(pos)) return;
        var market = level.structureManager().getStructureWithPieceAt(pos, MARKETS);
        if (market.isValid()) openPost(level, player, market.getChunkPos().toLong(), market.getBoundingBox());
    }

    static boolean openPost(ServerLevel level, ServerPlayer visitor, long site, BoundingBox bounds) {
        var posts = Posts.get(level);
        if (posts.opened.contains(site)) return false;
        var banker = BANKER.get().create(level);
        if (banker == null) return false;
        for (var pos : BlockPos.withinManhattan(visitor.blockPosition(), 5, 2, 5)) {
            if (pos.distSqr(visitor.blockPosition()) < 4 || !bounds.isInside(pos) || !level.hasChunkAt(pos)
                    || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
            var point = Vec3.atBottomCenterOf(pos);
            banker.setPos(point);
            if (!level.noCollision(banker) || !level.isUnobstructed(banker)) continue;
            banker.restrictTo(pos.immutable(), 5);
            if (!level.addFreshEntity(banker)) return false;
            posts.opened.add(site);
            posts.setDirty();
            return true;
        }
        return false;
    }

    private static final class Posts extends SavedData {
        private final Set<Long> opened = new HashSet<>();

        static Posts get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(Posts::load, Posts::new, "immersiveastra_bank_posts");
        }

        static Posts load(CompoundTag data) {
            var result = new Posts();
            for (long site : data.getLongArray("Markets")) result.opened.add(site);
            return result;
        }

        @Override public CompoundTag save(CompoundTag data) {
            data.putLongArray("Markets", opened.stream().mapToLong(Long::longValue).toArray());
            return data;
        }
    }

    private Banking() {}
}
