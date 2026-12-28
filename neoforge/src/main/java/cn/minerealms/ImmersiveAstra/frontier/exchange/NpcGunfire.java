package cn.minerealms.ImmersiveAstra.frontier.exchange;

import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Server-side shots, shared by Bandfolk and the standalone Martian exchange. */
final class NpcGunfire {
    private static final TagKey<EntityType<?>> BULLETS = TagKey.create(Registries.ENTITY_TYPE,
            ResourceLocation.parse("c:gun_projectiles"));
    private static final TagKey<Item> GUNS = TagKey.create(Registries.ITEM, ResourceLocation.parse("c:guns"));
    private static final ResourceLocation BLASTER = ResourceLocation.parse("botania:mana_gun");
    private static final ResourceLocation LASER = ResourceLocation.parse("immersiveastra:solar_fire_laser");
    public record Discharge(ServerPlayer player, BlockPos origin, boolean bombing) {}
    private record Shot(ResourceKey<Level> dimension, long tick, BlockPos origin) {}
    private static final Map<ServerPlayer, Shot> LAST = new WeakHashMap<>();

    private NpcGunfire() {}

    @Nullable public static Discharge discharge(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()
                || !(event.getEntity() instanceof Projectile shot) || shot.tickCount != 0
                || !(shot.getOwner() instanceof ServerPlayer player) || player.level() != level) return null;
        if (shot instanceof ThrownTrident) return null;
        if (shot instanceof FireworkRocketEntity firework) {
            if (!firework.isShotAtAngle()) return null; // Only a crossbow launches angled rockets.
        } else if (!(shot instanceof AbstractArrow) && !bullet(shot, player)) return null;
        return once(player, false);
    }

    private static boolean bullet(Projectile shot, ServerPlayer player) {
        if (shot.getType().is(BULLETS)) return true;
        var id = BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType());
        if (id.getNamespace().equals("minecraft")) return false;
        if (id.getNamespace().equals("botania") && id.getPath().equals("mana_burst"))
            return player.isHolding(stack -> BLASTER.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
        var path = id.getPath();
        return path.equals("bullet") || path.endsWith("_bullet") || path.equals("bullet_entity")
                || path.startsWith("revolvershot") || player.isHolding(stack -> stack.is(GUNS));
    }

    // Ray weapons signal a successful discharge at the shooter's feet. Vanilla
    // projectiles also emit PROJECTILE_SHOOT on first tick at the projectile position.
    @Nullable public static Discharge discharge(VanillaGameEvent event) {
        if (event.getVanillaEvent() != GameEvent.PROJECTILE_SHOOT
                || !(event.getCause() instanceof ServerPlayer player) || player.level() != event.getLevel()
                || !event.getEventPosition().equals(player.position())) return null;
        if (player.getVehicle() != null) {
            var mount = BuiltInRegistries.ENTITY_TYPE.getKey(player.getVehicle().getType());
            if (mount.getNamespace().equals("immersiveastra") && switch (mount.getPath()) {
                case "space_fighter", "space_bomber", "anti_air_gun", "ground_machine_gun",
                        "armored_vehicle", "spring_tank" -> true;
                default -> false;
            }) return once(player, mount.getPath().equals("space_bomber"));
        }
        if (!player.isHolding(stack -> {
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return LASER.equals(id) || id.getNamespace().equals("mrarmory") || stack.is(GUNS);
        })) return null;
        return once(player, false);
    }

    // Multishot and weapons with multiple pellets must only raise one alarm.
    @Nullable private static Discharge once(ServerPlayer player, boolean bombing) {
        if (player.isSpectator() || !player.isAlive()) return null;
        // Bombs drop vertically from the hull centre. The cockpit can be across a border.
        var origin = bombing ? player.getVehicle().blockPosition() : player.blockPosition();
        var shot = new Shot(player.level().dimension(), player.level().getGameTime(), origin);
        return shot.equals(LAST.put(player, shot)) ? null : new Discharge(player, origin, bombing);
    }
}
