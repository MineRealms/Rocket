package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;

public final class BaseTrial {
    private final BandData.Band band;
    private SimpleTieredMachine machine;
    private final boolean cycle=Boolean.getBoolean("astra.colonyTrial");
    private final boolean midFlight=cycle && Boolean.getBoolean("astra.flightOnly");
    private Container mine,emergency;
    private PathfinderMob electrician;
    private final boolean growth=Boolean.getBoolean("astra.growthTrial");
    private boolean arrived,advance;
    private final boolean founding=Boolean.getBoolean("astra.settlementTrial");
    private HandEntity passenger;
    // In the restart variant the surveyed lunar site starts entirely empty.
    private final boolean pioneers=founding && midFlight;
    private boolean energized;
    private ColonyTrial colonies;
    private final boolean expand=Boolean.getBoolean("astra.expansionTrial");
    private final BlockPos selected;
    private boolean shorted,supplied,commissioned,obstacle,yielded;
    private final Container stock,out;
    private final ServerLevel moon;
    private final BlockPos center;
    private final HandEntity builder,runner;
    private final PathfinderMob resident;
    private boolean restored,blocked,reported,reactivated;

    public BaseTrial(ServerLevel space,ServerLevel moon,UUID id,BlockPos a,BlockPos b) {
        this.moon=moon;
        band=new BandData.Band(id);
        BandData.get(space).add(band);
        pad(space,a);
        pad(moon,b);
        stock=barrel(space,a.west(4));
        stock.setItem(0,new ItemStack(Items.IRON_BLOCK,11));
        if (!cycle) stock.setItem(1,new ItemStack(Items.IRON_INGOT,9));
        out=barrel(moon,b.west());
        selected=a.west(2).north(2);
        if (expand) {
            var chief=player(space);
            chief.moveTo(a.west(5),0,0);
            space.addNewPlayer(chief);
            stock.setItem(2,new ItemStack(GTMachines.COMPRESSOR[1].getBlock()));
            space.setBlockAndUpdate(selected.below(),Blocks.IRON_ORE.defaultBlockState());
            space.setBlockAndUpdate(selected.west().below(),Blocks.IRON_ORE.defaultBlockState());
        } else {
            space.setBlockAndUpdate(a.west(2),GTMachines.COMPRESSOR[1].defaultBlockState());
            machine=(SimpleTieredMachine)MetaMachine.getMachine(space,a.west(2));
            machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
        }
        runner=crew(space,a.south(2));
        builder=pioneers?crew(space,a.east(2)):crew(moon,b.south(2));
        if (pioneers) builder.restrictTo(a.east(2),1);
        var type=ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse("immersiveastra:lunar_villager"));
        var player=player(moon);
        if (pioneers) {
            resident=null;
            player.moveTo(b.north(),0,0);
            if (ColonyGrowth.population(moon,band,b)!=0) throw new IllegalStateException("nonempty new site");
        } else {
            resident=(PathfinderMob)type.create(moon);
            resident.moveTo(b.north(),0,0);
            resident.restrictTo(b.north(),cycle?1:3);
            resident.setPersistenceRequired();
            moon.addFreshEntity(resident);
            player.moveTo(resident.position());
            String result=Response.enlist(player,band,resident,true);
            if(!resident.getPersistentData().contains(Response.KEY)) throw new IllegalStateException(result);
        }
        bind(space,a.west(4),"仓库");
        if (founding) {
            passenger=crew(space,a.east());
            passenger.restrictTo(a.east(),1);
            bind(space,a.west(4),"移民 1");
        }
        if (expand) {
            bind(space,a.west(2).south(2).below(),"厂址");
            bind(space,selected.below(),"厂址");
            bind(space,a,"供给 1 8");
        } else {
            bind(space,a.west(2),"机器");
            bind(space,a,"外运 1 8");
        }
        bind(moon,b.west(),"仓库");
        bind(moon,b,expand?"需求 0 0 8":"入库 0 0 8");
        center=b.south(5);
        if (expand) {
            bind(moon,center.east(4).below(),"厂址");
            bind(moon,center.below(),"厂址");
            bind(moon,b.west(),founding?(midFlight?"开拓 平台 2 7":"开拓 平台 5 7"):growth?"拓建 平台 3 7":"拓建 平台 2 7");
        } else {
            bind(moon,center.below(),"建设 平台 7");
            moon.setBlockAndUpdate(center,Blocks.OBSIDIAN.defaultBlockState());
        }
        if (expand) {
            bind(space,a.south(),"供给 1 6");
            bind(space,a.west(4),growth?"扩产 自动 LV 1 9":"扩产 自动 LV 11 9");
            if (growth) {
                // The outage drill later enlists two additional pump engineers on the Moon.
                develop(moon,founding && !midFlight?"3 3 60":"3 1 60");
                develop(space,"5 12 60");
            }
            if (cycle) {
                mine=barrel(space,a.west(4).north(2));
                mine.setItem(0,new ItemStack(Items.IRON_INGOT,9));
                bind(space,a.west(4).north(2),"采收 9 9 9");
                emergency=barrel(space,a.west(3).south(2));
                bind(space,a.west(3).south(2),"应急箱");
                emergency.setItem(0,ResponseChecks.cell());
                electrician=(PathfinderMob)type.create(space);
                electrician.moveTo(a.west(3).south(),0,0);
                electrician.setItemSlot(EquipmentSlot.CHEST,MoonOrderCheck.suit());
                electrician.setPersistenceRequired();
                space.addFreshEntity(electrician);
                var issuer=player(space);
                issuer.moveTo(electrician.position());
                String joined=Response.enlist(issuer,band,electrician,true);
                if (!electrician.getPersistentData().contains(Response.KEY)) throw new IllegalStateException(joined);
            }
            if (Boolean.getBoolean("astra.contractTrial")) {
                for (var words:List.of("合同 报价 1 2 1 45","合同 报价 4 2 2 60","合同 签订 2 10 40 5")) {
                    String result=FreightTerms.configure(band,band.commander,words.split(" "),space.getGameTime());
                    if (!result.startsWith("已报价") && !result.startsWith("合同有效")) throw new AssertionError(result);
                }
            }
            PlanetSupply.configure(player,band,new String[]{"基地","联运","开"});
        }
    }

    private void develop(ServerLevel level,String setting) {
        var text=PlanetSupply.configure(player(level),band,("基地 发展 "+setting).split(" "));
        if (!text.startsWith("已开启规则")) throw new IllegalStateException(text);
    }

    private FakePlayer player(ServerLevel level) {
        return new FakePlayer(level,new GameProfile(band.commander,"FreightQA"));
    }

    private void bind(ServerLevel level,BlockPos pos,String cmd) {
        var p=player(level);
        p.moveTo(pos.above(),0,90);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(cmd.startsWith("采收")?Items.IRON_INGOT:Items.IRON_BLOCK));
        var result=PlanetSupply.register(p,band,("基地 "+cmd).split(" "),new BlockHitResult(pos.getCenter(),Direction.UP,pos,false));
        if (!result.startsWith("基地已登记") && !result.startsWith("工厂运行")) throw new IllegalStateException(result);
    }

    private HandEntity crew(ServerLevel level,BlockPos pos) {
        var mob=CrewOrderTests.hand(level,band,pos,BandData.Profession.FARMHAND);
        mob.setItemSlot(EquipmentSlot.CHEST,MoonOrderCheck.suit());
        return mob;
    }

    private static Container barrel(ServerLevel level,BlockPos pos) {
        level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        return (Container)level.getBlockEntity(pos);
    }

    private static void pad(ServerLevel level,BlockPos at) {
        for (var floor:BlockPos.betweenClosed(at.offset(-6,-1,-4),at.offset(6,-1,8))) {
            level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            for(int y=1;y<5;y++) if(!floor.above(y).equals(at) && !(Boolean.getBoolean("astra.expansionTrial") && floor.above(y).equals(at.south())))level.setBlockAndUpdate(floor.above(y),Blocks.AIR.defaultBlockState());
        }
    }

    public static void reloaded(ServerLevel moon,UUID owner,BlockPos b) {
        var rules=BandData.get(moon).owned(owner).workOrder.getCompound("Office").getList("Rules",10);
        if (Boolean.getBoolean("astra.contractTrial")) {
            var terms=rules.getCompound(1).getCompound("Terms");
            if (terms.getLong("Accepted")!=10 || terms.getLong("Spent")!=40
                    || rules.getCompound(3).getLong("Fulfilled")!=10) throw new AssertionError("Lost contract "+terms);
            LogUtils.getLogger().info("CONTRACT50_RELOAD_OK signed=10 spent=40 oneRetained=1");
        }
        if (BandData.get(moon).owned(owner).workOrder.getCompound("Job").getBoolean("Active") || !rules.getCompound(2).getBoolean("Done") || rules.getCompound(1).getLong("Stored")!=9)
            throw new IllegalStateException("lost work progress");
        var band=BandData.get(moon).owned(owner);
        var point=band.workOrder.getCompound("Office").getCompound("Bases")
                .getCompound("gcyr:overworld_orbit").getCompound("机器");
        var orbit=moon.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,ResourceLocation.parse(point.getString("World"))));
        var at=PlanetSupply.pos(point);
        if (orbit==null || !PlanetSupply.claimed(band,orbit,at))
            throw new IllegalStateException("missing orbital machine claim");
        // Arrival leases expire. Simulate returning to the site after boot,
        // then inspect the persisted GT block instead of requiring a permanent chunk loader.
        if (Boolean.getBoolean("astra.settlementTrial")) {
            var town=rules.getCompound(2);
            var id=town.getUUID("LastMigrant");
            int expected=Boolean.getBoolean("astra.flightOnly")?2:1;
            if (town.getInt("Moved")!=expected || !town.hasUUID("Processed") || town.contains("Passengers")
                    || !(moon.getEntity(id) instanceof HandEntity) || orbit.getEntity(id)!=null || !band.hands.containsKey(id))
                throw new IllegalStateException("passenger did not persist "+town);
            if (expected==2) {
                int home=0,settled=0;
                for (var member:band.hands.keySet()) {
                    if (moon.getEntity(member) instanceof HandEntity) settled++;
                    if (orbit.getEntity(member) instanceof HandEntity) home++;
                    if (moon.getEntity(member)!=null && orbit.getEntity(member)!=null)
                        throw new IllegalStateException("duplicated passenger "+member);
                }
                if (home!=1 || settled!=2 || band.hands.size()!=3 || rules.getCompound(1).getLong("Assisted")!=0)
                    throw new IllegalStateException("empty-site ledger "+home+"/"+settled);
                LogUtils.getLogger().info("SETTLEMENT18_PIONEERS_OK initial=0 home=1 landed=2 unloaded=9");
            }
            LogUtils.getLogger().info("SETTLEMENT18_RELOAD_OK moved={} id={} debits=1",expected,id);
        }
        boolean resident=orbit.hasChunkAt(at);
        orbit.getChunkAt(at);
        if (!orbit.getBlockState(at).is(GTMachines.COMPRESSOR[1].getBlock())
                || !(MetaMachine.getMachine(orbit,at) instanceof SimpleTieredMachine))
            throw new IllegalStateException("missing commissioned compressor "+at);
        LogUtils.getLogger().info("COLONY15_MACHINE_OK activeBeforeVisit={} at={}",resident,at);
        var player=new FakePlayer(orbit,new GameProfile(owner,"FreightQA"));
        player.moveTo(at.above(),0,90);
        var hit=new BlockHitResult(at.getCenter(),Direction.UP,at,false);
        var result=PlanetSupply.register(player,band,new String[]{"基地","机器2"},hit);
        if (!result.startsWith("该设备已登记")) throw new IllegalStateException("duplicate binding "+result);
        var other=new BandData.Band(UUID.randomUUID());
        var visitor=new FakePlayer(orbit,new GameProfile(other.commander,"OtherCrew"));
        visitor.moveTo(at.above(),0,90);
        if (Response.bind(visitor,other,"机器2",hit)==null || other.workOrder.contains("机器2"))
            throw new IllegalStateException("other crew took orbital machine");
        if (Boolean.getBoolean("astra.colonyTrial")) {
            var collector=PlanetSupply.pos(rules.getCompound(5).getCompound("Destination"));
            orbit.getChunkAt(collector);
            if (!PlanetSupply.claimed(band,orbit,collector) || PlanetSupply.store(orbit,band,collector)==null
                    || PlanetSupply.store(orbit,other,collector)!=null)
                throw new IllegalStateException("restored collector ownership");
            LogUtils.getLogger().info("COLONY16_COLLECTOR_OK owner=allowed otherCrew=blocked");
        }
        LogUtils.getLogger().info("PLANET14_CLAIM_OK repeated=blocked otherCrew=blocked");
        var center=b.south(5);
        for (var pos:BlockPos.betweenClosed(center.offset(-1,0,-1),center.offset(1,0,1)))
            if (!moon.getBlockState(pos).is(Blocks.IRON_BLOCK))throw new IllegalStateException("lost platform");
    }

    public boolean step(int tick) {
        var book=band.workOrder;
        if (cycle && !midFlight && colonies==null && tick>=320) colonies=new ColonyTrial(band,moon,center.north(5));
        boolean ready=colonies==null || colonies.step(tick);
        if (tick%150==0) LogUtils.getLogger().info("PLANET14_CREW origin={} age={} ground={} path={} health={} supply={} bags={} {} oxygen={}",
                runner.position(),runner.tickCount,runner.onGround(),runner.getNavigation().isDone(),runner.getHealth(),
                stock.countItem(Items.IRON_BLOCK),runner.jobs.freight,builder.jobs.freight,CrewSpace.air(runner));
        var office=book.getCompound("Office");
        var rules=office.getList("Rules",10);
        var build=rules.getCompound(2);
        var received=rules.getCompound(1);
        if (expand) {
            var expansion=rules.getCompound(4);
            if (founding && !arrived) {
                if (build.getInt("Moved")>0) {
                    var id=build.getUUID("LastMigrant");
                    if (!advance || received.getLong("Signed")!=10 || build.getInt("Moved")!=1
                            || !(moon.getEntity(id) instanceof HandEntity h) || !band.hands.containsKey(id)
                            || CrewSpace.air(h)<60 || build.contains("Passengers"))
                        throw new IllegalStateException("unsigned or duplicate arrival "+build);
                    arrived=true;
                    passenger=h;
                    LogUtils.getLogger().info("SETTLEMENT18_ARRIVAL_OK uuid={} signed=10 moved=1",id);
                } else if (build.contains("Center") || build.getInt("Placed")!=0) {
                    throw new IllegalStateException("built without immigration");
                } else if (received.getInt("Changes")==1 && !advance) {
                    if (pioneers ? ColonyGrowth.population(moon,band,center)!=0 : !ColonyGrowth.staging(build)
                            || build.getCompound("Development").getInt("People")!=2)
                        throw new IllegalStateException("missing charter staging "+build);
                    advance=true;
                    LogUtils.getLogger().info("GROWTH17_ROUTE_OK signed=0 reservedBeforeArrival=9 crew={} threshold={}",pioneers?0:2,build.getInt("Population"));
                }
                if (tick%160==0) LogUtils.getLogger().info("SETTLEMENT18_STATUS {} hand={} {}",ColonyCharter.report(office),passenger.blockPosition(),build.getCompound("Passengers"));
            }
            if (growth && !founding && !arrived) {
                if (build.contains("Center") || build.getInt("Placed")>0) throw new IllegalStateException("premature build");
                if (received.getInt("Changes")==1) {
                    if (!ColonyGrowth.staging(build) || build.getCompound("Development").getInt("People")!=2)
                        throw new IllegalStateException("expected advance material request "+build);
                    var at=center.south(2).east(3);
                    var third=(PathfinderMob)resident.getType().create(moon);
                    third.setPersistenceRequired();
                    third.moveTo(at,0,0);
                    third.restrictTo(at,1);
                    moon.addFreshEntity(third);
                    var captain=player(moon);
                    captain.moveTo(third.position());
                    var joined=Response.enlist(captain,band,third,true);
                    if (!third.getPersistentData().contains(Response.KEY)) throw new IllegalStateException(joined);
                    arrived=true;
                    LogUtils.getLogger().info("GROWTH17_ROUTE_OK signed=0 reservedBeforeArrival=9 crew=2 threshold=3");
                }
            }
            if (!shorted && expansion.getString("Note").startsWith("缺 ")) {
                if (stock.countItem(GTMachines.COMPRESSOR[1].getBlock().asItem())!=1)
                    throw new IllegalStateException("machine taken during cable shortage");
                if (growth) {
                    int line=ColonyGrowth.expansion(expansion,moon.getGameTime());
                    if (line!=12*expansion.getCompound("Development").getInt("People") || line<12 || stock.countItem(Items.IRON_BLOCK)!=11 || expansion.getInt("Threshold")!=1)
                        throw new IllegalStateException("expected anticipatory expansion "+expansion);
                    LogUtils.getLogger().info("GROWTH17_EXPANSION_OK normal=1 available=10 forecast={}",line);
                }
                shorted=true;
                LogUtils.getLogger().info("COLONY15_SHORTAGE_OK stopped before taking a machine");
            }
            if (shorted && !supplied && tick>=180) {
                stock.setItem(3,new ItemStack(LinePlan.resolve("gtceu:tin_double_cable")));
                if (electrician!=null && Boolean.getBoolean("astra.contractTrial")) {
                    electrician.getNavigation().stop();
                    electrician.moveTo(selected,0,0);
                    LogUtils.getLogger().info("COLONY50_OCCUPIED worker={} cell={}",electrician.getUUID(),selected);
                }
                supplied=true;
            }
            if (electrician!=null && !yielded && supplied && !commissioned
                    && "让出工位".equals(electrician.getPersistentData().getCompound(Response.KEY).getString("Task"))) {
                yielded=true;
                LogUtils.getLogger().info("COLONY50_YIELD tick={} worker={}",tick,electrician.getUUID());
            }
            if (!commissioned && expansion.getBoolean("Done")) {
                var orbit=(ServerLevel)runner.level();
                if (!shorted || !supplied || !PlanetSupply.claimed(band,orbit,selected)
                        || !(MetaMachine.getMachine(orbit,selected) instanceof SimpleTieredMachine result))
                    throw new IllegalStateException("selection or commissioning failed "+expansion);
                if (electrician!=null && Boolean.getBoolean("astra.contractTrial")) {
                    if (new net.minecraft.world.phys.AABB(selected).intersects(electrician.getBoundingBox()))
                        throw new IllegalStateException("Machine installed on volunteer");
                    LogUtils.getLogger().info("COLONY50_CLEAR_OK worker={} cell={} at={}",electrician.getUUID(),selected,electrician.position());
                }
                machine=result;
                if (!cycle) machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
                else if (machine.energyContainer.getEnergyStored()!=0) throw new IllegalStateException("test machine should start offline");
                commissioned=true;
                LogUtils.getLogger().info("COLONY15_EXPANSION_OK plots=2 ore=2 compressor=true cable=true location={}",selected);
            }
        }
        if (cycle && commissioned && !energized && book.getCompound("ResponseLog").getLong("EU")>0) {
            if (!emergency.isEmpty() || book.getCompound("ResponseLog").getInt("Refills")!=1)
                throw new IllegalStateException("missing battery debit");
            energized=true;
            LogUtils.getLogger().info("COLONY16_POWER_OK zeroEU=true refill=1");
        }
        if (cycle && tick%200==0) LogUtils.getLogger().info("COLONY16_STATUS {} output={} power={}",
                Response.report(book),mine.countItem(Items.IRON_INGOT),machine==null?-1:machine.energyContainer.getEnergyStored());
        if (expand && !midFlight && !obstacle && build.contains("Center")) {
            if (growth && !arrived) throw new IllegalStateException("built without population");
            if (center.asLong()!=build.getLong("Center")) throw new IllegalStateException("selected the longer haul");
            moon.setBlockAndUpdate(center,Blocks.OBSIDIAN.defaultBlockState());
            obstacle=true;
            LogUtils.getLogger().info("COLONY15_SETTLE_OK staff={} plots=2 selected={}",build.getInt("Population"),center);
        }
        if (tick%150==0) LogUtils.getLogger().info("COLONY15_BUILDER age={} alive={} status={} assigned={} hunger={} brain={} health={} oxygen={} freight={} toolNext={} clock={}",
                builder.tickCount,builder.isAlive(),band.effectiveOrder(builder.getUUID()),CrewOrder.assigned(moon,builder),
                builder.hunger(),builder.isNoAi(),builder.getHealth(),CrewSpace.air(builder),builder.jobs.freight,
                builder.jobs.dispatchAfter,moon.getGameTime());
        if (tick%150==0) LogUtils.getLogger().info("PLANET14_STATUS {} {} factory={} builder={} resident={} material={} delivered={}",
                FactoryOffice.report(office),FactoryFleet.summary(book.getCompound("Job")),runner.blockPosition(),
                builder.blockPosition(),resident==null?"none":resident.blockPosition(),stock,out);
        if (build.getInt("Placed")>0 && !restored) {
            var copy=BandData.load(BandData.get(moon).save(new net.minecraft.nbt.CompoundTag())).owned(band.commander).workOrder;
            if (!copy.equals(book))throw new IllegalStateException("build save lost state");
            book.put("Job",copy.getCompound("Job").copy());
            book.put("Office",copy.getCompound("Office").copy());
            restored=true;
        }
        if (build.getString("Note").contains("工地受阻") && build.getInt("Placed")==8 && !blocked) {
            if (!moon.getBlockState(center).is(Blocks.OBSIDIAN) || out.countItem(Items.IRON_BLOCK)!=1)
                throw new IllegalStateException("unauthorized change or missing material");
            moon.setBlockAndUpdate(center,Blocks.AIR.defaultBlockState());
            blocked=true;
            if (expand) builder.canUpdate(false);
            if (founding) passenger.canUpdate(false);
        }
        if (expand && blocked && !reactivated) {
            if (CrewOrder.assigned(moon,builder)) throw new IllegalStateException("assigned inactive builder");
            if (build.getString("Note").startsWith("等工区")) {
                if (out.countItem(Items.IRON_BLOCK)!=1) throw new IllegalStateException("missing refund");
                builder.canUpdate(true);
                if (founding) passenger.canUpdate(true);
                reactivated=true;
                LogUtils.getLogger().info("COLONY15_RESUME_OK inactive builder skipped, returning to site");
            }
        }
        if(!build.getBoolean("Done") || !ready)return false;
        for(var at:BlockPos.betweenClosed(center.offset(-1,0,-1),center.offset(1,0,1)))
            if(!moon.getBlockState(at).is(Blocks.IRON_BLOCK))throw new IllegalStateException("construction hole");
        if (!restored || !blocked || received.getLong("Stored")!=9 || received.getLong("Assisted")!=9
                || !out.isEmpty() || stock.countItem(Items.IRON_BLOCK)!=1 || stock.countItem(Items.IRON_INGOT)!=0
                || !builder.jobs.freight.isEmpty() || !runner.jobs.freight.isEmpty())
            throw new IllegalStateException("bad depot balance: receipt="+received+" refunded="+blocked
                    +" restored="+restored+" remaining="+stock.countItem(Items.IRON_BLOCK));
        if (expand && (!reactivated || !commissioned || received.getInt("Changes")!=1 || !received.hasUUID("Adviser")
                || !received.getUUID("Adviser").equals(resident.getUUID()))) throw new IllegalStateException("missing network reroute");
        if (cycle && (!energized || !mine.isEmpty())) throw new IllegalStateException("skipped supplies or no debit");
        if (reported) return true;
        reported=true;
        LogUtils.getLogger().info("PLANET14_BASE_OK reserve=1 processed=9 alienDelivered=9 built=9 retainedWall=1 restored=1");
        return true;
    }
}
