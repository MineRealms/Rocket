package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentSocialGameTests {
    @GameTest(template = "drift_empty", batch = "resident_talk")
    public static void sponsorshipMovesExactlyOneItemAndHonorsThePurseLimit(GameTestHelper test) {
        var resident = LunarVillage.VILLAGER.get().create(test.getLevel());
        var book = ResidentBehavior.social(resident).book();
        book.putInt("Purse", 63);
        var coins = new ItemStack(Items.EMERALD, 3);
        test.assertTrue(ResidentBehavior.sponsor(resident, coins) && coins.getCount() == 2
                && resident.getInventory().countItem(Items.EMERALD) == 1 && book.getInt("Purse") == 64,
                "Sponsorship lost or duplicated coins");
        test.assertTrue(!ResidentBehavior.sponsor(resident, coins) && coins.getCount() == 2
                && resident.getInventory().countItem(Items.EMERALD) == 1, "Full purse consumed another coin");
        var food = new ItemStack(Items.BREAD, 2);
        test.assertTrue(ResidentBehavior.sponsor(resident, food) && food.getCount() == 1
                && resident.getInventory().countItem(Items.BREAD) == 1, "Useful food did not reach the bag");
        var invalid = new ItemStack(Items.BEDROCK, 2);
        test.assertTrue(!ResidentBehavior.sponsor(resident, invalid) && invalid.getCount() == 2, "Rejected item was consumed");
        var restored = LunarVillage.VILLAGER.get().create(test.getLevel());
        restored.load(resident.saveWithoutId(new CompoundTag()));
        test.assertTrue(restored.getInventory().countItem(Items.EMERALD) == 1
                && restored.getInventory().countItem(Items.BREAD) == 1
                && ResidentBehavior.social(restored).book().getInt("Purse") == 64, "Sponsorship did not survive reload");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_talk")
    public static void conversationDistinguishesWitnessesFromHearsayAndExpiresEvidence(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 1, 3)).atY(level.getMaxBuildHeight() - 20);
        var witness = LunarVillage.VILLAGER.get().create(level);
        var listener = LunarVillage.VILLAGER.get().create(level);
        var stranger = LunarVillage.VILLAGER.get().create(level);
        var victim = LunarVillage.VILLAGER.get().create(level);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "TalkVisitor"));
        witness.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
        listener.moveTo(witness.position().add(1, 0, 0));
        stranger.moveTo(witness.position().add(2, 0, 0));
        player.moveTo(witness.position().add(0, 0, 2));
        witness.setCustomName(net.minecraft.network.chat.Component.literal("Witness"));
        var direct = ResidentBehavior.social(witness);
        var heard = ResidentBehavior.social(listener);
        var third = ResidentBehavior.social(stranger);
        ResidentTalk.saw(direct, victim, player);
        ResidentTalk.tell(direct, heard);
        test.assertTrue(heard.book().getCompound("HeardAssault").hasUUID("Source")
                && heard.book().getCompound("HeardAssault").getUUID("Source").equals(witness.getUUID())
                && !heard.book().contains("SawAssault"), "Hearsay lost its actual source");
        ResidentTalk.tell(heard, third);
        test.assertTrue(!third.book().contains("HeardAssault"), "Hearsay propagated as a witnessed event");
        String directReply = ResidentBehavior.conversation(witness, player, "刚才发生了什么");
        String heardReply = ResidentBehavior.conversation(listener, player, "刚才发生了什么");
        test.assertTrue(!directReply.isEmpty() && !heardReply.isEmpty() && !directReply.equals(heardReply)
                && heardReply.contains("Witness"), "Replies did not distinguish direct evidence from its source");
        var restored = LunarVillage.VILLAGER.get().create(level);
        restored.load(listener.saveWithoutId(new CompoundTag()));
        test.assertTrue(ResidentBehavior.social(restored).book().getCompound("HeardAssault")
                .equals(heard.book().getCompound("HeardAssault")), "Evidence was lost on reload");
        direct.book().getCompound("SawAssault").putLong("At", level.getGameTime() - 6001);
        heard.book().getCompound("HeardAssault").putLong("At", level.getGameTime() - 1201);
        test.assertTrue(!ResidentBehavior.conversation(witness, player, "刚才发生了什么").equals(directReply)
                && !ResidentBehavior.conversation(listener, player, "刚才发生了什么").equals(heardReply),
                "Expired evidence was reported as current");
        witness.setNoAi(true);
        test.assertTrue(ResidentBehavior.conversation(witness, player, "心情").isEmpty(), "An inactive resident answered");
        witness.setNoAi(false);
        player.moveTo(witness.position().add(0, 0, 10));
        test.assertTrue(ResidentBehavior.conversation(witness, player, "心情").isEmpty(), "Conversation bypassed proximity");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "resident_social")
    public static void friendshipAndMeals(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(3, 1, 3)).atY(level.getMaxBuildHeight() - 20);
        var host = LunarVillage.VILLAGER.get().create(level);
        var guest = LunarVillage.VILLAGER.get().create(level);
        host.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
        guest.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + .5, 0, 0);
        host.restrictTo(pos, 8);
        guest.restrictTo(pos.east(20), 8);
        host.getInventory().setItem(0, new ItemStack(Items.BREAD, 6));
        var memory = ResidentBehavior.social(host);
        test.assertTrue(memory != null && level.addFreshEntity(guest), "No social guest");
        try {
            memory.aidedBy(guest);
            memory.idle(level, 6000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 6, "Shared across settlements");
            guest.restrictTo(pos, 8);
            memory.idle(level, 14000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 6, "Interrupted rest");
            memory.idle(level, 6000);
            ResidentBehavior.social(guest).idle(level, 6000);
            test.assertTrue(host.getInventory().countItem(Items.BREAD) == 5
                    && guest.getInventory().countItem(Items.BREAD) == 1, "Meal lost, duplicated or repeated");
            test.assertTrue(memory.bond(guest.getUUID()) == 4, "Social cooldown failed");
            var saved = host.saveWithoutId(new CompoundTag());
            var restored = LunarVillage.VILLAGER.get().create(level);
            restored.load(saved);
            test.assertTrue(ResidentBehavior.social(restored).bond(guest.getUUID()) == 4,
                    "Friendship was lost on reload");
        } finally {
            guest.discard();
        }
        test.succeed();
    }
}
