package cn.minerealms.astracivilization.bandfolk;

import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import java.util.ArrayList;
import java.util.UUID;

import static cn.minerealms.astracivilization.bandfolk.BandData.*;

@net.neoforged.fml.common.EventBusSubscriber(modid = "bandfolk")
public final class BandService {
    private static boolean tell(ServerPlayer player,String key) {
        player.displayClientMessage(Component.translatable("bandfolk.status."+key),true);
        return false;
    }
    private static long day(ServerLevel level) { return Math.floorDiv(level.getServer().overworld().getDayTime(),24000L); }
    static HandEntity loaded(ServerLevel context, UUID id) {
        for (ServerLevel level:context.getServer().getAllLevels())
            if (level.getEntity(id) instanceof HandEntity hand) return hand;
        return null;
    }
    // The team can be assigned before the entity index publishes a newly
    // loaded section. Only use the exact live hire, within its two-tick window.
    private static HandEntity assigned(ServerLevel level,Band b,UUID id) {
        var worker=loaded(level,id);
        if (worker!=null || b==null) return worker;
        var member=b.hands.get(id);
        return member==null?null:member.newcomer(level,id,b.commander);
    }
    private static void sync(ServerLevel level, Band b, UUID id) {
        HandEntity hand=assigned(level,b,id);
        if (hand!=null) hand.syncBand(b,b==null?null:b.hands.get(id));
    }
    public static boolean hire(ServerPlayer player, HandEntity hand, InteractionHand side) {
        if (!player.isAlive() || player.isSpectator() || !hand.isAlive() || hand.isBaby() || player.level()!=hand.level()
                || player.distanceToSqr(hand)>36) return false;
        ServerLevel level=player.serverLevel(); BandData data=BandData.get(level);
        if (data.forHand(hand.getUUID())!=null || !VillageRules.canRecruit(player, hand)) return false;
        Band b=data.owned(player.getUUID());
        if ((b==null?0:b.hands.size())>=BandConfig.get().maxHands) return tell(player,"hands_full");
        int cost=BandConfig.get().hirePrice(hand.profession());
        ItemStack money=player.getItemInHand(side);
        if (!money.is(Items.EMERALD) || money.getCount()<cost) return tell(player,"poor");
        if (b==null) { b=new Band(player.getUUID()); data.add(b); }
        if (b.hands.isEmpty()) { b.lastPaidDay=day(level); b.missedDays=0; }
        money.shrink(cost);
        Member member=new Member(hand.crewName().getString(),hand.profession(),hand.theme());
        data.addHand(b,hand.getUUID(),member); hand.setHunger(20); hand.syncBand(b,member);
        tell(player,"hired"); return true;
    }
    public static void died(HandEntity hand) {
        if (!(hand.level() instanceof ServerLevel level)) return;
        BandData data=BandData.get(level); Band b=data.forHand(hand.getUUID());
        if (b!=null) data.removeHand(b,hand.getUUID());
    }
    public static void hurtByMember(HandEntity hand) {
        if (!(hand.level() instanceof ServerLevel level)) return;
        BandData data=BandData.get(level); Band b=data.forHand(hand.getUUID());
        if (b!=null) loyalty(level,b,hand.getUUID(),b.hands.get(hand.getUUID()).loyalty-20);
    }
    private static void leave(ServerLevel level,Band b,UUID id) {
        var hand=assigned(level,b,id);
        BandData.get(level).removeHand(b,id);
        if (hand!=null && b.commander.equals(hand.commander())) hand.syncBand(null,null);
    }
    private static void loyalty(ServerLevel level,Band b,UUID id,int amount) {
        if (amount<=0) { leave(level,b,id); return; }
        b.hands.get(id).loyalty=Math.min(100,amount);
        BandData.get(level).setDirty(); sync(level,b,id);
    }
    public static boolean loyalty(ServerPlayer player,UUID id,int value) {
        if (!player.hasPermissions(2)) return false;
        Band b=BandData.get(player.serverLevel()).owned(player.getUUID());
        if (b==null || !b.hands.containsKey(id)) return tell(player,"captain_only");
        if (!(player.serverLevel().getEntity(id) instanceof HandEntity hand) || player.distanceToSqr(hand)>64)
            return tell(player,"out_of_range");
        loyalty(player.serverLevel(),b,id,value); return true;
    }

    private static boolean standardContainer(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(Blocks.CHEST) || state.is(Blocks.TRAPPED_CHEST) || state.is(Blocks.BARREL);
    }

