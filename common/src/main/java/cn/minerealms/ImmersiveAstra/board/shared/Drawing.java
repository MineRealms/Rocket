package cn.minerealms.ImmersiveAstra.board.shared;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;

/** Only this schema crosses the write boundary. No serialized stacks, click events or executable expressions. */
public final class Drawing {
    public static final int GRID = 10000, LIMIT = 96;
    public static final String[] TOOLS = {"select","text","formula","box","ellipse","diamond","line","arrow","pen","link","block","meter","chart"};
    public static final int[] DENSITIES = {64,128,256,512};

    public static CompoundTag empty() {
        var doc = new CompoundTag();
        doc.putInt("dpi",128);
        doc.put("items",new ListTag());
        return doc;
    }

    public static ListTag items(CompoundTag doc) { return doc.getList("items",Tag.TAG_COMPOUND); }

    public static CompoundTag find(CompoundTag doc, int id) {
        for (Tag tag : items(doc)) if (((CompoundTag)tag).getInt("id") == id) return (CompoundTag)tag;
        return null;
    }

    static CompoundTag validate(CompoundTag raw, boolean digital) {
        if (raw.sizeInBytes() > 100000 || !raw.contains("items", Tag.TAG_LIST)
                || items(raw).size() > LIMIT || Arrays.stream(DENSITIES).noneMatch(i -> i == raw.getInt("dpi"))) return null;
        var doc = empty();
        doc.putInt("dpi",raw.getInt("dpi"));
        if (raw.hasUUID("center")) {
            if (!digital) return null;
            doc.putUUID("center",raw.getUUID("center"));
        }
        var nodes = new HashSet<Integer>();
        int points = 0;
        for (Tag tag : items(raw)) {
            var src = (CompoundTag)tag;
            var e = new CompoundTag();
            String type = src.getString("type");
            int id = src.getInt("id");
            if (id <= 0 || id >= Integer.MAX_VALUE || find(doc,id) != null || type.equals("select")
                    || !Arrays.asList(TOOLS).contains(type)) return null;
            e.putInt("id",id);
            e.putString("type",type);
            e.putInt("color",src.getInt("color") & 0xffffff);
            if (type.equals("link")) {
                int a = src.getInt("a"), b = src.getInt("b");
                if (a == b) return null;
                e.putInt("a",a);
                e.putInt("b",b);
            } else {
                nodes.add(id);
                for (String k : List.of("x","y","w","h")) {
                    int v = src.getInt(k);
                    if (v < 0 || v > GRID) return null;
                    e.putInt(k,v);
                }
                if (e.getInt("x")+e.getInt("w") > GRID || e.getInt("y")+e.getInt("h") > GRID) return null;
                e.putBoolean("reverse",src.getBoolean("reverse"));
                e.putBoolean("up",src.getBoolean("up"));
                String value = src.getString("value");
                if (value.length() > 256 || value.chars().anyMatch(Character::isISOControl)) return null;
                if (type.equals("meter") || type.equals("chart")) {
                    if (!digital || !value.matches("[a-z0-9_:.-]{1,100}")) return null;
                } else if (type.equals("block")) {
                    var key = net.minecraft.resources.ResourceLocation.tryParse(value);
                    if (key == null || !(BuiltInRegistries.ITEM.get(key) instanceof BlockItem)) return null;
                } else if (type.equals("pen")) {
                    int[] path = src.getIntArray("path");
                    if (path.length < 4 || path.length % 2 != 0 || (points += path.length) > 3600) return null;
                    for (int p : path) if (p < 0 || p > GRID) return null;
                    e.putIntArray("path",path);
                }
                e.putString("value",value);
            }
            items(doc).add(e);
        }
        for (Tag tag : items(doc)) {
            var e = (CompoundTag)tag;
            if (e.contains("a") && (!nodes.contains(e.getInt("a")) || !nodes.contains(e.getInt("b")))) return null;
        }
        return doc;
    }

    public static boolean fits(CompoundTag doc) {
        try (var bytes = new java.io.ByteArrayOutputStream()) {
            NbtIo.write(doc,new java.io.DataOutputStream(bytes));
            return bytes.size() <= 24000;
        } catch (java.io.IOException e) { return false; }
    }
}
