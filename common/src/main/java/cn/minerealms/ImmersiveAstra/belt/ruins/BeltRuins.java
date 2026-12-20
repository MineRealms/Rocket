package cn.minerealms.ImmersiveAstra.belt.ruins;

import cn.minerealms.ImmersiveAstra.belt.life.BeltEncounters;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.BeltField.Rock;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import static cn.minerealms.ImmersiveAstra.belt.ruins.RuinLedger.*;
import static cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout.*;
import static cn.minerealms.ImmersiveAstra.expedition.BeltField.*;

/** Server-owned, party-independent site progress. Each cache belongs to the surveyed coordinates. */
public final class BeltRuins {
    private BeltRuins() {}

    public static boolean exhausted(ServerLevel level,Rock rock) {
        if (rock.site()==NONE || !level.dimension().equals(Expeditions.BELT)) return false;
        int mask=knownClaims(level,rock,RuinPlatform.ledger(level).state(rock));
        int expected = deep(rock.site()) ? UPPER|LOWER : UPPER;
        return (mask&expected)==expected;
    }

    // A legacy save may have replaced the old one-shot cache with floor already.
    // An unloaded cache is an unknown signal, never a reason to load terrain for radar.
    private static int knownClaims(ServerLevel level,Rock r,int state) {
        var center=new BlockPos(r.x(),r.y(),r.z());
        var upper=center.north(5);
        if ((state&UPPER)==0 && level.hasChunkAt(upper) && !level.getBlockState(upper).is(part(CACHE))) state|=UPPER;
        if (deep(r.site()) && (state&LOWER)==0) {
            var lower=center.offset(-5,-8,-4);
            if (level.hasChunkAt(lower) && !level.getBlockState(lower).is(part(CACHE))) state|=LOWER;
        }
        return state;
    }

    public static boolean oxygen(ServerLevel level,BlockPos pos) {
        return level.dimension().equals(Expeditions.BELT) && level.getServer().isSameThread()
                && RuinPlatform.ledger(level).pressurized(level,pos);
    }

    private static Component msg(String key,Object...args) {
        return Component.translatable("ia.ruins."+key,args);
    }
    private static void say(ServerPlayer p,String key,Object...args) {
        p.displayClientMessage(msg(key,args),false);
    }

    public static boolean use(ServerPlayer p,BlockPos pos,InteractionHand hand) {
        ServerLevel level=p.serverLevel();
        if (hand!=InteractionHand.MAIN_HAND || !level.dimension().equals(Expeditions.BELT) || !p.isAlive()
                || p.isSpectator() || !p.mayBuild() || !p.blockPosition().closerThan(pos,7)
                || !level.hasChunkAt(pos) || !level.mayInteract(p,pos)) return false;
        Block clicked=level.getBlockState(pos).getBlock();
        boolean repair=clicked==part(RIB);
        boolean console=clicked==part(PANEL) || clicked==part(STRIP);
        boolean cache=clicked==part(CACHE);
        if (!console && !cache && !repair && clicked!=part(FUSE) && clicked!=part(PROBE)
                && clicked!=part(WINCH) && clicked!=part(RADIO)) return false;
        var hit=level.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(),
                net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        if (!hit.getBlockPos().equals(pos)
                || cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids.raycast(level,p.getEyePosition(),hit.getLocation())!=null) return false;
        for (Rock rock:cn.minerealms.ImmersiveAstra.expedition.BeltRegions.nearby(level,pos.getX(),pos.getZ(),0)) {
            int site=rock.site();
            if (site==NONE) continue;
            var center=new BlockPos(rock.x(),rock.y(),rock.z());
            if ((console || repair) && pos.equals(center.south(5))) {
                RuinLedger data=RuinPlatform.ledger(level);
                if ((data.state(rock)&START)==0) {
                    data.commit(rock,START);
                    BeltEncounters.activate(p,rock);
                    Expeditions.scan(p);
                    say(p,"begin",Component.translatable("ia.expedition.site"+site));
                    say(p,"repair",part(RIB).getName());
                }
                guide(p,rock,data.state(rock));
                return true;
            }
            if (cache) {
                if (pos.equals(center.north(5))) return take(p,rock,pos,UPPER);
                if (deep(site) && pos.equals(center.offset(-5,-8,-4))) return take(p,rock,pos,LOWER);
            }
            var tasks=tasks(site);
            for(int i=0;i<tasks.size();i++) {
                var task=tasks.get(i);
                if ((repair || clicked==part(task.block())) && pos.equals(center.offset(task.x(),task.y(),task.z()))) {
                    operate(p,rock,pos,i,repair);
                    return true;
                }
            }
        }
        return false;
    }

