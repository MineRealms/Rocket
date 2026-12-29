package cn.minerealms.armory;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.registries.BuiltInRegistries;

final class ArmoryCheck {
    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void archive(ServerPlayer p, ServerPlayer guest) {
        var level = p.serverLevel();
        var at = new net.minecraft.core.BlockPos(0, 180, 0);
        p.setPos(.5, 180, 3.5);
        p.getAbilities().instabuild = false;
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Armory.item(Gear.STARFALL)));
        var click = new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),
                        net.minecraft.core.Direction.SOUTH, at, false));
        var desk = Armory.BLOCKS.get(Gear.ARCHIVE_DESK).get().defaultBlockState();
        var range = new net.minecraft.world.phys.AABB(at).inflate(10);
        var story = Armory.item(Gear.STARFALL);
        level.setBlockAndUpdate(at, desk);
        story.useOn(click);
        require(level.getEntitiesOfClass(Colossus.class, range).isEmpty(), "chapter skipped");
        level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.LODESTONE.defaultBlockState());
        story.useOn(click);
        require(Colossus.chapter(p) == 1, "legacy chapter");
        guest.setPos(.5, 180, -2.5);
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(story));
        story.useOn(new net.minecraft.world.item.context.UseOnContext(guest, InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),
                        net.minecraft.core.Direction.NORTH, at, false)));
        require(Colossus.chapter(guest) == 1, "guest chapter");
        level.setBlockAndUpdate(at, desk);
        level.setBlockAndUpdate(at.above(2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        story.useOn(click);
        require(level.getEntitiesOfClass(Colossus.class, range).isEmpty(), "blocked stage");
        level.removeBlock(at.above(2), false);
        story.useOn(click);
        story.useOn(click);
        var found = level.getEntitiesOfClass(Colossus.class, range);
        require(found.size() == 1, "one projection " + found.size());
        var echo = found.get(0);
        var hit = p.damageSources().playerAttack(p);
        require(!echo.hurt(guest.damageSources().playerAttack(guest), 10), "unregistered player");
        Colossus.open(guest, at);
        for (int i = 0; i < 200; i++) echo.tick();
        var timer = new net.minecraft.nbt.CompoundTag();
        echo.addAdditionalSaveData(timer);
        require(timer.getInt("Time") == 2100, "one missed outer bell");
        guest.setPos(.5, 180, -6.5);
        for (int i = 0; i < 200; i++) echo.tick();
        echo.addAdditionalSaveData(timer);
        require(timer.getInt("Time") == 1900, "teammate covered outer bell");
        require(!echo.hurt(p.damageSources().generic(), 100), "ambient damage");
        var relic = Armory.item(Gear.SHATTER_CROWN);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(relic));
        relic.useOn(click);
        for (int i = 0; i < 6; i++) {
            require(echo.hurt(i % 2 == 0 ? hit : guest.damageSources().playerAttack(guest), 100), "phase " + i);
            require(!echo.hurt(hit, 100), "hit throttle");
            for (int k = 0; k < 10; k++) echo.tick();
        }
        require(echo.shell() == 3 && echo.getHealth() == 30, "second blackout");
        var save = new net.minecraft.nbt.CompoundTag();
        echo.saveWithoutId(save);
        var copy = Platform.COLOSSUS.get().create(level);
        copy.load(save);
        require(copy.position().equals(echo.position()) && copy.shell() == 3 && copy.getHealth() == 30, "round reload");
        for (int i = 0; i < 3; i++) {
            require(copy.hurt(hit, 10), "ordinary route");
            for (int k = 0; k < 10; k++) copy.tick();
        }
        require(copy.shell() == 0 && copy.getHealth() == 30, "three seals");
        copy.discard();
        relic.useOn(click);
        require(echo.shell() == 0 && p.getMainHandItem().getCount() == 1, "relic retained");
        var used = new net.minecraft.nbt.CompoundTag();
        echo.addAdditionalSaveData(used);
        require(used.getBoolean("Used"), "crew choice not saved");
        for (int i=0; i<3; i++) {
            require(echo.hurt(hit,10), "finish");
            if (i<2) for (int k=0;k<10;k++) echo.tick();
        }
        require(guest.getPersistentData().getCompound("PlayerPersisted").getBoolean("mrarmory.lighthouse"), "party receipt");
        require(echo.isRemoved() && Colossus.chapter(p)==1 &&
                p.getPersistentData().getCompound("PlayerPersisted").getBoolean("mrarmory.lighthouse"), "receipt");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(story));
        story.useOn(click);
        var replay = level.getEntitiesOfClass(Colossus.class, range).get(0);
        p.setShiftKeyDown(true);
        story.useOn(click);
        p.setShiftKeyDown(false);
        require(replay.isRemoved(), "last member exit");
        story.useOn(click);
        replay = level.getEntitiesOfClass(Colossus.class, range).get(0);
        p.setPos(16, 180, 0);
        require(!replay.hurt(hit, 10), "out of range");
        for (int i = 0; i < 611 && !replay.isRemoved(); i++) replay.tick();
        require(replay.isRemoved(), "idle expiry");
        p.setPos(.5, 180, 3.5);
        story.useOn(click);
        replay = level.getEntitiesOfClass(Colossus.class, range).get(0);
        level.removeBlock(at, false);
        replay.tick();
        require(replay.isRemoved(), "orphan");
        System.out.println("STARFALL PASS chapter, obstruction, one echo, guest permissions, party bells, phase gates, reload, both endings, receipt, exit, expiry, desk cleanup");
    }

    private static void aurora(ServerPlayer p, ServerPlayer guest) {
        var level = p.serverLevel();
        var at = new net.minecraft.core.BlockPos(8, 175, 8);
        var range = new net.minecraft.world.phys.AABB(at).inflate(2, 32, 2);
        var item = Armory.item(Gear.AURORA_MISSILE);
        p.getAbilities().instabuild = false;
        p.setPos(8.5, 176, 11.5);
        guest.setPos(8.5, 176, 5.5);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        var click = new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),
                        net.minecraft.core.Direction.SOUTH, at, false));
        var pad = Armory.BLOCKS.get(Gear.AURORA_PAD).get().defaultBlockState();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        level.setBlockAndUpdate(at, pad);
        level.setBlockAndUpdate(at.above(4), stone);
        item.useOn(click);
        require(p.getMainHandItem().getCount() == 1 && level.getEntitiesOfClass(AuroraMissile.class, range).isEmpty(), "display clearance");
        level.removeBlock(at.above(4), false);
        item.useOn(click);
        require(p.getMainHandItem().isEmpty(), "survival debit");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        AuroraMissile.place(p, at);
        var list = level.getEntitiesOfClass(AuroraMissile.class, range);
        require(list.size() == 1 && p.getMainHandItem().getCount() == 1, "pad exclusivity");
        var e = list.get(0);
        require(e.isPickable() && e.editable(p) && !e.editable(guest) && !e.choose(guest,AuroraMenu.REMOVE), "owner");
        require(!e.choose(p, 98), "unknown button");
        var menu = new AuroraMenu(1, p.getInventory(), e);
        p.containerMenu = menu;
        menu.broadcastChanges();
        require(menu.ready(), "menu update");
        level.setBlockAndUpdate(at.above(21), stone);
        require(!menu.clickMenuButton(p,AuroraMenu.START), "stale menu");
        menu.broadcastChanges();
        require(!menu.ready(), "blocked");
        level.removeBlock(at.above(21), false);
        require(menu.clickMenuButton(p,AuroraMenu.START), "menu action");
        require(!e.isPickable() && !e.choose(p,AuroraMenu.REMOVE) && !e.choose(p,AuroraMenu.START), "double action");
        for (int i=0;i<75;i++) e.tick();
        require(e.getY() > 180 && e.getY() < 200 && !e.isRemoved(), "visible motion");
        var save = e.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var copy = Platform.AURORA.get().create(level);
        copy.load(save);
        require(copy.position().equals(e.position()) && copy.frame(0)==76 && copy.pad().equals(at), "mid-flight reload");
        e.discard();
        require(level.addFreshEntity(copy), "resume entity");
        for (int i=0;i<44 && !copy.isRemoved();i++) copy.tick();
        require(!copy.isRemoved() && copy.getY() == 200, "bloom");
        var mob = EntityType.CREEPER.create(level);
        mob.setPos(10.5,176,9.5);
        var cow = EntityType.COW.create(level);
        cow.setPos(6.5,176,9.5);
        level.addFreshEntity(mob);
        level.addFreshEntity(cow);
        copy.applyFrost(p);
        var slow = net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN;
        require(mob.hasEffect(slow) && !cow.hasEffect(slow) && !guest.hasEffect(slow), "PVE filter");
        mob.discard();
        cow.discard();
        for (int i=0;i<30;i++) copy.tick();
        require(copy.isRemoved() && level.getBlockState(at).equals(pad), "flight cleanup");
        AuroraMissile.place(p, at);
        var parked = level.getEntitiesOfClass(AuroraMissile.class,range).get(0);
        level.removeBlock(at,false);
        parked.tick();
        require(parked.isRemoved() && !parked.choose(p,AuroraMenu.REMOVE), "orphan removal");
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,range,
                drop -> drop.getItem().is(item));
        require(drops.size()==1 && drops.get(0).getItem().getCount()==1, "single refund");
        drops.get(0).discard();
        level.setBlockAndUpdate(at,pad);
        p.getAbilities().instabuild=true;
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        AuroraMissile.place(p, at);
        parked = level.getEntitiesOfClass(AuroraMissile.class,range).get(0);
        require(parked.choose(p,AuroraMenu.REMOVE) && level.getEntitiesOfClass(
                net.minecraft.world.entity.item.ItemEntity.class,range).isEmpty(), "creative dupe");
        AuroraMissile.place(p, at);
        parked = level.getEntitiesOfClass(AuroraMissile.class,range).get(0);
        require(parked.choose(p,AuroraMenu.START), "second start");
        level.setBlockAndUpdate(at.above(10),stone);
        for (int i=0;i<100 && !parked.isRemoved();i++) parked.tick();
        require(parked.isRemoved() && level.getBlockState(at.above(10)).equals(stone), "obstruction during flight");
        System.out.println("AURORA PASS placement, ownership, GUI, clearance, single debit, motion, reload, PvE, cleanup, refunds, obstruction");
    }

    private static void laser(ServerPlayer p,ServerPlayer guest) {
        var level=p.serverLevel();
        var pos=new net.minecraft.core.BlockPos(8,210,8);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.setPos(10.5,211,10.5);
        guest.setPos(10.5,211,9.5);
        p.getAbilities().instabuild=false;
        var state=Armory.BLOCKS.get(Gear.LASER_CANNON).get().defaultBlockState();
        level.setBlockAndUpdate(pos,state);
        state.getBlock().setPlacedBy(level,pos,state,p,new ItemStack(Armory.item(Gear.LASER_CANNON)));
        var tile=(LaserStation)level.getBlockEntity(pos);
        require(tile!=null && tile.access(p) && !tile.access(guest),"local ownership");
        var menu=new LaserMenu(4,p.getInventory(),tile);
        p.containerMenu=menu;
        require(!menu.clickMenuButton(p,2) && !tile.change(guest,4) && !menu.clickMenuButton(p,7),"blocked modes");
        var battery=new ItemStack(BuiltInRegistries.ITEM.getOptional(
                net.minecraft.resources.ResourceLocation.parse("gtceu:luv_vanadium_battery")).orElseThrow());
        var cell=com.gregtechceu.gtceu.api.capability.GTCapabilityHelper.getElectricItem(battery);
        cell.charge(100_000,cell.getTier(),true,false);
        p.setItemInHand(InteractionHand.OFF_HAND,battery);
        require(menu.clickMenuButton(p,8) && tile.stored==100_000 && cell.getCharge()==0,"charge transfer");
        require(menu.clickMenuButton(p,4),"guard toggle");
        menu.broadcastChanges();
        require(!menu.ship()&&menu.energy()==100_000&&menu.active(4),"menu sync");
        var mob=EntityType.CREEPER.create(level);
        mob.setPos(8.5,211,14.5);
        level.addFreshEntity(mob);
        var from=net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0,.55,0);
        tile.defend(level,p,from);
        require(tile.stored==100_000,"passive mob ignored");
        mob.setTarget(guest);
        tile.defend(level,p,from);
        require(tile.stored==100_000 && mob.getHealth()==20,"third-party fight ignored");
        mob.setTarget(p);
        var bystander=EntityType.COW.create(level);
        bystander.setPos(8.5,211,11.5);
        require(level.addFreshEntity(bystander),"bystander spawn");
        tile.defend(level,p,from);
        require(tile.stored==100_000 && mob.getHealth()==20 && bystander.getHealth()==bystander.getMaxHealth(),
                "living obstruction must block the beam without spending EU");
        bystander.discard();
        level.setBlockAndUpdate(pos.south(3).above(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.south(3).above(2),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        tile.defend(level,p,from);
        require(tile.stored==100_000,"solid obstacle");
        level.removeBlock(pos.south(3).above(),false);
        level.removeBlock(pos.south(3).above(2),false);
        tile.defend(level,p,from);
        require(mob.getHealth()==10 && tile.stored==100_000-LaserStation.COST,"hostile and EU debit");
        var tag=new net.minecraft.nbt.CompoundTag();
        tile.writeStation(tag);
        var copy=new LaserTile(pos,state);
        copy.readStation(tag);
        require(copy.stored==tile.stored && copy.flags==5,"charge and modes reload");
        mob.discard();
        level.removeBlock(pos,false);
        require(!menu.clickMenuButton(p,4),"stale menu");
        p.closeContainer();
        System.out.println("LASER PASS standalone owner, toggles, GT charge, bystander, outsider, obstacle, PvE, NBT, stale menu");
    }

    static void run(ServerPlayer p, ServerPlayer guest) {
        var server = p.server;
        try {
            var level = p.serverLevel();
            require(!Armory.space(), "space bridge open without both hosts");
            var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(Armory.id("equipment")).orElseThrow();
            tab.buildContents(new CreativeModeTab.ItemDisplayParameters(server.getWorldData().enabledFeatures(),
                    false, server.registryAccess()));
            var paths = server.getRecipeManager().getRecipeIds().filter(id -> id.getNamespace().equals("mrarmory"))
                    .map(id -> id.getPath()).toList();
            require(tab.getDisplayItems().size()==33 && paths.size()==33, "unexpected standalone count " + paths);
            for (Gear g : Gear.values()) {
                boolean visible = g.kind != Gear.Kind.ORBIT;
                require(visible == tab.getDisplayItems().stream().anyMatch(stack -> stack.is(Armory.item(g))), g.id());
                require(visible == paths.stream().anyMatch(path -> path.endsWith("/"+g.id())), "recipe " + g.id());
            }
            p.setNoGravity(true);
            p.setPos(.5, 180, .5);
            for (Gear g : Gear.values()) if (g.kind == Gear.Kind.SABER) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Armory.item(g)));
                var battery = new ItemStack(BuiltInRegistries.ITEM.getOptional(
                        net.minecraft.resources.ResourceLocation.parse("gtceu:luv_vanadium_battery")).orElseThrow());
                var cell = com.gregtechceu.gtceu.api.capability.GTCapabilityHelper.getElectricItem(battery);
                require(cell != null && cell.charge(100_000, cell.getTier(), true, false) == 100_000, "GT charge");
                for (int test = 0; test < 4; test++) {
                    var mob = test == 1 ? EntityType.BLAZE.create(level) : EntityType.CREEPER.create(level);
                    mob.setPos(.5, 180, 2);
                    p.getAbilities().instabuild = test == 1 || test == 2;
                    p.setItemInHand(InteractionHand.OFF_HAND, test == 3 ? battery : ItemStack.EMPTY);
                    long before = cell.getCharge();
                    p.getCooldowns().removeCooldown(Armory.item(g));
                    for (int i=0;i<10;i++) p.doTick();
                    float hp = mob.getHealth();
                    p.attack(mob);
                    float loss = hp - mob.getHealth();
                    require(before-cell.getCharge()==(test==3?g.eu:0), "incorrect EU debit " + g.id());
                    require(loss == (test >= 2 ? g.damage : 0), g.id() + " case " + test + " lost " + loss);
                }
            }
            archive(p, guest);
            aurora(p, guest);
            laser(p, guest);
            System.out.println("ARMORY_STANDALONE PASS 33 items and recipes, unpowered, immunity, 10/10/20/20, GT charge");
        } catch (Throwable t) {
            System.err.println("ARMORY_STANDALONE FAIL " + t);
            t.printStackTrace();
        } finally {server.halt(false);}
    }
}
