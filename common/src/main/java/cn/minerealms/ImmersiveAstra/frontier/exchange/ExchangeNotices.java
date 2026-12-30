package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.List;

/** Match only the original exchange fixtures. Keep player edits and already translated lines intact. */
final class ExchangeNotices {
    private record Notice(String id, BlockPos offset, String... legacy) {}
    private static final List<Notice> NOTICES = List.of(
            new Notice("entry", new BlockPos(-8, 2, -16), "星际交易所", "禁止抢劫", "违规全场通缉", "持续四十分钟"),
            new Notice("safety", new BlockPos(-5, 2, -16), "安全须知", "持械三秒报警", "射箭开枪即通缉", "禁止攻击员工"),
            new Notice("building", new BlockPos(5, 2, -16), "严禁施工", "禁止破坏放置", "禁架枪禁倒桶", "禁止饮用药水"),
            new Notice("alert", new BlockPos(8, 2, -16), "开箱或开电梯", "全场通缉四十分钟", "守卫分层执勤", "通缉期间禁售"),
            new Notice("draw", new BlockPos(-9, 9, -10), "每抽八绿宝石", "55% 零返还", "30% 返四颗", "13% 返二十四"),
            new Notice("draw", new BlockPos(9, 9, -10), "每抽八绿宝石", "55% 零返还", "30% 返四颗", "13% 返二十四"),
            new Notice("prize", new BlockPos(-9, 9, -5), "大奖概率 2%", "返一百二十八", "盈亏自负", "禁用诅咒币"),
            new Notice("prize", new BlockPos(9, 9, -5), "大奖概率 2%", "返一百二十八", "盈亏自负", "禁用诅咒币"),
            new Notice("down", new BlockPos(-2, 8, 9), "金库专梯", "手持本所钥匙", "原地等三十秒", "启动全场通缉"),
            new Notice("up", new BlockPos(-2, -5, 9), "返回二层", "无需钥匙", "原地等三十秒", "启动全场通缉"),
            new Notice("vault", new BlockPos(-2, -4, -3), "金库重地", "开箱全场通缉", "绿宝石被诅咒", "死亡时会消失"));

    private ExchangeNotices() {}

    private static String key(String id, int line) {
        return "ia.outreach.sign." + id + "." + line;
    }

    static boolean matches(Component value, String id, int line) {
        return value.getContents() instanceof TranslatableContents msg && msg.getKey().equals(key(id, line));
    }

    static void upgrade(LevelChunk chunk, BlockPos center, Rotation rotation) {
        for (var notice : NOTICES) {
            var pos = center.offset(notice.offset.rotate(rotation));
            if (!chunk.getPos().equals(new net.minecraft.world.level.ChunkPos(pos))
                    || !(chunk.getBlockEntity(pos) instanceof SignBlockEntity sign)) continue;
            for (boolean front : new boolean[]{true, false}) {
                var original = front ? sign.getFrontText() : sign.getBackText();
                var title = original.getMessage(0, false);
                boolean oldAlert = notice.id.equals("alert") && title.getString().equals("禁止开公箱");
                if (!oldAlert && !matches(title, notice.id, 0) && !title.getString().equals(notice.legacy[0])) continue;
                boolean oldLift = (notice.id.equals("up") || notice.id.equals("down"))
                        && original.getMessage(3, false).getString().equals("请勿离开电梯");
                var text = original;
                for (int i = 0; i < 4; i++) {
                    var message = original.getMessage(i, false);
                    if (matches(message, notice.id, i)) continue;
                    String prior = message.getString();
                    if (!prior.equals(notice.legacy[i]) && !(oldAlert && i < 3) && !(oldLift && i >= 2)
                            && !(i == 2 && notice.id.equals("safety") && prior.equals("双手都检查"))
                            && !(i == 2 && notice.id.equals("building") && prior.equals("禁止倒水倒桶"))) continue;
                    var translated = Component.translatable(key(notice.id, i));
                    if (i == 0) translated.withStyle(ChatFormatting.BOLD);
                    text = text.setMessage(i, translated);
                }
                if (text != original) {
                    sign.setText(text, front);
                    sign.setChanged();
                }
            }
        }
    }
}
