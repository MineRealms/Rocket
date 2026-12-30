package cn.minerealms.astracivilization.bandfolk;

import com.google.gson.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import static cn.minerealms.astracivilization.bandfolk.HandDelivery.Goods;
import static cn.minerealms.astracivilization.bandfolk.ErrandPlan.Reason;

/** Only explicit /ia errand messages are eligible for the optional local parser. No model output runs as a command. */
final class ErrandCommand {
    record Request(Goods item, int count) {}
    private record Pending(UUID worker, long expires, Request request) {}
    private static final Map<ServerPlayer,Pending> PENDING = new WeakHashMap<>();
    private static final Pattern DELIVERY = Pattern.compile(
            "^(?:请|麻烦)?(?:你)?(?:在)?(?:天黑前|日落前)?(?:帮我)?(?:把|将|送|搬|运)?([1-9][0-9]?)?(?:个|份|袋|块|根)?"
                    + "(小麦|粮食|粮|面包|胡萝卜|马铃薯|土豆|橡木原木|原木)(?:搬运|搬|运|送)?(?:去|到|进|至)(厨房|食物箱|矿物箱|材料仓)[。！!]?$");

    static Request parse(String message) {
        var match = DELIVERY.matcher(message.replaceAll("\\s+", ""));
        if (!match.matches()) return null;
        int amount = match.group(1) == null ? 1 : Integer.parseInt(match.group(1));
        Goods type = switch (match.group(2)) {
            case "面包" -> Goods.BREAD;
            case "胡萝卜" -> Goods.CARROT;
            case "马铃薯", "土豆" -> Goods.POTATO;
            case "橡木原木", "原木" -> Goods.OAK_LOG;
            default -> Goods.WHEAT;
        };
        boolean materials = match.group(3).matches("矿物箱|材料仓");
        return amount > 64 || materials != (type == Goods.OAK_LOG) ? null : new Request(type, amount);
    }

