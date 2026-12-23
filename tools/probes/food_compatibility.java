// Rosetta method body, usable on Forge 1.20.1 and NeoForge 1.21.1 test servers.
Class<?> hooks;
try {
    hooks = Class.forName("net.minecraftforge.server.ServerLifecycleHooks");
} catch (ClassNotFoundException absent) {
    hooks = Class.forName("net.neoforged.neoforge.server.ServerLifecycleHooks");
}
var server = (net.minecraft.server.MinecraftServer) hooks.getMethod("getCurrentServer").invoke(null);
if (server == null) throw new IllegalStateException("No test server is running");
java.util.function.Supplier<String> inspectFood = () -> {
    try {
    var errors = new java.util.ArrayList<String>();
    var expected = java.util.Map.ofEntries(
            java.util.Map.entry("martian_salt_tuber", "vegetable"),
            java.util.Map.entry("martian_lantern_fruit", "fruit"),
            java.util.Map.entry("martian_tuber_slices", "vegetable"),
            java.util.Map.entry("martian_baked_tuber", "vegetable"),
            java.util.Map.entry("martian_stew", "fruit vegetable"),
            java.util.Map.entry("martian_pita", "fruit grain vegetable"),
            java.util.Map.entry("dusk_fruit_leather", "fruit"),
            java.util.Map.entry("proxima_dusk_berry", "fruit"),
            java.util.Map.entry("proxima_frost_cap", "vegetable"),
            java.util.Map.entry("proxima_night_loaf", "grain vegetable"),
            java.util.Map.entry("dustroot", "vegetable"),
            java.util.Map.entry("habitat_civic_ration", "grain vegetable"),
            java.util.Map.entry("example_item", ""));
    var foods = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
            net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:foods"));
    var unclassified = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
            net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:foods/unclassified"));
    var foodMethod = net.minecraft.world.item.ItemStack.class.getMethod("getFoodProperties",
            net.minecraft.world.entity.LivingEntity.class);
    int edibleCount = 0;
    for (var item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
        if (!id.getNamespace().equals("immersiveastra")) continue;
        var stack = new net.minecraft.world.item.ItemStack(item);
        if (foodMethod.invoke(stack, new Object[] {null}) == null) continue;
        edibleCount++;
        var groups = expected.get(id.getPath());
        if (groups == null) {
            errors.add("New edible without ingredient-based classification: " + id);
            continue;
        }
        if (!stack.is(foods)) errors.add("Missing food inventory tag: " + id);
        if (stack.is(unclassified) != groups.isEmpty()) errors.add("Wrong unclassified status: " + id);
        for (var group : java.util.List.of("fruit", "grain", "vegetable", "dairy", "protein")) {
            for (var nutrient : java.util.List.of("gtmfo:nutrient/" + group,
                    "diet:" + switch (group) {
                        case "fruit" -> "fruits";
                        case "grain" -> "grains";
                        case "vegetable" -> "vegetables";
                        case "protein" -> "proteins";
                        default -> "dairy";
                    })) {
                var tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                        net.minecraft.resources.ResourceLocation.tryParse(nutrient));
                if (stack.is(tag) != groups.contains(group)) errors.add("Wrong " + nutrient + " for " + id);
            }
        }
    }
    for (var name : expected.keySet()) {
        if (name.equals("example_item")) continue;
        var id = net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:" + name);
        if (!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) errors.add("Missing food: " + id);
    }
    var crops = java.util.Map.ofEntries(
            java.util.Map.entry("martian_lantern_crop", "martian_lantern_seeds"),
            java.util.Map.entry("martian_tuber_crop", "martian_salt_tuber"),
            java.util.Map.entry("dustroot_crop", "dustroot_seeds"),
            java.util.Map.entry("silvermoss_crop", "silvermoss_spores"),
            java.util.Map.entry("proxima_dusk_briar", "proxima_dusk_berry"),
            java.util.Map.entry("proxima_frost_colony", "proxima_frost_cap"),
            java.util.Map.entry("sulfur_cress_crop", "sulfur_cress"),
            java.util.Map.entry("prism_grain_crop", "prism_grain"),
            java.util.Map.entry("europan_iceleaf_crop", "europan_iceleaf"));
    int cropCount = 0;
    for (var crop : crops.entrySet()) {
        var id = net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:" + crop.getKey());
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id)) continue;
        cropCount++;
        var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id).defaultBlockState();
        var seed = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:" + crop.getValue())));
        for (var season : java.util.List.of("year_round", "spring", "summer", "autumn", "winter")) {
            var tagId = net.minecraft.resources.ResourceLocation.tryParse("sereneseasons:" + season + "_crops");
            if (!block.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, tagId)))
                errors.add("Crop lacks " + tagId + ": " + id);
            if (!seed.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, tagId)))
                errors.add("Planting item lacks " + tagId + ": " + crop.getValue());
        }
    }
    var window = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
            net.minecraft.resources.ResourceLocation.tryParse("immersiveastra:s0_window")).defaultBlockState();
    if (!window.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,
            net.minecraft.resources.ResourceLocation.tryParse("sereneseasons:greenhouse_glass"))))
        errors.add("Station glazing is not greenhouse glass");

    var recipes = new java.util.HashMap<String, net.minecraft.world.item.crafting.Recipe<?>>();
    for (var raw : server.getRecipeManager().getRecipes()) {
        Object recipe = raw;
        String id;
        try {
            id = raw.getClass().getMethod("id").invoke(raw).toString();
            recipe = raw.getClass().getMethod("value").invoke(raw);
        } catch (NoSuchMethodException forgeRecipe) {
            id = raw.getClass().getMethod("getId").invoke(raw).toString();
        }
        recipes.put(id, (net.minecraft.world.item.crafting.Recipe<?>) recipe);
    }
    boolean fd = net.minecraft.core.registries.BuiltInRegistries.RECIPE_SERIALIZER.containsKey(
            net.minecraft.resources.ResourceLocation.tryParse("farmersdelight:cooking"));
    int fdCount = 0;
    for (var name : java.util.List.of("tuber_slices", "martian_stew", "martian_pita", "dusk_fruit_leather")) {
        var id = "immersiveastra:compat/farmersdelight/" + name;
        var recipe = recipes.get(id);
        if ((recipe != null) != fd) errors.add("FD condition failed: " + id + " loaded=" + fd);
        if (recipe == null) continue;
        fdCount++;
        for (var ingredient : recipe.getIngredients()) {
            if (ingredient.getItems().length == 0) errors.add("Unresolved FD ingredient: " + id);
        }
        if (name.equals("tuber_slices")) {
            var tool = (net.minecraft.world.item.crafting.Ingredient) recipe.getClass().getMethod("getTool").invoke(recipe);
            if (tool.getItems().length == 0) errors.add("Unresolved FD knife tag");
        }
    }
    var machines = java.util.Map.ofEntries(
            java.util.Map.entry("lantern_harvest", "greenhouse"),
            java.util.Map.entry("tuber_harvest", "greenhouse"),
            java.util.Map.entry("dusk_berry_harvest", "greenhouse"),
            java.util.Map.entry("frost_cap_harvest", "greenhouse"),
            java.util.Map.entry("dustroot_harvest", "greenhouse"),
            java.util.Map.entry("tuber_slices", "slicer"),
            java.util.Map.entry("microwaved_tuber", "microwave"),
            java.util.Map.entry("cavern_stew", "multicooker"),
            java.util.Map.entry("dusk_preserve", "multicooker"),
            java.util.Map.entry("lantern_pita", "cuisine_assembler"),
            java.util.Map.entry("night_loaf", "cuisine_assembler"));
    int machineCount = 0;
    Class<?> modList;
    try {
        modList = Class.forName("net.minecraftforge.fml.ModList");
    } catch (ClassNotFoundException absent) {
        modList = Class.forName("net.neoforged.fml.ModList");
    }
    boolean gtmfo = (boolean) modList.getMethod("isLoaded", String.class).invoke(modList.getMethod("get").invoke(null), "gtmfo");
    for (var route : machines.entrySet()) {
        boolean available = gtmfo && net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.containsKey(
                net.minecraft.resources.ResourceLocation.tryParse("gtceu:" + route.getValue()));
        if (route.getKey().equals("lantern_pita")) available &= net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(
                net.minecraft.resources.ResourceLocation.tryParse("gtmfo:bun_sliced"));
        boolean present = recipes.containsKey("immersiveastra:" + route.getValue() + "/frontier/" + route.getKey());
        if (present) machineCount++;
        if (present != available) errors.add("GTMFO availability mismatch: " + route.getKey());
    }
    var report = new com.google.gson.JsonObject();
    report.addProperty("passed", errors.isEmpty());
    report.addProperty("edibleItems", edibleCount);
    report.addProperty("yearRoundCrops", cropCount);
    report.addProperty("farmersDelightLoaded", fd);
    report.addProperty("farmersDelightRecipes", fdCount);
    report.addProperty("gtmfoRecipes", machineCount);
    report.add("errors", new com.google.gson.Gson().toJsonTree(errors));
    return report.toString();
    } catch (ReflectiveOperationException error) {
        throw new IllegalStateException("Food compatibility probe could not inspect a runtime API", error);
    }
};
return server.isSameThread() ? inspectFood.get() : server.submit(inspectFood).get(30, java.util.concurrent.TimeUnit.SECONDS);
