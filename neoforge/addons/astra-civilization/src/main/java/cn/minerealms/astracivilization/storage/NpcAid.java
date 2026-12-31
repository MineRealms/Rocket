package cn.minerealms.astracivilization.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import net.minecraft.world.Container;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class NpcAid<T extends Mob> {
    private static final double TREATMENT_REACH = 2.75;
    private static final double WALKING_SEARCH_RADIUS = 16;
    private static final double REACH_SQUARED = TREATMENT_REACH * TREATMENT_REACH;
    private static final double APPROACH_REACH_SQUARED = 2.35 * 2.35;
    private static final int ROUTE_BUDGET = 4;
    private static final int RETRY_TICKS = 65;
    private final T carer;
    private final Class<T> type;
    private final Function<T, NpcAid<T>> aidOf;
    private final Map<UUID, Retry> retries = new HashMap<>();
    private NpcAid<T> patient;
    private UUID reservedBy;
    private long reservedUntil;
    private long nextSearch;
    private long routeDeadline;
    private Path route;
    private BlockPos routedPatientPos;
    private NpcSocial responder;
    // Live signals only. Do not serialize a summons or an exclusive treatment claim.
    private UUID caller, inspected;
    private BlockPos reportedSite, lastSeen;
    private long callUntil, inspectedUntil, knownUntil, nextThreatCheck;

    private record Retry(BlockPos carerPos, BlockPos patientPos, long until) {}

    public NpcAid(T carer, Class<T> type, Function<T, NpcAid<T>> aidOf) {
        this.carer = carer;
        this.type = type;
        this.aidOf = aidOf;
    }

    public T select(ServerLevel level, boolean canWalk, Predicate<T> eligible) {
        return select(level, canWalk, eligible, carer::distanceToSqr);
    }

    public T select(ServerLevel level, boolean canWalk, Predicate<T> eligible,
                    java.util.function.ToDoubleFunction<T> tieBreak) {
        return select(level,canWalk,eligible,tieBreak,null);
    }

    public T select(ServerLevel level, boolean canWalk, Predicate<T> eligible,
                    java.util.function.ToDoubleFunction<T> tieBreak, NpcSocial social) {
        long now = level.getGameTime();
        double radius = canWalk ? WALKING_SEARCH_RADIUS : TREATMENT_REACH;
        if (patient != null) {
            T current = patient.carer;
            if (carer.getUUID().equals(patient.reservedBy) && current.isAlive() && current.level() == level && patient.reservedUntil > now
                    && carer.distanceToSqr(current) <= radius * radius && eligible.test(current)
                    && stillLocated(level,current)) {
                patient.reservedUntil = now + 45;
                return current;
            }
            // A caller revalidating an existing errand must not claim an unrelated
            // patient behind the caller's back (the goal will immediately exit).
            stop();
            return null;
        }
        if (now < nextSearch) return null;
        nextSearch = now + 30 + (carer.getId() & 15);
        retries.values().removeIf(retry -> retry.until() <= now);
        // Ground navigation cannot plan while the helper is briefly airborne, including on spawn.
        boolean canPlan = canWalk && (carer.onGround() || carer.isInWater());
        var candidates = new java.util.ArrayList<T>(12);
        level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(type),
                carer.getBoundingBox().inflate(radius, 3, radius),
                other -> other != carer && other.isAlive() && carer.distanceToSqr(other) <= radius * radius
                        && !other.isInvisible() && eligible.test(other) && aidOf.apply(other).reservedUntil <= now,
                candidates,24);
        if (candidates.isEmpty()) return null;
        // Compare what the medic can actually do. No information from hidden patients
        // without a fresh call, no long walk while a casualty is under direct fire.
        record Case<U>(U target, float ratio, double cost, boolean direct, boolean close) {}
        var known = new ArrayList<Case<T>>(candidates.size());
        for (T other : candidates) {
            boolean visible = sees(other);
            if (!visible && !hears(level, aidOf.apply(other))) continue;
            boolean close = visible && carer.distanceToSqr(other) <= REACH_SQUARED;
            if (!close && (!canPlan || wasUnreachable(other))) continue;
            known.add(new Case<>(other, other.getHealth() / other.getMaxHealth(),
                    tieBreak.applyAsDouble(other), visible, close));
        }
        known.sort(Comparator.comparing((Case<T> c) -> known.size()>1 && now<reviewSupply
                && c.target().getUUID().equals(awaitingSupply) && c.target().getHealth()>=lastCondition
                && c.ratio()>.4f && !c.close()).thenComparingDouble(Case::ratio).thenComparingDouble(Case::cost));
        int probes = 0;
        boolean exposed = false;
        for (var suspect : known) {
            var chosen = suspect.target();
            boolean direct = suspect.direct();
            if (!suspect.close()) {
                if (probes++ >= ROUTE_BUDGET) continue; // still allow an immediate dose
                if (social != null) {
                    var threat = threatAt(level, chosen);
                    if (threat != null) {
                        if (!exposed) social.holdAid(threat);
                        if (direct) signal(aidOf.apply(chosen));
                        exposed = true;
                        continue;
                    }
                }
                if (!canReachPatient(level, chosen)) continue;
                if (social != null && social.surveyAid(chosen)
                        && (!chosen.getUUID().equals(inspected) || now >= inspectedUntil)) {
                    inspected = chosen.getUUID();
                    inspectedUntil = now + 180;
                    social.scanAid(chosen, direct);
                    return null;
                }
            }
            if (exposed) NpcDeliberation.consider(carer, "分开救治",
                    "有人还在交战，我先救能安全接近的伤员，再复查险处。", true);
            return commit(now, chosen, social, direct);
        }
        return null;
    }

    private T commit(long now, T chosen, NpcSocial social, boolean direct) {
        responder = social;
        if (social!=null) social.respondToAid(chosen,direct);
        lastSeen=chosen.blockPosition().immutable();
        knownUntil=now+160;
        nextThreatCheck=now+20;
        patient = aidOf.apply(chosen);
        patient.reservedBy = carer.getUUID();
        patient.reservedUntil = now + 45;
        return chosen;
    }

    private boolean sees(Mob other) {
        return !other.isInvisible() && !carer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)
                && carer.hasLineOfSight(other);
    }

    private boolean stillLocated(ServerLevel level,T target) {
        if (sees(target) || hears(level,patient)) {
            lastSeen=target.blockPosition().immutable();
            knownUntil=level.getGameTime()+160;
            return true;
        }
        return level.getGameTime()<knownUntil && target.blockPosition().equals(lastSeen);
    }

    private Mob threatAt(ServerLevel level,T target) {
        var nearby=new java.util.ArrayList<Mob>(4);
        level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Mob.class),
                target.getBoundingBox().inflate(5,3,5),m->m!=carer && m!=target && m.isAlive()
                        && !m.isInvisible() && (m.getTarget()==target || m.getTarget()==carer),nearby,4);
        for (var danger:nearby)
            if (sees(danger) && !carer.isAlliedTo(danger)) return danger;
        return null;
    }

    private boolean hears(ServerLevel level,NpcAid<T> other) {
        return other.caller!=null && level.getGameTime()<other.callUntil && !carer.getUUID().equals(other.caller)
                && other.reportedSite.equals(other.carer.blockPosition())
                && level.getEntity(other.caller) instanceof Mob source && source.isAlive() && !source.isInvisible()
                && carer.distanceToSqr(source)<=64 && carer.hasLineOfSight(source);
    }

    private void signal(NpcAid<T> target) {
        if (carer.isSilent() || carer.isSleeping() || !sees(target.carer)) return;
        target.caller=carer.getUUID();
        target.reportedSite=target.carer.blockPosition().immutable();
        target.callUntil=carer.level().getGameTime()+80;
    }

    /** No medicine available. Directly witnessed requests can be heard once, never relayed. */
    public void requestSupport() {
        if (patient==null || !sees(patient.carer)) return;
        if (carer.isSilent() || carer.isSleeping()) return;
        signal(patient);
        awaitingSupply=patient.carer.getUUID();
        lastCondition=patient.carer.getHealth();
        reviewSupply=carer.level().getGameTime()+100;
        NpcDeliberation.consider(carer,"请求支援","身上没有合用的补给，也没能从同伴或可用仓库取得。已呼救，稍后重查。",true);
        if (responder!=null) responder.callForAid(patient.carer);
    }

    public boolean inReach(T target) {
        return carer.distanceToSqr(target) <= REACH_SQUARED && sees(target);
    }

    // A field dose is immediate. Respect existing claims and leave no new reservation.
    public boolean fieldAid(T target, java.util.function.BooleanSupplier administer) {
        if (patient != null || target == carer || target.level() != carer.level() || !target.isAlive()
                || !inReach(target) || aidOf.apply(target).reservedUntil > carer.level().getGameTime()) return false;
        return administer.getAsBoolean();
    }

    /**
     * Compare the whole delivery, not just the walk to the first barrel. Callers give
     * only their local shortlist and resolve live access AND species-specific slots.
     * No stack, container, grant or patient position is kept by this comparison.
     */
    public List<BlockPos> supplies(ServerLevel level, Iterable<BlockPos> shortlist,
            Function<BlockPos, Container> allowed, ToIntFunction<Container> usable,
            ToDoubleFunction<BlockPos> outward) {
        if (patient == null || !owns(level)) return List.of();
        record Stop(BlockPos at, double cost) {}
        var choices = new ArrayList<Stop>(4);
        int checked = 0;
        var target = patient.carer;
        for (BlockPos at : shortlist) {
            if (++checked > 16) break;
            if (!level.hasChunkAt(at)) continue;
            var box = allowed.apply(at);
            if (box == null) continue;
            int slot = usable.applyAsInt(box);
            if (slot < 0) continue;
            var stack = box.getItem(slot);
            if (stack.isEmpty()) continue;
            double dose = NpcMedicine.treatmentScore(stack, target, false);
            double urgency = target.getHealth() <= .4 * target.getMaxHealth() ? .8 : .3;
            double elapsed = outward.applyAsDouble(at) + Math.sqrt(at.distToCenterSqr(target.position()))
                    + .8 * Math.abs(at.getY() - target.getBlockY());
            choices.add(new Stop(at.immutable(), elapsed + NpcReasoning.risk(carer, "取药", at)
                    + NpcReasoning.approachCost(carer, "取药", at)
                    - Math.min(6, dose) * urgency
                    - (carer instanceof net.minecraft.world.entity.PathfinderMob medic && NpcRooms.medicine(medic,at) ? .5 : 0)));
        }
        if (choices.isEmpty()) return List.of();
        choices.sort(Comparator.comparingDouble(Stop::cost));
        return choices.stream().map(Stop::at).toList();
    }

    private boolean owns(ServerLevel level) {
        return patient != null && patient.carer.isAlive() && patient.carer.level() == level
                && carer.getUUID().equals(patient.reservedBy) && patient.reservedUntil > level.getGameTime();
    }

    private long nextOffer, nextGift;
    // A medic who lacked a usable dose should let a different responder try.
    // Never block the only patient, a deteriorating patient or someone in reach
    // of a newly acquired dose. This is local, not a village-wide restriction.
    private UUID awaitingSupply;
    private float lastCondition;
    private long reviewSupply;

    /**
     * Only ask the owners of personal provisions in conversation range. A helper
     * offers one matching spare, never their last dose. No cargo, gear, world
     * scans, container access or claims against a second patient are involved.
     */
    public boolean askNearby(ServerLevel level, net.minecraft.world.SimpleContainer pouch,
            Function<T, net.minecraft.world.SimpleContainer> willing, ToIntFunction<Container> select) {
        long now = level.getGameTime();
        if (!owns(level) || now < nextOffer || carer.isSilent() || carer.isInvisible()
                || carer.isSleeping() || carer.getTarget()!=null || !stillLocated(level,patient.carer)
                || select.applyAsInt(pouch) >= 0) return false;
        nextOffer = now + 30;
        var friends = new ArrayList<T>(6);
        level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(type),
                carer.getBoundingBox().inflate(2.5), other -> other!=carer && other!=patient.carer
                        && other.isAlive() && !other.isBaby() && !other.isSleeping() && !other.isNoAi()
                        && !other.isPassenger() && !other.isSilent() && !other.isInvisible()
                        && other.hurtTime==0 && !other.isOnFire() && other.getTarget()==null
                        && other.getHealth()>=other.getMaxHealth()*.75 && carer.distanceToSqr(other)<=6.25,
                friends,8);
        T chosen = null;
        double best = Double.NEGATIVE_INFINITY;
        for (var peer:friends) {
            if (!sees(peer) || !peer.hasLineOfSight(carer)
                    || peer.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS)) continue;
            // Filter out other classes/groups before looking up their care behaviour.
            var bag = willing.apply(peer);
            if (bag==null || bag==pouch) continue;
            var donor = aidOf.apply(peer);
            if (donor==null || donor.assigned() || donor.nextGift>now || donor.reservedUntil>now) continue;
            int i=spare(bag,select);
            if (i<0 || !pouch.canAddItem(bag.getItem(i).copyWithCount(1))) continue;
            int count=bag.getItem(i).getCount();
            double score=Math.min(4,count-1)-carer.distanceTo(peer)
                    +Math.min(6,NpcMedicine.treatmentScore(bag.getItem(i),patient.carer,false));
            if (score>best) { best=score; chosen=peer; }
        }
        if (chosen==null || !owns(level)) return false;
        var donor = aidOf.apply(chosen);
        var source = willing.apply(chosen);
        if (source==null || source==pouch || donor.assigned() || donor.nextGift>now) return false;
        int slot=spare(source,select);
        if (slot<0 || !pouch.canAddItem(source.getItem(slot).copyWithCount(1))) return false;
        var dose=source.removeItem(slot,1);
        if (dose.isEmpty()) return false;
        var left=pouch.addItem(dose);
        if (!left.isEmpty()) {
            source.addItem(left);
            return false;
        }
        awaitingSupply=null;
        donor.nextGift=now+80;
        chosen.getLookControl().setLookAt(carer,45,35);
        carer.getLookControl().setLookAt(chosen,45,35);
        chosen.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        NpcDeliberation.consider(carer,"接力救助","身上缺少合用的补给，已从身旁同伴接过一份，保留了对方的自用份。",false);
        NpcDeliberation.consider(chosen,"支援救助","把多备的一份当面交给了救护同伴。",false);
        if (responder!=null && chosen instanceof net.minecraft.world.entity.PathfinderMob helper) {
            var peer=ResidentPose.resident(helper);
            if (peer!=null) responder.suppliedBy(peer);
        }
        return true;
    }

    private static int spare(Container bag,ToIntFunction<Container> select) {
        int slot=select.applyAsInt(bag);
        if (slot<0 || slot>=bag.getContainerSize()) return -1;
        var stack=bag.getItem(slot);
        if (stack.isEmpty() || stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) || stack.isEnchanted()
                || stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE)) return -1;
        if (stack.getCount()>1) return slot;
        for (int i=0;i<bag.getContainerSize();i++)
            if (i!=slot && net.minecraft.world.item.ItemStack.isSameItemSameComponents(stack,bag.getItem(i))) return slot;
        return -1;
    }

    public void collecting(BlockPos at, int options) {
        NpcReasoning.plan(carer, "取药", at, "到 " + at.toShortString()
                + " 取一份合用的补给，再回伤员身边复查", options);
    }

    public void collected(BlockPos at) {
        if (carer instanceof net.minecraft.world.entity.PathfinderMob medic) NpcRooms.survey(medic,at,true);
        awaitingSupply=null;
        NpcReasoning.verified(carer, "取药", at);
        NpcDeliberation.consider(carer, "送去救治", "补给已拿到，先确认伤员仍需要它。", false);
    }

    public void missed(BlockPos at, boolean blocked) {
        NpcReasoning.failed(carer, "取药", at,
                blocked ? NpcReasoning.Cause.PATH : NpcReasoning.Cause.CHANGED);
    }

    public boolean assigned() {
        return patient != null;
    }

    public boolean approach(ServerLevel level, T target, boolean canWalk) {
        if (!canWalk || !owns(level) || target != patient.carer) return false;
        if (responder!=null && level.getGameTime()>=nextThreatCheck) {
            nextThreatCheck=level.getGameTime()+20;
            var danger=threatAt(level,target);
            if (danger!=null) {
                responder.holdAid(danger);
                if (patient!=null) signal(patient);
                stop();
                return false;
            }
        }
        var navigation = carer.getNavigation();
        if (route != null && route == navigation.getPath() && !route.isDone()
                && level.getGameTime() < routeDeadline && routedPatientPos.equals(target.blockPosition())) return true;
        if (route != null && route == navigation.getPath()) navigation.stop();
        route = treatmentPath(level, target);
        if (route == null || !navigation.moveTo(route, 0.87)) {
            rememberUnreachable(level, target);
            return false;
        }
        routedPatientPos = target.blockPosition();
        routeDeadline = level.getGameTime() + Math.max(80, route.getNodeCount() * 6);
        return true;
    }

    private boolean canReachPatient(ServerLevel level, T target) {
        if (inReach(target) || treatmentPath(level, target) != null) return true;
        rememberUnreachable(level, target);
        return false;
    }

    private boolean wasUnreachable(T target) {
        var retry = retries.get(target.getUUID());
        return retry != null && retry.carerPos().distSqr(carer.blockPosition()) < 4
                && retry.patientPos().distSqr(target.blockPosition()) < 4;
    }

    private void rememberUnreachable(ServerLevel level, T target) {
        retries.put(target.getUUID(), new Retry(carer.blockPosition(), target.blockPosition(),
                level.getGameTime() + RETRY_TICKS));
    }

    private Path treatmentPath(ServerLevel level, T target) {
        var navigation = carer.getNavigation();
        var direct = navigation.createPath(target, 0);
        if (direct != null && direct.canReach() && !direct.isDone()) return direct;

        var center = target.blockPosition();
        Set<BlockPos> closeStands = new HashSet<>();
        Set<BlockPos> stands = new HashSet<>();
        var targetEyes = target.getEyePosition();
        for (var stand : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 1, 2))) {
            if (!level.hasChunkAt(stand)) continue;
            var feet = Vec3.atBottomCenterOf(stand);
            if (feet.distanceToSqr(target.position()) > APPROACH_REACH_SQUARED) continue;
            var floor = stand.below();
            if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) continue;
            var body = carer.getBoundingBox().move(feet.subtract(carer.position()));
            if (level.getBlockCollisions(carer, body).iterator().hasNext()) continue;
            var sight = level.clip(new ClipContext(feet.add(0, carer.getEyeHeight(), 0), targetEyes,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, carer));
            if (sight.getType() == HitResult.Type.MISS) {
                var candidates = feet.distanceToSqr(target.position()) <= 1.75 * 1.75 ? closeStands : stands;
                candidates.add(stand.immutable());
            }
        }
        var close = pathToStand(closeStands);
        return close == null ? pathToStand(stands) : close;
    }

    private Path pathToStand(Set<BlockPos> stands) {
        if (stands.isEmpty()) return null;
        var candidate = carer.getNavigation().createPath(stands, 0);
        return candidate != null && candidate.canReach() && !candidate.isDone() ? candidate : null;
    }

    public void stop() {
        responder = null;
        if (route != null && route == carer.getNavigation().getPath()) carer.getNavigation().stop();
        route = null;
        routedPatientPos = null;
        if (patient != null && carer.getUUID().equals(patient.reservedBy)) {
            patient.reservedBy = null;
            patient.reservedUntil = 0;
        }
        patient = null;
    }
}
