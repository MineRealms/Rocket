package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.NpcFormation;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentFormationTests {
    private static final BlockPos POST = new BlockPos(3, 3, 5);

    private static PathfinderMob resident(GameTestHelper test, String name, BlockPos pos) {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.fromNamespaceAndPath(IA.MODID, name));
        var mob = (PathfinderMob)test.spawn(type, pos);
        mob.restrictTo(test.absolutePos(POST), 14);
        mob.setYRot(-90);
        mob.setYHeadRot(-90);
        mob.setXRot(0);
        mob.setOnGround(true);
        return mob;
    }

    private static Zombie threat(GameTestHelper test) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 1), new BlockPos(13, 2, 11)))
            test.setBlock(pos, Blocks.STONE);
        var zombie = test.spawn(EntityType.ZOMBIE, POST.east(8));
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setNoAi(true);
        return zombie;
    }

    @GameTest(template = "drift_empty", batch = "alien_field_aid", timeoutTicks = 120)
    public static void antTreatsAnEngagedNestmateAndReturnsToDuty(GameTestHelper test) {
        var enemy = threat(test);
        var nurse = resident(test, "proxima_ant_grower", POST);
        var patient = resident(test, "proxima_ant_scout", POST.east(2).south());
        var outsider = resident(test, "mercury_solar_clerk", POST.east(1).north());
        patient.setNoAi(true);
        outsider.setNoAi(true);
        patient.setHealth(3);
        outsider.setHealth(3);
        patient.setTarget(enemy);
        enemy.setTarget(patient);
        nurse.setLastHurtByMob(enemy);
        var bag = ResidentBehavior.of(nurse).inventory();
        bag.clearContent();
        bag.addItem(PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        test.startSequence().thenWaitUntil(() -> test.assertTrue(nurse.getTarget() == enemy && patient.getTarget() == enemy
                        && patient.getHealth() == 7 && outsider.getHealth() == 3 && bag.countItem(Items.POTION) == 0,
                "The ant failed to treat its fighting nestmate with its carried dose"))
                .thenExecute(() -> {
                    patient.setTarget(null);
                    enemy.discard();
                }).thenWaitUntil(() -> test.assertTrue(nurse.getTarget() == null
                                && nurse.getPersistentData().getCompound("AstraAfterAction").getInt("Present") == 1
                                && nurse.getRestrictCenter().equals(test.absolutePos(POST)),
                        "The nurse kept its target or missed the post-battle head count")).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "alien_field_cover")
    public static void woundedAntWithdrawsBehindItsOwnDefenderOnly(GameTestHelper test) {
        // A synchronous formation query on the same tick as spawn requires a
        // ticking entity section on both sides of any chunk boundary.
        var level = test.getLevel();
        var first = test.absolutePos(POST.north());
        var last = test.absolutePos(POST.east(8));
        var chunks = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        var forced = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (var p : BlockPos.betweenClosed(first, last)) {
            var chunk = new net.minecraft.world.level.ChunkPos(p);
            if (chunks.add(chunk) && level.setChunkForced(chunk.x, chunk.z, true)) forced.add(chunk);
        }
        test.startSequence().thenWaitUntil(() -> test.assertTrue(chunks.stream().allMatch(chunk ->
                level.isPositionEntityTicking(chunk.getMiddleBlockPosition(first.getY()))
                    && level.areEntitiesLoaded(chunk.toLong())), "Defenders not loaded " + chunks))
            .thenExecute(() -> {
                try { checkAntCover(test); }
                finally { for (var chunk : forced) level.setChunkForced(chunk.x, chunk.z, false); }
            }).thenSucceed();
    }

    private static void checkAntCover(GameTestHelper test) {
        var enemy = threat(test);
        var patient = resident(test, "proxima_ant_grower", POST.east(4));
        var ally = resident(test, "proxima_ant_scout", POST.east(2));
        var outsider = resident(test, "mercury_solar_clerk", POST.north());
        var behavior = ResidentBehavior.of(patient);
        var formation = new NpcFormation(patient);
        patient.setHealth(2);
        outsider.setTarget(enemy);
        test.assertTrue(behavior.shouldRetreat(enemy, false) && formation.behindAlly(test.getLevel(), enemy,
                        other -> behavior.sameGroup(ResidentBehavior.of(other)), patient::isWithinRestriction) == null,
                "An unrelated machine counted as covering a wounded ant");
        ally.setTarget(enemy);
        var cover = formation.behindAlly(test.getLevel(), enemy,
                other -> behavior.sameGroup(ResidentBehavior.of(other)), patient::isWithinRestriction);
        var combat = new NpcCombat(patient, List::of, (target, pos) -> false);
        test.assertTrue(cover != null && cover.getX() < ally.blockPosition().getX()
                        && combat.retreatToSafety(test.getLevel(), enemy, patient::isWithinRestriction, cover)
                        && cover.equals(patient.getNavigation().getTargetPos()),
                "The wounded ant did not take a safe route behind its defender " + cover
                        + ", visible=" + patient.hasLineOfSight(ally) + ", target=" + (ally.getTarget() == enemy)
                        + ", allied=" + behavior.sameGroup(ResidentBehavior.of(ally))
                        + ", indexed=" + test.getLevel().getEntities(patient, patient.getBoundingBox().inflate(8)).contains(ally));
    }
}
