package cn.minerealms.ImmersiveAstra.lunar;

import net.minecraft.world.phys.Vec3;

import java.util.Set;

public final class RendezvousAssertions {
    private RendezvousAssertions() {}

    public static void verify() {
        for (Vec3 axis : new Vec3[]{new Vec3(1, 0, 0), new Vec3(0, 0, -1), new Vec3(-1, 0, 0), new Vec3(0, 1, 0)}) {
            var requested = LunarRcs.allocate(axis, Vec3.ZERO);
            require(requested.force().distanceTo(axis) < 1e-6 && requested.torque().length() < 1e-6
                    && Integer.bitCount(requested.firing()) == 2, "translation fires exactly its paired nozzles");
            var moment = LunarRcs.allocate(Vec3.ZERO, axis);
            require(moment.torque().distanceTo(axis) < 1e-6 && moment.force().length() < 1e-6
                    && Integer.bitCount(moment.firing()) == 2, "torque fires a balanced opposing pair");

            var socket = LunarMeshData.SOCKET;
            var port = new DockingPose(new Vec3(230, 116, -512), axis);
            var craft = new LunarApproach();
            var position = port.outside(LunarApproach.ENTRY_RANGE).subtract(0, socket.y, 0).add(0, .8, 0);
            require(craft.navigate(position,port,socket,.05,false).root().equals(position) && craft.firing()==0,
                    "unpowered lander cannot turn or translate from rest");
            var masks = new java.util.HashSet<Integer>();
            boolean soft = false;
            double impulse = 0;
            for (int tick = 0; tick < 2_000 && craft.stage()!=LunarApproach.Stage.LOCKED; tick++) {
                var step = craft.navigate(position,port,socket,.05,true);
                position = step.root();
                impulse += step.impulse();
                masks.add(craft.firing());
                soft |= craft.stage() == LunarApproach.Stage.CAPTURE;
                if (tick == 61 || tick == 220) {
                    var restored = new LunarApproach();
                    restored.load(craft.save());
                    require(craft.attitude().dot(restored.attitude()) > .99999, "restored attitude");
                    craft = restored;
                }
            }
            require(impulse > 0 && masks.size() > Set.of(0,1).size() && soft, "turn, braking and capture consume thrust");
            require(craft.stage() == LunarApproach.Stage.LOCKED, "craft completes docking after save/resume");
            var nose = DockingPose.rotate(craft.attitude(),new Vec3(0,1,0));
            require(nose.dot(axis) < -.999 && DockingPose.rotate(craft.attitude(), new Vec3(0,0,1)).dot(port.clocking()) > .999,
                    "facing and clocking both match the real receiver");
            require(position.add(DockingPose.rotate(craft.attitude(),socket)).distanceTo(port.outside(LunarApproach.MATE_GAP)) < .001,
                    "actual mating faces align");
        }
        System.out.println("Lunar rendezvous assertions passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
