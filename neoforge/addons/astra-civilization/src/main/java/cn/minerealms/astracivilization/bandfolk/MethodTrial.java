package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import com.gregtechceu.gtceu.api.machine.*;
import net.minecraft.world.item.ItemStack;

/** Teaching is a preference among legal options, never an additional capability. */
final class MethodTrial {
    static String setup(SimpleTieredMachine mill,int face) {
        var slots=mill.getCircuitInventory();
        ItemStack circuit=slots==null || slots.getSlots()==0 ? ItemStack.EMPTY:slots.getStackInSlot(0);
        return mill.getRecipeType()+" "+mill.getOverclockVoltage()+"V 输入"+face+" 输出"+mill.getOutputFacingItems()
                +" 正面"+mill.getFrontFacing()+" 电路"+circuit.save(NeoCivilCompat.REGISTRIES)
                +(mill.getOutputFacingItems()==mill.getOutputFacingFluids()?"":" 液体输出"+mill.getOutputFacingFluids())
                +(mill.isAllowInputFromOutputSideItems()?" 物品输出面可输入":"")
                +(mill.isAllowInputFromOutputSideFluids()?" 流体输出面可输入":"");
    }

    // A player can build the same line around a corner. Rotate all horizontal ports
    // together; neither a mirror nor changing just the inlet is a rotation.
    private static String relative(Direction front,Direction side) {
        if (side==null) return "-";
        if (side.getAxis().isVertical()) return side.name();
        return Integer.toString(Math.floorMod(side.get2DDataValue()-front.get2DDataValue(),4));
    }

    static String geometry(SimpleTieredMachine mill,int face) {
        return arrangement(mill,face,true);
    }

    // Voltage is rechecked against each live recipe when moving a witnessed
    // operation. Keep it in the original geometry for invalidation and saves.
    static String arrangement(SimpleTieredMachine mill,int face,boolean voltage) {
        var front=mill.getFrontFacing();
        if (front==null || front.getAxis().isVertical() || face<0 || face>5) return "";
        var slots=mill.getCircuitInventory();
        var circuit=slots==null || slots.getSlots()==0 ? ItemStack.EMPTY:slots.getStackInSlot(0);
        return mill.getRecipeType()+"/"+(voltage?mill.getOverclockVoltage():"*")+"/"+circuit.save(NeoCivilCompat.REGISTRIES)
             +"/"+relative(front,Direction.from3DDataValue(face))+"/"+relative(front,mill.getOutputFacingItems())
             +"/"+relative(front,mill.getOutputFacingFluids())+"/"+mill.isAutoOutputItems()+"/"+mill.isAutoOutputFluids()
             +"/"+mill.isAllowInputFromOutputSideItems()+"/"+mill.isAllowInputFromOutputSideFluids();
    }

    static void teach(ServerLevel level,BandData.Band band,CompoundTag skills,String id,BlockPos at,ItemStack output) {
        teach(level,band,skills,id,at,output,null);
    }

