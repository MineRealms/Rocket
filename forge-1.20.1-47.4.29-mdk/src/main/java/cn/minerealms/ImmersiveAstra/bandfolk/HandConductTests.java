package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandConductTests {
    @GameTest(template="hand_meadow", timeoutTicks=100)
    public static void wandererFleesWithoutUsingNearbyItems(GameTestHelper test) {
        var level=test.getLevel();
        var resident=test.spawn(Bandfolk.HAND.get(),new BlockPos(6,2,5));
        resident.setProfession(BandData.Profession.FARMHAND);
        var attacker=test.spawnWithNoFreeWill(EntityType.HUSK,new BlockPos(3,2,5));
        var crop=new BlockPos(6,2,3);
        test.setBlock(crop.below(),Blocks.FARMLAND);
        test.setBlock(crop,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
        var store=new BlockPos(6,2,7);
        test.setBlock(store,Blocks.BARREL);
        var barrel=(Container)level.getBlockEntity(test.absolutePos(store));
        barrel.setItem(0,new ItemStack(Items.WHEAT_SEEDS,3));
        Vec3 start=resident.position();
        var bucket=new ItemEntity(level,start.x,start.y+0.2,start.z,new ItemStack(Items.WATER_BUCKET));
        bucket.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(bucket);
        var visitor=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"UnhiredVisitor"));
        visitor.setPos(start.x+0.15,start.y,start.z+0.18);
        resident.doPush(visitor);
        resident.push(visitor);
        test.assertTrue(visitor.getDeltaMovement().lengthSqr()==0,"wanderer imparted a collision impulse to a player");

        float health=attacker.getHealth();
        resident.hurt(level.damageSources().mobAttack(attacker),2);
        test.runAfterDelay(48,()->{
            test.assertTrue(resident.commander()==null && resident.getTarget()==null,"unhired target acquired");
            test.assertTrue(resident.position().distanceToSqr(start)>1 && resident.distanceToSqr(attacker)>12,
                    "unhired hand did not retreat from the attacker");
            test.assertTrue(attacker.getHealth()==health,"wanderer attacked a creature");
            test.assertTrue(test.getBlockState(crop).is(Blocks.WHEAT) && test.getBlockState(crop).getValue(CropBlock.AGE)==7
                    && test.getBlockState(crop.below()).is(Blocks.FARMLAND),"wanderer harvested or replanted");
            test.assertTrue(barrel.getItem(0).is(Items.WHEAT_SEEDS) && barrel.getItem(0).getCount()==3,"wanderer changed the container");
            test.assertTrue(bucket.isAlive() && bucket.getItem().is(Items.WATER_BUCKET),"wanderer picked up or emptied a bucket");
            for (BlockPos pos:BlockPos.betweenClosed(test.absolutePos(new BlockPos(1,2,1)),test.absolutePos(new BlockPos(16,3,8)))) {
                test.assertTrue(level.getFluidState(pos).isEmpty() && !level.getBlockState(pos).is(Blocks.FIRE),"wanderer placed fluid or fire");
            }
            test.succeed();
        });
    }

    @GameTest(template="hand_meadow")
    public static void dismissalEndsCombatAndDropsGearOnce(GameTestHelper test) {
        var level=test.getLevel();
        // GameTestHelper.spawn permanently marks mobs as persistent. Create a real wanderer
        // to verify the transition from despawnable, to hired, and back on dismissal.
        var guard=Bandfolk.HAND.get().create(level);
        test.assertTrue(guard!=null,"could not create a hand");
        var position=test.absolutePos(new BlockPos(6,2,4));
        guard.moveTo(position.getX()+0.5,position.getY(),position.getZ()+0.5,0,0);
        test.assertTrue(level.addFreshEntity(guard),"could not add a wanderer to the level");
        test.assertTrue(!guard.isPersistenceRequired(),"fixture started with independent persistence");
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"DismissOwner"));
        owner.setPos(guard.getX(),guard.getY(),guard.getZ());
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        var team=new BandData.Band(owner.getUUID());
        var member=new BandData.Member("Guard",BandData.Profession.WARDEN,BandData.TradeTheme.GEAR);
        var data=BandData.get(level); data.add(team); data.addHand(team,guard.getUUID(),member);
        guard.syncBand(team,member);
        test.assertTrue(guard.isPersistenceRequired(),"hiring failed to protect the hand from despawning");
        var attacker=test.spawnWithNoFreeWill(EntityType.HUSK,new BlockPos(7,2,4));
        guard.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        guard.hurt(level.damageSources().mobAttack(attacker),2);
        guard.brain.tick();
        test.assertTrue(guard.getTarget()==attacker,"guard must have a live combat target before dismissal");
        test.assertTrue(BandService.action(owner,"dismiss",guard.getUUID(),""),"commander dismissal failed");
        test.assertTrue(guard.commander()==null,"dismissal retained commander");
        test.assertTrue(guard.getTarget()==null,"dismissal retained combat target");
        test.assertTrue(!guard.isPersistenceRequired(),"dismissal retained employment persistence");
        test.assertTrue(guard.getMainHandItem().isEmpty() && guard.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),"dismissal retained equipment");
        guard.syncBand(null,null);
        var drops=level.getEntitiesOfClass(ItemEntity.class,guard.getBoundingBox().inflate(2));
        for(var item:new net.minecraft.world.item.Item[]{Items.IRON_SWORD,Items.IRON_CHESTPLATE}) {
            test.assertTrue(drops.stream().filter(e->e.getItem().is(item)).mapToInt(e->e.getItem().getCount()).sum()==1,
                    "dismissal must return each equipped item exactly once");
        }
        test.succeed();
    }
}
