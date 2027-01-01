package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

public final class BandData extends SavedData {
    public enum Profession { TRADER, FARMHAND, HAULER, WARDEN }
    public enum Order { WORK, FOLLOW, STAY, PATROL }
    public enum TradeTheme { FIELD, BOOK, GEAR, FOOD, ORE, ODD }
    public enum ChestMode { INTAKE, SORT_FOOD, SORT_ORE, SORT_GEAR, SORT_CROP, WARD }

    public static final class Member {
        public String name;
        public Profession profession;
        public TradeTheme theme;
        public Order personalOrder;
        UUID followPlayer;
        GlobalPos lastSeen, quarters;
        // Joining the team and becoming visible to ServerLevel's section queries
        // need not happen on the same tick. No reference is serialized or retained strongly.
        private java.lang.ref.WeakReference<HandEntity> joining;
        private long joinedAt;

        void joined(HandEntity worker) {
            joinedAt=worker.level().getGameTime();
            joining=new java.lang.ref.WeakReference<>(worker);
        }

        HandEntity newcomer(ServerLevel level,UUID id,UUID owner) {
            if (joining==null) return null;
            long age=level.getGameTime()-joinedAt;
            var hand=joining.get();
            if (age<0 || age>2 || hand==null || hand.isRemoved()) { joining=null; return null; }
            return hand.level()==level && hand.isAddedToLevel() && hand.isAlive() && id.equals(hand.getUUID())
                    && owner.equals(hand.commander()) && level.hasChunkAt(hand.blockPosition()) ? hand : null;
        }
        public int loyalty = 60;
        public long professionDay = -1, themeDay = -1;
        public Member(String name, Profession profession, TradeTheme theme) {
            this.name = name;
            this.profession = profession;
            this.theme = theme;
        }
    }

    public static final class Band {
        public UUID commander;
        public String name = "我的伙计";
        public final Set<UUID> playerMembers = new LinkedHashSet<>();
        final Set<UUID> administrators = new HashSet<>();
        public final Map<UUID, Member> hands = new LinkedHashMap<>();
        public final Map<GlobalPos, ChestMode> marks = new LinkedHashMap<>();
        final Map<GlobalPos,GlobalPos> partners = new HashMap<>();
        public GlobalPos strongbox, farmCenter;
        final CompoundTag workOrder = new CompoundTag();
        HandTerrain.Project project;
        public Order order = Order.WORK;
        boolean followCombat;
        public long lastPaidDay = -1;
        long lastReviewedDay = -1;
        public int missedDays;
        UUID pending, offerToken, inviter, inviteParty;
        boolean transfer;
        long until;
        public Band(UUID owner) { commander = owner; playerMembers.add(owner); }

        boolean isAdministrator(UUID player) {
            return playerMembers.contains(player) && administrators.contains(player);
        }

        boolean canManage(UUID player) {
            return commander.equals(player) || isAdministrator(player);
        }

        UUID offerIssuer() { return inviter == null ? commander : inviter; }

        void clearOffer() {
            pending = offerToken = inviter = inviteParty = null;
            transfer = false;
            until = 0;
        }

        public Order effectiveOrder(UUID id) {
            Member entry = hands.get(id);
            return entry != null && entry.personalOrder != null ? entry.personalOrder : order;
        }

        boolean hasFollowers() {
            return hands.keySet().stream().anyMatch(id -> effectiveOrder(id) == Order.FOLLOW);
        }

        void stopCombatWithoutFollowers() {
            if (followCombat && !hasFollowers()) followCombat = false;
        }

        UUID followTarget(UUID id) {
            Member member = hands.get(id);
            return member != null && member.followPlayer != null && canManage(member.followPlayer)
                    ? member.followPlayer : commander;
        }
    }

    private final Map<UUID,Band> teams = new LinkedHashMap<>();
    private final Map<UUID,Band> handIndex = new HashMap<>();
    private final Map<GlobalPos,Set<Band>> wardIndex = new HashMap<>();
    private final Map<Band,Set<GlobalPos>> bandWardKeys = new HashMap<>();

    public Collection<Band> wardAt(GlobalPos pos) {
        Set<Band> found=wardIndex.get(pos);
        return found==null ? List.of() : List.copyOf(found);
    }