    private static void teach(ServerLevel level,BandData.Band band,CompoundTag skills,String id,BlockPos at,ItemStack output,CompoundTag receipt) {
        if (!(MetaMachine.getMachine(level,at) instanceof SimpleTieredMachine mill)) return;
        var steps=skills.getCompound("Steps");
        for (String known:new ArrayList<>(steps.getAllKeys())) if (!skills.getCompound("Methods").contains(known)) steps.remove(known);
        for (String key:FactoryFleet.machines(band.workOrder)) {
            var mark=band.workOrder.getCompound(key);
            if (!CrewOrders.samePlace(mark,level,at) || mark.hasUUID("Issuer") && !band.canManage(mark.getUUID("Issuer"))
                    || receipt!=null && !key.equals(receipt.getString("Key"))) continue;
            var row=new CompoundTag();
            row.putString("Setup",setup(mill,mark.getInt("Face")));
            row.putString("Geometry",geometry(mill,mark.getInt("Face")));
            row.putString("Family",ProcedureMemory.signature(level,id));
            row.putString("Expected",WorkshopRecipes.id(output.getItem()));
            row.putLong("Taught",level.getGameTime());
            var methods=skills.getCompound("Methods");
            if (!methods.hasUUID(id) || !band.canManage(methods.getUUID(id))) return;
            var teacher=methods.getUUID(id);
            var history=skills.getCompound("Instructors");
            // Keep prior demonstrations from different authorized players selectable.
            for (String k:new ArrayList<>(history.getAllKeys()))
                if (!methods.contains(history.getCompound(k).getString("Example"))) history.remove(k);
            for (String k:steps.getAllKeys()) {
                if (!methods.hasUUID(k) || k.equals(id)) continue;
                var old=steps.getCompound(k);
                var source=old.hasUUID("Teacher")?old.getUUID("Teacher"):methods.getUUID(k);
                String name=source+"/"+k;
                if (history.contains(name) || history.size()>=32) continue;
                var copy=old.copy();
                copy.putUUID("Teacher",source);
                copy.putString("Example",k);
                history.put(name,copy);
            }
            row.putUUID("Teacher",teacher);
            row.putString("Example",id);
            row.putString("Guard",guard(level,id));
            if (receipt!=null) {
                row.putUUID("Ticket",receipt.getUUID("Ticket"));
                row.putString("FullRecipe",receipt.getString("FullRecipe"));
                row.putLong("Elapsed",receipt.getLong("End")-receipt.getLong("Start"));
                row.putInt("Received",receipt.getInt("Actual"));
            }
            String name=teacher+"/"+id;
            if (!history.contains(name) && history.size()>=32)
                history.getAllKeys().stream().min(Comparator.comparingLong(k->history.getCompound(k).getLong("Taught"))).ifPresent(history::remove);
            history.put(name,row.copy());
            skills.put("Instructors",history);
            steps.put(id,row);
            skills.put("Steps",steps);
            return;
        }
    }

    private record Lesson(String example,UUID teacher,String setup,double cost) {}

    static String recipeKey(WetDesignGT.Sheet sheet) {
        var r=sheet.recipe();
        var key=new StringBuilder(r.id.toString()).append('/').append(r.duration).append('/')
                .append(r.getInputEUt().getTotalEU()).append('/').append(sheet.circuit());
        for (var items:List.of(sheet.solids(),sheet.products())) {
            key.append('|');
            for (var item:items) key.append(item.save(NeoCivilCompat.REGISTRIES));
        }
        for (var fluids:List.of(sheet.feeds(),sheet.drains())) {
            key.append('|');
            for (var fluid:fluids) key.append(fluid.save(NeoCivilCompat.REGISTRIES));
        }
        for (var outputs:r.outputs.values()) for (var entry:outputs) key.append('/').append(entry.chance).append('/').append(entry.maxChance);
        return key.length()<=4096?key.toString():"";
    }

    private static boolean unchanged(ServerLevel level,String id,CompoundTag test) {
        if (test.getString("FullRecipe").isEmpty()) return false;
        try { return test.getString("FullRecipe").equals(recipeKey(WetDesignGT.describe(WetDesignGT.byId(level,id)))); }
        catch (IllegalArgumentException unavailable) { return false; }
    }

    // Revalidate the recorded setup before the first irreversible deposit. Older saves lack these fields.
    static boolean setupUnchanged(CrewOrder w,IndustryPort port,CompoundTag test,WetDesignGT.Sheet sheet) {
        if (test.contains("LessonSetup") && (!(port.machine instanceof SimpleTieredMachine mill)
                || !test.getString("LessonSetup").equals(setup(mill,w.book.getCompound(port.key).getInt("Face"))))) return false;
        if (test.getString("FullRecipe").isEmpty()) return true;
        return sheet==null?unchanged(w.level,test.getString("Recipe"),test):test.getString("FullRecipe").equals(recipeKey(sheet));
    }

