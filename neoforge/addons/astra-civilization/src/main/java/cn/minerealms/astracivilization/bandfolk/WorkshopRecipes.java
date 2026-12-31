package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;

/** Plans only against the staging box and quantities actually reported by the runners. */
final class WorkshopRecipes {
    private static final Map<RecipeManager,Map<Item,List<RecipeHolder<CraftingRecipe>>>> INDEX = new WeakHashMap<>();
    private final ServerLevel level;
    private final Map<Item,List<RecipeHolder<CraftingRecipe>>> recipes;
    private final WorkLessons lessons;
    private int budget = 384;
    private static final int DEPTH = 5;

    static void reload(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        if (event.getPlayer()==null) INDEX.clear();
    }

    WorkshopRecipes(ServerLevel level,WorkLessons lessons) {
        this.lessons=lessons;
        this.level = level;
        recipes = INDEX.computeIfAbsent(level.getRecipeManager(), manager -> {
            Map<Item,List<RecipeHolder<CraftingRecipe>>> index = new HashMap<>();
            for (var recipe : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
                var value = recipe.value();
                if (!regular(value)) continue;
                var out = value.getResultItem(level.registryAccess());
                if (plain(out)) index.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(recipe);
            }
            index.values().forEach(list -> list.sort(Comparator.comparing(r -> r.id().toString())));
            return index;
        });
    }

    private static boolean regular(CraftingRecipe recipe) {
        return (recipe.getClass()==ShapedRecipe.class || recipe.getClass()==ShapelessRecipe.class)
                && !recipe.isSpecial() && !recipe.getIngredients().isEmpty() && recipe.getIngredients().size()<=9;
    }

