package audit;

import cn.minerealms.ImmersiveAstra.command.ActionCatalog;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import java.util.Arrays;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;

final class CommandChecks {
    private static void check(boolean good,String reason) {
        if (!good) throw new AssertionError(reason);
    }
    private static List<String> complete(CommandDispatcher<CommandSourceStack> d, CommandSourceStack source, String command) {
        return d.getCompletionSuggestions(d.parse(command,source)).join().getList().stream().map(Suggestion::getText).toList();
    }
    private static void checkActions(CommandDispatcher<CommandSourceStack> d, CommandSourceStack source, boolean neo) {
        String uuid = " 00000000-0000-0000-0000-000000000000";
        var otherLoader = neo ? List.of("elevator board","elevator exit","elevator invite","elevator revoke")
                : List.of("flight board","flight uninvite");
        int mapped = 0;
        for (var page : ActionCatalog.values()) {
            var entry = d.parse("ia gui " + page.id(), source);
            check(!entry.getReader().canRead() && entry.getContext().getCommand()!=null,"panel " + page.id());
            for (var action : page.actions) {
                String path = action.path();
                check(!path.startsWith("op") && !path.contains("confirm"), "unsafe panel button " + path);
                if (otherLoader.contains(path)) continue;
                String args = switch (action.input()) {
                    case DIRECT, REVIEW -> "";
                    case VECTOR -> " 0.0 -1.0 0.5";
                    case MINUTES -> " 15";
                    case COUNT -> " 64";
                    case PLAYER -> " TestPlayer";
                    case PAD -> " 1 64 -1";
                    case TANKER -> " 1 64 -1" + uuid;
                    case WRECK, STATION, ORDER, STOP, RELAY -> uuid;
                };
                var parsed = d.parse("ia " + path + args, source);
                check(!parsed.getReader().canRead() && parsed.getContext().getCommand()!=null, "panel action " + path);
                mapped++;
            }
        }
        check(complete(d,source,"ia vessel shift start ").containsAll(List.of("1","5","10","15")), "shift durations");
        check(complete(d,source,"ia vessel hull spares deposit ").contains("64"), "patch quantities");
        for (String prefix : List.of("vessel hull field","elevator shuttle book","refund redirect","s50 dock",
                "satellite service","tanker launch 1 64 -1"))
            check(complete(d,source,"ia " + prefix + " ").isEmpty(), "private suggestion " + prefix);
        check(d.parse("ia gui op",source).getReader().canRead(), "panel admin path");
        check(d.parse("ia vessel shift start 16",source).getReader().canRead(), "invalid duration");
        check(d.parse("ia vessel hull spares withdraw 65",source).getReader().canRead(), "invalid patch count");
        System.out.println("IA_ACTIONS_PASS pages="+ActionCatalog.values().length+" mapped="+mapped);
    }

