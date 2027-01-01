package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class HandGuardTests {
    @GameTest(template="job_counter")
    public static void onlyGuardMarkedContainers(GameTestHelper test) {
        var level = test.getLevel();
        var data = BandData.get(level);
        var actor = new FakePlayer(level,new GameProfile(UUID.randomUUID(),"WardVisitor"));
        actor.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var band = new BandData.Band(UUID.randomUUID());
        var guard = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(1,2,1));
        var wanderer = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(1,2,2));
        wanderer.setProfession(BandData.Profession.WARDEN);
        var member = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.FIELD);
        data.add(band);
        data.addHand(band,guard.getUUID(),member);
        guard.syncBand(band,member);

        BlockPos left=test.absolutePos(new BlockPos(0,1,0));
        BlockPos right=left.east();
        actor.setPos(right.getX() + 0.5, right.getY() + 1, right.getZ() + 1.5);
        // Stand where the warden can see both the visitor and the marked half.
        guard.setPos(Vec3.atBottomCenterOf(right.south(3).above()));
        guard.setYHeadRot(180);
        guard.setYRot(180);
        guard.setXRot(20);
        var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
        level.setBlock(left,chest.setValue(ChestBlock.TYPE,ChestType.LEFT),2);
        level.setBlock(right,chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),2);
        // Keep the template's decorative post out of this policy test's sight line.
        for (int distance = 1; distance <= 3; distance++)
            for (int height = 0; height <= 3; height++)
                level.setBlockAndUpdate(right.south(distance).above(height), Blocks.AIR.defaultBlockState());
        var first=(Container)level.getBlockEntity(left);
        var second=(Container)level.getBlockEntity(right);
        var opened=new PlayerContainerEvent.Open(actor,ChestMenu.sixRows(1,actor.getInventory(),new CompoundContainer(first,second)));
        var click=new PlayerInteractEvent.RightClickBlock(actor,InteractionHand.MAIN_HAND,right,
                new BlockHitResult(Vec3.atCenterOf(right),Direction.UP,right,false));
        HandGuard.clicked(click); HandGuard.opened(opened);
        test.assertTrue(anger(guard)==0,"ordinary unmarked chest must not alert");

        var key=GlobalPos.of(level.dimension(),left);
        band.marks.put(key,BandData.ChestMode.WARD); data.refreshWards(band);
        band.playerMembers.add(actor.getUUID());
        HandGuard.clicked(click); HandGuard.opened(opened);
        test.assertTrue(anger(guard)==0,"team member opened other chest half");
        band.playerMembers.remove(actor.getUUID());
        test.assertTrue(VillageRules.canWitness(guard, actor, right), "The guard cannot see the other chest half"
                +" guard="+guard.getEyePosition()+" actor="+actor.getEyePosition()+" chest="+right.getCenter()
                +" yaw="+guard.getYHeadRot()+" pitch="+guard.getXRot()+" visible="+guard.hasLineOfSight(actor)
                +" facingActor="+cn.minerealms.astracivilization.storage.NpcSight.isFacing(guard,actor.getEyePosition())
                +" facingChest="+cn.minerealms.astracivilization.storage.NpcSight.isFacing(guard,right.getCenter())
                +" hit="+level.clip(new net.minecraft.world.level.ClipContext(guard.getEyePosition(),right.getCenter(),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,guard)).getBlockPos());
        HandGuard.clicked(click); HandGuard.opened(opened);
        test.assertTrue(anger(guard)==BandConfig.get().wardDurationTicks,"outsider opening right half must alert");
        test.assertTrue(anger(wanderer)==0,"unhired warden must ignore ward event");
        test.assertTrue(actor.gameMode.destroyBlock(right) && level.isEmptyBlock(right),
                "The test player failed to finish mining the marked storage");
        test.assertTrue(anger(guard)==BandConfig.get().wardBreakDurationTicks,"breaking the other half extends the alert");

        band.marks.clear(); data.refreshWards(band);
        data.removeHand(band,guard.getUUID());
        guard.discard(); wanderer.discard();
        test.succeed();
    }

    private static int anger(HandEntity hand) {
        var state=new CompoundTag(); hand.brain.save(state); return state.getInt("angerTicks");
    }
}
