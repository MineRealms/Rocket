package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class HandMindTests {
    private static BlockPos site(GameTestHelper t) {
        var p = new BlockPos(5, t.getLevel().getMaxBuildHeight() - t.absolutePos(BlockPos.ZERO).getY() - 22, 5);
        for (var ground : BlockPos.betweenClosed(p.offset(-3,-1,-3),p.offset(3,-1,3))) {
            t.setBlock(ground,Blocks.DIRT);
            for (int h=1; h<=4; h++) t.setBlock(ground.above(h),Blocks.AIR);
        }
        return p;
    }

    private static HandEntity person(GameTestHelper t, BlockPos pos) {
        var hand = (HandEntity)t.spawn(EntityType.VILLAGER, pos);
        hand.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        hand.setHomeVillage(t.absolutePos(BlockPos.ZERO).asLong());
        return hand;
    }

    @GameTest(template="hand_meadow", batch="mind_policy", timeoutTicks=155)
    public static void onlyTheVictimFightsBack(GameTestHelper t) {
        if (BandConfig.get().legacyVillageAutonomy) { t.succeed(); return; }
        var pos = site(t);
        var victim = person(t,pos);
        var neighbor = person(t,pos.east());
        victim.setProfession(BandData.Profession.WARDEN);
        neighbor.setProfession(BandData.Profession.WARDEN);
        var zombie = t.spawnWithNoFreeWill(EntityType.HUSK,pos.north());
        var ore = pos.west();
        t.setBlock(ore,Blocks.DIAMOND_ORE);
        t.assertTrue(!ForgeEventFactory.getMobGriefingEvent(t.getLevel(),victim), "Vanilla farming still enabled");
        t.startSequence().thenIdle(47).thenExecute(() -> {
            t.assertTrue(zombie.getHealth()==zombie.getMaxHealth() && victim.getTarget()==null && neighbor.getTarget()==null,
                    "Unprovoked attack");
            t.assertTrue(victim.hurt(t.getLevel().damageSources().mobAttack(zombie),2), "No attack registered");
        }).thenWaitUntil(() -> t.assertTrue(zombie.getHealth()<zombie.getMaxHealth(), "No self-defense"))
          .thenExecute(() -> {
              t.assertTrue(victim.mind.stress()>0 && neighbor.getTarget()==null && !neighbor.combatReady(), "Group retaliation");
              t.assertBlockPresent(Blocks.DIAMOND_ORE,ore);
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow", batch="mind_aid", timeoutTicks=175)
    public static void treatmentMakesMemories(GameTestHelper t) {
        var pos = site(t);
        var carer = person(t,pos);
        var patient = person(t,pos.east(2));
        patient.setNoAi(true);
        patient.setHealth(4);
        patient.mind.hurt(null);
        carer.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        t.startSequence().thenWaitUntil(() -> t.assertTrue(patient.getHealth() == 8,"No actual healing"))
          .thenExecute(() -> {
              t.assertTrue(carer.provisions.getItem(0).isEmpty() && patient.mind.bond(carer.getUUID())==2
                      && carer.mind.practice(HandMind.Skill.AID)==1 && patient.mind.stress()==0,"Incorrect aid experience");
              var saved = new CompoundTag();
              patient.saveWithoutId(saved);
              var restored = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
              restored.load(saved);
              t.assertTrue(restored.mind.bond(carer.getUUID())==2 && restored.mind.report().contains("得到同伴救助"),
                      "Memory lost after entity reload");
              patient.kill();
              t.assertTrue(carer.mind.stress()>0 && carer.mind.report().contains("目睹同伴死亡"), "Witness did not remember loss");
              var mind = carer.getPersistentData().getCompound(HandMind.KEY);
              long now = t.getLevel().getGameTime();
              mind.putLong("Changed", now-120000);
              mind.putLong("LessonAt", now-120000);
              t.assertTrue(carer.mind.stress()==0 && carer.mind.learnedCaution()==5,
                      "Short stress and lasting caution decayed together");
              for (int i=0; i<5; i++) carer.mind.success(HandMind.Skill.DELIVER,pos);
              t.assertTrue(carer.mind.learnedCaution()==4, "Safe experience did not reduce caution");
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow", batch="mind_witness")
    public static void witnessesRememberOnlyWhatTheySee(GameTestHelper t) {
        var pos = site(t);
        var victim = person(t, pos);
        var witness = person(t, pos.west(2));
        var hidden = person(t, pos.east(2));
        var assailant = t.spawnWithNoFreeWill(EntityType.HUSK, pos.south());
        for (var h : List.of(witness, hidden)) {
            h.setYHeadRot(h == witness ? -90 : 90);
            h.setXRot(0);
            for (int i = 0; i < 3; i++) h.mind.receipt(victim, true);
            t.assertTrue(h.mind.social.friend(victim.getUUID()), "Working together never built a friendship");
        }
        for (int y = 0; y < 3; y++) t.setBlock(pos.east().above(y), Blocks.STONE);
        double previous = witness.mind.social.risk();
        t.assertTrue(victim.hurt(t.getLevel().damageSources().mobAttack(assailant), 2), "Missing attack");
        t.assertTrue(victim.mind.bond(assailant.getUUID()) < witness.mind.bond(assailant.getUUID())
                && witness.mind.bond(assailant.getUUID()) < 0 && hidden.mind.bond(assailant.getUUID()) == 0
                && witness.getTarget() == null && witness.mind.social.risk() > previous, "Invalid witness, retaliation or risk");
        var saved = new CompoundTag();
        witness.saveWithoutId(saved);
        var restored = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
        restored.load(saved);
        t.assertTrue(restored.mind.social.report().equals(witness.mind.social.report())
                && restored.mind.social.friend(victim.getUUID()) && restored.mind.bond(assailant.getUUID()) < 0
                && !restored.mind.social.offended(assailant, true), "Lost ties or counted one attack twice");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_friends", timeoutTicks=150)
    public static void friendBreaksEqualHealthTie(GameTestHelper t) {
        triage(t, false);
    }

    @GameTest(template="hand_meadow", batch="mind_urgent", timeoutTicks=150)
    public static void criticalStrangerBeforeFriend(GameTestHelper t) {
        triage(t, true);
    }

    private static void triage(GameTestHelper t, boolean emergency) {
        var pos = site(t);
        var carer = person(t, pos);
        var friend = person(t, pos.east(2));
        var stranger = person(t, pos.west());
        for (int i = 0; i < 4; i++) carer.mind.receipt(friend, true);
        friend.setNoAi(true);
        stranger.setNoAi(true);
        friend.setHealth(5);
        stranger.setHealth(emergency ? 2 : 5);
        carer.provisions.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        t.succeedWhen(() -> t.assertTrue(friend.getHealth() == (emergency ? 5 : 9)
                && stranger.getHealth() == (emergency ? 6 : 5) && carer.provisions.getItem(0).isEmpty(),
                "Triage failed, friend " + friend.getHealth() + ", stranger " + stranger.getHealth()));
    }

    @GameTest(template="hand_meadow", batch="mind_reconcile")
    public static void experienceCanRebuildTrust(GameTestHelper t) {
        var pos = site(t);
        var a = person(t, pos);
        var b = person(t, pos.east());
        var mind = a.mind.social;
        mind.offended(b, false);
        t.assertTrue(mind.feeling().equals("戒备") && mind.bond(b.getUUID()) < 0, "No grudge");
        var journal = a.getPersistentData().getCompound(HandMind.KEY);
        journal.putLong("MoodAt", t.getLevel().getGameTime() - 5000);
        t.assertTrue(mind.mood() == 0 && mind.bond(b.getUUID()) < 0, "Calming down erased the grudge");
        double risk = mind.risk();
        for (int i = 0; i < 5; i++) a.mind.receipt(b, true);
        t.assertTrue(mind.friend(b.getUUID()) && mind.risk() < risk && mind.mood() > 0, "No reconciliation");
        for (int i = 0; i < 25; i++) a.mind.receipt(b, true);
        t.assertTrue(journal.getList("SocialHistory", Tag.TAG_COMPOUND).size() == 12
                && mind.bond(b.getUUID()) <= 6 && mind.mood() <= 100, "Social memory or mood overflow");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_legacy")
    public static void oldBondsSurviveNewAcquaintances(GameTestHelper t) {
        var pos = site(t);
        var host = person(t, pos);
        var friend = person(t, pos.east());
        var book = new CompoundTag();
        var ties = new CompoundTag();
        var tie = new CompoundTag();
        tie.putLong("When", t.getLevel().getGameTime());
        tie.putInt("Trust", 6);
        ties.put(friend.getUUID().toString(), tie);
        book.put("Bonds", ties);
        book.putInt("Care", 91);
        host.getPersistentData().put(HandMind.KEY, book);
        t.assertTrue(host.mind.social.report().contains("朋友 1") && book.getInt("Care") == 91,
                "Upgrade reset a previous trait or friendship");
        for (int i = 0; i < 24; i++) {
            var visitor = (HandEntity) EntityType.VILLAGER.create(t.getLevel());
            host.mind.receipt(visitor, true);
        }
        t.assertTrue(ties.size() == 16 && host.mind.social.friend(friend.getUUID()),
                "New acquaintances flooded the registry or erased a close friend");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="mind_choice")
    public static void sameJobDifferentChoices(GameTestHelper t) {
        var pos = site(t);
        var cautious = person(t,pos);
        var explorer = person(t,pos);
        for (var h : List.of(cautious, explorer)) {
            h.setProfession(BandData.Profession.FARMHAND);
            h.mind.report();
            var traits = h.getPersistentData().getCompound(HandMind.KEY);
            traits.putInt("Curiosity",h==explorer ? 100 : 0);
            traits.putInt("Caution",h==explorer ? 0 : 100);
        }
        var a = t.absolutePos(pos.west(2));
        var b = t.absolutePos(pos.east(2));
        t.setBlock(pos.west(2),Blocks.COAL_ORE);
        t.setBlock(pos.east(2),Blocks.DIAMOND_ORE);
        var owner = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(t.getLevel());
        var at = GlobalPos.of(t.getLevel().dimension(),a);
        for (var h : List.of(cautious, explorer)) {
            var plan = GatherPlan.survey(owner,a,b,true);
            var p = new HandTerrain.Project(HandTerrain.Kind.MINE, at,b,0,plan);
            p.chooseTarget(h);
            t.assertTrue(plan.targets.get(p.cursor).pos().equals(h==explorer ? b : a),"Personality had no effect");
            h.mind.blocked(b);
            p.chooseTarget(h);
            t.assertTrue(plan.targets.get(p.cursor).pos().equals(h==explorer ? b : a),"Switched mid-commitment");
            var retry = new HandTerrain.Project(HandTerrain.Kind.MINE,at,b,0,GatherPlan.survey(owner,a,b,true));
            retry.chooseTarget(h);
            t.assertTrue(retry.gather.targets.get(retry.cursor).pos().equals(a),"Ignored recent failure");
        }
        for (int i=0; i<50; i++) explorer.mind.success(HandMind.Skill.MINE,b);
        t.assertTrue(explorer.mind.duration(HandMind.Skill.MINE, 100)==85
                && explorer.mind.duration(HandMind.Skill.FELL,100)==100
                && explorer.getPersistentData().getCompound(HandMind.KEY).getList("Recent",Tag.TAG_COMPOUND).size()==12,
                "Unbounded or unrelated experience");
        t.succeed();
    }
}
