package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.rocket.RocketRegistry;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.RegistryObject;

public final class LunarEntities {
    public static final RegistryObject<EntityType<LunarCraftEntity>> LANDER=RocketRegistry.ENTITIES.register("lunar_lander",()->EntityType.Builder.<LunarCraftEntity>of(LunarCraftEntity::new,MobCategory.MISC).sized(4.5f,7).clientTrackingRange(32).updateInterval(1).fireImmune().build("lunar_lander"));
    public static final RegistryObject<EntityType<LunarDescentStage>> DESCENT_STAGE=RocketRegistry.ENTITIES.register("lunar_descent_stage",()->EntityType.Builder.<LunarDescentStage>of(LunarDescentStage::new,MobCategory.MISC).sized(5.8f,4).clientTrackingRange(16).updateInterval(20).fireImmune().build("lunar_descent_stage"));
    private LunarEntities(){}
    public static void init(){}
}
