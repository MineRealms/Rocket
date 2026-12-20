package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keep TaCZ's one-ammo-per-gun invariant, including its unload, HUD, box and packet paths. */
public final class Chambering {
    private static final List<String> BASE = List.of("m95", "m107");
    private static final String STANDARD = "tacz:50bmg";

    private Chambering() {}

    static String target(String id, String ammo) {
        for (String model : BASE) {
            String normal = "tacz:" + model, special = "immersiveastra:" + model + "_du";
            if (id.equals(normal) && ammo.equals(TaczIntegration.ROUND)) return special;
            if (id.equals(special) && ammo.equals(STANDARD)) return normal;
        }
        return null;
    }

    /** Transform just the reload input, before TaCZ builds both the index and network cache. */
    public static Map<ResourceLocation, JsonElement> reload(Map<ResourceLocation, JsonElement> input, String type) {
        if (!TaczIntegration.enabled()) {
            String path = switch (type) {
                case "GUN_DATA" -> "arclight_amr_data";
                case "GUN_INDEX" -> "arclight_amr";
                case "AMMO_INDEX" -> "depleted_uranium_round";
                default -> null;
            };
            if (path == null) return input;
            var filtered = new LinkedHashMap<>(input);
            filtered.remove(ResourceLocation.fromNamespaceAndPath("immersiveastra", path));
            return filtered;
        }
        if (!type.equals("GUN_DATA") && !type.equals("GUN_INDEX")) return input;
        boolean index = type.equals("GUN_INDEX");
        var out = new LinkedHashMap<>(input);
        for (String model : BASE) {
            String suffix = index ? "" : "_data";
            JsonElement original = input.get(ResourceLocation.parse("tacz:" + model + suffix));
            if (original == null || !original.isJsonObject()) continue;
            JsonObject copy = original.getAsJsonObject().deepCopy();
            if (index) {
                if (!("tacz:" + model + "_data").equals(copy.has("data") ? copy.get("data").getAsString() : "")) continue;
                copy.addProperty("data", "immersiveastra:" + model + "_du_data");
                copy.addProperty("name", "immersiveastra.gun." + model + "_du.name");
                copy.addProperty("tooltip", "immersiveastra.tacz.amr_hint");
            } else {
                if (!copy.has("ammo") || !STANDARD.equals(copy.get("ammo").getAsString())) continue;
                copy.addProperty("ammo", TaczIntegration.ROUND);
                if (copy.has("bullet") && copy.get("bullet").isJsonObject()) {
                    JsonObject bullet = copy.getAsJsonObject("bullet");
                    if (bullet.has("extra_damage") && bullet.get("extra_damage").isJsonObject()) {
                        JsonObject extra = bullet.getAsJsonObject("extra_damage");
                        if (extra.has("armor_ignore") && extra.get("armor_ignore").isJsonPrimitive()
                                && extra.getAsJsonPrimitive("armor_ignore").isNumber()) {
                            double old = extra.get("armor_ignore").getAsDouble();
                            extra.addProperty("armor_ignore", Math.max(old, Math.min(.85, old + .15)));
                        }
                    }
                }
            }
            out.putIfAbsent(ResourceLocation.parse("immersiveastra:" + model + "_du" + suffix), copy);
        }
        return out;
    }

    public static Map<ResourceLocation, List<JsonElement>> tags(Map<ResourceLocation, List<JsonElement>> input) {
        if (!TaczIntegration.enabled()) return input;
        var out = new LinkedHashMap<>(input);
        for (String model : BASE) {
            var tags = input.get(ResourceLocation.parse("tacz:allow_attachments/" + model));
            if (tags != null) out.putIfAbsent(ResourceLocation.parse("immersiveastra:allow_attachments/" + model + "_du"), tags);
        }
        return out;
    }
}
