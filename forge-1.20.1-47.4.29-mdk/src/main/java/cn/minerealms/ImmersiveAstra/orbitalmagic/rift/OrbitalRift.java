package cn.minerealms.ImmersiveAstra.orbitalmagic.rift;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.lunar.SpaceTransit;
import cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic;
import cn.minerealms.ImmersiveAstra.orbitalmagic.thaum.OrbitalThaum;
import cn.minerealms.ImmersiveAstra.rocket.CapsuleSafety;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.UUID;
import java.util.function.Consumer;

/** Station-owned entry ritual and player-owned expedition. Return never requires an optional mod. */
public final class OrbitalRift {
    public static final ResourceKey<Level> LEVEL=ResourceKey.create(Registries.DIMENSION,id("orbital_rift"));
    public static final long RITUAL_EU=1_250_000L;
    public static final int ENTRY_TICKS=600;
    public static final int SPECTRUM_ENTRY_TICKS=1200;

    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,ExampleMod.MODID);
    public static final RegistryObject<Block> GATE=ExampleMod.BLOCKS.register("orbital_rift_gate",GateBlock::new);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, ExampleMod.MODID);
    public static final RegistryObject<BlockEntityType<RiftGateVisual>> GATE_VISUAL =
            BLOCK_ENTITIES.register("orbital_rift_gate",
                    () -> BlockEntityType.Builder.of(RiftGateVisual::new, GATE.get()).build(null));
    public static final RegistryObject<Item> GATE_ITEM=ITEMS.register("orbital_rift_gate",
            ()->new BlockItem(GATE.get(),new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> REAGENT=ITEMS.register("orbital_rift_reagent",
            ()->new Item(new Item.Properties().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> ECHO=ITEMS.register("orbital_rift_echo",
            ()->new Item(new Item.Properties().rarity(Rarity.EPIC).stacksTo(1)));
    static final RegistryObject<Block> SEAL=marker("orbital_rift_seal",Marker.SEAL,8);
    static final RegistryObject<Block> EXIT=marker("orbital_rift_exit",Marker.EXIT,14);
    static final RegistryObject<Block> SAMPLE=marker("orbital_rift_sample",Marker.SAMPLE,12);

    private OrbitalRift() {}

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MinecraftForge.EVENT_BUS.register(OrbitalRift.class);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if(enabled()){
            output.accept(GATE_ITEM.get());
            output.accept(REAGENT.get());
            output.accept(ECHO.get());
        }
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
        if(!enabled())return;
        Item voidIngot=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:void_ingot"));
        Item thaumium=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:thaumium_ingot"));
        Item pearl=ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("thaumcraft:primordial_pearl"));
        if(missing(voidIngot)||missing(thaumium)||missing(pearl))return;
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("orbital/rift_gate"))
                .scannerResearch(new net.minecraft.world.item.ItemStack(voidIngot))
                .inputItems(voidIngot,4).inputItems(thaumium,8).inputItems(GTItems.FIELD_GENERATOR_LuV.asStack())
                .inputItems(Items.ENDER_EYE,4).inputItems(Items.NETHER_STAR).outputItems(GATE_ITEM.get())
                .EUt(GTValues.VA[GTValues.LuV]).duration(600).save(provider);
        GTRecipeTypes.ASSEMBLY_LINE_RECIPES.recipeBuilder(id("orbital/rift_reagent"))
                .scannerResearch(new net.minecraft.world.item.ItemStack(pearl))
                .inputItems(GTItems.SENSOR_IV.get()).inputItems(thaumium, 2)
                .inputItems(voidIngot,2).inputItems(Items.ENDER_PEARL,4).notConsumable(pearl)
                .outputItems(REAGENT.get()).EUt(GTValues.VA[GTValues.LuV]).duration(400).save(provider);
    }

    private static boolean missing(Item item) { return item==null||item==Items.AIR; }

    private static boolean enabled() {
        return ModList.get().isLoaded("gtceu")&&ModList.get().isLoaded("thaumcraft");
    }

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID,name); }

    private static RegistryObject<Block> marker(String name,Marker marker,int light) {
        return ExampleMod.BLOCKS.register(name,()->new MarkerBlock(marker,light));
    }

    private static void notify(ServerPlayer actor,String key,Object... args) {
        actor.displayClientMessage(Component.translatable("immersiveastra.rift."+key,args),true);
    }

    private static boolean canUse(ServerPlayer player) {
        return !(player instanceof FakePlayer)&&player.isAlive()&&!player.isSpectator()&&!player.isPassenger()
                &&!player.isVehicle()&&!player.isSleeping();
    }

    private static void useGate(ServerLevel level,BlockPos pos,ServerPlayer actor,ItemStack held) {
        if(!canUse(actor))return;
        if(!enabled()){notify(actor,"disabled");return;}
        var station=OrbitalMagic.station(level,pos);
        if(station==null||!station.owns(actor.getUUID())){notify(actor,"station");return;}
        if(!StationService.habitable(actor)&&!LunarEVA.protectedEntity(actor)){notify(actor,"eva");return;}
        if(!OrbitalMagic.hasFurnace(level,station,actor.getUUID())
                ||!OrbitalThaum.hasResearch(actor,"ENTEROUTER")||!OrbitalThaum.hasResearch(actor,"PRIMPEARL")){
            notify(actor,"research");
            return;
        }
        ServerLevel target=level.getServer().getLevel(LEVEL);
        if(target==null){notify(actor,"unavailable");return;}
        var data=RiftData.get(level.getServer());
        var passport=data.find(actor.getUUID());
        long now=level.getServer().overworld().getGameTime();
        if(passport!=null&&passport.openAt(level.dimension().location(),pos,station.id,now)){
            enter(level,target,actor,pos,passport,data);
            return;
        }
        if(!held.is(REAGENT.get())){notify(actor,"need_reagent");return;}
        if(passport==null&&!data.hasFreeSite()){notify(actor,"capacity");return;}
        if(!OrbitalMagic.trySpend(level,station,RITUAL_EU)){notify(actor,"need_energy",RITUAL_EU);return;}
        if(passport==null)passport=data.reserve(actor.getUUID());
        int duration=OrbitalMagic.hasSpectrum(level,station,actor.getUUID())?SPECTRUM_ENTRY_TICKS:ENTRY_TICKS;
        held.shrink(1);
        passport.open(station.id,level.dimension().location(),pos,now+duration);
        data.setDirty();
        level.setBlock(pos,level.getBlockState(pos).setValue(BlockStateProperties.LIT,true),Block.UPDATE_CLIENTS);
        level.scheduleTick(pos,GATE.get(),duration);
        level.playSound(null,pos,SoundEvents.BEACON_ACTIVATE,SoundSource.BLOCKS,0.7F,0.75F);
        notify(actor,"opened",duration/20);
        LogUtils.getLogger().info("ASTRA_RIFT_OPEN actor={} station={} entryTicks={}",actor.getUUID(),station.id,duration);
    }

    private static void enter(ServerLevel level,ServerLevel target,ServerPlayer actor,BlockPos gate,
                              RiftData.Passport passport,RiftData data) {
        BlockPos origin=actor.blockPosition();
        if(!safe(level,actor,origin)){
            notify(actor,"unsafe_entry");
            return;
        }
        if(!passport.built){
            RiftSite.build(target,passport.slot);
            passport.built=true;
        }
        long closesAt=passport.closesAt;
        passport.enter(origin);
        data.setDirty();
        move(actor,target,RiftSite.spawn(passport.slot),180);
        if(actor.serverLevel()!=target){
            passport.inside=false;
            passport.closesAt=closesAt;
            data.setDirty();
            notify(actor,"unavailable");
            return;
        }
        if(level.getBlockState(gate).is(GATE.get()))
            level.setBlock(gate,level.getBlockState(gate).setValue(BlockStateProperties.LIT,false),Block.UPDATE_CLIENTS);
        notify(actor,"inside");
        LogUtils.getLogger().info("ASTRA_RIFT_ENTER actor={} station={} cell={}",actor.getUUID(),passport.station,passport.slot);
    }

    private static void useMarker(ServerPlayer actor,BlockPos pos,Marker marker) {
        if(!canUse(actor)||!actor.level().dimension().equals(LEVEL))return;
        var data=RiftData.get(actor.server);
        var passport=data.find(actor.getUUID());
        if(marker==Marker.EXIT && (passport==null||RiftSite.isExit(passport.slot,pos))){
            leave(actor,data,passport);
            return;
        }
        if(passport==null||!passport.inside||!RiftSite.inside(passport.slot,actor))return;
        if(marker==Marker.SAMPLE&&RiftSite.isSample(passport.slot,pos)){
            if(passport.awarded||passport.sampled){notify(actor,"already_sampled");return;}
            if(passport.seals!=RiftSite.SEALS.size()){notify(actor,"seals_left",RiftSite.SEALS.size()-passport.seals);return;}
            passport.sampled=true;
            data.setDirty();
            actor.serverLevel().playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1,0.85F);
            notify(actor,"sampled");
            LogUtils.getLogger().info("ASTRA_RIFT_SAMPLE actor={} cell={}",actor.getUUID(),passport.slot);
        }else if(marker==Marker.SEAL){
            int seal=RiftSite.sealAt(passport.slot,pos);
            if(seal<0||passport.seals==RiftSite.SEALS.size())return;
            if(seal==passport.seals){
                passport.seals++;
                actor.serverLevel().playSound(null,pos,SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.BLOCKS,1,1.0F+0.2F*seal);
                notify(actor,"seal",passport.seals,RiftSite.SEALS.size());
            }else{
                passport.seals=seal==0?1:0;
                notify(actor,"order");
            }
            data.setDirty();
        }
    }

    private static boolean leave(ServerPlayer actor,RiftData data,RiftData.Passport passport) {
        ServerLevel target=null;
        BlockPos arrival=null;
        if(passport!=null&&passport.originLevel!=null){
            target=actor.server.getLevel(ResourceKey.create(Registries.DIMENSION,passport.originLevel));
            if(target!=null)arrival=stationArrival(target,actor,passport);
        }
        if(arrival==null){
            target=actor.server.overworld();
            arrival=worldSpawn(target,actor);
        }
        move(actor,target,arrival,actor.getYRot());
        if(actor.serverLevel()!=target)return false;
        if(passport!=null){
            passport.inside=false;
            data.setDirty();
            deliverEcho(actor,data,passport);
        }
        notify(actor,"returned");
        LogUtils.getLogger().info("ASTRA_RIFT_RETURN actor={} destination={}",actor.getUUID(),target.dimension().location());
        return true;
    }

    private static BlockPos stationArrival(ServerLevel target,ServerPlayer actor,RiftData.Passport passport) {
        if(!target.dimension().equals(StationService.host(actor.server)))return null;
        var station=StationData.get(actor.server).station(passport.station);
        if(station==null||!station.owns(actor.getUUID())||!station.commissioned||station.isElevator()
                ||station.status!=StationData.Status.READY||station.travel!=StationData.Travel.IDLE
                ||!OrbitalMagic.withinLabRange(station,passport.origin))return null;

        // Leaving for the rift lets the normal station chunk leases expire.
        target.getChunkAt(station.core());
        if(LunarEVA.protectedEntity(actor)){
            loadLandingChunks(target,passport.origin);
            if(safe(target,actor,passport.origin))return passport.origin;
        }
        BlockPos cabin=station.anchor().offset(2,1,2);
        loadLandingChunks(target,cabin);
        return station.energy>0&&station.oxygen>0&&station.absorber>0
                &&StationPressure.habitable(target,station,Vec3.atBottomCenterOf(cabin).add(0,actor.getEyeHeight(),0))
                &&safe(target,actor,cabin)?cabin:null;
    }

    private static void loadLandingChunks(ServerLevel level,BlockPos pos) {
        int minX=SectionPos.blockToSectionCoord(pos.getX()-2);
        int maxX=SectionPos.blockToSectionCoord(pos.getX()+2);
        int minZ=SectionPos.blockToSectionCoord(pos.getZ()-2);
        int maxZ=SectionPos.blockToSectionCoord(pos.getZ()+2);
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)level.getChunk(x,z);
    }

    private static BlockPos worldSpawn(ServerLevel level,ServerPlayer actor) {
        BlockPos spawn=level.getSharedSpawnPos();
        for(BlockPos cursor:BlockPos.spiralAround(spawn,8,net.minecraft.core.Direction.EAST,net.minecraft.core.Direction.SOUTH)){
            BlockPos surface=level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,cursor);
            if(safe(level,actor,surface))return surface;
        }
        // The configured vanilla spawn remains the emergency destination when no checked surface is available.
        return spawn;
    }

    private static boolean safe(ServerLevel level,ServerPlayer actor,BlockPos pos) {
        return CapsuleSafety.clearExit(level,actor,Vec3.atBottomCenterOf(pos),true)
                &&level.getFluidState(pos).isEmpty()&&level.getFluidState(pos.below()).isEmpty();
    }

    private static void move(ServerPlayer actor,ServerLevel level,BlockPos pos,float yaw) {
        SpaceTransit.authorized(()->actor.teleportTo(level,pos.getX()+0.5,pos.getY(),pos.getZ()+0.5,yaw,0));
        actor.setDeltaMovement(Vec3.ZERO);
        actor.fallDistance=0;
    }

    private static void deliverEcho(ServerPlayer actor,RiftData data,RiftData.Passport passport) {
        if(passport.inside||!passport.sampled||passport.awarded)return;
        ItemStack echo=new ItemStack(ECHO.get());
        echo.getOrCreateTag().putUUID("Explorer",actor.getUUID());
        if(passport.station!=null)echo.getOrCreateTag().putUUID("Station",passport.station);
        echo.getOrCreateTag().putInt("RiftSite",passport.slot);
        if(!actor.getInventory().add(echo)){notify(actor,"reward_pending");return;}
        passport.awarded=true;
        passport.rewardStation=passport.station;
        data.setDirty();
        notify(actor,"reward");
        LogUtils.getLogger().info("ASTRA_RIFT_REWARD actor={} cell={}",actor.getUUID(),passport.slot);
    }

    public static boolean hasReturnedEcho(ServerLevel level,UUID station,UUID owner) {
        var passport=RiftData.get(level.getServer()).find(owner);
        return passport!=null&&passport.awarded&&station.equals(passport.rewardStation);
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent event) {
        if(event.phase!=TickEvent.Phase.END||!(event.player instanceof ServerPlayer actor)||actor.tickCount%20!=0||!actor.isAlive())return;
        boolean inside=actor.level().dimension().equals(LEVEL);
        if(!inside&&!enabled())return;
        var data=RiftData.get(actor.server);
        var passport=data.find(actor.getUUID());
        if(inside){
            if(passport==null||!passport.inside||!enabled())leave(actor,data,passport);
            else if(!RiftSite.inside(passport.slot,actor))move(actor,actor.serverLevel(),RiftSite.spawn(passport.slot),180);
        }else if(passport!=null&&passport.inside){
            passport.inside=false;
            // A failed login handoff or outside teleport never counts as a successful sample return.
            passport.sampled=false;
            data.setDirty();
        }else if(passport!=null&&actor.tickCount%100==0){
            deliverEcho(actor,data,passport);
        }
    }

    @SubscribeEvent public static void onDeath(LivingDeathEvent event) {
        if(!(event.getEntity() instanceof ServerPlayer actor)||!actor.level().dimension().equals(LEVEL))return;
        var data=RiftData.get(actor.server);
        var passport=data.find(actor.getUUID());
        if(passport!=null){
            passport.sampled=false;
            passport.seals=0;
            data.setDirty();
        }
    }

    @SubscribeEvent public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if(event.getEntity() instanceof ServerPlayer actor&&actor.level().dimension().equals(LEVEL)){
            var data=RiftData.get(actor.server);
            leave(actor,data,data.find(actor.getUUID()));
        }
    }

    @SubscribeEvent public static void protectBreak(BlockEvent.BreakEvent event) {
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(LEVEL))event.setCanceled(true);
    }

    @SubscribeEvent public static void protectPlacement(BlockEvent.EntityPlaceEvent event) {
        if(event.getLevel() instanceof ServerLevel level&&level.dimension().equals(LEVEL))event.setCanceled(true);
    }

    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("rift")
                .requires(source->source.getEntity() instanceof ServerPlayer actor
                        && (enabled()||actor.level().dimension().equals(LEVEL)))
                .then(Commands.literal("return").requires(source->source.getEntity() instanceof ServerPlayer)
                        .executes(context->{
                            ServerPlayer actor=context.getSource().getPlayerOrException();
                            if(!actor.level().dimension().equals(LEVEL)){notify(actor,"outside");return 0;}
                            var data=RiftData.get(actor.server);
                            return leave(actor,data,data.find(actor.getUUID()))?1:0;
                        }))));
    }

    private static final class GateBlock extends Block implements EntityBlock {
        GateBlock(){
            super(BlockBehaviour.Properties.of().strength(4).sound(SoundType.AMETHYST)
                    .lightLevel(state->state.getValue(BlockStateProperties.LIT)?15:4));
            registerDefaultState(stateDefinition.any().setValue(BlockStateProperties.LIT,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }
        @Override public RiftGateVisual newBlockEntity(BlockPos pos, BlockState state) {
            return new RiftGateVisual(pos, state);
        }
        @Override public void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
            if(state.getValue(BlockStateProperties.LIT))
                level.setBlock(pos,state.setValue(BlockStateProperties.LIT,false),Block.UPDATE_CLIENTS);
        }
        @Override public void animateTick(BlockState state,Level level,BlockPos pos,RandomSource random) {
            if(!state.getValue(BlockStateProperties.LIT))return;
            for(int particle=0;particle<3;particle++){
                double angle=random.nextDouble()*Math.PI*2.0;
                double radius=0.38+random.nextDouble()*0.32;
                level.addParticle(ParticleTypes.REVERSE_PORTAL,pos.getX()+0.5+Math.cos(angle)*radius,
                        pos.getY()+0.6+random.nextDouble()*1.5,pos.getZ()+0.5+Math.sin(angle)*radius,
                        Math.cos(angle)*0.08,0.09,Math.sin(angle)*0.08);
            }
        }
        @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
            if(hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            if(player instanceof ServerPlayer actor&&level instanceof ServerLevel server)useGate(server,pos,actor,actor.getItemInHand(hand));
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    private enum Marker { SEAL, EXIT, SAMPLE }

    private static final class MarkerBlock extends Block {
        private final Marker marker;
        MarkerBlock(Marker marker,int light){
            super(BlockBehaviour.Properties.of().strength(-1,3_600_000).noLootTable().sound(SoundType.AMETHYST).lightLevel(state->light));
            this.marker=marker;
        }
        @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
            if(hand!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
            if(player instanceof ServerPlayer actor)useMarker(actor,pos,marker);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