    void refreshWards(Band band) {
        if (owned(band.commander)!=band) return;
        Set<GlobalPos> keys=new HashSet<>();
        band.marks.forEach((pos,mode)-> {
            if (mode==ChestMode.WARD) {
                keys.add(pos);
                GlobalPos other=band.partners.get(pos);
                if (other!=null) keys.add(other);
            }
        });
        Set<GlobalPos> old=bandWardKeys.getOrDefault(band,Set.of());
        for (GlobalPos key:old) if (!keys.contains(key)) {
            var teamsAt=wardIndex.get(key);
            teamsAt.remove(band);
            if (teamsAt.isEmpty()) wardIndex.remove(key);
        }
        for (GlobalPos key:keys) if (!old.contains(key))
            wardIndex.computeIfAbsent(key,k->new HashSet<>()).add(band);
        if (keys.isEmpty()) bandWardKeys.remove(band); else bandWardKeys.put(band,keys);
    }

    public static BandData get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(BandData::new, (tag, provider) -> BandData.load(tag)), "bandfolk_bands");
    }
    public Collection<Band> bands() { return Collections.unmodifiableCollection(teams.values()); }
    private long lastPayrollScan = Long.MIN_VALUE;

    boolean beginPayrollDay(long today) {
        if (today <= lastPayrollScan) return false;
        lastPayrollScan = today;
        return true;
    }

    public Band owned(UUID owner) { return teams.get(owner); }
    List<Band> manageable(UUID player) {
        List<Band> result = new ArrayList<>();
        Band own = owned(player);
        if (own != null) result.add(own);
        for (Band band : teams.values())
            if (band != own && band.isAdministrator(player)) result.add(band);
        return result;
    }

    Band managed(UUID player, UUID commander) {
        if (commander == null) return manageable(player).stream().findFirst().orElse(null);
        Band band = owned(commander);
        return band != null && band.canManage(player) ? band : null;
    }

    public Band forHand(UUID id) { return handIndex.get(id); }

    void remember(HandEntity hand, Member member) {
        var previous = member.lastSeen;
        var pos = hand.blockPosition();
        if (previous != null && previous.dimension().equals(hand.level().dimension())
                && (previous.pos().getX() >> 4) == (pos.getX() >> 4)
                && (previous.pos().getZ() >> 4) == (pos.getZ() >> 4)) return;
        member.lastSeen = GlobalPos.of(hand.level().dimension(), pos.immutable());
        setDirty();
    }
    void add(Band b) { teams.put(b.commander,b); b.hands.keySet().forEach(id->handIndex.put(id,b)); refreshWards(b); setDirty(); }
    void removeEmptyBand(Band b) {
        if (teams.get(b.commander)!=b || !b.hands.isEmpty() || b.playerMembers.size()!=1 || !b.playerMembers.contains(b.commander)) return;
        b.marks.clear(); refreshWards(b); teams.remove(b.commander); setDirty();
    }
    void addHand(Band b, UUID id, Member m) {
        b.hands.put(id,m); handIndex.put(id,b); setDirty();
    }
    void removeHand(Band b, UUID id) {
        b.hands.remove(id);
        b.stopCombatWithoutFollowers();
        handIndex.remove(id);
        setDirty();
    }
    boolean otherMember(UUID player, Band except) {
        return teams.values().stream().anyMatch(b -> b != except && !b.commander.equals(player) && b.playerMembers.contains(player));
    }
    boolean canTransfer(Band b, UUID next) {
        return !next.equals(b.commander) && b.playerMembers.contains(next) && owned(next)==null && !otherMember(b.commander,b);
    }
    void handOver(Band b, UUID next) {
        teams.remove(b.commander); b.commander=next; b.administrators.remove(next); teams.put(next,b); setDirty();
    }
    static <T extends Enum<T>> T value(Class<T> kind, String id, T fallback) {
        try { return Enum.valueOf(kind,id.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { return fallback; }
    }
    private static CompoundTag pos(GlobalPos p) {
        CompoundTag t=new CompoundTag();
        t.putString("Dim",p.dimension().location().toString());
        t.putLong("Pos",p.pos().asLong());
        return t;
    }
    private static GlobalPos readPos(CompoundTag tag) {
        var dim=ResourceLocation.tryParse(tag.getString("Dim"));
        return dim==null || !tag.contains("Pos",Tag.TAG_LONG) ? null :
                GlobalPos.of(ResourceKey.create(Registries.DIMENSION,dim),BlockPos.of(tag.getLong("Pos")));
    }
    @Override public CompoundTag save(CompoundTag root, HolderLookup.Provider provider) {
        ListTag list=new ListTag();
        for (Band b:teams.values()) {
            CompoundTag t=new CompoundTag();
            t.putUUID("Owner",b.commander); t.putString("Name",b.name); t.putString("Order",b.order.name());
            t.putBoolean("FollowCombat",b.followCombat);
            t.putLong("Day",b.lastPaidDay); t.putLong("Reviewed",b.lastReviewedDay); t.putInt("Missed",b.missedDays);
            if (!b.workOrder.isEmpty()) t.put("CrewOrder", b.workOrder.copy());
            if (b.strongbox!=null) t.put("Box",pos(b.strongbox));
            if (b.farmCenter!=null) t.put("Farm",pos(b.farmCenter));
            if (b.project != null) {
                var site = new CompoundTag();
                site.putString("Kind", b.project.kind.name());
                site.put("Start", pos(b.project.start));
                site.putLong("End", b.project.end.asLong());
                site.putInt("Cursor", b.project.cursor);
                site.putUUID("ProjectId", b.project.id);
                site.putBoolean("Fetching", b.project.fetching);
                if (b.project.requester != null) site.putUUID("Requester", b.project.requester);
                site.putLongArray("Finished", b.project.finishedCells());
                if (b.project.gather != null) site.put("Gather", b.project.gather.save());
                t.put("WorkSite", site);
            }
            if (b.pending!=null) {
                if (b.inviteParty != null) t.putUUID("InviteParty",b.inviteParty);
                t.putUUID("Pending",b.pending); if (b.offerToken!=null) t.putUUID("OfferToken",b.offerToken); t.putBoolean("Transfer",b.transfer); t.putLong("Until",b.until);
                if (b.inviter != null) t.putUUID("Inviter", b.inviter);
            }
            ListTag marks=new ListTag(), players=new ListTag(), hands=new ListTag(), administrators=new ListTag();
            b.playerMembers.forEach(id -> players.add(NbtUtils.createUUID(id)));
            b.administrators.forEach(id -> administrators.add(NbtUtils.createUUID(id)));
            t.put("Administrators", administrators);
            b.marks.forEach((p,mode) -> {
                CompoundTag entry=pos(p); entry.putString("Mode",mode.name()); marks.add(entry);
            });
            b.hands.forEach((id,m) -> {
                CompoundTag e=new CompoundTag(); e.putUUID("Id",id); e.putString("Name",m.name);
                e.putString("Profession",m.profession.name()); e.putString("Theme",m.theme.name());
                e.putInt("Loyalty",m.loyalty); e.putLong("ProfDay",m.professionDay); e.putLong("ThemeDay",m.themeDay);
                if (m.personalOrder!=null) e.putString("Personal",m.personalOrder.name());
                if (m.followPlayer != null) e.putUUID("FollowPlayer", m.followPlayer);
                if (m.lastSeen != null) e.put("LastSeen", pos(m.lastSeen));
                if (m.quarters != null) e.put("Quarters", pos(m.quarters));
                hands.add(e);
            });
            ListTag pairs=new ListTag();
            b.partners.forEach((p,partner) -> { CompoundTag e=pos(p); e.put("Partner",pos(partner)); pairs.add(e); });
            t.put("Pairs",pairs);
            t.put("Marks",marks); t.put("Players",players); t.put("Hands",hands); list.add(t);
        }
        root.put("Bands",list); return root;
    }
    CompoundTag save(HolderLookup.Provider provider) { return save(new CompoundTag(), provider); }
    CompoundTag save(CompoundTag root) { return save(root, NeoCivilCompat.REGISTRIES); }
    public static BandData load(CompoundTag root) {
        BandData data=new BandData();
        for (Tag raw:root.getList("Bands",Tag.TAG_COMPOUND)) {
            CompoundTag t=(CompoundTag)raw;
            if (!t.hasUUID("Owner")) continue;
            Band b=new Band(t.getUUID("Owner"));
            if (t.contains("Name")) b.name=t.getString("Name");
            b.order=value(Order.class,t.getString("Order"),Order.WORK);
            b.followCombat=t.getBoolean("FollowCombat");
            b.lastPaidDay=t.contains("Day")?t.getLong("Day"):-1; b.missedDays=t.getInt("Missed");
            b.lastReviewedDay=t.contains("Reviewed")?t.getLong("Reviewed"):b.lastPaidDay;
            b.workOrder.merge(t.getCompound("WorkOrder"));
            b.workOrder.merge(t.getCompound("CrewOrder"));
            if (b.workOrder.contains("Keep", Tag.TAG_LIST)) {
                var reserves = new CompoundTag();
                for (Tag rawRule : b.workOrder.getList("Keep", Tag.TAG_COMPOUND)) {
                    var rule = (CompoundTag) rawRule;
                    var item = rule.getCompound("Kind").copy();
                    item.putString("Box", rule.getString("Source"));
                    item.putInt("Min", Math.max(0, rule.getInt("Count")));
                    reserves.put("S" + (reserves.size() + 1), item);
                }
                b.workOrder.put("Keep", reserves);
            }
            b.strongbox=readPos(t.getCompound("Box")); b.farmCenter=readPos(t.getCompound("Farm"));
            if (t.contains("WorkSite", Tag.TAG_COMPOUND)) {
                var site = t.getCompound("WorkSite");
                var start = readPos(site.getCompound("Start"));
                var kind = value(HandTerrain.Kind.class, site.getString("Kind"), null);
                if (start != null && kind != null && site.contains("End", Tag.TAG_LONG)) {
                    var end = BlockPos.of(site.getLong("End"));
                    int cursor = site.getInt("Cursor");
                    var gathering = kind.gathering() ? GatherPlan.load(site.getCompound("Gather"), start.pos(), end,
                            kind == HandTerrain.Kind.MINE) : null;
                    if (HandTerrain.validSize(kind, start.pos(), end) && cursor >= 0 && (!kind.gathering() || gathering != null)) {
                        var project = new HandTerrain.Project(kind, start, end, cursor, gathering);
                        if (cursor < project.size()) {
                            if (site.hasUUID("Requester")) project.requester = site.getUUID("Requester");
                            if (gathering == null && site.hasUUID("ProjectId")) project.id = site.getUUID("ProjectId");
                            project.fetching = site.getBoolean("Fetching");
                            if (site.contains("Finished", Tag.TAG_LONG_ARRAY)) project.restoreFinishedCells(site.getLongArray("Finished"));
                            if (project.completed() < project.size()) b.project = project;
                        }
                    }
                }
            }
            if (t.hasUUID("Pending")) {
                b.inviteParty=t.hasUUID("InviteParty") ? t.getUUID("InviteParty") : null;
                b.pending=t.getUUID("Pending"); if (t.hasUUID("OfferToken")) b.offerToken=t.getUUID("OfferToken"); b.until=t.getLong("Until"); b.transfer=t.getBoolean("Transfer");
                if (t.hasUUID("Inviter")) b.inviter = t.getUUID("Inviter");
            }
            for (Tag e:t.getList("Players",Tag.TAG_INT_ARRAY)) b.playerMembers.add(NbtUtils.loadUUID(e));
            for (Tag entry : t.getList("Administrators", Tag.TAG_INT_ARRAY)) {
                UUID id = NbtUtils.loadUUID(entry);
                if (!id.equals(b.commander) && b.playerMembers.contains(id)) b.administrators.add(id);
            }
            for (Tag e:t.getList("Marks",Tag.TAG_COMPOUND)) {
                CompoundTag entry=(CompoundTag)e;
                GlobalPos p=readPos(entry); ChestMode mode=value(ChestMode.class,entry.getString("Mode"),null);
                if (p!=null && mode!=null) b.marks.put(p,mode);
            }
            for (Tag e:t.getList("Pairs",Tag.TAG_COMPOUND)) {
                CompoundTag entry=(CompoundTag)e;
                GlobalPos p=readPos(entry), partner=readPos(entry.getCompound("Partner"));
                if (p!=null && partner!=null) b.partners.put(p,partner);
            }
            for (Tag e:t.getList("Hands",Tag.TAG_COMPOUND)) {
                CompoundTag entry=(CompoundTag)e;
                if (!entry.hasUUID("Id")) continue;
                Member m=new Member(entry.getString("Name"),value(Profession.class,entry.getString("Profession"),Profession.HAULER),
                        value(TradeTheme.class,entry.getString("Theme"),TradeTheme.FIELD));
                m.loyalty=entry.getInt("Loyalty"); m.personalOrder=value(Order.class,entry.getString("Personal"),null);
                if (m.personalOrder == Order.FOLLOW && entry.hasUUID("FollowPlayer")) m.followPlayer = entry.getUUID("FollowPlayer");
                m.lastSeen=readPos(entry.getCompound("LastSeen"));
                m.quarters=readPos(entry.getCompound("Quarters"));
                m.professionDay=entry.contains("ProfDay")?entry.getLong("ProfDay"):-1;
                m.themeDay=entry.contains("ThemeDay")?entry.getLong("ThemeDay"):-1;
                b.hands.put(entry.getUUID("Id"),m);
            }
            b.stopCombatWithoutFollowers();
            data.add(b);
        }
        data.setDirty(false);
        return data;
    }
}
