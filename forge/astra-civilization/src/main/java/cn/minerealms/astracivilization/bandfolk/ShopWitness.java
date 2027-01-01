package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSight;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** An apprentice needs sight of both the actual feed and its checked result.
 * A witnessed preference cannot write a player lesson or delegate inventory rights. */
final class ShopWitness {
    private ShopWitness() {}
    private static final String NOTES="BandfolkShopLessons";
    private static final long DAY=24000L;

    private static boolean sees(CrewOrder w,PathfinderMob mob,IndustryPort p) {
        if (mob==w.hand || !mob.canUpdate() || mob.isInvisible() || w.hand.isInvisible()
                || mob.hasEffect(MobEffects.BLINDNESS) || !mob.isWithinRestriction(p.at)
                || !p.at.closerToCenterThan(mob.position(),6) || !mob.closerThan(w.hand,6)
                || !NpcSight.isFacing(mob,w.hand.getEyePosition()) || !NpcSight.isFacing(mob,p.at.getCenter())
                || !mob.hasLineOfSight(w.hand) || !NpcStoragePath.canReachFrom(w.level,mob,p.at,mob.getEyePosition())) return false;
        if (!(p.machine instanceof SimpleTieredMachine)) {
            if (!p.peers.isEmpty()) return false;
            for (long packed:p.locks) {
                var site=BlockPos.of(packed);
                if (!site.closerToCenterThan(mob.position(),6) || !NpcSight.isFacing(mob,site.getCenter())
                        || !NpcStoragePath.canReachFrom(w.level,mob,site,mob.getEyePosition())) return false;
            }
        }
        if (!(mob instanceof HandEntity)) {
            var consent=mob.getPersistentData().getCompound(Response.KEY);
            if (!consent.hasUUID("Team") || !w.band.commander.equals(consent.getUUID("Team"))
                    || !consent.hasUUID("Issuer") || !w.band.canManage(consent.getUUID("Issuer"))) return false;
        }
        return Response.willing(w.level,mob,w.band);
    }

    private static String guard(CrewOrder w,IndustryPort p,String id) {
        String definition=SignedProcess.definition(w,id);
        if (!definition.isEmpty()) return definition;
        return p.machine instanceof SimpleTieredMachine?MethodTrial.guard(w.level,id):"";
    }

    static void feed(CrewOrder w,IndustryPort p,CompoundTag lot) {
        if (w.job.contains("Trial") || !lot.hasUUID("Ticket") || !p.error.isEmpty()) return;
        var near=new ArrayList<PathfinderMob>(8);
        w.level.getEntities(EntityTypeTest.forClass(PathfinderMob.class),new AABB(p.at).inflate(6),
                m->m!=w.hand && (m instanceof HandEntity || m.getPersistentData().contains(Response.KEY)),near,8);
        if (near.isEmpty()) return;
        var pupils=new ListTag();
        for (var m:near) if (sees(w,m,p)) {
            var row=new CompoundTag();
            row.putUUID("Id",m.getUUID());
            pupils.add(row);
            if (pupils.size()>=3) break;
        }
        if (pupils.isEmpty()) return;
        String setup=SignedProcess.arrangement(w,p);
        String guard=guard(w,p,lot.getString("Recipe"));
        if (guard.isEmpty() || setup.isEmpty()) return;
        lot.put("Witnesses",pupils);
        lot.putString("ObservedSetup",setup);
        lot.putString("ObservedGuard",guard);
        lot.putUUID("Demonstrator",w.hand.getUUID());
    }

