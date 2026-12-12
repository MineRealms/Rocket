package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.Astra;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class VenusTradeData extends SimpleJsonResourceReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final TagKey<Item> EARTH_EXPORT = TagKey.create(Registries.ITEM, VenusContent.id("earth_exports"));
    private static final TagKey<Item> WORKSHOP = TagKey.create(Registries.ITEM, VenusContent.id("venus_glaze_inputs"));
    private static volatile List<Trade> trades = List.of();

    private record Trade(Item input, int cost, Item output, int amount, int uses) {
        MerchantOffer offer() {
            var payment = new ItemStack(input);
            int first = Math.min(cost, payment.getMaxStackSize());
            var extra = cost > first ? payment.copyWithCount(cost - first) : ItemStack.EMPTY;
            return new MerchantOffer(new ItemCost(payment.getItem(), first), extra.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(new ItemCost(extra.getItem(), extra.getCount())), new ItemStack(output, amount), uses, 0, 0);
        }
    }

    private VenusTradeData() {
        super(new Gson(), "venus_trades");
    }

    @SubscribeEvent public static void register(AddReloadListenerEvent event) {
        event.addListener(new VenusTradeData());
    }

    @Override protected void apply(Map<ResourceLocation, JsonElement> resources, ResourceManager manager, ProfilerFiller profiler) {
        var parsed = new ArrayList<Trade>();
        resources.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            try {
                var data = entry.getValue().getAsJsonObject();
                Item input = item(GsonHelper.getAsString(data, "input"));
                Item output = item(GsonHelper.getAsString(data, "output"));
                int cost = GsonHelper.getAsInt(data, "input_count", 1);
                int amount = GsonHelper.getAsInt(data, "output_count", 1);
                int uses = GsonHelper.getAsInt(data, "daily_uses", 12);
                if (cost < 1 || cost > 2L * new ItemStack(input).getMaxStackSize()
                        || amount < 1 || amount > output.getMaxStackSize(new ItemStack(output))
                        || uses < 1 || uses > 1000) throw new IllegalArgumentException("invalid quantity or daily_uses");
                parsed.add(new Trade(input, cost, output, amount, uses));
            } catch (RuntimeException error) {
                LOGGER.error("Invalid Venus trade {}: {}", entry.getKey(), error.getMessage());
            }
        });
        trades = List.copyOf(parsed);
    }

    private static Item item(String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
        if (item == null || item == Items.AIR) throw new IllegalArgumentException("unknown item " + id);
        return item;
    }

    static List<MerchantOffer> offers() {
        // Item tags are bound after the JSON reload listener runs.
        return trades.stream().filter(trade -> trade.input().getDefaultInstance().is(EARTH_EXPORT)
                || trade.input().getDefaultInstance().is(WORKSHOP))
                .map(Trade::offer).toList();
    }

    static String signature(List<MerchantOffer> offers) {
        return offers.stream().map(offer -> BuiltInRegistries.ITEM.getKey(offer.getBaseCostA().getItem())
                + "/" + (offer.getBaseCostA().getCount() + offer.getCostB().getCount()) + "/"
                + BuiltInRegistries.ITEM.getKey(offer.getResult().getItem())
                + "/" + offer.getResult().getCount() + "/" + offer.getMaxUses())
                .collect(java.util.stream.Collectors.joining(";"));
    }
}
