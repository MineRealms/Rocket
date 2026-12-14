package cn.minerealms.ImmersiveAstra.belt.life;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** All movement speeds are in blocks per tick. The roles are distinct registered entities. */
public enum BeltSpecies {
    RAY("glimmer_ray", 1.8f, .58f, 16, 0, .18),
    MITE("fissure_mite", .68f, .46f, 12, 3, .13),
    DRONE("lost_mechanic", 1.06f, 1.06f, 24, 4, .19),
    WISP("rift_drifter", .94f, 1.32f, 20, 2, .16),
    BOARDER("eva_boarder", .68f, 1.91f, 32, 6, .22),
    PILOT("skiff_pilot", .68f, 1.91f, 28, 4, .16),
    PORTER("salvage_porter", .80f, 1.91f, 24, 3, .18);

    final String name;
    final float width, height;
    final double speed;
    final int health, damage;
    BeltSpecies(String name, float width, float height, int health, int damage, double speed) {
        this.name = name;
        this.width = width;
        this.height = height;
        this.health = health;
        this.damage = damage;
        this.speed = speed;
    }

    EntityType<BeltActor> type() {
        var category = this == RAY ? MobCategory.AMBIENT : MobCategory.MONSTER;
        return EntityType.Builder.<BeltActor>of((type,level) -> new BeltActor(type, level, this), category)
                .sized(width, height).clientTrackingRange(6).updateInterval(3)
                .build(ResourceLocation.fromNamespaceAndPath("immersiveastra", name).toString());
    }

    AttributeSupplier attributes() {
        return BeltActor.createMobAttributes().add(Attributes.MAX_HEALTH, health)
                .add(Attributes.MOVEMENT_SPEED, speed).add(Attributes.FOLLOW_RANGE, 32)
                .add(Attributes.ATTACK_DAMAGE, damage).add(Attributes.ARMOR, crew() ? 6 : 2).build();
    }

    boolean crew() { return this == BOARDER || this == PILOT || this == PORTER; }
}
