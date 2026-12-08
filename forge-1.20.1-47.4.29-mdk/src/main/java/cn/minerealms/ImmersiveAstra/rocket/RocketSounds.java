package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class RocketSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,ExampleMod.MODID);
    public static final RegistryObject<SoundEvent> IGNITION=register("rocket.ignition");
    public static final RegistryObject<SoundEvent> BURN=register("rocket.burn");
    public static final RegistryObject<SoundEvent> CABIN=register("rocket.cabin");
    public static final RegistryObject<SoundEvent> SEPARATION=register("rocket.separation");
    public static final RegistryObject<SoundEvent> RCS=register("rocket.rcs");
    private static RegistryObject<SoundEvent> register(String name){return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,name)));}
    private RocketSounds(){}
}