    static void collect(CrewOrder w,IndustryPort p,CompoundTag lot) {
        if (!lot.contains("Witnesses") || !lot.getBoolean("Sent") || !lot.getBoolean("Checked") || lot.getInt("Actual")<1
                || !lot.hasUUID("Demonstrator") || !w.hand.getUUID().equals(lot.getUUID("Demonstrator"))
                || w.now<lot.getLong("Started") || w.now-lot.getLong("Started")>6000
                || !p.error.isEmpty() || lot.getBoolean("BalanceConflict")) return;
        if (lot.contains("Ports")) {
            var receipt=CycleReceipt.read(p);
            if (!CycleReceipt.owns(lot,receipt) || !receipt.getBoolean("Done") || receipt.getBoolean("Mismatch")
                    || !p.matches(lot) || !FactoryReconcile.paid(lot,receipt)) return;
        }
        String recipe=lot.getString("Recipe");
        String setup=SignedProcess.arrangement(w,p);
        if (!setup.equals(lot.getString("ObservedSetup")) || !lot.getString("ObservedGuard").equals(guard(w,p,recipe))) return;
        var pupils=lot.getList("Witnesses",10);
        for (int i=0;i<Math.min(3,pupils.size());i++) {
            var who=pupils.getCompound(i);
            if (!who.hasUUID("Id") || !(w.level.getEntity(who.getUUID("Id")) instanceof PathfinderMob m) || !sees(w,m,p)) continue;
            var notes=m.getPersistentData().getList(NOTES,10);
            // A repeated sighting must not erase a first-hand result, including
            // a counterexample. A changed recipe or setup can be learned anew.
            if (notes.stream().map(CompoundTag.class::cast).anyMatch(old->
                    recipe.equals(old.getString("Recipe")) && setup.equals(old.getString("Layout"))
                    && lot.getString("ObservedGuard").equals(old.getString("Guard"))
                    && old.hasUUID("Team") && w.band.commander.equals(old.getUUID("Team"))
                    && w.now>=old.getLong("When") && w.now-old.getLong("When")<7*DAY
                    && (old.getBoolean("Verified") || old.getBoolean("Refuted")))) continue;
            notes.removeIf(t->recipe.equals(((CompoundTag)t).getString("Recipe")));
            while (notes.size()>=6) notes.remove(0);
            var row=new CompoundTag();
            row.putUUID("Team",w.band.commander);
            row.putUUID("Teacher",w.hand.getUUID());
            row.putString("Recipe",recipe);
            row.putString("Layout",setup);
            row.putString("Guard",lot.getString("ObservedGuard"));
            row.putString("World",w.level.dimension().location().toString());
            row.putLong("At",p.at.asLong());
            row.putLong("When",w.now);
            notes.add(row);
            m.getPersistentData().put(NOTES,notes);
            w.job.putString("Apprentice",m.getName().getString()+" 亲眼看过 "+recipe+" 的投料和实收，尚待自己验证");
        }
        lot.remove("Witnesses");
    }

    static boolean fresh(CompoundTag note,UUID team,long now) {
        long age=now-note.getLong("When");
        return team!=null && note.hasUUID("Team") && team.equals(note.getUUID("Team"))
                && note.contains("When",4) && age>=0 && age<7*DAY && !note.getBoolean("Refuted");
    }

    static double preference(CrewOrder w,IndustryPort p,String recipe) {
        if (!w.hand.getPersistentData().contains(NOTES) || !p.error.isEmpty() || !p.peers.isEmpty()) return 0;
        for (var tag:w.hand.getPersistentData().getList(NOTES,10)) {
            var row=(CompoundTag)tag;
            if (recipe.equals(row.getString("Recipe")) && fresh(row,w.band.commander,w.now)
                    && !row.getString("Guard").isEmpty() && row.getString("Guard").equals(guard(w,p,recipe))
                    && row.getString("Layout").equals(SignedProcess.arrangement(w,p)))
                return row.getBoolean("Verified")?-1.2:-.6;
        }
        return 0;
    }

    static void outcome(CrewOrder w,CompoundTag lot,TeachingEvidence.Cause result) {
        if (!lot.getBoolean("PeerTrial") || !w.hand.getPersistentData().contains(NOTES)) return;
        for (var tag:w.hand.getPersistentData().getList(NOTES,10)) {
            var row=(CompoundTag)tag;
            if (!row.getString("Recipe").equals(lot.getString("Recipe")) || !fresh(row,w.band.commander,w.now)
                    || !lot.hasUUID("PeerTeacher") || !row.hasUUID("Teacher") || !lot.getUUID("PeerTeacher").equals(row.getUUID("Teacher"))
                    || row.getLong("When")!=lot.getLong("PeerAt")) continue;
            if (result==TeachingEvidence.Cause.PASS && lot.getBoolean("Checked") && lot.getInt("Actual")>0) {
                row.putBoolean("Verified",true);
                w.job.putString("Apprentice","已亲手验证同伴示范 "+row.getString("Recipe"));
            } else if (result==TeachingEvidence.Cause.METHOD) row.putBoolean("Refuted",true);
        }
    }

    static void chosen(CrewOrder w,IndustryPort p,CompoundTag lot) {
        if (preference(w,p,lot.getString("Recipe"))>=0) return;
        for (var tag:w.hand.getPersistentData().getList(NOTES,10)) {
            var row=(CompoundTag)tag;
            if (!row.hasUUID("Teacher") || !row.getString("Recipe").equals(lot.getString("Recipe"))) continue;
            lot.putBoolean("PeerTrial",true);
            lot.putUUID("PeerTeacher",row.getUUID("Teacher"));
            lot.putLong("PeerAt",row.getLong("When"));
        }
    }

    // Only an already eligible volunteer receives a small advantage for having
    // seen this very station. No menu access or knowledge of its current state.
    static double support(PathfinderMob mob,CompoundTag job,BlockPos site,long now) {
        if (!mob.getPersistentData().contains(NOTES) || !job.hasUUID("Team")) return 0;
        for (var tag:mob.getPersistentData().getList(NOTES,10)) {
            var row=(CompoundTag)tag;
            if (fresh(row,job.getUUID("Team"),now) && site.asLong()==row.getLong("At")
                    && mob.level().dimension().location().toString().equals(row.getString("World"))) return -.5;
        }
        return 0;
    }
}
