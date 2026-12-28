package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;

/**
 * A checked delivery is evidence for that exact recipe at those exact ports.
 * A second, independently authorized station may receive a smaller preference.
 * No lock, probability or quantity is inferred from another controller.
 */
final class SignedProcess {
    private static final String JOURNAL="SignedProcesses", BATCH="SignedObservation", SKILL="SignedMethod";
    private static final int CAP=6;

    private static String setup(CrewOrder w,IndustryPort p) {
        var face=w.book.getCompound(p.key).getInt("Face");
        return p.machine instanceof SimpleTieredMachine mill?MethodTrial.setup(mill,face):
                p.machine.getRecipeType()+"/"+p.voltage+"/"+face;
    }

    private static String arrangement(CrewOrder w,IndustryPort port) {
        int face=w.book.getCompound(port.key).getInt("Face");
        if (face<0 || face>5) return "";
        if (port.machine instanceof SimpleTieredMachine mill) return MethodTrial.arrangement(mill,face,false);
        if (!(port.machine instanceof WorkableElectricMultiblockMachine multi) || !multi.isFormed()) return "";
        return w.level.getBlockState(port.at).getBlock()+"/"+multi.getRecipeType()+"/"+face
                +"/"+port.circuit.save(new CompoundTag())+"/"+port.inputs.size()+"/"+port.outputs.size()
                +"/"+port.sources.size()+"/"+port.drains.size()+"/"+port.peers.size();
    }

    private static String definition(CrewOrder w,String recipe) {
        try {
            return MethodTrial.recipeKey(WetDesignGT.describe(WetDesignGT.byId(w.level,recipe)));
        } catch (IllegalArgumentException unsupported) { return ""; }
    }

    private static boolean stamp(CrewOrder w,CompoundTag scopes,String key) {
        if (key.isEmpty() || key.startsWith("@")) return true; // A donor's consent is never learned.
        if (!ProductionChain.permitted(w,key)) return false;
        scopes.put(key,w.book.getCompound(key).copy());
        return true;
    }

    private static String liquid(FluidStack fluid) {
        if (fluid==null || fluid.isEmpty()) return "";
        var id=new FluidStack(fluid,1).writeToNBT(new CompoundTag()).toString();
        return id.length()>380?"":"mB/"+id;
    }

    // Record supplied amounts, not theoretical yields. A returnable cell is
    // never considered feedstock. Keep tagged fluids and solids disjoint.
    static void manifest(CompoundTag note,CompoundTag lot,String product) {
        if (product.isEmpty()) return;
        var parts=new CompoundTag();
        for (var raw:lot.getList("Rows",10)) {
            var row=(CompoundTag)raw;
            if (row.getBoolean("Carrier") || row.contains("Recycle")) continue;
            var stack=ItemStack.of(row);
            String key=MethodTrial.material(stack);
            int n=row.getInt("Qty");
            if (row.contains("mB")) {
                var fluid=FluidUtil.getFluidContained(stack).orElse(FluidStack.EMPTY);
                key=liquid(fluid);
                n=row.getInt("mB");
                if (fluid.getAmount()!=n || row.getInt("Qty")!=1) return;
            }
            if (key.isEmpty() || n<1 || n>Integer.MAX_VALUE-parts.getInt(key)) return;
            parts.putInt(key,parts.getInt(key)+n);
        }
        if (!parts.isEmpty()) {
            note.put("Debit",parts);
            note.putString("Made",product);
        }
    }

