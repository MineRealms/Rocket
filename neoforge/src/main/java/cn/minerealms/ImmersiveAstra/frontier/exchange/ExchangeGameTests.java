package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.planet.PlanetTestPlayer;
import cn.minerealms.ImmersiveAstra.frontier.banking.Banking;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExchangeGameTests {
    // Neo's fake player rejects menus; preserve real providers and server inventories in QA.
    private static class MenuPlayer extends PlanetTestPlayer {
        private int nextMenu;

        MenuPlayer(ServerLevel level, GameProfile profile) { super(level, profile); }

        @Override public java.util.OptionalInt openMenu(net.minecraft.world.MenuProvider provider,
                java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extraDataWriter) {
            if (provider == null) return java.util.OptionalInt.empty();
            closeContainer();
            int id = nextMenu = nextMenu % 100 + 1;
            var menu = provider.createMenu(id, getInventory(), this);
            if (menu == null) return java.util.OptionalInt.empty();
            containerMenu = menu;
            return java.util.OptionalInt.of(id);
        }
    }

    private static ServerLevel world(GameTestHelper t, ResourceLocation key) {
        return Objects.requireNonNull(t.getLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, key)));
    }

    // The GameTest player is in the Overworld. The Mars chunk also needs its two
    // neighbours on every side fully loaded before the engine can tick entities.
    private static List<ChunkPos> loadSite(ServerLevel level, BlockPos from, BlockPos to) {
        var min = new ChunkPos(from);
        var max = new ChunkPos(to);
        var forced = ChunkPos.rangeClosed(min, max)
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        ChunkPos.rangeClosed(new ChunkPos(min.x - 2, min.z - 2), new ChunkPos(max.x + 2, max.z + 2))
                .forEach(chunk -> level.getChunk(chunk.x, chunk.z));
        return forced;
    }

    @GameTest(template = "drift_empty", batch = "exchange_theft", timeoutTicks = 500)
    public static void protectedStock(GameTestHelper t) {
        if (!net.neoforged.fml.ModList.get().isLoaded("astrathief")) {
            t.succeed();
            return;
        }
        var level = world(t, Exchange.MARS);
        var center = new BlockPos(768, level.getMaxBuildHeight() - 30, 768);
        var edge = center.east(ExchangeSite.RADIUS).above();
        var outside = edge.east(10);
        var forced = loadSite(level, edge, outside);
        for (var p : BlockPos.betweenClosed(edge.offset(-3, -1, -3), outside.offset(3, -1, 3)))
            level.setBlockAndUpdate(p, Blocks.OBSIDIAN.defaultBlockState());
        level.setBlockAndUpdate(edge, Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(outside, Blocks.BARREL.defaultBlockState());
        var safe = (Container)level.getBlockEntity(edge);
        var publicStock = (Container)level.getBlockEntity(outside);
        safe.setItem(0, new ItemStack(Items.DIAMOND, 9));
        safe.setItem(1, new ItemStack(Items.EMERALD, 7));
        // A double chest spanning the perimeter is a single protected inventory.
        var pair = edge.south(2);
        var chest = Blocks.CHEST.defaultBlockState();
        level.setBlockAndUpdate(pair, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        level.setBlockAndUpdate(pair.east(), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        t.assertTrue(level.getBlockState(pair).getValue(ChestBlock.TYPE) == ChestType.LEFT
                        && level.getBlockState(pair.east()).getValue(ChestBlock.TYPE) == ChestType.RIGHT,
                "Test double chest is disconnected");
        var outerHalf = (Container)level.getBlockEntity(pair.east());
        outerHalf.setItem(0, new ItemStack(Items.DIAMOND, 5));
        ExchangeSite.index(level).register(level, center);
        t.assertTrue(ExchangeLaw.protectedBlock(level, edge) && !ExchangeLaw.protectedBlock(level, edge.east()),
                "The exchange boundary is off by a block");
        var drop = new ItemEntity(level, edge.getX() + .5, edge.getY(), edge.getZ() + 1.5,
                new ItemStack(Items.GOLD_INGOT), 0, 0, 0);
        drop.setNoPickUpDelay();
        level.addFreshEntity(drop);
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(
                ResourceLocation.parse("astrathief:martian_thief")).orElseThrow();
        var thief = (Mob)type.create(level);
        thief.moveTo(edge.east(2), 0, 0);
        thief.setPersistenceRequired();
        t.assertTrue(level.addFreshEntity(thief), "Thief spawn rejected");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(thief.tickCount >= 40 && thief.isAlive(),
                        "Thief did not tick " + thief.tickCount + " " + thief.getRemovalReason()
                                + " loaded=" + level.isPositionEntityTicking(thief.blockPosition())))
                .thenExecute(() -> {
                    t.assertTrue(thief.getMainHandItem().isEmpty() && drop.isAlive()
                                    && safe.countItem(Items.DIAMOND) == 9 && outerHalf.countItem(Items.DIAMOND) == 5,
                            "Thief took protected items from across the boundary");
                    publicStock.setItem(0, new ItemStack(Items.IRON_INGOT, 5));
                }).thenWaitUntil(() -> t.assertTrue(publicStock.isEmpty() && thief.getMainHandItem().is(Items.IRON_INGOT)
                                && safe.countItem(Items.EMERALD) == 7 && safe.countItem(Items.DIAMOND) == 9
                                && outerHalf.countItem(Items.DIAMOND) == 5 && drop.isAlive(),
                        "Thief did not distinguish public from protected stock at " + thief.position()
                                + " ticks=" + thief.tickCount + " hand=" + thief.getMainHandItem()
                                + " public=" + publicStock.getItem(0) + " drop=" + drop.isAlive()))
                .thenExecute(() -> {
                    thief.discard();
                    drop.discard();
                    forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
                }).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_post", timeoutTicks = 350)
    public static void guardPost(GameTestHelper t) {
        var level = t.getLevel();
        var post = t.absolutePos(new BlockPos(5, 2, 5)).atY(level.getMaxBuildHeight() - 32);
        for (var p : BlockPos.betweenClosed(post.offset(-5, -1, -5), post.offset(6, -1, 5)))
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        var guard = Exchange.GUARD.get().create(level);
        guard.moveTo(post, 0, 0);
        level.addFreshEntity(guard);
        var region = new net.minecraft.world.level.ChunkPos(post);
        boolean forced = level.setChunkForced(region.x, region.z, true);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(guard.tickCount > 4, "Guard not ticking"))
                .thenExecute(() -> {
                    guard.moveTo(post.east(5), 0, 0);
                    var save = new CompoundTag();
                    guard.addAdditionalSaveData(save);
                    var restored = Exchange.GUARD.get().create(level);
                    restored.readAdditionalSaveData(save);
                    t.assertTrue(post.equals(restored.post()), "Displaced guard forgot its assigned post");
                })
                .thenExecuteAfter(65, () -> t.assertTrue(guard.distanceToSqr(post.getX()+.5, post.getY(), post.getZ()+.5)
                        < .36, "Guard did not walk back " + guard.position()))
                .thenExecuteFor(120, () -> t.assertTrue(guard.distanceToSqr(post.getX()+.5, post.getY(), post.getZ()+.5)
                        < .36, "Idle guard wandered " + guard.position()))
                .thenExecute(() -> {
                    guard.discard();
                    if (forced) level.setChunkForced(region.x, region.z, false);
                }).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_market", timeoutTicks = 150)
    public static void market(GameTestHelper t) {
        var level = t.getLevel();
        var trader = Exchange.TRADER.get().create(level);
        var broker = Exchange.BROKER.get().create(level);
        t.assertTrue(!ExchangeSecurity.staff(broker) && ExchangeSecurity.staff(trader), "Broker drawn into exchange security");
        var names = new HashSet<>();
        for (var offer : trader.getOffers()) {
            var goods = offer.getResult();
            t.assertTrue(!goods.is(Items.BEDROCK) && !goods.is(Items.BARRIER) && !goods.isEmpty()
                    && names.add(goods.getItem()) && offer.getBaseCostA().is(Items.EMERALD), "Invalid listing");
        }
        t.assertTrue(names.size() == 8 && broker.getOffers().size() == 5, "Missing offers");
        for (var offer : broker.getOffers()) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(offer.getResult().getItem());
            t.assertTrue(id != null && id.getPath().endsWith("_ore"), "Non-ore in black market " + id);
        }
        var save = new CompoundTag();
        trader.getOffers().get(0).increaseUses();
        trader.addAdditionalSaveData(save);
        t.assertTrue(save.getLong("RefreshAt") == level.getGameTime() + 6000, "Wrong refresh clock");
        trader.readAdditionalSaveData(save);
        t.assertTrue(trader.getOffers().get(0).getUses() == 1, "Stock reset on load");
        save.putLong("RefreshAt", level.getGameTime());
        trader.readAdditionalSaveData(save);
        t.assertTrue(trader.getOffers().get(0).getUses() == 0, "Expired stock not replaced");
        int total = 0;
        for (int i = 0; i < 100; i++) total += ExchangeTerminal.winnings(i);
        t.assertTrue(total == 688, "Wrong lottery return");
        var cursed = new ItemStack(Items.EMERALD, 64);
        cursed.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
        cursed.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 1);
        t.assertTrue(ExchangeMerchant.cleanse(cursed) && !ExchangeEnchantments.vanishing(cursed)
                && EnchantmentHelper.getItemEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), cursed) == 1
                && cursed.getCount() == 64, "Cleanse corrupted other data");
        t.assertTrue(Exchange.WHITE_BRICKS.get().defaultDestroyTime() == 100 * Blocks.OBSIDIAN.defaultDestroyTime(),
                "White brick hardness");
        t.assertTrue(ExchangeSite.at(level, t.absolutePos(BlockPos.ZERO)) == null, "Exchange leaked to overworld");
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_ceres", timeoutTicks = 160)
    public static void ceres(GameTestHelper t) {
        var level = world(t, Exchange.CERES);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.getChunk(x, z);
        var origin = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
        t.assertTrue(!ExchangeMerchant.placeBroker(t.getLevel(), origin), "Unexpected overworld spawn");
        boolean spawned = false;
        for (int i = 0; i < 8 && !spawned; i++) spawned = ExchangeMerchant.placeBroker(level, origin);
        t.assertTrue(spawned, "No viable surface post on Ceres");
        var brokers = level.getEntities(Exchange.BROKER.get(), new AABB(origin).inflate(50), Entity::isAlive);
        t.assertTrue(!brokers.isEmpty() && brokers.stream().allMatch(mob -> level.noCollision(mob)),
                "Spawned in terrain");
        brokers.forEach(Entity::discard);
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_sanctuary", timeoutTicks = 300)
    public static void exchangeSanctuary(GameTestHelper t) {
        var level = world(t, Exchange.MARS);
        var center = new BlockPos(1176, level.getMaxBuildHeight() - 36, 1176);
        var edge = center.east(ExchangeSite.RADIUS);
        var forced = loadSite(level, center.offset(-16, 0, -16), edge.offset(10, 0, 16));
        for (var pos : BlockPos.betweenClosed(edge.offset(-6, 0, -4), edge.offset(8, 0, 4)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        ExchangeSite.index(level).register(level, center);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(level.isPositionEntityTicking(edge.east(6)),
                "Exchange border not ready")).thenExecute(() -> {
            cn.minerealms.ImmersiveAstra.frontier.raid.RaiderGameTests.checkSanctuary(t, level, edge);
            for (var id : List.of("anti_air_gun_kit", "ground_machine_gun_kit")) {
                for (var pad : List.of(edge.west(3), edge, edge.east(), edge.east(3))) {
                    var user = new MenuPlayer(level, new GameProfile(UUID.randomUUID(), "GunPlacement"));
                    user.setGameMode(GameType.SURVIVAL);
                    user.moveTo((pad.equals(edge.west(3)) ? edge.west() : edge.east(3)).above().south(3), 0, 0);
                    var kit = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Exchange.id(id)));
                    user.setItemInHand(InteractionHand.MAIN_HAND, kit);
                    var use = new net.minecraft.world.item.context.UseOnContext(user, InteractionHand.MAIN_HAND,
                            new net.minecraft.world.phys.BlockHitResult(pad.getCenter(), net.minecraft.core.Direction.UP, pad, false));
                    var result = kit.getItem().useOn(use);
                    boolean outside = pad.equals(edge.east(3));
                    var guns = level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.frontier.vehicle.MountedGun.class,
                            new AABB(pad.above()).inflate(2));
                    t.assertTrue(result.consumesAction() == outside && kit.isEmpty() == outside
                                    && guns.size() == (outside ? 1 : 0) && ExchangeLaw.wanted(user) != outside,
                            "Bad gun placement or alarm for " + id + " at " + pad + " result=" + result);
                    guns.forEach(Entity::discard);
                }
            }
        }).thenExecute(() -> forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false))).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_mars", timeoutTicks = 500)
    public static void mars(GameTestHelper t) {
        var level = world(t, Exchange.MARS);
        var key = ResourceKey.create(Registries.STRUCTURE, Exchange.id("interstellar_exchange"));
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure),
                BlockPos.ZERO, 64, false);
        t.assertTrue(found != null, "No natural Martian exchange");
        var start = level.getChunkAt(found.getFirst()).getStartForStructure(structure.value());
        t.assertTrue(start != null && start.isValid(), "Invalid structure start");
        var box = start.getBoundingBox();
        var middle = new BlockPos(box.getCenter().getX(), box.minY() + 7, box.getCenter().getZ());
        var forced = loadSite(level, middle.offset(-16, 0, -16), middle.offset(16, 0, 16));
        t.assertTrue(level.getBlockState(middle).is(Exchange.CORE.get()), "Missing core at " + middle);
        var legacy = new ExchangeSite.Index[1];
        t.startSequence().thenWaitUntil(() -> {
            var site = ExchangeSite.at(level, middle);
            t.assertTrue(site != null, "Marker not registered");
            var guards = level.getEntities(Exchange.GUARD.get(), site.bounds, Entity::isAlive);
            var traders = level.getEntities(Exchange.TRADER.get(), site.bounds, Entity::isAlive);
            var bankers = level.getEntities(Banking.BANKER.get(), site.bounds, ExchangeSecurity::staff);
            t.assertTrue(guards.size() == 14 && traders.size() == 4 && bankers.size() == 2
                            && guards.stream().allMatch(g -> level.isPositionEntityTicking(g.post())),
                    "Staff count " + guards.size() + "/" + traders.size() + "/" + bankers.size());
        }).thenExecute(() -> legacy[0] = inspect(t, level, ExchangeSite.at(level, middle)))
                .thenWaitUntil(() -> checkReinforcements(t, level, legacy[0], middle))
                .thenExecute(() -> forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false)))
                .thenSucceed();
    }

    private static ExchangeSite.Index inspect(GameTestHelper t, ServerLevel level, ExchangeSite site) {
        var staff = level.getEntities(Exchange.GUARD.get(), site.bounds, Entity::isAlive);
        t.assertTrue(staff.stream().map(ExchangeGuard::post).distinct().count() == 14, "Duplicate guard posts");
        for (int floor : new int[]{-1, 0, 1}) {
            t.assertTrue(staff.stream().filter(g -> site.floor(g.post()) == floor).count() == (floor == 0 ? 6 : 4),
                    "Unexpected guard count on floor " + floor);
        }
        for (var guard : staff) {
            t.assertTrue(level.noCollision(guard) && level.getBlockState(guard.post().below())
                    .isFaceSturdy(level, guard.post().below(), net.minecraft.core.Direction.UP), "Bad post " + guard.post());
            var attack = guard.getAttributeValue(Attributes.ATTACK_DAMAGE);
            t.assertTrue(guard.getHealth() == 50 && attack >= 12 && attack <= 32 && guard.rating() >= 20
                    && guard.rating() <= 50 && !guard.getMainHandItem().isEmpty(), "Guard ratings " + guard.getHealth() + "/" + attack + "/" + guard.rating());
        }
        var middle = site.center;
        var cells = BlockPos.betweenClosedStream(middle.offset(-16, -7, -16), middle.offset(16, 17, 16))
                .map(BlockPos::immutable).toList();
        t.assertTrue(cells.stream().noneMatch(p -> level.getBlockState(p).is(Blocks.ENDER_CHEST)),
                "Private booth still contains an ender chest");
        var rules = cells.stream().map(level::getBlockEntity)
                .filter(net.minecraft.world.level.block.entity.SignBlockEntity.class::isInstance)
                .map(net.minecraft.world.level.block.entity.SignBlockEntity.class::cast)
                .filter(sign -> "安全须知".equals(sign.getFrontText().getMessage(0, false).getString()))
                .findFirst().orElseThrow();
        t.assertTrue("射箭开枪即通缉".equals(rules.getFrontText().getMessage(2, false).getString()), "New firing notice missing");
        rules.setText(rules.getFrontText().setMessage(2, net.minecraft.network.chat.Component.literal("双手都检查")), true);
        var signChunk = level.getChunkAt(rules.getBlockPos());
        ExchangeLaw.loadBooths(new net.neoforged.neoforge.event.level.ChunkEvent.Load(signChunk, false));
        ExchangeSite.index(level).finishBooths(level);
        t.assertTrue("射箭开枪即通缉".equals(rules.getFrontText().getMessage(2, false).getString()), "Old firing notice not upgraded");
        var oldFixture = site.center.offset(-11, 1, -10);
        var chunk = level.getChunkAt(oldFixture);
        var original = level.getBlockState(oldFixture);
        chunk.setBlockState(oldFixture, Blocks.ENDER_CHEST.defaultBlockState(), false);
        ExchangeLaw.loadBooths(new net.neoforged.neoforge.event.level.ChunkEvent.Load(chunk, false));
        t.assertTrue(chunk.getBlockState(oldFixture).is(Blocks.ENDER_CHEST), "Chunk changed before load completed");
        ExchangeSite.index(level).finishBooths(level);
        t.assertTrue(level.getBlockState(oldFixture).isAir(), "Old booth not upgraded");
        chunk.setBlockState(oldFixture, original, false);
        var pad = cells.stream().filter(p -> p.getY() == middle.getY() + 7
                && level.getBlockState(p).is(Exchange.LIFT.get())).findFirst().orElseThrow();
        t.assertTrue(level.getBlockState(pad.below(13)).is(Exchange.LIFT.get()), "Lift alignment");
        t.assertTrue(!level.setBlockAndUpdate(middle.above(), Blocks.WATER.defaultBlockState()), "Water placement allowed");
        t.assertTrue(!level.setBlockAndUpdate(middle, Blocks.AIR.defaultBlockState()), "Core removed");
        int count = site.vault.countItem(Items.EMERALD);
        t.assertTrue(count >= 192 && count <= 448 && count % 64 == 0
                && ExchangeEnchantments.vanishing(site.vault.getItem(0)), "Vault loot count " + count);
        var key = site.desk.getItem(4).copy();
        t.assertTrue(ExchangeTerminal.key(key, site) && !ExchangeTerminal.key(new ItemStack(Exchange.KEY.get()), site),
                "Unbound key accepted");
        var copy = ExchangeSite.Index.load(ExchangeSite.index(level).save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        var snapshot = copy.register(level, middle);
        snapshot.vault.clearContent();
        t.assertTrue(ExchangeSite.Index.load(copy.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).register(level, middle).vault.isEmpty(),
                "Loot regenerated after reload");
        var directory = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("planet-qa-storage").resolve("exchange-" + middle.asLong()).toFile();
        t.assertTrue(directory.isDirectory() || directory.mkdirs(), "Cannot create isolated persistence fixture");
        var storage = new net.minecraft.world.level.storage.DimensionDataStorage(directory,
                level.getServer().getFixerUpper(), level.registryAccess());
        copy.setDirty();
        storage.set("exchange-regression", copy);
        storage.save();
        var disk = new net.minecraft.world.level.storage.DimensionDataStorage(directory,
                level.getServer().getFixerUpper(), level.registryAccess()).get(
                        new net.minecraft.world.level.saveddata.SavedData.Factory<>(ExchangeSite.Index::new,
                                ExchangeSite.Index::load), "exchange-regression");
        t.assertTrue(disk != null, "Exchange SavedData factory did not load from disk");
        var diskSite = disk.register(level, middle);
        t.assertTrue(diskSite.vault.isEmpty() && ExchangeTerminal.key(diskSite.desk.getItem(4), diskSite),
                "Disk reload changed the vault inventory or bound key");
        exerciseAlarm(t, level, site, pad, key);
        exerciseLiftAlarm(t, level, site, pad, key);
        return legacySite(t, level, site, pad);
    }

    private static ExchangeSite.Index legacySite(GameTestHelper t, ServerLevel level, ExchangeSite site, BlockPos lift) {
        var rotation = java.util.Arrays.stream(net.minecraft.world.level.block.Rotation.values())
                .filter(r -> site.center.offset(new BlockPos(0, 7, 9).rotate(r)).equals(lift)).findFirst().orElseThrow();
        var posts = ExchangeSite.EXTRA_POSTS.stream().map(p -> site.center.offset(p.rotate(rotation))).toList();
        var additions = level.getEntities(Exchange.GUARD.get(), site.bounds, g -> posts.contains(g.post()));
        t.assertTrue(additions.size() == 6, "Template posts do not match the old-save upgrade");
        additions.forEach(Entity::discard);
        var old = ExchangeSite.index(level).save(new CompoundTag(), level.registryAccess());
        for (var entry : old.getList("Sites", 10)) ((CompoundTag) entry).remove("ExtraPosts");
        return ExchangeSite.Index.load(old, level.registryAccess());
    }

    private static void checkReinforcements(GameTestHelper t, ServerLevel level, ExchangeSite.Index migrated, BlockPos middle) {
        // Worldgen guards may already exist while the chunk's saved entities are still loading.
        var site = migrated.register(level, middle);
        site.reinforce(level);
        var guards = level.getEntities(Exchange.GUARD.get(), site.bounds, Entity::isAlive);
        t.assertTrue(guards.size() == 14 && guards.stream().map(ExchangeGuard::post).distinct().count() == 14,
                "Missing or duplicate guards in legacy exchange " + guards.size());
        var lift = java.util.Arrays.stream(net.minecraft.world.level.block.Rotation.values())
                .filter(r -> level.getBlockState(middle.offset(new BlockPos(0, 7, 9).rotate(r))).is(Exchange.LIFT.get()))
                .findFirst().orElseThrow();
        var post = middle.offset(ExchangeSite.EXTRA_POSTS.get(0).rotate(lift));
        guards.stream().filter(g -> post.equals(g.post())).findFirst().orElseThrow().discard();
        var reloaded = ExchangeSite.Index.load(migrated.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        reloaded.register(level, middle).reinforce(level);
        t.assertTrue(level.getEntities(Exchange.GUARD.get(), site.bounds, Entity::isAlive).size() == 13,
                "Reloading duplicated staff or revived a guard");
    }

    private static void pressPad(ServerPlayer player, BlockPos pad) {
        var level = player.serverLevel();
        var hit = new net.minecraft.world.phys.BlockHitResult(pad.getCenter(), net.minecraft.core.Direction.UP, pad, false);
        level.getBlockState(pad).useWithoutItem(level, player, hit);
    }

    // Start without an existing warrant from a key chest, a weapon or another player.
    private static void exerciseLiftAlarm(GameTestHelper t, ServerLevel level, ExchangeSite site,
                                          BlockPos pad, ItemStack key) {
        var rider = visitor(level, pad.above());
        var lobby = visitor(level, site.center.above());
        var outside = visitor(level, site.center.offset(19, 1, 0));
        var data = rider.getPersistentData();
        try {
            pressPad(rider, pad);
            rider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Exchange.KEY.get()));
            pressPad(rider, pad);
            t.assertTrue(!data.contains("AstraLiftReady") && !ExchangeLaw.wanted(rider) && !ExchangeLaw.wanted(lobby),
                    "Denied call raised the alarm");
            rider.setItemInHand(InteractionHand.MAIN_HAND, key.copy());
            pressPad(rider, pad);
            t.assertTrue(data.getLong("AstraLiftReady") == level.getGameTime() + 600
                    && ExchangeLaw.wanted(rider) && ExchangeLaw.wanted(lobby) && !ExchangeLaw.wanted(outside)
                    && rider.getEffect(Exchange.WANTED).getDuration() == 48000
                    && !ExchangeTerminal.access(rider, site), "Down lift did not alert the hall immediately");
            outside.moveTo(site.center.above(), 0, 0);
            pressPad(rider, pad);
            t.assertTrue(!ExchangeLaw.wanted(outside), "Duplicate click raised another alarm");
            outside.moveTo(site.center.offset(19, 1, 0), 0, 0);
            rider.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ExchangeTerminal.tick(rider, site);
            t.assertTrue(!data.contains("AstraLiftReady") && ExchangeLaw.wanted(rider) && ExchangeLaw.wanted(lobby),
                    "Cancelling a trip cleared the warrant");

            rider.setItemInHand(InteractionHand.MAIN_HAND, key.copy());
            pressPad(rider, pad);
            data.putLong("AstraLiftReady", level.getGameTime());
            ExchangeTerminal.tick(rider, site);
            t.assertTrue(ExchangeTerminal.access(rider, site), "Rider never reached the vault");
            for (var guest : new ServerPlayer[]{rider, lobby}) {
                guest.getPersistentData().putLong("AstraExchangeWarrant", level.getGameTime());
                ExchangeLaw.check(guest);
                t.assertTrue(!ExchangeLaw.wanted(guest), "Prior warrant did not expire");
            }
            rider.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            pressPad(rider, pad.below(13));
            t.assertTrue(ExchangeLaw.wanted(rider) && ExchangeLaw.wanted(lobby) && !ExchangeLaw.wanted(outside)
                    && data.getLong("AstraLiftReady") == level.getGameTime() + 600,
                    "Keyless return did not alert the hall at countdown start");
        } finally {
            for (var guest : new ServerPlayer[]{ rider, lobby, outside })
                level.removePlayerImmediately(guest, Entity.RemovalReason.DISCARDED);
        }
    }

    private static void open(GameTestHelper t, ServerPlayer player, BlockPos pos, net.minecraft.world.item.Item item) {
        var level = player.serverLevel();
        var hit = new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.UP, pos, false);
        var result = level.getBlockState(pos).useWithoutItem(level, player, hit);
        t.assertTrue(result.consumesAction() && player.containerMenu instanceof ExchangeMenu menu
                && menu.slots.size() == 45 && menu.terminalPos().equals(pos)
                && menu.vault() == level.getBlockState(pos).is(Exchange.VAULT.get())
                && menu.slots.subList(0, 9).stream().anyMatch(slot -> slot.getItem().is(item))
                && menu.stillValid(player), "Cannot access exchange storage at " + pos);
        player.closeContainer();
    }

    @GameTest(template = "drift_empty", batch = "exchange_storage")
    public static void storageTransfersAndRevokedAccess(GameTestHelper t) {
        var level = world(t, Exchange.MARS);
        var center = new BlockPos(1152, level.getMaxBuildHeight() - 40, 1152);
        var pos = center.east(2).above();
        var forced = loadSite(level, center, pos);
        var previousCore = level.getBlockState(center);
        var previousTerminal = level.getBlockState(pos);
        level.setBlockAndUpdate(center, Exchange.CORE.get().defaultBlockState());
        // The core protects even command placement; fixture edits use the chunk API, like world generation.
        level.getChunkAt(pos).setBlockState(pos, Exchange.VAULT.get().defaultBlockState(), false);
        var site = ExchangeSite.index(level).register(level, center);
        var previousStock = site.vault.createTag(level.registryAccess());
        var player = visitor(level, pos.above());
        ExchangeMenu menu = null;
        try {
            site.vault.clearContent();
            site.vault.setItem(0, new ItemStack(Items.DIAMOND, 5));
            player.getPersistentData().putLong("AstraLiftAccess", site.center.asLong());
            menu = new ExchangeMenu(901, player.getInventory(), true, pos, site);
            t.assertTrue(menu.stillValid(player) && menu.getSlot(0).x == 26 && menu.getSlot(0).y == 58
                    && menu.getSlot(9).x == 69 && menu.getSlot(9).y == 144
                    && menu.getSlot(36).y == 202, "Exchange menu geometry or access changed: valid=" + menu.stillValid(player)
                    + ", alive=" + player.isAlive() + ", spectator=" + player.isSpectator()
                    + ", distance=" + pos.distToCenterSqr(player.position()) + ", pass=" + ExchangeTerminal.access(player, site)
                    + ", indexed=" + (ExchangeSite.at(level, pos) == site) + ", terminal=" + level.getBlockState(pos)
                    + ", core=" + level.getBlockState(center) + ", slots=" + menu.getSlot(0).x + "/" + menu.getSlot(0).y
                    + "/" + menu.getSlot(9).x + "/" + menu.getSlot(9).y + "/" + menu.getSlot(36).y);
            t.assertTrue(menu.quickMoveStack(player, 0).getCount() == 5 && site.vault.isEmpty()
                    && player.getInventory().countItem(Items.DIAMOND) == 5, "Storage-to-player shift transfer failed");
            int playerSlot = -1;
            for (int i = 9; i < menu.slots.size(); i++)
                if (menu.getSlot(i).getItem().is(Items.DIAMOND)) { playerSlot = i; break; }
            t.assertTrue(playerSlot >= 0 && menu.quickMoveStack(player, playerSlot).getCount() == 5
                    && site.vault.countItem(Items.DIAMOND) == 5
                    && player.getInventory().countItem(Items.DIAMOND) == 0, "Player-to-storage shift transfer failed");
            player.getPersistentData().remove("AstraLiftAccess");
            menu.clicked(0, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
            t.assertTrue(!menu.stillValid(player) && menu.quickMoveStack(player, 0).isEmpty()
                    && !menu.getSlot(0).mayPickup(player) && !menu.getSlot(0).mayPlace(new ItemStack(Items.DIAMOND))
                    && menu.getCarried().isEmpty() && site.vault.countItem(Items.DIAMOND) == 5,
                    "Revoked vault pass still allowed inventory actions");
            player.getPersistentData().putLong("AstraLiftAccess", site.center.asLong());
            t.assertTrue(menu.stillValid(player), "Valid pass did not restore access");
            level.getChunkAt(pos).setBlockState(pos, Exchange.DESK.get().defaultBlockState(), false);
            t.assertTrue(!menu.stillValid(player) && menu.quickMoveStack(player, 0).isEmpty(),
                    "Replaced terminal still allowed inventory actions");
            level.getChunkAt(pos).setBlockState(pos, Exchange.VAULT.get().defaultBlockState(), false);
            menu.removed(player);
            t.assertTrue(!menu.stillValid(player), "Closed menu remained usable");
        } finally {
            if (menu != null) menu.removed(player);
            site.vault.fromTag(previousStock, level.registryAccess());
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            level.getChunkAt(pos).setBlockState(pos, previousTerminal, false);
            level.getChunkAt(center).setBlockState(center, previousCore, false);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        }
        t.succeed();
    }

    private static PlanetTestPlayer visitor(ServerLevel level, BlockPos pos) {
        var player = new MenuPlayer(level, new GameProfile(UUID.randomUUID(), "Guest" + level.random.nextInt(100000))) {
            // Keep the fixture position authoritative when a menu or teleport path is exercised.
            @Override public void teleportTo(double x, double y, double z) { moveTo(x, y, z, getYRot(), getXRot()); }
        };
        player.moveTo(pos, 0, 0);
        level.addNewPlayer(player);
        return player;
    }

    @GameTest(template = "drift_empty", batch = "exchange_bombing")
    public static void bombingExchangeAirspace(GameTestHelper t) {
        var level = world(t, Exchange.MARS);
        var center = new BlockPos(896, level.getMaxBuildHeight() - 50, 896);
        var forced = loadSite(level, center, center.east(23));
        ExchangeSite.index(level).register(level, center);
        var boundary = center.east(ExchangeSite.RADIUS).atY(990);
        var guest = visitor(level, center.above());
        var outside = visitor(level, center.east(17));
        var pilot = visitor(level, boundary);
        var passerby = visitor(level, boundary.east(6));
        try {
            cn.minerealms.ImmersiveAstra.frontier.vehicle.AircraftGameTests.testBombRelease(t, passerby, boundary.east(6));
            t.assertTrue(!ExchangeLaw.wanted(guest) && !ExchangeLaw.wanted(passerby),
                    "Dropping outside the exchange perimeter raised an alarm");
            cn.minerealms.ImmersiveAstra.frontier.vehicle.AircraftGameTests.testBombRelease(t, pilot, boundary);
            t.assertTrue(ExchangeLaw.wanted(pilot) && ExchangeLaw.wanted(guest)
                            && guest.getEffect(Exchange.WANTED).getDuration() == 48000
                            && !ExchangeLaw.wanted(outside) && !ExchangeLaw.wanted(passerby),
                    "High-altitude bomb release missed the exchange or flagged distant players");
        } finally {
            for (var player : new ServerPlayer[]{pilot, guest, outside, passerby})
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "exchange_firearms")
    public static void exchangeShotsTriggerImmediateCollectiveAlarm(GameTestHelper t) {
        var level = world(t, Exchange.MARS);
        var center = new BlockPos(640, level.getMaxBuildHeight() - 36, 640);
        var forced = loadSite(level, center, center.east(18));
        ExchangeSite.index(level).register(level, center);
        var gunner = visitor(level, center.above());
        var guest = visitor(level, center.east(16).above());
        var outside = visitor(level, center.east(17).above());
        var observer = visitor(level, center.above(2));
        try {
            observer.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            var gun = new ItemStack(cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear.LASER.get());
            gunner.setItemInHand(InteractionHand.MAIN_HAND, gun);
            gun.use(level, gunner, InteractionHand.MAIN_HAND);
            var incoming = new net.minecraft.world.entity.projectile.Arrow(level, outside, Items.ARROW.getDefaultInstance(), null);
            incoming.moveTo(center.above(), 0, 0);
            level.addFreshEntity(incoming);
            t.assertTrue(!ExchangeLaw.wanted(gunner) && !ExchangeLaw.wanted(guest) && !ExchangeLaw.wanted(outside),
                    "An empty gun or incoming arrow alerted the exchange");
            CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putInt("SolarCharge", 2));
            gunner.getInventory().setItem(0, new ItemStack(Items.GUNPOWDER));
            gunner.setXRot(-90);
            gun.use(level, gunner, InteractionHand.MAIN_HAND);
            t.assertTrue(ExchangeLaw.wanted(gunner) && ExchangeLaw.wanted(guest)
                            && guest.getEffect(Exchange.WANTED).getDuration() == 48000
                            && !ExchangeLaw.wanted(observer) && !ExchangeLaw.wanted(outside),
                    "One laser shot should alert the whole exchange immediately");
            for (var player : new ServerPlayer[]{gunner, guest}) {
                player.removeEffect(Exchange.WANTED);
                player.getPersistentData().remove("AstraExchangeWarrant");
            }
            gun.use(level, gunner, InteractionHand.MAIN_HAND);
            t.assertTrue(!ExchangeLaw.wanted(gunner) && gun.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("SolarCharge") == 1,
                    "Cooldown attempt was treated as a shot");
            var bow = new ItemStack(Items.BOW);
            guest.setItemInHand(InteractionHand.MAIN_HAND, bow);
            guest.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW));
            bow.releaseUsing(level, guest, bow.getUseDuration(guest) - 20);
            t.assertTrue(ExchangeLaw.wanted(guest) && ExchangeLaw.wanted(gunner)
                            && !ExchangeLaw.wanted(observer) && !ExchangeLaw.wanted(outside),
                    "Bow shot from the perimeter did not respect the exchange boundary");
        } finally {
            for (var player : new ServerPlayer[]{gunner, guest, outside, observer})
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        }
        t.succeed();
    }

    private static void exerciseAlarm(GameTestHelper t, ServerLevel level, ExchangeSite site, BlockPos pad, ItemStack key) {
        var first = visitor(level, site.center.above());
        var second = visitor(level, pad.above());
        var outside = visitor(level, site.center.offset(19, 1, 0));
        try {
            first.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_SWORD));
            for (int i = 0; i < 59; i++) ExchangeLaw.check(first);
            t.assertTrue(!ExchangeLaw.wanted(first), "Early weapon alarm");
            ExchangeLaw.check(first);
            t.assertTrue(first.getEffect(Exchange.WANTED).getDuration() == 48000 && ExchangeLaw.wanted(second)
                    && !ExchangeLaw.wanted(outside), "Collective alarm scope");
            var trader = Exchange.TRADER.get().create(level);
            var broker = Exchange.BROKER.get().create(level);
            var sale = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(
                    first, InteractionHand.MAIN_HAND, trader);
            ExchangeLaw.interact(sale);
            t.assertTrue(sale.isCanceled(), "Wanted player allowed to trade");
            var blackMarket = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(
                    first, InteractionHand.MAIN_HAND, broker);
            ExchangeLaw.interact(blackMarket);
            t.assertTrue(!blackMarket.isCanceled(), "Black market refused wanted player");
            for (var guard : level.getEntities(Exchange.GUARD.get(), site.bounds, Entity::isAlive)) {
                var suspect = ExchangeLaw.nearbyWanted(guard, level);
                int floor = site.floor(guard.post());
                t.assertTrue(suspect == (floor < 0 ? null : floor == 0 ? first : second), "Wrong guard floor " + floor);
                t.assertTrue(!guard.canRespond(outside), "Guard left the building");
            }
            var banker = level.getEntities(Banking.BANKER.get(), site.bounds, ExchangeSecurity::staff).get(0);
            t.assertTrue(ExchangeLaw.nearbyWanted(banker, level) != null, "Banker failed to acquire a fugitive");
            var resident = Banking.BANKER.get().create(level);
            resident.moveTo(site.center.above(), 0, 0);
            t.assertTrue(resident.residentBehavior().wantsToDefend(first), "Ordinary resident ignored warrant");
            first.removeEffect(Exchange.WANTED);
            ExchangeLaw.check(first);
            t.assertTrue(first.hasEffect(Exchange.WANTED), "Cleansed warrant early");
            var potion = new LivingEntityUseItemEvent.Start(second, new ItemStack(Items.POTION), 32);
            ExchangeLaw.drink(potion);
            t.assertTrue(potion.isCanceled(), "Potion allowed");
            second.setItemInHand(InteractionHand.MAIN_HAND, key);
            ExchangeTerminal.startLift(second, site, pad);
            var data = second.getPersistentData();
            t.assertTrue(data.getLong("AstraLiftReady") - level.getGameTime() == 600, "Lift wait");
            ExchangeTerminal.tick(second, site);
            t.assertTrue(!ExchangeTerminal.access(second, site), "Lift granted access too early");
            data.putLong("AstraLiftReady", level.getGameTime());
            ExchangeTerminal.tick(second, site);
            t.assertTrue(ExchangeTerminal.access(second, site) && second.blockPosition().equals(pad.below(12)),
                    "Lift did not reach basement " + second.blockPosition());
            var vault = BlockPos.betweenClosedStream(site.center.offset(-6, -4, -6), site.center.offset(6, -4, 6))
                    .filter(p -> level.getBlockState(p).is(Exchange.VAULT.get())).findFirst().orElseThrow().immutable();
            second.moveTo(vault.above(), 0, 0);
            open(t, second, vault, Items.EMERALD);
            second.moveTo(pad.below(12), 0, 0);
            second.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            ExchangeTerminal.startLift(second, site, pad.below(13));
            data.putLong("AstraLiftReady", level.getGameTime());
            ExchangeTerminal.tick(second, site);
            t.assertTrue(!ExchangeTerminal.access(second, site) && second.blockPosition().equals(pad.above()), "Return trip");
            outside.moveTo(pad.below(12), 0, 0);
            ExchangeTerminal.tick(outside, site);
            t.assertTrue(outside.blockPosition().equals(site.center.above()) && ExchangeLaw.wanted(outside),
                    "Bypassed lift via teleportation");
            first.getInventory().setItem(1, new ItemStack(Items.EMERALD, 15));
            first.getInventory().setItem(2, site.vault.getItem(0).copy());
            ExchangeLaw.death(new LivingDeathEvent(first, level.damageSources().generic()));
            t.assertTrue(!ExchangeLaw.wanted(first) && first.getInventory().countItem(Items.EMERALD) == 15,
                    "Death removed ordinary emeralds or kept the curse");
            var desk = BlockPos.betweenClosedStream(site.center.offset(-12, 2, -12), site.center.offset(12, 2, 12))
                    .filter(p -> level.getBlockState(p).is(Exchange.DESK.get())).findFirst().orElseThrow().immutable();
            first.moveTo(desk.above(), 0, 0);
            open(t, first, desk, Exchange.KEY.get());
            t.assertTrue(ExchangeLaw.wanted(first), "Opening the key chest did not raise the alarm");
        } finally {
            for (ServerPlayer player : new ServerPlayer[]{ first, second, outside })
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
    }
}
