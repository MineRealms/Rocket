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
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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

    @GameTest(template="hand_meadow", batch="face70_layers")
    public static void memoryAndImmediateExpression(GameTestHelper t) {
        var site=site(t);
        var actor=person(t,site);
        var friend=person(t,site.west());
        var social=actor.mind.social;
        var listener=new net.neoforged.neoforge.common.util.FakePlayer(t.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Supporter"));
        listener.moveTo(t.absolutePos(site.south(2)),180,0);
        friend.setCustomName(net.minecraft.network.chat.Component.literal("北辰"));
        for (int i=0;i<3;i++) social.receipt(friend.mind.social,true);
        social.mourn(friend);
        social.receipt(friend.mind.social,true);
        var face=cn.minerealms.astracivilization.storage.ResidentPose.read(actor);
        t.assertTrue("LOSS".equals(face.mood()) && "NOD".equals(face.gesture())
                && face.intensity()>0 && !face.speaking(),"Delivery erased bereavement "+face);
        t.assertTrue(social.ask(listener,"心情").contains("北辰")
                && cn.minerealms.astracivilization.storage.ResidentPose.read(actor).speaking(),"Mouth not cued");
        t.assertTrue(!social.ask(listener,"需要什么").isBlank() && !social.ask(listener,"我能帮忙吗").isBlank()
                && !social.ask(listener,"打算做什么").isBlank(),"Missing reply");
        var book=actor.getPersistentData().getCompound(HandMind.KEY);
        book.getCompound("Reaction").putLong("Time",t.getLevel().getGameTime()-1600);
        var saved=actor.saveWithoutId(new CompoundTag());
        var loaded=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        loaded.load(saved);
        var after=cn.minerealms.astracivilization.storage.ResidentPose.read(loaded);
        t.assertTrue(after.mood().equals("LOSS") && !after.speaking() && after.gesture().equals("NONE")
                && loaded.mind.social.ask(listener,"心情").contains("北辰"),"Lost memory or replayed speech "+after);
        actor.setHealth(1);
        t.assertTrue(cn.minerealms.astracivilization.storage.ResidentPose.read(actor).mood().equals("FEAR"),
                "Immediate danger did not supersede grief");
        listener.moveTo(t.absolutePos(site.east(5)),0,0);
        t.assertTrue(social.ask(listener,"我能帮忙吗").isEmpty(),"Remote dialogue");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="face70_evidence")
    public static void evidenceRetainsSource(GameTestHelper t) {
        var site=site(t);
        var victim=person(t,site);
        var witness=person(t,site.north(2));
        var listener=person(t,site.east(2));
        var level=t.getLevel();
        var observer=new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Observer"));
        observer.moveTo(t.absolutePos(site.east()),0,0);
        var attacker=t.spawnWithNoFreeWill(EntityType.HUSK,site.west());
        witness.setYRot(0); witness.setYHeadRot(0); witness.setXRot(0);
        var social=victim.mind.social;
        social.offended(attacker,false);
        social.witnesses(level,HandEntity.class,attacker,h->h==witness?h.mind.social:null);
        String topic="刚才发生了什么";
        t.assertTrue(social.ask(observer,topic).contains("打伤了我") && witness.mind.social.ask(observer,topic)
                .contains("亲眼看见") && listener.mind.social.ask(observer,topic).contains("没看到"),"Mixed observation sources");
        var dst=listener.getPersistentData().getCompound(HandMind.KEY);
        var report=witness.getPersistentData().getCompound(HandMind.KEY).getCompound("SawAssault").copy();
        report.putString("From","证人");
        report.putUUID("Source",witness.getUUID());
        dst.put("HeardAssault",report);
        int bond=listener.mind.social.bond(attacker.getUUID());
        t.assertTrue(listener.mind.social.ask(observer,topic).contains("没亲眼")
                && listener.mind.social.bond(attacker.getUUID())==bond && listener.getTarget()==null,
                "Hearsay created retaliation");
        listener.mind.social.offended(attacker,false);
        t.assertTrue(!dst.contains("HeardAssault") && listener.mind.social.ask(observer,topic).contains("打伤了我"),
                "Direct evidence did not replace rumor");
        t.succeed();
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
        t.assertTrue(!EventHooks.canEntityGrief(t.getLevel(),victim), "Vanilla farming still enabled");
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
        carer.provisions.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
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
        SocialNinetyTests.whenIndexed(t,t.absolutePos(pos.west(2)),t.absolutePos(pos.east(2).south()),()->{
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
            var indexed=t.getLevel().getEntities(victim,victim.getBoundingBox().inflate(4));
            t.assertTrue(indexed.contains(witness) && indexed.contains(hidden) && indexed.contains(assailant),
                    "Missing bystander or attacker before combat");
            double previous = witness.mind.social.risk();
            t.assertTrue(victim.hurt(t.getLevel().damageSources().mobAttack(assailant), 2), "Missing attack");
            t.assertTrue(victim.mind.bond(assailant.getUUID()) < witness.mind.bond(assailant.getUUID())
                    && witness.mind.bond(assailant.getUUID()) < 0 && hidden.mind.bond(assailant.getUUID()) == 0
                    && witness.getTarget() == null && witness.mind.social.risk() > previous, "Bonds of victim, witness and hidden bystander: "
                    +victim.mind.bond(assailant.getUUID())+"/"+witness.mind.bond(assailant.getUUID())+"/"+hidden.mind.bond(assailant.getUUID())
                    +", target="+witness.getTarget()+", risk="+previous+" -> "+witness.mind.social.risk());
            var saved = new CompoundTag();
            witness.saveWithoutId(saved);
            var restored = (HandEntity)EntityType.VILLAGER.create(t.getLevel());
            restored.load(saved);
            t.assertTrue(restored.mind.social.report().equals(witness.mind.social.report())
                    && restored.mind.social.friend(victim.getUUID()) && restored.mind.bond(assailant.getUUID()) < 0
                    && !restored.mind.social.offended(assailant, true), "Lost ties or counted one attack twice");
        });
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
        carer.provisions.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
        t.succeedWhen(() -> t.assertTrue(friend.getHealth() == (emergency ? 5 : 9)
                && stranger.getHealth() == (emergency ? 6 : 5) && carer.provisions.getItem(0).isEmpty(),
                "Triage failed, friend " + friend.getHealth() + ", stranger " + stranger.getHealth()));
    }

    @GameTest(template="hand_meadow", batch="mind_voice")
    public static void feelingsAndBoundaries(GameTestHelper t) {
        var site=site(t);
        var actor=person(t,site);
        var companion=person(t,site.east());
        var witness=person(t,site.west());
        var social=actor.mind.social;
        var level=t.getLevel();
        var listener=new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Visitor"));
        var attacker=new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"Offender"));
        attacker.moveTo(t.absolutePos(site.north()),0,0);
        listener.moveTo(t.absolutePos(site.south(2)),180,0);
        for(int i=0;i<14;i++) social.receipt(companion.mind.social,true);
        t.assertTrue(social.mood()>60 && social.friend(companion.getUUID()),"Missing positive baseline");
        social.offended(attacker,false);
        t.assertTrue(social.mood()>0 && social.feeling().equals("戒备")
                && social.conversation(attacker,false).contains("你打的我"),"Good mood hid current assault");
        int before=social.mood();
        t.assertTrue(social.conversation(attacker,true).contains("静静") && social.mood()==before,
                "Offender erased their own attack");
        witness.mind.social.offended(attacker,true);
        t.assertTrue(witness.mind.social.feeling().equals("担心"),"Witness treated as victim");
        companion.mind.social.helped(social);
        t.assertTrue(social.feeling().equals("感激"),"Aid not expressed");
        companion.setCustomName(net.minecraft.network.chat.Component.literal("石青"));
        social.mourn(companion);
        t.assertTrue(social.feeling().equals("悲伤") && social.conversation(listener,false).contains("石青"),
                "Forgot who was lost "+social.feeling()+" "+social.conversation(listener,false));
        var save=actor.saveWithoutId(new CompoundTag());
        actor.load(save);
        t.assertTrue(social.conversation(listener,false).contains("石青"),"Lost expression after save");
        for (int j=0;j<3;j++) t.setBlock(site.south().above(j),Blocks.STONE);
        t.assertTrue(social.conversation(listener,true).isEmpty(),"Comfort through wall");
        for (int j=0;j<3;j++) t.setBlock(site.south().above(j),Blocks.AIR);
        before=social.mood();
        int bond=social.bond(listener.getUUID());
        var dest=t.absolutePos(site.north(2));
        var path=new net.minecraft.world.level.pathfinder.Path(java.util.List.of(
                new net.minecraft.world.level.pathfinder.Node(dest.getX(),dest.getY(),dest.getZ())),dest,true);
        t.assertTrue(actor.getNavigation().moveTo(path,1.0) && !actor.getNavigation().isDone(),"No pending walk");
        var line=social.conversation(listener,true);
        t.assertTrue(actor.getNavigation().getPath()==path && !actor.getNavigation().isDone(),"Comfort interrupted work");
        t.assertTrue(line.contains("想念") && social.feeling().equals("宽慰") && social.mood()==before+8,
                "No specific condolence "+line);
        for(int i=0;i<5;i++) social.conversation(listener,true);
        t.assertTrue(social.mood()==before+8 && social.bond(listener.getUUID())==bond
                && social.bond(attacker.getUUID())<0,"Repeated comfort farmed trust or erased harm");
        var book=actor.getPersistentData().getCompound(HandMind.KEY);
        book.getCompound("Reaction").putLong("Time",level.getGameTime()-1300);
        t.assertFalse(social.feeling().equals("宽慰"),"Reaction never expired");
        com.mojang.logging.LogUtils.getLogger().info("EMOTION60_OK hurt=true witness=true rescue=true grief=true reload=true occluded=true comfort=8");
        t.succeed();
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

    private static void meet(GameTestHelper t, HandEntity a, HandEntity b) {
        a.setYHeadRot(-90);
        a.setXRot(0);
        a.mind.social.idle(t.getLevel(), HandEntity.class, h -> h == b ? b.mind.social : null);
    }

    @GameTest(template="hand_meadow", batch="economy_grain")
    public static void neighboursPoolGrainOnRequest(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos=site(t);
        var a=person(t,pos);
        var b=person(t,pos.east(2));
        t.setBlock(pos.north(),Blocks.CRAFTING_TABLE);
        var wheat=new ItemStack(Items.WHEAT,3);
        t.assertTrue(a.mind.social.life.sponsor(wheat) && a.mind.social.life.sponsor(wheat)
                && b.mind.social.life.sponsor(wheat) && wheat.isEmpty(),"Donation duplicated");
        meet(t,a,b);
        t.assertTrue(a.getInventory().countItem(Items.WHEAT)+b.getInventory().countItem(Items.WHEAT)==0
                && a.getInventory().countItem(Items.BREAD)+b.getInventory().countItem(Items.BREAD)==1,
                "Missing shared batch "+a.getInventory()+" "+b.getInventory());
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="economy_pay")
    public static void personalCoinPaysOnce(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos=site(t);
        var a=person(t,pos);
        var b=person(t,pos.east(2));
        b.mind.report();
        b.getPersistentData().getCompound(HandMind.KEY).putInt("Care",10);
        var coin=new ItemStack(Items.EMERALD);
        t.assertTrue(a.mind.social.life.sponsor(coin) && coin.isEmpty(),"No purse");
        b.getInventory().setItem(0,new ItemStack(Items.CARROT,3));
        meet(t,a,b);
        t.assertTrue(a.getInventory().countItem(Items.CARROT)==1 && b.getInventory().countItem(Items.EMERALD)==1
                && a.getInventory().countItem(Items.EMERALD)==0 && b.getInventory().countItem(Items.CARROT)==2,
                "Paid order did not balance "+a.getInventory()+" "+b.getInventory());
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="life_barter")
    public static void neighboursBarterOnlyRealSurplus(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos = site(t);
        // A new GameTest chunk can accept spawns before its entities appear in proximity queries.
        // Wait only for the site. Run the exchange once, without retrying a failed action.
        t.startSequence().thenWaitUntil(() -> t.assertTrue(
                t.getLevel().isPositionEntityTicking(t.absolutePos(pos))
                && t.getLevel().isPositionEntityTicking(t.absolutePos(pos.east(2))), "Barter site not ticking"))
                .thenExecute(() -> barterAt(t, pos)).thenSucceed();
    }

    private static void barterAt(GameTestHelper t, BlockPos pos) {
        var a = person(t, pos);
        var b = person(t, pos.east(2));
        a.getInventory().setItem(0, new ItemStack(Items.BREAD, 3));
        b.getInventory().setItem(0, new ItemStack(Items.CARROT, 4));
        a.jobs.freight.setItem(0, new ItemStack(Items.APPLE, 64));
        meet(t, a, b);
        t.assertTrue(a.getInventory().countItem(Items.BREAD) == 2 && b.getInventory().countItem(Items.BREAD) == 1
                && a.getInventory().countItem(Items.CARROT) == 1 && b.getInventory().countItem(Items.CARROT) == 3,
                "Unexpected barter balance " + a.getInventory() + " / " + b.getInventory());
        t.assertTrue(a.jobs.freight.countItem(Items.APPLE) == 64, "Barter used freight");
        t.assertTrue(b.mind.report().contains("互换口粮"), "Missing barter activity " + b.mind.report());
        var saved = new CompoundTag();
        b.saveWithoutId(saved);
        var copy = (HandEntity) EntityType.VILLAGER.create(t.getLevel());
        copy.load(saved);
        t.assertTrue(copy.getInventory().countItem(Items.CARROT) == 3 && copy.getInventory().countItem(Items.BREAD) == 1
                && copy.getPersistentData().getCompound(HandMind.KEY).getCompound("Life").getLong("NextSwap")
                > t.getLevel().getGameTime(), "Reload forgot payment or cooldown");
    }

    @GameTest(template="hand_meadow", batch="life_limits")
    public static void fullPacksAndSpecialItemsPreventTrade(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos = site(t);
        for (int i = 0; i < 4; i++) {
            var a = person(t, pos);
            var b = person(t, pos.east(2));
            var offer = new ItemStack(i == 2 ? Items.ENCHANTED_GOLDEN_APPLE : Items.BREAD, i == 3 ? 2 : 5);
            if (i == 1) NeoCivilCompat.named(offer, net.minecraft.network.chat.Component.literal("Protected"));
            a.getInventory().setItem(0, offer);
            b.getInventory().setItem(0, new ItemStack(Items.CARROT, 4));
            if (i == 0) for (int j = 1; j < b.getInventory().getContainerSize(); j++)
                b.getInventory().setItem(j, new ItemStack(Items.STONE, 64));
            // An ineligible offer must never be taken. Disable voluntary gifts for this case.
            b.mind.report();
            b.getPersistentData().getCompound(HandMind.KEY).putInt("Care", 0);
            meet(t, a, b);
            t.assertTrue(a.getInventory().countItem(Items.CARROT) == 0 && b.getInventory().countItem(Items.CARROT) == 4
                    && a.getInventory().getItem(0).getCount() == (i == 3 ? 2 : 5), "Unsafe barter " + i);
            a.discard();
            b.discard();
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="life_friend")
    public static void friendGetsOneSpareMeal(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos = site(t);
        var donor = person(t, pos);
        var friend = person(t, pos.east(2));
        var other = person(t, pos.east());
        donor.getInventory().setItem(0, new ItemStack(Items.BREAD, 3));
        for (int i = 0; i < 3; i++) donor.mind.receipt(friend, true);
        donor.getPersistentData().getCompound(HandMind.KEY).putInt("Care", 0);
        donor.setYHeadRot(-90);
        donor.mind.social.idle(t.getLevel(), HandEntity.class,
                h -> h == friend || h == other ? h.mind.social : null);
        t.assertTrue(friend.getInventory().countItem(Items.BREAD) == 1 && other.getInventory().isEmpty()
                && donor.getInventory().countItem(Items.BREAD) == 2, "Did not prefer the hungry friend or kept no reserve");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="life_news")
    public static void firstHandWarningsStayLocalAndExpire(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos = site(t);
        var speaker = person(t, pos);
        var receiver = person(t, pos.east(2));
        var attacker = t.spawnWithNoFreeWill(EntityType.HUSK, pos.west());
        speaker.mind.social.offended(attacker, false);
        attacker.discard();
        double baseline = receiver.mind.social.risk();
        meet(t, speaker, receiver);
        var heard = receiver.getPersistentData().getCompound(HandMind.KEY).getCompound("Life").getCompound("Heard");
        t.assertTrue(heard.hasUUID("Source") && heard.getUUID("Source").equals(speaker.getUUID())
                && receiver.mind.bond(attacker.getUUID()) == 0 && receiver.getTarget() == null
                && receiver.mind.social.risk() > baseline && receiver.mind.report().contains("附近发生过袭击"),
                "Warning lost its source, triggered aggression or had no effect");
        var third = person(t, pos.east(3));
        receiver.getPersistentData().getCompound(HandMind.KEY).remove("NextTalk");
        meet(t, receiver, third);
        t.assertTrue(third.mind.bond(receiver.getUUID()) > 0 && !third.mind.report().contains("听说"),
                "Hearsay was passed on again");
        double warned = receiver.mind.social.risk();
        heard.putLong("When", t.getLevel().getGameTime() - 2401);
        t.assertTrue(receiver.mind.social.risk() < warned && !receiver.mind.report().contains("听说"),
                "An old rumor still changes risk");
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="life_day")
    public static void daytimeHobbyAndNightRest(GameTestHelper t) {
        var pos = site(t);
        var reader = person(t, pos);
        reader.mind.report();
        var book = reader.getPersistentData().getCompound(HandMind.KEY).getCompound("Life");
        book.putString("Hobby", "读书");
        t.setBlock(pos.east(2), Blocks.BOOKSHELF);
        t.getLevel().setDayTime(7900);
        reader.mind.social.idle(t.getLevel(), HandEntity.class, h -> null);
        t.assertTrue(reader.mind.report().contains("看书") && book.getInt("Practice") == 1
                && reader.mind.social.mood() > 0, "Reading did not depend on a physical bookshelf");
        t.assertBlockPresent(Blocks.BOOKSHELF, pos.east(2));
        var sleeper = person(t, pos.south());
        var b = person(t, pos.south().east());
        t.getLevel().setDayTime(14000);
        meet(t, sleeper, b);
        t.assertTrue(sleeper.mind.report().contains("休息") && sleeper.mind.bond(b.getUUID()) == 0, "Night socializing");
        t.getLevel().setDayTime(3000);
        t.succeed();
    }

    @GameTest(template="hand_meadow", batch="life_stroll", timeoutTicks=240)
    public static void walksForBarterAndRechecksStock(GameTestHelper t) {
        var pos = site(t);
        var a = person(t, pos.west(2));
        var b = person(t, pos.east(2));
        a.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.35);
        a.getInventory().setItem(0, new ItemStack(Items.BREAD, 4));
        b.getInventory().setItem(0, new ItemStack(Items.CARROT, 4));
        var start = a.position();
        t.onEachTick(() -> {
            t.getLevel().setDayTime(3000);
            a.setYHeadRot(-90);
            a.setXRot(0);
            // Zero speed alone still lets the vanilla villager brain start a random walk.
            // Keep only the counterparty at its stall. The buyer has to navigate on its own.
            b.getNavigation().stop();
            b.setYHeadRot(-90);
        });
        t.startSequence().thenIdle(6).thenExecute(() -> {
            a.getNavigation().stop();
            t.assertTrue(a.distanceToSqr(b) > 9, "Fixture moved too close");
            meet(t, a, b);
            t.assertTrue(a.getInventory().countItem(Items.BREAD) == 4 && b.getInventory().countItem(Items.CARROT) == 4,
                    "Items moved at a distance " + a.getInventory() + " " + b.getInventory());
            t.assertTrue(a.mind.report().contains("去找同伴换物"),
                    "No plan " + a.position() + " " + b.position() + " free=" + a.atLeisure(t.getLevel()) + ","
                            + b.atLeisure(t.getLevel()) + " paths=" + a.getNavigation().isDone() + ","
                            + b.getNavigation().isDone() + " " + a.mind.report() + " " + b.mind.report());
            b.getInventory().setItem(0, new ItemStack(Items.APPLE, 3));
        }).thenWaitUntil(() -> t.assertTrue(a.position().distanceTo(start) > .8 && a.distanceToSqr(b) <= 9
                && a.getInventory().countItem(Items.CARROT) == 0 && a.getInventory().countItem(Items.APPLE) == 1
                && b.getInventory().countItem(Items.BREAD) == 1 && b.getInventory().countItem(Items.APPLE) == 2,
                "No close-range exchange after stock change " + a.position() + " " + b.position()
                        + " " + a.getInventory() + " " + b.getInventory() + " " + a.mind.report())).thenSucceed();
    }

    @GameTest(template="hand_meadow", batch="life_busy")
    public static void passingWorkerKeepsItsRoute(GameTestHelper t) {
        t.getLevel().setDayTime(3000);
        var pos = site(t);
        var a = person(t, pos);
        var b = person(t, pos.east());
        a.getInventory().setItem(0, new ItemStack(Items.BREAD, 4));
        b.getInventory().setItem(0, new ItemStack(Items.CARROT, 4));
        b.setOnGround(true);
        var route = b.getNavigation().createPath(t.absolutePos(pos.east().north(3)), 0);
        t.assertTrue(route != null && b.getNavigation().moveTo(route, .85), "No route for busy merchant");
        meet(t, a, b);
        t.assertTrue(b.getNavigation().getPath() == route && !b.getNavigation().isDone()
                && a.getInventory().countItem(Items.BREAD) == 4 && b.getInventory().countItem(Items.CARROT) == 4
                && a.mind.bond(b.getUUID()) == 0, "Overrode a work route or exchanged with a busy peer");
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
        var owner = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(t.getLevel());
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
