package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import cn.minerealms.ImmersiveAstra.storage.NpcDeliberation;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentCivicTests {
    // Exercise the actual registry (including the two exchange-specific brains).
    // Some classes also implement hostile fauna with a null resident profile.
    @GameTest(template="drift_empty",batch="allCivilizations")
    public static void residentRoster(GameTestHelper t) {
        // The empty template contains no floor. Keep both speakers inside the
        // same loaded section, away from the edge of neighboring test fixtures.
        var center=t.absolutePos(new BlockPos(18,3,15));
        var place=center.offset(6-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        for (var p:BlockPos.betweenClosed(place.offset(-2,-1,-2),place.offset(4,-1,2))) {
            t.getLevel().setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            for (int h=1;h<=4;h++) t.getLevel().setBlockAndUpdate(p.above(h),Blocks.AIR.defaultBlockState());
        }
        var level=t.getLevel();
        var chunk=new net.minecraft.world.level.ChunkPos(place);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        // A block-accessible chunk can still have an inactive entity section.
        // Wait for the actual index before the one-time, all-species perception pass.
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(place)
                && level.areEntitiesLoaded(chunk.toLong()),"Resident section is not active "+chunk))
                .thenExecute(()->{
                    try {checkRoster(t,place);}
                    finally {if (forced) level.setChunkForced(chunk.x,chunk.z,false);}
                }).thenSucceed();
    }

    private static void checkRoster(GameTestHelper t,BlockPos place) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var seen=new java.util.TreeSet<String>();
        for (var entry:net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            if (!IA.MODID.equals(id.getNamespace())) continue;
            var type=entry.getValue();
            if (!net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type)) continue;
            if (!(type.create(level) instanceof PathfinderMob resident)) continue;
            var mind=ResidentBehavior.social(resident);
            if (mind==null) continue;
            // The registry check observes memory events, not eligibility for a trade or a job.
            // Only same-species peers are used, including guards, leaders and hostile groups.
            var teacher=(PathfinderMob)type.create(level);
            var client=(PathfinderMob)type.create(level);
            var guide=new ResidentMind(teacher);
            var partner=new ResidentMind(client);
            var pupil=new ResidentMind(resident);
            resident.moveTo(place.east(2),90,0);
            resident.setYHeadRot(90);
            resident.setOnGround(true);
            teacher.moveTo(place,-90,0);
            teacher.setOnGround(true);
            teacher.setYHeadRot(-90);
            teacher.setXRot(0);
            boolean volunteer=ResidentBehavior.volunteer(resident);
            t.assertTrue(level.addFreshEntity(resident),"Could not index "+id);
            for (int i=0;i<3;i++) guide.social.receipt(mind,true);
            guide.route(place,place.north(6),true,4);
            var candidates=new java.util.HashSet<PathfinderMob>();
            guide.social.idle(level,PathfinderMob.class,h->{
                candidates.add(h);
                return h==resident?mind:null;
            });
            pupil.route(place,place.north(6),true,5);
            double credit=pupil.mentorWeight(teacher.getUUID(),"Road","");
            t.assertTrue(credit>1 && pupil.mentorWeight(teacher.getUUID(),"Plan","REPAIR")==1,
                    "Missing subject-specific validation "+id+" candidates="+candidates.size()
                            +" indexed="+candidates.contains(resident)+" visible="+teacher.hasLineOfSight(resident)
                            +"/"+resident.hasLineOfSight(teacher)+" place="+place+" "+mind.report()
                            +" teacher="+guide.social.report());
            guide.social.helped(mind);
            t.assertTrue(mind.feeling().equals("感激"),"No visible gratitude "+id);
            var display=cn.minerealms.ImmersiveAstra.storage.ResidentPose.read(resident);
            t.assertTrue(display.mood().equals("RESCUE") && display.intensity()>0,
                    "No public expression for "+id+" "+display);
            partner.social.receipt(mind,false);
            var ledger=resident.getPersistentData().getCompound("AstraResidentLessons");
            var bonds=ledger.getCompound("Bonds");
            t.assertTrue(bonds.getCompound(teacher.getUUID().toString()).contains("Rescued")
                    && bonds.getCompound(client.getUUID().toString()).contains("Apology")
                    && !ledger.getCompound("Life").contains("Bought"),"Wrong beneficiary or fictitious trade "+id);
            var report=mind.report();
            t.assertTrue(report.contains("心情") && report.contains("作息") && report.contains("生涯")
                    && report.contains("亲属"),"Incomplete life record "+id);
            NpcDeliberation.outcome(resident,"HAUL",true,40);
            NpcDeliberation.outcome(resident,"SUPPLY",true,30);
            NpcDeliberation.consider(resident,"核对物资","先检查库存。",true);
            var biography=mind.biography();
            t.assertTrue(biography.contains("朋友") && biography.contains("经历"),"Incomplete biography "+id);
            cn.minerealms.ImmersiveAstra.storage.NpcReasoning.failed(resident,"HAUL",place,
                    cn.minerealms.ImmersiveAstra.storage.NpcReasoning.Cause.PATH);
            var backup=resident.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            resident.discard();
            var restored=(PathfinderMob)type.create(level);
            restored.load(backup);
            var next=ResidentBehavior.social(restored);
            t.assertTrue(NpcDeliberation.familiarity(restored,"MAKE")>0
                    && NpcDeliberation.familiarity(restored,"REPAIR")==0
                    && NpcDeliberation.report(restored).contains("核对物资")
                    && next.biography().equals(biography),"Lost individual decision history "+id);
            t.assertTrue(cn.minerealms.ImmersiveAstra.storage.NpcReasoning.risk(restored,"HAUL",place)>0
                    && cn.minerealms.ImmersiveAstra.storage.NpcReasoning.risk(restored,"AID",place)==0,"Lost context "+id);
            cn.minerealms.ImmersiveAstra.storage.NpcReasoning.verified(restored,"HAUL",place);
            t.assertTrue(cn.minerealms.ImmersiveAstra.storage.NpcReasoning.risk(restored,"HAUL",place)==0,"Stale risk "+id);
            var reloaded=cn.minerealms.ImmersiveAstra.storage.ResidentPose.read(restored);
            t.assertTrue(reloaded.mood().equals("RESCUE") && reloaded.gesture().equals("NONE") && !reloaded.speaking(),
                    "Missing expression or replayed transient motion "+id);
            t.assertTrue(next!=null && next.feeling().equals("感激") && next.report().equals(report)
                    && new ResidentMind(restored).mentorWeight(teacher.getUUID(),"Road","")==credit,
                    "Lost personal history "+id);
            var after=restored.getPersistentData().getCompound("AstraResidentLessons");
            var ties=after.getCompound("Bonds");
            next.helped(guide.social);
            t.assertTrue(after.getCompound("Biography").contains("报恩")
                    && !ties.getCompound(teacher.getUUID().toString()).contains("Rescued")
                    && ties.getCompound(client.getUUID().toString()).contains("Apology"),
                    "Repayment settled the wrong obligation "+id);
            next.helped(partner.social);
            t.assertTrue(after.getCompound("Biography").contains("和解")
                    && !ties.getCompound(client.getUUID().toString()).contains("Apology")
                    && ResidentBehavior.volunteer(restored)==volunteer && restored.getTarget()==null
                    && after.getCompound("Life").getInt("Bought")==0,"Changed duty or lost amends "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.containsAll(java.util.List.of("lunar_villager","pump_engineer","venus_resident",
                "mercury_solar_clerk","europa_medusan","proxima_ant_grower","proxima_fungal_guard",
                "mars_city_grower","interstellar_banker")),"Missing civilization "+seen);
        t.assertTrue(seen.size()>=33,"Dropped resident profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT80_RELOAD count={} goals=true biography=true skillTransfer=true",seen.size());
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT58_MEMORIES count={} road=true repayment=true reconciliation=true emotionReload=true",seen.size());
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT40_PROFILES count={} types={}",seen.size(),seen);
    }

    @GameTest(template="drift_empty",batch="foreign38")
    public static void foreignRelations(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var home=new BlockPos(4,3,4);
        for (var p:BlockPos.betweenClosed(home.offset(-1,-1,-1),home.offset(4,-1,1)))
            t.setBlock(p,Blocks.STONE);
        var martian=t.spawn(Civilization.PORTER.get(),home);
        var lunar=t.spawn(LunarVillage.VILLAGER.get(),home.east(2));
        martian.restrictTo(t.absolutePos(home),12);
        lunar.restrictTo(t.absolutePos(home.east(2)),12);
        var a=ResidentBehavior.social(martian);
        var b=ResidentBehavior.social(lunar);
        t.assertTrue(a!=null && b!=null,"Missing resident social profiles");
        a.idle(level,PathfinderMob.class,m->null);
        b.idle(level,PathfinderMob.class,m->null);
        t.assertTrue(a.report().contains("外交 初识") && b.report().contains("外交 初识")
                && !a.friend(lunar.getUUID()) && !b.friend(martian.getUUID()),"Treaty without meeting or unauthorized friendship "+a.report()+" / "+b.report());
        // Advance only contact/skill cooldowns, leaving the server clock and all other settlements untouched.
        var ledger=level.getDataStorage().<net.minecraft.world.level.saveddata.SavedData>get(tag->null,"astra_civil_contacts_v1");
        var store=(net.minecraft.nbt.CompoundTag)((java.util.function.Supplier<?>)ledger).get();
        String left=martian.getPersistentData().getCompound("AstraCivicVisit").getString("Town");
        String right=lunar.getPersistentData().getCompound("AstraCivicVisit").getString("Town");
        var city=store.getCompound(left);
        var town=store.getCompound(right);
        for (int i=0;i<4;i++) {
            city.remove("At救护");
            a.helped(b);
        }
        t.assertTrue(a.medical() && !b.medical(),"Field practice did not stay local");
        for (int i=2;i<=3;i++) {
            city.getCompound("Links").getCompound(right).putLong("At",level.getGameTime()-1201);
            town.getCompound("Links").getCompound(left).putLong("At",level.getGameTime()-1201);
            var next=t.spawn(Civilization.PORTER.get(),home.south());
            next.restrictTo(t.absolutePos(home),12);
            ResidentBehavior.social(next).idle(level,PathfinderMob.class,m->null);
            next.discard();
            t.assertTrue(a.report().contains(i==2?"互通需求":"互授技艺"),"Unchanged relationship "+a.report());
        }
        t.assertTrue(town.getInt("救护")==1 && !b.medical(),"Invalid knowledge transfer");
        b.offended(martian,false);
        t.assertTrue(b.report().contains("暂停往来")
                && lunar.getTarget()==null && martian.getTarget()==null,"Direct harm failed to freeze exchange");
        t.succeed();
    }
}
