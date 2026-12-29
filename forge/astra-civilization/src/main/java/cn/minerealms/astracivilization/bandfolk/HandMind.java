package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcSocial;
import net.minecraft.world.entity.LivingEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/**
 * Local, bounded experience. Can rank existing options but cannot grant authority,
 * reserve stock, discover inventory or mutate a world. Times are server game ticks.
 */
final class HandMind {
    enum Skill {
        MINE("采矿"), FELL("伐木"), DELIVER("运输"), AID("救助"), FACTORY("工厂"), MOON("月勤");
        final String label;
        Skill(String label) { this.label = label; }
    }

    static final String KEY = "BandfolkMind";
    private final HandEntity self;

    final WorkLessons lessons;
    final NpcSocial social;

    HandMind(HandEntity self) {
        this.self = self;
        lessons = new WorkLessons(self);
        social = new NpcSocial(self, this::data, lessons);
        social.membership(() -> self.commander()!=null ? "Crew/"+self.commander()
                : self.homeVillage()!=null && !self.wasHired() ? "Town/"+self.homeVillage() : "",true);
        social.culture(()->"EARTH","CIVILIAN");
        social.profession(()->self.profession().name());
        social.market(visitor -> visitor instanceof HandEntity other && self.commander()==null && other.commander()==null
                && !self.wasHired() && !other.wasHired() && !sameCommunity(other)
                && self.level() instanceof ServerLevel level && other.atLeisure(level)
                && other.cityGuardPost()==null && other.profession()!=BandData.Profession.WARDEN
                ? other.mind.social : null);
        social.life.supplies(() -> self.commander() == null ? self.getInventory() : self.provisions, false);
        social.life.hunger(() -> self.commander() == null ? -1 : self.hunger(),
                amount -> self.setHunger(self.hunger() - amount));
    }

    private CompoundTag data() {
        var root = self.getPersistentData();
        if (!root.contains(KEY, Tag.TAG_COMPOUND)) {
            var mind = new CompoundTag();
            // UUID is assigned by the engine and is restored before the first decision.
            long seed = self.getUUID().getLeastSignificantBits() ^ self.getUUID().getMostSignificantBits();
            var random = new java.util.Random(seed);
            mind.putInt("Curiosity", random.nextInt(101));
            mind.putInt("Caution", random.nextInt(101));
            mind.putInt("Care", random.nextInt(101));
            mind.put("Bonds", new CompoundTag());
            mind.put("Recent", new ListTag());
            mind.put("Milestones", new ListTag());
            root.put(KEY, mind);
        }
        return root.getCompound(KEY);
    }

    private long now() { return self.level().getGameTime(); }

    int stress() {
        var d = data();
        long elapsed = Math.max(0, now() - d.getLong("Changed"));
        return (int)Math.max(0, d.getInt("Stress") - elapsed / 1200);
    }

    int practice(Skill skill) { return data().getInt(skill.name()); }

    // A lasting but reversible effect. Repeated damage or a crowd of casualties in
    // the same fight counts as one lesson. Ordinary elapsed time only eases stress.
    int learnedCaution() { return data().getInt("LearnedCaution"); }

    private void dangerLesson() {
        var d = data();
        if (d.contains("LessonAt") && now() - d.getLong("LessonAt") < 1200) return;
        d.putLong("LessonAt", now());
        d.putInt("LearnedCaution", Math.min(20, learnedCaution() + 5));
        d.putInt("SafeJobs", 0);
    }

    private void experience(String event, int pressure, UUID other, BlockPos place, boolean important) {
        var d = data();
        d.putInt("Stress", Mth.clamp(stress() + pressure, 0, 100));
        d.putLong("Changed", now());
        var entry = new CompoundTag();
        entry.putString("What", event);
        entry.putLong("When", now());
        entry.putString("World", self.level().dimension().location().toString());
        entry.putLong("At", place.asLong());
        entry.putUUID("Source", self.getUUID());
        if (other != null) entry.putUUID("Other", other);
        remember(d.getList("Recent", Tag.TAG_COMPOUND), entry, 12);
        if (important) remember(d.getList("Milestones", Tag.TAG_COMPOUND), entry.copy(), 6);
    }

    private static void remember(ListTag list, CompoundTag entry, int limit) {
        while (list.size() >= limit) list.remove(0);
        list.add(entry);
    }

