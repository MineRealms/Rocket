package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.civilization.ThreatPolicy;
import cn.minerealms.ImmersiveAstra.diplomacy.Envoys;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.raid.Raiders;
import cn.minerealms.ImmersiveAstra.frontier.raid.StarRaider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A patrol commits a living outpost sentry. It neither creates mobs nor edits the factory. */
public final class IndustrialSecurity {
    private IndustrialSecurity() {}

    private static final int RANGE = 32;
    private static final int WARNING = 30 * 20;
    private static final int PATROL = 90 * 20;
    private static final int COOLDOWN = 300 * 20;
    private static final int TRUCE = 600 * 20;
    private static final String PREFIX = "industry.immersiveastra.security.";
    private record Site(ServerLevel level, BlockPos source, UUID owner) {}
    private record Patrol(UUID sentry, BlockPos post, long departure) {}
    private record Witness(UUID resident, String group, long expires) {}
    private static final Map<Site, Patrol> patrols = new HashMap<>();
    private static final Map<Site, Witness> witnesses = new HashMap<>();

    public static void check(ServerLevel level, BlockPos source, ServerPlayer owner) {
        if (IndustryData.mode() == IndustrialLoad.Mode.EXPLORATION) return;
        var site = new Site(level, source.immutable(), owner.getUUID());
        if (!valid(site, owner, source) || Industry.map(level).get(source, site.owner) == null) return;
        observe(site, owner);
        if (!enabled(level) || Industry.metric(level, source, owner.getUUID(), "env_threat") < 60
                || patrols.keySet().stream().anyMatch(s -> nearby(site, s))
                || coolingDown(site)) return;
        var sentry = level.getEntitiesOfClass(StarRaider.class, new AABB(source).inflate(RANGE),
                mob -> available(site, owner, mob) && Raiders.atOutpost(level, mob.blockPosition())
                        && patrols.values().stream().noneMatch(p -> p.sentry.equals(mob.getUUID())))
                .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(source.getCenter()))).orElse(null);
        if (sentry == null) return;
        var post = sentry.blockPosition();
        patrols.put(site, new Patrol(sentry.getUUID(), post, level.getGameTime() + WARNING));
        sentry.scoutIndustry();
        sentry.getLookControl().setLookAt(source.getX() + .5, source.getY() + .5, source.getZ() + .5);
        owner.sendSystemMessage(Component.translatable(PREFIX + "warning", post.getX(), post.getY(), post.getZ(),
                source.getX(), source.getY(), source.getZ(), WARNING / 20));
    }

    private static boolean nearby(Site first, Site second) {
        return first.level == second.level && first.owner.equals(second.owner)
                && first.source.closerThan(second.source, RANGE);
    }

    private static boolean coolingDown(Site site) {
        var map = Industry.map(site.level);
        var cell = map.get(site.source, site.owner);
        if (cell == null || cell.nextPatrol > site.level.getGameTime()) return true;
        boolean[] blocked = {false};
        map.around(site.level, site.source, site.owner, RANGE,
                other -> blocked[0] |= other.nextPatrol > site.level.getGameTime());
        return blocked[0];
    }

    private static boolean enabled(ServerLevel level) {
        return Industry.raidsEnabled() && Raiders.surfaceWorld(level) && level.getDifficulty() != Difficulty.PEACEFUL
                && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                && level.getGameRules().getBoolean(GameRules.RULE_DO_PATROL_SPAWNING);
    }

    private static boolean valid(Site site, ServerPlayer owner, BlockPos at) {
        var level = site.level;
        return owner != null && owner.getUUID().equals(site.owner) && owner.serverLevel() == level
                && level.getPlayerByUUID(site.owner) == owner
                && owner.isAlive() && !owner.isSpectator() && !owner.isCreative()
                && owner.blockPosition().closerThan(site.source, RANGE) && level.hasChunkAt(site.source)
                && level.hasChunkAt(at) && !ExchangeLaw.protectedBlock(level, site.source)
                && !ExchangeLaw.protectedBlock(level, owner.blockPosition()) && !ExchangeLaw.protectedBlock(level, at)
                && Industry.canDefend(level, site.source, owner, owner.blockPosition())
                && Industry.canDefend(level, site.source, owner, at);
    }

    private static boolean available(Site site, ServerPlayer owner, StarRaider mob) {
        return mob.isAlive() && !mob.isNoAi() && !mob.hasRestriction() && mob.getTarget() == null
                && !mob.isAlliedTo(owner) && !ThreatPolicy.protectedMob(mob)
                && mob.blockPosition().closerThan(site.source, RANGE) && valid(site, owner, mob.blockPosition());
    }

    private static boolean active(Site site, ServerPlayer owner, StarRaider mob) {
        return enabled(site.level) && (mob.scoutingIndustry() || mob.onIndustrialPatrol())
                && mob.isAlive() && !mob.isNoAi() && !mob.isAlliedTo(owner)
                && Industry.map(site.level).get(site.source, site.owner) != null
                && !ThreatPolicy.protectedMob(mob) && valid(site, owner, mob.blockPosition())
                && Industry.metric(site.level, site.source, site.owner, "env_threat") >= 40;
    }

    public static boolean strike(StarRaider mob, ServerPlayer player) {
        var site = new Site(player.serverLevel(), mob.getRestrictCenter(), player.getUUID());
        var patrol = patrols.get(site);
        return patrol != null && patrol.departure <= site.level.getGameTime() && patrol.sentry.equals(mob.getUUID())
                && active(site, player, mob);
    }

    public static void tick(MinecraftServer server) {
        witnesses.entrySet().removeIf(e -> {
            var site = e.getKey();
            if (site.level.getServer() != server) return false;
            var level = site.level;
            var witness = e.getValue();
            var owner = level.getPlayerByUUID(site.owner);
            if (!(owner instanceof ServerPlayer player) || !valid(site, player, site.source)
                    || !(level.getEntity(witness.resident) instanceof Mob resident) || !resident.isAlive())
                return level.getGameTime() >= witness.expires;
            int relations = Industry.metric(level, site.source, site.owner, "env_relations");
            relations=residentRelations(site,resident,relations);
            if (relations >= 60) {
                player.sendSystemMessage(Component.translatable(PREFIX + "restored",
                        resident.getDisplayName(), witness.group, relations));
                return true;
            }
            return relations < 0;
        });
        var iterator = patrols.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var site = entry.getKey();
            var level = site.level;
            if (level.getServer() != server) continue;
            var patrol = entry.getValue();
            var owner = level.getPlayerByUUID(site.owner) instanceof ServerPlayer player ? player : null;
            var mob = level.getEntity(patrol.sentry) instanceof StarRaider raider ? raider : null;
            long now = level.getGameTime();
            if (owner == null || mob == null || !active(site, owner, mob) || now >= patrol.departure + PATROL
                    || !mob.onIndustrialPatrol() && (!available(site, owner, mob)
                    || !Raiders.atOutpost(level, mob.blockPosition()))) {
                end(site, mob, COOLDOWN);
                iterator.remove();
                if (owner != null && owner.serverLevel() == level)
                    owner.sendSystemMessage(Component.translatable(PREFIX + "ended"));
            } else if (now >= patrol.departure && !mob.onIndustrialPatrol()) {
                mob.startIndustrialPatrol(site.source, site.owner);
                if (mob.hasLineOfSight(owner) && mob.canAttack(owner)) mob.setTarget(owner);
                owner.sendSystemMessage(Component.translatable(PREFIX + "departed"));
            }
        }
    }

    private static void end(Site site, StarRaider mob, int delay) {
        boolean departed = mob != null && mob.onIndustrialPatrol();
        if (mob != null) mob.endIndustrialPatrol();
        if (departed) {
            var post = patrols.get(site).post;
            var owner = site.level.getPlayerByUUID(site.owner);
            if (owner instanceof ServerPlayer player && mob.isAlive() && valid(site, player, post))
                mob.getNavigation().moveTo(post.getX() + .5, post.getY(), post.getZ() + .5, 1.0);
        }
        var cell = Industry.map(site.level).get(site.source, site.owner);
        if (cell != null) {
            cell.nextPatrol = site.level.getGameTime() + delay;
            Industry.dirty(site.level);
        }
    }

    public static void stop(MinecraftServer server) {
        patrols.entrySet().removeIf(e -> {
            var level = e.getKey().level;
            if (level.getServer() != server) return false;
            if (level.getEntity(e.getValue().sentry) instanceof StarRaider mob) mob.endIndustrialPatrol();
            return true;
        });
        witnesses.keySet().removeIf(s -> s.level.getServer() == server);
    }

    public static int truce(ServerPlayer player) {
        var level = player.serverLevel();
        var site = patrols.keySet().stream().filter(s -> s.level == level && s.owner.equals(player.getUUID())
                && valid(s, player, s.source)).min(Comparator.comparingDouble(s -> player.distanceToSqr(s.source.getCenter())))
                .orElse(null);
        var stack = player.getMainHandItem();
        if (site == null || !(level.getEntity(patrols.get(site).sentry) instanceof StarRaider mob)
                || !active(site, player, mob)
                || !mob.onIndustrialPatrol() && (!available(site, player, mob) || !Raiders.atOutpost(level, mob.blockPosition()))
                || !stack.is(Items.GOLD_INGOT) || stack.getCount() < 4) {
            player.sendSystemMessage(Component.translatable(PREFIX + "truce_failed"));
            return 0;
        }
        stack.shrink(4);
        end(site, mob, TRUCE);
        patrols.remove(site);
        player.sendSystemMessage(Component.translatable(PREFIX + "truce", TRUCE / 20));
        return 1;
    }

    private static boolean sees(ServerLevel level, PathfinderMob mob, BlockPos source) {
        if (!source.closerToCenterThan(mob.getEyePosition(), RANGE)) return false;
        var hit = level.clip(new ClipContext(mob.getEyePosition(), source.getCenter(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mob));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(source);
    }

    private static int residentRelations(Site site,Mob witness,int ordinary) {
        var pos=witness.blockPosition();
        if(!pos.closerThan(site.source,RANGE) || !site.level.hasChunkAt(pos))return ordinary;
        return EcoGrid.of(site.level).relations(EcoGrid.key(site.level,pos),site.owner,ordinary);
    }

    private static void observe(Site site, ServerPlayer owner) {
        var level = site.level;
        int relations = Industry.metric(level, site.source, site.owner, "env_relations");
        if (relations < 0) return;
        var previous = witnesses.get(site);
        if (previous == null && witnesses.keySet().stream().anyMatch(s -> nearby(site, s))) return;
        var resident = level.getEntitiesOfClass(PathfinderMob.class, new AABB(site.source).inflate(RANGE),
                mob -> mob instanceof ResidentBehavior.Resident r && r.residentBehavior() != null
                        && residentRelations(site,mob,relations)<40
                        && r.residentBehavior().industrialWitness(level, site.source) && mob.isAlive()
                        && !mob.isNoAi() && !mob.isSleeping() && !mob.isAlliedTo(owner)
                        && !Envoys.faction(mob).isEmpty() && sees(level, mob, site.source)
                        && (previous == null || previous.group.equals(Envoys.faction(mob))))
                .stream().min(Comparator.comparingDouble(mob -> mob.distanceToSqr(site.source.getCenter()))).orElse(null);
        if (resident == null) return;
        var group = Envoys.faction(resident);
        witnesses.put(site, new Witness(resident.getUUID(), group, level.getGameTime() + 1200));
        if (previous == null) {
            resident.getLookControl().setLookAt(owner, 30, 30);
            owner.sendSystemMessage(Component.translatable(PREFIX + "complaint", resident.getDisplayName(), group, residentRelations(site,resident,relations)));
        }
    }

    /** A witnessed complaint applies only to its sponsor, local faction and active site. */
    public static int surcharge(ServerPlayer player, String group) {
        if (IndustryData.mode() == IndustrialLoad.Mode.EXPLORATION) return 0;
        var level = player.serverLevel();
        for (var entry : witnesses.entrySet()) {
            var site = entry.getKey();
            var witness = entry.getValue();
            if (site.level == level && site.owner.equals(player.getUUID())
                    && witness.group.equals(group)
                    && site.source.closerThan(player.blockPosition(), RANGE)
                    && level.getEntity(witness.resident) instanceof Mob mob && mob.isAlive()
                    && valid(site, player, site.source)) {
                int relations = Industry.metric(level, site.source, site.owner, "env_relations");
                if (relations >= 0 && residentRelations(site,mob,relations) < 60) return 2;
            }
        }
        return 0;
    }
}
