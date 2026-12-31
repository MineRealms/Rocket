package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange;
import cn.minerealms.ImmersiveAstra.storage.NpcCombat;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentLearningTests {
    @GameTest(template="drift_empty",batch="resident_trade_advice")
    public static void merchantsShareDemandOnly(GameTestHelper t) {
        if (ResidentGameTests.warmingUp(t,ResidentLearningTests::merchantsShareDemandOnly)) return;
        var vendor=t.spawn(Exchange.TRADER.get(),new BlockPos(4,3,5));
        var peer=t.spawn(Exchange.TRADER.get(),new BlockPos(6,3,5));
        var offer=vendor.getOffers().get(0);
        var item=BuiltInRegistries.ITEM.getKey(offer.getResult().getItem()).toString();
        var stock=peer.getOffers().createTag();
        vendor.notifyTrade(offer);
        var memory=new ResidentMind(peer);
        t.assertTrue(memory.demand(item)==0,"Sale leaked before meeting");
        for (int i=0;i<3;i++) vendor.social().receipt(peer.social(),true);
        vendor.setYHeadRot(-90);
        vendor.setXRot(0);
        vendor.tickCount=120-Math.floorMod(vendor.getId(),40);
        ResidentGameTests.visit(vendor);
        t.assertTrue(memory.demand(item)>0 && memory.demand(item)<new ResidentMind(vendor).demand(item)
                && !peer.getPersistentData().getCompound("AstraResidentLessons").contains("Sales")
                && stock.equals(peer.getOffers().createTag()),"Advice changed listings or credited a sale");
        t.succeed();
    }

    @GameTest(template="drift_empty",batch="resident_tactics",timeoutTicks=50)
    public static void allyArrowChangesTactics(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        for (var p:BlockPos.betweenClosed(new BlockPos(1,2,1),new BlockPos(13,2,12))) t.setBlock(p,Blocks.STONE);
        // A test can straddle a chunk boundary. Spawn the participants only
        // once each chunk is ticking and its entity list has been loaded.
        var teacherAt=new BlockPos(4,3,5);
        var targetAt=new BlockPos(8,3,5);
        var observerAt=new BlockPos(6,3,9);
        t.startSequence().thenWaitUntil(()->{
            for (var local:java.util.List.of(teacherAt,targetAt,observerAt)) {
                var at=t.absolutePos(local);
                t.assertTrue(level.isPositionEntityTicking(at)
                        && level.areEntitiesLoaded(new net.minecraft.world.level.ChunkPos(at).toLong()),
                        "Waiting for the archery range "+at);
            }
        }).thenExecute(()->shootObservedArrow(t,teacherAt,targetAt,observerAt));
    }

    private static void shootObservedArrow(GameTestHelper t,BlockPos teacherAt,BlockPos targetAt,BlockPos observerAt) {
        var level=t.getLevel();
        var teacher=t.spawn(Civilization.PORTER.get(),teacherAt);
        var student=t.spawn(Civilization.PORTER.get(),observerAt);
        var enemy=t.spawnWithNoFreeWill(EntityType.HUSK,targetAt);
        var home=t.absolutePos(new BlockPos(6,3,6));
        teacher.restrictTo(home,12);
        student.restrictTo(home,12);
        teacher.setNoAi(true);
        student.setNoAi(true);
        t.startSequence().thenWaitUntil(()->{
            for (var participant:java.util.List.of(teacher,student,enemy))
                t.assertTrue(level.getEntitiesOfClass(PathfinderMob.class,participant.getBoundingBox()).contains(participant),
                        "Participant not indexed "+participant.blockPosition());
        }).thenExecute(()->{
            reset(teacher,t.absolutePos(teacherAt));
            reset(enemy,t.absolutePos(targetAt));
            teacher.setNoAi(false);
            student.setNoAi(false);
            var a=new ResidentMind(teacher);
            var b=new ResidentMind(student);
            for (int i=0;i<3;i++) a.social.receipt(b.social,true);
            var combat=new NpcCombat(student,java.util.List::of,(mob,p)->false);
            student.setPos(enemy.position().add(-4.12,0,0));
            t.assertTrue(combat.shouldCloseForMelee(enemy),"Bad baseline");
            reset(student,home.south(3));
            student.setYHeadRot(180);
            student.setXRot(0);
            teacher.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
            var arrow=new Arrow(level,teacher);
            arrow.setPos(teacher.position().add(0,1.2,0));
            // A husk can spawn as a baby. Aim at the actual hit box so both sizes
            // exercise the same damage and observation events.
            var aim=enemy.getBoundingBox().getCenter().subtract(arrow.position());
            arrow.shoot(aim.x,aim.y,aim.z,2.5f,0);
            level.addFreshEntity(arrow);
            // Tick the real projectile before a random look goal can turn the observer away.
            // The observer must see both living entities on the actual damage event.
            t.assertTrue(b.social.friend(teacher.getUUID()) && NpcCombat.canNotice(student,teacher)
                    && NpcCombat.canNotice(student,enemy),"Invalid observation setup");
            for (int i=0;i<4 && arrow.isAlive() && enemy.getHealth()==enemy.getMaxHealth();i++) arrow.tick();
            t.assertTrue(enemy.getHealth()<enemy.getMaxHealth(),"Arrow missed "+arrow.position()
                    +" alive="+arrow.isAlive()+" target="+enemy.getBoundingBox()+" hurt="+enemy.invulnerableTime
                    +" at="+level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                            enemy.getBoundingBox()).stream().map(x->x.getType().toString()).toList());
            enemy.setDeltaMovement(Vec3.ZERO);
            student.setPos(enemy.position().add(-4.12,0,0));
            var entry=student.getPersistentData().getCompound("AstraTactics").getCompound("Open");
            t.assertTrue(entry.getBoolean("Bow") && entry.getUUID("Teacher").equals(teacher.getUUID())
                    && !combat.shouldCloseForMelee(enemy),"No tactical transfer "+entry);
        }).thenSucceed();
    }

    private static void reset(PathfinderMob porter,BlockPos pos) {
        porter.getNavigation().stop();
        porter.setPos(Vec3.atBottomCenterOf(pos));
        porter.setDeltaMovement(Vec3.ZERO);
        porter.setOnGround(true);
    }

    @GameTest(template="drift_empty",batch="resident_reason")
    public static void compareApproaches(GameTestHelper t) {
        var actor=t.spawn(Civilization.PORTER.get(),new BlockPos(5,3,7));
        var start=actor.blockPosition();
        var shelf=start.east(6);
        var lesson=new ResidentMind(actor);
        lesson.route(start,shelf,false,14);
        t.assertTrue(lesson.routeCost(start,shelf.north())==0,"A single failure biased other shelves");
        lesson.route(start,shelf.south(),false,30);
        t.assertTrue(new ResidentMind(actor).routeCost(start,shelf.north())>0
                && lesson.routeCost(start,shelf.above())==0 && lesson.routeCost(start.west(12),shelf.north())==0,
                "Failure transfer crossed levels or approaches");
        lesson.route(start,shelf,true,17);
        t.assertTrue(lesson.routeCost(start,shelf.north())==0,"Actual arrival did not correct a guess");
        t.succeed();
    }

    @GameTest(template="drift_empty",batch="resident_shelf",timeoutTicks=640)
    public static void elevatedStore(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        for (var p:BlockPos.betweenClosed(new BlockPos(1,2,1),new BlockPos(13,2,12))) t.setBlock(p,Blocks.STONE);
        var home=t.absolutePos(new BlockPos(6,3,6));
        var shelf=home.east(4).south().above(2);
        level.setBlockAndUpdate(home,Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(shelf,Blocks.BARREL.defaultBlockState());
        var box=(Container)level.getBlockEntity(shelf);
        var porter=t.spawn(Civilization.PORTER.get(),new BlockPos(5,3,7));
        porter.restrictTo(home,12);
        var bag=porter.residentBehavior().inventory();
        t.startSequence().thenIdle(5).thenExecute(()->{
            reset(porter,home.south().west());
            var approach=cn.minerealms.ImmersiveAstra.storage.NpcStoragePath.approach(level,porter,shelf);
            t.assertTrue(approach!=null && approach.canReach()
                    && approach.getTarget().getY()==shelf.getY()-2,"No safe shelf approach");
            bag.addItem(new ItemStack(Items.DIAMOND));
        }).thenWaitUntil(()->t.assertTrue(box.countItem(Items.DIAMOND)==1 && bag.isEmpty(),
                "Porter could not use shelf "+porter.position())).thenSucceed();
    }

    @GameTest(template="drift_empty",batch="resident_mentor",timeoutTicks=640)
    public static void learnerTriesDetour(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        for (var p:BlockPos.betweenClosed(new BlockPos(1,2,1),new BlockPos(13,2,12))) t.setBlock(p,Blocks.STONE);
        var home=t.absolutePos(new BlockPos(6,3,6));
        var start=home.south();
        var near=start.west(4);
        var far=start.east(5);
        level.setBlockAndUpdate(home,Civilization.HOOFPRINTS.get().defaultBlockState());
        level.setBlockAndUpdate(near,Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(far,Blocks.BARREL.defaultBlockState());
        var local=(Container)level.getBlockEntity(near);
        var remote=(Container)level.getBlockEntity(far);
        var mentor=t.spawn(Civilization.PORTER.get(),new BlockPos(6,3,7));
        var pupil=t.spawn(Civilization.PORTER.get(),new BlockPos(6,3,9));
        mentor.restrictTo(home,12);
        pupil.restrictTo(home,12);
        pupil.setNoAi(true);
        var veteran=new ResidentMind(mentor);
        var newcomer=new ResidentMind(pupil);
        var bag=pupil.residentBehavior().inventory();
        for (var side:Direction.Plane.HORIZONTAL) for (int y=0;y<3;y++)
            level.setBlockAndUpdate(near.relative(side).above(y),Blocks.BARRIER.defaultBlockState());
        // Keep the decision origin fixed until the storage goal starts. The workers walk unassisted.
        boolean[] waiting={false,false};
        t.onEachTick(()->{
            if (mentor.residentBehavior().busy()) waiting[0]=false;
            if (pupil.residentBehavior().busy()) waiting[1]=false;
            if (waiting[0]) reset(mentor,start);
            if (waiting[1]) reset(pupil,start);
        });
        t.startSequence().thenIdle(6).thenExecute(()->{
            reset(mentor,start);
            waiting[0]=true;
            mentor.residentBehavior().inventory().addItem(new ItemStack(Items.DIAMOND));
        }).thenWaitUntil(()->t.assertTrue(remote.countItem(Items.DIAMOND)==1 && veteran.routeCost(start,near)>0
                && !mentor.residentBehavior().busy(),"Teacher never walked around the blockade"))
          .thenExecute(()->{
            for (var side:Direction.Plane.HORIZONTAL) for (int y=0;y<3;y++)
                level.setBlockAndUpdate(near.relative(side).above(y),Blocks.AIR.defaultBlockState());
            reset(mentor,start.west(2));
            mentor.setYHeadRot(-90);
            mentor.setXRot(0);
            pupil.setNoAi(false);
            reset(pupil,start);
            for (int i=0;i<3;i++) veteran.social.receipt(newcomer.social,true);
            t.assertTrue(newcomer.storeCost(near)<newcomer.storeCost(far),"Newcomer knew an unobserved road");
            veteran.social.idle(level,PathfinderMob.class,h->h==pupil?newcomer.social:null);
            t.assertTrue(newcomer.storeCost(near)>newcomer.storeCost(far) && bag.isEmpty()
                    && local.isEmpty() && remote.countItem(Items.DIAMOND)==1,"Advice did not change a ranking or moved goods");
            mentor.discard();
            waiting[1]=true;
            bag.addItem(new ItemStack(Items.DIAMOND));
          }).thenWaitUntil(()->t.assertTrue(remote.countItem(Items.DIAMOND)==2 && local.isEmpty()
                    && !pupil.residentBehavior().busy(),"Newcomer ignored the warning despite another open store"))
          .thenExecute(()->{
            for (int i=1;i<remote.getContainerSize();i++) remote.setItem(i,new ItemStack(Items.DIRT,64));
            remote.setItem(0,new ItemStack(Items.DIAMOND,64));
            reset(pupil,start);
            waiting[1]=true;
            bag.addItem(new ItemStack(Items.DIAMOND));
          }).thenWaitUntil(()->t.assertTrue(local.countItem(Items.DIAMOND)==1 && bag.isEmpty()
                    && newcomer.routeCost(start,near)<4 && pupil.getPersistentData().getCompound("AstraResidentLessons")
                    .getCompound("Advice").isEmpty(),"Advice became a veto or outlived direct evidence"))
          .thenSucceed();
    }
}