    static void begin(CrewOrder w,CompoundTag lot) {
        if (w.job.contains("Trial") || !w.job.hasUUID("Id") || !w.job.hasUUID("Issuer") || !w.job.getBoolean("Active")
                || !CrewOrder.matches(w.job,"A",w.hand.getUUID()) || !lot.contains("Ports")) return;
        var port=IndustryPort.open(w,lot.getString("Key"));
        if (port==null || !port.error.isEmpty() || !port.matches(lot)) return;
        var rows=lot.getList("Rows",10);
        boolean fluid=lot.contains("Reagent") || lot.contains("CarryMB");
        for (var raw:rows) if (((CompoundTag)raw).contains("mB")) fluid=true;
        if (!fluid && !(port.machine instanceof WorkableElectricMultiblockMachine)
                && rows.size()<2 && lot.getInt("Depth")<2 && !w.job.contains(JOURNAL)) return;
        var scopes=new CompoundTag();
        if (!stamp(w,scopes,port.key) || !stamp(w,scopes,"仓库")
                || !stamp(w,scopes,w.job.contains("Tank")?w.job.getString("Tank"):"交付箱")) return;
        for (var raw:rows) if (!stamp(w,scopes,((CompoundTag)raw).getString("From"))) return;
        var definition=definition(w,lot.getString("Recipe"));
        if (definition.isEmpty() || port.fingerprint().length()>2048) return;
        var note=new CompoundTag();
        note.putUUID("Order",w.job.getUUID("Id"));
        note.putUUID("Teacher",w.job.getUUID("Issuer"));
        note.putUUID("Worker",w.hand.getUUID());
        note.put("Scopes",scopes);
        note.putString("Key",port.key);
        note.putString("Recipe",lot.getString("Recipe"));
        note.putString("Definition",definition);
        note.putString("Ports",port.fingerprint());
        note.putString("Setup",setup(w,port));
        String form=arrangement(w,port);
        if (!form.isEmpty() && form.length()<=1024) note.putString("Arrangement",form);
        note.putBoolean("Fluid",lot.contains("CarryMB"));
        manifest(note,lot,lot.contains("CarryMB")?liquid(FluidDelivery.outputKind(w,lot)):MethodTrial.material(ItemStack.of(lot.getCompound("Goal"))));
        note.putLong("Start",w.now);
        lot.put(BATCH,note);
    }

    private static boolean valid(CrewOrder w,IndustryPort p,String id,CompoundTag note) {
        if (p==null || !p.error.isEmpty() || !note.hasUUID("Worker") || !note.hasUUID("Teacher")
                || !w.hand.getUUID().equals(note.getUUID("Worker")) || !w.band.canManage(note.getUUID("Teacher"))
                || !p.key.equals(note.getString("Key")) || !note.getString("Recipe").equals(id)
                || !note.getString("Ports").equals(p.fingerprint()) || !note.getString("Setup").equals(setup(w,p))) return false;
        var scopes=note.getCompound("Scopes");
        if (!scopes.contains(p.key) || !scopes.contains("仓库")) return false;
        for (String key:scopes.getAllKeys())
            if (!ProductionChain.permitted(w,key) || !w.book.getCompound(key).equals(scopes.getCompound(key))) return false;
        return (!note.contains("Arrangement") || note.getString("Arrangement").equals(arrangement(w,p)))
                && !note.getString("Definition").isEmpty() && note.getString("Definition").equals(definition(w,id));
    }

    // Called by FactoryProcess after checking the GT completion callback, moving
    // the physical output into authorized inventory and releasing the lot.
    static void collected(CrewOrder w,CompoundTag lot,TeachingEvidence.Cause cause) {
        if (!lot.contains(BATCH)) return;
        var note=lot.getCompound(BATCH);
        lot.remove(BATCH);
        if (cause==TeachingEvidence.Cause.METHOD && lot.hasUUID("Ticket") && lot.getBoolean("Sent"))
            feedback(w,note,false);
        if (cause!=TeachingEvidence.Cause.PASS || !lot.getBoolean("Checked") || !lot.hasUUID("Ticket")
                || !lot.getBoolean("Sent") || lot.getInt("Actual")<=0 || !w.job.getBoolean("Active")
                || !w.job.hasUUID("Id") || !w.job.getUUID("Id").equals(note.getUUID("Order"))
                || !valid(w,IndustryPort.open(w,note.getString("Key")),lot.getString("Recipe"),note)) return;
        var book=w.job.getList(JOURNAL,10);
        for (var raw:book) {
            var row=(CompoundTag)raw;
            if (row.getUUID("Ticket").equals(lot.getUUID("Ticket"))) return;
        }
        note.putUUID("Ticket",lot.getUUID("Ticket"));
        note.putInt("Actual",lot.getInt("Actual"));
        note.putInt("Amount",lot.getInt("Actual"));
        note.putLong("End",w.now);
        if (book.size()>=CAP) book.remove(0);
        int links=NpcRehearsal.parents(book,note);
        if (links>0) note.putInt("InputsSeen",links);
        book.add(note);
        w.job.put(JOURNAL,book);
        feedback(w,note,true);
    }

