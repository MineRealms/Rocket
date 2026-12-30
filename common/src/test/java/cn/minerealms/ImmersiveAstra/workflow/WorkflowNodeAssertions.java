package cn.minerealms.ImmersiveAstra.workflow;

import cn.minerealms.ImmersiveAstra.telemetry.EnvironmentMetrics;

/** Pure contract checks for the node palette shared by Forge and NeoForge. */
public final class WorkflowNodeAssertions {
    public static void main(String[] args) {
        require(WorkflowNodes.find("cargo_handoff") != null, "physical handoff node is registered");
        require(WorkflowNodes.find("machine_control") != null, "GT machine control node is registered");
        require(WorkflowNodes.find("machine_stock") != null, "GT machine stock node is registered");
        require(WorkflowNodes.find("machine_progress") != null, "GT machine progress node is registered");
        require(WorkflowNodes.find("ae2_craft") != null, "AE2 craft node is registered");
        require(WorkflowNodes.find("ae2_craft_wait") != null, "AE2 wait node is registered");
        require(WorkflowNodes.find("ae2_craft_status") != null, "AE2 status node is registered");

        for (String action : java.util.List.of("lp2_construct", "lp2_supply", "lp2_repair")) {
            var service = WorkflowNodes.find(action);
            require(service != null && service.capability().equals("flight") && service.assetKind().equals("pad")
                    && "text".equals(service.outputs().get("flight")) && "exec".equals(service.outputs().get("failed")),
                    "LP-2 service needs a registered flight pad and exposes a flight receipt and failure");
            require(action.equals("lp2_construct") || "station".equals(service.parameters().get("target")),
                    "Station service target");
        }
        var lp2 = WorkflowNodes.find("lp2_status");
        require(lp2 != null && "number".equals(lp2.outputs().get("energy")) && "text".equals(lp2.outputs().get("purpose")),
                "LP-2 diagnosis has typed battery and purpose readings");
        var bridge = WorkflowNodes.find("me_bridge");
        require(bridge != null && "bus".equals(bridge.assetKind()) && "number".equals(bridge.outputs().get("channel")),
                "ME bridge diagnostics use an authorized bus");
        var isolated = new cn.minerealms.ImmersiveAstra.freight.FreightIntegration.BridgeView(false, false, false);
        require(Long.valueOf(0).equals(isolated.reading("power")) && isolated.reading("unknown") == null,
                "Disconnected power differs from a missing reading");
        require("no_channel".equals(new cn.minerealms.ImmersiveAstra.freight.FreightIntegration.BridgeView(true, false, false).reading("value")),
                "Powered bridge without a channel");

        var handoff = WorkflowNodes.find("cargo_handoff");
        require("asset".equals(handoff.assetKind()), "handoff accepts bound physical endpoints");
        require("waiting:exec".equals(handoff.outputs().entrySet().stream()
                .filter(entry -> entry.getKey().equals("waiting"))
                .map(entry -> entry.getKey() + ":" + entry.getValue()).findFirst().orElse("")),
                "handoff exposes a waiting branch for pipe flow");
        var machine = WorkflowNodes.find("machine_control");
        require("machine".equals(machine.assetKind()) && machine.parameters().containsKey("enabled"),
                "machine control is bound to a machine asset and enabled input");
        var metric = WorkflowNodes.find("metric");
        require("metric".equals(metric.parameters().get("metric")), "metric has a searchable picker");
        require("oxygen".equals(metric.defaults().get("metric").getAsString()), "legacy metric default is retained");
        require(WorkflowNodes.METRICS.containsAll(EnvironmentMetrics.KEYS), "board and workflow share channels");
        require(WorkflowNodes.METRICS.containsAll(java.util.List.of("laser_state","laser_route","laser_area",
                "laser_guard","laser_eu","laser_last","laser_age")), "read-only laser channels");
        require(WorkflowNodes.METRICS.stream().distinct().count() == WorkflowNodes.METRICS.size(),
                "one choice per channel");
        for (String key : EnvironmentMetrics.KEYS) {
            require(EnvironmentMetrics.value(key, 0) == 0, "zero is a valid measurement");
            if (!key.equals("env_net")) require(EnvironmentMetrics.value(key, -1) == null, "missing " + key);
        }
        require(EnvironmentMetrics.value("env_net", -1) == -1, "net supply can be negative");
        require(EnvironmentMetrics.value("env_net", Integer.MIN_VALUE) == null, "missing net supply");
        require(EnvironmentMetrics.value("env_unknown", 0) == null, "unknown channels are unavailable");
        System.out.println("Workflow node assertions passed");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
