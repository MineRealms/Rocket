package cn.minerealms.ImmersiveAstra.workflow;

import net.minecraft.nbt.Tag;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.UUID;

/** Single-threaded, bounded interpreter. Waiting nodes yield back to the server tick loop. */
final class WorkflowProgram {
    private static final String WAIT = "?";

    private WorkflowProgram() {}

    static boolean tick(WorkflowStore.Slot slot, WorkflowEnvironment world, long time, int budget) {
        if (!slot.enabled || slot.published == null || !world.online) return false;
        boolean changed = false;
        for (var node : slot.published.nodes) {
            var spec = WorkflowNodes.find(node.type());
            if (spec == null || !spec.event() || world.lock(node, slot.published) != null || node.type().equals("manual")) continue;
            var probe = new WorkflowStore.Run(new UUID(0, 0), node.id(), slot.published);
            var inputs = new Inputs(world, slot, probe);
            String asset = inputs.text(node, "asset");
            Long value = null;
            UUID ship = null;
            String observed = null;
            boolean trigger = false;
            String previous = slot.observations.getString(node.id());
            switch (node.type()) {
                case "timer" -> {
                    long period = bounded(node.number("ticks", 100), 20, 1_728_000);
                    observed = Long.toString(time / period);
                    trigger = !previous.isEmpty() && !observed.equals(previous);
                }
                case "when_ready" -> {
                    ship = world.ship(asset);
                    var ready = world.ready(asset);
                    if (ready != null) {
                        observed = ready ? "ready:" + ship : "off";
                        trigger = ready && !observed.equals(previous);
                    }
                }
                case "when_phase" -> {
                    ship = world.ship(asset);
                    var matched = world.reached(asset, ship, node.text("phase", "lift_off"));
                    if (matched != null && matched) {
                        observed = ship.toString();
                        trigger = !observed.equals(previous);
                    }
                }
                case "when_stock" -> {
                    value = world.stock(asset, inputs.text(node, "item"));
                    if (value != null) {
                        boolean match = compare(value, node.number("value", 3200), node.text("operator", "below"),
                                node.number("tolerance", 32));
                        observed = match ? "on" : "off";
                        trigger = match && !observed.equals(previous);
                    }
                }
                case "pipe_threshold" -> {
                    value = world.pipeMetric(asset, node.text("metric", "connected"), inputs.text(node, "item"));
                    if (value != null) {
                        boolean match = compare(value, node.number("value", 1), node.text("operator", "at_least"),
                                node.number("tolerance", 0));
                        observed = match ? "on" : "off";
                        trigger = match && !observed.equals(previous);
                    }
                }
                case "when_signal" -> {
                    var signal = world.signal(asset);
                    if (signal != null) {
                        value = signal.longValue();
                        boolean match = value >= node.number("value", 1);
                        observed = match ? "on" : "off";
                        trigger = match && !observed.equals(previous);
                    }
                }
                default -> {}
            }
            if (observed != null && !observed.equals(previous) && (!trigger || start(slot, node, ship, value))) {
                slot.observations.putString(node.id(), observed);
                changed = true;
            }
        }

        for (var run : new ArrayList<>(slot.runs)) {
            int count = Math.min(run.queue.size(), Math.max(0, budget));
            for (int index = 0; index < count; index++) {
                var step = run.queue.removeFirst();
                if (step.due > time) {
                    run.queue.addLast(step);
                    continue;
                }
                evaluate(new Inputs(world, slot, run), step, time);
                changed = true;
                budget--;
            }
            if (run.queue.isEmpty()) {
                slot.runs.remove(run);
                slot.log(run.id.toString().substring(0, 8) + " · finished");
                changed = true;
            }
        }
        return changed;
    }

    static void cancel(WorkflowStore.Slot slot, WorkflowEnvironment world) {
        for (var run : slot.runs) {
            for (String key : run.values.getAllKeys()) {
                if (key.endsWith(".request")) world.cancelShipment(WorkflowEnvironment.uuid(run.values.getString(key)));
            }
            for (var step : run.queue) {
                world.cancelShipment(step.request);
                world.cancelShipment(step.shipment);
            }
        }
        slot.runs.clear();
        slot.log("runs_cancelled");
    }

