package cn.minerealms.ImmersiveAstra.workflow;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The exchange format contains only graph settings, never credentials, execution state or inventories. */
public final class WorkflowGraph {
    public static final int MAX_BYTES = 36_000;
    private static final int MAX_NODES = 256, MAX_LINKS = 768;
    private static final Gson JSON = new Gson();

    public record Node(String id, String type, double x, double y, JsonObject params) {
        public String text(String key, String fallback) {
            var value = params.get(key);
            return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                    ? value.getAsString() : fallback;
        }

        public long number(String key, long fallback) {
            var value = params.get(key);
            if (value == null || !value.isJsonPrimitive()) return fallback;
            try {
                return Long.parseLong(value.getAsString());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
    }

    public record Link(String from, String out, String to, String in) {}
    private record Port(String node, String pin) {}

    public final String name;
    public final List<Node> nodes;
    public final List<Link> links;
    private final Map<String, Node> byId = new LinkedHashMap<>();
    private final Map<Port, Link> incoming = new HashMap<>();
    private final Map<Port, List<Link>> outgoing = new HashMap<>();

    private WorkflowGraph(String name, List<Node> nodes, List<Link> links) {
        this.name = name;
        this.nodes = List.copyOf(nodes);
        this.links = List.copyOf(links);
        for (var node : nodes) byId.put(node.id, node);
        for (var link : links) {
            incoming.putIfAbsent(new Port(link.to, link.in), link);
            outgoing.computeIfAbsent(new Port(link.from, link.out), ignored -> new ArrayList<>()).add(link);
        }
    }

    public static WorkflowGraph blank() { return new WorkflowGraph("", List.of(), List.of()); }
    public Node node(String id) { return byId.get(id); }
    public Link input(String node, String pin) { return incoming.get(new Port(node, pin)); }
    public List<Link> outputs(String node, String pin) { return outgoing.getOrDefault(new Port(node, pin), List.of()); }

    public static WorkflowGraph read(String encoded) {
        if (encoded.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new IllegalArgumentException("too_large");
        // Limit nesting before handing off to Gson. Templates are data and can come from other players.
        checkDepth(encoded);
        try {
            var object = JsonParser.parseString(encoded).getAsJsonObject();
            if (!"1".equals(object.get("schema").getAsString())) throw new IllegalArgumentException("schema");
            String name = string(object, "name", 80);
            var nodeArray = object.getAsJsonArray("nodes");
            var linkArray = object.getAsJsonArray("links");
            if (nodeArray.size() > MAX_NODES || linkArray.size() > MAX_LINKS) throw new IllegalArgumentException("too_large");
            var nodes = new ArrayList<Node>();
            var ids = new HashSet<String>();
            for (var element : nodeArray) {
                var entry = element.getAsJsonObject();
                String id = identifier(entry, "id");
                if (!ids.add(id)) throw new IllegalArgumentException("duplicate_node");
                var params = entry.getAsJsonObject("params");
                if (params.size() > 32) throw new IllegalArgumentException("too_large");
                nodes.add(new Node(id, identifier(entry, "type"), coordinate(entry, "x"), coordinate(entry, "y"), params.deepCopy()));
            }
            var links = new ArrayList<Link>();
            var unique = new HashSet<Link>();
            for (var element : linkArray) {
                var entry = element.getAsJsonObject();
                var link = new Link(identifier(entry, "from"), identifier(entry, "out"),
                        identifier(entry, "to"), identifier(entry, "in"));
                if (!ids.contains(link.from) || !ids.contains(link.to) || !unique.add(link)) {
                    throw new IllegalArgumentException("invalid_link");
                }
                links.add(link);
            }
            return new WorkflowGraph(name, nodes, links);
        } catch (NullPointerException | IllegalStateException | ClassCastException | UnsupportedOperationException | NumberFormatException | com.google.gson.JsonParseException error) {
            throw new IllegalArgumentException("invalid_json", error);
        }
    }

    private static double coordinate(JsonObject object, String key) {
        double value = object.get(key).getAsDouble();
        if (!Double.isFinite(value) || Math.abs(value) > 100_000) throw new IllegalArgumentException("coordinate");
        return value;
    }

    private static String identifier(JsonObject object, String key) {
        String result = string(object, key, 96);
        if (!result.matches("[a-zA-Z0-9_.:-]+")) throw new IllegalArgumentException("identifier");
        return result;
    }

    private static String string(JsonObject object, String key, int limit) {
        var value = object.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("text");
        String result = value.getAsString();
        if (result.length() > limit || result.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("text");
        }
        return result;
    }

    private static void checkDepth(String source) {
        int level = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '{' || c == '[') {
                if (++level > 16) throw new IllegalArgumentException("too_deep");
            } else if (c == '}' || c == ']') {
                if (--level < 0) throw new IllegalArgumentException("invalid_json");
            }
        }
    }

