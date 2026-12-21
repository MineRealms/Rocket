package cn.minerealms.ImmersiveAstra.elevator;

import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Append the new plant to the original build order so old save cursors keep their meaning. */
final class TitanFitout {
    private TitanFitout() {}

    private static final List<BlockState> PALETTE = new ArrayList<>();
    private static final int FIRST = 3;

    static BlockState casing(String name) {
        String path = switch (name) {
            case "zpm" -> "zpm_machine_casing";
            case "uvh" -> "uv_machine_casing";
            case "zb" -> "zpm_lapotronic_battery";
            case "ub" -> "uv_lapotronic_battery";
            case "mk2" -> "fusion_casing_mk2";
            case "mk3" -> "fusion_casing_mk3";
            case "coil" -> "superconducting_coil";
            case "pall" -> "palladium_substation";
            case "vent" -> "computer_heat_vent";
            case "cpu" -> "computer_casing";
            case "assembly" -> "assembly_line_unit";
            case "cold" -> "frostproof_machine_casing";
            case "power" -> "high_power_casing";
            case "control" -> "advanced_computer_casing";
            case "frame" -> "sturdy_machine_casing";
            case "deck" -> "clean_machine_casing";
            case "robust" -> "robust_machine_casing";
            default -> throw new IllegalArgumentException("Unknown Titan casing " + name);
        };
        var id = ResourceLocation.fromNamespaceAndPath("gtceu", path);
        if (name.equals("pall") && !BuiltInRegistries.BLOCK.containsKey(id))
            id = ResourceLocation.fromNamespaceAndPath("gtceu", "palladium_substation_casing");
        return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(
                () -> new IllegalStateException("Missing Titan casing " + name)).defaultBlockState();
    }

    static int[] append(int[] foundation) throws IOException {
        var extra = new IntArrayList();
        try (var stream = TitanFitout.class.getResourceAsStream("/data/immersiveastra/heavy_titan_fitout.json")) {
            if (stream == null) throw new IOException("Missing Titan plant");
            var cache = new java.util.HashMap<String,Integer>();
            for (var value : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonArray()) {
                var row = value.getAsJsonArray();
                int start = row.get(0).getAsInt(), end = row.get(1).getAsInt();
                int y = row.get(2).getAsInt(), z = row.get(3).getAsInt();
                int material = cache.computeIfAbsent(row.get(4).getAsString(), key -> {
                    PALETTE.add(casing(key));
                    return FIRST + PALETTE.size() - 1;
                });
                if (start < -112 || end > 112 || start >= end || z < -112 || z >= 112 || y < 0 || y > 52)
                    throw new IOException("Invalid Titan plant bounds");
                for (int x = start; x < end; x++)
                    extra.add((material << 24) | ((x + 128) << 16) | ((z + 128) << 8) | (y + 128));
            }
        }
        int[] plan = Arrays.copyOf(foundation, foundation.length + extra.size());
        extra.getElements(0, plan, foundation.length, extra.size());
        return plan;
    }

    static BlockState state(int material) {
        return PALETTE.get(material - FIRST);
    }
}