    static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && !NeoCivilCompat.hasData(stack) && !stack.isDamageableItem() && stack.getMaxStackSize()>1;
    }

    static String id(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    static Item item(String name) {
        var key = ResourceLocation.tryParse(name);
        return key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
    }

    static final class Plan {
        final Map<Item,Integer> left, local, pull = new LinkedHashMap<>();
        CompoundTag next;
        Item missing;
        int shortage, cycles;
        double learned;
        Plan(Map<Item,Integer> bench,Map<Item,Integer> total) {
            left = new HashMap<>(total);
            local = new HashMap<>(bench);
        }
        Plan(Plan other) {
            this(other.local,other.left);
            pull.putAll(other.pull);
            next = other.next;
            missing = other.missing;
            shortage = other.shortage;
            cycles = other.cycles;
            learned = other.learned;
        }
        double cost() { return cycles * 3 + pull.size() * 5 + learned; }
        void consume(Item item,int n) {
            left.merge(item,-n,Integer::sum);
            int here = Math.min(n,local.getOrDefault(item,0));
            local.merge(item,-here,Integer::sum);
            if (n>here) pull.merge(item,n-here,Integer::sum);
        }
    }

    Plan plan(Item product,int quantity,Map<Item,Integer> bench,Map<Item,Integer> total) {
        return require(new Plan(bench,total),product,quantity,new HashSet<>());
    }

    // Spend the bounded search on routes supported by observed stock first.
    // A long list of modded variants must not exhaust it before a common recipe.
    private List<RecipeHolder<CraftingRecipe>> routes(Item item,int wanted,Map<Item,Integer> available) {
        var options=recipes.getOrDefault(item,List.of());
        if (options.size()<2) return options;
        var score=new IdentityHashMap<RecipeHolder<CraftingRecipe>,Integer>();
        for (var recipe:options) {
            var value = recipe.value();
            int output=value.getResultItem(level.registryAccess()).getCount();
            int runs=(wanted+output-1)/output;
            int slots=0, coverage=0;
            for (var slot:value.getIngredients()) {
                if (slot.isEmpty()) continue;
                slots++;
                int best=0;
                for (var part:slot.getItems()) {
                    int n=available.getOrDefault(part.getItem(),0);
                    if (n>=runs) { best=2; break; }
                    if (n>0) best=1;
                }
                coverage+=best;
            }
            score.put(recipe,coverage*100/Math.max(1,slots));
        }
        // Stable sort preserves the deterministic recipe id order on a tie.
        var sorted=new ArrayList<>(options);
        sorted.sort(Comparator.<RecipeHolder<CraftingRecipe>>comparingInt(score::get).reversed()
                .thenComparing(r -> !r.id().getNamespace().equals("minecraft")));
        return sorted;
    }

    private int rank(Item item,Map<Item,Integer> available) {
        int stock=available.getOrDefault(item,0);
        if (stock>0) return 10+stock;
        for (var holder : recipes.getOrDefault(item,List.of())) {
            var recipe = holder.value();
            if (recipe.getIngredients().stream().filter(i->!i.isEmpty()).allMatch(i ->
                    Arrays.stream(i.getItems()).anyMatch(s -> available.getOrDefault(s.getItem(),0)>0))) return 2;
        }
        return 0;
    }

    private List<Item> choices(Ingredient ingredient,Map<Item,Integer> available,Set<Item> parents) {
        // Never sort a mod's entire tag, or re-evaluate candidate recipes in a comparator.
        var scores=new LinkedHashMap<Item,Integer>();
        for (var candidate:ingredient.getItems()) {
            var k=candidate.getItem();
            if (!plain(candidate) || parents.contains(k) || scores.containsKey(k)) continue;
            int count=available.getOrDefault(k,0);
            if (count>0) scores.put(k,10+count);
            else if (scores.size()<32) scores.put(k,rank(k,available));
        }
        return scores.keySet().stream().sorted(Comparator.comparingInt((Item k)->scores.get(k)).reversed())
                .limit(12).toList();
    }

    // A branch owns its simulated stock. Sibling requirements cannot both spend the same log.
    private Plan require(Plan plan,Item item,int n,Set<Item> parents) {
        int used = Math.min(n,plan.left.getOrDefault(item,0));
        if (used>0) plan.consume(item,used);
        n -= used;
        if (n==0) return plan;
        Plan best = null, failed = null;
        if (parents.size()<DEPTH && parents.add(item)) {
            for (var holder:routes(item,n,plan.left)) {
                if (--budget<0) break;
                var recipe = holder.value();
                var result = recipe.getResultItem(level.registryAccess());
                int runs = (n+result.getCount()-1)/result.getCount();
                if (runs>64) continue;
                var trial = new Plan(plan);
                var step = new CompoundTag();
                step.putString("Recipe",holder.id().toString());
                step.putString("Output",id(item));
                step.putInt("Yield",result.getCount());
                boolean valid = true;
                int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
                for (int i=0; i<recipe.getIngredients().size(); i++) {
                    var ingredient=recipe.getIngredients().get(i);
                    if (ingredient.isEmpty()) continue;
                    var available=trial.left;
                    var choices=choices(ingredient,available,parents);
                    Plan selected=null, shortage=null;
                    Item picked=null;
                    for (var choice : choices) {
                        if (--budget<0) break;
                        var branch=require(new Plan(trial),choice,runs,parents);
                        if (branch.missing!=null) {
                            if (shortage==null) shortage=branch;
                            continue;
                        }
                        if (selected==null || branch.cost()<selected.cost()) {
                            selected=branch;
                            picked=choice;
                        }
                        // Keep the bounded search for downstream slots once a usable variant exists.
                        break;
                    }
                    if (selected==null) {
                        if (failed==null && shortage!=null) failed=shortage;
                        valid=false;
                        break;
                    }
                    trial=selected;
                    step.putString("I"+(i/width*3+i%width),id(picked));
                }
                if (!valid || assemble(level,step).isEmpty()) continue;
                int extra = runs*result.getCount()-n;
                trial.left.merge(item,extra,Integer::sum);
                trial.local.merge(item,extra,Integer::sum);
                if (trial.next==null) trial.next=step;
                trial.cycles+=runs;
                trial.learned+=runs*lessons.method(holder.id().toString());
                if (best==null || trial.cost()<best.cost()) best=trial;
            }
            parents.remove(item);
        }
        if (best!=null) return best;
        if (failed!=null) return failed;
        plan.missing=item;
        plan.shortage=n;
        return plan;
    }

    private static ItemStack assemble(ServerLevel level,CompoundTag step) {
        var key=ResourceLocation.tryParse(step.getString("Recipe"));
        if (key==null || !(level.getRecipeManager().byKey(key).map(RecipeHolder::value).orElse(null) instanceof CraftingRecipe recipe)
                || !regular(recipe)) return ItemStack.EMPTY;
        var grid=new TransientCraftingContainer(new AbstractContainerMenu(null,-1) {
            @Override public boolean stillValid(Player p) { return false; }
            @Override public ItemStack quickMoveStack(Player p,int slot) { return ItemStack.EMPTY; }
        },3,3);
        for(int i=0; i<9; i++) if(step.contains("I"+i)) {
            var input=new ItemStack(item(step.getString("I"+i)));
            if (!plain(input)) return ItemStack.EMPTY;
            grid.setItem(i,input);
        }
        if (!recipe.matches(grid.asCraftInput(),level) || recipe.getRemainingItems(grid.asCraftInput()).stream().anyMatch(s -> !s.isEmpty()))
            return ItemStack.EMPTY;
        var made=recipe.assemble(grid.asCraftInput(),level.registryAccess());
        return plain(made) && made.is(item(step.getString("Output"))) && made.getCount()==step.getInt("Yield")
                ? made : ItemStack.EMPTY;
    }

    // Only vanilla storage is permitted. Validate the whole transaction, including
    // output space after consumption, before writing changed slots on the server thread.
    static String craft(CrewOrder w,Container box,CompoundTag step) {
        var made=assemble(w.level,step);
        if (made.isEmpty()) return "配方已变，请重新核对";
        var trial=new SimpleContainer(box.getContainerSize());
        for(int i=0;i<box.getContainerSize();i++) trial.setItem(i,box.getItem(i).copy());
        for(int i=0;i<9;i++) if (step.contains("I"+i)) {
            var part = new ItemStack(item(step.getString("I"+i)));
            if (CrewOrder.count(trial,part)<=w.reserve(Workshop.BOX,part)) return "材料已变化，重新调度";
            for(int j=0;j<trial.getContainerSize();j++) if(CrewOrder.same(trial.getItem(j),part)) {
                trial.removeItem(j,1);
                break;
            }
        }
        HandJobs.insert(trial,made);
        if (!made.isEmpty()) return "协作箱已满，原料未扣";
        for(int i=0;i<box.getContainerSize();i++) if(!ItemStack.matches(box.getItem(i),trial.getItem(i)))
            box.setItem(i,trial.getItem(i));
        box.setChanged();
        return null;
    }
}
