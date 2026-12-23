package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.util.FakePlayer;

/** A detached chunk with no player tickets. Exercise the real team scheduler and saved census. */
public final class GrowthTrial {
    private static final UUID OWNER=new UUID(44117,1);
    // Stay outside the neighbouring settlement captain's simulation distance.
    // Otherwise a slower building job keeps this mine loaded after force(false).
    private static final BlockPos AT=new BlockPos(-1800,224,1256);
    private final ServerLevel level;
    private final BandData.Band band=new BandData.Band(OWNER);
    private final CompoundTag rule;
    private int phase,ticks,unloaded;
    private boolean left;

    public GrowthTrial(ServerLevel level) {
        this.level=level;
        BandData.get(level).add(band);
        force(true);
        for (var p:BlockPos.betweenClosed(AT.offset(-5,-1,-5),AT.offset(5,1,5))) {
            if (p.getY()<AT.getY() || Math.abs(p.getX()-AT.getX())==5 || Math.abs(p.getZ()-AT.getZ())==5)
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(AT,Blocks.BARREL.defaultBlockState());
        level.setBlockAndUpdate(AT.east(2),Blocks.COAL_ORE.defaultBlockState());
        level.setBlockAndUpdate(AT.east(3),Blocks.COAL_ORE.defaultBlockState());
        box().setItem(0,new ItemStack(Items.COAL,12));
        box().setItem(1,new ItemStack(Items.IRON_PICKAXE));
        CrewOrderTests.hand(level,band,AT.west(),BandData.Profession.FARMHAND);
        var boss=new FakePlayer(level,new GameProfile(OWNER,"GrowthQA"));
        boss.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.COAL));
        for (var command:new String[]{"仓库","采集 1 9 7"}) {
            var at=command.equals("仓库")?AT:AT.east(2);
            boss.moveTo(at.above(),0,90);
            String msg=PlanetSupply.register(boss,band,("基地 "+command).split(" "),
                    new BlockHitResult(at.getCenter(),Direction.WEST,at,false));
            if (!msg.startsWith("基地已登记") && !msg.startsWith("工厂运行")) throw new IllegalStateException(msg);
        }
        var msg=PlanetSupply.configure(boss,band,"基地 发展 1 4 60".split(" "));
        if (!msg.startsWith("已开启规则")) throw new IllegalStateException(msg);
        rule=band.workOrder.getCompound("Office").getList("Rules",10).getCompound(0);
    }

    private void force(boolean on) { level.setChunkForced(AT.getX()>>4,AT.getZ()>>4,on); }
    private Container box() { return (Container)level.getBlockEntity(AT); }
    private CompoundTag plan() { return rule.getCompound("Development"); }
    public String status() { return "phase="+phase+" unloaded="+unloaded+" "+plan()+" "+rule.getString("Note"); }

    public boolean finished() {
        if (++ticks>3000) throw new IllegalStateException(status());
        var p=plan();
        switch (phase) {
            case 0 -> {
                if (p.getInt("People")!=1 || p.getInt("Stock")!=12) return false;
                CrewOrderTests.hand(level,band,AT.south(),BandData.Profession.FARMHAND);
                phase++;
            }
            case 1 -> {
                if (p.getInt("People")!=2) return false;
                if (p.getInt("Newcomers")!=1 || p.getInt("Trigger")!=9) throw new IllegalStateException(status());
                box().removeItem(0,3);
                phase++;
            }
            case 2 -> {
                if (p.getInt("Stock")!=9 || p.getInt("Use")<=0) return false;
                LogUtils.getLogger().info("GROWTH17_CENSUS_OK initial=1 now=2 used=3 estimated={} trigger=9",p.getInt("Use"));
                force(false);
                phase++;
            }
            case 3 -> {
                if (level.hasChunkAt(AT)) {
                    if (left) throw new IllegalStateException("unexpected ticket on detached mine");
                    return false;
                }
                left=true;
                unloaded++;
                if (unloaded<720 || !p.getBoolean("Offline") || p.getInt("Pending")<1) return false;
                if (p.getInt("Stock")!=9 || rule.getList("Seam",10).size()!=1 || band.workOrder.getCompound("Job").getBoolean("Active"))
                    throw new IllegalStateException("offline inventory changed");
                var sample=p.copy();
                ColonyGrowth.project(sample,level.getGameTime());
                var second=sample.copy();
                ColonyGrowth.project(sample,level.getGameTime());
                if (!second.equals(sample)) throw new IllegalStateException("applied elapsed time twice");
                LogUtils.getLogger().info("GROWTH17_UNLOAD_OK ticks={} lastStock=9 estimate={} pending={}",
                        unloaded,p.getInt("Projection"),p.getInt("Pending"));
                force(true);
                phase++;
            }
            case 4 -> {
                if (!level.hasChunkAt(AT) || p.getBoolean("Offline") || p.getInt("People")!=2 || p.getInt("Reconciled")==0)
                    return false;
                if (box().countItem(Items.COAL)!=9 || !level.getBlockState(AT.east(2)).is(Blocks.COAL_ORE)
                        || p.getInt("Stock")!=9 || p.getInt("Correction")<=0 || p.contains("Pending"))
                    throw new IllegalStateException("expected physical reconciliation "+status());
                box().removeItem(0,1);
                LogUtils.getLogger().info("GROWTH17_RECONCILE_OK real=9 oreUntouched=true withdrew=1");
                phase++;
            }
            case 5 -> {
                if (box().countItem(Items.COAL)!=9 || rule.getList("Seam",10).size()!=0
                        || band.workOrder.getCompound("Job").getBoolean("Active")) return false;
                int wear=-1;
                for (int i=0;i<box().getContainerSize();i++)
                    if (box().getItem(i).is(Items.IRON_PICKAXE)) wear=box().getItem(i).getDamageValue();
                if (wear!=1 || !level.isEmptyBlock(AT.east(2)) || !level.getBlockState(AT.east(3)).is(Blocks.COAL_ORE))
                    throw new IllegalStateException("bad mining after reload");
                LogUtils.getLogger().info("GROWTH17_MINE_OK aboveMinimum=8 normal=1 stock=9 wear=1 neighbor=untouched");
                return true;
            }
        }
        return false;
    }

    public void close() { force(false); }

    // Cold registration is not a reconciliation. A fresh population jump
    // decays, projected losses stop at the horizon and cannot enter the ledger.
    private static void boundaries() {
        var r=new CompoundTag();
        var p=new CompoundTag();
        r.put("Development",p);
        r.putBoolean("Cycle",true);
        r.putInt("Min",1);
        r.putInt("Target",24);
        p.putInt("Lead",1200);
        p.putInt("Per",4);
        ColonyGrowth.project(p,0);
        ColonyGrowth.observe(r,p,2,20,120);
        if (p.getInt("Reconciled")!=0 || p.getInt("Trigger")!=8) throw new IllegalStateException("cold census");
        ColonyGrowth.observe(r,p,3,20,240);
        if (p.getInt("Trigger")!=16) throw new IllegalStateException("newcomer buffer");
        ColonyGrowth.observe(r,p,3,20,1440);
        if (p.getInt("Trigger")!=12) throw new IllegalStateException("stale growth");
        ColonyGrowth.observe(r,p,3,12,1560);
        ColonyGrowth.project(p,5000000);
        if (p.getInt("Age")!=24000 || p.getInt("Projection")!=0 || p.getInt("Stock")!=12
                || !ColonyGrowth.paused(r)) throw new IllegalStateException("projection bounds");
        ColonyGrowth.observe(r,p,2,24,5000001);
        if (p.getInt("Reconciled")!=1 || p.getInt("Stock")!=24 || p.getBoolean("Urgent")
                || ColonyGrowth.paused(r) || p.contains("Pending")) throw new IllegalStateException("stale shortage");
        LogUtils.getLogger().info("GROWTH17_BOUNDS_OK coldStart=0 horizon=24000 corrected=1");
    }

    public static void reloaded(ServerLevel level) {
        boundaries();
        var band=BandData.get(level).owned(OWNER);
        var rule=band.workOrder.getCompound("Office").getList("Rules",10).getCompound(0);
        var p=rule.getCompound("Development");
        if (p.getInt("Per")!=4 || p.getInt("Reconciled")<1 || rule.getList("Seam",10).size()!=0
                || level.hasChunkAt(AT)) throw new IllegalStateException("lost policy or forced chunk "+p);
        LogUtils.getLogger().info("GROWTH17_RELOAD_OK policy=4 reconciled={} remaining=0 chunkLoaded=false",p.getInt("Reconciled"));
    }
}
