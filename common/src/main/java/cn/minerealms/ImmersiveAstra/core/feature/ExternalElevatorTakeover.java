package cn.minerealms.ImmersiveAstra.core.feature;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

/** Removes the paired GTCA controller declaration and its producer before either can run. */
public final class ExternalElevatorTakeover {
    private static final String GTCA = "net/mordgren/gtca/";
    private static final String GT = "com/gregtechceu/gtceu/";
    private static final String MACHINES = GTCA + "common/data/machines/GTCAMachines";
    private static final String RECIPES = GTCA + "data/recipe/GTCAMachinesRecipes";
    private static final String DEFINITION = "L" + GT + "api/machine/MultiblockMachineDefinition;";
    private static final String REGISTRATE = "L" + GT + "api/registry/registrate/GTRegistrate;";
    private ExternalElevatorTakeover() {}

    public static boolean supported(Function<String, Path> modResource) {
        try {
            return registration(readClass(modResource.apply(MACHINES + ".class"))) != null
                    && recipe(readClass(modResource.apply(RECIPES + ".class"))) != null;
        } catch (IOException e) {
            return false;
        }
    }

    private static ClassNode readClass(Path path) throws IOException {
        var type = new ClassNode();
        try (var stream = Files.newInputStream(path)) {
            new ClassReader(stream).accept(type, ClassReader.SKIP_DEBUG);
        }
        return type;
    }

    public static void apply(ClassNode target) {
        boolean machine = MACHINES.equals(target.name);
        Statement statement = machine ? registration(target) : recipe(target);
        if (statement == null) throw new IllegalStateException("GTCA elevator declaration changed: " + target.name);
        statement.remove(machine);
    }

    private static Statement registration(ClassNode type) {
        for (var method : type.methods) {
            if (!method.name.equals("<clinit>")) continue;
            for (var instruction : method.instructions) {
                if (!constant(instruction, "space_elevator")) continue;
                var start = previous(instruction);
                if (!field(start, Opcodes.GETSTATIC, GTCA + "common/registry/GTCARegistration",
                        "REGISTRATE", REGISTRATE)) continue;
                for (var end = instruction.getNext(); end != null; end = end.getNext()) {
                    if (!(end instanceof FieldInsnNode) || end.getOpcode() != Opcodes.PUTSTATIC) continue;
                    if (field(end, Opcodes.PUTSTATIC, MACHINES, "SPACE_ELEVATOR", DEFINITION)
                            && previous(end) instanceof MethodInsnNode call
                            && call.owner.equals(GT + "api/registry/registrate/MultiblockMachineBuilder")
                            && call.name.equals("register") && call.desc.equals("()" + DEFINITION)) {
                        return statement(method, start, end);
                    }
                    break;
                }
            }
        }
        return null;
    }

    private static Statement recipe(ClassNode type) {
        for (var method : type.methods) {
            if (!method.name.equals("regControllerRecipes")) continue;
            for (var instruction : method.instructions) {
                if (!constant(instruction, "space_elevator_controller")) continue;
                var start = previous(instruction);
                String recipeType = "L" + GT + "api/recipe/GTRecipeType;";
                if (!field(start, Opcodes.GETSTATIC, GT + "common/data/GTRecipeTypes", "ASSEMBLY_LINE_RECIPES", recipeType)
                        && !field(start, Opcodes.GETSTATIC, GT + "data/recipe/GTRecipeTypes", "ASSEMBLY_LINE_RECIPES", recipeType)) continue;
                boolean outputsElevator = false;
                for (var end = instruction.getNext(); end != null; end = end.getNext()) {
                    if (field(end, Opcodes.GETSTATIC, MACHINES, "SPACE_ELEVATOR", DEFINITION)) {
                        outputsElevator = true;
                    }
                    if (end instanceof MethodInsnNode call && call.name.equals("save")
                            && (call.owner.equals(GT + "data/recipe/builder/GTRecipeBuilder")
                            || call.owner.equals(GT + "common/recipe/builder/GTRecipeBuilder"))) {
                        return outputsElevator && end.getNext() != null
                                ? statement(method, start, end.getNext()) : null;
                    }
                }
            }
        }
        return null;
    }

    private static boolean constant(AbstractInsnNode node, String value) {
        return node instanceof LdcInsnNode constant && value.equals(constant.cst);
    }

    private static boolean field(AbstractInsnNode node, int opcode, String owner, String name, String descriptor) {
        return node instanceof FieldInsnNode field && node.getOpcode() == opcode
                && field.owner.equals(owner) && field.name.equals(name) && field.desc.equals(descriptor);
    }

    private static AbstractInsnNode previous(AbstractInsnNode instruction) {
        var node = instruction.getPrevious();
        while (node != null && node.getOpcode() < 0) node = node.getPrevious();
        return node;
    }

    private static Statement statement(MethodNode method, AbstractInsnNode start, AbstractInsnNode after) {
        Set<LabelNode> targets = new HashSet<>();
        for (var node : method.instructions) {
            if (node instanceof JumpInsnNode jump) targets.add(jump.label);
            if (node instanceof TableSwitchInsnNode branch) {
                targets.add(branch.dflt);
                targets.addAll(branch.labels);
            }
            if (node instanceof LookupSwitchInsnNode branch) {
                targets.add(branch.dflt);
                targets.addAll(branch.labels);
            }
        }
        for (var handler : method.tryCatchBlocks) {
            targets.add(handler.start);
            targets.add(handler.end);
            targets.add(handler.handler);
        }
        for (var node = start; node != after; node = node.getNext()) {
            if (node instanceof FrameNode || targets.contains(node) || node instanceof JumpInsnNode
                    || node instanceof TableSwitchInsnNode || node instanceof LookupSwitchInsnNode) return null;
        }
        return new Statement(method, start, after);
    }

    private record Statement(MethodNode method, AbstractInsnNode start, AbstractInsnNode after) {
        private void remove(boolean initializeField) {
            // Keep source labels and line information. The removed expression has no internal flow.
            for (var instruction = start; instruction != after;) {
                var next = instruction.getNext();
                if (instruction.getOpcode() >= 0) method.instructions.remove(instruction);
                instruction = next;
            }
            if (initializeField) method.instructions.insertBefore(after, new InsnNode(Opcodes.ACONST_NULL));
        }
    }
}
