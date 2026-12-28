package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static cn.minerealms.ImmersiveAstra.fauna.OuterKind.*;

public class OuterMob extends OuterBody {
    public final OuterKind kind;
    private long nextHarvest;
    private int pulse;
    private BlockPos anchor;

    static final class Hunter extends OuterMob implements Enemy {
        @Override protected boolean shouldDespawnInPeaceful() { return true; }
        Hunter(EntityType<OuterMob> t,Level l,OuterKind k){ super(t,l,k); }
    }

    OuterMob(EntityType<OuterMob> t,Level l,OuterKind k) {
        super(t,l);
        kind=k;
        if (k==LEVIATHAN) {
            setNoGravity(true);
            return;
        }
        goalSelector.addGoal(0,new FloatGoal(this));
        if(k.damage>0) {
            targetSelector.addGoal(1,new HurtByTargetGoal(this));
            if(k!=CINDER) targetSelector.addGoal(2,new NearestAttackableTargetGoal<>(this,Player.class,true));
            goalSelector.addGoal(1,new MeleeAttackGoal(this, k==LEECH?1.35:1.05,false));
        } else if(k==SCAVENGER || k==GRAZER) {
            goalSelector.addGoal(2,new AvoidEntityGoal<>(this,Player.class,5,1.1,1.3));
        }
        if(k!=PROBE && k!=FILTER) goalSelector.addGoal(5,new WaterAvoidingRandomStrollGoal(this,.85));
        goalSelector.addGoal(6,new LookAtPlayerGoal(this,Player.class,8));
    }

    @Override public boolean isSensitiveToWater(){return kind==CINDER;}

    @Override protected void customServerAiStep() {
        var world=(ServerLevel)level();
        if (kind.damage>0 && world.getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL) {
            discard();
            return;
        }
        if(kind==LEVIATHAN) {
            hunt(world);
            return;
        }
        super.customServerAiStep();
        var victim=getTarget();
        if(victim==null || !victim.isAlive() || distanceToSqr(victim)>9 || !hasLineOfSight(victim)) return;
        if(kind==SPORE || kind==LEECH || kind==CINDER) {
            if(tickCount%60==40) world.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR,getX(),getEyeY(),getZ(),8,.3,.3,.3,.02);
            if (tickCount%60==0) {
                if(kind==CINDER) victim.setRemainingFireTicks(Math.max(40,victim.getRemainingFireTicks()));
                else victim.addEffect(new MobEffectInstance(kind==LEECH?MobEffects.MOVEMENT_SLOWDOWN:MobEffects.POISON,50));
            }
        }
    }

    private void hunt(ServerLevel world) {
        if (anchor==null) anchor=blockPosition();
        if (tickCount%10==1) {
            var p=world.getNearestPlayer(this,36);
            setTarget(p!=null && !p.isCreative() && !p.isSpectator() && !p.isPassenger()
                    && p.blockPosition().closerThan(anchor,72) && hasLineOfSight(p) ? p:null);
        }
        var prey=getTarget();
        boolean active=prey!=null && prey.isAlive() && !prey.isInvulnerable()
                && !(prey instanceof Player p && (p.isCreative() || p.isSpectator())) && prey.level()==world;
        double angle=(getId()+tickCount)*.014;
        Vec3 point=active?prey.getEyePosition():Vec3.atCenterOf(anchor).add(15*Math.sin(angle),4*Math.cos(angle*2),15*Math.cos(angle));
        Vec3 diff=point.subtract(position());
        if(active && pulse==0 && diff.lengthSqr()<144) pulse=45;
        if(pulse>0) pulse--;
        if(active && pulse>=28) world.sendParticles(ParticleTypes.ELECTRIC_SPARK,getX(),getEyeY(),getZ(),2,.7,.25,.7,.01);
        if(active && pulse>0 && pulse<28 && diff.lengthSqr()<8 && hasLineOfSight(prey)
                && Asteroids.raycast(world,getEyePosition(),prey.getEyePosition())==null) {
            prey.hurt(damageSources().mobAttack(this),kind.damage);
            pulse=0;
        }
        double speed=active?(pulse>=28?.05:pulse>0?.56:.23):.17;
        var v=getDeltaMovement().lerp(diff.normalize().scale(speed),.3);
        var swept=getBoundingBox().expandTowards(v);
        if(!world.hasChunksAt(BlockPos.containing(swept.minX,swept.minY,swept.minZ),
                BlockPos.containing(swept.maxX,swept.maxY,swept.maxZ)) || Asteroids.intersects(world,swept)
                || !world.noCollision(this,swept)) v=Vec3.ZERO;
        setDeltaMovement(v);
        if(v.lengthSqr()>.0001) setYRot((float)Math.toDegrees(Math.atan2(-v.x,v.z)));
        yBodyRot=yHeadRot=getYRot();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack=player.getItemInHand(hand);
        if (!isAlive() || hand!=InteractionHand.MAIN_HAND || !level().dimension().location().equals(kind.home))
            return super.mobInteract(player,hand);
        String input,output;
        switch(kind){
            case ARTISAN -> { input="immersiveastra:titan_sinter"; output="minecraft:packed_ice"; }
            case FILTER -> { input="minecraft:bucket"; output="minecraft:water_bucket"; }
            case GRAZER -> { input="minecraft:wheat"; output="minecraft:leather"; }
            case SCAVENGER -> { input="minecraft:flint"; output="minecraft:bone_meal"; }
            case PROBE -> { input="minecraft:redstone"; output="minecraft:compass"; }
            case SPORE -> { input="pollution:sterile_slate_blank"; output="pollution:primitive_meat"; }
            default -> {return super.mobInteract(player,hand);}
        }
        if(!BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(input))return super.mobInteract(player,hand);
        Item item=BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(output));
        if(item==null || item==Items.AIR)return InteractionResult.PASS;
        if(!level().isClientSide && player.distanceToSqr(this)<16 && player.hasLineOfSight(this) && !player.isSpectator()) {
            if (level().getGameTime()<nextHarvest) {
                player.displayClientMessage(Component.translatable("ia.outer.rest"),true);
            } else {
                nextHarvest=level().getGameTime()+1200;
                if(!player.isCreative())stack.shrink(1);
                player.getInventory().placeItemBackInInventory(new ItemStack(item));
                if(kind==PROBE) addEffect(new MobEffectInstance(MobEffects.GLOWING,200));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag){
        super.addAdditionalSaveData(tag);
        tag.putLong("Harvest",nextHarvest);
        if(anchor!=null)tag.putLong("HuntOrigin",anchor.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag tag){
        super.readAdditionalSaveData(tag);
        nextHarvest=tag.getLong("Harvest");
        if(tag.contains("HuntOrigin"))anchor=BlockPos.of(tag.getLong("HuntOrigin"));
    }
}
