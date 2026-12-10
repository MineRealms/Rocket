package cn.minerealms.ImmersiveAstra.bandfolk;

import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import cn.minerealms.ImmersiveAstra.bandfolk.BandData.*;

final class HandBrain {
    private final HandEntity hand;
    private UUID anger, threat;
    private int angerTicks, retreatTicks, defenseTicks, pathFailures;
    private long nextDecision, nextPath, lastAttack;
    private BlockPos destination, stay;
    private Order order;
    private boolean ceaseCombat;
    HandBrain(HandEntity hand) { this.hand = hand; }

    void tick() {
        if (hand.commander() == null) return;
        ServerLevel level = (ServerLevel)hand.level();
        var band = BandData.get(level).owned(hand.commander());
        if (band == null || !band.hands.containsKey(hand.getUUID())) { hand.syncBand(null,null); return; }
        updateCombatMode(band.ceaseCombat);
        if (hand.tickCount % 600 == 0) hand.setHunger(hand.hunger()+1);
        if (anger != null) {
            var player = level.getPlayerByUUID(anger);
            if (--angerTicks <= 0 || !outsider(player,band)) { anger=null; hand.setTarget(null); }
        }
        if (retreatTicks > 0) retreatTicks--;
        if (defenseTicks > 0 && --defenseTicks == 0 && hand.profession() != Profession.WARDEN
                && threat != null && level.getEntity(threat) instanceof Mob enemy && enemy.isAlive()
                && hand.distanceToSqr(enemy) <= 144) {
            retreatTicks = 160;
            nextDecision = 0;
        }
        // Wardens watch the post every ten ticks even when their work interval is longer.
        if (hand.profession() == Profession.WARDEN && hand.tickCount % 10 == 0 && nearbyMonster() != null) nextDecision = 0;
        if (hand.tickCount < nextDecision) return;
        nextDecision=hand.tickCount + (long)BandConfig.get().brainInterval * (hand.loyalty()<20 ? 2 : 1);
        updateOrder(band.effectiveOrder(hand.getUUID()));
        LivingEntity danger = threat == null ? null : level.getEntity(threat) instanceof LivingEntity living ? living : null;
        boolean guard = hand.profession() == Profession.WARDEN;
        LivingEntity monster = guard || hand.getHealth()<0.3*hand.getMaxHealth() ? nearbyMonster() : null;
        if (!guard && monster!=null && hand.getHealth()<0.3*hand.getMaxHealth()) {
            retreatTicks=160; threat=monster.getUUID(); danger=monster;
        }
        if (retreatTicks>0 && danger!=null && danger.isAlive()) {
            hand.jobs.interrupt(hand); flee(danger); return;
        }
        LivingEntity opponent = anger==null ? null : level.getPlayerByUUID(anger);
        if (opponent==null) opponent=guard ? monster : defenseTicks>0 && danger instanceof Mob ? danger : null;
        if (opponent!=null && canEngage(opponent) && opponent.isAlive() && hand.distanceToSqr(opponent)<=48*48) {
            hand.jobs.interrupt(hand); fight(opponent); return;
        }
        hand.setTarget(null);
        if (hand.hunger() >= 80) { hand.jobs.interrupt(hand); eat(band); return; }
        if (order!=Order.WORK) hand.jobs.interrupt(hand);
        if (order==Order.STAY) { approach(stay,1,0.8); return; }
        if (order==Order.FOLLOW) {
            var leader=level.getPlayerByUUID(hand.commander());
            if (leader!=null && leader.isAlive()) {
                if (hand.distanceToSqr(leader)>16) walk(leader.blockPosition(),1);
                else hand.getNavigation().stop();
                return;
            }
        }
        if (order==Order.PATROL) {
            var center=local(band.strongbox);
            if (center!=null) roam(center, Math.min(48,BandConfig.get().patrolRadius),0.75);
            else roam(hand.blockPosition(),8,0.65);
            return;
        }
        if (!guard && level.isNight() && level.canSeeSky(hand.blockPosition())) {
            hand.jobs.interrupt(hand);
            BlockPos post=local(band.strongbox);
            approach(post!=null ? post : local(band.farmCenter),3,0.5); return;
        }
        switch (hand.profession()) {
            case HAULER, FARMHAND -> hand.jobs.work(hand);
            case WARDEN -> {
                BlockPos mark = closestMark(band,ChestMode.WARD);
                BlockPos post = mark!=null ? mark : local(band.strongbox);
                approach(post,2,0.8);
                if (post!=null && post.closerThan(hand.blockPosition(),4))
                    hand.getLookControl().setLookAt(post.getX()+0.5,post.getY()+0.5,post.getZ()+0.5);
            }
            case TRADER -> approach(local(band.strongbox),3,0.75);
        }
    }

