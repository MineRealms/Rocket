package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.belt.life.BeltActor;
import cn.minerealms.ImmersiveAstra.diplomacy.Envoys;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import cn.minerealms.ImmersiveAstra.frontier.proxima.MindController;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/** Server-side defensive targeting. Never infer aggression from spawn category or a declaration of war. */
public final class ThreatPolicy {
    private ThreatPolicy() {}

    private static boolean allied(LivingEntity a, LivingEntity b) {
        return a.isAlliedTo(b) || b.isAlliedTo(a);
    }

    /** Protections independent of the defender's team, crew or diplomatic relations. */
    public static boolean protectedMob(Mob mob) {
        return mob instanceof TamableAnimal pet && pet.isTame()
                || mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null
                || mob.getControllingPassenger() instanceof Player || MindController.protectedByControl(mob)
                || ExchangeSecurity.staff(mob) || mob instanceof BeltActor actor && actor.threatenedCrew() == null;
    }

    /** The owner can be in a ship interior. The caller must authorize the returned victim for this weapon. */
    @Nullable
    public static ServerPlayer threatenedPlayer(ServerPlayer owner, Mob mob) {
        if (!(mob.level() instanceof ServerLevel level) || owner.server != level.getServer()
                || !level.getServer().isSameThread() || !owner.isAlive() || owner.isSpectator()
                || !mob.isAlive() || mob.isInvulnerable()) return null;
        // Belt encounters track contact separately and can be pacified while a contact still exists.
        var target = mob instanceof BeltActor actor ? actor.threatenedCrew() : mob.getTarget();
        if (!(target instanceof ServerPlayer victim) || victim.level() != level || !victim.isAlive()
                || victim.isCreative() || victim.isSpectator() || victim.isInvulnerable()) return null;
        if (mob instanceof NeutralMob neutral && !neutral.isAngryAt(victim)
                || !(mob instanceof BeltActor) && !mob.canAttack(victim)) return null;
        if (protectedMob(mob) || ExchangeLaw.protectedBlock(level, mob.blockPosition())) return null;
        if (protectedFrom(owner, mob) || owner != victim && protectedFrom(victim, mob)) return null;
        return victim;
    }

    private static boolean protectedFrom(ServerPlayer player, Mob mob) {
        return allied(player, mob) || ExchangeLaw.protectedBlock(player.level(), player.blockPosition())
                || Envoys.protectedFrom(player, mob);
    }

    public static boolean threatensParty(Player player, LivingEntity target) {
        if (!(player instanceof ServerPlayer owner) || !(target instanceof Mob mob)
                || owner.level() != mob.level()) return false;
        var victim = threatenedPlayer(owner, mob);
        return victim == owner || victim != null && allied(owner, victim);
    }

    /** Optional armory bridge. Ground batteries defend only their owner, never third-party fights. */
    public static boolean groundGuardV1(ServerPlayer owner, BlockPos mount, Mob mob) {
        return threatenedPlayer(owner, mob) == owner && permittedPath(owner.serverLevel(), mount,
                Vec3.atCenterOf(mount).add(0, .55, 0), mob.getEyePosition());
    }

    public static boolean permittedPath(ServerLevel level, BlockPos mount, Vec3 from, Vec3 to) {
        if (ExchangeLaw.protectedBlock(level, mount)) return false;
        return BlockGetter.traverseBlocks(from, to, level,
                (world, pos) -> ExchangeLaw.protectedBlock(world, pos) ? Boolean.FALSE : null, world -> Boolean.TRUE);
    }
}
