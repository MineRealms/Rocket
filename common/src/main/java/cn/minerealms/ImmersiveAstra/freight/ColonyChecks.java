package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;
import static cn.minerealms.ImmersiveAstra.freight.ColonyPlan.Phase;

/** Exercises the receipt boundary with real registered materials. No test charters enter the world's ledger. */
public final class ColonyChecks {
    private ColonyChecks() {}
    public static void colonyOrders(GameTestHelper test) {
        UUID actor=UUID.randomUUID(),home=UUID.randomUUID(),away=UUID.randomUUID(),id=UUID.randomUUID();
        var pos=test.absolutePos(new BlockPos(1,1,1));
        var port=new FreightPort(id,actor,new FreightAddress(test.getLevel(),pos),false,()->{});
        var root=new CompoundTag();
        root.putUUID("Owner",actor);
        root.putUUID("Home",home);
        root.putString("Phase","EXCHANGE");
        var bus=new CompoundTag();
        bus.putUUID("Port",id);
        var bindings=new ListTag();
        bindings.add(bus);
        root.put("Receivers",bindings);
        var saved=new ListTag();
        saved.add(root);
        var book=new FreightData().colonies;
        book.load(saved);
        var inbound=route(home,null,"mars",home,"earth");
        var tubes=stack("immersiveastra:geo_mars_09",6);
        port.stock.setStackInSlot(0,tubes.copy());
        port.sealed=true;
        book.accepted(inbound,port,tubes,6);
        port.sealed=false;
        book.accepted(route(home,null,"earth",home,"earth"),port,tubes,6);
        book.accepted(route(away,null,"mars",away,"earth"),port,tubes,6);
        test.assertTrue(port.stock.getStackInSlot(0).getCount()==6,"sealed, local and foreign ignored");
        book.accepted(inbound,port,tubes,1);
        test.assertTrue(port.stock.getStackInSlot(0).getCount()==5,"partial signing limited to one");
        var restored=new FreightData().colonies;
        restored.load(book.save());
        var savedCharter = restored.owners.get(actor);
        var material = "immersiveastra:geo_mars_09";
        port.present = false;
        restored.accepted(inbound,port,tubes,5);
        port.present = true;
        savedCharter.receivers.remove(id);
        restored.accepted(inbound,port,tubes,5);
        test.assertTrue(savedCharter.plan.due(material)==3 && port.stock.getStackInSlot(0).getCount()==5,
                "Detached or unregistered receiver consumed the rest of a partial shipment");
        savedCharter.receivers.add(id);
        restored.accepted(inbound,port,tubes,5);
        restored.accepted(inbound,port,tubes,5);
        test.assertTrue(port.stock.getStackInSlot(0).getCount()==2,"restore should only consume the remaining three");
        for(var phase:new Phase[]{Phase.EXCHANGE,Phase.CRYOGENICS,Phase.HABITAT}) {
            for(var need:phase.needs) {
                var cargo=stack(need.item(),need.count());
                port.stock.setStackInSlot(1,cargo.copy());
                restored.accepted(inbound,port,cargo,need.count());
                if(!need.item().endsWith("mars_09"))
                    test.assertTrue(port.stock.getStackInSlot(1).isEmpty(),"missing installation "+need.item());
            }
        }
        var drill=restored.save();
        test.assertTrue(drill.getCompound(0).getString("Phase").equals("RESILIENCE"),"UV trial reached");
        var plan=new ColonyPlan(home);
        plan.phase=Phase.RESILIENCE;
        test.assertTrue(!plan.generate(home,9999) && !plan.accepts(null,"mars",home,"earth"),"unarmed trial");
        plan.trial=true;
        test.assertTrue(!plan.generate(away,9999) && !plan.made(home,"assembler/other"),"no forged work");
        for(var need:Phase.RESILIENCE.needs)plan.record(need.item(),need.count(),"earth");
        plan.generate(home,ColonyPlan.REQUIRED_EU);
        plan.made(home,"centrifuge/planetary/saturn_rings/ice_wash");
        plan.made(home,"centrifuge/planetary/enceladus/coolant_recovery");
        test.assertTrue(!plan.made(home,"centrifuge/planetary/enceladus/coolant_recovery")
                && plan.phase==Phase.RESILIENCE,"duplicate operation must not advance");
        plan.made(home,"assembly_line/planetary/uv/krypton_cell");
        test.assertTrue(plan.phase==Phase.AUTONOMOUS && !plan.select(home,"mars")
                && !plan.select(away,"earth") && plan.select(away,"mars"),"independent second station");
        plan.made(away,"forming_press/industry/ev/pressure_laminate");
        test.assertTrue(plan.importFromEarth(away,"immersiveastra:earth") && plan.production==0,"Earth imports reset proof");
        test.assertTrue(!plan.importFromEarth(away,"immersiveastra:earth")
                && !plan.accepts(away,"mars",null,"venus"),"Late imports must suspend new orders until proof is rebuilt");
        plan.made(away,"forming_press/industry/ev/pressure_laminate");
        plan.made(away,"assembly_line/industry/luv/cryogenic_manifold");
        plan.made(away,"assembly_line/heavy_elevator/rail_laminate");
        test.assertTrue(plan.accepts(away,"mars",null,"venus") && !plan.accepts(away,"mars",null,"earth")
                && !plan.accepts(home,"mars",null,"venus"),"source and destination constraints");
        var extension=restored.save();
        var tag=extension.getCompound(0);
        tag.putString("Phase","EXPEDITION");
        tag.putUUID("Second",away);
        tag.putString("Body","immersiveastra:mars");
        tag.putInt("Made",7);
        restored.load(extension);
        var outbound=route(away,away,"mars",null,"venus");
        for(var need:Phase.EXPEDITION.needs) {
            var cargo=stack(need.item(),need.count());
            port.stock.setStackInSlot(1,cargo.copy());
            restored.accepted(outbound,port,cargo,need.count());
            test.assertTrue(port.stock.getStackInSlot(1).isEmpty()!=need.item().endsWith("environmental_service"),
                    "only deployable equipment remains in inventory");
        }
        var repeat=new FreightData().colonies;
        repeat.load(restored.save());
        var result=repeat.save().getCompound(0);
        test.assertTrue(result.getString("Phase").equals("COMMISSION") && result.contains("Landing"),
                "delivery alone must not commission an outpost");
        var level = test.getLevel();
        var station = pos.east();
        cn.minerealms.ImmersiveAstra.environment.industry.ServiceGameTests.prepareOutpost(test, station, actor);
        level.setBlockAndUpdate(station.above(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState());
        test.assertTrue(!repeat.commission(level, actor, station), "A disabled station accepted deployment");
        level.removeBlock(station.above(), false);
        test.assertTrue(!repeat.commission(level, UUID.randomUUID(), station)
                && repeat.commission(level, actor, station) && !repeat.commission(level, actor, station),
                "Commission must succeed exactly once for the owner");
        var settled = new FreightData().colonies;
        settled.load(repeat.save());
        test.assertTrue(settled.save().getCompound(0).getString("Phase").equals("SETTLED")
                && !settled.commission(level, actor, station), "Repeated deployment after save");
        relocation(test, pos);
        panel(test, pos, actor, home);
        test.succeed();
    }

    private static void relocation(GameTestHelper test, BlockPos pos) {
        UUID owner = UUID.randomUUID(), old = UUID.randomUUID(), next = UUID.randomUUID();
        var data = new FreightData();
        var plan = new ColonyPlan(UUID.randomUUID());
        plan.phase = Phase.AUTONOMOUS;
        var body = "immersiveastra:mars";
        test.assertTrue(plan.select(old, body), "Expected second port");
        plan.production = 7;
        plan.record("immersiveastra:pressure_laminate", 3, "immersiveastra:venus");
        var charter = new ColonyNetwork.Charter(plan);
        charter.landing = new FreightAddress(test.getLevel(), pos.east(8));
        data.colonies.owners.put(owner, charter);
        var bus = new FreightPort(UUID.randomUUID(), owner, new FreightAddress(test.getLevel(), pos), false, () -> {});
        var target = new InterplanetaryFreight.Endpoint(body, next);
        var remote = new InterplanetaryFreight.Endpoint(body, UUID.randomUUID());
        var surface = new InterplanetaryFreight.Endpoint("immersiveastra:venus", null);
        UUID ship = UUID.randomUUID();
        test.assertTrue(ColonyRelocation.usesStation(new InterplanetaryFreight.RoutePlan(ship, old, remote, surface), old, next)
                && ColonyRelocation.usesStation(new InterplanetaryFreight.RoutePlan(ship, next, remote, surface), old, next)
                && !ColonyRelocation.usesStation(new InterplanetaryFreight.RoutePlan(ship, remote.station(), remote, surface), old, next),
                "A ship can be based at either port without a cargo bus there");
        var price = ColonyRelocation.price();
        test.assertTrue(price.size() == 4 && price.stream().mapToInt(ItemStack::getCount).sum() == 13,
                "Relocation price must include the kit, rails, laminate and manifold");
        for (int slot = 0; slot < price.size(); slot++) bus.stock.setStackInSlot(slot, price.get(slot).copy());
        test.assertTrue(!ColonyRelocation.commit(data, owner, bus, old, target), "Unregistered bus");
        charter.receivers.add(bus.id);
        bus.sealed = true;
        test.assertTrue(!ColonyRelocation.commit(data, owner, bus, old, target), "Sealed bus");
        bus.sealed = false;
        test.assertTrue(!ColonyRelocation.commit(data, UUID.randomUUID(), bus, old, target)
                && !ColonyRelocation.commit(data, owner, bus, old, new InterplanetaryFreight.Endpoint("immersiveastra:venus", next))
                && !ColonyRelocation.commit(data, owner, bus, old, new InterplanetaryFreight.Endpoint(body, old))
                && !ColonyRelocation.commit(data, owner, bus, old, new InterplanetaryFreight.Endpoint(body, plan.home))
                && bus.containsShipment(price), "Owner, body, target or previous station validation");
        var missing = bus.stock.extractItem(3, 1, false);
        test.assertTrue(!ColonyRelocation.commit(data, owner, bus, old, target)
                && bus.containsShipment(price.subList(0, 3)) && plan.production == 7,
                "A missing kit must leave the complete bill and progress untouched");
        bus.stock.setStackInSlot(3, missing);
        bus.stock.setStackInSlot(4, stack("immersiveastra:pressure_laminate", 5));
        test.assertTrue(ColonyRelocation.commit(data, owner, bus, old, target)
                && bus.stock.getStackInSlot(4).getCount() == 5 && !bus.containsShipment(price)
                && next.equals(plan.secondary) && plan.production == 0 && plan.phase == Phase.EXPEDITION,
                "Exactly one payment and fresh manufacturing proof");
        var reopened = new FreightData();
        reopened.colonies.load(data.colonies.save());
        var after = reopened.colonies.owners.get(owner);
        for (int slot = 0; slot < price.size(); slot++) bus.stock.setStackInSlot(slot, price.get(slot).copy());
        test.assertTrue(!ColonyRelocation.commit(reopened, owner, bus, old, target)
                && bus.containsShipment(price) && next.equals(after.plan.secondary)
                && after.plan.due("immersiveastra:pressure_laminate") == 5
                && after.plan.destination.equals("immersiveastra:venus") && after.landing.equals(charter.landing)
                && after.receivers.equals(charter.receivers) && !after.plan.accepts(old, body, null, "immersiveastra:venus")
                && !after.plan.accepts(next, body, null, "immersiveastra:venus"),
                "Replay after reload, preserved deliveries and landing, no unauthorized route");
        after.plan.phase = Phase.SETTLED;
        test.assertTrue(ColonyRelocation.commit(reopened, owner, bus, next,
                new InterplanetaryFreight.Endpoint(body, UUID.randomUUID())) && after.plan.phase == Phase.SETTLED
                && !reopened.colonies.commission(test.getLevel(), owner, pos), "A settled project cannot commission twice");
    }

    private static void panel(GameTestHelper test, BlockPos pos, UUID actor, UUID home) {
        var level = test.getLevel();
        var data = FreightData.get(level.getServer());
        var player = cn.minerealms.ImmersiveAstra.environment.industry.ServiceGameTests.colonyTestPlayer(test, actor);
        // GameTest may embed the template in terrain. Keep the entire ray inside the fixture.
        level.removeBlock(pos.above(), false);
        level.removeBlock(pos.above(2), false);
        player.moveTo(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 0, 90);
        level.setBlockAndUpdate(pos, FreightBlocks.RECEIVE.get().defaultBlockState());
        var tile = (FreightPortBlockEntity) level.getBlockEntity(pos);
        tile.claim(actor);
        var empty = new ColonyPanel(player);
        test.assertTrue(empty.target != null && empty.target.pos().equals(pos),
                "Expected receiver " + pos + ", server ray hit " + empty.target);
        test.assertTrue(empty.snapshot().getString("Phase").isEmpty() && empty.apply("subscribe") != null,
                "A player without a project registered a bus");
        var charter = new ColonyNetwork.Charter(new ColonyPlan(home));
        charter.plan.record("immersiveastra:geo_mars_09", 2, "earth");
        charter.receivers.add(tile.port().id);
        data.colonies.owners.put(actor, charter);
        try {
            var view = new ColonyPanel(player);
            var tag = view.snapshot();
            test.assertTrue(tag.getBoolean("Registered") && tag.getInt("Receivers") == 1
                    && tag.getList("Needs", 10).getCompound(0).getInt("Paid") == 2
                    && tag.getCompound("Errors").contains("subscribe")
                    && !tag.getCompound("Errors").contains("release"), "Panel status disagrees with the freight book: " + tag);
            test.assertTrue(view.apply("drill") != null && view.apply("deploy") != null
                    && view.apply("release") == null && view.apply("release") != null,
                    "Panel accepted a locked stage or replayed a release");
            charter.receivers.add(tile.port().id);
            var previous = view.focus();
            level.removeBlock(pos, false);
            level.setBlockAndUpdate(pos, FreightBlocks.RECEIVE.get().defaultBlockState());
            ((FreightPortBlockEntity) level.getBlockEntity(pos)).claim(actor);
            test.assertTrue(!previous.equals(new ColonyPanel(player).focus()),
                    "A rebuilt receiver accepted an old confirmation");
            player.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + 9.5, 180, 0);
            var distant = new ColonyPanel(player);
            test.assertTrue(distant.apply("release") != null && distant.apply("clear") == null
                    && charter.receivers.isEmpty() && charter.plan.due("immersiveastra:geo_mars_09") == 2,
                    "Range validation or preservation of installed cargo failed");
        } finally {
            data.colonies.owners.remove(actor);
            level.removeBlock(pos, false);
        }
    }

    private static ItemStack stack(String id,int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(
                ()->new IllegalStateException("Missing bill item "+id)),count);
    }
    private static InterplanetaryFreight.RoutePlan route(UUID home,UUID from,String origin,UUID to,String destination) {
        return new InterplanetaryFreight.RoutePlan(UUID.randomUUID(),home,
                new InterplanetaryFreight.Endpoint("immersiveastra:"+origin,from),
                new InterplanetaryFreight.Endpoint("immersiveastra:"+destination,to));
    }
}
