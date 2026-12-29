import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;

/** Stream Minecraft's own JFR without copying player addresses or dumping packet payloads. */
public final class MultiplayerJfr {
    private static String escape(String key) {
        var out = new StringBuilder();
        for (char ch : key.toCharArray()) {
            if (ch == '"' || ch == '\\') out.append('\\').append(ch);
            else if (ch < 32) out.append(String.format("\\u%04x", (int) ch));
            else out.append(ch);
        }
        return out.toString();
    }

    private static String statistics(List<Double> values) {
        if (values.isEmpty()) return "null";
        Collections.sort(values);
        int n = values.size();
        return "{\"samples\":" + n + ",\"median\":" + (values.get((n - 1) / 2) + values.get(n / 2)) / 2
                + ",\"p95\":" + values.get((int)Math.ceil(n * .95) - 1) + ",\"max\":" + values.get(n - 1) + "}";
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected file, start epoch ms, end epoch ms");
        long start = Long.parseLong(args[1]);
        long end = Long.parseLong(args[2]);
        if (end <= start) throw new IllegalArgumentException("Invalid sampling window");
        var ticks = new ArrayList<Double>();
        var pauses = new ArrayList<Double>();
        var generation = new TreeMap<String, List<Double>>();
        var packets = new TreeMap<String, long[]>();
        var network = new TreeMap<Long, long[]>();
        long summarySent = 0, summaryReceived = 0, summaries = 0, collections = 0;
        long firstTick = Long.MAX_VALUE, lastTick = Long.MIN_VALUE;
        try (var recording = new RecordingFile(Path.of(args[0]))) {
            while (recording.hasMoreEvents()) {
                RecordedEvent event = recording.readEvent();
                long timestamp = event.getStartTime().toEpochMilli();
                if (timestamp < start || timestamp >= end) continue;
                String name = event.getEventType().getName();
                double millis = event.getDuration().toNanos() / 1e6;
                switch (name) {
                    case "minecraft.ServerTickTime" -> {
                        // Mojang names this field with @Name in some releases.
                        double tickMs = event.hasField("averageTickDuration")
                                ? event.getDuration("averageTickDuration").toNanos() / 1e6
                                : event.getLong("averageTickDurationNanos") / 1e6;
                        ticks.add(tickMs);
                        firstTick = Math.min(firstTick, timestamp);
                        lastTick = Math.max(lastTick, timestamp);
                    }
                    case "jdk.GarbageCollection" -> collections++;
                    case "jdk.GCPhasePause" -> pauses.add(millis);
                    case "minecraft.ChunkGeneration" -> generation.computeIfAbsent(
                            event.getString(event.hasField("status") ? "status" : "targetStatus"), ignored -> new ArrayList<>()).add(millis);
                    case "minecraft.PacketSent", "minecraft.PacketReceived" -> {
                        int bytes = event.getInt("bytes");
                        int direction = name.endsWith("Sent") ? 0 : 1;
                        network.computeIfAbsent((timestamp - start) / 1000, ignored -> new long[2])[direction] += bytes;
                        String key = (direction == 0 ? "tx/" : "rx/") + event.getValue("protocolId")
                                + "/" + event.getValue("packetId");
                        var counts = packets.computeIfAbsent(key, ignored -> new long[2]);
                        counts[0]++;
                        counts[1] += bytes;
                    }
                    case "minecraft.NetworkSummary" -> {
                        summaries++;
                        summarySent += event.getLong("sentBytes");
                        summaryReceived += event.getLong("receivedBytes");
                    }
                    default -> {}
                }
            }
        }
        var json = new StringBuilder("{\"averageTickMs\":").append(statistics(ticks));
        json.append(",\"tickCoverageMs\":").append(ticks.isEmpty() ? "null" : lastTick - firstTick);
        json.append(",\"gcCollections\":").append(collections);
        json.append(",\"gcPauseMs\":").append(statistics(pauses));
        json.append(",\"gcPauseSumMs\":").append(pauses.stream().mapToDouble(Double::doubleValue).sum());
        json.append(",\"chunkGenerationMsByStage\":{");
        for (var entry : generation.entrySet()) {
            json.append('"').append(escape(entry.getKey())).append("\":").append(statistics(entry.getValue())).append(',');
        }
        if (!generation.isEmpty()) json.setLength(json.length() - 1);
        json.append("},\"networkSummaries\":").append(summaries);
        json.append(",\"summarySentBytes\":").append(summarySent);
        json.append(",\"summaryReceivedBytes\":").append(summaryReceived);
        json.append(",\"packetBytesBySecond\":[");
        for (var entry : network.entrySet()) {
            json.append('[').append(entry.getKey()).append(',').append(entry.getValue()[0])
                    .append(',').append(entry.getValue()[1]).append("],");
        }
        if (!network.isEmpty()) json.setLength(json.length() - 1);
        json.append("],\"packetCountsAndBytes\":{");
        for (var entry : packets.entrySet()) {
            json.append('"').append(escape(entry.getKey())).append("\":[").append(entry.getValue()[0])
                    .append(',').append(entry.getValue()[1]).append("],");
        }
        if (!packets.isEmpty()) json.setLength(json.length() - 1);
        System.out.println(json.append("}}"));
    }
}