    static void run(net.minecraft.server.MinecraftServer server, net.minecraft.server.level.ServerPlayer player, boolean neo) {
        try {
            var dispatcher = server.getCommands().getDispatcher();
            var ordinary = player.createCommandSourceStack().withPermission(0);
            var operator = player.createCommandSourceStack().withPermission(2);
            var ia = dispatcher.getRoot().getChild("ia");
            check(ia != null && ia.canUse(ordinary), "public ia root");
            var op = ia.getChild("op");
            check(op != null && !op.canUse(ordinary) && !op.canUse(ordinary.withPermission(1)) && op.canUse(operator),"op gate");
            for (String old : List.of("sin","rocket","astra","immersiveastra","station","stations","stationrisk","iaworkflow",
                    "expedition","vessel","salvage","elevator","liftshuttle","bandfolk","bandfolk_accept","crew","errand"))
                check(dispatcher.getRoot().getChild(old)==null,"legacy root "+old);
            var normal = Arrays.asList(dispatcher.getAllUsage(ia,ordinary,true));
            var elevated = Arrays.asList(dispatcher.getAllUsage(ia,operator,true));
            normal.forEach(path -> System.out.println("IA_PLAYER /ia "+path));
            elevated.stream().filter(path->!normal.contains(path)).forEach(path->System.out.println("IA_ADMIN /ia "+path));
            check(normal.stream().noneMatch(path->path.startsWith("op")), "admin path visible");
            check(elevated.containsAll(normal), "operator lost public commands");
            check(normal.contains("gui") && !ia.getChild("gui").canUse(server.createCommandSourceStack()),"player-only panel");
            checkActions(dispatcher,ordinary,neo);
            if(!neo)check(normal.contains("sin"),"sin status under /ia");
            for (String path : List.of("refund","refund redirect <order>","lunar bus","lunar bus clear","station directory","station risk status","station <id> rename <name>",
                    neo ? "lunar status" : "flight launch", neo ? "flight passenger <guest>" : "flight passenger <player>","expedition weather","vessel hull shield",
                    "salvage status","workflow open","elevator shuttle list","crew accept <commander> <offer>", neo ? "station list" : "errand"))
                check(normal.contains(path),"missing player path "+path);
            for (String path : List.of("op vessel conflicts","op vessel conflicts <ship> confirm","op celestial status","op integration",
                    "op vessel hull drill","op expedition weather preview","op terrain status","op bandfolk list")) {
                check(elevated.contains(path),"missing op path "+path);
                var rejected = dispatcher.parse("ia "+path,ordinary);
                check(rejected.getReader().canRead(), "operator bypass "+path);
            }
            if (!neo) check(elevated.containsAll(List.of("op flight site","op flight board")), "flight diagnostics");
            if (neo) {
                check(normal.contains("lunar cargo"), "lunar cargo is available to players");
                for (String recipe : List.of("assembler/industry/luv/launch_complex", "assembler/industry/luv/s50_kit",
                        "assembler/workflow/flight", "assembler/station/s0_solar_base", "assembler/lunar_support_kit", "assembler/lunar_ice_separation",
                        "extractor/lunar_ice_melting")) {
                    var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("immersiveastra", recipe);
                    check(server.getRecipeManager().byKey(id).isPresent(), "NeoForge server recipe " + id);
                }
            }
            try {
                dispatcher.execute("ia op celestial status",ordinary);
                throw new AssertionError("executed restricted diagnostic");
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException denied) {
                // Brigadier must reject a direct command, even without the client's filtered tree.
            }
            check(dispatcher.execute("ia",ordinary)>0 && dispatcher.execute("ia help station id",ordinary)>0,"help");
            check(dispatcher.execute("ia help station <id> rename",ordinary)>0,"bracketed help");
            check(dispatcher.execute("ia help op",ordinary)==0,"help leak");
            check(dispatcher.execute("ia help <op> celestial",ordinary)==0,"bracketed help leak");
            check(dispatcher.execute("ia op",operator)>0 && dispatcher.execute("ia help op",operator)>0,"op help");
            check(dispatcher.execute("ia expedition weather",ordinary)>0,"weather command");
            check(!complete(dispatcher,ordinary,"ia help ").contains("op"),"help suggests op");
            check(complete(dispatcher,operator,"ia help op ce").contains("celestial"),"nested op completion");
            check(complete(dispatcher,ordinary,"ia help station ri").equals(List.of("risk")),"nested player completion");
            check(complete(dispatcher,ordinary,"ia vessel thrust ").contains("0.5"),"thrust values");
            check(complete(dispatcher,operator,"ia op progression ").contains("EV"),"tier values");
            check(complete(dispatcher,ordinary,"ia station directory freight ").isEmpty(),"private UUID leak");
            var parsed = dispatcher.parse("ia station 00000000-0000-0000-0000-000000000000 rename 广寒 货运港",ordinary);
            check(!parsed.getReader().canRead() && parsed.getContext().getCommand()!=null,"Chinese name");
            System.out.println("IA_COMMANDS_PASS player="+normal.size()+" op="+(elevated.size()-normal.size()));
        } catch (Throwable problem) {
            System.err.println("IA_COMMANDS_FAIL "+problem);
            problem.printStackTrace();
        } finally { server.halt(false); }
    }
}
