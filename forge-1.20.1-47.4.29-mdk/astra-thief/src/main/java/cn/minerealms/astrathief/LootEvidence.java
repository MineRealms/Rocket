package cn.minerealms.astrathief;

import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.LockCode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;

import java.lang.reflect.Field;

public final class LootEvidence {
    // These fields are named in development and SRG in Forge 1.20.1 distributions.
    private static final Field LOOT_TABLE = field(RandomizableContainerBlockEntity.class, "lootTable", "f_59605_");
    private static final Field LOCK = field(BaseContainerBlockEntity.class, "lockKey", "f_58621_");
    private static final Field FIRST_HALF = field(CompoundContainer.class, "container1", "f_18910_");
    private static final Field SECOND_HALF = field(CompoundContainer.class, "container2", "f_18911_");

    public static boolean hasPendingLoot(RandomizableContainerBlockEntity container) {
        return read(LOOT_TABLE, container) != null;
    }

    static boolean locked(BaseContainerBlockEntity container) {
        return !((LockCode) read(LOCK, container)).unlocksWith(ItemStack.EMPTY);
    }

    static Container firstHalf(CompoundContainer chest) {
        return (Container) read(FIRST_HALF, chest);
    }

    static Container secondHalf(CompoundContainer chest) {
        return (Container) read(SECOND_HALF, chest);
    }

    private static Field field(Class<?> owner, String named, String srg) {
        for (String name : new String[]{named, srg}) {
            try {
                var field = owner.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new IllegalStateException("Missing Forge 1.20.1 container field: " + named);
    }

    private static Object read(Field field, Object owner) {
        try {
            return field.get(owner);
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Could not check container ownership and loot", error);
        }
    }

    private LootEvidence() {}
}
