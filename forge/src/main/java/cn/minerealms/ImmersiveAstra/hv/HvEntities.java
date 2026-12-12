package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.RegistryObject;

public final class HvEntities {
    public static java.util.function.ToIntFunction<HvRocketEntity> flightSteps=rocket->1;
    public static final RegistryObject<EntityType<HvRocketEntity>> ROCKET=RocketRegistry.ENTITIES.register("hv_unmanned_rocket",()->EntityType.Builder.<HvRocketEntity>of(HvRocketEntity::new,MobCategory.MISC).sized(3,3).clientTrackingRange(32).updateInterval(1).fireImmune().build("hv_unmanned_rocket"));
    public static final RegistryObject<EntityType<HvPadEntity>> PAD=RocketRegistry.ENTITIES.register("hv_launch_pad",()->EntityType.Builder.<HvPadEntity>of(HvPadEntity::new,MobCategory.MISC).sized(9,3).clientTrackingRange(32).updateInterval(10).fireImmune().build("hv_launch_pad"));
    public static final RegistryObject<EntityType<HvControlEntity>> CONTROL=RocketRegistry.ENTITIES.register("hv_control",()->EntityType.Builder.<HvControlEntity>of(HvControlEntity::new,MobCategory.MISC).sized(.7f,.7f).clientTrackingRange(32).updateInterval(1).noSave().fireImmune().build("hv_control"));
    private HvEntities(){}
    public static void init(){}
}
