package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;

public final class RocketSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(Registries.SOUND_EVENT,Astra.MOD_ID);
    public static final java.util.function.Supplier<SoundEvent> IGNITION=register("rocket.ignition");
    public static final java.util.function.Supplier<SoundEvent> BURN=register("rocket.burn");
    public static final java.util.function.Supplier<SoundEvent> CABIN=register("rocket.cabin");
    public static final java.util.function.Supplier<SoundEvent> SEPARATION=register("rocket.separation");
    public static final java.util.function.Supplier<SoundEvent> RCS=register("rocket.rcs");
    public static final java.util.function.Supplier<SoundEvent> LIFT_TRACTION=register("elevator.traction");
    public static final java.util.function.Supplier<SoundEvent> LIFT_LOCK=register("elevator.lock");
    public static final java.util.function.Supplier<SoundEvent> LIFT_EN_0=register("elevator.pa_en_0");
    public static final java.util.function.Supplier<SoundEvent> LIFT_EN_1=register("elevator.pa_en_1");
    public static final java.util.function.Supplier<SoundEvent> LIFT_EN_2=register("elevator.pa_en_2");
    public static final java.util.function.Supplier<SoundEvent> LIFT_ZH_0=register("elevator.pa_zh_0");
    public static final java.util.function.Supplier<SoundEvent> LIFT_ZH_1=register("elevator.pa_zh_1");
    public static final java.util.function.Supplier<SoundEvent> LIFT_ZH_2=register("elevator.pa_zh_2");
    public static final java.util.function.Supplier<SoundEvent> LIFT_ARRIVAL=register("elevator.arrival");
    private static java.util.function.Supplier<SoundEvent> register(String name){return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID,name)));}
    private RocketSounds(){}
}
