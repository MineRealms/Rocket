package cn.minerealms.ImmersiveAstra.space.mixin;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;
import java.util.function.Consumer;

/** Astral Sorcery 2.0.3.59 writes to vanilla cauldron and dispenser maps in parallel setup. */
@Pseudo
@Mixin(targets = "hellfirepvp.astralsorcery.common.CommonProxy", remap = false)
abstract class AstralSetupMixin {
    @Redirect(method = "onCommonSetup(Lnet/neoforged/fml/event/lifecycle/FMLCommonSetupEvent;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Collection;forEach(Ljava/util/function/Consumer;)V"),
            require = 0, remap = false)
    private <T> void ia$queueItemInteractions(Collection<T> entries, Consumer<? super T> register,
                                               FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            entries.forEach(register);
            LogUtils.getLogger().info("IA: queued Astral Sorcery item interactions registered ({} entries)", entries.size());
        });
    }
}