    static Request modelRequest(String json) {
        try {
            var obj = JsonParser.parseString(json).getAsJsonObject();
            if (!obj.keySet().equals(Set.of("action", "item", "count", "target"))
                    || !"deliver".equals(obj.get("action").getAsString())
                    || !obj.getAsJsonPrimitive("count").isNumber()
                    || !obj.get("count").getAsString().matches("[1-9][0-9]?")) return null;
            var type = Goods.valueOf(obj.get("item").getAsString().toUpperCase(Locale.ROOT));
            int count = obj.get("count").getAsInt();
            String target = type == Goods.OAK_LOG ? "materials" : "kitchen";
            return count <= 64 && target.equals(obj.get("target").getAsString()) ? new Request(type, count) : null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static int reply(ServerPlayer player, String message) {
        return reply(player, CrewText.text(message));
    }

    private static int reply(ServerPlayer player, Component message) {
        player.sendSystemMessage(message);
        return 0;
    }

    static int issue(ServerPlayer player, String message) {
        if (player.isSpectator() || !player.isAlive()) return 0;
        String text = message.strip();
        if (text.length() > 160 || text.isEmpty() || text.equals("帮助"))
            return reply(player, CrewText.tr("errand.help"));
        var level = player.serverLevel();
        var data = BandData.get(level);
        var workers = level.getEntitiesOfClass(HandEntity.class, player.getBoundingBox().inflate(12), h -> {
            var band = data.forHand(h.getUUID());
            return h.isAlive() && h.distanceToSqr(player) <= 144 && player.hasLineOfSight(h)
                    && band != null && band.canManage(player.getUUID()) && band.commander.equals(h.commander());
        });
        workers.sort(Comparator.comparingDouble(h -> h.distanceToSqr(player)));
        if (workers.isEmpty()) return reply(player, CrewText.tr("errand.range"));
        if (text.equals("住所") || text.equals("取消住所")) return quarters(player, workers.get(0), text.equals("取消住所"));
        if (text.equals("进度") || text.equals("取消")) {
            boolean cancel = text.equals("取消");
            boolean found = false;
            if (cancel) PENDING.remove(player);
            for (var hand : workers) {
                var job = hand.jobs.delivery;
                if (!job.belongsTo(data.forHand(hand.getUUID())) || cancel && !job.active()) continue;
                found = true;
                if (cancel) job.finish(level, hand, Reason.CANCELLED);
                else player.sendSystemMessage(hand.getName().copy().append("  ").append(job.statusMessage()));
                if (cancel) return 1;
            }
            if (!found) return reply(player, cancel ? "附近没有可取消的任务。" : "附近的伙计没有送货记录。");
            return 1;
        }
        var pending = PENDING.get(player);
        if (pending != null && pending.expires < level.getGameTime()) {
            PENDING.remove(player);
            pending = null;
        }
        Request order = parse(text);
        if (text.equals("确认")) {
            if (pending == null || pending.request == null) return reply(player, CrewText.tr("errand.pending"));
            UUID worker = pending.worker;
            workers.removeIf(h -> !worker.equals(h.getUUID()));
            order = pending.request;
        } else if (order == null) {
            if (pending != null && pending.request == null) return reply(player, CrewText.tr("errand.parsing"));
            return interpret(player, workers.get(0).getUUID(), text);
        }
        PENDING.remove(player);
        workers.sort(Comparator.comparingDouble(h -> h.distanceTo(player) + h.mind.assignmentCost(HandMind.Skill.DELIVER)
                - (h.profession() == BandData.Profession.HAULER ? 1.5 : 0)));
        Reason failure = Reason.WRONG_ORDER;
        for (var hand : workers) {
            var band = data.forHand(hand.getUUID());
            var job = hand.jobs.delivery;
            failure = job.accept(level, hand, band, player.getUUID(), order.item, order.count);
            if (failure == Reason.NONE) {
                player.sendSystemMessage(CrewText.tr("errand.accepted", hand.getName(), order.count, order.item.item.getDescription()));
                return 1;
            }
        }
        return reply(player, switch (failure) {
            case RESERVED -> "货源已有同伴接手。";
            case BAG_FULL -> "伙计正在搬运或已接单。";
            case TIMEOUT -> "天已黑，请天亮后再派工。";
            case GONE -> "48 格内需要标好收纳箱，以及食物箱或矿物箱。";
            case DENIED -> "队伍权限或世界规则不允许搬运。";
            default -> "伙计不在附近、没有在干活，或当前状态不适合接单。";
        });
    }

    private static int quarters(ServerPlayer player, HandEntity hand, boolean clear) {
        var level = player.serverLevel();
        var data = BandData.get(level);
        var member = data.forHand(hand.getUUID()).hands.get(hand.getUUID());
        if (clear) member.quarters = null;
        else {
            if (!(player.pick(5, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit))
                return reply(player, CrewText.tr("errand.bed"));
            var pos = hit.getBlockPos();
            var state = level.getBlockState(pos);
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK
                    || !(state.getBlock() instanceof net.minecraft.world.level.block.BedBlock))
                return reply(player, CrewText.tr("errand.bed"));
            if (state.getValue(net.minecraft.world.level.block.BedBlock.PART)
                    == net.minecraft.world.level.block.state.properties.BedPart.FOOT)
                pos = pos.relative(state.getValue(net.minecraft.world.level.block.BedBlock.FACING));
            var address = net.minecraft.core.GlobalPos.of(level.dimension(), pos);
            for (var band : data.bands()) for (var other : band.hands.values())
                if (other != member && address.equals(other.quarters)) return reply(player, CrewText.tr("errand.occupied"));
            member.quarters = address;
        }
        data.setDirty();
        player.sendSystemMessage(CrewText.tr(clear ? "errand.clear" : "errand.home", hand.getName()));
        return 1;
    }

    private static final class Local {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .proxy(HttpClient.Builder.NO_PROXY).build();
    }

    private static int interpret(ServerPlayer player, UUID worker, String text) {
        var cfg = BandConfig.get();
        if (cfg.errandModelPort < 1 || cfg.errandModelPort > 65535 || cfg.errandModel == null || cfg.errandModel.isBlank())
            return reply(player, CrewText.tr("errand.unknown"));
        var server = player.serverLevel().getServer();
        var ticket = new Pending(worker, player.serverLevel().getGameTime() + 220, null);
        PENDING.put(player, ticket);
        String prompt = "只提取明确的送货请求。只返回 JSON，键 action=deliver，item=wheat|bread|potato|carrot|oak_log，"
                + "count 为 1 到 64 的整数，target 为 kitchen（粮食）或 materials（橡木）。不明确、否定或其他任务返回 {}。";
        var json = new Gson().toJson(Map.of("model", cfg.errandModel, "temperature", 0, "max_tokens", 100, "messages",
                List.of(Map.of("role","system","content",prompt), Map.of("role","user","content",text))));
        var http = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + cfg.errandModelPort + "/v1/chat/completions"))
                .timeout(Duration.ofSeconds(8)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
        Local.CLIENT.sendAsync(http, HttpResponse.BodyHandlers.ofInputStream()).thenApplyAsync(response -> {
            try (var stream = response.body()) {
                if (response.statusCode() != 200) return null;
                var bytes = stream.readNBytes(16385);
                if (bytes.length > 16384) return null;
                var choice = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject()
                        .getAsJsonArray("choices").get(0).getAsJsonObject();
                return modelRequest(choice.getAsJsonObject("message").get("content").getAsString());
            } catch (IOException | RuntimeException invalid) { return null; }
        }).orTimeout(9, java.util.concurrent.TimeUnit.SECONDS).whenComplete((request, error) -> server.execute(() -> {
            if (player.isRemoved() || PENDING.get(player) != ticket) return;
            PENDING.remove(player);
            if (request == null || player.serverLevel().getGameTime() > ticket.expires) {
                reply(player, CrewText.tr("errand.invalid"));
                return;
            }
            PENDING.put(player, new Pending(worker, player.serverLevel().getGameTime() + 600, request));
            player.sendSystemMessage(CrewText.tr("errand.confirm", request.count, request.item.item.getDescription(),
                    CrewText.tr(request.item == Goods.OAK_LOG ? "errand.depot" : "errand.kitchen")));
        }));
        reply(player, CrewText.tr("errand.model"));
        return 1;
    }
    private ErrandCommand() {}
}
