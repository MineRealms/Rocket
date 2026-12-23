package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentCallingTests {
    @GameTest(template="drift_empty",batch="mentor56")
    public static void teachersBySubject(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var base=new BlockPos(4,3,5);
        var tutor=t.spawn(Civilization.PORTER.get(),base);
        var pupil=t.spawn(Civilization.PORTER.get(),base.east(2));
        var alternate=t.spawn(Civilization.PORTER.get(),base.south(2));
        var teacher=new ResidentMind(tutor);
        var student=new ResidentMind(pupil);
        var home=t.absolutePos(base);
        var shelf=home.east(8);
        for (int i=0;i<3;i++) teacher.social.receipt(student.social,true);
        teacher.route(home,shelf,true,5);
        teacher.result("REPAIR",true,15);
        teacher.result("FARM",true,16);
        for (int i=0;i<3;i++) {
            for (var who:new PathfinderMob[]{tutor,pupil}) {
                var other=who==tutor?pupil:tutor;
                var journal=who.getPersistentData().getCompound("AstraResidentLessons");
                journal.remove("NextTalk");
                journal.getCompound("Bonds").getCompound(other.getUUID().toString()).remove("Talked");
            }
            tutor.setYHeadRot(-90);
            tutor.setXRot(0);
            new ResidentMind(tutor).social.idle(level,PathfinderMob.class,h->h==pupil?student.social:null);
        }
        var book=pupil.getPersistentData().getCompound("AstraResidentLessons");
        t.assertTrue(book.getCompound("Advice").size()==3 && !book.contains("Mentors"),"Advice counted as work "+book);
        student.route(home,shelf,true,6);
        student.result("REPAIR",true,240);
        student.result("FARM",false,3);
        var who=tutor.getUUID();
        t.assertTrue(student.mentorWeight(who,"Road","")>1 && student.mentorWeight(who,"Plan","REPAIR")<1
                && student.mentorWeight(who,"Plan","FARM")==1
                && student.mentorWeight(alternate.getUUID(),"Plan","REPAIR")==1
                && student.social.report().contains("原因未明"),"Wrong teacher penalized or failure blamed without evidence "+book);
        var previous=student.mentorWeight(who,"Road","");
        student.route(home,shelf,false,17);
        var restored=Civilization.PORTER.get().create(level);
        restored.load(pupil.saveWithoutId(new CompoundTag()));
        var after=new ResidentMind(restored);
        t.assertTrue(previous==after.mentorWeight(who,"Road","") && after.mentorWeight(who,"Plan","REPAIR")<1
                && book.getCompound("Advice").isEmpty(),"Reused old advice or forgot counterexample");
        t.succeed();
    }

    @GameTest(template="drift_empty",batch="mentor48")
    public static void mentorTrial(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var pos=new BlockPos(3,3,5);
        var tutor=t.spawn(Civilization.PORTER.get(),pos);
        var student=t.spawn(Civilization.PORTER.get(),pos.east(2));
        var peer=t.spawn(Civilization.PORTER.get(),pos.east(4));
        var master=ResidentBehavior.social(tutor);
        var apprentice=ResidentBehavior.social(student);
        var second=ResidentBehavior.social(peer);
        for (int i=0;i<3;i++) {
            master.receipt(apprentice,true);
            master.receipt(second,true);
        }
        var a=new ResidentMind(tutor);
        var b=new ResidentMind(student);
        var c=new ResidentMind(peer);
        a.result("REPAIR",true,24);
        double before=apprentice.workPreference("REPAIR");
        for (var who:new PathfinderMob[]{student,peer}) {
            // Use two independent pupils without skipping the teacher's meeting interval.
            tutor.setYHeadRot(-90);
            tutor.setXRot(0);
            if (who==peer) {
                tutor.setPos(student.position());
                tutor.getPersistentData().getCompound("AstraResidentLessons").remove("NextTalk");
            }
            new ResidentMind(tutor).social.idle(level,PathfinderMob.class,h->h==who?ResidentBehavior.social(h):null);
            var view=ResidentBehavior.social(who);
            t.assertTrue(view.report().contains("等自己实践再判断") && view.workPreference("REPAIR")==before
                    && !who.getPersistentData().getCompound("AstraResidentLessons").contains("Plan"),
                    "Advice became personal work or never arrived "+view.report());
        }
        b.result("REPAIR",true,21);
        c.result("REPAIR",false,30);
        t.assertTrue(apprentice.report().contains("亲试完成") && second.report().contains("亲试受阻")
                && apprentice.workPreference("REPAIR")>second.workPreference("REPAIR")
                && b.workCost("REPAIR",student.blockPosition())<c.workCost("REPAIR",peer.blockPosition()),
                "Own trials did not change behaviour");
        var saved=student.saveWithoutId(new CompoundTag());
        var restored=Civilization.PORTER.get().create(level);
        restored.load(saved);
        t.assertTrue(ResidentBehavior.social(restored).report().contains("亲试完成")
                && ResidentBehavior.social(restored).workPreference("REPAIR")>before,"Lost apprenticeship at reload");
        t.succeed();
    }

    @GameTest(template="drift_empty",batch="market50")
    public static void tradeByContact(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        level.updateSkyBrightness();
        var spot=new BlockPos(3,3,4);
        var home=t.absolutePos(spot);
        // A different household represents each town on its second visit.
        // The two travellers have never met, so only civic trust can unlock the sale.
        for (int visit=1;visit<=2;visit++) {
            var seller=t.spawn(LunarVillage.VILLAGER.get(),spot);
            var buyer=t.spawn(Civilization.PORTER.get(),spot.east(2));
            seller.restrictTo(home,8);
            buyer.restrictTo(home.east(2),8);
            var food=ResidentBehavior.of(seller).inventory();
            var cash=ResidentBehavior.of(buyer).inventory();
            food.clearContent();
            cash.clearContent();
            food.setItem(0,new ItemStack(Items.BREAD,8));
            var budget=new ItemStack(Items.EMERALD,2);
            t.assertTrue(ResidentBehavior.sponsor(buyer,budget) && ResidentBehavior.sponsor(buyer,budget)
                    && budget.isEmpty(),"Could not assign real market budget");
            ResidentBehavior.social(seller).idle(level,PathfinderMob.class,h->null);
            ResidentBehavior.social(buyer).idle(level,PathfinderMob.class,h->null);
            int paid=food.countItem(Items.EMERALD);
            int bought=cash.countItem(Items.BREAD);
            t.assertTrue(bought==visit-1 && food.countItem(Items.BREAD)==8-bought
                    && cash.countItem(Items.EMERALD)==2-paid && (visit==1?paid==0:paid>0),
                    "Incorrect interplanetary barter visit="+visit+" bags="+food+" / "+cash
                        +" buyer="+ResidentBehavior.social(buyer).report());
            if (visit==1) {
                var ledger=level.getDataStorage().<net.minecraft.world.level.saveddata.SavedData>get(tag->null,"astra_civil_contacts_v1");
                var towns=(CompoundTag)((java.util.function.Supplier<?>)ledger).get();
                String a=seller.getPersistentData().getCompound("AstraCivicVisit").getString("Town");
                String b=buyer.getPersistentData().getCompound("AstraCivicVisit").getString("Town");
                for (var code:java.util.List.of(a,b)) {
                    var link=towns.getCompound(code).getCompound("Links").getCompound(code.equals(a)?b:a);
                    t.assertTrue(link.getInt("Trust")==1,"Missing first handshake "+code);
                    link.putLong("At",level.getGameTime()-1201);
                }
            } else {
                var wallet=buyer.getPersistentData().getCompound("AstraResidentLessons").getCompound("Life");
                var vendor=seller.getPersistentData().getCompound("AstraResidentLessons").getCompound("Life");
                t.assertTrue(wallet.getLong("CoinsPaid")==paid && vendor.getLong("CoinsEarned")==paid,
                        "Paid sale and saved coins disagree");
                com.mojang.logging.LogUtils.getLogger().info("CIVIC50_SALE_OK contacts=2 bread={} emeralds={}",bought,paid);
            }
            seller.discard();
            buyer.discard();
        }
        t.succeed();
    }

    @GameTest(template="drift_empty",batch="wake50")
    public static void cultureAndWake(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(7900);
        var p=new BlockPos(3,3,4);
        var cultures=java.util.Map.of("proxima_ant_grower","蚁穴","mercury_solar_clerk","水星",
                "proxima_fungal_guard","蕈城","europa_medusan","木卫二","venus_resident","金星");
        for (var entry:cultures.entrySet()) {
            var type=net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(IA.MODID,entry.getKey()));
            t.assertTrue(type!=null,"Missing "+entry.getKey());
            var actor=(PathfinderMob)type.create(level);
            var outlook=ResidentBehavior.social(actor).outlook();
            t.assertTrue(outlook.contains(entry.getValue()),"Wrong culture for "+entry.getKey()+" "+outlook);
            actor.setHealth(actor.getMaxHealth()*.5f);
            var view=ResidentBehavior.social(actor);
            view.idle(level,PathfinderMob.class,h->null);
            t.assertTrue(view.report().contains("疗养") && actor.getTarget()==null,
                    "Injury did not take priority "+entry.getKey()+" "+view.report());
        }
        var lunar=t.spawn(LunarVillage.VILLAGER.get(),p);
        var mars=t.spawn(Civilization.PORTER.get(),p.east(2));
        var one=ResidentBehavior.social(lunar);
        var two=ResidentBehavior.social(mars);
        t.assertTrue(one.outlook().contains("月球") && two.outlook().contains("火星")
                && one.report().contains("作息 备勤") && two.report().contains("作息 会友"),
                "Civilizations share one timetable "+one.report()+" / "+two.report());
        for (var actor:new PathfinderMob[]{lunar,mars}) {
            var bag=ResidentBehavior.of(actor).inventory();
            bag.clearContent();
            bag.setItem(0,new ItemStack(Items.BREAD,2));
            bag.setItem(1,new ItemStack(Items.WHEAT,3));
            t.setBlock(actor==lunar?p.north():p.east(2).north(),Blocks.CRAFTING_TABLE);
            ResidentBehavior.social(actor).idle(level,PathfinderMob.class,h->null);
            t.assertTrue(bag.countItem(Items.BREAD)==(actor==lunar?3:2) && bag.countItem(Items.WHEAT)==(actor==lunar?0:3),
                    "Same reserves ignored differing customs "+ResidentBehavior.social(actor).report());
        }
        for (int i=0;i<3;i++) one.receipt(two,true);
        one.life.surroundings(level);
        var book=lunar.getPersistentData().getCompound("AstraResidentLessons");
        book.getCompound("Life").putLong("Attended",level.getGameTime()-48001);
        var archived=lunar.saveWithoutId(new CompoundTag());
        var restored=LunarVillage.VILLAGER.get().create(level);
        restored.load(archived);
        var social=ResidentBehavior.social(restored);
        var bag=ResidentBehavior.of(restored).inventory();
        int bread=bag.countItem(Items.BREAD);
        int bond=social.bond(mars.getUUID());
        social.life.surroundings(level);
        social.life.surroundings(level);
        t.assertTrue(social.report().contains("离开 2 天") && social.report().contains("待核对随身物资")
                && social.bond(mars.getUUID())==bond && bag.countItem(Items.BREAD)==bread,
                "Missing return accounting or fabricated encounters "+social.report());
        social.idle(level,PathfinderMob.class,h->null);
        t.assertTrue(social.report().contains("已复点随身物资") && bag.countItem(Items.BREAD)==bread
                && social.bond(mars.getUUID())==bond,"Return replayed work "+social.report());
        t.succeed();
    }
}
