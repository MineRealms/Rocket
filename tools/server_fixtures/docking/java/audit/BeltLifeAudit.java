package audit;

import cn.minerealms.ImmersiveAstra.belt.life.BeltActor;
import cn.minerealms.ImmersiveAstra.belt.life.BeltEncounters;
import cn.minerealms.ImmersiveAstra.belt.life.BeltSpecies;
import cn.minerealms.ImmersiveAstra.belt.salvage.MovingBase;
import cn.minerealms.ImmersiveAstra.belt.salvage.Salvage;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.UUID;

/** Dedicated-server-only probe. The persistent raid is confined to the eastern outpost. */
public final class BeltLifeAudit {
    private BeltLifeAudit() {}

    private static void check(boolean result, String text) {
        if (!result) throw new AssertionError("BELT_LIFE " + text);
        System.out.println("BELT_LIFE PASS " + text);
    }

    public static void run(ServerLevel belt, ServerPlayer owner, ServerPlayer guest) throws Exception {
        var rock = BeltField.rock(belt.getSeed(), 1, 0);
        var center = new BlockPos(rock.x(), rock.y(), rock.z());
        var entrance = center.south(rock.range());
        var sight = new AABB(center).inflate(35, 24, 114);
        var origin = owner.position();
        var other = guest.position();
        for (int x=-1; x<=1; x++) for (int z=-1; z<=7; z++) belt.getChunkAt(center.offset(x*16,0,z*16));
        check(rock.site() == BeltField.RAIDERS && belt.players().containsAll(java.util.List.of(owner,guest)),
                "two players at a registered pirate encounter");
        check(belt.getEntitiesOfClass(BeltActor.class,sight).isEmpty(), "new outpost has no pre-spawned actors");
        try {
            owner.setPos(Vec3.atBottomCenterOf(center.south(3)));
            guest.setPos(Vec3.atBottomCenterOf(entrance.offset(0,2,18)));
            BeltEncounters.activate(owner,rock);
            BeltEncounters.activate(guest,rock);
            check(belt.getEntitiesOfClass(MovingBase.class,sight).isEmpty(),
                    "occupied approach corridor prevents skiff admission");
            var actors = belt.getEntitiesOfClass(BeltActor.class,sight);
            check(actors.size()==3, "two simultaneous triggers share two boarders and a porter");
            var ids = new HashSet<UUID>();
            UUID encounter = null;
            for (var a : actors) {
                CompoundTag nbt = new CompoundTag();
                check(a.save(nbt) && nbt.hasUUID("ExpeditionSite"), "entity persists its encounter " + a.getType());
                encounter = nbt.getUUID("ExpeditionSite");
                var restored = EntityType.loadEntityRecursive(nbt, belt, entity -> entity);
                check(restored instanceof BeltActor && restored.getUUID().equals(a.getUUID()) && ids.add(a.getUUID()),
                        "unique actor survives NBT roundtrip");
            }
            guest.setPos(Vec3.atBottomCenterOf(entrance.offset(-7,1,2)));
            BeltEncounters.activate(owner,rock);
            BeltEncounters.activate(guest,rock);
            var hulls = belt.getEntitiesOfClass(MovingBase.class,sight);
            check(hulls.size()==1 && hulls.get(0).getUUID().equals(encounter),
                    "corridor clear admits a single physical skiff for both players");
            var hull = hulls.get(0);
            for (int i=0; i<115; i++) hull.tick();
            var arrival = Salvage.skiffPosition(belt,encounter);
            check(arrival != null && arrival.distanceToSqr(Vec3.atBottomCenterOf(entrance.offset(0,2,7))) < .01,
                    "skiff approaches the outer pier without overwriting blocks");
            BeltEncounters.activate(guest,rock);
            actors = belt.getEntitiesOfClass(BeltActor.class,sight);
            check(actors.size()==4 && actors.stream().anyMatch(a ->
                    BuiltInRegistries.ENTITY_TYPE.getKey(a.getType()).getPath().equals("skiff_pilot")
                            && arrival.distanceToSqr(a.position()) < 4), "pilot boards the real skiff");
            var porter = actors.stream().filter(a -> BuiltInRegistries.ENTITY_TYPE
                    .getKey(a.getType()).getPath().equals("salvage_porter")).findFirst().orElseThrow();
            var ai = BeltActor.class.getDeclaredMethod("customServerAiStep");
            ai.setAccessible(true);
            check(!Salvage.recordDelivered(belt,encounter), "skiff starts without a free survey record");
            for (int step=0; step<850 && !Salvage.recordDelivered(belt,encounter); step++) {
                porter.tickCount = 1 + step;
                ai.invoke(porter);
                porter.move(net.minecraft.world.entity.MoverType.SELF,porter.getDeltaMovement());
            }
            check(Salvage.recordDelivered(belt,encounter), "porter crossed the real passage and loaded skiff " + porter.position());
            var porterData = new CompoundTag();
            porter.save(porterData);
            check(!porterData.getBoolean("Haul"), "porter no longer owns the transferred record");
            var pilot = actors.stream().filter(a -> !ids.contains(a.getUUID())).findFirst().orElseThrow();
            pilot.discard();
            BeltEncounters.activate(guest,rock);
            check(belt.getEntitiesOfClass(BeltActor.class,sight).size()==3
                    && belt.getEntitiesOfClass(MovingBase.class,sight).size()==1,
                    "removed pilot and claimed ship cannot be farmed by repeated activation");
            var actor = actors.stream().filter(a -> !a.isRemoved()).findFirst().orElseThrow();
            BeltEncounters.pacify(belt,rock);
            actor.tickCount = 1;
            ai.invoke(actor);
            var posture = BeltActor.class.getSuperclass().getDeclaredMethod("posture");
            posture.setAccessible(true);
            check(((int)posture.invoke(actor))==3, "repair switches the existing actor to safe posture");
            check(BeltSpecies.values().length == 7, "seven expedition roles");
        } finally {
            for (var a : belt.getEntitiesOfClass(BeltActor.class,sight)) a.discard();
            owner.setPos(origin);
            guest.setPos(other);
        }
    }
}