    public String write() {
        var object = new JsonObject();
        object.addProperty("schema", 1);
        object.addProperty("name", name);
        var nodeArray = new JsonArray();
        for (var node : nodes) {
            var entry = new JsonObject();
            entry.addProperty("id", node.id);
            entry.addProperty("type", node.type);
            entry.addProperty("x", node.x);
            entry.addProperty("y", node.y);
            entry.add("params", node.params);
            nodeArray.add(entry);
        }
        object.add("nodes", nodeArray);
        var linkArray = new JsonArray();
        for (var link : links) {
            var entry = new JsonObject();
            entry.addProperty("from", link.from);
            entry.addProperty("out", link.out);
            entry.addProperty("to", link.to);
            entry.addProperty("in", link.in);
            linkArray.add(entry);
        }
        object.add("links", linkArray);
        return JSON.toJson(object);
    }

    /** Unconnected cards stay in the draft without taking part in execution. */
    Set<String> executionNodes() {
        Set<String> reached = new HashSet<>();
        var queue = new java.util.ArrayDeque<Node>();
        for (var node : nodes) {
            var spec = WorkflowNodes.find(node.type());
            if (spec != null && spec.event() && !outputs(node.id(), "next").isEmpty()) queue.add(node);
        }
        while (!queue.isEmpty()) {
            var node = queue.removeFirst();
            if (!reached.add(node.id())) continue;
            var spec = WorkflowNodes.find(node.type());
            if (spec == null) continue;
            spec.outputs().forEach((pin, type) -> {
                if (type.equals("exec")) outputs(node.id(), pin).forEach(link -> queue.add(node(link.to())));
            });
            spec.inputs().forEach((pin, type) -> {
                var link = input(node.id(), pin);
                if (link != null && !type.equals("exec")) queue.add(node(link.from()));
            });
        }
        return reached;
    }

    Map<String, String> publishIssues() {
        var issues = new LinkedHashMap<>(wiringIssues());
        var executable = executionNodes();
        issues.keySet().retainAll(executable);
        for (var node : nodes) {
            if (!executable.contains(node.id())) continue;
            var spec = WorkflowNodes.find(node.type());
            if (spec == null) continue;
            var required = new java.util.ArrayList<String>();
            if (spec.parameters().containsKey("asset")) required.add("asset");
            switch (node.type()) {
                case "branch", "wait_until", "not" -> required.add("condition");
                case "join" -> required.addAll(List.of("first", "second"));
                case "and", "or" -> required.addAll(List.of("a", "b"));
                case "compare", "equal_text", "math" -> required.add("a");
                case "freight_wait" -> required.add("request");
                case "cargo_handoff" -> required.addAll(List.of("destination", "item"));
                case "pipe_switch" -> required.add("destination");
                case "route_carrier" -> required.add("pad");
                case "elevator_dispatch" -> required.add("route");
                case "when_stock" -> required.add("item");
                default -> { }
            }
            if (required.stream().anyMatch(key -> input(node.id(), key) == null && node.text(key, "").isBlank())) {
                issues.putIfAbsent(node.id(), "missing_input");
            }
        }
        return issues;
    }

    public Map<String, String> wiringIssues() {
        var issues = new LinkedHashMap<String, String>();
        var dataInputs = new HashSet<Port>();
        for (var link : links) {
            var from = WorkflowNodes.find(node(link.from).type);
            var to = WorkflowNodes.find(node(link.to).type);
            if (from == null || to == null) continue;
            String output = from.outputs().get(link.out);
            String input = to.inputs().get(link.in);
            if (output == null || !output.equals(input)) issues.put(link.to, "incompatible_ports");
            else if (!"exec".equals(output) && !dataInputs.add(new Port(link.to, link.in))) issues.put(link.to, "multiple_inputs");
        }
        var checked = new HashSet<String>();
        for (var node : nodes) if (dataCycle(node.id, checked, new HashSet<>())) issues.put(node.id, "data_cycle");
        return issues;
    }

    private boolean dataCycle(String id, Set<String> checked, Set<String> path) {
        if (checked.contains(id)) return false;
        if (!path.add(id)) return true;
        var spec = WorkflowNodes.find(node(id).type);
        if (spec != null) {
            for (var pin : spec.inputs().entrySet()) {
                var from = input(id, pin.getKey());
                if (!pin.getValue().equals("exec") && from != null && dataCycle(from.from, checked, path)) {
                    path.remove(id);
                    return true;
                }
            }
        }
        path.remove(id);
        checked.add(id);
        return false;
    }
}
