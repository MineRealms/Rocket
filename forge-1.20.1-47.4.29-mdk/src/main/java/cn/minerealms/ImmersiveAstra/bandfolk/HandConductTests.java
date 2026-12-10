package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandConductTests {
    @GameTest(template="hand_meadow")
    public static void legacyHandLoadsAsTheSameVillagerCrewMember(GameTestHelper test) {
        var level=test.getLevel();
        var worker = (HandEntity)EntityType.VILLAGER.create(level);
        var crew = new BandData.Band(UUID.randomUUID());
        var record = new BandData.Member("Legacy Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        var data = BandData.get(level);
        data.add(crew);
        data.addHand(crew, worker.getUUID(), record);
        worker.syncBand(crew, record);
        worker.setHealth(29);
        worker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));

        var old = worker.saveWithoutId(new CompoundTag());
        old.merge(old.getCompound("Bandfolk"));
        old.remove("Bandfolk");
        old.putString("id", "bandfolk:hand");
        old.remove("VillagerData");
        var loaded = EntityType.create(old, level).orElse(null);
        test.assertTrue(loaded instanceof HandEntity && loaded.getType() == EntityType.VILLAGER, "Old hand did not load as a villager");
        var villager = (HandEntity)loaded;
        test.assertTrue(villager.getUUID().equals(worker.getUUID()) && data.forHand(villager.getUUID()) == crew,
                "Migrated villager lost its UUID or crew membership");
        test.assertTrue(crew.commander.equals(villager.commander()) && villager.profession() == BandData.Profession.WARDEN
                && villager.getHealth() == 29 && villager.getMainHandItem().is(Items.IRON_SWORD),
                "Migrated villager lost its role, health or equipment");
        var resaved = new CompoundTag();
        test.assertTrue(villager.save(resaved) && resaved.getString("id").equals("minecraft:villager"),
                "Migrated villager did not save under the vanilla entity ID");
        test.succeed();
    }

    @GameTest(template="hand_meadow")
    public static void dismissalEndsCombatAndDropsGearOnce(GameTestHelper test) {
        var level=test.getLevel();
        var guard=(HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(6,2,4));
        float originalMaxHealth = guard.getMaxHealth();
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"DismissOwner"));
        owner.setPos(guard.getX(),guard.getY(),guard.getZ());
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        var team=new BandData.Band(owner.getUUID());
        var member=new BandData.Member("Guard",BandData.Profession.WARDEN,BandData.TradeTheme.GEAR);
        var data=BandData.get(level); data.add(team); data.addHand(team,guard.getUUID(),member);
        guard.syncBand(team,member);
        test.assertTrue(guard.getMaxHealth() > originalMaxHealth, "Hiring did not apply the guard's stats");
        var attacker=test.spawnWithNoFreeWill(EntityType.HUSK,new BlockPos(7,2,4));
        guard.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        guard.hurt(level.damageSources().mobAttack(attacker),2);
        guard.brain.tick();
        test.assertTrue(guard.getTarget()==attacker,"guard must have a live combat target before dismissal");
        test.assertTrue(BandService.action(owner,"dismiss",guard.getUUID(),""),"commander dismissal failed");
        test.assertTrue(guard.commander()==null,"dismissal retained commander");
        test.assertTrue(guard.getTarget()==null,"dismissal retained combat target");
        test.assertTrue(guard.getMaxHealth() == originalMaxHealth, "Dismissal did not restore the villager's stats");
        test.assertTrue(guard.getMainHandItem().isEmpty() && guard.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),"dismissal retained equipment");
        guard.syncBand(null,null);
        var drops=level.getEntitiesOfClass(ItemEntity.class,guard.getBoundingBox().inflate(2));
        for(var item:new net.minecraft.world.item.Item[]{Items.IRON_SWORD,Items.IRON_CHESTPLATE}) {
            test.assertTrue(drops.stream().filter(e->e.getItem().is(item)).mapToInt(e->e.getItem().getCount()).sum()==1,
                    "dismissal must return each equipped item exactly once");
        }
        test.succeed();
    }

    @GameTest(template="hand_meadow", timeoutTicks=100)
    public static void crewCeasefireClearsTargetsAndOnlyAttacksZombies(GameTestHelper test) {
        var level = test.getLevel();
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CeasefireOwner"));
        var visitor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CeasefireVisitor"));
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        visitor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        var guard = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(6, 2, 4));
        var farmer = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(9, 2, 6));
        var otherHand = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(10, 2, 6));
        var skeleton = test.spawnWithNoFreeWill(EntityType.SKELETON, new BlockPos(5, 2, 4));
        var crew = new BandData.Band(owner.getUUID());
        crew.order = BandData.Order.STAY;
        var data = BandData.get(level);
        data.add(crew);
        var guardRecord = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        var farmerRecord = new BandData.Member("Farmer", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        farmerRecord.personalOrder = BandData.Order.WORK;
        data.addHand(crew, guard.getUUID(), guardRecord);
        data.addHand(crew, farmer.getUUID(), farmerRecord);
        guard.syncBand(crew, guardRecord);
        farmer.syncBand(crew, farmerRecord);
        guard.brain.tick();
        farmer.setTarget(skeleton);
        test.assertTrue(guard.getTarget() == skeleton && farmer.getTarget() == skeleton, "Expected active targets before ceasefire");

        var orders = new BandMenu.View(BandMenu.Page.ORDERS, null, 0);
        var menu = new BandMenu(100, BandMenu.snapshot(owner, orders));
        owner.containerMenu = menu;
        test.assertTrue(!menu.data.getBoolean("ceaseCombat"), "Ceasefire must be off by default");
        visitor.containerMenu = new BandMenu(100, BandMenu.snapshot(visitor, orders));
        test.assertTrue(!visitor.containerMenu.clickMenuButton(visitor, BandMenu.CEASE_COMBAT_BUTTON),
                "A visitor used the ceasefire button");
        test.assertTrue(menu.clickMenuButton(owner, BandMenu.CEASE_COMBAT_BUTTON), "Commander could not enable ceasefire");
        test.assertTrue(guard.getTarget() == null && farmer.getTarget() == null, "Ceasefire retained an existing target");
        test.assertTrue(BandMenu.snapshot(owner, orders).getBoolean("ceaseCombat"), "Ledger did not show the new state");
        test.assertTrue(BandData.load(data.save(new CompoundTag())).owned(owner.getUUID()).ceaseCombat,
                "Ceasefire was lost after reloading saved data");
        test.assertTrue(crew.order == BandData.Order.STAY && farmerRecord.personalOrder == BandData.Order.WORK,
                "Ceasefire replaced a crew or individual order");

        int loyalty = farmer.loyalty();
        int reputation = guard.getPlayerReputation(visitor);
        test.assertTrue(guard.hurt(level.damageSources().playerAttack(visitor), 1), "Visitor's hit did not reach the guard");
        test.assertTrue(farmer.hurt(level.damageSources().playerAttack(owner), 1), "Commander's hit did not reach the farmer");
        test.assertTrue(farmer.loyalty() == loyalty, "Friendly fire triggered team retaliation");
        test.assertTrue(guard.getPlayerReputation(visitor) == reputation, "Ceasefire generated hostile villager gossip");
        test.assertTrue(!guard.brain.markAngry(visitor, 100), "A ward alert started combat during ceasefire");
        guard.setTarget(visitor);
        guard.brain.tick();
        test.assertTrue(guard.getTarget() == null, "Guard targeted a player or skeleton during ceasefire");

        test.runAfterDelay(25, () -> {
            test.assertTrue(farmer.hurt(level.damageSources().mobAttack(otherHand), 1), "NPC hit did not reach the farmer");
            farmer.brain.tick();
            test.assertTrue(farmer.getTarget() == null, "Farmer retaliated against another NPC");
            var husk = test.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(8, 2, 4));
            float health = husk.getHealth();
            test.runAfterDelay(45, () -> {
                test.assertTrue(guard.getTarget() == husk && husk.getHealth() < health,
                        "Guard ignored the husk beside a closer skeleton");
                test.assertTrue(skeleton.getHealth() == skeleton.getMaxHealth(), "Guard attacked the skeleton during ceasefire");
                husk.discard();
                var activeMenu = new BandMenu(101, BandMenu.snapshot(owner, orders));
                owner.containerMenu = activeMenu;
                test.assertTrue(activeMenu.clickMenuButton(owner, BandMenu.CEASE_COMBAT_BUTTON), "Commander could not end ceasefire");
                guard.brain.tick();
                test.assertTrue(!crew.ceaseCombat && guard.getTarget() == skeleton, "Normal monster defense did not resume");
                test.succeed();
            });
        });
    }
}
