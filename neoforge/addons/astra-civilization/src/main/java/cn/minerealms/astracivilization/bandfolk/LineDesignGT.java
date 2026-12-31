package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.kind.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.OverclockingLogic;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import com.gregtechceu.gtceu.common.block.CableBlock;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.core.registries.BuiltInRegistries;

/** Read-only survey of live recipes. Only loaded after the optional GTCEu gate. */
final class LineDesignGT {
    static final String USAGE = "/ia crew 设计 <铜线|铜板|手持|物品ID> <件/分钟> [LV|MV|HV] [机器上限] [供电上限EU/t]";
    private static final int MINUTE = 20 * 60;
    private static final Map<String,String> METALS = Map.ofEntries(
            Map.entry("铜","copper"), Map.entry("铁","iron"), Map.entry("钢","steel"),
            Map.entry("锡","tin"), Map.entry("铝","aluminium"), Map.entry("金","gold"),
            Map.entry("银","silver"), Map.entry("铅","lead"), Map.entry("镍","nickel"),
            Map.entry("青铜","bronze"), Map.entry("黄铜","brass"), Map.entry("红合金","red_alloy"),
            Map.entry("不锈钢","stainless_steel"), Map.entry("钛","titanium"), Map.entry("钨","tungsten"));
    private static final Map<String,String> FORMS = Map.of("线","single_wire", "板","plate",
            "箔","foil", "杆","rod", "块","block", "粉","dust", "锭","ingot", "矿","ore");
    record Mill(String name, GTRecipeType type) {}
    static final List<Mill> MILLS = List.of(
            new Mill("wiremill", GTRecipeTypes.WIREMILL_RECIPES), new Mill("bender", GTRecipeTypes.BENDER_RECIPES),
            new Mill("compressor", GTRecipeTypes.COMPRESSOR_RECIPES), new Mill("lathe", GTRecipeTypes.LATHE_RECIPES),
            new Mill("forge_hammer", GTRecipeTypes.FORGE_HAMMER_RECIPES), new Mill("polarizer", GTRecipeTypes.POLARIZER_RECIPES),
            new Mill("macerator", GTRecipeTypes.MACERATOR_RECIPES));

    private LineDesignGT() {}

    record Route(String machine, ResourceLocation recipe, ItemStack input, int output, int circuit,
                 int baseTicks, int ticks, long eut) {
        // Each lane is fed by a vanilla hopper. Account for its 8-tick transfer cooldown.
        int cycle() { return Math.max(ticks, 8 * input.getCount()); }
        long lanes(int target) { return ceil((long)target * cycle(), (long)MINUTE * output); }
        long capacity(long lanes) { return lanes * MINUTE * output / cycle(); }
    }

    record Design(ItemStack target, int rate, Route route, long lanes, long voltage, long cableVoltage,
                  int amps, int loss, LinePlan plan, String problem) {
        long load() { return lanes * route.eut(); }
        long minimumAmps() { return ceil(load(), voltage); }

        void describe(ServerPlayer p) {
            p.sendSystemMessage(Component.literal("目标 ").append(target.getHoverName())
                    .append(" " + rate + " 件/分钟，需 " + lanes + " 台 " + route.machine()
                            + "，连续供料上限 " + route.capacity(lanes) + " 件/分钟"));
            p.sendSystemMessage(Component.literal("每路每批 ").append(route.input().getHoverName())
                    .append(" ×" + route.input().getCount() + " → " + route.output() + " 件"
                            + (route.circuit() >= 0 ? "，电路 " + route.circuit() : "")
                            + "，基础 " + route.baseTicks() + "t，本档 " + route.ticks() + "t"
                            + (route.cycle() > route.ticks() ? "，漏斗限速至 " + route.cycle() + "t" : "")));
            p.sendSystemMessage(Component.literal("目标每分钟至少投料 " + ceil(rate,route.output()) * route.input().getCount()
                    + " 件，配方 " + route.recipe()));
            p.sendSystemMessage(Component.literal("满载 " + route.eut() + " × " + lanes + " = " + load()
                    + " EU/t，" + voltage + "V 理想下限 " + minimumAmps() + "A，不含线损"));
            if (plan == null) return;
            var cells = plan.cells().stream().map(LinePlan.Cell::pos).toList();
            var x = cells.stream().mapToInt(pos -> pos.getX()).summaryStatistics();
            var z = cells.stream().mapToInt(pos -> pos.getZ()).summaryStatistics();
            p.sendSystemMessage(Component.literal("占地 " + (x.getMax()-x.getMin()+1) + "×" + (z.getMax()-z.getMin()+1)
                    + "，共 " + cells.size() + " 格。每路从漏斗进料、木桶收货，需及时清空。"));
            p.sendSystemMessage(Component.literal("电缆额定 " + cableVoltage + "V / " + amps + "A，每格损耗 "
                    + loss + " EU，建议从中段供电。超过 " + voltage + "V 或 " + amps + "A 有过载风险。"));
        }
    }