    static boolean manual(WorkflowStore.Slot slot) {
        if (slot.published == null || !slot.enabled) return false;
        boolean started = false;
        for (var node : slot.published.nodes) {
            if (node.type().equals("manual")) started |= start(slot, node, null, null);
        }
        return started;
    }

    private static boolean start(WorkflowStore.Slot slot, WorkflowGraph.Node node, UUID flight, Long value) {
        if (slot.runs.size() >= WorkflowStore.MAX_RUNS
                || slot.runs.stream().anyMatch(run -> run.origin.equals(node.id()))) return false;
        var run = new WorkflowStore.Run(UUID.randomUUID(), node.id(), slot.published);
        if (flight != null) run.values.putString(node.id() + ".flight", flight.toString());
        if (value != null) run.values.putLong(node.id() + ".value", value);
        next(run, node.id(), "next");
        if (!run.queue.isEmpty()) {
            slot.runs.add(run);
            slot.log(node.type() + " · " + run.id.toString().substring(0, 8));
        }
        return true;
    }

    private static void evaluate(Inputs in, WorkflowStore.Step step, long time) {
        var node = in.run.graph.node(step.id);
        if (node == null) return;
        if (step.deadline == 0) {
            long defaultTimeout = node.type().equals("freight_wait") ? 36_000 : 1200;
            step.deadline = time + bounded(node.number("timeout", defaultTimeout), 1, 1_728_000);
        }
        String blocked = in.world.lock(node, in.run.graph);
        if (blocked != null) {
            if (time < step.deadline) suspend(in.run, step, time, 20);
            else unavailable(in, node, blocked);
            return;
        }
        String output = "next";
        var spec = WorkflowNodes.find(node.type());
        if (spec != null && !node.type().equals("branch") && !node.type().equals("wait_until")
                && !node.type().equals("freight_wait") && in.connectedDataMissing(node, spec)) {
            if (time < step.deadline) suspend(in.run, step, time, 10);
            else unavailable(in, node, "input_timeout");
            return;
        }
        switch (node.type()) {
            case "branch" -> {
                var test = in.read(node, "condition");
                output = test instanceof Boolean pass ? pass ? "yes" : "no" : "waiting";
                if (output.equals("waiting") && in.run.graph.outputs(node.id(), output).isEmpty()) {
                    if (time < step.deadline) suspend(in.run, step, time, 5);
                    else unavailable(in, node, "input_timeout");
                    return;
                }
            }
            case "delay" -> {
                if (!step.intent) {
                    step.intent = true;
                    suspend(in.run, step, time, bounded(in.number(node, "ticks", 20), 1, 1_728_000));
                    return;
                }
            }
            case "wait_until", "wait_phase", "wait_delivery", "ae2_craft_wait" -> {
                if (node.type().equals("ae2_craft_wait")) {
                    var request = WorkflowEnvironment.uuid(in.text(node, "request"));
                    String craft = request == null ? null : in.world.ae2CraftStatus(request);
                    if ("complete".equals(craft) || "done".equals(craft)) {
                        in.run.values.putLong(node.id() + ".value", 0);
                        in.run.values.putString(node.id() + ".status", craft);
                    } else if (craft != null && !craft.equals("failed") && time < step.deadline) {
                        suspend(in.run, step, time, 10);
                        return;
                    } else if (craft == null || craft.equals("failed")) {
                        output = "failed";
                    } else if (time >= step.deadline) {
                        output = "failed";
                    }
                    break;
                }
                if (node.type().equals("wait_until")) in.world.keepStation(node.text("station", ""));
                String asset = in.text(node, "asset");
                var flight = WorkflowEnvironment.uuid(in.text(node, "flight"));
                Long delivered = node.type().equals("wait_delivery") ? in.world.metric(asset, "delivered") : null;
                if (delivered != null && step.baseline == Long.MIN_VALUE) {
                    String recorded = "delivery." + asset;
                    step.baseline = in.run.values.contains(recorded, Tag.TAG_LONG) ? in.run.values.getLong(recorded) : delivered;
                }
                boolean pass = switch (node.type()) {
                    case "wait_until" -> Boolean.TRUE.equals(in.read(node, "condition"));
                    case "wait_phase" -> Boolean.TRUE.equals(in.world.reached(asset,
                            flight == null ? in.world.ship(asset) : flight, node.text("phase", "lift_off")));
                    default -> delivered != null && delivered > step.baseline;
                };
                boolean failedFlight = node.type().equals("wait_phase") && flight != null
                        && Boolean.TRUE.equals(in.world.reached(asset, flight, "failed"));
                if (!pass && !failedFlight && time < step.deadline) {
                    suspend(in.run, step, time, 5);
                    return;
                }
                if (!pass) output = node.type().equals("wait_until") ? "timeout" : "failed";
            }
            case "shuttle_wait" -> {
                Boolean clear = in.world.shuttleClear(in.text(node, "asset"));
                if (Boolean.FALSE.equals(clear) && time < step.deadline) {
                    suspend(in.run, step, time, 20);
                    return;
                }
                if (!Boolean.TRUE.equals(clear)) {
                    output = "failed";
                    in.slot.log(node.id() + " · " + (clear == null ? "shuttle_permission" : "carrier_busy"));
                }
            }
            case "freight_wait" -> {
                if (step.shipment == null) step.shipment = WorkflowEnvironment.uuid(in.text(node, "request"));
                var receipt = in.world.shipment(step.shipment);
                String milestone = node.text("milestone", "complete");
                boolean pass = receipt != null && switch (milestone) {
                    case "partial" -> receipt.signedAmount() > 0;
                    case "received" -> receipt.received();
                    default -> receipt.succeeded();
                };
                if (!pass && (receipt == null || !receipt.closed()) && time < step.deadline) {
                    suspend(in.run, step, time, 10);
                    return;
                }
                if (receipt != null) in.run.values.putLong(node.id() + ".value", receipt.signedAmount());
                if (pass) {
                    if (receipt.vehicle() != null) in.run.values.putString(node.id() + ".ship", receipt.vehicle().toString());
                    in.slot.log(node.id() + " · " + milestone + " · " + receipt.signedAmount());
                } else {
                    output = "failed";
                    if (time >= step.deadline) in.world.cancelShipment(step.shipment);
                    in.slot.log(node.id() + " · " + (receipt == null || !receipt.closed() ? "shipment_timeout" : receipt.status()));
                }
            }
            case "join" -> {
                String arrive = node.id() + ".join." + step.input;
                long count = in.run.values.getLong(arrive);
                in.run.values.putLong(arrive, Math.min(WorkflowStore.MAX_QUEUE, count + 1));
                String first = node.id() + ".join.first", second = node.id() + ".join.second";
                if (in.run.values.getLong(first) == 0 || in.run.values.getLong(second) == 0) return;
                in.run.values.putLong(first, in.run.values.getLong(first) - 1);
                in.run.values.putLong(second, in.run.values.getLong(second) - 1);
            }
            case "set_variable" -> {
                String name = variableName(node);
                if (!in.slot.variables.contains(name) && in.slot.variables.size() >= 128) return;
                in.slot.variables.putLong(name, in.number(node, "value", 0));
            }
            case "lp2_construct", "lp2_supply", "lp2_repair", "assemble", "fuel", "launch", "hold", "recover", "route", "route_target", "route_carrier", "freight_request", "elevator_dispatch", "emit_signal", "machine_control", "ae2_craft", "cargo_handoff" -> {
                if (!step.intent) {
                    step.intent = true;
                    suspend(in.run, step, time, 1);
                    return;
                }
                String asset = in.text(node, "asset");
                String type = node.type();
                boolean accepted;
                String reason = "rejected";
                switch (type) {
                    case "lp2_construct", "lp2_supply", "lp2_repair", "assemble", "fuel", "launch", "hold", "recover" -> {
                        var result = in.world.command(type, asset, in.text(node, "target"), step.request);
                        if (result.flight() != null) in.run.values.putString(node.id() + ".flight", result.flight().toString());
                        accepted = result.accepted();
                        reason = result.reason();
                    }
                    case "route", "route_target" -> {
                        Long oldDelivery = in.world.metric(asset, "delivered");
                        if (oldDelivery != null) in.run.values.putLong("delivery." + asset, oldDelivery);
                        accepted = type.equals("route")
                                ? in.world.route(asset, enabled(node), null)
                                : in.world.route(asset, null, (int) bounded(in.number(node, "value", 3200), 1, Integer.MAX_VALUE));
                    }
                    case "freight_request" -> {
                        long amount = in.number(node, "value", 4);
                        accepted = amount > 0 && amount <= Integer.MAX_VALUE
                                && in.world.requestFreight(asset, step.request, (int) amount, node.number("timeout", 24_000));
                        if (accepted) in.run.values.putString(node.id() + ".request", step.request.toString());
                        else reason = "shipment_rejected";
                    }
                    case "machine_control" -> accepted = in.world.machineControl(asset, enabled(node));
                    case "ae2_craft" -> {
                        long amount = in.number(node, "value", 1);
                        accepted = amount > 0 && amount <= Integer.MAX_VALUE
                                && in.world.requestAe2Craft(asset, step.request, in.text(node, "item"), (int) amount);
                        if (accepted) in.run.values.putString(node.id() + ".request", step.request.toString());
                        else reason = "ae2_craft_rejected";
                    }
                    case "cargo_handoff" -> {
                        var result = in.world.handoff(asset, in.text(node, "destination"),
                                in.text(node, "item"), (int) bounded(in.number(node, "value", 1), 1, Integer.MAX_VALUE), step.request);
                        if (result.status().equals("waiting")) {
                            if (time < step.deadline) {
                                step.intent = false;
                                suspend(in.run, step, time, 10);
                                return;
                            }
                            accepted = false;
                            reason = "handoff_timeout";
                        } else {
                            accepted = result.status().equals("accepted");
                            in.run.values.putLong(node.id() + ".moved", result.moved());
                            if (!accepted) reason = "handoff_rejected";
                        }
                    }
                    case "route_carrier" -> accepted = in.world.assignCarrier(asset, in.text(node, "pad"), enabled(node));
                    case "elevator_dispatch" -> accepted = in.world.elevator(asset, in.text(node, "route"));
                    default -> accepted = in.world.emit(asset, step.request, (int) bounded(in.number(node, "value", 15), 0, 15),
                            (int) bounded(node.number("ticks", 40), 0, 24_000));
                }
                if (!accepted) output = "failed";
                in.slot.log(node.id() + " · " + (accepted ? "accepted" : reason));
            }
            case "pipe_gate", "pipe_switch" -> {
                String target = in.text(node, "asset");
                boolean accepted = node.type().equals("pipe_gate")
                        ? in.world.gate(target, enabled(node))
                        : in.world.switchGate(target, in.text(node, "destination"), enabled(node));
                if (!accepted) output = "failed";
                in.slot.log(node.id() + " · " + (accepted ? "accepted" : "pipe_unavailable"));
            }
            case "notice" -> in.slot.log(in.text(node, "message"));
            default -> {}
        }
        next(in.run, node.id(), output);
    }

