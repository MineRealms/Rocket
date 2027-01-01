package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeMerchant;
import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeSecurity;
import cn.minerealms.ImmersiveAstra.storage.NpcFood;
import cn.minerealms.ImmersiveAstra.storage.ResidentPose;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.trading.Merchant;

/** Personal history only. No target selection, shared inventories or changes to trade prices. */
record ResidentSocial(PathfinderMob self) {
    private static final String KEY = "AstraResidentSocial";
    private static final int LIMIT = 16;

    CompoundTag book() {
        var data = self.getPersistentData();
        if (!data.contains(KEY, Tag.TAG_COMPOUND)) data.put(KEY, new CompoundTag());
        return data.getCompound(KEY);
    }

    int bond(UUID peer) {
        return book().getCompound("Bonds").getCompound(peer.toString()).getInt("Trust");
    }

    private void record(LivingEntity other, String event, int change) {
        var data = book();
        if (!data.contains("Bonds", Tag.TAG_COMPOUND)) data.put("Bonds", new CompoundTag());
        var bonds = data.getCompound("Bonds");
        String id = other.getStringUUID();
        if (!bonds.contains(id) && bonds.size() >= LIMIT)
            bonds.getAllKeys().stream().min(Comparator.comparingLong(key -> bonds.getCompound(key).getLong("Time")))
                    .ifPresent(bonds::remove);
        var entry = bonds.getCompound(id);
        entry.putInt("Trust", Math.clamp(entry.getInt("Trust") + change, -10, 10));
        entry.putString("Event", event);
        entry.putString("Name", ResidentTalk.name(other, ""));
        entry.putLong("Time", self.level().getGameTime());
        bonds.put(id, entry);
    }

    private boolean companion(PathfinderMob peer) {
        if (peer == self || !peer.isAlive() || peer.isSleeping() || peer.isNoAi() || peer.level() != self.level()) return false;
        if (ExchangeSecurity.staff(self) || ExchangeSecurity.staff(peer))
            return ExchangeSecurity.staff(self) && ExchangeSecurity.staff(peer);
        if (self instanceof ExchangeMerchant || peer instanceof ExchangeMerchant)
            return self instanceof ExchangeMerchant && peer instanceof ExchangeMerchant;
        var a = ResidentBehavior.of(self);
        var b = ResidentBehavior.of(peer);
        return a != null && b != null && a.active() && b.active() && a.sameGroup(b);
    }

    void offended(ServerLevel level, LivingEntity attacker) {
        if (attacker == self || attacker.isSpectator() || attacker.level() != level) return;
        record(attacker, "Hit", -5);
        ResidentTalk.saw(this, self, attacker);
        long now = level.getGameTime();
        if (book().getLong("WitnessAfter") > now) return;
        book().putLong("WitnessAfter", now + 20);
        for (var peer : level.getEntitiesOfClass(PathfinderMob.class, self.getBoundingBox().inflate(10),
                other -> other != attacker && companion(other) && other.hasLineOfSight(self) && other.hasLineOfSight(attacker))) {
            var witness = new ResidentSocial(peer);
            witness.record(attacker, "Witness", -2);
            ResidentTalk.saw(witness, self, attacker);
        }
    }

    void loss(ServerLevel level) {
        for (var peer : level.getEntitiesOfClass(PathfinderMob.class, self.getBoundingBox().inflate(10),
                other -> companion(other) && other.hasLineOfSight(self))) {
            var memory = new ResidentSocial(peer);
            if (memory.bond(self.getUUID()) <= 0) continue;
            memory.record(self, "Loss", 0);
            memory.book().putLong("GriefUntil", level.getGameTime() + 2400);
            ResidentPose.mourn(peer);
        }
    }

    void traded(ServerPlayer customer) {
        record(customer, "Trade", 1);
    }

    void aidedBy(PathfinderMob medic) {
        record(medic, "Aid", 3);
        new ResidentSocial(medic).record(self, "Treated", 1);
        ResidentPose.treated(medic,self);
    }

    private boolean available(long now) {
        if (!self.isAlive() || self.isSleeping() || self.isNoAi() || self.getTarget() != null || self.isPassenger()
                || self.isBaby() || self.hurtTime > 0 || self.getHealth() < self.getMaxHealth() * .75f
                || self instanceof Merchant merchant && merchant.getTradingPlayer() != null) return false;
        var mind = ResidentBehavior.of(self);
        return (mind == null || mind.free()) && now >= book().getLong("TalkAfter");
    }

    void idle(ServerLevel level) {
        idle(level, Math.floorMod(level.getDayTime(), 24000L));
    }

    void idle(ServerLevel level, long time) {
        long now = level.getGameTime();
        if (time >= 12500 && time < 23500 || !available(now)) return;
        boolean meal = time < 1500 || time >= 23500 || time >= 5200 && time < 6800 || time >= 11300;
        if (!meal && time < 9700 && book().getLong("GriefUntil") <= now) return;
        var peer = level.getEntitiesOfClass(PathfinderMob.class, self.getBoundingBox().inflate(3),
                        other -> self.distanceToSqr(other) <= 9 && companion(other))
                .stream().filter(other -> bond(other.getUUID()) >= 0 && self.hasLineOfSight(other))
                .map(ResidentSocial::new)
                .filter(other -> other.available(now) && other.bond(self.getUUID()) >= 0)
                .min(Comparator.comparingDouble(other -> self.distanceToSqr(other.self)
                        - .5 * bond(other.self.getUUID())
                        - cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.partner(self,other.self.getUUID()))).orElse(null);
        if (peer == null) return;
        cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.consult(self,peer.self);
        cn.minerealms.ImmersiveAstra.storage.NpcLifeMap.consult(peer.self,self);
        greet(peer, now);
        peer.greet(this, now);
        if (meal && !share(peer)) peer.share(this);
    }

    private void greet(ResidentSocial peer, long now) {
        var data = book();
        boolean grieving = data.getLong("GriefUntil") > now;
        if (grieving) data.putLong("GriefUntil", Math.max(now, data.getLong("GriefUntil") - 400));
        data.putLong("TalkAfter", now + 400);
        record(peer.self, grieving ? "Comfort" : "Chat", 1);
        if (grieving) ResidentPose.comforted(self);
        self.getLookControl().setLookAt(peer.self, 30, 30);
        ResidentTalk.tell(this, peer);
    }

    private boolean share(ResidentSocial peer) {
        var donor = ResidentBehavior.of(self);
        var guest = ResidentBehavior.of(peer.self);
        if (donor == null || guest == null || !donor.canShareFood() || !guest.canShareFood()
                || !donor.sameGroup(guest) || bond(peer.self.getUUID()) < 3) return false;
        var bag = donor.inventory();
        var other = guest.inventory();
        if (NpcFood.count(bag, self) < 6 || NpcFood.count(other, peer.self) >= 3) return false;
        int slot = NpcFood.choose(bag, peer.self);
        if (slot < 0 || !NpcFood.eligible(bag.getItem(slot), self) || !NpcFood.transferOne(bag, slot, other)) return false;
        peer.record(self, "Meal", 1);
        return true;
    }
}
