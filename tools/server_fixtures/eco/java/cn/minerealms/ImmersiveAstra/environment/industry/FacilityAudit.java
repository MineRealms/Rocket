package cn.minerealms.ImmersiveAstra.environment.industry;

import com.gregtechceu.gtceu.api.block.IMachineBlock;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.TreeSet;

/** Inventory runtime controllers, including ones with nonstandard model resource paths. */
final class FacilityAudit {
    private FacilityAudit() {}

    static void check() {
        var found = new TreeSet<String>();
        for (var block : BuiltInRegistries.BLOCK) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals("immersiveastra") || !(block instanceof IMachineBlock machine)
                    || !(machine.getDefinition() instanceof MultiblockMachineDefinition definition)) continue;
            if (!id.equals(definition.getId()) || definition.getPatternFactory() == null
                    || definition.getPatternFactory().get() == null || !found.add(id.getPath()))
                throw new AssertionError("Invalid GT controller or missing pattern " + id);
        }
        System.out.println("IA_GT_CONTROLLERS " + String.join(",", found));
        System.out.println("IA_GT_TOTAL " + found.size());
        if (found.isEmpty()) throw new AssertionError("No IA multiblocks registered");
    }
}