    static Design design(ServerLevel level, ItemStack held, String[] words) {
        if (words.length < 3 || words.length > 6) throw new IllegalArgumentException(USAGE);
        var target = product(words[1],held);
        int rate = number(words[2],1);
        String tier = words.length >= 4 ? words[3].toLowerCase(Locale.ROOT) : "lv";
        int budget = words.length >= 5 ? number(words[4],0) : 16;
        int power = words.length >= 6 ? number(words[5],0) : Integer.MAX_VALUE;
        String metal = LinePlan.cableMetal(tier);
        long voltage = GTValues.V[switch (tier) {
            case "lv" -> GTValues.LV;
            case "mv" -> GTValues.MV;
            default -> GTValues.HV;
        }];
        var routes = new ArrayList<Route>();
        for (var mill : MILLS) {
            for (var recipe : ProcessPlanner.candidates(level,mill.type(),target)) {
                var route = quote(mill.name(),recipe,target,voltage);
                if (route != null) routes.add(route);
            }
        }
        var route = routes.stream().min(Comparator
                .comparing((Route r) -> r.lanes(rate) > Math.min(16,budget) || r.lanes(rate) * r.eut() > power)
                .thenComparing(r -> !BuiltInRegistries.ITEM.getKey(r.input().getItem()).getPath().endsWith("_ingot"))
                .thenComparingLong(r -> r.lanes(rate))
                .thenComparingLong(r -> r.lanes(rate) * r.eut())
                .thenComparing(Route::recipe)).orElseThrow(() -> new IllegalArgumentException(
                        "本档没有可用的单原料、固定产出配方。请核对物品、电压、额外原料及副产物。"));
        long lanes = route.lanes(rate);
        long allowed = Math.min(Math.min(16,budget), power / route.eut());
        String problem = "";
        if (lanes > allowed) {
            StringJoiner reasons = new StringJoiner("，");
            if (lanes > 16) reasons.add("单厂最多 16 路");
            if (lanes > budget) reasons.add("机器上限 " + budget + " 台");
            if (lanes * route.eut() > power) reasons.add("供电上限 " + power + " EU/t");
            problem = "超出预算，" + reasons + "，本方案最多 " + allowed + " 路、"
                    + route.capacity(allowed) + " 件/分钟。请降低目标或调整档位和预算。";
        }
        if (lanes > 16) return new Design(target,rate,route,lanes,voltage,0,0,0,null,problem);
        var machine = LinePlan.resolve("gtceu:" + tier + "_" + route.machine());
        String size = lanes <= 2 ? "double" : lanes <= 8 ? "octal" : "hex";
        var wire = LinePlan.resolve("gtceu:" + metal + "_" + size + "_cable");
        if (!(wire instanceof CableBlock cable)) throw new IllegalArgumentException("无法核对电缆额定值");
        var rating = cable.createProperties(wire.defaultBlockState(),new ItemStack(wire));
        if (rating.getVoltage() < voltage || (long)rating.getAmperage() * voltage < route.eut() * lanes)
            throw new IllegalArgumentException("线路额定值不足，存在过载风险，请降低目标或调整档位");
        String name = target.getHoverName().getString();
        var plan = FactoryLayout.parallel(name.substring(0,Math.min(48,name.length())) + " ×" + lanes + "路",
                tier,machine,route.circuit(),(int)lanes,wire);
        return new Design(target,rate,route,lanes,voltage,rating.getVoltage(),rating.getAmperage(),rating.getLossPerBlock(),plan,problem);
    }

    private static Route quote(String machine, GTRecipe recipe, ItemStack target, long voltage) {
        var spec=inspect(machine,recipe,target,voltage,false);
        return spec==null?null:spec.route();
    }

