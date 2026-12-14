package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class RocketSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,IA.MODID);
    public static final RegistryObject<SoundEvent> IGNITION=register("rocket.ignition");
    public static final RegistryObject<SoundEvent> BURN=register("rocket.burn");
    public static final RegistryObject<SoundEvent> CABIN=register("rocket.cabin");
    public static final RegistryObject<SoundEvent> SEPARATION=register("rocket.separation");
    public static final RegistryObject<SoundEvent> RCS=register("rocket.rcs");
    public static final RegistryObject<SoundEvent> LIFT_TRACTION=register("elevator.traction");
    public static final RegistryObject<SoundEvent> LIFT_LOCK=register("elevator.lock");
    public static final RegistryObject<SoundEvent> LIFT_EN_0=register("elevator.pa_en_0");
    public static final RegistryObject<SoundEvent> LIFT_EN_1=register("elevator.pa_en_1");
    public static final RegistryObject<SoundEvent> LIFT_EN_2=register("elevator.pa_en_2");
    public static final RegistryObject<SoundEvent> LIFT_ZH_0=register("elevator.pa_zh_0");
    public static final RegistryObject<SoundEvent> LIFT_ZH_1=register("elevator.pa_zh_1");
    public static final RegistryObject<SoundEvent> LIFT_ZH_2=register("elevator.pa_zh_2");
    public static final RegistryObject<SoundEvent> LIFT_ARRIVAL=register("elevator.arrival");
    private static RegistryObject<SoundEvent> register(String name){return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(IA.MODID,name)));}
    private RocketSounds(){}
}
