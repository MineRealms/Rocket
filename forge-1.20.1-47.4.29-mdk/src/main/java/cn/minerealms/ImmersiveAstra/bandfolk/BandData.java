package cn.minerealms.ImmersiveAstra.bandfolk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
        public final Map<UUID, Member> hands = new LinkedHashMap<>();
        public final Map<GlobalPos, ChestMode> marks = new LinkedHashMap<>();
        final Map<GlobalPos,GlobalPos> partners = new HashMap<>();
        public GlobalPos strongbox, farmCenter;
        public Order order = Order.WORK;
        public long lastPaidDay = -1;
        long lastReviewedDay = -1;
        public int missedDays;
        UUID pending, offerToken;
        UUID inviteParty;
        boolean transfer;
        long until;
        public Band(UUID owner) { commander = owner; playerMembers.add(owner); }

        public Order effectiveOrder(UUID id) {
            Member entry = hands.get(id);
            return entry != null && entry.personalOrder != null ? entry.personalOrder : order;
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
        return level.getServer().overworld().getDataStorage().computeIfAbsent(BandData::load, BandData::new, "bandfolk_bands");
    }
    public Collection<Band> bands() { return Collections.unmodifiableCollection(teams.values()); }
    private long lastPayrollScan = Long.MIN_VALUE;

    boolean beginPayrollDay(long today) {
        if (today <= lastPayrollScan) return false;
        lastPayrollScan = today;
        return true;
    }

    public Band owned(UUID owner) { return teams.get(owner); }
    public Band forHand(UUID id) { return handIndex.get(id); }
    void add(Band b) { teams.put(b.commander,b); b.hands.keySet().forEach(id->handIndex.put(id,b)); refreshWards(b); setDirty(); }
    void removeEmptyBand(Band b) {
        if (teams.get(b.commander)!=b || !b.hands.isEmpty() || b.playerMembers.size()!=1 || !b.playerMembers.contains(b.commander)) return;
        b.marks.clear(); refreshWards(b); teams.remove(b.commander); setDirty();
    }
    void addHand(Band b, UUID id, Member m) {
        b.hands.put(id,m); handIndex.put(id,b); setDirty();
    }
    void removeHand(Band b, UUID id) { b.hands.remove(id); handIndex.remove(id); setDirty(); }
    boolean otherMember(UUID player, Band except) {
        return teams.values().stream().anyMatch(b -> b != except && !b.commander.equals(player) && b.playerMembers.contains(player));
    }
    boolean canTransfer(Band b, UUID next) {
        return !next.equals(b.commander) && b.playerMembers.contains(next) && owned(next)==null && !otherMember(b.commander,b);
    }
    void handOver(Band b, UUID next) {
        teams.remove(b.commander); b.commander=next; teams.put(next,b); setDirty();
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
    @Override public CompoundTag save(CompoundTag root) {
        ListTag list=new ListTag();
        for (Band b:teams.values()) {
            CompoundTag t=new CompoundTag();
            t.putUUID("Owner",b.commander); t.putString("Name",b.name); t.putString("Order",b.order.name());
            t.putLong("Day",b.lastPaidDay); t.putLong("Reviewed",b.lastReviewedDay); t.putInt("Missed",b.missedDays);
            if (b.strongbox!=null) t.put("Box",pos(b.strongbox));
            if (b.farmCenter!=null) t.put("Farm",pos(b.farmCenter));
            if (b.pending!=null) {
                if (b.inviteParty != null) t.putUUID("InviteParty",b.inviteParty);
                t.putUUID("Pending",b.pending); if (b.offerToken!=null) t.putUUID("OfferToken",b.offerToken); t.putBoolean("Transfer",b.transfer); t.putLong("Until",b.until);
            }
            ListTag marks=new ListTag(), players=new ListTag(), hands=new ListTag();
            b.playerMembers.forEach(id -> players.add(NbtUtils.createUUID(id)));
            b.marks.forEach((p,mode) -> {
                CompoundTag entry=pos(p); entry.putString("Mode",mode.name()); marks.add(entry);
            });
            b.hands.forEach((id,m) -> {
                CompoundTag e=new CompoundTag(); e.putUUID("Id",id); e.putString("Name",m.name);
                e.putString("Profession",m.profession.name()); e.putString("Theme",m.theme.name());
                e.putInt("Loyalty",m.loyalty); e.putLong("ProfDay",m.professionDay); e.putLong("ThemeDay",m.themeDay);
                if (m.personalOrder!=null) e.putString("Personal",m.personalOrder.name());
                hands.add(e);
            });
            ListTag pairs=new ListTag();
            b.partners.forEach((p,partner) -> { CompoundTag e=pos(p); e.put("Partner",pos(partner)); pairs.add(e); });
            t.put("Pairs",pairs);
            t.put("Marks",marks); t.put("Players",players); t.put("Hands",hands); list.add(t);
        }
        root.put("Bands",list); return root;
    }
    public static BandData load(CompoundTag root) {
        BandData data=new BandData();
        for (Tag raw:root.getList("Bands",Tag.TAG_COMPOUND)) {
            CompoundTag t=(CompoundTag)raw;
            if (!t.hasUUID("Owner")) continue;
            Band b=new Band(t.getUUID("Owner"));
            if (t.contains("Name")) b.name=t.getString("Name");
            b.order=value(Order.class,t.getString("Order"),Order.WORK);
            b.lastPaidDay=t.contains("Day")?t.getLong("Day"):-1; b.missedDays=t.getInt("Missed");
            b.lastReviewedDay=t.contains("Reviewed")?t.getLong("Reviewed"):b.lastPaidDay;
            b.strongbox=readPos(t.getCompound("Box")); b.farmCenter=readPos(t.getCompound("Farm"));
            if (t.hasUUID("Pending")) {
                b.inviteParty=t.hasUUID("InviteParty") ? t.getUUID("InviteParty") : null;
                b.pending=t.getUUID("Pending"); if (t.hasUUID("OfferToken")) b.offerToken=t.getUUID("OfferToken"); b.until=t.getLong("Until"); b.transfer=t.getBoolean("Transfer");
            }
            for (Tag e:t.getList("Players",Tag.TAG_INT_ARRAY)) b.playerMembers.add(NbtUtils.loadUUID(e));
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
                m.professionDay=entry.contains("ProfDay")?entry.getLong("ProfDay"):-1;
                m.themeDay=entry.contains("ThemeDay")?entry.getLong("ThemeDay"):-1;
                b.hands.put(entry.getUUID("Id"),m);
            }
            data.add(b);
        }
        data.setDirty(false);
        return data;
    }
}