    private static void unavailable(Inputs in, WorkflowGraph.Node node, String reason) {
        in.slot.log(node.id() + " · " + reason);
        next(in.run, node.id(), node.type().equals("wait_until") ? "timeout" : "failed");
    }

    private static void suspend(WorkflowStore.Run run, WorkflowStore.Step step, long time, long duration) {
        step.due = time + duration;
        run.queue.addLast(step);
    }

    private static void next(WorkflowStore.Run run, String from, String pin) {
        for (var link : run.graph.outputs(from, pin)) {
            if (run.queue.size() >= WorkflowStore.MAX_QUEUE) return;
            run.queue.addLast(new WorkflowStore.Step(UUID.randomUUID(), link.to(), link.in()));
        }
    }

    private static boolean enabled(WorkflowGraph.Node node) {
        var value = node.params().get("enabled");
        return value == null || value.isJsonPrimitive() && value.getAsBoolean();
    }

    static boolean compare(long a, long b, String operator, long tolerance) {
        return switch (operator) {
            case "below", "<" -> a < b;
            case "at_most", "<=" -> a <= b;
            case "above", ">" -> a > b;
            case "at_least", ">=" -> a >= b;
            case "equal", "=" -> a == b;
            case "not_equal", "!=" -> a != b;
            case "near" -> BigInteger.valueOf(a).subtract(BigInteger.valueOf(b)).abs()
                    .compareTo(BigInteger.valueOf(Math.max(0, tolerance))) <= 0;
            default -> false;
        };
    }

