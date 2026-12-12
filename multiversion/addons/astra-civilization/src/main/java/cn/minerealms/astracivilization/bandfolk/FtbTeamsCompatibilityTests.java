package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import dev.ftb.mods.ftbteams.data.PlayerTeam;
import dev.ftb.mods.ftbteams.data.TeamManagerImpl;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class FtbTeamsCompatibilityTests {
    @GameTest(template = "crew_yard", batch = "bandfolk_ftb_teams")
    public static void optionalFtbPartyTracksMembershipWithoutGrantingCommand(GameTestHelper test) {
        var level = test.getLevel();
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PartyCaptain")) {
            @Override public boolean canHarmPlayer(Player target) { return true; }
        };
        var ally = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PartyAlly"));
        var hand = (HandEntity)test.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(4, 1, 4));
        owner.setPos(hand.position());
        ally.setPos(hand.position().add(1, 0, 0));
        var data = BandData.get(level);
        var crew = new BandData.Band(owner.getUUID());
        crew.order = BandData.Order.FOLLOW;
        crew.followCombat = true;
        data.add(crew);
        var member = new BandData.Member("Party merchant", BandData.Profession.TRADER, BandData.TradeTheme.FIELD);
        data.addHand(crew, hand.getUUID(), member);
        hand.syncBand(crew, member);
        test.assertTrue(BandfolkApi.crewOwner(hand).orElseThrow().equals(owner.getUUID())
                        && BandfolkApi.isCrewAlly(level, owner.getUUID(), owner.getUUID())
                        && !BandfolkApi.isCrewAlly(level, owner.getUUID(), ally.getUUID()),
                "The independent crew API did not preserve local ownership");
        if (ModList.get().isLoaded("ftbteams")) Fixture.verify(test, owner, ally, hand, crew);
        test.succeed();
    }

    private static final class Fixture {
        static void verify(GameTestHelper test, FakePlayer owner, FakePlayer ally, HandEntity hand, BandData.Band crew) {
            var manager = (TeamManagerImpl)FTBTeamsAPI.api().getManager();
            var party = new PartyTeam(manager, UUID.randomUUID());
            var players = knownPlayers(manager);
            var ownerTeam = new PlayerTeam(manager, owner.getUUID());
            var allyTeam = new PlayerTeam(manager, ally.getUUID());
            players.put(owner.getUUID(), ownerTeam);
            players.put(ally.getUUID(), allyTeam);
            manager.getTeamMap().put(party.getId(), party);
            ownerTeam.setEffectiveTeam(party);
            allyTeam.setEffectiveTeam(party);
            try {
                test.assertTrue(BandfolkApi.isCrewAlly(test.getLevel(), owner.getUUID(), ally.getUUID()),
                        "A current FTB teammate was not recognized");
                test.assertTrue(!crew.playerMembers.contains(ally.getUUID()) && !crew.canManage(ally.getUUID())
                                && !BandService.toggleFollow(ally, hand, crew),
                        "FTB membership granted command or changed the saved crew roster");
                var follow = new HandFollow(hand);
                test.assertTrue(!follow.offer(crew, owner, ally), "A follower accepted an attack on an FTB teammate");
                hand.trades.open(ally);
                test.assertTrue(ally.containerMenu instanceof MerchantMenu && ally.containerMenu.stillValid(ally),
                        "An FTB teammate could not trade with an allied merchant");
                allyTeam.setEffectiveTeam(allyTeam);
                test.assertTrue(!BandfolkApi.isCrewAlly(test.getLevel(), owner.getUUID(), ally.getUUID())
                                && !ally.containerMenu.stillValid(ally) && follow.offer(crew, owner, ally),
                        "Leaving an FTB party did not revoke the alliance immediately");
            } finally {
                hand.trades.close();
                players.remove(owner.getUUID());
                players.remove(ally.getUUID());
                manager.getTeamMap().remove(party.getId());
            }
        }

        @SuppressWarnings("unchecked")
        private static Map<UUID, PlayerTeam> knownPlayers(TeamManagerImpl manager) {
            try {
                // GameTest fake players do not run through the FTB login handshake.
                var field = TeamManagerImpl.class.getDeclaredField("knownPlayers");
                field.setAccessible(true);
                return (Map<UUID, PlayerTeam>)field.get(manager);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Could not set up the FTB Teams GameTest fixture", error);
            }
        }
    }
}
