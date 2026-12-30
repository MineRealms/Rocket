package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Translate only at the display boundary. Stored job stages and command arguments remain unchanged. */
final class CrewText {
    private static final String PREFIX = "bandfolk.crew.";
    private static final Map<String, String> FALLBACKS = loadMessages();
    private static final Map<String, String> MESSAGES = new HashMap<>();

    private static final List<ReportLine> REPORTS = new ArrayList<>();

    static {
        FALLBACKS.forEach((key, value) -> {
            MESSAGES.put(value, key);
            if ((key.startsWith(PREFIX + "profile.") || key.startsWith(PREFIX + "stats.")) && value.contains("%s"))
                REPORTS.add(new ReportLine(key, value.split("%s", -1), key.startsWith(PREFIX + "stats.")));
        });
        REPORTS.sort(Comparator.comparingInt((ReportLine row) -> FALLBACKS.get(row.key).length()).reversed());
    }

    private CrewText() {}

    // The older simulation and the IA bridge both return Chinese status strings.
    // Index only this mod's bundled messages, never a player's active language pack.
    private static Map<String, String> loadMessages() {
        var entries = new HashMap<String, String>();
        for (var domain : List.of("ia_crew", "bandfolk_crew")) {
            loadMessages(entries, domain);
        }
        return Map.copyOf(entries);
    }

    private static void loadMessages(Map<String, String> entries, String domain) {
        try (var stream = CrewText.class.getResourceAsStream("/assets/" + domain + "/lang/zh_cn.json")) {
            if (stream == null) return;
            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(e ->
                    entries.put(e.getKey(), e.getValue().getAsString()));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load crew messages", e);
        }
    }

    static MutableComponent tr(String key, Object... args) {
        String id = PREFIX + key;
        return Component.translatableWithFallback(id, FALLBACKS.get(id), args);
    }

    /** Unknown messages are opaque, including names, item data and recipe identifiers. */
    static MutableComponent text(String source) {
        int receipt = source.lastIndexOf(" 累计签收 ");
        if (receipt > 0 && source.substring(receipt + 6).matches("[0-9]+"))
            return tr("orders.freight_total", source.substring(0, receipt), source.substring(receipt + 6));
        String key = MESSAGES.get(source);
        return key == null ? Component.literal(source) : Component.translatableWithFallback(key, source);
    }

    static MutableComponent report(String source) {
        if (!source.contains("\n")) return reportLine(source);
        var result = Component.empty();
        String[] lines = source.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) result.append("\n");
            result.append(reportLine(lines[i]));
        }
        return result;
    }

    // Match whole, known simulation records only. Names and IDs in profile records
    // are always literal. Only the separate stats records carry enum-like labels.
    private record ReportLine(String key, String[] parts, boolean labels) {
        MutableComponent match(String source) {
            if (!source.startsWith(parts[0]) || !source.endsWith(parts[parts.length - 1])) return null;
            int offset = parts[0].length();
            Object[] args = new Object[parts.length - 1];
            for (int i = 1; i < parts.length; i++) {
                int end = i == args.length ? source.length() - parts[i].length() : source.indexOf(parts[i], offset);
                if (end < offset) return null;
                String field = source.substring(offset, end);
                args[i - 1] = labels ? text(field) : field;
                offset = end + parts[i].length();
            }
            return Component.translatableWithFallback(key, FALLBACKS.get(key), args);
        }
    }

    private static MutableComponent reportLine(String line) {
        if (line.contains("　")) {
            var result = Component.empty();
            var fields = line.split("　", -1);
            for (int i = 0; i < fields.length; i++) {
                if (i > 0) result.append("　");
                result.append(reportLine(fields[i]));
            }
            return result;
        }
        if (MESSAGES.containsKey(line)) return text(line);
        for (var template : REPORTS) {
            var translated = template.match(line);
            if (translated != null) return translated;
        }
        return text(line);
    }

    /** Named dialogue from NpcConversation and NpcExpression travels over the existing string bridge. */
    static Component dialogue(String line) {
        if (MESSAGES.containsKey(line)) return text(line);
        for (var entry : MESSAGES.entrySet()) {
            String key = entry.getValue();
            if (!key.startsWith(PREFIX + "talk.") && !key.startsWith(PREFIX + "emotion.")) continue;
            String pattern = entry.getKey();
            if (!pattern.contains("%s")) continue;
            var parts = pattern.split("%s", -1);
            int from = parts[0].length(), end = line.length() - parts[parts.length - 1].length();
            if (!line.startsWith(parts[0]) || !line.endsWith(parts[parts.length - 1]) || end <= from) continue;
            String value = line.substring(from, end);
            if (parts.length == 3) {
                int separator = value.indexOf(parts[1]);
                if (separator < 0) continue;
                return Component.translatable(key, speaker(value.substring(0, separator)),
                        speaker(value.substring(separator + parts[1].length())));
            }
            boolean need = key.equals(PREFIX + "talk.need") || key.equals(PREFIX + "talk.need_help")
                    || key.equals(PREFIX + "talk.self");
            return Component.translatable(key, need ? text(value) : speaker(value));
        }
        return report(line);
    }

    private static Component speaker(String name) {
        return switch (name) {
            case "你", "那位同伴", "一位同伴" -> text(name);
            default -> Component.literal(name);
        };
    }
}
