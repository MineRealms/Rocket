package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

import java.lang.reflect.Method;
import java.util.Optional;

/** The optional API is resolved once, only after the loader has discovered TaCZ. */
public final class TaczIntegration {
    public static final String ROUND = "immersiveastra:depleted_uranium_round";
    private static volatile Api api;
    private static boolean warned;

    private TaczIntegration() {}

    public static void load() {
        try {
            api = new Api();
        } catch (ReflectiveOperationException | LinkageError ex) {
            warn(ex);
        }
    }

    private static void warn(Throwable ex) {
        if (warned) return;
        warned = true;
        LogUtils.getLogger().warn("IA could not call TaCZ. Keeping native gun behaviour.", ex);
    }

    public static boolean enabled() { return api != null && TaczPlatform.enabled(); }
    public static boolean retrofitEnabled() { return enabled() && TaczPlatform.retrofit(); }

    /** Resolve after datapack sync. A server with the integration disabled sends no IA gun index. */
    public static void addExplorationItems(CreativeModeTab.Output output) {
        if (!enabled()) return;
        try {
            ResourceLocation rifle = ResourceLocation.parse("immersiveastra:arclight_amr");
            if (!api.present(rifle)) return;
            var gun = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:modern_kinetic_gun")));
            var round = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:ammo")));
            if (!api.gun.isInstance(gun.getItem()) || !api.ammo.isInstance(round.getItem())) return;
            api.setGunId.invoke(gun.getItem(), gun, rifle);
            Class<?> mode = Api.type("api.item.gun.FireMode");
            api.gun.getMethod("setFireMode", ItemStack.class, mode).invoke(gun.getItem(), gun, mode.getField("SEMI").get(null));
            api.ammo.getMethod("setAmmoId", ItemStack.class, ResourceLocation.class)
                    .invoke(round.getItem(), round, ResourceLocation.parse(ROUND));
            output.accept(gun);
            output.accept(round);
        } catch (ReflectiveOperationException ex) {
            warn(ex);
        }
    }

    public static boolean isGun(ItemStack stack) {
        if (!enabled() || stack.isEmpty() || !api.gun.isInstance(stack.getItem())) return false;
        try {
            return api.present(api.gunId.invoke(stack.getItem(), stack));
        } catch (ReflectiveOperationException ex) {
            warn(ex);
            return false;
        }
    }

    static String gunNamespace(ItemStack stack) {
        if (!isGun(stack)) return "";
        try {
            return api.gunId.invoke(stack.getItem(), stack) instanceof ResourceLocation id ? id.getNamespace() : "";
        } catch (ReflectiveOperationException ex) {
            warn(ex);
            return "";
        }
    }