    // Keep the ordinary single-machine designer and the chain planner on the same
    // recipe, circuit, quantity and GT overclock semantics.
    record Spec(Route route,List<ItemStack> primary,List<ItemStack> secondary) {}
    static Spec inspect(String machine, GTRecipe recipe, ItemStack target, long voltage,boolean allowPair) {
        var cap = ItemRecipeCapability.CAP;
        var outputs = recipe.getOutputContents(cap);
        if (outputs.size() != 1 || recipe.inputs.size() != 1 || recipe.outputs.size() != 1
                || !recipe.conditions.isEmpty() || !recipe.tickOutputs.isEmpty() || recipe.tickInputs.size()!=1
                || recipe.duration <= 0 || !recipe.ingredientActions.isEmpty()) return null;
        var out = outputs.get(0);
        if (out.chance <= 0 || out.chance != out.maxChance) return null;
        Ingredient result;
        int count;
        if (out.content instanceof SizedIngredient sized) {
            result=sized.ingredient();
            count=sized.count();
        } else if (out.content instanceof Ingredient plain) {
            result=plain;
            count=-1;
        } else return null;
        var products = result.getItems();
        if (products.length != 1 || !NeoCivilCompat.same(products[0],target)) return null;
        if (count<0) count=products[0].getCount();
        if (count < 1 || count > products[0].getMaxStackSize()) return null;
        var energy = recipe.getInputEUt();
        if (energy.amperage() != 1 || energy.voltage() <= 0 || energy.voltage() > voltage) return null;
        var ingredients=new ArrayList<List<ItemStack>>(2);
        int circuit = -1;
        for (var part : recipe.getInputContents(cap)) {
            Ingredient ingredient;
            if (part.content instanceof SizedIngredient sized) ingredient=sized.ingredient();
            else if (part.content instanceof Ingredient plain) ingredient=plain;
            else return null;
            if (part.chance == 0) {
                if (circuit != -1) return null;
                for (int i = 0; i <= 32; i++) {
                    if (ingredient.test(IntCircuitIngredient.circuit(i).getItems()[0])) { circuit = i; break; }
                }
                if (circuit == -1) return null;
            } else {
                if (ingredients.size()>=(allowPair?2:1) || part.chance != part.maxChance) return null;
                var variants = ingredient.getItems();
                if (variants.length == 0) return null;
                int amount = part.content instanceof SizedIngredient sized ? sized.count() : variants[0].getCount();
                if (amount < 1) return null;
                var choices=new ArrayList<ItemStack>();
                for (int i=0;i<variants.length && i<(allowPair?64:1);i++) {
                    if (variants[i].isEmpty() || amount>variants[i].getMaxStackSize()) continue;
                    var stack=variants[i].copyWithCount(amount);
                    if (ingredient.test(stack)) choices.add(stack);
                }
                if (choices.isEmpty()) return null;
                ingredients.add(List.copyOf(choices));
            }
        }
        if (ingredients.isEmpty()) return null;
        // Standard single-block OC. Disabling sub-tick parallels needs no live machine or inventory.
        var adjusted = OverclockingLogic.NON_PERFECT_OVERCLOCK.getModifier(null,recipe,voltage,false).apply(recipe.copy());
        if (adjusted == null || adjusted.duration <= 0) return null;
        long eut = adjusted.getInputEUt().getTotalEU();
        if (eut <= 0 || eut > voltage) return null;
        var route=new Route(machine,recipe.id,ingredients.get(0).get(0),count,circuit,recipe.duration,adjusted.duration,eut);
        return new Spec(route,ingredients.get(0),ingredients.size()==2?ingredients.get(1):List.of());
    }

    private static long ceil(long amount, long unit) { return (amount + unit - 1) / unit; }

    static int number(String text, int min) {
        if (!text.matches("[0-9]{1,7}")) throw new IllegalArgumentException(USAGE);
        int n = Integer.parseInt(text);
        if (n < min || n > 1_000_000) throw new IllegalArgumentException("数量应在 " + min + " 至 1000000 之间");
        return n;
    }

    static ItemStack product(String text, ItemStack held) {
        if (text.equals("手持")) {
            if (held.isEmpty()) throw new IllegalArgumentException("请在主手拿一件目标产物");
            return held.copyWithCount(1);
        }
        String id = text.toLowerCase(Locale.ROOT);
        if (text.startsWith("粗") && METALS.containsKey(text.substring(1))) {
            String metal=METALS.get(text.substring(1));
            id=(Set.of("gold","iron","copper").contains(metal)?"minecraft:":"gtceu:")+"raw_"+metal;
        } else if (text.length() > 1) {
            String metal = METALS.get(text.substring(0,text.length()-1));
            String form = FORMS.get(text.substring(text.length()-1));
            if (metal != null && form != null) {
                boolean vanilla = Set.of("block","ore","ingot").contains(form) && Set.of("copper","gold","iron").contains(metal);
                id = (vanilla ? "minecraft:" : "gtceu:") + metal + "_" + form;
            }
        }
        var key = ResourceLocation.tryParse(id);
        if (key == null || !BuiltInRegistries.ITEM.containsKey(key))
            throw new IllegalArgumentException("无法识别产物 " + text + "，可用手持或物品注册 ID");
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(key));
        if (stack.isEmpty()) throw new IllegalArgumentException("请选择有效产物");
        return stack;
    }
}
