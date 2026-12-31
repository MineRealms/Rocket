package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.frontier.raid.Raiders;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import javax.annotation.Nullable;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class AirPatrols {
    private static final int PATROL_CHANCE = 6;
    private AirPatrols() {}
    @SubscribeEvent public static void tick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || level.getGameTime() % 1200 != 0 || level.players().isEmpty() || !Raiders.surfaceWorld(level)
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;
        for (var watcher : level.players()) {
            if (watcher.isSpectator() || !watcher.isAlive() || level.random.nextInt(PATROL_CHANCE) != 0
                    || !level.canSeeSky(watcher.blockPosition())) continue;
            for (int i = 0; i < 4; ++i) {
                float yaw = level.random.nextFloat() * 360;
                var start = watcher.position().subtract(Vec3.directionFromRotation(0, yaw).scale(36));
                var pos = BlockPos.containing(start);
                if (!level.isPositionEntityTicking(pos)) continue;
                double y = Math.max(watcher.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING,
                        pos.getX(), pos.getZ())) + 18 + level.random.nextInt(9);
                if (y > Aircraft.MAX_ALTITUDE) continue;
                if (spawn(level, new Vec3(start.x, y, start.z), yaw, level.random.nextInt(3) == 0) != null) return;
            }
        }
    }

    @Nullable static Aircraft spawn(ServerLevel level, Vec3 pos, float yaw, boolean bomber) {
        var center = BlockPos.containing(pos);
        if (pos.y > Aircraft.MAX_ALTITUDE || !Raiders.surfaceWorld(level) || !level.isPositionEntityTicking(center)
                || !level.hasChunksAt(center.getX() - 3, center.getZ() - 3, center.getX() + 3, center.getZ() + 3)
                || !level.getEntitiesOfClass(Aircraft.class, new AABB(pos,pos).inflate(112), Aircraft::patrol).isEmpty())
            return null;
        var craft = (bomber ? ArmoredVehicles.BOMBER : ArmoredVehicles.FIGHTER).get().create(level);
        var pilot = ArmoredVehicles.PILOT.get().create(level);
        if (craft == null || pilot == null) return null;
        craft.moveTo(pos.x, pos.y, pos.z, yaw, 0);
        pilot.moveTo(pos.x, pos.y + .4, pos.z, yaw, 0);
        craft.beginPatrol();
        var box = craft.getBoundingBox();
        if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(craft, box)
                || !level.isUnobstructed(craft) || !level.addFreshEntity(craft)) return null;
        if (!level.addFreshEntity(pilot) || !pilot.startRiding(craft)) {
            pilot.discard();
            craft.discard();
            return null;
        }
        return craft;
    }
}