    void attacked(LivingEntity attacker) {
        var band = BandData.get((ServerLevel)hand.level()).forHand(hand.getUUID());
        if (band == null) return;
        updateCombatMode(band.ceaseCombat);
        if (!canEngage(attacker)) return;
        threat=attacker.getUUID(); nextDecision=0;
        if (attacker instanceof Player p) {
            if (band.playerMembers.contains(p.getUUID())) {
                BandService.hurtByMember(hand); anger=null; defenseTicks=0; hand.setTarget(null); threat=p.getUUID(); retreatTicks=160;
            } else if (hand.profession()==Profession.WARDEN && outsider(p,band)) markAngry(p,BandConfig.get().wardDurationTicks);
            else retreatTicks=160;
        } else if (attacker instanceof Mob) {
            defenseTicks=100;
            if (hand.profession()!=Profession.WARDEN) retreatTicks=0;
        }
    }

    boolean markAngry(Player player,int duration) {
        if (hand.commander()==null || hand.profession()!=Profession.WARDEN) return false;
        var band=BandData.get((ServerLevel)hand.level()).owned(hand.commander());
        if (band==null || band.ceaseCombat || !outsider(player,band)) return false;
        boolean changed=!player.getUUID().equals(anger);
        anger=player.getUUID(); angerTicks=Math.max(duration,changed?0:angerTicks); nextDecision=0;
        return changed;
    }

    private static boolean outsider(Player p,Band band) {
        return p!=null && p.isAlive() && !p.isSpectator() && (!p.isCreative() || !BandConfig.get().wardCreative)
                && !band.playerMembers.contains(p.getUUID());
    }

    private LivingEntity nearbyMonster() {
        return hand.level().getEntitiesOfClass(Mob.class,hand.getBoundingBox().inflate(12),
                m -> m instanceof Enemy && canEngage(m) && m.isAlive() && hand.distanceToSqr(m)<=144)
                .stream().min(Comparator.comparingDouble(hand::distanceToSqr)).orElse(null);
    }

    boolean canEngage(LivingEntity target) {
        return !ceaseCombat || target instanceof Zombie && !(target instanceof ZombifiedPiglin);
    }

    private void fight(LivingEntity target) {
        hand.getLookControl().setLookAt(target,30,30);
        if (hand.distanceToSqr(target)>4 || !hand.hasLineOfSight(target)) {
            hand.setTarget(walk(target.blockPosition(),1.15) ? target : null); return;
        }
        hand.setTarget(target);
        if (hand.tickCount-lastAttack>=20) {
            hand.swing(InteractionHand.MAIN_HAND);
            target.hurt(hand.damageSources().mobAttack(hand), (float)hand.getAttributeValue(Attributes.ATTACK_DAMAGE));
            lastAttack=hand.tickCount;
        }
    }

    void defendVillage(ServerPlayer target) {
        if (hand.distanceToSqr(target) <= 32 * 32) {
            fight(target);
            return;
        }
        var toward = target.position().subtract(hand.position()).normalize().scale(24);
        walk(BlockPos.containing(hand.position().add(toward)), 1.15);
        hand.setTarget(target);
    }

    void stopVillageDefense() {
        clearCombat();
        hand.getNavigation().stop();
        nextPath = 0;
    }

    private void flee(Entity danger) {
        Vec3 away=hand.position().subtract(danger.position()).multiply(1,0,1);
        if (away.lengthSqr()<0.01) away=new Vec3(1,0,0);
        walk(BlockPos.containing(hand.position().add(away.normalize().scale(7))),1.25);
    }

    private void roam(BlockPos center,int radius,double speed) {
        if (!hand.getNavigation().isDone()) return;
        var rng=hand.getRandom(); walk(center.offset(rng.nextInt(2*radius+1)-radius,0,rng.nextInt(2*radius+1)-radius),speed);
    }

    private void approach(BlockPos pos,int radius,double speed) {
        if(pos==null) {roam(hand.blockPosition(),6,0.65); return;}
        if(hand.blockPosition().closerThan(pos,radius+0.5)) hand.getNavigation().stop();
        else walk(pos,speed);
    }

