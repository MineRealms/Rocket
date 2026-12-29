package cn.minerealms.ImmersiveAstra.frontier.mars;

import static cn.minerealms.ImmersiveAstra.frontier.mars.MarsFrontier.*;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** All Redvault markets share four endorsements. No prices or reputation are supplied by clients. */
@EventBusSubscriber(modid = Astra.MOD_ID)
public final class GuildRecord {
    private static final String KEY = "immersiveastra:redsand_compact";
    private static final int ALL = (1 << GUILDS.size()) - 1;
    private static final int PRICE = 8;

    private GuildRecord() {}

    static CompoundTag data(Player player) {
        var persistent = player.getPersistentData();
        if (!persistent.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND))
            persistent.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        var saved = persistent.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(KEY, Tag.TAG_COMPOUND)) saved.put(KEY, new CompoundTag());
        return saved.getCompound(KEY);
    }

    static void stamp(Player player, int guild) {
        var tag = data(player);
        int old = tag.getInt("Stamps");
        int next = old | 1 << guild;
        if (old == next) return;
        tag.putInt("Stamps", next);
        player.displayClientMessage(message("stamp", GUILDS.get(guild).get().getDescription(), Integer.bitCount(next)), true);
        if (next == ALL) player.displayClientMessage(message("eligible", PRICE), false);
    }

    static boolean embargo(Player player) {
        return data(player).getLong("ClosedUntil") > player.level().getGameTime();
    }

    static void alarm(Player player) {
        if (player.isCreative() || player.isSpectator()) return;
        boolean wasClosed = embargo(player);
        var tag = data(player);
        if (!wasClosed) {
            tag.putInt("Stamps", 0);
            tag.putInt("WaterStanding", 0);
            player.displayClientMessage(message("alarm"), false);
        }
        tag.putLong("ClosedUntil", player.level().getGameTime() + 1200L);
    }

    // Reserve exactly this gesture so ordinary workstation dialogue and payment keep priority.
    @SubscribeEvent public static void supply(PlayerInteractEvent.EntityInteract event) {
        var player = event.getEntity();
        var payment = event.getItemStack();
        if (event.getHand() != InteractionHand.MAIN_HAND || player.isSpectator() || !player.isShiftKeyDown()
                || !payment.is(MARK.get()) || !event.getTarget().isAlive()) return;
        var type = event.getTarget().getType();
        ItemStack supplies;
        if (type == Civilization.ENGINEER.get()) supplies = new ItemStack(Items.CLAY_BALL, 4);
        else if (type == Civilization.PORTER.get()) supplies = new ItemStack(Items.SNOWBALL, 6);
        else if (type == Civilization.ICE_FACTOR.get())
            supplies = new ItemStack(BuiltInRegistries.ITEM.get(id("martian_salt_tuber")), 2);
        else if (type == Civilization.VENT_MECHANIC.get()) supplies = new ItemStack(Items.BRICK, 4);
        else return;
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);
        if (player.level().isClientSide) return;
        if (embargo(player)) {
            player.displayClientMessage(message("closed"), true);
            return;
        }
        payment.shrink(1);
        if (!player.addItem(supplies)) player.drop(supplies, false);
        player.playSound(SoundEvents.VILLAGER_YES, .8f, 1.1f);
    }

    static void consult(Player player, ItemStack held) {
        if (embargo(player)) {
            player.displayClientMessage(message("closed"), true);
            return;
        }
        var tag = data(player);
        int stamps = tag.getInt("Stamps") & ALL;
        if (stamps == ALL && held.is(MARK.get()) && held.getCount() >= PRICE) {
            held.shrink(PRICE);
            tag.putInt("Stamps", 0);
            var reward = new ItemStack(EMBLEM.get(), 4);
            if (!player.addItem(reward)) player.drop(reward, false);
            player.playSound(SoundEvents.VILLAGER_YES, 1f, 1f);
            player.displayClientMessage(message("redeemed"), true);
            return;
        }
        player.displayClientMessage(message("route"), false);
        player.displayClientMessage(message("satellite"), false);
        player.displayClientMessage(message("water.help", tag.getInt("WaterStanding")), false);
        var status = message("stamps", Integer.bitCount(stamps)).copy();
        for (int i = 0; i < GUILDS.size(); i++) {
            if ((stamps & (1 << i)) == 0) status.append("  ").append(GUILDS.get(i).get().getDescription());
        }
        player.displayClientMessage(status, false);
        if (stamps == ALL) player.displayClientMessage(message("eligible", PRICE), false);
    }
}