    static String teachReceipt(net.minecraft.server.level.ServerPlayer player,BandData.Band band,HandEntity worker) {
        var level=player.serverLevel();
        var job=band.workOrder.getCompound("Job");
        var trial=job.getCompound("Trial");
        String id=trial.getString("Recipe");
        if (job.getBoolean("Active") || !trial.getBoolean("Verified") || !trial.hasUUID("Ticket")
                || !CrewOrder.matches(job,"A",worker.getUUID()) || !job.hasUUID("Issuer")
                || !player.getUUID().equals(job.getUUID("Issuer")) || !band.canManage(player.getUUID())
                || !level.dimension().location().toString().equals(trial.getString("World"))
                || worker.distanceToSqr(player)>32*32 || !worker.isAlive())
            return "需由刚才下单的指挥者和实际签收的主办，在试车维度确认";
        if (trial.getBoolean("Taught")) return "本批已确认，不重复记功";
        var w=new CrewOrder(level,worker,band);
        var p=IndustryPort.open(w,trial.getString("Key"));
        if (p==null || !p.fingerprint().equals(trial.getString("Ports")) || !(p.machine instanceof SimpleTieredMachine mill)
                || !trial.getString("LessonSetup").equals(setup(mill,w.book.getCompound(p.key).getInt("Face")))
                || !unchanged(level,id,trial)) return "需重新核对单方块、仓口、电路、输入面、配方与授权";
        var skills=worker.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (!skills.hasUUID("Team") || !band.commander.equals(skills.getUUID("Team"))) skills=new CompoundTag();
        skills.putUUID("Team",band.commander);
        var methods=skills.getCompound("Methods");
        if (methods.size()>=24 && !methods.contains(id)) methods.remove(new TreeSet<>(methods.getAllKeys()).first());
        methods.putUUID(id,player.getUUID());
        skills.put("Methods",methods);
        ProcedureMemory.teach(level,skills,id);
        teach(level,band,skills,id,p.at,w.product,trial);
        worker.getPersistentData().put(FieldTeaching.SKILLS,skills);
        trial.putBoolean("Taught",true);
        BandData.get(level).setDirty();
        return "已学会已签收工艺 "+id+"，实收 "+trial.getInt("Actual")+(job.contains("Tank")?" mB":" 件")
                +"，总用时 "+(trial.getLong("End")-trial.getLong("Start"))+" 刻。仍须复查实机";
    }

    static String guard(ServerLevel level,String id) {
        var key=net.minecraft.resources.ResourceLocation.tryParse(id);
        if (key==null || !(level.getRecipeManager().byKey(key).map(net.minecraft.world.item.crafting.RecipeHolder::value).orElse(null)
                instanceof com.gregtechceu.gtceu.api.recipe.kind.GTRecipe r))
            return "";
        var items=r.getOutputContents(com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP);
        if (items.size()!=1 || !(items.get(0).content instanceof net.minecraft.world.item.crafting.Ingredient result)
                || result.getItems().length!=1) return "";
        return r.getInputEUt().getTotalEU()+"/"+r.duration+"/"+result.getItems()[0].save(NeoCivilCompat.REGISTRIES);
    }

    private static Lesson select(CrewOrder w,IndustryPort port,String id) {
        if (!w.hand.getPersistentData().contains(FieldTeaching.SKILLS) || !(port.machine instanceof SimpleTieredMachine mill)
                || !ProductionChain.permitted(w,port.key)) return null;
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (!skills.hasUUID("Team") || !w.band.commander.equals(skills.getUUID("Team"))) return null;
        var methods=skills.getCompound("Methods");
        var lessons=skills.getCompound("Instructors");
        boolean legacy=lessons.isEmpty();
        if (legacy) lessons=skills.getCompound("Steps");
        if (lessons.isEmpty()) return null;
        String setup=setup(mill,w.book.getCompound(port.key).getInt("Face"));
        String shape=ProcedureMemory.signature(w.level,id);
        String layout=geometry(mill,w.book.getCompound(port.key).getInt("Face"));
        Lesson best=null;
        for (String k:lessons.getAllKeys()) {
            var row=lessons.getCompound(k);
            String example=legacy?k:row.getString("Example");
            if (!methods.hasUUID(example) || !shape.equals(row.getString("Family"))) continue;
            var proof=row.getCompound("Workflow");
            boolean relocated=proof.contains("Station") && !port.key.equals(proof.getString("Key"));
            boolean turned=relocated || !setup.equals(row.getString("Setup"));
            if (row.contains("Geometry") && !row.getString("Geometry").equals(layout)
                    && (!relocated || !proof.getString("Arrangement").equals(arrangement(mill,w.book.getCompound(port.key).getInt("Face"),false)))) continue;
            if (turned && (layout.isEmpty() || !row.contains("Geometry") || row.hasUUID("Ticket") || shape.isEmpty())) continue;
            UUID teacher=legacy?methods.getUUID(example):row.hasUUID("Teacher")?row.getUUID("Teacher"):null;
            boolean exact=example.equals(id);
            if (row.hasUUID("Ticket")?(!exact || !unchanged(w.level,id,row)):shape.isEmpty()) continue;
            if (teacher==null || !w.band.canManage(teacher)
                    || !exact && !shape.equals(ProcedureMemory.signature(w.level,example))
                    || row.contains("Guard") && !row.getString("Guard").equals(guard(w.level,example))) continue;
            boolean witnessed=row.contains("Workflow");
            if (witnessed && (!ProductionLesson.compatible(w.level,w.band,mill,row,id)
                    || !ProductionLesson.intact(w,port,skills,row))) continue;
            var past=skills.getCompound("Practice").getCompound(teacher+"/"+id);
            double cost=(exact?-3:-1)+(turned?.75:0)+TeachingEvidence.cost(w,teacher,TeachingEvidence.MACHINE)*.5;
            if (witnessed) cost-=relocated?(exact?2:1):(exact?6:2);
            if (setup.equals(past.getString("Setup")) && example.equals(past.getString("Example"))
                    && Objects.equals(proof.get("Course"),past.get("Course"))) {
                if ((!exact || turned) && past.getInt("Faults")>0 && w.now-past.getLong("Updated")<1200) continue;
                cost=adjust(cost,past);
            }
            if (best==null || cost<best.cost || cost==best.cost && teacher.compareTo(best.teacher)<0)
                best=new Lesson(example,teacher,setup,cost);
        }
        return best;
    }