    private static void feedback(CrewOrder w,CompoundTag note,boolean success) {
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var entry=skills.getCompound(SKILL).getCompound(note.getString("Key")+"/"+note.getString("Recipe"));
        if (entry.isEmpty() || !skills.hasUUID("Team") || !w.band.commander.equals(skills.getUUID("Team"))
                || !note.getCompound("Scopes").equals(entry.getCompound("Scopes"))
                || !note.getString("Ports").equals(entry.getString("Ports"))
                || !note.getString("Setup").equals(entry.getString("Setup"))
                || !note.getString("Definition").equals(entry.getString("Definition"))
                || !entry.hasUUID("Teacher") || !w.band.canManage(entry.getUUID("Teacher"))) return;
        NpcRehearsal.trial(entry,"Repeat",w.now,success);
    }

    static String confirm(ServerPlayer p,BandData.Band b,HandEntity h) {
        var w=new CrewOrder(p.serverLevel(),h,b);
        // Dispatch deliberately omits completed lanes. Read the retained receipt
        // without reactivating or mutating any assignment.
        var job=FactoryFleet.jobs(b.workOrder.getCompound("Job")).stream()
                .filter(j->CrewOrder.matches(j,"A",h.getUUID())).findFirst().orElseGet(CompoundTag::new);
        if (!job.hasUUID("Issuer") || !job.getUUID("Issuer").equals(p.getUUID()) || !b.canManage(p.getUUID())
                || !CrewOrder.matches(job,"A",h.getUUID()) || job.getBoolean("Active") || !job.getString("Stage").equals("完成")
                || !job.hasUUID("Id") || h.distanceToSqr(p)>32*32 || !h.isAlive() || p.isSpectator())
            return "只接受本人下达并由这位主办正式完成的订单，需在主办身边复核";
        if (job.getBoolean("SignedTaught")) return "这张订单已经签收教学，不能重复使用";
        var observations=job.getList(JOURNAL,10);
        if (observations.isEmpty()) return "未找到可复核的多级、合流、多方块或流体实收记录，试车请用 教学 试车";
        var old=h.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var skills=old.hasUUID("Team") && b.commander.equals(old.getUUID("Team"))?old.copy():new CompoundTag();
        skills.putUUID("Team",b.commander);
        var saved=skills.getCompound(SKILL);
        var summary=new java.util.StringJoiner("，");
        for (var raw:observations) {
            var note=(CompoundTag)raw;
            var id=note.getString("Recipe");
            var key=note.getString("Key");
            if (!note.hasUUID("Ticket") || !note.hasUUID("Order") || !note.getUUID("Order").equals(job.getUUID("Id"))
                    || !note.hasUUID("Teacher") || !p.getUUID().equals(note.getUUID("Teacher")) || note.getInt("Actual")<=0
                    || !valid(w,IndustryPort.open(w,key),id,note)) return "批次、控制器、仓口、电路、权限或配方变化，未写入";
            String index=key+"/"+id;
            if (saved.size()>=CAP && !saved.contains(index)) saved.getAllKeys().stream()
                    .min(java.util.Comparator.comparingLong(k->saved.getCompound(k).getLong("End"))).ifPresent(saved::remove);
            saved.put(index,note.copy());
            summary.add(describe(note));
        }
        skills.put(SKILL,saved);
        h.getPersistentData().put(FieldTeaching.SKILLS,skills);
        job.putBoolean("SignedTaught",true);
        BandData.get(w.level).setDirty();
        return "已学会签收工艺 "+summary+"。原工位仍有效时可在同类授权设备复核同一配方，概率产物按实收结算";
    }

