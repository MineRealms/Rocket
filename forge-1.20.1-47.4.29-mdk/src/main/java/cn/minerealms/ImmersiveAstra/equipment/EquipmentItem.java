package cn.minerealms.ImmersiveAstra.equipment;

import net.minecraft.world.item.Item;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.util.function.Consumer;

/** Ordinary equipment shares a cached renderer; common registration stays independent of Assimp. */
public class EquipmentItem extends Item {
    public EquipmentItem(Properties properties) { super(properties); }

    @Override public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(cn.minerealms.ImmersiveAstra.client.rocket.EquipmentRenderer.extensions(false));
    }
}