    static double preference(CrewOrder w,IndustryPort port,String id) {
        double recorded=ObservedLine.preference(w.hand,w.band,port.key,id);
        if (!w.hand.getPersistentData().contains(FieldTeaching.SKILLS)) return recorded;
        double signed=Math.min(recorded,SignedProcess.cost(w,port,id));
        var lesson=select(w,port,id);
        if (lesson!=null) return lesson.cost>0?lesson.cost:Math.min(lesson.cost,signed);
        // Saves before setup recording used a very small preference and no procedure trace.
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        return skills.contains("Steps")?signed:Math.min(signed,FieldTeaching.adjustment(w.hand,id));
    }

    static double benchCost(CrewOrder w,String key,String id) {
        double cost=w.hand.mind.lessons.method(id);
        double recorded=ObservedLine.preference(w.hand,w.band,key,id);
        if (!w.hand.getPersistentData().contains(FieldTeaching.SKILLS)) return cost+recorded;
        var port=IndustryPort.open(w,key);
        if (port==null) return cost;
        var lesson=select(w,port,id);
        if (lesson==null) return cost+recorded;
        // Replace the generic teacher bonus, never stack it with the same example.
        return cost-FieldTeaching.adjustment(w.hand,id)+(lesson.cost>0?lesson.cost:Math.min(lesson.cost,recorded));
    }

    // Only a successful, signed-off previous step in this order can explain a
    // continuation. Match a real input, including subtype/NBT. No virtual inventory.
    static double sequence(CrewOrder w,IndustryPort port,String id,net.minecraft.nbt.ListTag inputs) {
        var tail=previous(w,id);
        if (tail.isEmpty() || !tail.hasUUID("Worker") || !tail.getUUID("Worker").equals(w.hand.getUUID())
                || !tail.hasUUID("Order") || !w.job.hasUUID("Id") || !w.job.getUUID("Id").equals(tail.getUUID("Order"))
                || !tail.getString("World").equals(w.level.dimension().location().toString())
                || !tail.hasUUID("Coach") || !w.band.canManage(tail.getUUID("Coach"))
                || !links(tail,id,inputs,w.now)) return 0;
        var teacher=tail.getUUID("Coach");
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        var recipe=tail.getString("Recipe");
        var example=tail.contains("Example")?tail.getString("Example"):recipe;
        var prior=skills.getCompound("Instructors").getCompound(teacher+"/"+example);
        if (!skills.getCompound("Methods").hasUUID(example) || !prior.hasUUID("Teacher")
                || !teacher.equals(prior.getUUID("Teacher")) || prior.getLong("Taught")>tail.getLong("At")
                || !tail.hasUUID("Course") && !tail.getString("Setup").equals(prior.getString("Setup"))
                || !prior.getString("Guard").equals(guard(w.level,example))
                || prior.hasUUID("Ticket") && !unchanged(w.level,recipe,prior)) return 0;
        var next=select(w,port,id);
        if (next==null || !next.teacher.equals(teacher) || next.cost>=0) return 0;
        var first=prior.getCompound("Workflow");
        var second=skills.getCompound("Instructors").getCompound(teacher+"/"+next.example).getCompound("Workflow");
        if (first.hasUUID("Course") || second.hasUUID("Course")) {
            // A transferred pass must be signed off at the previous real machine,
            // not inferred from the matching recipe family or the order's target.
            if (!first.hasUUID("Course") || !second.hasUUID("Course") || !tail.hasUUID("Course")
                    || !first.getUUID("Course").equals(second.getUUID("Course"))
                    || !tail.getUUID("Course").equals(first.getUUID("Course"))
                    || first.getInt("Index")+1!=second.getInt("Index")
                    || matched(tail,inputs)*Math.max(1,second.getInt("Runs"))!=second.getInt("Used")
                    || !tail.getString("Guard").equals(guard(w.level,recipe))) return 0;
            var station=IndustryPort.open(w,tail.getString("Key"));
            var before=station==null?null:select(w,station,recipe);
            if (before==null || before.cost>=0 || !example.equals(before.example) || !teacher.equals(before.teacher)
                    || !before.setup.equals(tail.getString("Setup")) || station.at.asLong()!=tail.getLong("Station")) return 0;
            return -Math.min(8,3+tail.getInt("Length"));
        }
        return example.equals(recipe) && next.example.equals(id)?-Math.min(5,1+tail.getInt("Length")):0;
    }

