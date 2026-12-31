package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.ErrandPlan.*;
import static cn.minerealms.astracivilization.bandfolk.HandDelivery.Goods;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class ErrandGameTests {
    private static final class Kitchen implements AutoCloseable {
        final Band band = new Band(UUID.randomUUID());
        final ServerLevel level;
        final BlockPos post;
        final BandData data;
        final List<HandEntity> crew = new ArrayList<>();
        final Set<ChunkPos> forced = new HashSet<>();

        Kitchen(GameTestHelper test, int height) {
            level = test.getLevel();
            level.setDayTime(2000);
            post = test.absolutePos(new BlockPos(3, 2, 5)).atY(level.getMaxBuildHeight() - height);
            data = BandData.get(level);
            data.add(band);
            for (var p : BlockPos.betweenClosed(post.offset(-3,-1,-3), post.offset(13,-1,3))) {
                var chunk = new ChunkPos(p);
                if (level.setChunkForced(chunk.x, chunk.z, true)) forced.add(chunk);
                level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
                // The lowest delivery lanes can intersect generated terrain. Clear the test
                // aisle before the trial builds its own walls, locks and shelves.
                for (int dy=1;dy<=4;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
            }
        }

        HandEntity worker(BlockPos here) {
            var hand = (HandEntity)EntityType.VILLAGER.create(level);
            hand.moveTo(here, 0, 0);
            var member = new Member("Courier", Profession.HAULER, TradeTheme.FIELD);
            data.addHand(band, hand.getUUID(), member);
            hand.syncBand(band, member);
            crew.add(hand);
            return hand;
        }

        Container box(BlockPos where, ChestMode mode, int wheat) {
            level.setBlockAndUpdate(where, Blocks.BARREL.defaultBlockState());
            band.marks.put(GlobalPos.of(level.dimension(), where), mode);
            Container box = (Container) level.getBlockEntity(where);
            box.clearContent();
            if (wheat > 0) box.setItem(0, new ItemStack(Items.WHEAT, wheat));
            return box;
        }

        Reason start(HandEntity hand, int amount) {
            return hand.jobs.delivery.accept(level, hand, band, band.commander, Goods.WHEAT, amount);
        }

        public void close() {
            for (var hand : crew) {
                HandJobs.release(level, hand);
                data.removeHand(band, hand.getUUID());
                hand.discard();
            }
            data.removeEmptyBand(band);
            for (var chunk : forced) level.setChunkForced(chunk.x, chunk.z, false);
        }
    }

    @GameTest(template="hand_meadow", batch="life_owner")
    public static void onlyAuthorizedFoodReachesIdleCrew(GameTestHelper t) {
        try (var k = new Kitchen(t, 28)) {
            var h = k.worker(k.post);
            k.level.addFreshEntity(h);
            var owner = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                    new com.mojang.authlib.GameProfile(k.band.commander, "Host"));
            var outsider = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Outsider"));
            for (var actor : List.of(owner, outsider)) {
                actor.moveTo(k.post.north(2), 0, 0);
                actor.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 3));
            }
            CrewOrders.command(outsider, "分口粮");
            t.assertTrue(h.provisions.isEmpty() && outsider.getMainHandItem().getCount() == 3, "Unauthorized supply");
            CrewOrders.command(owner, "分口粮");
            t.assertTrue(owner.getMainHandItem().getCount() == 2 && h.provisions.countItem(Items.BREAD) == 1,
                    "Gift not paid for from the player's hand");
            h.setHunger(60);
            k.level.setDayTime(6000);
            h.mind.social.idle(k.level, HandEntity.class, peer -> null);
            t.assertTrue(h.provisions.isEmpty() && h.hunger() < 45 && h.mind.report().contains("吃过午饭"),
                    "Lunch did not consume actual supplies");
            var job = new CompoundTag();
            job.putBoolean("Active", true);
            k.band.workOrder.put("Job", job);
            CrewOrders.command(owner, "分口粮");
            t.assertTrue(h.provisions.isEmpty() && owner.getMainHandItem().getCount() == 2, "Changed a live order");
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_report")
    public static void authorizedReportDoesNotChangeOrder(GameTestHelper t) {
        try (var k = new Kitchen(t, 26)) {
            var h = k.worker(k.post);
            k.level.addFreshEntity(h);
            h.mind.hurt(null);
            var manager = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                    new com.mojang.authlib.GameProfile(k.band.commander, "Viewer")) {
                @Override public void sendSystemMessage(Component message) { received = message.getString(); }
                String received = "";
            };
            manager.moveTo(k.post.north(3), 0, 0);
            var job = new CompoundTag();
            job.putBoolean("Active", true);
            job.putString("Stage", "交货");
            k.band.workOrder.put("Job",job);
            var before = k.band.workOrder.copy();
            CrewOrders.command(manager,"心声");
            // The test server answers in English, an integrated server in the player's language.
            for (var topic : List.of("压力|Stress", "心情|Mood", "朋友|Friends", "受伤|Hurt"))
                t.assertTrue(java.util.regex.Pattern.compile(topic).matcher(manager.received).find(), "Mind report lacks " + topic + ": " + manager.received);
            t.assertTrue(before.equals(k.band.workOrder), "Mind query affected work or failed: " + manager.received);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_observe")
    public static void learnsOnlyFromVisibleAuthorizedRestocking(GameTestHelper t) {
        try (var k = new Kitchen(t, 21)) {
            var hand = k.worker(k.post);
            k.level.addFreshEntity(hand);
            var pos = k.post.east(2);
            var source = k.box(pos, ChestMode.INTAKE, 9);
            var manager = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                    new com.mojang.authlib.GameProfile(k.band.commander, "Stocker"));
            manager.moveTo(k.post.east().south(),0,0);
            var menu = net.minecraft.world.inventory.ChestMenu.threeRows(1, manager.getInventory(), source);
            var close = new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close(manager,menu);
            var notes = hand.jobs.delivery.memory;
            hand.setYHeadRot(90);
            HandGuard.watchedStock(close);
            t.assertTrue(notes.at(pos,"WHEAT").isEmpty(),"Learnt stock behind back");
            hand.setYHeadRot(-90);
            var visitor = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                    new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Visitor"));
            visitor.moveTo(manager.position());
            HandGuard.watchedStock(new net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Close(visitor,menu));
            t.assertTrue(notes.at(pos,"WHEAT").isEmpty(),"Visitor disclosed stock");
            HandGuard.watchedStock(close);
            t.assertTrue(notes.at(pos,"WHEAT").getInt("Quantity")==9 && source.countItem(Items.WHEAT)==9
                    && !hand.jobs.delivery.active(), "No observation or unauthorized transfer");
            source.clearContent();
            k.level.setBlockAndUpdate(k.post.east(),Blocks.STONE.defaultBlockState());
            k.level.setBlockAndUpdate(k.post.east().above(),Blocks.STONE.defaultBlockState());
            HandGuard.watchedStock(close);
            t.assertTrue(notes.at(pos,"WHEAT").getInt("Quantity")==9, "Saw through wall");
            k.level.setBlockAndUpdate(k.post.east(),Blocks.AIR.defaultBlockState());
            k.level.setBlockAndUpdate(k.post.east().above(),Blocks.AIR.defaultBlockState());
            HandGuard.watchedStock(close);
            t.assertTrue(notes.at(pos,"WHEAT").getInt("Quantity")==0 && hand.mind.report().contains("亲眼核对"),
                    "New observation failed to correct old belief");
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_delivery", timeoutTicks=450)
    public static void guardDeliversWithoutRetraining(GameTestHelper t) {
        Kitchen k = new Kitchen(t, 18);
        var worker = k.worker(k.post);
        var member = k.band.hands.get(worker.getUUID());
        member.profession = Profession.WARDEN;
        worker.syncBand(k.band, member);
        var source = k.box(k.post.east(2), ChestMode.INTAKE, 9);
        var sink = k.box(k.post.west(2), ChestMode.SORT_FOOD, 0);
        k.level.addFreshEntity(worker);
        var job = worker.jobs.delivery;
        t.assertTrue(job.accept(k.level,worker,k.band,UUID.randomUUID(),Goods.WHEAT,8)==Reason.DENIED,
                "Third party assigned work");
        t.assertTrue(k.start(worker,8)==Reason.NONE, "Guard refused authorized delivery");
        t.startSequence().thenWaitUntil(() -> t.assertTrue(worker.jobs.isCarrying(), "No stock picked up"))
          .thenExecute(() -> {
              member.profession = Profession.TRADER;
              worker.syncBand(k.band, member);
              t.assertTrue(job.active() && worker.jobs.isCarrying(), "Profession change cancelled the order");
          }).thenWaitUntil(() -> t.assertTrue(!job.active() && sink.countItem(Items.WHEAT)==8, job.status()))
          .thenExecute(() -> {
              t.assertTrue(source.countItem(Items.WHEAT)==1 && worker.mind.practice(HandMind.Skill.DELIVER)==1,
                      "No physical balance or no experience");
              k.close();
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow", batch="errand_delivery", timeoutTicks=400)
    public static void walksToRememberedGrainAndFindsAlternative(GameTestHelper t) {
        var k = new Kitchen(t, 42);
        var hand = k.worker(k.post);
        var first = k.post.east(4);
        var second = k.post.east(8);
        var old = k.box(first, ChestMode.INTAKE, 8);
        var other = k.box(second, ChestMode.INTAKE, 10);
        var sink = k.box(k.post.west(2), ChestMode.SORT_FOOD, 0);
        var job = hand.jobs.delivery;
        job.memory.scope(k.band.commander, k.level.dimension().location().toString());
        job.memory.witness(first, "WHEAT", 8, hand.getUUID(), k.level.getGameTime() - 24000);
        old.clearContent();
        k.level.addFreshEntity(hand);
        t.assertTrue(k.start(hand, 8) == Reason.NONE, "Delivery rejected");
        t.assertTrue(job.memory.at(first,"WHEAT").getInt("Quantity") == 8, "Remote stock leaked");
        t.succeedWhen(() -> {
            t.assertTrue(!job.active() && job.remaining() == 0, "No receipt " + job.status() + " at " + hand.position());
            t.assertTrue(job.memory.at(first, "WHEAT").getInt("Quantity") == 0, "Did not check stale source");
            t.assertTrue(other.countItem(Items.WHEAT) == 2 && sink.countItem(Items.WHEAT) == 8 && !hand.jobs.isCarrying(),
                    "Wrong physical balances");
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_lock", timeoutTicks=320)
    public static void lockedBoxDelegatedOnlyToHolder(GameTestHelper t) {
        var k = new Kitchen(t, 49);
        var hand = k.worker(k.post);
        var helper = k.worker(k.post.south());
        var source = k.post.east();
        var box = k.box(source, ChestMode.INTAKE, 4);
        var sink = k.box(k.post.east(6), ChestMode.SORT_FOOD, 0);
        var entity = k.level.getBlockEntity(source);
        var data = entity.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
        data.putString("Lock", "Grain");
        entity.loadWithComponents(data, NeoCivilCompat.REGISTRIES);
        helper.getInventory().setItem(0, NeoCivilCompat.named(new ItemStack(Items.PAPER), Component.literal("Grain")));
        k.level.addFreshEntity(hand);
        k.level.addFreshEntity(helper);
        t.assertTrue(k.start(hand, 4) == Reason.NONE && k.start(helper, 4) == Reason.RESERVED, "Double booked");
        hand.jobs.delivery.tick(k.level, hand, k.band);
        t.assertTrue(!hand.jobs.delivery.active() && helper.jobs.delivery.active() && box.countItem(Items.WHEAT) == 4,
                "No key handoff " + hand.jobs.delivery.status());
        t.succeedWhen(() -> {
            t.assertTrue(!helper.jobs.delivery.active() && helper.jobs.delivery.remaining() == 0
                    && sink.countItem(Items.WHEAT) == 4 && hand.jobs.delivery.remaining() == 0
                    && hand.jobs.delivery.memory.rating(helper.getUUID(), "Promises") == 1,
                    "Helper did not deliver/ack " + helper.jobs.delivery.status());
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_reload", timeoutTicks=330)
    public static void fullDestinationAndCargoReload(GameTestHelper t) {
        var k = new Kitchen(t, 55);
        var hand = k.worker(k.post);
        var source = k.box(k.post.east(), ChestMode.INTAKE, 3);
        var full = k.box(k.post.west(), ChestMode.SORT_FOOD, 0);
        for (int i = 0; i < full.getContainerSize(); i++) full.setItem(i, new ItemStack(Items.STONE, 64));
        var sink = k.box(k.post.east(8), ChestMode.SORT_FOOD, 0);
        t.assertTrue(k.start(hand, 3) == Reason.NONE, "Source rejected");
        hand.jobs.delivery.tick(k.level, hand, k.band);
        t.runAfterDelay(6, () -> {
            hand.jobs.delivery.tick(k.level, hand, k.band);
            t.assertTrue(hand.jobs.isCarrying() && source.isEmpty(), "Did not extract");
            var tag = new CompoundTag();
            hand.jobs.save(tag);
            hand.jobs.load(tag);
            t.assertTrue(k.start(hand, 3) == Reason.BAG_FULL, "Overwrote cargo");
            k.level.addFreshEntity(hand);
        });
        t.succeedWhen(() -> {
            t.assertTrue(!hand.jobs.delivery.active() && sink.countItem(Items.WHEAT) == 3
                    && full.countItem(Items.WHEAT) == 0 && source.isEmpty() && !hand.jobs.isCarrying(),
                    "Lost loaded cargo " + hand.jobs.delivery.status());
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_emergency", timeoutTicks=100)
    public static void fireDropsOnceAndRevocationCancels(GameTestHelper t) {
        var k = new Kitchen(t, 64);
        var hand = k.worker(k.post);
        var source = k.box(k.post.east(), ChestMode.INTAKE, 6);
        var sink = k.box(k.post.east(10), ChestMode.SORT_FOOD, 0);
        UUID admin = UUID.randomUUID();
        var job = hand.jobs.delivery;
        t.assertTrue(job.accept(k.level, hand, k.band, admin, Goods.WHEAT, 6) == Reason.DENIED, "Unauthorized order");
        k.band.playerMembers.add(admin);
        k.band.administrators.add(admin);
        t.assertTrue(job.accept(k.level, hand, k.band, admin, Goods.WHEAT, 6) == Reason.NONE, "Admin rejected");
        job.tick(k.level, hand, k.band);
        t.runAfterDelay(6, () -> {
            job.tick(k.level, hand, k.band);
            t.assertTrue(hand.jobs.isCarrying(), "Not carrying");
            hand.igniteForSeconds(2);
            job.escape(k.level, hand);
            job.escape(k.level, hand);
            k.band.administrators.clear();
            job.check(k.level, hand, k.band);
            int count = k.level.getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(3)).stream()
                    .map(ItemEntity::getItem).filter(i -> i.is(Items.WHEAT)).mapToInt(ItemStack::getCount).sum();
            t.assertTrue(!job.active() && !hand.jobs.isCarrying() && count == 6 && source.isEmpty() && sink.isEmpty(),
                    "Emergency loss/duplication " + count);
            k.band.playerMembers.remove(admin);
            k.close();
            t.succeed();
        });
    }
    /** Seeded server worlds. Only setup and the final balance audit know which barrel has grain. */
    private static final class Trial {
        final Kitchen k;
        final HandEntity worker, witness;
        final BlockPos primary, alternative, kitchen;
        final boolean empty, barrier, locked, helperKey;
        final int story;
        Container a, b, sink;
        boolean done;
        long began, elapsed;

        Trial(GameTestHelper t, int index, Random random) {
            k = new Kitchen(t, 24 + index * 17);
            worker = k.worker(k.post);
            witness = k.worker(k.post.north(2));
            primary = k.post.east(4 + random.nextInt(3));
            alternative = k.post.east(9 + random.nextInt(3));
            kitchen = k.post.west(2);
            empty = random.nextBoolean();
            barrier = random.nextInt(4) == 0;
            locked = random.nextBoolean();
            helperKey = random.nextBoolean();
            story = random.nextInt(3);
            k.level.addFreshEntity(worker);
            k.level.addFreshEntity(witness);
        }

        void prepare(GameTestHelper t) {
            done = false;
            worker.moveTo(k.post, 0, 0);
            witness.moveTo(k.post.north(2), 0, 0);
            worker.setNoAi(false);
            witness.setNoAi(true);
            a = k.box(primary, ChestMode.INTAKE, empty ? 0 : 4);
            b = k.box(alternative, ChestMode.INTAKE, 4);
            sink = k.box(kitchen, ChestMode.SORT_FOOD, 0);
            if (barrier) {
                for (var p : BlockPos.betweenClosed(primary.offset(-1,0,-1), primary.offset(1,2,1)))
                    if (!p.equals(primary)) k.level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            }
            if (locked) {
                var entity = k.level.getBlockEntity(primary);
                var tag = entity.saveWithoutMetadata(NeoCivilCompat.REGISTRIES);
                tag.putString("Lock", "Depot");
                entity.loadWithComponents(tag, NeoCivilCompat.REGISTRIES);
                (helperKey ? witness : worker).getInventory().setItem(0,
                        NeoCivilCompat.named(new ItemStack(Items.PAPER), Component.literal("Depot")));
            }
            if (story != 0) {
                var notes = witness.jobs.delivery.memory;
                notes.scope(k.band.commander, k.level.dimension().location().toString());
                notes.witness(story == 1 ? primary : alternative, "WHEAT", 4, witness.getUUID(), k.level.getGameTime() - 1200);
            }
            began = k.level.getGameTime();
            t.assertTrue(k.start(worker, 4) == Reason.NONE, "Could not start test order");
        }

        void update(GameTestHelper t) {
            if (done) return;
            boolean delegated = witness.jobs.delivery.active();
            witness.setNoAi(!delegated);
            if (delegated) worker.setNoAi(true);
            elapsed = k.level.getGameTime() - began;
            if (!worker.jobs.delivery.active() && !delegated) {
                worker.setNoAi(true);
                witness.setNoAi(true);
                t.assertTrue(worker.jobs.delivery.remaining() == 0 && sink.countItem(Items.WHEAT) == 4
                                && a.countItem(Items.WHEAT) + b.countItem(Items.WHEAT) == (empty ? 0 : 4)
                                && !worker.jobs.isCarrying() && !witness.jobs.isCarrying(),
                        "Bad balances " + worker.jobs.delivery.status() + " / " + witness.jobs.delivery.status());
                done = true;
            }
            t.assertTrue(elapsed < 440, "Stalled " + worker.jobs.delivery.status() + " at " + worker.position()
                    + " / " + witness.jobs.delivery.status());
        }

        void tally(long[] sums) {
            sums[0] += elapsed;
            for (var hand : List.of(worker, witness)) {
                var nbt = new CompoundTag();
                hand.jobs.save(nbt);
                var report = nbt.getCompound("Delivery");
                if (report.getLong("Started") < began) continue;
                sums[1] += report.getInt("Failures");
                sums[2] += report.getInt("Repeats");
                sums[3] += report.getLong("Recovery");
                sums[4] += report.getInt("Recoveries");
                sums[5] += report.getInt("Interventions");
                sums[6] += report.getInt("Decisions");
                sums[7] += report.getLong("DecisionNs");
            }
        }
    }

    private static void runSeries(GameTestHelper t, long seed, int passes) {
        Random random = new Random(seed);
        var lanes = new ArrayList<Trial>();
        for (int i = 0; i < 12; i++) lanes.add(new Trial(t, i, random));
        var cycle = new Object() {
            int completed;
            long next;
            boolean running;

            void advance() {
                if (!running) {
                    if (t.getLevel().getGameTime() < next) return;
                    for (var trial : lanes) trial.prepare(t);
                    running = true;
                }
                for (var trial : lanes) trial.update(t);
                if (!lanes.stream().allMatch(trial -> trial.done)) return;
                long[] totals = new long[8];
                for (var trial : lanes) trial.tally(totals);
                com.mojang.logging.LogUtils.getLogger().info(
                        "ERRAND_SERIES seed={} pass={} complete=12/12 ticks={} failures={} repeats={} recoveryTicks={} recoveries={} interventions={} decisions={} nanos={}",
                        seed, ++completed, totals[0], totals[1], totals[2], totals[3], totals[4], totals[5], totals[6], totals[7]);
                if (completed >= passes) {
                    lanes.forEach(trial -> trial.k.close());
                    t.succeed();
                    return;
                }
                // Keep the same workers and their memory. Let temporary access failures expire.
                next = t.getLevel().getGameTime() + 121;
                running = false;
            }
        };
        t.onEachTick(cycle::advance);
    }

    @GameTest(template="hand_meadow", batch="errand_series", timeoutTicks=1100)
    public static void seededDeliveryReplay(GameTestHelper t) {
        runSeries(t, 121603L, 2);
    }
    @GameTest(template="hand_meadow", batch="errand_requests", timeoutTicks=250)
    public static void dispatcherAndLocalModelValidation(GameTestHelper t) {
        var k = new Kitchen(t, 80);
        var hand = k.worker(k.post);
        var source = k.box(k.post.east(), ChestMode.INTAKE, 10);
        var sink = k.box(k.post.east(6), ChestMode.SORT_FOOD, 0);
        k.level.addFreshEntity(hand);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                new com.mojang.authlib.GameProfile(k.band.commander, "Dispatcher"));
        player.moveTo(k.post.west(2), 0, 0);
        String valid = "{\"action\":\"deliver\",\"item\":\"wheat\",\"target\":\"kitchen\",\"count\":8}";
        var expected = new ErrandCommand.Request(Goods.WHEAT, 8);
        t.assertTrue(expected.equals(ErrandCommand.parse("天黑前把8份小麦送到厨房"))
                        && expected.equals(ErrandCommand.modelRequest(valid))
                        && ErrandCommand.modelRequest(valid.replace("8", "65")) == null
                        && ErrandCommand.modelRequest(valid.replace("wheat", "diamond")) == null
                        && ErrandCommand.modelRequest(valid.replace("kitchen", "materials")) == null
                        && ErrandCommand.modelRequest(valid.replace("deliver", "cancel")) == null
                        && ErrandCommand.modelRequest(valid.replace("}", ",\"cmd\":\"op\"}")) == null
                        && ErrandCommand.parse("不要把8份小麦送到厨房") == null, "Request schema accepted an unsafe intent");
        k.level.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "ia errand 天黑前把8份小麦送到厨房");
        t.assertTrue(hand.jobs.delivery.active(), "Command did not reach hauler");
        t.succeedWhen(() -> {
            t.assertTrue(source.countItem(Items.WHEAT) == 2 && sink.countItem(Items.WHEAT) == 8
                    && !hand.jobs.delivery.active(), hand.jobs.delivery.status());
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_changed", timeoutTicks=360)
    public static void sourceEmptiedBetweenCheckAndTake(GameTestHelper t) {
        var k = new Kitchen(t, 89);
        var hand = k.worker(k.post);
        var first = k.box(k.post.east(), ChestMode.INTAKE, 3);
        var sink = k.box(k.post.west(2), ChestMode.SORT_FOOD, 0);
        var job = hand.jobs.delivery;
        t.assertTrue(k.start(hand, 3) == Reason.NONE, "Rejected order");
        job.tick(k.level, hand, k.band);
        first.clearContent();
        t.runAfterDelay(6, () -> {
            job.tick(k.level, hand, k.band);
            t.assertTrue(!hand.jobs.isCarrying() && job.status().contains("EMPTY") && job.remaining() == 3,
                    "Trusted stale verification");
            k.level.addFreshEntity(hand);
        });
        t.runAfterDelay(65, () -> {
            t.assertTrue(sink.isEmpty() && job.active(), "Phantom delivery");
            first.setItem(0, new ItemStack(Items.WHEAT, 3));
        });
        t.succeedWhen(() -> {
            t.assertTrue(first.isEmpty() && sink.countItem(Items.WHEAT) == 3 && !job.active(), job.status());
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_dark", timeoutTicks=100)
    public static void duskStopsUnsatisfiedOrders(GameTestHelper t) {
        try (var k = new Kitchen(t, 98)) {
            var hand = k.worker(k.post);
            k.box(k.post.east(), ChestMode.INTAKE, 0);
            var sink = k.box(k.post.west(), ChestMode.SORT_FOOD, 0);
            t.assertTrue(k.start(hand, 1) == Reason.NONE, "Unknown stock must be inspected");
            var job = hand.jobs.delivery;
            job.tick(k.level, hand, k.band);
            k.level.setDayTime(12000);
            job.tick(k.level, hand, k.band);
            t.assertTrue(!job.active() && job.remaining() == 1 && sink.isEmpty() && job.status().contains("TIMEOUT")
                    && k.start(hand, 1) == Reason.TIMEOUT, "Deadline ignored");
            k.level.setDayTime(2000);
        }
        t.succeed();
    }
    @GameTest(template="hand_meadow", batch="errand_route", timeoutTicks=360)
    public static void blockedRouteReopensAndWitnessCanBeWrong(GameTestHelper t) {
        var k = new Kitchen(t, 112);
        var hand = k.worker(k.post);
        var pos = k.post.east(7);
        var depot = k.box(pos, ChestMode.INTAKE, 4);
        var sink = k.box(k.post.west(2), ChestMode.SORT_FOOD, 0);
        var memory = hand.jobs.delivery.memory;
        memory.scope(k.band.commander, k.level.dimension().location().toString());
        var sender = UUID.randomUUID();
        var news = new ErrandMemory();
        var now = k.level.getGameTime();
        var spare = k.post.north(2);
        news.witness(spare, "WHEAT", 4, sender, now - 500);
        t.assertTrue(memory.hear(spare, "WHEAT", sender, news.at(spare, "WHEAT"), now), "Did not hear witness");
        memory.witness(spare, "WHEAT", 0, hand.getUUID(), now);
        t.assertTrue(!memory.hear(spare, "WHEAT", sender, news.at(spare, "WHEAT"), now)
                && memory.rating(sender, "News") < 0 && memory.rating(sender, "Directions") > 0
                && memory.rating(sender, "Promises") == 0, "Bad stock report poisoned unrelated skills");
        for (var p : BlockPos.betweenClosed(pos.offset(-1,0,-1), pos.offset(1,2,1)))
            if (!p.equals(pos)) k.level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
        k.level.addFreshEntity(hand);
        t.assertTrue(k.start(hand, 4) == Reason.NONE, "Route rejected before inspection");
        t.runAfterDelay(65, () -> {
            t.assertTrue(depot.countItem(Items.WHEAT) == 4 && sink.isEmpty()
                    && memory.deferred(pos, "WHEAT", k.level.getGameTime()), "Wall not respected");
            k.level.setBlockAndUpdate(pos.west(), Blocks.AIR.defaultBlockState());
            k.level.setBlockAndUpdate(pos.west().above(), Blocks.AIR.defaultBlockState());
        });
        t.succeedWhen(() -> {
            t.assertTrue(!hand.jobs.delivery.active() && sink.countItem(Items.WHEAT) == 4 && depot.isEmpty(),
                    hand.jobs.delivery.status() + " at " + hand.position() + " source " + pos
                    + " access " + k.level.getBlockState(pos.west()) + " path " + HandStorage.approach(k.level, hand, pos));
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_home", timeoutTicks=240)
    public static void idleHaulerReturnsHomeAtNight(GameTestHelper t) {
        var k = new Kitchen(t, 119);
        var hand = k.worker(k.post);
        var foot = k.post.east(9);
        var bed = Blocks.WHITE_BED.defaultBlockState()
                .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT)
                .setValue(net.minecraft.world.level.block.BedBlock.FACING,
                net.minecraft.core.Direction.EAST);
        k.level.setBlock(foot, bed, 18);
        k.level.setBlock(foot.east(), bed.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD), 18);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(k.level,
                new com.mojang.authlib.GameProfile(k.band.commander, "Housing"));
        player.moveTo(foot.west(2), -90, 25);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                net.minecraft.world.phys.Vec3.atCenterOf(foot));
        k.level.addFreshEntity(hand);
        t.assertTrue(ErrandCommand.issue(player, "住所") == 1 && k.band.hands.get(hand.getUUID()).quarters != null,
                "Bed not assigned, pick " + player.pick(5, 1, false).getLocation() + ", foot " + foot
                        + " state " + k.level.getBlockState(foot) + " sight=" + player.hasLineOfSight(hand));
        k.level.setDayTime(15000);
        t.succeedWhen(() -> {
            t.assertTrue(hand.blockPosition().closerThan(foot.east(), 3), "Did not return to quarters " + hand.position());
            k.level.setDayTime(2000);
            k.close();
        });
    }
    @GameTest(template="hand_meadow", batch="errand_holdout", timeoutTicks=480)
    public static void unseenDeliveryLayouts(GameTestHelper t) {
        runSeries(t, 9473161L, 1);
    }
    @GameTest(template="hand_meadow", batch="errand_meal", timeoutTicks=320)
    public static void pausesForMealAndResumesSameOrder(GameTestHelper t) {
        var k = new Kitchen(t, 126);
        var hand = k.worker(k.post);
        var source = k.box(k.post.east(), ChestMode.INTAKE, 6);
        var sink = k.box(k.post.east(8), ChestMode.SORT_FOOD, 0);
        t.assertTrue(k.start(hand, 6) == Reason.NONE, "Cannot start delivery");
        hand.jobs.delivery.tick(k.level, hand, k.band);
        t.runAfterDelay(6, () -> {
            hand.jobs.delivery.tick(k.level, hand, k.band);
            t.assertTrue(hand.jobs.isCarrying(), "No cargo before meal");
            hand.provisions.setItem(0, new ItemStack(Items.BREAD));
            hand.setHunger(92);
            k.level.addFreshEntity(hand);
        });
        t.succeedWhen(() -> {
            t.assertTrue(hand.provisions.isEmpty() && hand.hunger() < 80 && sink.countItem(Items.WHEAT) == 6
                    && source.isEmpty() && hand.jobs.delivery.remaining() == 0 && !hand.jobs.isCarrying(),
                    "Failed to eat or resume " + hand.hunger() + " / " + hand.jobs.delivery.status());
            k.close();
        });
    }

    @GameTest(template="hand_meadow", batch="errand_impossible", timeoutTicks=680)
    public static void noSupplyStopsWithReason(GameTestHelper t) {
        var k = new Kitchen(t, 135);
        var hand = k.worker(k.post);
        k.box(k.post.east(), ChestMode.INTAKE, 0);
        var sink = k.box(k.post.west(), ChestMode.SORT_FOOD, 0);
        k.level.addFreshEntity(hand);
        t.assertTrue(k.start(hand, 1) == Reason.NONE, "Skipped inspection");
        t.runAfterDelay(615, () -> {
            var nbt = new CompoundTag();
            hand.jobs.save(nbt);
            var report = nbt.getCompound("Delivery");
            t.assertTrue(!hand.jobs.delivery.active() && report.getString("Reason").equals("EMPTY")
                    && report.getInt("Failures") <= 3 && sink.isEmpty() && !hand.jobs.isCarrying(),
                    "Unbounded retry or missing failure reason " + report);
            k.close();
            t.succeed();
        });
    }
}
