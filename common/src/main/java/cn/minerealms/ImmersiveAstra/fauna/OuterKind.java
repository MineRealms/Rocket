package cn.minerealms.ImmersiveAstra.fauna;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.AABB;

/** One registration per organism. The biome modifier provides candidates, never guaranteed spawns. */
public enum OuterKind {
    CINDER("io", .72f,.46f,16,3,4),
    LEECH("ganymede", .68f,.34f,14,2,3),
    RELIC("ganymede",1.15f,1.2f,48,6,1),
    FILTER("enceladus",.84f,.52f,10,0,5),
    GRAZER("titan",1.4f,1.05f,32,0,4),
    ARTISAN("titan",.72f,1.75f,30,0,1),
    PROBE("pluto",.84f,.72f,24,0,1),
    SPORE("barnarda_c",.78f,.8f,22,3,3),
    SCAVENGER("ceres",.65f,.46f,12,0,4),
    LEVIATHAN("asteroid_belt",3.4f,1.1f,96,9,1);

    public final String id = "outer_" + name().toLowerCase(Locale.ROOT);
    public final ResourceLocation home;
    final float width,height;
    final int hp, damage, cap;
    OuterKind(String place,float w,float h,int health,int attack,int cap) {
        home = ResourceLocation.fromNamespaceAndPath("immersiveastra",place);
        width=w; height=h; hp=health; damage=attack; this.cap=cap;
    }

    EntityType<OuterMob> build() {
        var builder=EntityType.Builder.<OuterMob>of((type,level) -> damage>0
                ? new OuterMob.Hunter(type,level,this) : new OuterMob(type,level,this),
                damage>0 ? MobCategory.MONSTER : MobCategory.CREATURE)
                .sized(width,height).clientTrackingRange(this==LEVIATHAN?8:5).updateInterval(3);
        if(this==CINDER || this==RELIC || this==PROBE) builder.fireImmune();
        return builder.build("immersiveastra:"+id);
    }

    AttributeSupplier attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH,hp)
                .add(Attributes.ATTACK_DAMAGE,damage).add(Attributes.MOVEMENT_SPEED,this==RELIC?.18:.25)
                .add(Attributes.FOLLOW_RANGE,this==LEVIATHAN?40:16)
                .add(Attributes.ARMOR,this==RELIC?8:0).build();
    }

    boolean habitat(ServerLevelAccessor area, MobSpawnType reason, BlockPos p, RandomSource random) {
        var level=area.getLevel();
        if (!level.dimension().location().equals(home) || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || this==LEVIATHAN || !area.isEmptyBlock(p) || !area.isEmptyBlock(p.above())
                || !area.getBlockState(p.below()).isFaceSturdy(area,p.below(),net.minecraft.core.Direction.UP)
                || damage>0 && level.getDifficulty()==Difficulty.PEACEFUL) return false;
        if (reason==MobSpawnType.CHUNK_GENERATION) return damage==0 && random.nextInt(cap==1?12:4)==0;
        if (!level.hasChunkAt(p) || random.nextInt(cap==1?36:12)!=0) return false;
        return level.getEntities(OuterLife.type(this),new AABB(p).inflate(cap==1?80:36),Entity::isAlive).size()<cap;
    }
}
