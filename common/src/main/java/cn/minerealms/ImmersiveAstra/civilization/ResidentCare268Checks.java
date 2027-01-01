package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.venus.VenusDelivery160Tests;
import cn.minerealms.ImmersiveAstra.venus.VenusResident;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** Exercise the real supply goals, with no warehouse permission and no ambient AI between transfers. */
final class ResidentCare268Checks {
    private ResidentCare268Checks() {}

    static void run(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(new BlockPos(18, 3, 15)).atY(244);
        var site = center.offset(7 - Math.floorMod(center.getX(), 16), 0, 7 - Math.floorMod(center.getZ(), 16));
        var chunk = new ChunkPos(site);
        boolean forced = level.setChunkForced(chunk.x, chunk.z, true);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()), "Clinic not ticking"))
            .thenExecute(() -> {
                try {
                    for (var at : BlockPos.betweenClosed(site.offset(-5,-1,-2),site.offset(4,-1,2))) {
                        level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                        for (int h=1; h<=5; h++) level.setBlockAndUpdate(at.above(h), Blocks.AIR.defaultBlockState());
                    }
                    roster(test, site);
                } finally {
                    if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                }
            }).thenSucceed();
    }

    private static void roster(GameTestHelper test, BlockPos site) {
        var level = test.getLevel();
        var residents = new TreeSet<String>();
        int repairs = 0, venus = 0, observers = 0;
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            var id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob actor) || ResidentBehavior.social(actor) == null) continue;
            if (ResidentBehavior.of(actor) == null) {
                test.assertTrue(!ResidentBehavior.volunteer(actor), "Exchange worker acquired a resident job " + id);
                observers++;
                continue;
            }
            for (boolean takeover : new boolean[]{false, true}) {
                var medic = (PathfinderMob) type.create(level);
                var helper = (PathfinderMob) type.create(level);
                var patient = (PathfinderMob) type.create(level);
                try {
                    place(test, medic, site.west(2), site);
                    place(test, helper, takeover ? site.east(2) : site.west(4), site);
                    place(test, patient, site, site);
                    verify(test, medic, helper, patient, takeover);
                } finally {
                    medic.discard();
                    helper.discard();
                    patient.discard();
                }
            }
            if (!ResidentBehavior.of(actor).biological()) repairs++;
            if (actor instanceof VenusResident) venus++;
            residents.add(id.getPath());
        }
        test.assertTrue(residents.size() + observers >= 33 && repairs > 0 && venus > 0 && observers > 0,
                "Incomplete roster " + residents);
        System.out.println("RESIDENT268 handoff=" + residents.size() + " takeover=" + residents.size()
                + " repair=" + repairs + " venus=" + venus + " observerOnly=" + observers + " ids=" + residents);
    }

    private static void place(GameTestHelper test, PathfinderMob actor, BlockPos at, BlockPos home) {
        if (!ResidentBehavior.of(actor).active()) {
            // Service the Mercury drilling unit through its regular saved state.
            var tag = actor.saveWithoutId(new CompoundTag());
            if (tag.contains("Serviced")) {
                tag.putBoolean("Serviced", true);
                actor.load(tag);
            }
        }
        actor.restrictTo(home, 10);
        actor.moveTo(at, 90, 0);
        actor.setOnGround(true);
        actor.setHealth(actor.getMaxHealth());
        test.assertTrue(test.getLevel().addFreshEntity(actor), "Could not index " + actor.getType());
        ResidentBehavior.of(actor).inventory().clearContent();
    }

    private static Goal plan(ServerLevel level, PathfinderMob actor) {
        if (actor instanceof VenusResident venus) return VenusDelivery160Tests.planCare(venus);
        var mind = ResidentBehavior.of(actor);
        var run = mind.new SuppliesRun();
        return run.planAid(level, false) ? run : null;
    }

    private static void verify(GameTestHelper test, PathfinderMob medic, PathfinderMob helper,
                               PathfinderMob patient, boolean takeover) {
        var level = test.getLevel();
        var type = patient.getType();
        var recipient = ResidentBehavior.of(patient);
        var source = ResidentBehavior.of(helper).inventory();
        var pouch = ResidentBehavior.of(medic).inventory();
        var dose = recipient.biological() ? Items.BREAD : Items.COPPER_INGOT;
        var wrong = recipient.biological() ? Items.COPPER_INGOT : Items.BREAD;
        source.setItem(0, new ItemStack(dose, 2));
        pouch.setItem(0, new ItemStack(wrong, 2));
        // This responder just searched. Only a directed invitation should wake it again this tick.
        if (takeover) test.assertTrue(plan(level, helper) == null, "Healthy patient selected " + type);
        patient.setHealth(1);
        var run = plan(level, medic);
        if (takeover) {
            test.assertTrue(run == null && source.countItem(dose) == 2 && pouch.countItem(dose) == 0,
                    "Remote inventory access " + type);
            run = plan(level, helper);
            test.assertTrue(run != null && source.countItem(dose) == 2, "No local takeover " + type);
        } else {
            test.assertTrue(run != null && source.countItem(dose) == 1 && pouch.countItem(dose) == 1,
                    "One spare not handed over " + type);
            test.assertTrue(plan(level, helper) == null, "Second responder took an active patient " + type);
        }
        test.assertTrue(patient.getHealth() == 1, "A promise healed the patient " + type);
        run.start();
        try {
            run.tick();
            test.assertTrue(patient.getHealth() > 1 && source.countItem(dose) == 1 && pouch.countItem(dose) == 0
                    && pouch.countItem(wrong) == 2, "Treatment failed conservation or species check " + type);
            var history = patient.getPersistentData().getCompound("AstraLifeMap").getCompound("FirstAid");
            test.assertTrue(history.hasUUID("Who") && history.getUUID("Who").equals((takeover ? helper : medic).getUUID()),
                    "Credited the wrong responder " + type);
            for (var actor : List.of(medic, helper, patient))
                test.assertTrue(actor.getTarget() == null, "Aid changed combat authority " + type);
        } finally {
            run.stop();
        }
    }
}
