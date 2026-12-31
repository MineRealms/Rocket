package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcAid;
import cn.minerealms.astracivilization.storage.NpcDeliberation;
import cn.minerealms.astracivilization.storage.NpcMedicine;
import cn.minerealms.astracivilization.storage.NpcTask;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class Reasoning120Tests {
    private static Map<HandEntity, NpcAid<HandEntity>> setup(WorkshopTests.Site s) {
        var team = new HashMap<HandEntity, NpcAid<HandEntity>>();
        for (var h : List.of(s.lead, s.one, s.two)) {
            h.getNavigation().stop();
            h.setOnGround(true);
            team.put(h, new NpcAid<>(h, HandEntity.class, team::get));
        }
        return team;
    }

    @GameTest(template="hand_meadow", batch="triage120")
    public static void treatSafePatientWhenOtherUnderFire(GameTestHelper t) {
        var s = new WorkshopTests.Site(t, 225);
        var team = setup(s);
        var p = s.pad.south(2);
        s.lead.moveTo(p, -90, 0);
        s.one.moveTo(p.east(5), 90, 0);
        s.two.moveTo(p.west(), -90, 0);
        s.one.setHealth(2);
        s.two.setHealth(7);
        var attacker = t.spawnWithNoFreeWill(EntityType.HUSK, BlockPos.ZERO);
        attacker.moveTo(p.east(6), 90, 0);
        attacker.setTarget(s.one);
        var medic = team.get(s.lead);
        var patient = medic.select(s.level, true, h -> h == s.one || h == s.two, h -> 0, s.lead.mind.social);
        t.assertTrue(patient == s.two && s.lead.getTarget() == null
                && NpcDeliberation.report(s.lead).contains("分开救治"), "Ignored a safe second patient");
        attacker.discard();
        s.one.moveTo(p.west(2), -90, 0);
        t.assertTrue(team.get(s.one).inReach(s.two), "Second responder not in reach");
        t.assertTrue(!team.get(s.one).fieldAid(s.two, () -> true), "Stolen treatment claim");
        medic.stop();
        t.assertTrue(team.get(s.one).fieldAid(s.two, () -> true), "Unreleased treatment claim");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="medical120")
    public static void compareReturnLegAndRecheckAuthority(GameTestHelper t) {
        var s = new WorkshopTests.Site(t, 226);
        var team = setup(s);
        var p = s.pad.south(2);
        s.lead.moveTo(p, -90, 0);
        s.two.moveTo(p.east(6), 90, 0);
        s.two.setHealth(5);
        var medic = team.get(s.lead);
        t.assertTrue(medic.select(s.level, true, h -> h == s.two) == s.two, "Could not reach patient");
        var near = p.west(2);
        var along = p.east(4);
        var boxes = List.of(near, along);
        var supply = new SimpleContainer(new ItemStack(Items.BREAD));
        var access = new HashMap<BlockPos, SimpleContainer>();
        access.put(near, supply);
        access.put(along, supply);
        java.util.function.Supplier<List<BlockPos>> choose = () -> medic.supplies(s.level, boxes,
                access::get, c -> NpcMedicine.treatmentSlot(c, s.two, false), x -> Math.sqrt(x.distSqr(p)));
        t.assertTrue(choose.get().equals(List.of(along, near)), "Nearest box is a longer round trip");
        medic.collecting(along, 2);
        access.remove(along);
        medic.missed(along, false);
        t.assertTrue(choose.get().equals(List.of(near)), "Cached choice overrode new access check");
        supply.setItem(0, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
        t.assertTrue(choose.get().isEmpty() && supply.countItem(Items.ENCHANTED_GOLDEN_APPLE) == 1,
                "Used prohibited medicine");
        medic.stop();
        t.assertTrue(choose.get().isEmpty(), "Plan continued after cancellation");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="space120")
    public static void reasonAboutFreeSlots(GameTestHelper t) {
        cn.minerealms.astracivilization.storage.WorkshopCapacityTests.makeFromFullBag(t);
    }

    @GameTest(template="hand_meadow", batch="obligation120")
    public static void failureAfterPickupIsNotCancellation(GameTestHelper t) {
        var h = (HandEntity)t.spawn(EntityType.VILLAGER, new BlockPos(2, 1, 2));
        var task = new NpcTask(h);
        var site = h.blockPosition();
        task.begin("SUPPLY", site, "RESIDENT");
        task.received(Items.OAK_PLANKS, 6, site.east());
        task.end(NpcTask.Outcome.FAILED, NpcTask.Reason.UNREACHABLE);
        var saved = h.saveWithoutId(new CompoundTag());
        h.discard();
        var copy = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(saved);
        task = new NpcTask(copy);
        var work = copy.getPersistentData().getCompound(NpcTask.KEY);
        task.begin("SUPPLY", site, "OTHER");
        t.assertTrue(!work.contains("Receipt"), "Receipt moved to a different issuer");
        task.begin("SUPPLY", site, "RESIDENT");
        t.assertTrue(work.contains("Receipt") && work.getString("Action").equals("SELECT"), "Lost progress after reload");
        var renamed = new ItemStack(Items.OAK_PLANKS, 6);
        NeoCivilCompat.named(renamed, net.minecraft.network.chat.Component.literal("Reserved"));
        var bag = new SimpleContainer(renamed);
        task.recount(bag);
        t.assertTrue(!work.contains("Receipt") && !work.contains("Milestone") && NeoCivilCompat.same(bag.getItem(0), renamed)
                && bag.getItem(0).getCount() == 6, "Counted a named substitute or changed inventory");
        task.end(NpcTask.Outcome.SUCCESS, NpcTask.Reason.NONE);
        t.succeed();
    }
}
