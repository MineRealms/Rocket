package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentGameTests {
    @GameTest(template = "drift_empty")
    public static void onlyWitnessedActionsInAnAlienClaimAlert(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var porter = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        porter.restrictTo(post, 10);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StationVisitor"));
        player.setGameMode(GameType.SURVIVAL);
        var box = post.offset(2, 0, 2);
        level.setBlockAndUpdate(box, Blocks.CHEST.defaultBlockState());
        var neighbor = post.offset(7, 0, 0);
        player.setPos(neighbor.getX() + .5, neighbor.getY(), neighbor.getZ() + .5);
        level.setBlockAndUpdate(neighbor, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(player.gameMode.destroyBlock(neighbor) && !porter.residentBehavior().wantsToDefend(player),
                "An action outside the selected claim was treated as trespass");

        var hidden = post.offset(2, -2, 2);
        player.setPos(hidden.getX() + .5, hidden.getY() - .7, hidden.getZ() + .5);
        level.setBlockAndUpdate(hidden, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(player.gameMode.destroyBlock(hidden), "An unwitnessed mining attempt was blocked");
        test.assertTrue(!porter.residentBehavior().wantsToDefend(player), "The resident recorded an unseen trespasser");

        player.setPos(box.getX() + .5, box.getY(), box.getZ() - .5);
        var click = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, box, hit(box));
        AlienTerritory.openBox(click);
        test.assertTrue(click.isCanceled() && porter.residentBehavior().wantsToDefend(player),
                "A resident failed to register a witnessed chest opening");
        AlienSettlementLaw.died(new LivingDeathEvent(player, level.damageSources().generic()));
        var event = new BlockEvent.BreakEvent(level, box, level.getBlockState(box), player);
        AlienTerritory.startMining(box);
        AlienTerritory.miningAboutToComplete(event);
        AlienTerritory.finishMining(box, false);
        test.assertTrue(!porter.residentBehavior().wantsToDefend(player), "An interrupted break registered a trespass");
        test.assertTrue(player.gameMode.destroyBlock(box) && level.isEmptyBlock(box)
                && porter.residentBehavior().wantsToDefend(player),
                "A completed break did not register a trespass");

        var placed = post.offset(2, 0, 1);
        var snapshot = BlockSnapshot.create(level.dimension(), level, placed);
        level.setBlockAndUpdate(placed, Blocks.OAK_PLANKS.defaultBlockState());
        var place = new BlockEvent.EntityPlaceEvent(snapshot, Blocks.AIR.defaultBlockState(), player);
        AlienTerritory.placeBlock(place);
        test.assertTrue(place.isCanceled(), "Witnessed placement in the claim succeeded");
        for (var bucket : new ItemStack[]{ new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.LAVA_BUCKET) }) {
            var pour = new FillBucketEvent(player, bucket, level, hit(placed));
            AlienTerritory.bucket(pour);
            test.assertTrue(pour.isCanceled(), "Witnessed pouring in the claim succeeded");
        }
        level.removeBlock(placed, false);
        var farm = post.offset(1, 0, 1);
        level.setBlockAndUpdate(farm, Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(farm.above(), Blocks.WHEAT.defaultBlockState());
        var trample = new BlockEvent.FarmlandTrampleEvent(level, farm, level.getBlockState(farm), 2, player);
        AlienTerritory.trample(trample);
        test.assertTrue(trample.isCanceled() && player.gameMode.destroyBlock(farm.above()),
                "Farmland protection and completed crop mining did not use their respective rules");

        porter.discard();
        var moon = test.spawn(LunarVillage.VILLAGER.get(), new BlockPos(6, 3, 5));
        moon.restrictTo(post, 10);
        level.setBlockAndUpdate(box, Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(moon.hasLineOfSight(player) && moon.residentBehavior().claim(level).contains(box),
                "The lunar fixture requires sight and a valid claim");
        test.assertTrue(player.gameMode.destroyBlock(box) && moon.residentBehavior().wantsToDefend(player),
                "A lunar villager failed to enforce territory");
        moon.discard();
        level.removeBlock(post, false);
        var unassigned = test.spawn(Civilization.PORTER.get(), new BlockPos(6, 3, 5));
        unassigned.restrictTo(post, 10);
        test.assertTrue(!AlienTerritory.witnessed(player, box), "A loose NPC claimed the player's storage without a site or bed");
        unassigned.discard();
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "alien_succession")
    public static void sameSpeciesSuccessionAndWarrantStayInTheOriginalDistrict(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        var otherPost = post.south(8);
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(otherPost, Civilization.PUMP.get().defaultBlockState());
        var leader = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 4));
        var successor = test.spawn(Civilization.ENGINEER.get(), new BlockPos(7, 3, 4));
        var distant = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 12));
        var visitor = spawn(test, "interstellar_banker", new BlockPos(4, 3, 5));
        leader.restrictTo(post, 9);
        successor.restrictTo(post, 9);
        distant.restrictTo(otherPost, 9);
        visitor.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = leader.residentBehavior().district(level);
        law.tickResident(district, leader);
        law.tickResident(district, successor);
        var killer = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "LeaderAttacker"));
        killer.setPos(Vec3.atBottomCenterOf(post.east()));
        test.assertTrue(leader.hasCustomName() && !successor.hasCustomName(), "The settlement did not elect one leader");
        successor.setCustomName(Component.literal("Engineer"));
        leader.hurt(level.damageSources().playerAttack(killer), 100);
        test.assertTrue(law.wantedUntil(district, killer.getUUID()) == Long.MAX_VALUE
                && successor.residentBehavior().wantsToDefend(killer) && !distant.residentBehavior().wantsToDefend(killer),
                "The leader's death did not establish a shared, local warrant");
        test.assertTrue(successor.getCustomName().getString().equals("Engineer") && !visitor.hasCustomName(),
                "The succession replaced a name or appointed a visiting banker");
        killer.setPos(Vec3.atBottomCenterOf(otherPost.south()));
        test.assertTrue(!successor.residentBehavior().wantsToDefend(killer)
                && !distant.residentBehavior().wantsToDefend(killer), "The warrant followed the player into another claim");
        killer.setPos(Vec3.atBottomCenterOf(post.east()));
        AlienSettlementLaw.died(new LivingDeathEvent(killer, level.damageSources().generic()));
        test.assertTrue(!successor.residentBehavior().wantsToDefend(killer), "The dead player's warrant survived");
        successor.setCustomName(null);
        law.tickResident(district, successor);
        var restored = AlienSettlementLaw.load(law.save(new CompoundTag()));
        restored.tickResident(district, successor);
        test.assertTrue(successor.hasCustomName() && !distant.hasCustomName(),
                "The same-species successor lost the title across a reload");
        var legacy = law.save(new CompoundTag());
        for (Tag tag : legacy.getList("Districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            if (entry.hasUUID("Leader") && successor.getUUID().equals(entry.getUUID("Leader"))) makeLegacyVacancy(entry);
        }
        successor.setCustomName(null);
        var migrated = AlienSettlementLaw.load(legacy);
        migrated.tickResident(district, visitor);
        migrated.tickResident(district, successor);
        test.assertTrue(successor.hasCustomName() && !visitor.hasCustomName(),
                "A legacy Martian vacancy was not restored for local residents");
        successor.hurt(level.damageSources().playerAttack(killer), 100);
        test.assertTrue(law.wantedUntil(district, killer.getUUID()) == Long.MAX_VALUE,
                "A successor in the same settlement did not trigger the leader's warrant");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "fungal_succession")
    public static void fungusInheritsTheKingsOfficeAndRepairsTheOldFungalVacancy(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var king = spawn(test, "proxima_fungal_king", new BlockPos(5, 3, 4));
        var guard = spawn(test, "proxima_fungal_guard", new BlockPos(7, 3, 4));
        king.restrictTo(post, 9);
        guard.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = ResidentBehavior.of(king).district(level);
        law.tickResident(district, king);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FungalSuccessionTester"));
        player.setPos(Vec3.atBottomCenterOf(post.east()));
        king.hurt(level.damageSources().playerAttack(player), 200);
        test.assertTrue(guard.hasCustomName() && guard.getType() != king.getType() && guard.getMaxHealth() < king.getMaxHealth()
                        && law.wantedUntil(district, player.getUUID()) == Long.MAX_VALUE,
                "The fungal heir failed to gain the office, copied boss stats, or lost the territorial warrant");
        var legacy = law.save(new CompoundTag());
        for (Tag tag : legacy.getList("Districts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) tag;
            if (entry.hasUUID("Leader") && guard.getUUID().equals(entry.getUUID("Leader"))) makeLegacyVacancy(entry);
        }
        guard.setCustomName(null);
        AlienSettlementLaw.load(legacy).tickResident(district, guard);
        test.assertTrue(guard.hasCustomName(), "A saved fungal vacancy did not reopen for its known native species");
        test.succeed();
    }

    private static void makeLegacyVacancy(CompoundTag entry) {
        entry.remove("Leader");
        entry.remove("LeaderSpecies");
        entry.remove("SuccessionRecorded");
        entry.putString("Vacancy", "CLOSED");
    }

    @GameTest(template = "drift_empty", batch = "ant_inheritance")
    public static void onlyAnAntInheritsTheQueensSettlement(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 4));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var queen = spawn(test, "proxima_ant_queen", new BlockPos(5, 3, 4));
        var scout = spawn(test, "proxima_ant_scout", new BlockPos(7, 3, 4));
        var neighbor = spawn(test, "proxima_grove_tender", new BlockPos(4, 3, 5));
        for (var member : new PathfinderMob[]{queen, scout, neighbor}) member.restrictTo(post, 9);
        var law = AlienSettlementLaw.get(level);
        var district = ResidentBehavior.of(queen).district(level);
        test.assertTrue(district.equals(ResidentBehavior.of(neighbor).district(level)),
                "The non-ant candidate must share the claim to exercise the species restriction");
        law.tickResident(district, queen);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "AntSuccessionTester"));
        player.setPos(Vec3.atBottomCenterOf(post.east()));
        queen.hurt(level.damageSources().playerAttack(player), 200);
        test.assertTrue(scout.hasCustomName() && !neighbor.hasCustomName(), "A non-ant was allowed to inherit the queen's title");
        scout.hurt(level.damageSources().playerAttack(player), 200);
        law.tickResident(district, neighbor);
        var restored = AlienSettlementLaw.load(law.save(new CompoundTag()));
        restored.tickResident(district, neighbor);
        test.assertTrue(!neighbor.hasCustomName(), "A non-ant took the vacant title when the colony temporarily had no heirs");
        var grower = spawn(test, "proxima_ant_grower", new BlockPos(6, 3, 6));
        grower.restrictTo(post, 9);
        restored.tickResident(district, grower);
        test.assertTrue(grower.hasCustomName(), "A later ant resident did not fill its colony's vacant title");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "alien_bow", timeoutTicks = 120)
    public static void armedResidentShootsUpwardWithoutDiscardingMeleeWeapon(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var resident = test.spawn(Civilization.PORTER.get(), new BlockPos(5, 3, 5));
        resident.restrictTo(post, 9);
        resident.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var behavior = resident.residentBehavior();
        behavior.inventory().setItem(0, new ItemStack(Items.BOW));
        resident.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        var target = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "RaisedTrespasser"));
        target.setPos(Vec3.atBottomCenterOf(post.offset(4, 6, 0)));
        target.setNoGravity(true);
        level.addNewPlayer(target);
        AlienSettlementLaw.report(behavior.district(level), target);
        test.assertTrue(behavior.wantsToDefend(target), "A wanted player became safe by pillaring above the local territory");
        test.succeedWhen(() -> {
            var shots = level.getEntitiesOfClass(AbstractArrow.class, resident.getBoundingBox().inflate(9),
                    arrow -> arrow.getOwner() == resident && arrow.getDeltaMovement().y > 0);
            test.assertTrue(!shots.isEmpty() && behavior.inventory().countItem(Items.ARROW) == 2
                    && resident.getMainHandItem().is(Items.IRON_SWORD), "The resident did not shoot upward with its supplied bow");
            target.discard();
        });
    }

    @GameTest(template = "drift_empty", batch = "alien_raised_enemy", timeoutTicks = 180)
    public static void unarmedResidentApproachesAndDigsBeneathRaisedMonster(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(4, 3, 5));
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var defender = test.spawn(Civilization.PORTER.get(), new BlockPos(4, 3, 5));
        defender.restrictTo(post, 4);
        var pillar = post.east(3);
        for (int y = 0; y < 6; y++) level.setBlockAndUpdate(pillar.above(y), Blocks.DIRT.defaultBlockState());
        var monster = test.spawn(EntityType.ZOMBIE, new BlockPos(7, 9, 5));
        monster.setNoAi(true);
        test.startSequence().thenWaitUntil(() -> {
            for (int y = 0; y < 6; y++) test.assertTrue(level.isEmptyBlock(pillar.above(y)),
                    "The resident left part of the isolated pillar suspended at height " + y);
            test.assertTrue(defender.getTarget() == monster, "The resident lost track of the monster during the dismantling");
        }).thenExecute(() -> monster.setNoAi(false))
                .thenWaitUntil(() -> test.assertTrue(monster.getLastHurtByMob() == defender,
                        "The unarmed resident failed to land a melee hit after taking down the perch"))
                .thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_cover", timeoutTicks = 150)
    public static void residentCanDigThroughCoverAfterAnAlarm(GameTestHelper test) {
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5)).atY(level.getMaxBuildHeight() - 15);
        for (var floor : BlockPos.betweenClosed(post.offset(-1, -1, -1), post.offset(5, -1, 1)))
            level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var wall = post.east(2);
        for (int height = 0; height < 4; height++) {
            for (int side = -1; side <= 1; side++)
                level.setBlockAndUpdate(wall.offset(0, height, side), Blocks.OAK_PLANKS.defaultBlockState());
        }
        level.setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var resident = Civilization.PORTER.get().create(level);
        resident.setPos(Vec3.atBottomCenterOf(post.east()));
        resident.restrictTo(post, 9);
        level.addFreshEntity(resident);
        var target = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "BlockedTrespasser"));
        target.setPos(Vec3.atBottomCenterOf(post.east(4)));
        level.addNewPlayer(target);
        var district = resident.residentBehavior().district(level);
        test.assertTrue(district != null && !resident.hasLineOfSight(target), "The test corridor must block line of sight");
        AlienSettlementLaw.report(district, target);
        test.succeedWhen(() -> {
            test.assertTrue(level.isEmptyBlock(wall.above()), "The resident never removed the cover in its path");
            target.discard();
        });
    }

    @GameTest(template = "drift_empty", timeoutTicks = 260)
    public static void marsNeighborsShareSupplies(GameTestHelper test) {
        floor(test);
        var level = test.getLevel();
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        level.setBlockAndUpdate(post, Civilization.PUMP.get().defaultBlockState());
        var supplies = post.offset(2, 0, 1);
        level.setBlockAndUpdate(supplies, Blocks.BARREL.defaultBlockState());
        var box = (Container) level.getBlockEntity(supplies);
        box.setItem(0, new ItemStack(Items.IRON_SWORD));
        box.setItem(1, new ItemStack(Items.IRON_CHESTPLATE));
        box.setItem(2, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        var engineer = test.spawn(Civilization.ENGINEER.get(), new BlockPos(6, 3, 6));
        engineer.restrictTo(post, 8);
        var guild = spawn(test, "mars_city_grower", new BlockPos(7, 3, 5));
        guild.restrictTo(post, 8);
        guild.setNoAi(true);
        guild.setHealth(8);
        var mercury = spawn(test, "mercury_solar_clerk", new BlockPos(4, 3, 6));
        mercury.restrictTo(post, 8);
        mercury.setNoAi(true);
        mercury.setHealth(10);
        var behavior = engineer.residentBehavior();
        behavior.inventory().addItem(new ItemStack(Items.BREAD, 1));
        test.succeedWhen(() -> {
            test.assertTrue(guild.getHealth() > 8, "An engineer did not treat their injured Martian guild neighbor");
            test.assertTrue(mercury.getHealth() == 10, "A Martian gave organic medicine to an unrelated Mercury machine");
            test.assertTrue(engineer.getMainHandItem().is(Items.IRON_SWORD)
                    && engineer.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE),
                    "The engineer did not arm and equip from their own store");
            test.assertTrue(box.getItem(2).is(Items.ENCHANTED_GOLDEN_APPLE), "The engineer used an enchanted golden apple");
        });
    }

    @GameTest(template = "drift_empty", batch = "ant_aid", timeoutTicks = 150)
    public static void antsCanTreatInjuredNestmates(GameTestHelper test) {
        floor(test);
        var post = test.absolutePos(new BlockPos(5, 3, 5));
        test.getLevel().setBlockAndUpdate(post, Civilization.HOOFPRINTS.get().defaultBlockState());
        var nurse = spawn(test, "proxima_ant_grower", new BlockPos(5, 3, 5));
        var patient = spawn(test, "proxima_ant_scout", new BlockPos(7, 3, 5));
        nurse.restrictTo(post, 8);
        patient.restrictTo(post, 8);
        patient.setNoAi(true);
        patient.setHealth(5);
        var supplies = ResidentBehavior.of(nurse).inventory();
        supplies.addItem(PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.succeedWhen(() -> test.assertTrue(patient.getHealth() == 9 && supplies.countItem(Items.POTION) == 0,
                "An ant did not give its injured nestmate a healing potion"));
    }

    private static PathfinderMob spawn(GameTestHelper test, String id, BlockPos relative) {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID, id));
        return (PathfinderMob) test.spawn(type, relative);
    }

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false);
    }

    private static void floor(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(13, 2, 12)))
            test.setBlock(pos, Blocks.STONE);
    }
}
