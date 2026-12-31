package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/** Guns in vacuum: they need a sealed action, bullets keep their speed and barrels cool slowly. */
public final class VacuumFire {
    private static final String KEY = "immersiveastra.tacz.vacuum_";
    private static final Map<LivingEntity, Shot> PENDING = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NOTICES = new WeakHashMap<>();

    private VacuumFire() {}

    private static final class Shot {
        final ItemStack gun;
        final long tick;
        final boolean weightless;
        boolean counted;

        Shot(ItemStack gun, long tick, boolean weightless) {
            this.gun = gun;
            this.tick = tick;
            this.weightless = weightless;
        }
    }

    /** IA's own guns and guns with the EV space retrofit already carry a sealed action. */
    public static boolean sealed(ItemStack gun) {
        return TaczPlatform.vacuumData(gun).getBoolean("Sealed") || TaczRetrofit.isRetrofitted(gun)
                || "immersiveastra".equals(TaczIntegration.gunNamespace(gun));
    }

    static void seal(ItemStack gun) { TaczPlatform.editVacuumData(gun, tag -> tag.putBoolean("Sealed", true)); }

    static VacuumHeat heat(ItemStack gun) {
        CompoundTag tag = TaczPlatform.vacuumData(gun);
        return new VacuumHeat(tag.getInt("Heat"), tag.getLong("At"), tag.getBoolean("Locked"));
    }

    private static void save(ItemStack gun, VacuumHeat heat) {
        TaczPlatform.editVacuumData(gun, tag -> {
            tag.putInt("Heat", heat.value());
            tag.putLong("At", heat.tick());
            tag.putBoolean("Locked", heat.locked());
        });
    }

    static boolean inVacuum(LivingEntity shooter) {
        if (!(shooter.level() instanceof ServerLevel level) || !PlanetRegistry.vacuum(level)
                || TaczPlatform.inCabin(shooter)) return false;
        var air = Habitats.sample(level, BlockPos.containing(shooter.getEyePosition()));
        return !air.breathable() && air.pressure() <= 0;
    }

    /** Asked for the trigger and again for each discharge of a burst. A dry trigger adds no heat. */
    public static boolean blocks(LivingEntity shooter, ItemStack gun, boolean discharge) {
        if (!TaczIntegration.isGun(gun)) return false;
        long now = shooter.level().getGameTime();
        var heat = heat(gun).at(now);
        // The client only knows the heat stored on the gun. Stopping there avoids a shot the server would refuse.
        if (!(shooter.level() instanceof ServerLevel)) return TaczPlatform.vacuumHeat() && heat.locked();
        PENDING.remove(shooter);
        boolean vacuum = inVacuum(shooter);
        if (vacuum && TaczPlatform.vacuumSeal() && !sealed(gun)) {
            tell(shooter, "unsealed", false, ChatFormatting.RED);
            return true;
        }
        if (TaczPlatform.vacuumHeat() && heat.locked()) {
            tell(shooter, "hot", false, ChatFormatting.RED, heat.seconds());
            return true;
        }
        if (discharge && vacuum) PENDING.put(shooter, new Shot(gun, now, TaczPlatform.weightless(shooter)));
        return false;
    }

    /** The first pellet commits one discharge. Every pellet of it flies without drag. */
    public static void spawned(Projectile bullet) {
        if (!(bullet instanceof VacuumProjectile physics) || !(bullet.level() instanceof ServerLevel level)
                || !(bullet.getOwner() instanceof LivingEntity shooter)) return;
        var shot = PENDING.get(shooter);
        if (shot == null || shot.tick != level.getGameTime() || shooter.getMainHandItem() != shot.gun) return;
        if (TaczPlatform.vacuumBallistics()) physics.ia$vacuum(shot.weightless);
        if (shot.counted || !TaczPlatform.vacuumHeat()) return;
        shot.counted = true;
        var before = heat(shot.gun).at(shot.tick);
        var after = before.fired(shot.tick);
        save(shot.gun, after);
        if (after.locked()) tell(shooter, "hot", true, ChatFormatting.RED, after.seconds());
        else if (before.value() < VacuumHeat.WARN && after.value() >= VacuumHeat.WARN)
            tell(shooter, "warm", true, ChatFormatting.GOLD, after.value() / 10);
    }

    /** Clears cold guns, and tells the holder when an overheated one can fire again. */
    public static void held(ServerPlayer player) {
        var gun = player.getMainHandItem();
        if (gun.isEmpty() || !TaczIntegration.isGun(gun)) return;
        var old = heat(gun);
        if (old.value() == 0) return;
        var now = old.at(player.level().getGameTime());
        if (old.locked() && !now.locked()) {
            save(gun, now);
            if (TaczPlatform.vacuumHeat()) tell(player, "cool", true, ChatFormatting.GREEN);
        } else if (now.value() == 0) save(gun, now);
    }

    public static void tooltip(ItemStack gun, List<Component> lines, long now) {
        if (!TaczIntegration.isGun(gun)) return;
        if (TaczPlatform.vacuumSeal())
            lines.add(sealed(gun) ? Component.translatable(KEY + "ready").withStyle(ChatFormatting.AQUA)
                    : Component.translatable(KEY + "recipe").withStyle(ChatFormatting.GRAY));
        if (!TaczPlatform.vacuumHeat()) return;
        var heat = heat(gun).at(now);
        if (heat.locked()) lines.add(Component.translatable(KEY + "hot", heat.seconds()).withStyle(ChatFormatting.RED));
        else if (heat.value() > 0) lines.add(Component.translatable(KEY + "heat", heat.value() / 10)
                .withStyle(heat.value() >= VacuumHeat.WARN ? ChatFormatting.GOLD : ChatFormatting.GRAY));
    }

    private static void tell(LivingEntity entity, String id, boolean force, ChatFormatting color, Object... args) {
        if (!(entity instanceof ServerPlayer player)) return;
        long now = player.level().getGameTime();
        if (!force && NOTICES.getOrDefault(player, Long.MIN_VALUE) > now) return;
        NOTICES.put(player, now + 10);
        player.displayClientMessage(Component.translatable(KEY + id, args).withStyle(color), true);
    }
}
