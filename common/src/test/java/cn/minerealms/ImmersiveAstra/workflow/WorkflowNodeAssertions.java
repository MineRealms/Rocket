package cn.minerealms.ImmersiveAstra.workflow;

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
        System.out.println("Workflow node assertions passed");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