    static boolean links(CompoundTag tail,String id,net.minecraft.nbt.ListTag inputs,long now) {
        if (tail.getString("Recipe").equals(id) || now<tail.getLong("At") || now-tail.getLong("At")>24000
                || tail.getInt("Actual")<=0 || tail.getString("Material").isEmpty()) return false;
        return matched(tail,inputs)>0;
    }

    // Split stock rows are one requirement, not separate chances to pass the
    // quantity check. A partial handoff can explain multiple consecutive runs.
    private static int matched(CompoundTag tail,net.minecraft.nbt.ListTag inputs) {
        int count=0;
        for (int i=0;i<inputs.size();i++) {
            var row=inputs.getCompound(i);
            if (row.contains("mB")) continue;
            var stack=NeoCivilCompat.item(row);
            if (stack.isEmpty() || !material(stack).equals(tail.getString("Material"))) continue;
            int n=row.getInt("Qty");
            if (n<=0 || n>tail.getInt("Actual")-count) return 0;
            count+=n;
        }
        return count;
    }

    private static CompoundTag previous(CrewOrder w,String id) {
        var tail=w.job.getCompound("LastLesson");
        return tail.getString("Recipe").equals(id) && tail.contains("Unused")?tail.getCompound("Unused"):tail;
    }

    static String material(ItemStack stack) {
        if (stack.isEmpty()) return "";
        var spec=stack.copyWithCount(1).save(NeoCivilCompat.REGISTRIES).toString();
        return spec.length()>384?"":spec;
    }

    private static void retain(CrewOrder w,CompoundTag lot,String id,UUID teacher) {
        if (!lot.getBoolean("Checked") || !lot.hasUUID("Ticket") || lot.getInt("Actual")<=0
                || lot.contains("Reagent") || !w.job.hasUUID("Id")) return;
        var item=material(NeoCivilCompat.item(lot.getCompound("Goal")));
        if (item.isEmpty()) return;
        var row=new CompoundTag();
        String example=lot.getString("Example");
        if (lot.hasUUID("Course")) {
            row.putUUID("Course",lot.getUUID("Course"));
            row.putString("Example",example);
            row.putString("Key",lot.getString("Key"));
            row.putLong("Station",lot.getLong("At"));
            row.putString("Guard",guard(w.level,id));
        } else if (!id.equals(example)) return;
        row.putString("Recipe",id);
        row.putString("Setup",lot.getString("Practiced"));
        row.putInt("Actual",lot.getInt("Actual"));
        row.putString("Material",item);
        row.putLong("At",w.now);
        row.putUUID("Order",w.job.getUUID("Id"));
        row.putUUID("Worker",w.hand.getUUID());
        row.putUUID("Coach",teacher);
        row.putString("World",w.level.dimension().location().toString());
        row.putInt("Length",Math.max(1,Math.min(8,lot.getInt("LessonChain"))));
        if (lot.hasUUID("Course")) {
            var prior=lot.getCompound("EarlierRuns");
            var tickets=new net.minecraft.nbt.ListTag();
            if (prior.hasUUID("Course") && prior.getUUID("Course").equals(lot.getUUID("Course"))
                    && row.getString("Material").equals(prior.getString("Material"))
                    && row.getString("Guard").equals(prior.getString("Guard"))
                    && prior.getInt("Actual")>0 && prior.getInt("Actual")<=1024-lot.getInt("Actual")) {
                tickets=prior.getList("Tickets",11).copy();
                if (tickets.isEmpty() || tickets.size()>=16) return;
                row.putInt("Actual",prior.getInt("Actual")+lot.getInt("Actual"));
                row.putLong("At",prior.getLong("At"));
            }
            var ticket=net.minecraft.nbt.NbtUtils.createUUID(lot.getUUID("Ticket"));
            if (tickets.contains(ticket)) return;
            tickets.add(ticket);
            row.put("Tickets",tickets);
            if (lot.contains("Unused")) row.put("Unused",lot.getCompound("Unused").copy());
        }
        w.job.put("LastLesson",row);
    }