    boolean walk(BlockPos pos,double speed) {
        if(pos==null || !hand.blockPosition().closerThan(pos,48.01) || !hand.level().hasChunkAt(pos)) return false;
        if (!hand.getNavigation().isDone() && pos.equals(destination)) return true;
        if (hand.tickCount<nextPath) return false;
        var path=hand.getNavigation().createPath(pos,1);
        nextPath=hand.tickCount+10;
        if (path==null || !path.canReach() || !hand.getNavigation().moveTo(path,speed)) {
            if (++pathFailures>=5) {pathFailures=0; nextPath=hand.tickCount+200; hand.getNavigation().stop();}
            return false;
        }
        destination=pos.immutable(); pathFailures=0; return true;
    }

    private BlockPos local(GlobalPos pos) {
        return pos!=null && pos.dimension().equals(hand.level().dimension()) && hand.level().hasChunkAt(pos.pos()) ? pos.pos() : null;
    }

    private BlockPos closestMark(Band band,ChestMode mode) {
        return band.marks.entrySet().stream().filter(e->e.getValue()==mode).map(e->local(e.getKey()))
                .filter(java.util.Objects::nonNull).min(Comparator.comparingDouble(hand.blockPosition()::distSqr)).orElse(null);
    }

    private void eat(Band band) {
        if (takeFood(hand.provisions)) return;
        var level=(ServerLevel)hand.level();
        if (band.strongbox!=null && local(band.strongbox)==null) {
            roam(hand.blockPosition(), 5, 0.55); return;
        }
        java.util.List<GlobalPos> sources=new java.util.ArrayList<>();
        if(band.strongbox!=null) sources.add(band.strongbox);
        for(var mark:band.marks.entrySet()) if(mark.getValue()==ChestMode.SORT_FOOD) sources.add(mark.getKey());
        for (var pos:sources) {
            if(local(pos)==null) continue;
            var container=BandService.container(level,pos);
            if(container==null || !container.hasAnyMatching(s->s.isEdible())) continue;
            if(pos.pos().closerThan(hand.blockPosition(),3.5)) takeFood(container);
            else walk(pos.pos(),0.9);
            return;
        }
        roam(hand.blockPosition(),5,0.55);
    }

    private boolean takeFood(Container container) {
        for(int slot=0;slot<container.getContainerSize();slot++) {
            ItemStack stack=container.getItem(slot);
            var food=stack.getFoodProperties(hand);
            if(food==null || stack.isEmpty()) continue;
            var eaten=container.removeItem(slot,1);
            if(eaten.isEmpty()) continue;
            container.setChanged(); hand.setHunger(Math.max(0,hand.hunger()-Math.max(20,food.getNutrition()*8)));
            return true;
        }
        return false;
    }

    void updateOrder(Order current) {
        if(current!=order){order=current;stay=current==Order.STAY?hand.blockPosition():null;hand.getNavigation().stop(); nextDecision=0;}
    }

    void updateCombatMode(boolean enabled) {
        if (ceaseCombat == enabled) return;
        ceaseCombat = enabled;
        if (anger != null || defenseTicks > 0 || retreatTicks > 0 || hand.getTarget() != null) {
            hand.getNavigation().stop();
            nextPath = 0;
        }
        clearCombat();
        nextDecision = 0;
    }

    private void clearCombat() {
        anger = threat = null;
        angerTicks = retreatTicks = defenseTicks = 0;
        hand.setTarget(null);
    }

    void reset(){clearCombat(); order=null; stay=null; hand.getNavigation().stop(); nextDecision=nextPath=0;}
    void save(CompoundTag t){
        if(anger!=null)t.putUUID("angerTarget",anger);t.putInt("angerTicks",angerTicks);
        if(stay!=null)t.putLong("stayPos",stay.asLong()); if(order!=null)t.putString("effectiveOrder",order.name());
    }
    void load(CompoundTag t){
        anger=t.hasUUID("angerTarget")?t.getUUID("angerTarget"):null; angerTicks=Math.max(0,t.getInt("angerTicks"));
        stay=t.contains("stayPos")?BlockPos.of(t.getLong("stayPos")):null;
        try{order=Order.valueOf(t.getString("effectiveOrder"));}catch(IllegalArgumentException ignored){order=null;}
    }
}