    private static String variableName(WorkflowGraph.Node node) {
        String name = node.text("name", "counter");
        return name.matches("[a-zA-Z0-9_.-]{1,48}") ? name : "counter";
    }

    private static long bounded(long value, long min, long max) { return Math.max(min, Math.min(max, value)); }

    static String preview(WorkflowGraph graph, WorkflowStore.Slot slot, WorkflowEnvironment world) {
        var run = new WorkflowStore.Run(new UUID(0, 0), "", graph);
        for (var node : graph.nodes) {
            if (!node.type().equals("branch") || world.lock(node, graph) != null) continue;
            Object result = new Inputs(world, slot, run).read(node, "condition");
            return node.id() + " → " + (result instanceof Boolean pass ? pass ? "yes" : "no" : "waiting");
        }
        return "";
    }

    private static final class Inputs {
        final WorkflowEnvironment world;
        final WorkflowStore.Slot slot;
        final WorkflowStore.Run run;
        private final java.util.Map<String, Object> data = new java.util.HashMap<>();
        private int budget = 256;

        Inputs(WorkflowEnvironment world, WorkflowStore.Slot slot, WorkflowStore.Run run) {
            this.world = world;
            this.slot = slot;
            this.run = run;
        }

        Object read(WorkflowGraph.Node node, String pin) { return read(node, pin, 0); }
        String text(WorkflowGraph.Node node, String pin) { return string(read(node, pin, 0), node.text(pin, "")); }
        long number(WorkflowGraph.Node node, String pin, long fallback) {
            return integer(read(node, pin, 0), node.number(pin, fallback));
        }

