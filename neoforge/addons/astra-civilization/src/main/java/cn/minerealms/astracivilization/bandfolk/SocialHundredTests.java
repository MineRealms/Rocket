package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class SocialHundredTests {
    private static CompoundTag mind(HandEntity actor) {
        actor.mind.social.mood();
        return actor.getPersistentData().getCompound(HandMind.KEY);
    }

    private static HandEntity person(GameTestHelper t,BandData.Profession occupation,String trait) {
        var actor=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        actor.setProfession(occupation);
        actor.setHomeVillage(t.absolutePos(BlockPos.ZERO).asLong());
        var d=mind(actor);
        for (String key:List.of("Sociability","Care","Caution","Curiosity","Patience"))
            d.putInt(key,key.equals(trait)?100:0);
        return actor;
    }

    @GameTest(template="hand_meadow",batch="social100_life")
    public static void deliveryAmbitionSurvivesSetbacksAndGraduation(GameTestHelper t) {
        var courier=person(t,BandData.Profession.HAULER,"Patience");
        var client=person(t,BandData.Profession.HAULER,"Care");
        var social=courier.mind.social;
        var request=client.mind.social;
        double start=courier.mind.assignmentCost(HandMind.Skill.DELIVER);
        t.assertTrue(social.goalCost("crew/协作补缺")<0 && request.goalCost("救援")<0
                && social.goalCost("未知")==0 && social.goalCost("AID")==0,"Occupation overrode individual traits");
        request.receipt(social,false);
        var p=mind(courier).getCompound("Ambition");
        t.assertTrue(p.getInt("Days")==0 && social.goalCost("HAUL")>0
                && courier.mind.assignmentCost(HandMind.Skill.DELIVER)>start,"Delay counted as progress");
        for (int i=0;i<12;i++) request.receipt(social,true);
        t.assertTrue(p.getInt("Days")==1 && social.goalCost("DELIVER")<0
                && !p.contains("Setback") && social.biography().contains("1/4"),"Batch counted as a career "+p);
        // Age only the timestamp. Neither a large gap nor a daylight change grants progress.
        p.putLong("Day",Math.floorDiv(t.getLevel().getGameTime(),24000L)-12);
        t.getLevel().setDayTime(7900);
        var copy=(HandEntity)EntityType.VILLAGER.create(t.getLevel());
        copy.load(courier.saveWithoutId(new CompoundTag()));
        t.assertTrue(copy.mind.social.biography().equals(social.biography()),"Offline progress or lost goal");
        var saved=mind(copy).getCompound("Ambition");
        for (int i=0;i<3;i++) {
            saved.putLong("Day",Math.floorDiv(t.getLevel().getGameTime(),24000L)-1);
            request.receipt(copy.mind.social,true);
        }
        t.assertTrue(saved.getCompound("Achieved").getInt("DELIVER")==1 && saved.getInt("Days")==0
                && !saved.getString("Field").equals("DELIVER") && copy.mind.social.goalCost("DELIVER")==-.35
                && copy.mind.social.biography().contains("如愿") && copy.jobs.freight.isEmpty()
                && copy.commander()==null,"Graduation forgot experience or granted a job "+saved);
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social100_roles")
    public static void farmingInterestBreaksOnlyEligibleTies(GameTestHelper t) {
        var applicants=new java.util.ArrayList<HandEntity>();
        for (int i=0;i<6;i++) applicants.add(person(t,BandData.Profession.TRADER,"Sociability"));
        applicants.sort(java.util.Comparator.comparing(HandEntity::getUUID));
        // The old UUID tiebreak would put this person last. Nobody has a farming job yet.
        var willing=applicants.get(5);
        var d=mind(willing);
        d.putInt("Sociability",0);
        d.putInt("Patience",100);
        d.putInt("Care",25);
        t.assertTrue(willing.mind.social.goalCost("FARM")<0
                && applicants.get(0).mind.social.goalCost("FARM")==0,"Volunteers have no distinct preferences");
        var chosen=VillageFarming.balance(applicants);
        long growers=applicants.stream().filter(h->h.profession()==BandData.Profession.FARMHAND).count();
        if (BandConfig.get().legacyVillageAutonomy) {
            t.assertTrue(chosen==willing && growers==1,"Ignored the interested volunteer or overfilled the quota");
        } else t.assertTrue(chosen==null && growers==0,"Personal ambition overrode strict mode");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social100_routine")
    public static void idleProjectLeavesHobbyAndGardenIntact(GameTestHelper t) {
        var p=new BlockPos(4,3,4);
        var farmer=person(t,BandData.Profession.FARMHAND,"Patience");
        farmer.moveTo(t.absolutePos(p),-90,0);
        var level=t.getLevel();
        level.setDayTime(7900);
        for (var pos:BlockPos.betweenClosed(p,p.east(2))) {
            t.setBlock(pos.below(),Blocks.DIRT);
            t.setBlock(pos,Blocks.AIR);
            t.setBlock(pos.above(),Blocks.AIR);
        }
        t.setBlock(p.east(),Blocks.BOOKSHELF);
        t.setBlock(p.south().below(),Blocks.DIRT);
        t.setBlock(p.south(),Blocks.DANDELION);
        var social=farmer.mind.social;
        social.biography();
        var life=mind(farmer).getCompound("Life");
        life.putString("Hobby","读书");
        social.idle(level,HandEntity.class,h->null);
        t.assertTrue(life.getString("Last").equals("看书"),"Original hobby displaced "+life);
        life.remove("NextActivity");
        new HandMind(farmer).social.idle(level,HandEntity.class,h->null);
        t.assertTrue(life.getString("Last").equals("观察花草") && life.getString("Hobby").equals("读书")
                && mind(farmer).getCompound("Ambition").getInt("Days")==0
                && !mind(farmer).contains("Interests"),"Observation became real work "+life);
        t.assertBlockPresent(Blocks.DANDELION,p.south());
        t.assertBlockPresent(Blocks.BOOKSHELF,p.east());
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="social100_trust")
    public static void exchangedPlansRequireFamiliarityAndCurrentCommunity(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var pos=t.absolutePos(new BlockPos(4,3,4));
        var chunk=new net.minecraft.world.level.ChunkPos(pos);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(pos)
                && level.areEntitiesLoaded(chunk.toLong()),"Resident section not ready"))
                .thenExecute(()->{
                    var helper=person(t,BandData.Profession.TRADER,"Care");
                    var peer=person(t,BandData.Profession.HAULER,"Patience");
                    try {
                        helper.moveTo(pos.west(),-90,0);
                        helper.setYHeadRot(-90);
                        peer.moveTo(pos,90,0);
                        t.assertTrue(level.addFreshEntity(peer),"Not indexed");
                        var view=helper.mind.social;
                        for (int i=0;i<3;i++) view.receipt(peer.mind.social,true);
                        var tie=mind(helper).getCompound("Bonds").getCompound(peer.getUUID().toString());
                        t.assertTrue(!tie.contains("Discussed") && view.partnerGoalCost(peer.getUUID(),"协产")==0,
                                "Delivery read a private plan");
                        view.idle(level,HandEntity.class,h->h==peer?peer.mind.social:null);
                        double cost=view.careCost(peer);
                        int trust=view.bond(peer.getUUID());
                        t.assertTrue(tie.getCompound("Discussed").getString("Field").equals("DELIVER")
                                && view.goalCost("AID")<0 && view.partnerGoalCost(peer.getUUID(),"协产")<0
                                && view.partnerGoalCost(peer.getUUID(),"供氧")==0
                                && view.partnerGoalCost(helper.getUUID(),"协产")==0,"Friends never exchanged plans "+tie);
                        var note=tie.getCompound("Discussed");
                        note.putLong("At",level.getGameTime()-7*24000L);
                        t.assertTrue(view.partnerGoalCost(peer.getUUID(),"协产")==0,"Stale plan");
                        note.putLong("At",level.getGameTime());
                        view.membership(()->"Town/changed",true);
                        t.assertTrue(view.careCost(peer)>cost && view.bond(peer.getUUID())==trust
                                && view.partnerGoalCost(peer.getUUID(),"协产")==0
                                && peer.getHealth()==peer.getMaxHealth() && !view.preferredPartner(peer.getUUID()),
                                "Old introduction still active or invented treatment");
                    } finally {
                        peer.discard();
                        if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                    }
                }).thenSucceed();
    }
}
