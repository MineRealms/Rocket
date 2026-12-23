package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraftforge.registries.ForgeRegistries;

/** Geometry and configuration only. Block entity data and source inventories are never serialized. */
record LinePlan(String name, List<Cell> cells) {
    static final int LIMIT = 96;
    static final int FIRST_LARGE_PLAN = 5;
    static final List<String> PRESETS = List.of("拉丝线", "压板线", "压缩线", "粉碎冶炼线", "元件技术线",
            "六路矿冶厂", "八路金属厂", "元件制造中心", "综合技术园");

    record Cell(BlockPos pos, Block block, Direction front, Direction out, boolean auto, int circuit, int links) {
        BlockState state() {
            var state = block.defaultBlockState();
            for (var property : state.getProperties())
                if (property instanceof DirectionProperty facing && property.getName().equals("facing")
                        && facing.getPossibleValues().contains(front)) return state.setValue(facing, front);
            return state;
        }

        Cell transform(BlockPos origin, Rotation rotation) {
            int mask = 0;
            for (var side : Direction.values())
                if (links(side)) mask |= bit(rotation.rotate(side));
            return new Cell(origin.offset(pos.rotate(rotation)), block, rotation.rotate(front), rotation.rotate(out),
                    auto, circuit, mask);
        }

        boolean links(Direction side) { return (links & bit(side)) != 0; }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putLong("Pos", pos.asLong());
            tag.putString("Block", ForgeRegistries.BLOCKS.getKey(block).toString());
            tag.putInt("Front", front.get3DDataValue());
            tag.putInt("Output", out.get3DDataValue());
            tag.putBoolean("Auto", auto);
            tag.putInt("Circuit", circuit);
            tag.putInt("Links", links);
            return tag;
        }

        static Cell read(CompoundTag tag) {
            return new Cell(BlockPos.of(tag.getLong("Pos")), resolve(tag.getString("Block")),
                    Direction.from3DDataValue(tag.getInt("Front")), Direction.from3DDataValue(tag.getInt("Output")),
                    tag.getBoolean("Auto"), tag.getInt("Circuit"), tag.getInt("Links"));
        }
    }

    static int bit(Direction side) { return 1 << side.get3DDataValue(); }

    static Block resolve(String id) {
        var key = ResourceLocation.tryParse(id);
        var block = key == null ? null : ForgeRegistries.BLOCKS.getValue(key);
        if (block == null || block == Blocks.AIR || !(block.asItem() instanceof BlockItem item)
                || item.getBlock() != block || id.contains("creative"))
            throw new IllegalArgumentException("整合包缺少可施工的方块 " + id);
        return block;
    }

    static String cableMetal(String tier) {
        return switch (tier) {
            case "lv" -> "tin";
            case "mv" -> "copper";
            case "hv" -> "gold";
            default -> throw new IllegalArgumentException("可选电压 LV / MV / HV");
        };
    }

    static LinePlan preset(String name, String tier) {
        String cable = cableMetal(tier);
        if (PRESETS.indexOf(name) >= FIRST_LARGE_PLAN) return FactoryLayout.create(name,tier,cable);
        var machines = switch (name) {
            case "拉丝线" -> List.of("wiremill");
            case "压板线" -> List.of("bender");
            case "压缩线" -> List.of("compressor");
            case "粉碎冶炼线" -> List.of("macerator", "electric_furnace");
            case "元件技术线" -> List.of("lathe", "bender", "wiremill", "assembler", "circuit_assembler");
            default -> throw new IllegalArgumentException("没有这张蓝图，请先查看 /ia crew 蓝图");
        };
        boolean production = !name.equals("元件技术线");
        var cells = new ArrayList<Cell>();
        int n = machines.size();
        if (production) {
            cells.add(new Cell(new BlockPos(n+1,0,0),Blocks.BARREL,Direction.SOUTH,Direction.UP,false,-1,0));
        }
        // Downstream first. The hopper is installed last so a partial line cannot feed an unfinished output.
        for (int i = n; i >= 1; i--) {
            String type = machines.get(i-1);
            int circuit = type.equals("wiremill") || type.equals("bender") ? 1 : -1;
            cells.add(new Cell(new BlockPos(i,0,0),resolve("gtceu:"+tier+"_"+type),Direction.SOUTH,
                    production ? Direction.EAST : Direction.NORTH, production, circuit, 0));
        }
        for (int i = 1; i <= n; i++) {
            int mask = bit(Direction.SOUTH) | (i > 1 ? bit(Direction.WEST) : 0) | (i < n ? bit(Direction.EAST) : 0);
            cells.add(new Cell(new BlockPos(i,0,-1),resolve("gtceu:"+cable+(production?"_double_cable":"_octal_cable")),
                    Direction.UP,Direction.UP,false,-1,mask));
        }
        if (production) cells.add(new Cell(BlockPos.ZERO,Blocks.HOPPER,Direction.EAST,Direction.UP,false,-1,0));
        else cells.replaceAll(cell -> cell.transform(new BlockPos(-1,0,0),Rotation.NONE));
        return new LinePlan(tier.toUpperCase(Locale.ROOT)+" "+name,List.copyOf(cells));
    }

    LinePlan transform(BlockPos origin, Rotation rotation) {
        return new LinePlan(name,cells.stream().map(c -> c.transform(origin,rotation)).toList());
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        var list = new ListTag();
        cells.forEach(c -> list.add(c.save()));
        tag.putString("Name",name);
        tag.put("Cells",list);
        return tag;
    }

    static LinePlan read(CompoundTag tag) {
        var list = tag.getList("Cells",Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size()>LIMIT) throw new IllegalArgumentException("蓝图数据缺失或过大");
        var cells = new ArrayList<Cell>();
        for (int i=0;i<list.size();i++) cells.add(Cell.read(list.getCompound(i)));
        return new LinePlan(tag.getString("Name"),List.copyOf(cells));
    }
}
