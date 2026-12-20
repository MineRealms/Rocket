package cn.minerealms.ImmersiveAstra.belt.vessel;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;

public final class VesselViews {
    private static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,"immersiveastra");
    static final Supplier<EntityType<VesselView>> TYPE=TYPES.register("vessel_view",()->EntityType.Builder
            .<VesselView>of(Exterior::new,MobCategory.MISC).sized(1,1).noSave().noSummon().fireImmune()
            .clientTrackingRange(12).updateInterval(2).build("immersiveastra:vessel_view"));

    private VesselViews() {}
    public static void register(IEventBus bus) {TYPES.register(bus);ConsoleLink.register(bus);}
    public static VesselView create(ServerLevel level) {return new Exterior(TYPE.get(),level);}

    private static final class Exterior extends VesselView {
        private Exterior(EntityType<?> type,Level level) {super(type,level);}
        @Override protected void defineSynchedData() {
            entityData.define(EQUIPMENT,0);
            for(var grid:GRIDS)entityData.define(grid,new CompoundTag());
            entityData.define(WORKING,new CompoundTag());
            entityData.define(VISTA,new CompoundTag());
            entityData.define(POSE,new Quaternionf());
        }
        @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport) {
            receive(x,y,z,steps,teleport);
        }
        @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getAddEntityPacket() {
            return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
        }
    }
}