    private static void guide(ServerPlayer p,Rock r,int state) {
        var center=new BlockPos(r.x(),r.y(),r.z());
        if ((state&START)==0) {
            say(p,"start",center.south(5).toShortString());
            return;
        }
        var tasks=tasks(r.site());
        for(int i=0;i<tasks.size();i++) if ((state&(TASK<<i))==0) {
            var t=tasks.get(i);
            say(p,"step",msg(t.key()),center.offset(t.x(),t.y(),t.z()).toShortString());
            return;
        }
        state=knownClaims(p.serverLevel(),r,state);
        if ((state&UPPER)==0) {
            say(p,"open",center.north(5).toShortString());
            if (r.site()==LAB) say(p,"choice");
        } else if (deep(r.site()) && (state&LOWER)==0) say(p,"open",center.offset(-5,-8,-4).toShortString());
        else say(p,"empty");
        if (dock(r.site())) {
            say(p,"pallet",center.offset(palletX(r,-1),PALLET_Y,palletZ(r)).toShortString());
            if (doubleDock(r)) say(p,"pallet",center.offset(palletX(r,1),PALLET_Y,palletZ(r)).toShortString());
        }
        if (r.site()==RELAY) say(p,"shelter",center.north(12).toShortString());
    }

    private static void operate(ServerPlayer p,Rock r,BlockPos pos,int index,boolean repair) {
        var level=p.serverLevel();
        var data=RuinPlatform.ledger(level);
        int state=data.state(r), next=advance(r.site(),state,index);
        if (state==next) {
            guide(p,r,state);
            return;
        }
        // Old partially explored worlds may lack a new wing. A rib placed at the exact survey
        // coordinate acts as a bypass. Never mint another cache or replace other players' blocks.
        if (repair && !p.isShiftKeyDown()) {
            say(p,"bypass");
            return;
        }
        boolean complete=(next&required(r.site()))==required(r.site());
        if (!repair) {
            var original=level.getBlockState(pos);
            var powered=original.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT,true);
            if (powered!=original && !level.setBlockAndUpdate(pos,powered)) return;
        }
        data.commit(r,next);
        pulse(level,pos);
        int count=Integer.bitCount(next&required(r.site()));
        say(p,"online",msg(tasks(r.site()).get(index).key()),count,tasks(r.site()).size());
        if (complete && r.site()!=LAB && r.site()!=RAIDERS) BeltEncounters.pacify(level,r);
        guide(p,r,next);
    }

    private static boolean take(ServerPlayer p,Rock r,BlockPos pos,int slot) {
        var level=p.serverLevel();
        var data=RuinPlatform.ledger(level);
        int state=data.state(r);
        if (!available(r.site(),state,slot)) {
            guide(p,r,state);
            return true;
        }
        // Replace before paying. The persisted mask also guards against a second click after a
        // block is restored by a structure editor, a moving craft or a piston.
        if (!level.setBlockAndUpdate(pos,part(FLOOR).defaultBlockState())) return true;
        boolean lab = r.site()==LAB;
        boolean sample = lab && !p.isShiftKeyDown();
        data.commit(r,slot|(sample?SAMPLE:0));
        pulse(level,pos);
        give(p,"survey_record",1);
        if (lab) {
            if (sample) {
                give(p,"phase_sample",2);
                say(p,"sample");
            } else {
                BeltEncounters.pacify(level,r);
                give(p,"resonant_seam",2);
                say(p,"closed");
            }
            // Instruments remain with their owner. Each branch is gated by mod presence and a
            // real registered item in hand. No reflected imports or missing registry entries.
            var instrument=BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem());
            if (instrument!=null && RuinPlatform.loaded(instrument.getNamespace())) {
                switch(instrument.toString()) {
                    case "thaumcraft:thaumometer" -> { give(p,"void_breccia",2); say(p,"thaum"); }
                    case "astralsorcery:attuned_rock_crystal", "astralsorcery:glass_lens" -> {
                        give(p,"survey_record",1); say(p,"stellar");
                    }
                    case "pollution:astral_lens_basic" -> { give(p,"resonant_seam",1); say(p,"lens"); }
                }
            }
        } else {
            give(p,switch(r.site()) {
                case MINE -> "nickel_seam";
                case VAULT -> slot==LOWER?"resonant_seam":"olivine_seam";
                case RAIDERS -> "meteoric_iron";
                default -> "carbon_seam";
            },2);
            say(p,"recovered");
        }
        guide(p,r,data.state(r));
        return true;
    }

    private static void pulse(ServerLevel level,BlockPos pos) {
        level.playSound(null,pos,SoundEvents.BEACON_ACTIVATE,SoundSource.BLOCKS,.55f,1.7f);
        level.sendParticles(ParticleTypes.END_ROD,pos.getX()+.5,pos.getY()+1.1,pos.getZ()+.5,8,.22,.06,.22,.035);
    }
    private static void give(ServerPlayer p,String id,int count) {
        var stack=new ItemStack(ExpeditionPlatform.item(id),count);
        if (!p.getInventory().add(stack)) p.drop(stack,false);
    }
}