    static double adjust(double base,CompoundTag result) {
        int clean=result.getInt("Clean");
        return base+Math.min(100,result.getInt("Faults")*15)
                -(clean<2?0:Math.min(12,clean*2)/(1+result.getDouble("Ticks")/400));
    }

    static void start(CrewOrder w,CompoundTag lot) {
        String id=lot.getString("Recipe");
        if (!id.isEmpty()) SignedProcess.begin(w,lot);
        if (id.isEmpty()) return;
        if (w.hand.getPersistentData().contains("BandfolkShopLessons")) {
            var observed=IndustryPort.open(w,lot.getString("Key"));
            if (observed!=null && observed.error.isEmpty() && observed.at.asLong()==lot.getLong("At")
                    && preference(w,observed,id)==0) ShopWitness.chosen(w,observed,lot);
        }
        if (!w.hand.getPersistentData().contains(FieldTeaching.SKILLS)) return;
        var port=IndustryPort.open(w,lot.getString("Key"));
        if (port==null || !port.error.isEmpty() || port.at.asLong()!=lot.getLong("At")) return;
        var lesson=select(w,port,id);
        if (lesson==null) return;
        var inputs=lot.getList("Rows",10);
        if (sequence(w,port,id,inputs)<0) {
            var tail=previous(w,id);
            int length=Math.min(8,1+tail.getInt("Length"));
            lot.putInt("LessonChain",length);
            TaskTrace.record(w,"衔接","按实收中间料复核第 "+length+" 步 "+id);
            int spare=tail.getInt("Actual")-matched(tail,inputs);
            if (tail.hasUUID("Course") && spare>0) {
                var rest=tail.copy();
                rest.remove("Unused");
                rest.putInt("Actual",spare);
                lot.put("Unused",rest);
            }
        }
        lot.putString("Practiced",lesson.setup);
        if (port.machine instanceof SimpleTieredMachine mill)
            lot.putString("PracticeLayout",geometry(mill,w.book.getCompound(port.key).getInt("Face")));
        lot.putString("Example",lesson.example);
        var trace=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS).getCompound("Instructors")
                .getCompound(lesson.teacher+"/"+lesson.example).getCompound("Workflow");
        if (trace.hasUUID("Course")) {
            lot.putUUID("Course",trace.getUUID("Course"));
            var last=w.job.getCompound("LastLesson");
            if (id.equals(last.getString("Recipe")) && last.contains("Tickets")
                    && last.hasUUID("Order") && w.job.hasUUID("Id") && last.getUUID("Order").equals(w.job.getUUID("Id"))
                    && last.hasUUID("Coach") && last.getUUID("Coach").equals(lesson.teacher)
                    && last.hasUUID("Worker") && last.getUUID("Worker").equals(w.hand.getUUID())
                    && lesson.setup.equals(last.getString("Setup")) && port.key.equals(last.getString("Key"))
                    && port.at.asLong()==last.getLong("Station") && w.now>=last.getLong("At")
                    && w.now-last.getLong("At")<=24000 && w.level.dimension().location().toString().equals(last.getString("World"))) {
                var carried=last.copy();
                carried.remove("Unused");
                lot.put("EarlierRuns",carried);
            }
            if (!port.key.equals(trace.getString("Key")))
                TaskTrace.record(w,"迁移",trace.getString("Key")+" → "+port.key+"，按现机 "+port.voltage+"V 复核 "+id);
        }
        lot.putUUID("Instructor",lesson.teacher);
        lot.putLong("PracticeAt",w.now);
    }

    static void result(CrewOrder w,CompoundTag lot,boolean success) {
        result(w,lot,success?TeachingEvidence.Cause.PASS:TeachingEvidence.Cause.METHOD);
    }

    static void result(CrewOrder w,CompoundTag lot,TeachingEvidence.Cause cause) {
        if (lot.getBoolean("Relieved")) return; // neither worker independently witnessed the full run
        ShopWitness.outcome(w,lot,cause);
        SignedProcess.collected(w,lot,cause);
        if (lot.hasUUID("Ticket") && !lot.getBoolean("StudyChecked")
                && (cause==TeachingEvidence.Cause.METHOD || cause==TeachingEvidence.Cause.PASS
                && lot.getBoolean("Checked") && lot.getInt("Actual")>0)) {
            lot.putBoolean("StudyChecked",true);
            ObservedLine.result(w.hand,w.band,lot.getString("Key"),lot.getString("Recipe"),cause==TeachingEvidence.Cause.PASS);
        }
        if (!lot.hasUUID("Instructor") || lot.getBoolean("ReviewedPractice")) return;
        lot.putBoolean("ReviewedPractice",true);
        var teacher=lot.getUUID("Instructor");
        var skills=w.hand.getPersistentData().getCompound(FieldTeaching.SKILLS);
        if (!skills.hasUUID("Team") || !w.band.commander.equals(skills.getUUID("Team")) || !w.band.canManage(teacher)) return;
        String id=lot.getString("Recipe"),example=lot.getString("Example");
        if (!skills.getCompound("Methods").contains(example)) return;
        if (cause==TeachingEvidence.Cause.METHOD || cause==TeachingEvidence.Cause.PASS) {
            var port=IndustryPort.open(w,lot.getString("Key"));
            if (port==null || !(port.machine instanceof SimpleTieredMachine mill) || port.at.asLong()!=lot.getLong("At")
                    || !lot.getString("Practiced").equals(setup(mill,w.book.getCompound(port.key).getInt("Face")))
                    || lot.contains("PracticeLayout") && !lot.getString("PracticeLayout").equals(geometry(mill,w.book.getCompound(port.key).getInt("Face"))))
                cause=TeachingEvidence.Cause.EQUIPMENT;
        }
        long time=Math.max(1,w.now-lot.getLong("PracticeAt"));
        TeachingEvidence.note(w,teacher,TeachingEvidence.MACHINE,cause,time,id);
        if (cause!=TeachingEvidence.Cause.METHOD && cause!=TeachingEvidence.Cause.PASS) return;
        var history=skills.getCompound("Practice");
        String key=teacher+"/"+id;
        if (!history.contains(key) && history.size()>=24)
            history.getAllKeys().stream().min(Comparator.comparingLong(k->history.getCompound(k).getLong("Updated"))).ifPresent(history::remove);
        var row=history.getCompound(key);
        if (!lot.getString("Practiced").equals(row.getString("Setup")) || !example.equals(row.getString("Example"))
                || !java.util.Objects.equals(lot.get("Course"),row.get("Course"))) row=new CompoundTag();
        if (lot.hasUUID("Course")) row.putUUID("Course",lot.getUUID("Course"));
        row.putString("Setup",lot.getString("Practiced"));
        row.putString("Example",example);
        row.putLong("Updated",w.now);
        if (cause==TeachingEvidence.Cause.PASS) {
            retain(w,lot,id,teacher);
            row.putInt("Clean",Math.min(10,row.getInt("Clean")+1));
            row.putInt("Faults",Math.max(0,row.getInt("Faults")-1));
            row.putDouble("Ticks",row.contains("Ticks")?.75*row.getDouble("Ticks")+.25*time:time);
        } else {
            row.putInt("Clean",0);
            row.putInt("Faults",Math.min(7,row.getInt("Faults")+1));
        }
        history.put(key,row);
        skills.put("Practice",history);
    }
}