        private Object read(WorkflowGraph.Node node, String pin, int depth) {
            if (depth >= 48) return null;
            var link = run.graph.input(node.id(), pin);
            if (link == null) return null;
            var upstream = run.graph.node(link.from());
            if (upstream == null) return null;
            String key = upstream.id() + "." + link.out();
            if (data.containsKey(key)) return data.get(key);
            if (--budget <= 0) return null;
            Object result = compute(upstream, link.out(), depth + 1);
            data.put(key, result);
            return result;
        }

        private Object compute(WorkflowGraph.Node node, String pin, int depth) {
            if (world.lock(node, run.graph) != null) return null;
            String key = node.id() + "." + pin;
            if (run.values.contains(key, Tag.TAG_STRING)) return run.values.getString(key);
            if (run.values.contains(key, Tag.TAG_LONG)) return run.values.getLong(key);
            var spec = WorkflowNodes.find(node.type());
            if (spec != null && connectedDataMissing(node, spec, depth)) return null;
            return switch (node.type()) {
                case "number" -> node.number("value", 3200);
                case "item" -> node.text("item", "minecraft:iron_ingot");
                case "asset" -> node.text("asset", "");
                case "text" -> node.text("value", "");
                case "lp2_status", "me_bridge", "metric", "stock", "bus_stock", "machine_stock", "machine_status", "machine_progress", "ae2_craft_status", "status", "flight", "ready", "read_signal", "pipe_metric", "elevator_progress" -> {
                    Object connected = read(node, "asset", depth);
                    String asset = string(connected, node.text("asset", ""));
                    yield switch (node.type()) {
                        case "me_bridge" -> world.bridgeReading(asset, pin);
                        case "lp2_status" -> world.lp2Reading(asset, pin);
                        case "metric" -> world.metric(asset, node.text("metric", "oxygen"));
                        case "shuttle_clear" -> world.shuttleClear(asset);
                        case "stock" -> world.stock(asset, string(read(node, "item", depth), node.text("item", "")));
                        case "bus_stock" -> world.busStock(asset, string(read(node, "item", depth), node.text("item", "")));
                        case "machine_stock" -> world.machineStock(asset, string(read(node, "item", depth), node.text("item", "")));
                        case "machine_status" -> world.machineStatus(asset);
                        case "machine_progress" -> pin.equals("max") ? world.machineMaxProgress(asset) : world.machineProgress(asset);
                        case "ae2_craft_status" -> {
                            yield world.ae2CraftStatus(WorkflowEnvironment.uuid(node.text("request", "")));
                        }
                        case "status" -> world.status(asset);
                        case "flight" -> {
                            var ship = world.ship(asset);
                            yield ship == null ? null : ship.toString();
                        }
                        case "ready" -> world.ready(asset);
                        case "read_signal" -> world.signal(asset);
                        case "pipe_metric" -> world.pipeMetric(asset, node.text("metric", "connected"),
                                string(read(node, "item", depth), node.text("item", "")));
                        default -> world.elevatorProgress(asset);
                    };
                }
                case "variable" -> slot.variables.getLong(variableName(node));
                case "not" -> read(node, "condition", depth) instanceof Boolean value ? !value : null;
                case "and", "or" -> {
                    var left = read(node, "a", depth);
                    var right = read(node, "b", depth);
                    yield left instanceof Boolean a && right instanceof Boolean b
                            ? node.type().equals("and") ? a && b : a || b : null;
                }
                case "equal_text" -> {
                    var actual = read(node, "a", depth);
                    yield actual instanceof String value ? value.equals(string(read(node, "b", depth), node.text("value", ""))) : null;
                }
                case "compare", "math" -> {
                    var actual = read(node, "a", depth);
                    if (!(actual instanceof Number a)) yield null;
                    long b = integer(read(node, "b", depth), node.number("value", 0));
                    if (node.type().equals("compare")) yield compare(a.longValue(), b, node.text("operator", "near"),
                            node.number("tolerance", 32));
                    yield math(a.longValue(), b, node.text("operator", "add"));
                }
                default -> null;
            };
        }

        private boolean connectedDataMissing(WorkflowGraph.Node node, WorkflowNodes.Spec spec) {
            return connectedDataMissing(node, spec, 0);
        }

        private boolean connectedDataMissing(WorkflowGraph.Node node, WorkflowNodes.Spec spec, int depth) {
            for (var entry : spec.inputs().entrySet()) {
                String pin = entry.getKey();
                if (!entry.getValue().equals("exec") && run.graph.input(node.id(), pin) != null
                        && read(node, pin, depth) == null) return true;
            }
            return false;
        }

        private static String string(Object value, String fallback) { return value instanceof String string ? string : fallback; }
        private static long integer(Object value, long fallback) { return value instanceof Number number ? number.longValue() : fallback; }

        private static Long math(long a, long b, String operator) {
            try {
                return switch (operator) {
                    case "add" -> Math.addExact(a, b);
                    case "subtract" -> Math.subtractExact(a, b);
                    case "multiply" -> Math.multiplyExact(a, b);
                    case "divide" -> b == 0 || a == Long.MIN_VALUE && b == -1 ? null : a / b;
                    case "modulo" -> b == 0 ? null : a % b;
                    default -> null;
                };
            } catch (ArithmeticException overflow) {
                return null;
            }
        }
    }
}