    void success(Skill skill, BlockPos pos) {
        int n = Math.min(1000, practice(skill) + 1);
        var d = data();
        d.putInt(skill.name(), n);
        social.practiced(skill.name(),true);
        if (skill==Skill.DELIVER || skill==Skill.MINE || skill==Skill.FELL || skill==Skill.AID)
            cn.minerealms.astracivilization.storage.NpcDeliberation.outcome(self,skill.name(),true,120);
        social.review();
        if (pos!=null && self.level() instanceof ServerLevel world && pos.distSqr(self.blockPosition())<=16
                && (skill!=Skill.MOON || Response.safe(world,self.blockPosition(),self) || CrewSpace.air(self)>=40))
            social.safePassage(pos);
        if (learnedCaution() > 0 && (skill == Skill.MINE || skill == Skill.FELL || skill == Skill.DELIVER)
                && now() - d.getLong("LessonAt") >= 1200) {
            int completed = d.getInt("SafeJobs") + 1;
            if (completed >= 5) d.putInt("LearnedCaution", learnedCaution() - 1);
            d.putInt("SafeJobs", completed % 5);
        }
        experience("完成" + skill.label, -2, null, pos, n == 1 || n == 20 || n == 100);
    }

    void hurt(UUID attacker) {
        var d = data();
        if (self.getHealth() < self.getMaxHealth() * .4) dangerLesson();
        if (d.contains("HurtAt") && now() - d.getLong("HurtAt") < 40) return;
        d.putLong("HurtAt", now());
        experience("受伤", 12, attacker, self.blockPosition(), self.getHealth() < self.getMaxHealth() * .4);
    }

    int bond(UUID other) {
        return self.getPersistentData().contains(KEY) ? social.bond(other) : 0;
    }

    boolean sameCommunity(HandEntity peer) {
        if (self.commander() != null) return self.commander().equals(peer.commander());
        return peer.commander() == null && !self.wasHired() && !peer.wasHired()
                && self.homeVillage() != null && self.homeVillage().equals(peer.homeVillage());
    }

    void idle(ServerLevel level) {
        if (self.tickCount < 80 || !cn.minerealms.astracivilization.storage.NpcLifeMap.visitDue(self,40) || !self.atLeisure(level)) return;
        social.life.duty(self.cityGuardPost() != null || self.profession() == BandData.Profession.WARDEN);
        social.idle(level, HandEntity.class,
                peer -> sameCommunity(peer) && peer.atLeisure(level) ? peer.mind.social : null);
    }

    void attacked(LivingEntity attacker) {
        if (attacker == self || self.isAlliedTo(attacker) || !(self.level() instanceof ServerLevel level)) return;
        if (social.offended(attacker, false)) {
            social.witnesses(level, HandEntity.class, attacker,
                    peer -> sameCommunity(peer) ? peer.mind.social : null);
        }
    }

    void helped(HandEntity patient) {
        success(Skill.AID, patient.blockPosition());
        social.helped(patient.mind.social);
        patient.mind.experience("得到同伴救助", -12, self.getUUID(), patient.blockPosition(), true);
    }

    void receipt(HandEntity partner, boolean delivered) {
        social.receipt(partner.mind.social, delivered);
        experience(delivered ? "同伴守约" : "协作未交付", delivered ? -3 : 3, partner.getUUID(), self.blockPosition(), false);
    }

    void sawStock(UUID manager, BlockPos pos) {
        experience("亲眼核对收纳箱", 0, manager, pos, false);
    }

    void mourn() {
        var deceased = self;
        if (!(self.level() instanceof ServerLevel level)) return;
        for (var friend : level.getEntitiesOfClass(HandEntity.class, deceased.getBoundingBox().inflate(12),
                h -> h != deceased && h.isAlive() && !h.isSleeping() && h.mind.bond(deceased.getUUID()) > 0
                        && h.hasLineOfSight(deceased))) {
            friend.mind.social.mourn(deceased);
            friend.mind.dangerLesson();
            friend.mind.experience("目睹同伴死亡", 22, deceased.getUUID(), deceased.blockPosition(), true);
        }
    }

    // Health always sorts first. Relationships can only break equal-health ties over short distances.
    double aidCost(HandEntity patient) {
        return self.distanceTo(patient) + social.careCost(patient);
    }