    private static String describe(CompoundTag note) {
        return note.getString("Key")+" "+note.getString("Recipe")+" 实收 "+note.getInt("Actual")
                +(note.getBoolean("Fluid")?" mB":" 件")+"，历时 "+Math.max(1,note.getLong("End")-note.getLong("Start"))+" 刻"
                +(note.getInt("InputsSeen")>0?"，可对应 "+note.getInt("InputsSeen")+" 种前道实收物资":"");
    }

    static String summary(HandEntity h,BandData.Band b) {
        var data=h.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (!data.hasUUID("Team") || !b.commander.equals(data.getUUID("Team"))) return "";
        var saved=data.getCompound(SKILL);
        var result=new StringBuilder();
        for (var key:saved.getAllKeys()) {
            var note=saved.getCompound(key);
            if (note.hasUUID("Teacher") && b.canManage(note.getUUID("Teacher"))) {
                result.append("\n正式签收  ").append(describe(note));
                if (note.contains("Arrangement")) result.append("，可比较同配方的其他授权设备");
            }
            if (result.length()>540) break;
        }
        return result.toString();
    }

    static double cost(CrewOrder w,IndustryPort p,String recipe) {
        var data=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (!data.contains(SKILL) || !data.hasUUID("Team") || !w.band.commander.equals(data.getUUID("Team"))) return 0;
        var book=data.getCompound(SKILL);
        var key=p.key+"/"+recipe;
        if (book.contains(key)) {
            var note=book.getCompound(key);
            if (!valid(w,p,recipe,note)) return 0;
            double confidence=NpcRehearsal.confidence(note,"Repeat",w.now);
            if (confidence==0) return 0;
            // A completed earlier run of the original lesson alone cannot
            // justify continuation. Match fresh receipts for this active job.
            int links=note.getInt("InputsSeen")>0 ? NpcRehearsal.parents(w.job.getList(JOURNAL,10),note):0;
            return -confidence*(Math.min(2,links)+Math.max(.5,4.0/(1+Math.max(0,note.getLong("End")-note.getLong("Start"))/600.0)));
        }
        // A signed order is already first-hand practice. Retain the original
        // permission scope and compare only a live, independently opened port.
        for (String index:book.getAllKeys()) {
            var note=book.getCompound(index);
            if (!recipe.equals(note.getString("Recipe")) || note.getString("Arrangement").isEmpty()
                    || !note.hasUUID("Ticket") || note.getInt("Actual")<=0 || !FactoryFleet.machine(p.key)
                    || !ProductionChain.permitted(w,p.key) || !p.error.isEmpty()
                    || !note.getString("Arrangement").equals(arrangement(w,p))) continue;
            var source=IndustryPort.open(w,note.getString("Key"));
            if (source==null || p.at.equals(source.at) || !valid(w,source,recipe,note)) continue;
            var dest=IndustryPort.open(w,p.key);
            if (dest==null || dest.machine!=p.machine || !dest.fingerprint().equals(p.fingerprint())
                    || !dest.blocked().isEmpty() || !CycleReceipt.read(dest).isEmpty()) continue;
            var live=WetDesignGT.byId(w.level,recipe);
            if (live.getType()!=dest.machine.getRecipeType() || live.getInputEUt().voltage()>dest.voltage
                    || live.getInputEUt().getTotalEU()>dest.energy) continue;
            var sheet=WetDesignGT.describe(live);
            if (!sheet.solids().isEmpty() && dest.inputs.isEmpty() || !sheet.feeds().isEmpty() && dest.sources.isEmpty()
                    || sheet.products().size()>dest.itemOutputs() || !sheet.drains().isEmpty() && dest.drains.isEmpty()) continue;
            return -.4*NpcRehearsal.confidence(note,"Repeat",w.now);
        }
        return 0;
    }
}
