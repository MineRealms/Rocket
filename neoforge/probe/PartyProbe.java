package test;

import cn.minerealms.ImmersiveAstra.station.StationService;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Uses the real FTB manager when present on the isolated test server. Main also runs without FTB. */
public final class PartyProbe {
    private static final String STATION = "cn.minerealms.ImmersiveAstra.station.";
    private static final String FTB = "dev.ftb.mods.ftbteams.api.";

    private PartyProbe() {}

    public static void main(String[] args) throws Exception {
        verify(UUID.randomUUID(),UUID.randomUUID());
        System.out.println("ASTRA_PARTY_LOCAL_OK independent grants, same names, unavailable team freezes management");
    }

    public static void run(ServerPlayer captain, ServerPlayer member) throws Exception {
        UUID leaderId = captain.getUUID(), memberId = member.getUUID();
        verify(leaderId,memberId);
        Class<?> api;
        try {
            api = Class.forName(FTB + "FTBTeamsAPI");
        } catch (ClassNotFoundException absent) {
            System.out.println("ASTRA_PARTY_LOCAL_OK FTB Teams absent");
            return;
        }
        var apiMethod = api.getMethod("api");
        Object access = apiMethod.invoke(null);
        Class<?> apiType = apiMethod.getReturnType();
        check(Boolean.TRUE.equals(apiType.getMethod("isManagerLoaded").invoke(access)),"FTB server manager");
        Object manager = apiType.getMethod("getManager").invoke(access);
        var register = manager.getClass().getMethod("playerLoggedIn",ServerPlayer.class,UUID.class,String.class);
        register.invoke(manager,captain,leaderId,captain.getGameProfile().getName());
        register.invoke(manager,member,memberId,member.getGameProfile().getName());
        Object team = manager.getClass().getMethod("createParty",ServerPlayer.class,String.class)
                .invoke(manager,captain,"Astra Party Probe");
        Class<?> party = team.getClass();
        UUID partyId = (UUID) Class.forName(FTB+"Team").getMethod("getId").invoke(team);
        try {
            party.getMethod("invite",ServerPlayer.class,Collection.class)
                    .invoke(team,captain,List.of(member.getGameProfile()));
            party.getMethod("join",ServerPlayer.class).invoke(team,member);

            var index = index();
            var shared = station(index,leaderId,0);
            var privateSite = station(index,leaderId,1);
            field("team").set(shared,partyId);
            check(shared.dock(memberId) && shared.visit(memberId) && !shared.canAccessCargo(memberId),"team grants crew only");
            check(!privateSite.visit(memberId),"sharing stays with one station UUID");

            field("teamOwned").set(shared,true);
            grant(shared,leaderId,"CARGO");
            check(shared.owns(leaderId) && !shared.owns(memberId),"original captain");
            party.getMethod("transferOwnership",CommandSourceStack.class,GameProfile.class)
                    .invoke(team,captain.createCommandSourceStack(),member.getGameProfile());
            check(!shared.owns(leaderId) && !shared.owns(memberId) && shared.dock(memberId),"handover waits for station confirmation");
            check(Boolean.TRUE.equals(method(StationService.class,"pendingCaptain",UUID.class).invoke(shared,memberId)),
                    "new effective captain may confirm");
            party.getMethod("leave",UUID.class).invoke(team,leaderId);
            check(!shared.dock(leaderId) && shared.canAccessCargo(leaderId) && shared.visit(leaderId),
                    "leaving removes inherited crew and preserves direct cargo");
            System.out.println("ASTRA_PARTY_FTB_OK real party join, per-station sharing, captain change, and leave");
        } finally {
            party.getMethod("forceDisband",CommandSourceStack.class)
                    .invoke(team,captain.server.createCommandSourceStack());
        }
    }

    private static void verify(UUID owner, UUID visitor) throws Exception {
        Object index = index();
        var first = station(index,owner,0);
        var sameName = station(index,owner,1);
        check(!first.visit(visitor),"personal team grants no access");
        grant(first,visitor,"ENGINEER");
        check(first.visit(visitor) && !first.dock(visitor) && !first.canAccessCargo(visitor),"separate engineering role");
        grant(first,visitor,"CARGO");
        check(first.visit(visitor) && !first.dock(visitor) && first.canAccessCargo(visitor),"separate cargo role");
        grant(first,visitor,"CREW");
        check(first.dock(visitor) && first.canAccessCargo(visitor) && !sameName.visit(visitor),"role union is scoped to one UUID");
        field("team").set(first,UUID.randomUUID());
        field("teamOwned").set(first,true);
        check(!first.owns(owner) && first.dock(visitor) && first.canAccessCargo(visitor),"unverified team keeps direct grants");
    }

    private static Object index() throws Exception {
        var constructor = Class.forName(STATION+"StationIndex").getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static StationService station(Object index, UUID owner, int slot) throws Exception {
        var type = index.getClass();
        var pos = (BlockPos)method(type,"anchor",int.class).invoke(null,slot);
        check(Boolean.TRUE.equals(method(type,"claim",UUID.class,BlockPos.class).invoke(index,owner,pos)),"claim");
        var station = (StationService)method(type,"local",BlockPos.class).invoke(index,pos);
        station.name = "Same station name";
        return station;
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    private static void grant(StationService station, UUID actor, String roleName) throws Exception {
        Class<? extends Enum> roleType = Class.forName(STATION+"StationAccess$Role").asSubclass(Enum.class);
        Map grants = (Map)field("roles").get(station);
        EnumSet roles = (EnumSet)grants.computeIfAbsent(actor,ignored -> EnumSet.noneOf(roleType));
        roles.add(Enum.valueOf(roleType,roleName));
    }

    private static Method method(Class<?> type, String name, Class<?>... params) throws Exception {
        var method = type.getDeclaredMethod(name,params);
        method.setAccessible(true);
        return method;
    }

    private static Field field(String name) throws Exception {
        var field = StationService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean expected, String label) {
        if (!expected) throw new AssertionError(label);
    }
}
