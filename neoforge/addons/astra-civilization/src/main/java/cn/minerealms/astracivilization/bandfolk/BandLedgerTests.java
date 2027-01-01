package cn.minerealms.astracivilization.bandfolk;

import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class BandLedgerTests {
    @GameTest(template = "crew_yard", batch = "bandfolk_inspect")
    public static void decisionViewerRechecksAuthorityAndBounds(GameTestHelper test) {
        DecisionWatchChecks.verify(test, new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "LedgerObserver")));
    }

    @GameTest(template = "hand_meadow", batch = "bandfolk_handbook")
    public static void handbookCraftsAndLinksEveryChapter(GameTestHelper test) {
        var level = test.getLevel();
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return false; }
            @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) {
                return ItemStack.EMPTY;
            }
        }, 2, 2);
        grid.setItem(0, new ItemStack(Items.PAPER));
        grid.setItem(3, new ItemStack(Items.BOOK));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), level).orElseThrow().value();
        var guide = recipe.assemble(grid.asCraftInput(), level.registryAccess());
        test.assertTrue(guide.is(Bandfolk.HANDBOOK.get()) && guide.getCount() == 1, "Book and paper gave " + guide);
        var reader = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FirstReader"));
        reader.setItemInHand(InteractionHand.MAIN_HAND, guide);
        var result = guide.use(level, reader, InteractionHand.MAIN_HAND);
        test.assertTrue(result.getResult().consumesAction() && result.getObject() == guide && guide.getCount() == 1,
                "New players must be able to read without using up the guide");
        var pages = CrewHandbook.pages();
        var index = pageLinks(pages.get(0));
        test.assertTrue(pages.size() == 13 && index.size() == pages.size() - 1, "Missing handbook chapters");
        for (int page = 1; page < pages.size(); page++) {
            test.assertTrue(index.get(page - 1).equals(Integer.toString(page + 1)), "Bad link to chapter " + page);
            test.assertTrue(pageLinks(pages.get(page)).equals(java.util.List.of("1")), "No return link on " + page);
        }
        test.succeed();
    }

    private static java.util.List<String> pageLinks(Component page) {
        return page.getSiblings().stream().map(part -> part.getStyle().getClickEvent())
                .filter(click -> click != null && click.getAction() == ClickEvent.Action.CHANGE_PAGE)
                .map(ClickEvent::getValue).toList();
    }

    @GameTest(template = "crew_yard")
    public static void fieldControlsHonorAdministratorAuthorizationAndPersistOrders(GameTestHelper test) {
        var level = test.getLevel();
        var captain = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FieldCaptain"));
        var admin = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FieldAdmin"));
        var visitor = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FieldVisitor"));
        var hand = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(4, 1, 4));
        var resident = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(5, 1, 4));
        captain.setPos(hand.position().add(0, 0, 2));
        admin.setPos(hand.position().add(0, 0, 1));
        visitor.setPos(admin.position());
        var team = new BandData.Band(captain.getUUID());
        var record = new BandData.Member("Guard", BandData.Profession.WARDEN, BandData.TradeTheme.GEAR);
        var data = BandData.get(level);
        data.add(team);
        data.addHand(team, hand.getUUID(), record);
        team.playerMembers.add(admin.getUUID());
        team.playerMembers.add(visitor.getUUID());
        team.administrators.add(admin.getUUID());
        hand.syncBand(team, record);

        test.assertTrue(!BandService.quickFollowCombat(visitor, hand.getId()) && !team.followCombat,
                "A visitor toggled follower combat");
        test.assertTrue(!BandService.quickFollowCombat(admin, -1) && !team.followCombat,
                "The hotkey armed a team without a following hand");
        hand.mobInteract(visitor, InteractionHand.MAIN_HAND);
        test.assertTrue(record.personalOrder == null && !BandService.toggleFollow(admin, resident, team),
                "A regular member issued an order or an administrator ordered an unhired resident");
        hand.mobInteract(admin, InteractionHand.MAIN_HAND);
        test.assertTrue(record.personalOrder == BandData.Order.FOLLOW && team.followTarget(hand.getUUID()).equals(admin.getUUID()),
                "The hand did not follow the administrator who clicked it");
        test.assertTrue(BandService.quickFollowCombat(admin, -1) && team.followCombat,
                "The hotkey action required a ledger or rejected an administrator");
        var saved = BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(captain.getUUID());
        test.assertTrue(saved.followCombat && saved.followTarget(hand.getUUID()).equals(admin.getUUID()),
                "Follower combat or the follow target was lost on reload");
        hand.mobInteract(admin, InteractionHand.MAIN_HAND);
        test.assertTrue(record.personalOrder == BandData.Order.STAY && record.followPlayer == null && !team.followCombat,
                "A second click failed to put the hand on standby");
        hand.mobInteract(admin, InteractionHand.MAIN_HAND);
        team.administrators.remove(admin.getUUID());
        test.assertTrue(team.followTarget(hand.getUUID()).equals(captain.getUUID()) && !BandService.quickFollowCombat(admin, -1),
                "A former administrator retained authority");
        captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(BandService.action(captain, "personal", hand.getUUID(), "STAY")
                && !BandService.action(captain, "personal", resident.getUUID(), "FOLLOW"),
                "The captain could not order a hire or could order an unhired resident");
        test.assertTrue(BandService.action(captain, "profession", hand.getUUID(), "HAULER"),
                "First profession change rejected, previous day "+record.professionDay+" world time "+level.getDayTime());
        test.assertTrue(record.profession==BandData.Profession.HAULER && hand.profession()==record.profession,
                "Profession did not reach the new hire, indexed="+(level.getEntity(hand.getUUID())==hand)
                        +" added="+hand.isAddedToLevel()+" alive="+hand.isAlive()+" job="+hand.profession());
        test.assertTrue(captain.getInventory().countItem(Items.EMERALD)==0,"Free profession change altered the captain's emeralds");
        test.assertTrue(!BandService.action(captain, "profession", hand.getUUID(), "WARDEN")
                && hand.profession() == BandData.Profession.HAULER, "The free profession change ignored the daily limit");
        test.assertTrue(BandService.action(captain, "dismiss", hand.getUUID(), "")
                && hand.wasHired() && hand.commander() == null && !BandService.toggleFollow(captain, hand, team)
                && !BandService.action(captain, "personal", hand.getUUID(), "FOLLOW"),
                "A dismissed hand retained command authority from its former crew");
        test.succeed();
    }
    @GameTest(template = "crew_yard")
    public static void ledgerShowsOnlyTheCrewYouCommand(GameTestHelper test) {
        var level = test.getLevel();
        var commander = new FakePlayer(level, new GameProfile(UUID.randomUUID(),"LedgerCommander"));
        var guest = new FakePlayer(level, new GameProfile(UUID.randomUUID(),"LedgerGuest"));
        var hand = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(4,1,4));
        var second = (HandEntity)test.spawn(EntityType.VILLAGER, new BlockPos(6,1,4));
        BandServiceTests.previouslyHired(hand);
        BandServiceTests.previouslyHired(second);
        commander.setPos(hand.position());
        guest.setPos(second.position());
        commander.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD,16));
        commander.setShiftKeyDown(true);
        hand.mobInteract(commander, InteractionHand.MAIN_HAND);
        test.assertTrue(commander.getUUID().equals(hand.commander()), "Commander could not recruit a villager by sneaking with emeralds");
        var data = BandData.get(level);
        var crew = data.owned(commander.getUUID());
        crew.playerMembers.add(guest.getUUID());
        var view = new BandMenu.View(BandMenu.Page.HANDS, hand.getUUID(), 0);
        test.assertTrue(!BandMenu.snapshot(guest,view).getBoolean("owner"), "Guest saw another crew's command buttons");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD,16));
        test.assertTrue(BandService.hire(guest,second,InteractionHand.MAIN_HAND), "Member could not create own crew");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        var menu = new BandMenu(100,BandMenu.snapshot(guest,view));
        test.assertTrue(menu.rows().size()==1 && menu.selected().getUUID("id").equals(second.getUUID()), "Ledger leaked another hand");
        test.assertTrue(!BandService.action(guest,"dismiss",hand.getUUID(),"") && crew.hands.containsKey(hand.getUUID()),
                "Member dismissed the commander's hand");
        test.assertTrue(menu.stillValid(guest), "Held ledger closed");
        guest.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        test.assertTrue(!menu.stillValid(guest), "Ledger actions available without holding the ledger");
        test.succeed();
    }

    @GameTest(template = "crew_yard")
    public static void captainControlsPlayerAdministratorsFromLedger(GameTestHelper test) {
        var level = test.getLevel();
        var captain = new MenuTestPlayer(level, new GameProfile(UUID.randomUUID(), "AdminCaptain"));
        var editor = new MenuTestPlayer(level, new GameProfile(UUID.randomUUID(), "CrewEditor"));
        UUID member = UUID.randomUUID();
        var data = BandData.get(level);
        var crew = new BandData.Band(captain.getUUID());
        var editorCrew = new BandData.Band(editor.getUUID());
        crew.playerMembers.add(editor.getUUID());
        crew.playerMembers.add(member);
        data.add(crew);
        data.add(editorCrew);
        var follower = new BandData.Member("Follower", BandData.Profession.FARMHAND, BandData.TradeTheme.FIELD);
        follower.personalOrder = BandData.Order.FOLLOW;
        data.addHand(crew, UUID.randomUUID(), follower);
        captain.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        editor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));

        var grantView = new BandMenu.View(BandMenu.Page.PEOPLE, editor.getUUID(), 0);
        var access = new BandMenu(100, BandMenu.snapshot(captain, grantView));
        var sharedOrders = new BandMenu.View(BandMenu.Page.ORDERS, null, 0, captain.getUUID());
        test.assertTrue(!BandMenu.snapshot(editor, sharedOrders).hasUUID("crew")
                && access.selected().getString("role").equals("member"), "Regular members started with management permissions");
        captain.containerMenu = access;
        test.assertTrue(access.clickMenuButton(captain, BandMenu.SET_ADMIN_BUTTON), "Captain could not enable admin access");
        var granted = (BandMenu)captain.containerMenu;
        test.assertTrue(granted.selected().getString("role").equals("admin"), "Player roster did not refresh the admin role");
        var reloaded = BandData.load(data.save(NeoCivilCompat.REGISTRIES));
        test.assertTrue(reloaded.managed(editor.getUUID(), captain.getUUID()) != null, "Admin access was lost on world reload");

        editor.containerMenu = new BandMenu(101, BandMenu.snapshot(editor, new BandMenu.View(BandMenu.Page.ORDERS, null, 0)));
        var ownView = (BandMenu)editor.containerMenu;
        test.assertTrue(ownView.commander().equals(editor.getUUID()) && ownView.data.getBoolean("canSwitchCrew")
                && ownView.clickMenuButton(editor, BandMenu.SWITCH_CREW_BUTTON), "Editor could not switch to the delegated crew");
        var delegated = (BandMenu)editor.containerMenu;
        test.assertTrue(delegated.commander().equals(captain.getUUID()) && !delegated.data.getBoolean("owner"),
                "Switching crews granted captain permissions or opened the wrong crew");
        test.assertTrue(delegated.clickMenuButton(editor, BandMenu.Page.ORDERS.ordinal()), "Editor could not open crew orders");
        var orders = (BandMenu)editor.containerMenu;
        test.assertTrue(orders.clickMenuButton(editor, BandMenu.FOLLOW_COMBAT_BUTTON) && crew.followCombat && !editorCrew.followCombat,
                "Editor could not change combat orders on the selected crew");
        UUID ownerId = captain.getUUID();
        test.assertTrue(!BandService.action(editor, ownerId, "set_admin", member, "true")
                && !BandService.action(editor, ownerId, "kick", member, "")
                && !BandService.action(editor, ownerId, "transfer", editor.getUUID(), "")
                && !BandService.action(editor, ownerId, "clear_box", null, ""),
                "A delegated editor bypassed captain-only controls");

        var staleOrders = (BandMenu)editor.containerMenu;
        test.assertTrue(granted.clickMenuButton(captain, BandMenu.SET_ADMIN_BUTTON), "Captain could not revoke admin access");
        test.assertTrue(crew.playerMembers.contains(editor.getUUID()) && !crew.isAdministrator(editor.getUUID())
                && ((BandMenu)captain.containerMenu).selected().getString("role").equals("member"),
                "Revocation removed the player or did not update the roster");
        test.assertTrue(!staleOrders.stillValid(editor) && !staleOrders.clickMenuButton(editor, BandMenu.FOLLOW_COMBAT_BUTTON)
                && !BandService.action(editor, ownerId, "order", null, "STAY") && crew.followCombat && !editorCrew.followCombat,
                "An already-open ledger changed a crew after permissions were revoked");
        test.succeed();
    }

    @GameTest(template = "crew_yard")
    public static void ordinaryVillagerAndCrewRegistries(GameTestHelper test) {
        var level = test.getLevel();
        var farmer = test.spawn(EntityType.VILLAGER, new BlockPos(5,1,5));
        farmer.setVillagerData(farmer.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
        var offers = farmer.getOffers();
        test.assertTrue(farmer instanceof HandEntity && !offers.isEmpty(), "Villager lost crew support or its farm trades");
        test.assertTrue(farmer.getName().getContents() instanceof TranslatableContents name
                && name.getKey().equals("hand.bandfolk.villager"),
                "A hand outside a village still displayed the vanilla villager name");
        var child = farmer.getBreedOffspring(level, farmer);
        test.assertTrue(child instanceof HandEntity && child.getType() == EntityType.VILLAGER,
                "A naturally bred villager does not support the crew ledger");
        test.assertTrue(((SpawnEggItem)Items.VILLAGER_SPAWN_EGG).getType(ItemStack.EMPTY) == EntityType.VILLAGER
                && !BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.fromNamespaceAndPath("bandfolk", "hand"))
                && !BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("bandfolk", "hand_spawn_egg")),
                "Bandfolk still registers a separate entity or egg");
        var willing = (HandEntity)farmer;
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Recruiter"));
        owner.setPos(farmer.position());
        var egg = new ItemStack(Items.VILLAGER_SPAWN_EGG);
        owner.setItemInHand(InteractionHand.MAIN_HAND, egg);
        var floor = test.absolutePos(new BlockPos(7,0,6));
        var eggClick = new UseOnContext(owner, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false));
        test.assertTrue(egg.getItem().useOn(eggClick).consumesAction(), "The villager egg stopped working");
        var spawned = level.getEntitiesOfClass(HandEntity.class, new AABB(floor.above()).inflate(0.25));
        test.assertTrue(spawned.size() == 1 && spawned.get(0).getName().getContents() instanceof TranslatableContents name
                && name.getKey().equals("hand.bandfolk.villager"), "The original egg did not spawn a hand");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 16));
        willing.setProfession(BandData.Profession.TRADER);
        test.assertTrue(!BandService.hire(owner, willing, InteractionHand.MAIN_HAND),
                "A villager born outside a village could be recruited");
        BandServiceTests.previouslyHired(willing);
        test.assertTrue(willing.getName().getContents() instanceof TranslatableContents name
                && name.getKey().equals("hand.bandfolk.villager"), "A former crew hand lost its identity outside the village");
        test.assertTrue(BandService.hire(owner, willing, InteractionHand.MAIN_HAND) && willing.getOffers() != offers,
                "Crew trader did not switch to the crew catalog");
        test.assertTrue(willing.saveWithoutId(new CompoundTag()).getCompound("Offers").equals(net.minecraft.world.item.trading.MerchantOffers.CODEC.encodeStart(test.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), offers).getOrThrow()),
                "Saving a crew trader overwrote its vanilla offers");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Bandfolk.LEDGER.get()));
        test.assertTrue(BandService.action(owner, "dismiss", willing.getUUID(), "") && willing.getOffers() == offers,
                "Dismissal did not restore the villager's original offers");
        for (var id : java.util.List.of("ledger","seal")) {
            test.assertTrue(level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "bandfolk", id)).isPresent(), "Missing survival recipe " + id);
        }
        test.succeed();
    }
}
