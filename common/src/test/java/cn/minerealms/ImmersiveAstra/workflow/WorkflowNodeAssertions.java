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
