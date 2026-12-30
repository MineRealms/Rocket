package cn.minerealms.ImmersiveAstra.command;

import cn.minerealms.ImmersiveAstra.station.DirectoryBridge;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/** Every contributor merges into the same unrestricted root, regardless of loader event order. */
public final class IaCommands {
    private IaCommands() {}

    public static void mount(CommandDispatcher<CommandSourceStack> dispatcher,
                             LiteralArgumentBuilder<CommandSourceStack> branch) {
        dispatcher.register(Commands.literal("ia").then(branch));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> admin() {
        return Commands.literal("op").requires(source -> source.hasPermission(2));
    }

    public static void install(CommandDispatcher<CommandSourceStack> dispatcher) {
        cn.minerealms.ImmersiveAstra.diplomacy.Envoys.install(dispatcher);
        cn.minerealms.ImmersiveAstra.freight.FreightRecovery.install(dispatcher);
        cn.minerealms.ImmersiveAstra.freight.LunarHandling.install(dispatcher);
        var gui = Commands.literal("gui").requires(s -> s.getPlayer() != null)
                .executes(c -> panel(c.getSource().getPlayerOrException(), ActionCatalog.HOME));
        for (var page : ActionCatalog.values())
            gui.then(Commands.literal(page.id()).executes(c -> panel(c.getSource().getPlayerOrException(), page)));
        dispatcher.register(Commands.literal("ia")
                .then(gui)
                .executes(ctx -> show(dispatcher,ctx.getSource(),""))
                .then(admin().executes(ctx -> show(dispatcher,ctx.getSource(),"op")))
                .then(Commands.literal("help")
                        .executes(ctx -> show(dispatcher,ctx.getSource(),""))
                        .then(Commands.argument("path", StringArgumentType.greedyString())
                                .suggests((ctx,builder) -> {
                                    String input = builder.getRemaining();
                                    int cut = input.lastIndexOf(' ') + 1;
                                    var path = normalize(input.substring(0, cut));
                                    var node = find(dispatcher, ctx.getSource(), path);
                                    var tail = builder.createOffset(builder.getStart()+cut);
                                    if (node != null) for (var child : children(node,ctx.getSource())) {
                                        if (child.getName().toLowerCase(Locale.ROOT).startsWith(tail.getRemainingLowerCase()))
                                            tail.suggest(child.getName(),description(path, child));
                                    }
                                    return tail.buildFuture();
                                })
                                .executes(ctx -> show(dispatcher,ctx.getSource(),StringArgumentType.getString(ctx,"path"))))));
    }

    public static RequiredArgumentBuilder<CommandSourceStack, UUID> flightStation(boolean tanker) {
        return Commands.argument("station", UuidArgument.uuid()).suggests((ctx, builder) -> {
            var player = ctx.getSource().getPlayer();
            if (player != null) DirectoryBridge.visible(player)
                    .filter(s -> !s.archived() && (tanker ? s.cargo() : s.crew() && "earth".equals(s.body())))
                    .filter(s -> s.id().toString().startsWith(builder.getRemainingLowerCase()))
                    .forEach(s -> builder.suggest(s.id().toString(), Component.literal(s.name())));
            return builder.buildFuture();
        });
    }

    public static int panel(ServerPlayer player, ActionCatalog page) {
        var data = new CompoundTag();
        data.putString("Actions", page.id());
        DirectoryBridge.send(player, data);
        return 1;
    }

    private static CommandNode<CommandSourceStack> find(CommandDispatcher<CommandSourceStack> dispatcher,
                                                       CommandSourceStack source,String path) {
        var node = dispatcher.getRoot().getChild("ia");
        if (path.isBlank()) return node;
        for (String word : path.strip().split("\\s+")) {
            node = node.getChild(word);
            if (node == null || !node.canUse(source)) return null;
        }
        return node;
    }

    private static List<CommandNode<CommandSourceStack>> children(CommandNode<CommandSourceStack> node,
                                                                  CommandSourceStack source) {
        return node.getChildren().stream().filter(child -> child.canUse(source))
                .sorted(Comparator.comparing(CommandNode::getName)).toList();
    }

    // Help takes argument names rather than real values, including the <name> form in usage lines.
    private static String normalize(String input) {
        return input.strip().replaceAll("\\s+", " ").replaceAll("(?<!\\S)<(\\w+)>(?!\\S)", "$1");
    }

    private static Component description(String path, CommandNode<CommandSourceStack> child) {
        String token = child.getName();
        if (path.equals("gui")) return Component.translatable("ia.actions.page." + token);
        // Some identical words have different meanings in the operator, ship and station trees.
        String key = switch (path + " " + token) {
            case "vessel shift start", "vessel shift stop", "vessel hull salvage",
                    "vessel hull commission", "vessel hull rescue", "salvage spin", "salvage align",
                    "lunar bus clear", "yard order", "yard stop", "satellite service flight", "tanker launch pad", "tanker recover pad",
                    "tanker launch pad station", "s50 dock station", "diplomacy dispatch", "diplomacy destination", "colony relocate preview",
                    "op flight", "op station", "op expedition", "op vessel", "op lunar",
                    "op expedition weather", "op flight site", "op flight board", "op flight test coast",
                    "op expedition weather preview", "station risk align", "station id restore",
                    "station id strip", "station id team confirm", "station team confirm",
                    "workflow restore", "vessel restore", "salvage cargo", "crew accept",
                    "colony gui", "colony status", "colony charter", "colony subscribe", "colony release",
                    "colony clear", "colony deploy", "colony second", "colony drill" ->
                    path.replace(' ', '.') + "." + token;
            default -> switch (token) {
                case "crew" -> path.isEmpty() ? token : "role.crew";
                case "industry", "lunar", "trade", "cargo", "supply", "magic", "general", "science", "shipyard" ->
                        path.equals("station directory type id") ? "type." + token : token;
                default -> token;
            };
        };
        return Component.translatableWithFallback("ia.command." + key, child.getUsageText());
    }

    private static MutableComponent suggest(String label, String input, ChatFormatting color) {
        // Never execute a state-changing subcommand on a help click.
        return Component.literal(label).withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, input))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(input))));
    }

    private static int show(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source, String inputPath) {
        String path = normalize(inputPath);
        var node = find(dispatcher, source, path);
        if (node == null) {
            source.sendFailure(Component.translatable("ia.command.unknown"));
            return 0;
        }
        StringBuilder display = new StringBuilder("/ia");
        var current = dispatcher.getRoot().getChild("ia");
        String beforeArgument = null;
        if (!path.isEmpty()) for (String word : path.split(" ")) {
            current = current.getChild(word);
            if (beforeArgument == null && !(current instanceof LiteralCommandNode<?>)) beforeArgument = display.toString();
            display.append(' ').append(current.getUsageText());
        }
        String prefix = display.toString();
        String prefill = beforeArgument == null ? prefix : beforeArgument + " ";
        boolean admin = path.equals("op") || path.startsWith("op ");
        var color = admin ? ChatFormatting.GOLD : ChatFormatting.AQUA;
        source.sendSuccess(() -> suggest(prefix + "  ", prefill, color)
                .append(Component.translatable("ia.command.guide").withStyle(ChatFormatting.GRAY)), false);
        var usage = dispatcher.getSmartUsage(node, source);
        if (node.getCommand() != null && !path.isEmpty()) {
            String parent = path.substring(0, Math.max(0, path.lastIndexOf(' ')));
            source.sendSuccess(() -> description(parent, node).copy().withStyle(ChatFormatting.GREEN), false);
        }
        for (var child : children(node, source)) {
            String token = child.getName();
            String shown = usage.getOrDefault(child, child.getUsageText());
            String follow = "/ia help " + (path.isEmpty() ? "" : path + " ") + token;
            String input = beforeArgument == null ? prefix + " " + (child instanceof LiteralCommandNode<?> ? token + " " : "")
                    : prefill;
            var line = suggest("  " + shown, input, token.equals("op") ? ChatFormatting.GOLD : color)
                    .append(Component.literal("  ").append(description(path, child)).withStyle(ChatFormatting.GRAY));
            if (!children(child, source).isEmpty()) line.append(Component.literal("  [+]").withStyle(style -> style
                    .withColor(ChatFormatting.YELLOW).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, follow))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(follow)))));
            source.sendSuccess(() -> line, false);
        }
        if (path.isEmpty() && source.getPlayer() != null) {
            source.sendSuccess(() -> Component.translatable("ia.actions.open").withStyle(style -> style
                    .withColor(ChatFormatting.GREEN).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/ia gui"))), false);
        }
        return 1;
    }
}
