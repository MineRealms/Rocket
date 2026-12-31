package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class BandServiceTests {
    @GameTest(template = "crew_yard")
    public static void crewLimitsIncludeThirtyPlayersAndTwoHundredHands(GameTestHelper test) {
        var data = BandData.get(test.getLevel());
        var band = new BandData.Band(UUID.randomUUID());
        data.add(band);
        test.assertTrue(BandConfig.get().maxHands == 200 && BandConfig.get().maxPlayerMembers == 30,
                "Expected the new default roster limits");
        for (int i = 0; i < 28; i++) band.playerMembers.add(UUID.randomUUID());
        var last = UUID.randomUUID();
        test.assertTrue(BandService.canJoin(data, band, last), "The thirtieth player could not join");
        band.playerMembers.add(last);
        test.assertTrue(!BandService.canJoin(data, band, UUID.randomUUID()), "A thirty-first player could join");
        test.succeed();
    }
    @GameTest(template="crew_yard")
    public static void crewRosterRoundTrip(GameTestHelper test) {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), hand=UUID.randomUUID(), other=UUID.randomUUID();
        BandData data=new BandData();
        var band=new BandData.Band(a);
        band.playerMembers.add(b);
        var member=new BandData.Member("Jun",BandData.Profession.WARDEN,BandData.TradeTheme.BOOK);
        member.personalOrder=BandData.Order.STAY; member.loyalty=61; member.professionDay=48;
        data.add(band); data.addHand(band,hand,member);
        var mark=GlobalPos.of(test.getLevel().dimension(),new BlockPos(1,2,3));
        var otherHalf=GlobalPos.of(mark.dimension(),mark.pos().east());
        band.marks.put(mark,BandData.ChestMode.WARD); band.partners.put(mark,otherHalf); data.refreshWards(band);
        var second=new BandData.Band(other); second.playerMembers.add(a); data.add(second);
        second.marks.put(mark,BandData.ChestMode.WARD); data.refreshWards(second);
        test.assertTrue(data.wardAt(mark).size()==2 && data.wardAt(otherHalf).size()==1,"shared guarded chest with two crews");
        second.marks.clear(); data.refreshWards(second);
        test.assertTrue(data.wardAt(mark).size()==1,"removing one guard preserves other crew");
        test.assertTrue(!data.canTransfer(band,b),"outgoing commander cannot join a second crew as a member");
        second.playerMembers.remove(a);
        test.assertTrue(data.canTransfer(band,b),"consenting member must be eligible");
        band.administrators.add(b);
        data.handOver(band,b);
        var copy=BandData.load(data.save(NeoCivilCompat.REGISTRIES)); var restored=copy.owned(b);
        test.assertTrue(copy.wardAt(otherHalf).contains(restored),"guard index survives transfer and restart");
        test.assertTrue(restored==copy.forHand(hand) && copy.owned(a)==null && restored.playerMembers.contains(a),"authority survives restart");
        test.assertTrue(!restored.canManage(a) && !restored.isAdministrator(b),"Transfer retained the previous captain or duplicated the new captain's role");
        test.assertTrue(restored.effectiveOrder(hand)==BandData.Order.STAY && restored.hands.get(hand).professionDay==48
                && restored.hands.get(hand).loyalty==61,"offline hand details survive restart");
        test.succeed();
    }

    @GameTest(template="crew_yard")
    public static void adminCanInviteAndRevocationCancelsPendingConsent(GameTestHelper test) {
        var level = test.getLevel();
        var captain = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "InviteCaptain"));
        var admin = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "InviteAdmin"));
        var guest = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "InviteGuest"));
        var data = BandData.get(level);
        var crew = new BandData.Band(captain.getUUID());
        crew.playerMembers.add(admin.getUUID());
        data.add(crew);
        captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        admin.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        var position = test.absolutePos(new BlockPos(6, 2, 5)).getCenter();
        captain.setPos(position); admin.setPos(position); guest.setPos(position);
        UUID editor = admin.getUUID(), invitee = guest.getUUID();
        test.assertTrue(BandService.action(captain, "set_admin", editor, "true")
                && BandService.offerRosterChange(admin, crew, guest, false), "Admin could not invite a player");
        guest.setShiftKeyDown(true);
        test.assertTrue(!BandService.accept(guest, captain) && !crew.playerMembers.contains(invitee),
                "The invitation was attributed to the captain instead of the actual inviter");
        test.assertTrue(BandService.action(captain, "set_admin", editor, "false") && crew.pending == null
                && !BandService.accept(guest, admin) && !BandService.offerRosterChange(admin, crew, guest, false),
                "Revoked admin could still issue an invite or accept a pending invite");
        test.assertTrue(BandService.action(captain, "set_admin", editor, "true")
                && BandService.offerRosterChange(admin, crew, guest, false) && BandService.accept(guest, admin)
                && crew.playerMembers.contains(invitee) && !crew.canManage(invitee), "Accepting an admin's invite did not add a regular member");
        test.assertTrue(!BandService.offerRosterChange(admin, crew, guest, true),
                "An admin could offer command to an otherwise eligible crew member");
        test.assertTrue(BandService.action(captain, "kick", editor, "") && !crew.administrators.contains(editor),
                "Removing a player retained their former administrator grant");
        test.succeed();
    }

    @GameTest(template="crew_yard")
    public static void crewPaymentsAndPermissions(GameTestHelper test) {
        var level=test.getLevel();
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CrewTestOwner"));
        var guest=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CrewTestGuest"));
        var position=test.absolutePos(new BlockPos(6,2,5));
        owner.setPos(position.getX()+0.5,position.getY(),position.getZ()+0.5);
        guest.setPos(owner.position());
        var hand=(HandEntity)test.spawn(EntityType.VILLAGER,new BlockPos(7,2,5));
        previouslyHired(hand);
        int cost=BandConfig.get().hirePrice(hand.profession());
        owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.EMERALD,cost+1));
        test.assertTrue(BandService.hire(owner,hand,InteractionHand.MAIN_HAND),"hire");
        test.assertTrue(owner.getMainHandItem().getCount()==1,"hire debited once");
        var band=BandData.get(level).forHand(hand.getUUID());
        band.pending=guest.getUUID(); band.until=level.getServer().overworld().getGameTime()+600;
        test.assertTrue(!BandService.accept(guest,owner) && !band.playerMembers.contains(guest.getUUID()),"invitation requires acceptance");
        guest.setShiftKeyDown(true);
        band.until=level.getServer().overworld().getGameTime();
        test.assertTrue(!BandService.accept(guest,owner) && !band.playerMembers.contains(guest.getUUID()),"expired invitation");
        band.pending=guest.getUUID(); band.until=level.getServer().overworld().getGameTime()+600;
        test.assertTrue(BandService.accept(guest,owner) && band.playerMembers.contains(guest.getUUID()),"nearby recipient consent");
        guest.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(!BandService.action(guest,"dismiss",hand.getUUID(),""),"member cannot dismiss");
        var far=GlobalPos.of(level.dimension(),new BlockPos(28_000_000,70,28_000_000));
        band.strongbox=far;
        test.assertTrue(!level.hasChunkAt(far.pos()) && !BandService.payroll(level,band,true)
                && !level.hasChunkAt(far.pos()) && band.missedDays==0,"unloaded bank neither loads nor incurs arrears");
        level.setBlockAndUpdate(position,Blocks.BARREL.defaultBlockState());
        band.strongbox=GlobalPos.of(level.dimension(),position);
        var chest=BandService.container(level,band.strongbox);
        int wage=BandConfig.get().dailyWage;
        if (wage>0) {
            chest.setItem(0,new ItemStack(Items.EMERALD,wage));
            test.assertTrue(BandService.payroll(level,band,true) && chest.getItem(0).isEmpty()
                    && band.hands.get(hand.getUUID()).loyalty==65,"single team wage");
            test.assertTrue(!BandService.payroll(level,band,false),"paid day is idempotent");
            for (int i=0;i<3;i++) BandService.payroll(level,band,true);
            test.assertTrue(BandData.get(level).forHand(hand.getUUID())==null,"three loaded unpaid mornings release the hand");
        }
        var data=BandData.get(level);
        data.removeHand(band,hand.getUUID()); band.playerMembers.remove(guest.getUUID()); data.removeEmptyBand(band);
        test.succeed();
    }
    @GameTest(template="crew_yard")
    public static void loadedChestMarksFollowSurvivingHalf(GameTestHelper test) {
        var level=test.getLevel();
        var left=test.absolutePos(new BlockPos(5,2,6));
        var right=left.east();
        var chest=Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING,
                net.minecraft.core.Direction.NORTH);
        level.setBlock(left,chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE,
                net.minecraft.world.level.block.state.properties.ChestType.LEFT),2);
        level.setBlock(right,chest.setValue(net.minecraft.world.level.block.ChestBlock.TYPE,
                net.minecraft.world.level.block.state.properties.ChestType.RIGHT),2);
        var band=new BandData.Band(UUID.randomUUID());
        var key=GlobalPos.of(level.dimension(),left);
        band.strongbox=key; band.farmCenter=GlobalPos.of(level.dimension(),left.above(2));
        BandService.pruneLoadedMarks(level,band);
        test.assertTrue(band.farmCenter==null,"broken farmland is cleared");
        level.setBlock(left,Blocks.AIR.defaultBlockState(),2);
        level.setBlock(right,chest,2);
        BandService.pruneLoadedMarks(level,band);
        test.assertTrue(GlobalPos.of(level.dimension(),right).equals(band.strongbox),"unbroken half remains assigned");
        level.setBlock(right,Blocks.AIR.defaultBlockState(),2);
        BandService.pruneLoadedMarks(level,band);
        test.assertTrue(band.strongbox==null,"fully removed bank is unmarked");
        test.succeed();
    }
    @GameTest(template="crew_yard")
    public static void crewHireLimitKeepsNinthFee(GameTestHelper test) {
        var level=test.getLevel();
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CrewCapOwner"));
        var origin=test.absolutePos(new BlockPos(7,2,7));
        owner.setPos(origin.getX()+0.5,origin.getY(),origin.getZ()+0.5);
        var data=BandData.get(level);
        // In the standard profile the first eight succeed and the ninth is refused.
        int cap=BandConfig.get().maxHands;
        var hands=new java.util.ArrayList<HandEntity>();
        try {
            for (int i=0;i<=cap;i++) {
                var hand=(HandEntity)test.spawn(EntityType.VILLAGER,new BlockPos(6+i%3,2,6+i/3%3));
                hands.add(hand);
                hand.setProfession(BandData.Profession.HAULER);
                previouslyHired(hand);
                int starting=BandConfig.get().hirePrice(hand.profession())+1;
                owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.EMERALD,starting));
                boolean hired=BandService.hire(owner,hand,InteractionHand.MAIN_HAND);
                test.assertTrue(hired==(i<cap),"hire result for slot "+(i+1));
                test.assertTrue(owner.getMainHandItem().getCount()==(hired?1:starting),"fee for slot "+(i+1));
                test.assertTrue((data.forHand(hand.getUUID())!=null)==hired,"indexed membership for slot "+(i+1));
            }
            var band=data.owned(owner.getUUID());
            test.assertTrue(cap==0?band==null:band.hands.size()==cap,"cap matches final roster size");
        } finally {
            var band=data.owned(owner.getUUID());
            for (var hand:hands) {
                if (band!=null && band.hands.containsKey(hand.getUUID())) data.removeHand(band,hand.getUUID());
                hand.discard();
            }
            if (band!=null) data.removeEmptyBand(band);
        }
        test.succeed();
    }

    static void previouslyHired(HandEntity hand) {
        var prior = new BandData.Band(UUID.randomUUID());
        var member = new BandData.Member("Former crew fixture", hand.profession(), hand.theme());
        prior.hands.put(hand.getUUID(), member);
        hand.syncBand(prior, member);
        hand.syncBand(null, null);
    }

    @GameTest(template="crew_yard")
    public static void fourProfessionsFollowServerOrders(GameTestHelper test) {
        var level=test.getLevel();
        var owner=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"CrewOrderOwner"));
        owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Bandfolk.LEDGER.get()));
        var data=BandData.get(level);
        var band=new BandData.Band(owner.getUUID());
        data.add(band);
        var hands=new java.util.ArrayList<HandEntity>();
        try {
            for (var profession:BandData.Profession.values()) {
                var hand=(HandEntity)test.spawn(EntityType.VILLAGER,new BlockPos(4+profession.ordinal(),2,6));
                hands.add(hand);
                var member=new BandData.Member("Order fixture",profession,BandData.TradeTheme.FIELD);
                data.addHand(band,hand.getUUID(),member);
                hand.syncBand(band,member);
            }
            for (var order:BandData.Order.values()) {
                test.assertTrue(BandService.action(owner,"order",null,order.name()),"commander issued "+order);
                for (var hand:hands) {
                    var tag=new CompoundTag();
                    hand.addAdditionalSaveData(tag);
                    var crew = tag.getCompound("Bandfolk");
                    test.assertTrue(band.effectiveOrder(hand.getUUID())==order && crew.getString("effectiveOrder").equals(order.name()),
                            hand.profession()+" received "+order);
                    if (order==BandData.Order.STAY) {
                        var anchor=hand.blockPosition();
                        test.assertTrue(crew.contains("stayPos") && crew.getLong("stayPos")==anchor.asLong(),"STAY captures current position");
                        var reloaded=(HandEntity)EntityType.VILLAGER.create(level);
                        reloaded.setPos(anchor.getX()+2,anchor.getY(),anchor.getZ());
                        reloaded.readAdditionalSaveData(tag);
                        reloaded.syncBand(band,band.hands.get(hand.getUUID()));
                        var copy=new CompoundTag();
                        reloaded.addAdditionalSaveData(copy);
                        test.assertTrue(copy.getCompound("Bandfolk").getLong("stayPos")==anchor.asLong(),"reload preserves STAY anchor");
                    }
                }
            }
            var selected=hands.get(0);
            test.assertTrue(BandService.action(owner,"personal",selected.getUUID(),"STAY"),"personal override");
            test.assertTrue(BandService.action(owner,"order",null,"FOLLOW"),"changed global order");
            test.assertTrue(band.effectiveOrder(selected.getUUID())==BandData.Order.STAY
                    && band.effectiveOrder(hands.get(1).getUUID())==BandData.Order.FOLLOW,"only selected hand overrides");
            test.assertTrue(BandService.action(owner,"personal",selected.getUUID(),"BAND")
                    && band.effectiveOrder(selected.getUUID())==BandData.Order.FOLLOW,"clear override");
        } finally {
            for (var hand:hands) { data.removeHand(band,hand.getUUID()); hand.discard(); }
            data.removeEmptyBand(band);
        }
        test.succeed();
    }

    @GameTest(template="crew_yard")
    public static void consentLinksRespectInviteTypeAndParty(GameTestHelper test) {
        var level = test.getLevel();
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "InviteOwner"));
        var guest = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "InviteGuest"));
        var band = new BandData.Band(owner.getUUID());
        var data = BandData.get(level);
        data.add(band);
        try {
            UUID token = UUID.randomUUID();
            band.pending = guest.getUUID();
            band.until = level.getServer().overworld().getGameTime() + 600;
            band.offerToken = token;
            guest.setPos(owner.getX() + 64, owner.getY(), owner.getZ());
            test.assertTrue(!BandService.acceptLink(guest, owner, band, token), "Local invitation accepted remotely");
            band.inviteParty = UUID.randomUUID();
            test.assertTrue(!BandService.acceptLink(guest, owner, band, UUID.randomUUID()) && band.pending != null,
                    "Wrong token consumed an invitation");
            test.assertTrue(!BandService.acceptLink(guest, owner, band, token) && !band.playerMembers.contains(guest.getUUID()),
                    "Remote invitation survived a missing party");
        } finally {
            data.removeEmptyBand(band);
        }
        test.succeed();
    }

    private BandServiceTests() {}
}