    double assignmentCost(Skill skill) {
        double own=switch(skill) {
            case DELIVER -> lessons.colleague(self.getUUID(),WorkLessons.Job.HAUL);
            case FACTORY -> lessons.colleague(self.getUUID(),WorkLessons.Job.MAKE);
            default -> 0;
        };
        double learned = skill==Skill.AID && social.medical() || skill==Skill.DELIVER && social.logistics() ? .6 : 0;
        return stress() * .04 - Math.min(6, practice(skill) * .4) + own * .3 - social.mood() * .025 - learned - social.workPreference(skill.name())
                // Fieldwork is ranked here. Collaborative supply and production already
                // include the emotional cost of the actual task in CrewBrain.
                + (skill==Skill.MINE || skill==Skill.FELL ? social.emotionalCost(skill.name()) : 0)
                - social.disposition(skill.name())
                - cn.minerealms.astracivilization.storage.NpcDeliberation.familiarity(self,skill.name());
    }

    int duration(Skill skill, int base) {
        return (int)Math.ceil(base * (1.0 - Math.min(15, practice(skill)) * .01));
    }

    void blocked(BlockPos pos) {
        var d = data();
        if (d.contains("Blocked") && pos.asLong() == d.getLong("Blocked") && now() - d.getLong("FailedAt") < 100
                && d.getString("FailedWorld").equals(self.level().dimension().location().toString())) return;
        d.putLong("Blocked", pos.asLong());
        d.putString("FailedWorld", self.level().dimension().location().toString());
        d.putLong("FailedAt", now());
        experience("路线受阻", 3, null, pos, false);
    }

    // Only compare already surveyed positions. No inventory reads, path searches or chunk loads.
    double cost(GatherPlan.Target t, boolean mining) {
        var d = data();
        var grade = mining ? GatherPlan.grade(t.block().defaultBlockState()) : null;
        int value = grade == null ? t.height() - 1 : grade.ordinal();
        double caution = (d.getInt("Caution") + learnedCaution()) / 100.0;
        double curiosity = d.getInt("Curiosity") / 100.0;
        double distance = Math.sqrt(t.pos().distSqr(self.blockPosition()));
        double extra = Math.abs(t.pos().getY() - self.getBlockY()) * caution;
        if (d.contains("Blocked") && d.getString("FailedWorld").equals(self.level().dimension().location().toString())
                && d.getLong("Blocked") == t.pos().asLong())
            extra += 18 * Math.max(0, 1 - (now() - d.getLong("FailedAt")) / 1200.0);
        return distance + extra + social.routeRisk(t.pos(), mining?"采矿":"伐木") + value * (1.5 + caution + stress() / 50.0 - 4 * curiosity + social.risk());
    }

    void chose(GatherPlan.Target target, boolean mine, int compared) {
        if (self.commander() == null) return;
        var d = data();
        d.putString("LastChoice", (mine ? "采矿" : "伐木") + "，比较 " + compared + " 个目标后选择 "
                + target.pos().toShortString() + "，" + (mine ? "考虑距离、高差、矿物稀有度" : "考虑距离、高差、树高")
                + (stress() > 0 ? "和当前压力" : ""));
        d.putUUID("ChoiceTeam", self.commander());
    }

    String report() {
        var d = data();
        var text = new StringBuilder(self.getName().getString());
        text.append("  好奇 ").append(d.getInt("Curiosity")).append("  谨慎 ").append(d.getInt("Caution"))
                .append(" + 阅历 ").append(learnedCaution()).append("  关怀 ").append(d.getInt("Care"))
                .append("  压力 ").append(stress()).append("/100");
        text.append("\n").append(social.report());
        text.append("\n实绩");
        for (Skill skill : Skill.values()) text.append("  ").append(skill.label).append(" ").append(practice(skill));
        if (d.hasUUID("ChoiceTeam") && d.getUUID("ChoiceTeam").equals(self.commander()))
            text.append("\n上次选点  ").append(d.getString("LastChoice"));
        var events = d.getList("Recent", Tag.TAG_COMPOUND);
        for (int i = events.size() - 1; i >= Math.max(0, events.size()-3); i--) {
            var e = events.getCompound(i);
            text.append("\n").append(Math.max(0, now()-e.getLong("When"))/20).append(" 秒前  ").append(e.getString("What"));
        }
        return text.append(lessons.report()).toString();
    }
}
