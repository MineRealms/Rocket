import jdk.jfr.consumer.RecordingFile;
import jdk.jfr.consumer.RecordedFrame;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Reads JFR directly so repeated class-loader metadata is never expanded to a giant JSON file. */
public class FlightProfileSummary {
    public static void main(String[] args) throws Exception {
        if (args.length != 1 && args.length != 3) {
            throw new IllegalArgumentException("Usage: java FlightProfileSummary.java recording.jfr [start-ISO end-ISO]");
        }
        Instant start = args.length == 3 ? Instant.parse(args[1]) : Instant.MIN;
        Instant end = args.length == 3 ? Instant.parse(args[2]) : Instant.MAX;
        Map<String, Integer> leaves = new HashMap<>(), callers = new HashMap<>();
        int samples = 0, respawn = 0;
        try (RecordingFile recording = new RecordingFile(Path.of(args[0]))) {
            while (recording.hasMoreEvents()) {
                var event = recording.readEvent();
                String type = event.getEventType().getName();
                if (!(type.equals("jdk.ExecutionSample") || type.equals("jdk.NativeMethodSample"))
                        || event.getStartTime().isBefore(start) || event.getStartTime().isAfter(end)) continue;
                var thread = event.getThread("sampledThread");
                var stack = event.getStackTrace();
                if (thread == null || !"Render thread".equals(thread.getJavaName()) || stack == null) continue;
                samples++;
                boolean first = true, inRespawn = false;
                var seen = new HashSet<String>();
                for (RecordedFrame frame : stack.getFrames()) {
                    var method = frame.getMethod();
                    String name = method.getType().getName() + "." + method.getName();
                    if (first) { leaves.merge(name, 1, Integer::sum); first = false; }
                    if (seen.add(name)) callers.merge(name, 1, Integer::sum);
                    if (method.getName().equals("m_7992_") || method.getName().equals("handleRespawn")) inRespawn = true;
                }
                if (inRespawn) respawn++;
            }
        }
        System.out.println("renderSamples=" + samples + " respawnSamples=" + respawn);
        print("Leaf samples", leaves);
        print("Inclusive samples (not additive)", callers);
    }

    private static void print(String label, Map<String, Integer> counts) {
        System.out.println(label);
        counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(15).forEach(entry -> System.out.println(entry.getValue() + " " + entry.getKey()));
    }
}
