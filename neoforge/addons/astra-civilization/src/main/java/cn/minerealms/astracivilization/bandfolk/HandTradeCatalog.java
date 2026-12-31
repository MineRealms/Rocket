package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.*;
import com.mojang.logging.LogUtils;
import java.io.Reader;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.*;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.BandData.TradeTheme;

@net.neoforged.fml.common.EventBusSubscriber(modid="bandfolk")
public final class HandTradeCatalog extends SimplePreparableReloadListener<Map<TradeTheme,List<HandTradeCatalog.Entry>>> {
    private static volatile Map<TradeTheme,List<Entry>> current=Map.of();
    static int version;
    static List<Entry> entries(TradeTheme theme) { return current.getOrDefault(theme,List.of()); }

    @SubscribeEvent public static void reload(AddReloadListenerEvent event) { event.addListener(new HandTradeCatalog()); }

    record Entry(String key,int tier,ItemStack buy,ItemStack second,ItemStack sell,int limit,float multiplier) {
        MerchantOffer offer(int used) {
            var offer=new MerchantOffer(
                    new net.minecraft.world.item.trading.ItemCost(buy.getItem(),buy.getCount()),
                    second.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(
                            new net.minecraft.world.item.trading.ItemCost(second.getItem(),second.getCount())),
                    sell.copy(),Math.min(used,limit),limit,0,multiplier);
            price(offer);
            return offer;
        }
        static void price(MerchantOffer offer) {
            if (offer.getBaseCostA().is(Items.EMERALD)) {
                offer.setSpecialPriceDiff(Math.min(offer.getBaseCostA().getCount(),offer.getUses()));
            }
        }
    }

    @Override protected Map<TradeTheme,List<Entry>> prepare(ResourceManager manager,ProfilerFiller profiler) {
        Map<TradeTheme,List<Entry>> result=new EnumMap<>(TradeTheme.class);
        Set<String> warnings=new HashSet<>();
        for (var theme:TradeTheme.values()) {
            String slug=theme.name().toLowerCase(Locale.ROOT);
            var file=ResourceLocation.fromNamespaceAndPath("bandfolk","trades/"+slug+".json");
            var merged=new LinkedHashMap<String,Entry>();
            for(var resource:manager.getResourceStack(file)) {
                try(Reader reader=resource.openAsReader()) {
                    var json=JsonParser.parseReader(reader).getAsJsonObject();
                    var layer=new LinkedHashMap<String,Entry>();
                    for(int tier=0;tier<=1;tier++) {
                        JsonArray rows=json.getAsJsonArray("tier"+tier);
                        if(rows==null)continue;
                        for(var row:rows) {
                            try {
                                Entry entry=parse(slug,tier,row.getAsJsonObject());
                                layer.put(entry.key,entry);
                            } catch(RuntimeException ex) {
                                if(warnings.add(ex.getMessage()))LogUtils.getLogger().warn("Skipping trade in {}: {}",file,ex.getMessage());
                            }
                        }
                    }
                    if(!json.has("replace") || json.get("replace").getAsBoolean()) merged.clear();
                    merged.putAll(layer);
                } catch(Exception ex) {
                    LogUtils.getLogger().warn("Skipping {} from {}: {}",file,resource.sourcePackId(),ex.toString());
                }
            }
            result.put(theme,List.copyOf(merged.values()));
        }
        return Map.copyOf(result);
    }

    static Entry parse(String theme,int tier,JsonObject row) {
        for(var key:row.keySet()) if(!Set.of("buy","buyB","sell","maxUses","priceMultiplier").contains(key))
            throw new IllegalArgumentException("Unknown field "+key);
        ItemStack buy=stack(row.getAsJsonObject("buy")), sell=stack(row.getAsJsonObject("sell"));
        ItemStack second=row.has("buyB")?stack(row.getAsJsonObject("buyB")):ItemStack.EMPTY;
        if(!buy.is(Items.EMERALD) && second.is(Items.EMERALD)) {
            ItemStack old=buy; buy=second; second=old;
        }
        int max=row.get("maxUses").getAsInt();
        float multiplier=row.get("priceMultiplier").getAsFloat();
        if(max<1 || !Float.isFinite(multiplier) || multiplier<0)throw new IllegalArgumentException("Invalid limits");
        // Keep stock by trade identity, not its position in the datapack.
        String key=theme+"/"+tier+"/"+key(buy)+"/"+key(second)+"/"+key(sell);
        return new Entry(key,tier,buy,second,sell,max,multiplier);
    }

    private static String key(ItemStack stack) {
        return stack.isEmpty()?"-":BuiltInRegistries.ITEM.getKey(stack.getItem())+"*"+stack.getCount();
    }

    private static ItemStack stack(JsonObject obj) {
        if(obj==null || !Set.of("item","count").equals(obj.keySet()))throw new IllegalArgumentException("Only item and count are allowed");
        var id=ResourceLocation.tryParse(obj.get("item").getAsString());
        var item=id==null?null:BuiltInRegistries.ITEM.get(id);
        if(item==null || item==Items.AIR || item==Items.ENCHANTED_BOOK)throw new IllegalArgumentException("Unsupported item "+id);
        int count=obj.get("count").getAsInt();
        if(count<1 || count>item.getDefaultInstance().getMaxStackSize())throw new IllegalArgumentException("Invalid count for "+id);
        return new ItemStack(item,count);
    }

    @Override protected void apply(Map<TradeTheme,List<Entry>> catalog,ResourceManager manager,ProfilerFiller profiler) {
        current=catalog;
        version++;
    }
}