    /** Convert either half of a vanilla double chest to its left half. */
    public static GlobalPos canonical(ServerLevel level,BlockPos pos) {
        if (!level.hasChunkAt(pos)) return GlobalPos.of(level.dimension(),pos.immutable());
        var state=level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE)==ChestType.RIGHT)
            pos=pos.relative(ChestBlock.getConnectedDirection(state));
        return GlobalPos.of(level.dimension(),pos.immutable());
    }
    public static Container container(ServerLevel context,GlobalPos location) {
        if (location==null) return null;
        ServerLevel level=context.getServer().getLevel(location.dimension());
        if (level==null || !level.hasChunkAt(location.pos())) return null;
        var pos=location.pos(); var state=level.getBlockState(pos);
        if (!standardContainer(state) && !BandConfig.get().acceptUnknownContainers) return null;
        if (state.getBlock() instanceof ChestBlock chest) {
            if (state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE && !level.hasChunkAt(pos.relative(ChestBlock.getConnectedDirection(state)))) return null;
            return ChestBlock.getContainer(chest,state,level,pos,true);
        }
        if (state.is(Blocks.ENDER_CHEST)) return null;
        return level.getBlockEntity(pos) instanceof Container inventory ? inventory : null;
    }
    /** Keep an identity for both halves so breaking the recorded half preserves the other. */
    private static void rememberPair(ServerLevel level,Band b,GlobalPos key) {
        var state=level.getBlockState(key.pos());
        GlobalPos before=b.partners.get(key);
        GlobalPos after=null;
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE)!=ChestType.SINGLE)
            after=GlobalPos.of(level.dimension(),key.pos().relative(ChestBlock.getConnectedDirection(state)));
        if (!java.util.Objects.equals(before,after)) {
            if (after==null) b.partners.remove(key); else b.partners.put(key,after);
            BandData.get(level).refreshWards(b);
            BandData.get(level).setDirty();
        }
    }
    public static void cleanMark(ServerLevel context,Band band,GlobalPos key) {
        if (key==null) return;
        ServerLevel level=context.getServer().getLevel(key.dimension());
        if (level==null || !level.hasChunkAt(key.pos())) return;
        GlobalPos surviving=key;
        if (!standardContainer(level.getBlockState(key.pos())) && container(context,key)==null) {
            GlobalPos partner=band.partners.get(key);
            if (partner!=null && !level.hasChunkAt(partner.pos())) return;
            surviving=partner!=null && level.getBlockState(partner.pos()).getBlock() instanceof ChestBlock ? partner : null;
        }
        if (surviving!=null) {
            surviving=canonical(level,surviving.pos());
            if (!level.hasChunkAt(surviving.pos())) return;
            rememberPair(level,band,surviving);
        }
        if (key.equals(surviving)) return;
        ChestMode mode=band.marks.remove(key);
        if (key.equals(band.strongbox)) {
            band.strongbox=surviving;
            if (surviving!=null) band.marks.remove(surviving);
        } else if (mode!=null && surviving!=null && !surviving.equals(band.strongbox)) {
            band.marks.putIfAbsent(surviving,mode);
        }
        band.partners.remove(key); BandData.get(context).refreshWards(band); BandData.get(context).setDirty();
    }
    public static void pruneLoadedMarks(ServerLevel context,Band b) {
        if (b==null) return;
        cleanMark(context,b,b.strongbox);
        for (GlobalPos key:new ArrayList<>(b.marks.keySet())) cleanMark(context,b,key);
        if (b.farmCenter!=null) {
            var level=context.getServer().getLevel(b.farmCenter.dimension());
            if (level!=null && level.hasChunkAt(b.farmCenter.pos()) && !HandJobs.farmSoil(level.getBlockState(b.farmCenter.pos()))) {
                b.farmCenter=null; BandData.get(context).setDirty();
            }
        }
    }
    public static boolean seal(ServerPlayer player,BlockPos pos,boolean sneak) {
        if (player.isSpectator() || !player.isAlive() || !player.isHolding(Bandfolk.SEAL.get())
                || !player.serverLevel().hasChunkAt(pos) || !pos.closerToCenterThan(player.position(),8)) return false;
        ServerLevel level=player.serverLevel(); BandData data=BandData.get(level); Band b=data.owned(player.getUUID());
        if (b==null) return tell(player,"captain_only");
        if (sneak && HandJobs.farmSoil(level.getBlockState(pos))) {
            b.farmCenter=GlobalPos.of(level.dimension(),pos.immutable()); data.setDirty(); tell(player,"farm"); return true;
        }
        pruneLoadedMarks(level,b);
        GlobalPos box=canonical(level,pos);
        if (container(level,box)==null) return tell(player,"not_container");
        var equivalent=b.marks.keySet().stream().filter(p -> p.dimension().equals(level.dimension()) && canonical(level,p.pos()).equals(box)).findFirst();
        if (!sneak) {
            if (b.strongbox!=null) b.partners.remove(b.strongbox);
            equivalent.ifPresent(b.marks::remove); b.strongbox=box; rememberPair(level,b,box); tell(player,"strongbox");
        } else {
            if (b.strongbox!=null && b.strongbox.dimension().equals(level.dimension()) && canonical(level,b.strongbox.pos()).equals(box)) return tell(player,"already_box");
            ChestMode previous=equivalent.map(b.marks::get).orElse(null);
            if (previous==null && b.marks.size()>=BandConfig.get().maxMarks) return tell(player,"marks_full");
            equivalent.ifPresent(b.marks::remove);
            if (previous!=ChestMode.WARD) {
                ChestMode next=ChestMode.values()[previous==null?0:previous.ordinal()+1]; b.marks.put(box,next); rememberPair(level,b,box);
                tell(player,"mark_"+next.name().toLowerCase(java.util.Locale.ROOT));
            } else { b.partners.remove(box); tell(player,"unmarked"); }
        }
        if (box.equals(b.strongbox) || b.marks.containsKey(box)) ZombieChestOwnership.recordUse(level, box.pos());
        data.refreshWards(b); data.setDirty(); return true;
    }
    private static int available(Container box) {
        if (box==null) return 0;
        int count=0;
        for (int i=0;i<box.getContainerSize();i++) if (box.getItem(i).is(Items.EMERALD)) count+=box.getItem(i).getCount();
        return count;
    }
    private static int take(ItemStack stack,int remaining) {
        if (!stack.is(Items.EMERALD) || remaining==0) return remaining;
        int amount=Math.min(remaining,stack.getCount()); stack.shrink(amount); return remaining-amount;
    }
    private static void take(Container box,int cost) {
        if (box==null || cost==0) return;
        for (int i=0;i<box.getContainerSize() && cost>0;i++) cost=take(box.getItem(i),cost);
        box.setChanged();
    }
    private static boolean pay(ServerPlayer player,Band band,int cost) {
        ServerLevel level=player.serverLevel(); cleanMark(level,band,band.strongbox);
        var main=player.getMainHandItem(); var off=player.getOffhandItem();
        Container box=container(level,band.strongbox);
        int carried=(main.is(Items.EMERALD)?main.getCount():0)+(off.is(Items.EMERALD)?off.getCount():0);
        if (carried+available(box)<cost) return tell(player,"poor");
        take(box,take(off,take(main,cost))); return true;
    }
    public static boolean action(ServerPlayer player,String action,UUID target,String value) {
        return action(player, null, action, target, value);
    }

    static boolean action(ServerPlayer player, UUID commander, String action, UUID target, String value) {
        if (!player.isAlive() || player.isSpectator() || !player.isHolding(Bandfolk.LEDGER.get())) return false;
        var level=player.serverLevel(); BandData data=BandData.get(level); Band b=data.managed(player.getUUID(), commander);
        if (b==null) return tell(player,"only_management");
        boolean owner = b.commander.equals(player.getUUID());
        Member m=target==null?null:b.hands.get(target);
        switch(action) {
            case "order" -> {
                Order order=value(Order.class,value,null); if (order==null) return false;
                b.order=order;
                b.stopCombatWithoutFollowers();
                b.hands.keySet().forEach(id->sync(level,b,id));
            }
            case "toggle_follow_combat" -> {
                return toggleFollowCombat(player, data, b);
            }
            case "terrain_kind" -> {
                var kind = value(HandTerrain.Kind.class, value, null);
                if (kind == null) return false;
                HandTerrain.select(player, b, kind);
                return true;
            }
            case "cancel_terrain" -> HandTerrain.cancel(player, b);
            case "personal" -> {
                Order order=value(Order.class,value,null);
                if (m==null || (order==null && !"band".equalsIgnoreCase(value))) return false;
                m.personalOrder=order; m.followPlayer=order == Order.FOLLOW ? player.getUUID() : null;
                b.stopCombatWithoutFollowers();
                sync(level,b,target);
            }
            case "profession" -> {
                Profession role=value(Profession.class,value,null); if (m==null || role==null || role==m.profession) return false;
                if (day(level)<=m.professionDay) return tell(player,"daily_limit");
                m.profession=role; m.professionDay=day(level); sync(level,b,target);
            }
            case "theme" -> {
                TradeTheme theme=value(TradeTheme.class,value,null);
                if (m==null || m.profession!=Profession.TRADER || theme==null || theme==m.theme) return false;
                if (day(level)<=m.themeDay) return tell(player,"daily_limit");
                if (!pay(player,b,1)) return false;
                m.theme=theme; m.themeDay=day(level); sync(level,b,target);
            }
            case "dismiss" -> { if (m==null) return false; leave(level,b,target); }
            case "clear_box" -> {
                if (!owner) return tell(player, "captain_only");
                if (b.strongbox!=null) b.partners.remove(b.strongbox);
                b.strongbox=null;
            }
            case "clear_farm" -> {
                if (!owner) return tell(player, "captain_only");
                b.farmCenter=null;
            }
            case "set_admin" -> {
                if (!owner) return tell(player, "captain_only");
                if (target == null || target.equals(b.commander) || !b.playerMembers.contains(target)) return false;
                if ("true".equals(value)) b.administrators.add(target);
                else if ("false".equals(value)) {
                    b.administrators.remove(target);
                    if (target.equals(b.inviter)) b.clearOffer();
                } else return false;
            }
            case "invite", "transfer" -> {
                if (target == null) return false;
                return offerRosterChange(player, b, level.getServer().getPlayerList().getPlayer(target), action.equals("transfer"));
            }
            case "kick" -> {
                if (!owner) return tell(player, "captain_only");
                if (target==null || target.equals(b.commander) || !b.playerMembers.remove(target)) return false;
                b.administrators.remove(target);
                if (target.equals(b.pending) || target.equals(b.inviter)) b.clearOffer();
            }
            default -> { return false; }
        }
        data.setDirty(); return true;
    }

    static boolean quickFollowCombat(ServerPlayer player, int handId) {
        if (!player.isAlive() || player.isSpectator()) return false;
        var level = player.serverLevel();
        var data = BandData.get(level);
        if (level.getEntity(handId) instanceof HandEntity hand && player.distanceToSqr(hand) <= 36 && player.hasLineOfSight(hand)) {
            var band = data.forHand(hand.getUUID());
            if (band != null && band.canManage(player.getUUID())) return toggleFollowCombat(player, data, band);
        }
        var own = data.owned(player.getUUID());
        if (own != null) return toggleFollowCombat(player, data, own);
        var managed = data.manageable(player.getUUID());
        if (managed.size() != 1) return tell(player, managed.isEmpty() ? "only_management" : "follow_combat_select_team");
        return toggleFollowCombat(player, data, managed.get(0));
    }

    private static boolean toggleFollowCombat(ServerPlayer player, BandData data, Band band) {
        if (!band.hasFollowers()) return tell(player, "follow_combat_needs_followers");
        band.followCombat = !band.followCombat;
        data.setDirty();
        if (!band.followCombat) {
            for (UUID id : band.hands.keySet()) {
                if (band.effectiveOrder(id) != Order.FOLLOW) continue;
                HandEntity hand = loaded(player.serverLevel(), id);
                if (hand != null) hand.brain.stopAssisting();
            }
        }
        player.displayClientMessage(Component.translatable(band.followCombat
                ? "bandfolk.status.follow_combat_enabled" : "bandfolk.status.follow_combat_disabled", band.name), true);
        return true;
    }

    static boolean toggleFollow(ServerPlayer player, HandEntity hand, Band band) {
        if (!player.isAlive() || player.isSpectator() || !hand.isAlive() || player.level() != hand.level()
                || player.distanceToSqr(hand) > 36 || !band.canManage(player.getUUID())) return false;
        var data = BandData.get(player.serverLevel());
        if (data.forHand(hand.getUUID()) != band || !band.commander.equals(hand.commander())) return false;
        Member member = band.hands.get(hand.getUUID());
        if (member == null) return false;
        boolean wait = member.personalOrder == Order.FOLLOW && player.getUUID().equals(member.followPlayer);
        member.personalOrder = wait ? Order.STAY : Order.FOLLOW;
        member.followPlayer = wait ? null : player.getUUID();
        band.stopCombatWithoutFollowers();
        data.setDirty();
        hand.syncBand(band, member);
        player.displayClientMessage(Component.translatable(wait ? "bandfolk.status.waiting_here" : "bandfolk.status.following_you",
                hand.getDisplayName()), true);
        return true;
    }

    static boolean offerRosterChange(ServerPlayer inviter, Band crew, ServerPlayer recipient, boolean transfer) {
        UUID issuer = inviter.getUUID();
        boolean owner = issuer.equals(crew.commander);
        if (!crew.canManage(issuer)) return tell(inviter, "only_management");
        if (transfer && !owner) return tell(inviter, "captain_only");
        if (recipient == null || !recipient.isAlive() || recipient.isSpectator())
            return tell(inviter, "out_of_range");
        UUID target = recipient.getUUID();
        if (target.equals(issuer)) return false;
        UUID inviteParty = null;
        if (!transfer && !near(inviter, recipient)) {
            var party = FtbParty.of(issuer);
            if (!party.members().contains(target)) return tell(inviter, "out_of_range");
            inviteParty = party.id();
        }
        var level = inviter.serverLevel();
        var data = BandData.get(level);
        if (transfer ? !data.canTransfer(crew, target) : !canJoin(data, crew, target))
            return tell(inviter, "roster_limit");
        long now = level.getServer().overworld().getGameTime();
        if (!owner && crew.pending != null && crew.transfer && crew.until > now) return tell(inviter, "transfer_pending");
        // A recipient accepts by interacting with the inviter, so keep one invitation per pair.
        if (!transfer) {
            for (Band other : data.manageable(issuer)) {
                if (other != crew && !other.transfer && target.equals(other.pending) && issuer.equals(other.offerIssuer()))
                    other.clearOffer();
            }
        }
        crew.inviteParty = inviteParty;
        crew.pending = target;
        crew.offerToken = UUID.randomUUID();
        crew.until = now + 600;
        crew.transfer = transfer;
        crew.inviter = owner ? null : issuer;
        data.setDirty();
        String message = transfer ? "bandfolk.status.offer_transfer" : inviteParty != null
                ? "bandfolk.status.offer_party_invite" : "bandfolk.status.offer_invite";
        recipient.displayClientMessage(Component.translatable(message, inviter.getDisplayName()), true);
        if (transfer || inviteParty != null) {
            var confirm = Component.translatable(transfer ? "bandfolk.status.confirm_transfer"
                    : "bandfolk.status.confirm_party_invite", inviter.getDisplayName())
                    .withStyle(style -> style.withUnderlined(true).withClickEvent(new net.minecraft.network.chat.ClickEvent(
                            net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND,
                            "/ia crew accept " + crew.commander + " " + crew.offerToken)));
            recipient.sendSystemMessage(confirm);
        }
        tell(inviter, "pending");
        return true;
    }

    static boolean near(ServerPlayer a,ServerPlayer b) { return a.level()==b.level() && a.distanceToSqr(b)<=64; }
    static boolean canJoin(BandData d,Band b,UUID id) {
        return !b.playerMembers.contains(id) && !d.otherMember(id,b) && b.playerMembers.size()<BandConfig.get().maxPlayerMembers;
    }
    public static boolean accept(ServerPlayer player,ServerPlayer inviter) {
        if (!player.isShiftKeyDown() || !near(player,inviter)) return false;
        var data = BandData.get(player.serverLevel());
        for (Band band : data.manageable(inviter.getUUID())) {
            if (player.getUUID().equals(band.pending) && inviter.getUUID().equals(band.offerIssuer()))
                return completeOffer(player, inviter, band);
        }
        return false;
    }
    // The crew registry is needed both by joining entities and by the
    // first equipment check. Resolve an existing save once on the server
    // thread before loading the first active batch of residents.
    @SubscribeEvent public static void prepareRoster(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        var server=event.getServer();
        if (java.nio.file.Files.isRegularFile(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data").resolve("bandfolk_bands.dat")))
            BandData.get(server.overworld());
    }

    @SubscribeEvent public static void registerConsent(net.neoforged.neoforge.event.RegisterCommandsEvent event) {
        var uuid=net.minecraft.commands.arguments.UuidArgument.uuid();
        event.getDispatcher().register(net.minecraft.commands.Commands.literal("ia")
                .then(net.minecraft.commands.Commands.literal("crew").then(net.minecraft.commands.Commands.literal("accept")
                .then(net.minecraft.commands.Commands.argument("commander",uuid)
                .then(net.minecraft.commands.Commands.argument("offer",uuid).executes(ctx->{
                    var p=ctx.getSource().getPlayerOrException();
                    var ownerId=net.minecraft.commands.arguments.UuidArgument.getUuid(ctx,"commander");
                    var token=net.minecraft.commands.arguments.UuidArgument.getUuid(ctx,"offer");
                    var band = BandData.get(p.serverLevel()).owned(ownerId);
                    if (band == null) return 0;
                    var inviter = p.getServer().getPlayerList().getPlayer(band.offerIssuer());
                    return inviter != null && acceptLink(p, inviter, band, token) ? 1 : 0;
                }))))));
    }
    static boolean acceptLink(ServerPlayer player, ServerPlayer inviter, Band band, UUID token) {
        return (band.transfer || band.inviteParty != null) && token.equals(band.offerToken)
                && completeOffer(player, inviter, band);
    }

    private static boolean completeOffer(ServerPlayer player,ServerPlayer inviter,Band b) {
        var level=player.serverLevel(); var data=BandData.get(level);
        if (!b.canManage(inviter.getUUID()) || !inviter.getUUID().equals(b.offerIssuer()) || !player.getUUID().equals(b.pending)
                || !player.isAlive() || player.isSpectator() || !inviter.isAlive() || inviter.isSpectator()
                || (!b.transfer && b.inviteParty == null && !near(player,inviter))) return false;
        boolean transfer = b.transfer;
        UUID inviteParty = b.inviteParty;
        long until = b.until;
        b.clearOffer(); data.setDirty();
        if (level.getServer().overworld().getGameTime()>=until) return tell(player,"expired");
        if (!transfer && inviteParty != null) {
            var party = FtbParty.of(inviter.getUUID());
            if (!inviteParty.equals(party.id()) || !party.members().contains(player.getUUID()))
                return tell(player,"party_changed");
        }
        if (transfer) {
            if (!data.canTransfer(b,player.getUUID())) return tell(player,"roster_limit");
            data.handOver(b,player.getUUID());
            b.hands.keySet().forEach(id->sync(level,b,id));
        } else {
            if (!canJoin(data,b,player.getUUID())) return tell(player,"roster_limit");
            b.playerMembers.add(player.getUUID());
        }
        tell(player,"accepted"); tell(inviter,"accepted"); return true;
    }
    @SubscribeEvent public static void interact(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand()==InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer p
                && e.getTarget() instanceof ServerPlayer inviter && accept(p,inviter)) {
            e.setCancellationResult(InteractionResult.SUCCESS); e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void preventCrewTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof HandEntity hand && hand.commander() != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void equipReturningHands(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && !event.getLevel().isClientSide() && event.getEntity() instanceof HandEntity hand)
            hand.equipStartingGear();
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var data=BandData.get(p.serverLevel());
        for (Band b:data.bands()) if (b.pending!=null && (b.offerIssuer().equals(p.getUUID()) || b.pending.equals(p.getUUID()))) {
            b.clearOffer(); data.setDirty();
        }
    }

    public static boolean payday(ServerPlayer player) {
        if (!player.hasPermissions(2)) return false;
        var b=BandData.get(player.serverLevel()).owned(player.getUUID());
        return b!=null && payroll(player.serverLevel(),b,true);
    }
    static boolean payroll(ServerLevel level,Band b,boolean forced) {
        long today=day(level);
        if (b.hands.isEmpty() || BandConfig.get().dailyWage==0) return false;
        if (!forced) {
            if (today <= Math.max(b.lastReviewedDay,b.lastPaidDay)) return false;
            b.lastReviewedDay=today;
            BandData.get(level).setDirty();
        }
        if (b.strongbox==null) return false;
        cleanMark(level,b,b.strongbox);
        Container box=container(level,b.strongbox);
        if (box==null) return false;
        boolean paid=available(box)>=BandConfig.get().dailyWage;
        if (paid) take(box,BandConfig.get().dailyWage);
        b.missedDays=paid?0:b.missedDays+1; b.lastPaidDay=today;
        for (UUID id:new ArrayList<>(b.hands.keySet())) {
            int amount=b.missedDays>=3?0:b.hands.get(id).loyalty+(paid?5:-15);
            loyalty(level,b,id,amount);
        }
        BandData.get(level).setDirty(); return true;
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        ServerLevel world=event.getServer().overworld();
        Response.tick(world);
        if (world.getGameTime() % 20 != 0) return;
        var data = BandData.get(world);
        if (data.beginPayrollDay(day(world))) {
            for (Band band : data.bands()) payroll(world, band, false);
        }
    }
    private BandService() {}
}
