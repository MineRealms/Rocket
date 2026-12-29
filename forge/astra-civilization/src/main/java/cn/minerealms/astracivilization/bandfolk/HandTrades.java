package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.*;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

public final class HandTrades {
    // Vanilla's MerchantMenu expects the server-side merchant to be an Entity on shift-click.
    public interface Host extends Merchant {
        HandTrades handTrades();
        @Override default void setTradingPlayer(Player player) { handTrades().customer=player; }
        @Override default Player getTradingPlayer() { return handTrades().currentCustomer(); }
        @Override default MerchantOffers getOffers() { return handTrades().offers; }
        @Override default void overrideOffers(MerchantOffers offers) { }
        @Override default void notifyTrade(MerchantOffer offer) { handTrades().complete(offer); }
        @Override default void notifyTradeUpdated(ItemStack stack) { }
        @Override default int getVillagerXp() { return 0; }
        @Override default void overrideXp(int xp) { }
        @Override default boolean showProgressBar() { return false; }
        @Override default SoundEvent getNotifyTradeSound() { return SoundEvents.VILLAGER_YES; }
        @Override default boolean canRestock() { return true; }
        @Override default boolean isClientSide() { return handTrades().hand.level().isClientSide; }
    }

    private final HandEntity hand;
    private final Map<String,Integer> stock=new HashMap<>();
    private final Map<MerchantOffer,String> offerKeys=new IdentityHashMap<>();
    private MerchantOffers offers=new MerchantOffers();
    private Player customer;
    private TradeTheme menuTheme;
    private int menuVersion;
    private boolean menuSkilled;
    private long lastDay=Long.MIN_VALUE;
    private int completed;

    public HandTrades(HandEntity hand) {this.hand=hand;}

    private boolean allowed(Player p) {
        if (!(hand.level() instanceof ServerLevel level) || hand.commander()==null || !hand.isAlive()
                || p.level()!=level || !p.isAlive() || hand.distanceToSqr(p)>64) return false;
        Band band=BandData.get(level).forHand(hand.getUUID());
        if (band==null || !band.commander.equals(hand.commander()) || !BandfolkApi.isAlly(level, band, p.getUUID())) return false;
        Member member=band.hands.get(hand.getUUID());
        return member!=null && member.profession==Profession.TRADER && hand.profession()==Profession.TRADER;
    }

    private Player currentCustomer() {
        if(customer==null || !allowed(customer) || hand.theme()!=menuTheme || menuVersion!=HandTradeCatalog.version) return null;
        return customer;
    }

    private void restock() {
        long day=Math.floorDiv(hand.level().getDayTime(),24000L);
        if(lastDay==Long.MIN_VALUE)lastDay=day;
        if(day<=lastDay)return;
        lastDay=day;
        stock.clear();
        for(var offer:offers) {
            offer.resetUses();
            offer.resetSpecialPriceDiff();
        }
        if(customer!=null) close();
    }

    public void tick() {
        restock();
        // Reopen after graduation, a theme change or a reload. Closing vanilla's menu returns both input slots.
        if(customer!=null && (currentCustomer()==null || menuSkilled!=(completed>=10))) close();
    }

    void close() {
        Player former=customer;
        customer=null;
        if(former!=null)former.closeContainer();
    }

    public void open(ServerPlayer player) {
        if(!allowed(player)) {
            message(player,hand.commander()==null?"trade_unhired":"trade_outsider");
            return;
        }
        tick();
        if(customer!=null && customer!=player) {message(player,"trade_busy");return;}
        if(customer==player)close();
        menuTheme=hand.theme();
        menuVersion=HandTradeCatalog.version;
        menuSkilled=completed>=10;
        offers=new MerchantOffers();
        offerKeys.clear();
        for(var entry:HandTradeCatalog.entries(menuTheme)) {
            if(entry.tier()>0 && !menuSkilled)continue;
            var offer=entry.offer(stock.getOrDefault(entry.key(),0));
            offers.add(offer);
            offerKeys.put(offer,entry.key());
        }
        if(offers.isEmpty()) {message(player,"trade_empty");return;}
        customer=player;
        hand.openTradingScreen(player,hand.getDisplayName(),menuSkilled?2:1);
    }

    private static void message(Player p,String key) {
        p.displayClientMessage(Component.translatable("bandfolk."+key),true);
    }

    private void complete(MerchantOffer offer) {
        var key=offerKeys.get(offer);
        if(key==null)return;
        offer.increaseUses();
        stock.put(key,offer.getUses());
        HandTradeCatalog.Entry.price(offer);
        if(completed<Integer.MAX_VALUE) completed++;
        if (currentCustomer()!=null)
            cn.minerealms.astracivilization.storage.NpcLifeMap.learn(hand,"交易",true,1);
        if(customer instanceof ServerPlayer p)
            p.sendMerchantOffers(p.containerMenu.containerId,offers,menuSkilled?2:1,0,false,true);
    }

    public void save(CompoundTag tag) {
        var data=new CompoundTag();
        stock.forEach(data::putInt);
        tag.put("BandTradeUses",data);
        tag.putLong("BandTradeDay",lastDay);
        tag.putInt("BandTradeCount",completed);
    }

    public void load(CompoundTag tag) {
        stock.clear();
        var data=tag.getCompound("BandTradeUses");
        for(String k:data.getAllKeys())stock.put(k,Math.max(0,data.getInt(k)));
        lastDay=tag.contains("BandTradeDay")?tag.getLong("BandTradeDay"):Long.MIN_VALUE;
        completed=Math.max(0,tag.getInt("BandTradeCount"));
    }
}