    /** Called at the actual server shot, not on trigger input or once per projectile. */
    public static boolean push(LivingEntity entity, ItemStack stack, ResourceLocation id, Object properties,
                               int pellets, float pitch, float yaw) {
        if (!(entity instanceof ServerPlayer p) || !enabled() || !TaczPlatform.recoil()
                || !p.isAlive() || p.isPassenger() || p.isSpectator() || p.isSleeping() || p.isInWater()
                || p.isInLava() || p.isFallFlying() || p.getAbilities().flying || p.isChangingDimension()
                || !Float.isFinite(pitch) || !Float.isFinite(yaw) || id == null || properties == null) return false;
        double g = TaczPlatform.gravity(p);
        if (!Double.isFinite(g) || g >= .999) return false;
        double impulse;
        try {
            Object push = api.cache.invoke(properties, "recoil_push");
            double air, supported;
            if (push != null) {
                air = (double) api.strength.invoke(push, false, false, false, pellets);
                supported = (double) api.strength.invoke(push, true, p.isShiftKeyDown(),
                        p.getPose() == net.minecraft.world.entity.Pose.SWIMMING, pellets);
            } else {
                Optional<?> index = (Optional<?>) api.index.invoke(null, id);
                if (index.isEmpty()) return false;
                Object data = api.data.invoke(index.get());
                air = RecoilProfile.forAmmo(String.valueOf(api.ammoId.invoke(data)));
                supported = 0;
            }
            impulse = RecoilProfile.impulse(g, p.onGround(), air, supported,
                    retrofitEnabled() && TaczRetrofit.isRetrofitted(stack));
        } catch (ReflectiveOperationException | ClassCastException ex) {
            warn(ex);
            return false;
        }
        if (!Double.isFinite(impulse) || impulse <= 0) return false;
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw).scale(-1);
        Vec3 old = p.getDeltaMovement();
        double applied = RecoilProfile.limit(old.dot(direction), impulse);
        if (applied > 0) {
            p.setDeltaMovement(old.add(direction.scale(applied)));
            p.connection.send(new ClientboundSetEntityMotionPacket(p));
        }
        return true;
    }

    /** Sneak + swap hands with a loose round. Choosing a chambering never loads or consumes a round. */
    public static boolean changeAmmo(ServerPlayer p) {
        if (!enabled() || !p.isShiftKeyDown() || p.isSpectator() || !p.isAlive()) return false;
        ItemStack stack = p.getMainHandItem(), sample = p.getOffhandItem();
        if (stack.getCount() != 1 || sample.isEmpty() || !api.ammo.isInstance(sample.getItem()) || !isGun(stack)) return false;
        try {
            Object item = stack.getItem();
            String id = api.gunId.invoke(item, stack).toString();
            String ammo = api.sampleId.invoke(sample.getItem(), sample).toString();
            String to = Chambering.target(id, ammo);
            if (to == null) return false;
            ResourceLocation target = ResourceLocation.parse(to);
            if (!api.present(target) || !api.accepts(target, ammo)) return false;
            Object operator = api.operator.invoke(null, p);
            if ((int) api.count.invoke(item, stack) != 0 || (boolean) api.chamber.invoke(item, stack)
                    || (boolean) api.bolting.invoke(operator) || (long) api.shooting.invoke(operator) > 0
                    || (long) api.drawing.invoke(operator) > 0
                    || (boolean) api.reloading.invoke(api.reloadType.invoke(api.reload.invoke(operator)))) {
                p.displayClientMessage(Component.translatable("immersiveastra.tacz.empty_first"), true);
                return true;
            }
            ItemStack changed = stack.copy();
            api.setGunId.invoke(item, changed, target);
            p.setItemInHand(InteractionHand.MAIN_HAND, changed);
            try {
                api.refresh.invoke(null, p, changed);
            } catch (ReflectiveOperationException ex) {
                p.setItemInHand(InteractionHand.MAIN_HAND, stack);
                warn(ex);
                return true;
            }
            p.displayClientMessage(Component.translatable("immersiveastra.tacz.selected", sample.getHoverName()), true);
            return true;
        } catch (ReflectiveOperationException ex) {
            warn(ex);
            return false;
        }
    }

    private static final class Api {
        private static Class<?> type(String name) throws ClassNotFoundException {
            return Class.forName("com.tacz.guns." + name, false, Api.class.getClassLoader());
        }

        final Class<?> gun = type("api.item.IGun"), ammo = type("api.item.IAmmo"), op = type("api.entity.IGunOperator");
        final Method index = type("api.TimelessAPI").getMethod("getCommonGunIndex", ResourceLocation.class);
        final Method data = type("resource.index.CommonGunIndex").getMethod("getGunData");
        final Method ammoId = data.getReturnType().getMethod("getAmmoId");
        final Method cache = type("resource.modifier.AttachmentCacheProperty").getMethod("getCache", String.class);
        final Method strength = type("resource.pojo.data.gun.GunRecoilPushData")
                .getMethod("getFinalStrength", boolean.class, boolean.class, boolean.class, int.class);
        final Method gunId = gun.getMethod("getGunId", ItemStack.class);
        final Method setGunId = gun.getMethod("setGunId", ItemStack.class, ResourceLocation.class);
        final Method count = gun.getMethod("getCurrentAmmoCount", ItemStack.class);
        final Method chamber = gun.getMethod("hasBulletInBarrel", ItemStack.class);
        final Method sampleId = ammo.getMethod("getAmmoId", ItemStack.class);
        final Method operator = op.getMethod("fromLivingEntity", LivingEntity.class);
        final Method reload = op.getMethod("getSynReloadState");
        final Method reloadType = reload.getReturnType().getMethod("getStateType");
        final Method reloading = reloadType.getReturnType().getMethod("isReloading");
        final Method shooting = op.getMethod("getSynShootCoolDown");
        final Method drawing = op.getMethod("getSynDrawCoolDown");
        final Method bolting = op.getMethod("getSynIsBolting");
        final Method refresh = type("resource.modifier.AttachmentPropertyManager")
                .getMethod("postChangeEvent", LivingEntity.class, ItemStack.class);
        Api() throws ReflectiveOperationException {}
        boolean present(Object id) throws ReflectiveOperationException {
            return ((Optional<?>) index.invoke(null, id)).isPresent();
        }
        boolean accepts(ResourceLocation id, String ammo) throws ReflectiveOperationException {
            return ammo.equals(String.valueOf(ammoId.invoke(data.invoke(((Optional<?>) index.invoke(null, id)).orElseThrow()))));
        }
    }
}
