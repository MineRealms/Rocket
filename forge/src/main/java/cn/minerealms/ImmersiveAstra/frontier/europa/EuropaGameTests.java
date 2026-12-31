package cn.minerealms.ImmersiveAstra.frontier.europa;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class EuropaGameTests {
    @GameTest(template = "drift_empty", batch = "europa_generation", timeoutTicks = 240)
    public static void europaGeneratesOceanAndDryColony(GameTestHelper test) {
        var level = test.getLevel().getServer().getLevel(Europa.DIMENSION);
        test.assertTrue(level != null, "Europa did not load");
        var search = new BlockPos(128, 0, 128);
        int wet = 0;
        for (int y = -36; y <= 46; y += 4)
            if (level.getFluidState(search.atY(y)).is(FluidTags.WATER)) wet++;
        test.assertTrue(wet >= 18 && level.getBlockState(search.atY(54)).isSolid(),
                "The Europa terrain did not generate a deep sea below solid ice. Water samples: " + wet);
        int plants = 0;
        for (var pos : BlockPos.betweenClosed(search.offset(-8, Europa.SEAFLOOR_PLANTS_Y, -8),
                search.offset(8, Europa.SEAFLOOR_PLANTS_Y, 8))) {
            var block = level.getBlockState(pos);
            if (block.is(Blocks.SEAGRASS) || block.is(Blocks.TALL_SEAGRASS) || block.is(Blocks.KELP_PLANT)) plants++;
        }
        test.assertTrue(plants >= 5, "Europa's newly generated seafloor had no meaningful plant cover. Plants: " + plants);
        test.assertTrue(SpaceEnvironment.climateState(level, search.atY(0), Blocks.WATER.defaultBlockState()).is(Blocks.WATER),
                "The planetary freeze rules turned subsurface seawater to ice");
        var found = level.findNearestMapStructure(Europa.COLONY, search, 30, false);
        test.assertTrue(found != null, "The seafloor colony could not be located");
        var start = level.getChunkAt(found).getAllStarts().values().stream()
                .filter(entry -> entry.isValid() && entry.getPieces().stream().anyMatch(piece ->
                        piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece))
                .findFirst().orElse(null);
        test.assertTrue(start != null, "The located colony had no structure pieces");
        var bounds = start.getBoundingBox();
        for (int x = bounds.minX() >> 4; x <= bounds.maxX() >> 4; x++)
            for (int z = bounds.minZ() >> 4; z <= bounds.maxZ() >> 4; z++)
                level.getChunk(x, z);
        var area = AABB.of(bounds);
        var center = bounds.getCenter();
        test.assertTrue(level.getBlockState(center.atY(bounds.minY() - 1)).isSolid(),
                "The seafloor colony was suspended above the bed at Y " + bounds.minY());
        int air = 0, glass = 0;
        for (var pos : BlockPos.betweenClosed(new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ()),
                new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ()))) {
            var state = level.getBlockState(pos);
            if (state.isAir()) air++;
            if (state.is(Europa.GLASS.get())) glass++;
        }
        test.assertTrue(air >= 1000 && glass >= 250, "The seafloor colony flooded or did not generate its tunnel network. "
                + "Air: " + air + ", glass: " + glass + ", center: " + center);
        test.succeedWhen(() -> {
            var inhabitants = level.getEntitiesOfClass(EuropaResident.class, area);
            test.assertTrue(inhabitants.stream().filter(mob -> mob.getType() == Europa.LEADER.get()).count() == 1
                            && inhabitants.size() >= 7,
                    "The seafloor colony had the wrong resident population: " + inhabitants.size());
            test.assertTrue(inhabitants.stream().allMatch(mob -> Europa.dryHabitat(level, BlockPos.containing(mob.getEyePosition()))),
                    "A naturally placed medusan was outside the breathable base");
        });
    }

    @GameTest(template = "drift_empty", batch = "europa_succession", timeoutTicks = 135)
    public static void europaLeaderDropsBarrierAndLeavesOfficeVacant(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var pos = new BlockPos(5, 3, 5);
        var post = test.absolutePos(pos);
        test.setBlock(pos, Civilization.HOOFPRINTS.get());
        var leader = test.spawn(Europa.LEADER.get(), pos.east());
        leader.restrictTo(post, 6);
        var local = test.spawn(Europa.RESIDENT.get(), pos.south());
        local.restrictTo(post, 6);
        test.assertTrue(local.getOffers().stream().anyMatch(offer -> offer.getResult().is(Items.LODESTONE))
                && local.getOffers().stream().anyMatch(offer -> offer.getResult().is(Europa.PEARL.get())),
                "The medusan trader lacked its local goods");
        test.startSequence().thenWaitUntil(() -> test.assertTrue(leader.hasCustomName(), "Leader was not recognized"))
                .thenExecute(() -> leader.hurt(level.damageSources().genericKill(), 1000))
                .thenWaitUntil(() -> test.assertTrue(!level.getEntitiesOfClass(ItemEntity.class,
                        leader.getBoundingBox().inflate(3), item -> item.getItem().is(Europa.BARRIER.get())).isEmpty(),
                        "The leader did not drop the barrier"))
                .thenExecute(() -> {
                    var rival = test.spawn(Europa.LEADER.get(), pos.west());
                    rival.restrictTo(post, 6);
                    test.runAfterDelay(35, () -> {
                        test.assertTrue(!rival.hasCustomName() && !local.hasCustomName(), "A medusan inherited the office");
                        test.succeed();
                    });
                });
    }

    @GameTest(template = "drift_empty", batch = "europa_barrier", timeoutTicks = 195)
    public static void gravityBarrierInterceptsEntitiesAndExpires(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        // The barrier finds its targets through the entity lookup, which a freshly loaded chunk does not serve yet.
        test.startSequence().thenWaitUntil(() -> {
            for (int x : new int[]{5, 9}) test.assertTrue(level.isPositionEntityTicking(test.absolutePos(new BlockPos(x, 3, 5))),
                    "The barrier range is not ticking");
        }).thenExecute(() -> raiseBarrier(test, level));
    }

    private static void raiseBarrier(GameTestHelper test, net.minecraft.server.level.ServerLevel level) {
        var pos = new BlockPos(5, 3, 5);
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "EuropaBarrierTest"));
        owner.setGameMode(GameType.SURVIVAL);
        owner.setPos(Vec3.atBottomCenterOf(test.absolutePos(pos)));
        var item = Europa.BARRIER.get();
        owner.setItemInHand(InteractionHand.MAIN_HAND, item.getDefaultInstance());
        test.assertTrue(item.use(level, owner, InteractionHand.MAIN_HAND).getResult().consumesAction()
                && GravityBarrier.active(owner), "The barrier failed to activate");
        test.assertTrue(MinecraftForge.EVENT_BUS.post(new LivingAttackEvent(owner, level.damageSources().magic(), 8)),
                "The magic hit was not intercepted");
        var poison = new MobEffectEvent.Applicable(owner, new MobEffectInstance(MobEffects.POISON, 80));
        MinecraftForge.EVENT_BUS.post(poison);
        test.assertTrue(poison.getResult() == Event.Result.DENY, "The poison effect passed through the barrier");
        var arrow = new Arrow(level, owner.getX() + 4, owner.getY() + 1, owner.getZ());
        arrow.setDeltaMovement(-3, 0, 0);
        level.addFreshEntity(arrow);
        var mob = test.spawnWithNoFreeWill(EntityType.ZOMBIE, pos.south());
        var initial = mob.distanceToSqr(owner);
        GravityBarrier.repel(owner);
        test.assertTrue(arrow.isRemoved() && mob.distanceToSqr(owner) > initial,
                "The barrier let the incoming projectile or approaching zombie through");
        test.runAfterDelay(GravityBarrier.DURATION + 2, () -> {
            test.assertTrue(!GravityBarrier.active(owner)
                    && !item.use(level, owner, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                    "The barrier did not expire or could be activated before the one-minute cooldown");
            test.succeed();
        });
    }

    @GameTest(template = "drift_empty", batch = "europa_fauna", timeoutTicks = 105)
    public static void europaSeaFaunaDryOutAndDropTheirResources(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var krill = test.spawnWithNoFreeWill(Europa.KRILL.get(), new BlockPos(4, 3, 5));
        var jelly = test.spawnWithNoFreeWill(Europa.JELLY.get(), new BlockPos(10, 3, 5));
        jelly.setBellWidth(4);
        test.assertTrue(krill.getBbWidth() == 3 && jelly.getBbWidth() == 4 && jelly.getBbHeight() == 2,
                "Europa fauna did not receive their full collision dimensions");
        test.startSequence().thenWaitUntil(() -> test.assertTrue(krill.getHealth() < krill.getMaxHealth()
                && jelly.getHealth() < jelly.getMaxHealth(), "The sea fauna could survive indefinitely on land"))
                .thenExecute(() -> {
                    krill.hurt(level.damageSources().genericKill(), 1000);
                    jelly.hurt(level.damageSources().genericKill(), 1000);
                })
                .thenWaitUntil(() -> {
                    var drops = level.getEntitiesOfClass(ItemEntity.class, krill.getBoundingBox().inflate(12));
                    test.assertTrue(drops.stream().anyMatch(drop -> drop.getItem().is(BioResources.FAT.get()))
                            && drops.stream().anyMatch(drop -> drop.getItem().is(Europa.GEL.get())),
                            "The krill or jellyfish missed its specified loot");
                }).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "europa_gel")
    public static void magicGelSummonsLightningAndPoison(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var item = Europa.GEL.get();
        var storm = test.makeMockSurvivalPlayer();
        var poison = test.makeMockSurvivalPlayer();
        var pos = test.absolutePos(new BlockPos(5, 5, 5));
        storm.setPos(Vec3.atBottomCenterOf(pos));
        poison.setPos(Vec3.atBottomCenterOf(pos.east()));
        poison.setShiftKeyDown(true);
        storm.setXRot(70);
        poison.setXRot(70);
        storm.setItemInHand(InteractionHand.MAIN_HAND, item.getDefaultInstance());
        poison.setItemInHand(InteractionHand.MAIN_HAND, item.getDefaultInstance());
        item.use(level, storm, InteractionHand.MAIN_HAND);
        item.use(level, poison, InteractionHand.MAIN_HAND);
        var search = new AABB(pos).inflate(22);
        test.assertTrue(storm.getMainHandItem().isEmpty() && poison.getMainHandItem().isEmpty()
                && !level.getEntitiesOfClass(LightningBolt.class, search).isEmpty()
                && !level.getEntitiesOfClass(AreaEffectCloud.class, search).isEmpty(), "A gel mode failed");
        test.succeed();
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(13, 2, 12)))
            test.setBlock(pos, Blocks.STONE);
    }
}
