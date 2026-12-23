package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.astracivilization.bandfolk.LinePlan.Cell;

/** Two facing-out rows share a service bus. Keep two clear aisles between banks.
 * The two row types differ physically: chain output feeds the next machine,
 * independent component stations each eject into their own barrel. */
final class FactoryLayout {
    private static final String[] METAL = {"wiremill","bender","lathe","compressor"};
    private static final String[][] BENCHES = {
        {"wiremill","bender","lathe"}, {"wiremill","bender","compressor"},
        {"cutter","forming_press","extruder"}, {"polarizer","alloy_smelter","forge_hammer"},
        {"assembler","assembler","circuit_assembler"}, {"assembler","circuit_assembler","circuit_assembler"},
        {"lathe","cutter","forming_press"}, {"assembler","circuit_assembler","polarizer"}
    };
    private final String tier;
    private final List<Cell> machines = new ArrayList<>();
    private final List<Cell> feed = new ArrayList<>();
    private final Set<BlockPos> consumers = new HashSet<>();
    private final Set<BlockPos> wires = new LinkedHashSet<>();

    private FactoryLayout(String tier) { this.tier = tier; }

    // Four independent hopper -> machine -> barrel runs per bank, mirrored across the spine.
    // Two clear aisles between banks keep the fronts accessible after construction.
    static LinePlan parallel(String name, String tier, Block machine, int circuit, int lanes, Block cable) {
        if (lanes < 1 || lanes > 16) throw new IllegalArgumentException("单厂支持 1 至 16 路");
        var layout = new FactoryLayout(tier);
        for (int i = lanes - 1; i >= 0; i--) {
            int bank = i / 4;
            int bus = -5 * bank - 1;
            boolean east = i % 4 < 2;
            var front = i % 2 == 0 ? Direction.SOUTH : Direction.NORTH;
            var out = east ? Direction.EAST : Direction.WEST;
            var at = new BlockPos(east ? 1 : -3, 0, bus + front.getStepZ());
            layout.barrel(at.relative(out).getX(), at.getZ(), front);
            layout.machines.add(new Cell(at, machine, front, out, true, circuit, 0));
            layout.consumers.add(at);
            layout.feed.add(new Cell(at.relative(out.getOpposite()), Blocks.HOPPER, out, Direction.UP, false, -1, 0));
            layout.wires.add(new BlockPos(at.getX(), 0, bus));
            if (lanes > 2) {
                layout.wires.add(new BlockPos(east ? 0 : -2, 0, bus));
                layout.wires.add(new BlockPos(-1, 0, bus));
            }
        }
        for (int z = -5 * ((lanes - 1) / 4); z < -1; z++)
            layout.wires.add(new BlockPos(-1, 0, z));
        return layout.assemble(name, cable);
    }

    /** Each lane runs its own chain. Feeder and output faces are rotated with the plan. */
    static LinePlan production(String name,String tier,ChainDesignGT.Node root,int lanes,Block cable) {
        var layout=new FactoryLayout(tier);
        if (root.forks()==0) layout.serial(root,lanes);
        else layout.branches(root,lanes);
        var plan=layout.assemble(name,cable);
        if (plan.cells().stream().map(Cell::pos).distinct().count()!=plan.cells().size())
            throw new IllegalArgumentException("分支与干线冲突");
        return plan;
    }

    private void serial(ChainDesignGT.Node root,int lanes) {
        for (int i=lanes-1;i>=0;i--) {
            int bus=-(i/4)*5-1;
            var front=i%2==0?Direction.SOUTH:Direction.NORTH;
            var out=i%4<2?Direction.EAST:Direction.WEST;
            int z=bus+front.getStepZ();
            var start=new BlockPos(out==Direction.EAST?0:-2,0,z);
            var end=start.relative(out,root.size()+1);
            barrel(end.getX(),z,front);
            branch(root,end.relative(out.getOpposite()),out,front);
            for (int j=lanes>2?-1:1;j<=root.size();j++)
                wires.add(new BlockPos(start.getX()+out.getStepX()*j,0,bus));
        }
        for (int z=-5*((lanes-1)/4);z< -1;z++) wires.add(new BlockPos(-1,0,z));
    }

    // Inputs meet at a T. One horizontal bus powers the two branches; a spur
    // passes around the end of the shorter arm to feed the downstream stations.
    private void branches(ChainDesignGT.Node root,int lanes) {
        var junction=root;
        int tail=0;
        while (!junction.merge()) {
            tail++;
            junction=junction.main().node();
        }
        var left=junction.main().node();
        var right=junction.extra().node();
        int x=left.size()+1;
        int last=x+right.size();
        int spacing=tail+5;
        for (int i=lanes-1;i>=0;i--) {
            int z=-i*spacing;
            barrel(x,z+tail+1,Direction.EAST);
            var downstream=root;
            for (int j=tail;j>0;j--) {
                stage(downstream,new BlockPos(x,0,z+j),Direction.SOUTH,Direction.WEST);
                downstream=downstream.main().node();
            }
            var at=new BlockPos(x,0,z);
            stage(junction,at,Direction.SOUTH,Direction.NORTH);
            branch(left,at.west(),Direction.EAST,Direction.SOUTH);
            branch(right,at.east(),Direction.WEST,Direction.SOUTH);
            for (int j=lanes>1?-1:1;j<=last;j++) wires.add(new BlockPos(j,0,z-1));
            if (tail>0) {
                for (int j=last+1;j<=last+2;j++) wires.add(new BlockPos(j,0,z-1));
                wires.add(new BlockPos(last+2,0,z));
                for (int j=x+1;j<=last+2;j++) wires.add(new BlockPos(j,0,z+1));
                for (int j=2;j<=tail;j++) wires.add(new BlockPos(x+1,0,z+j));
            }
        }
        for (int z=-spacing*(lanes-1);z< -1;z++) wires.add(new BlockPos(-1,0,z));
    }

    private void branch(ChainDesignGT.Node node,BlockPos at,Direction out,Direction front) {
        while (!node.raw()) {
            stage(node,at,out,front);
            at=at.relative(out.getOpposite());
            node=node.main().node();
        }
        feed.add(new Cell(at,Blocks.HOPPER,out,Direction.UP,false,-1,0));
    }

    private void stage(ChainDesignGT.Node node,BlockPos at,Direction out,Direction front) {
        var step=node.recipe();
        var block=LinePlan.resolve("gtceu:"+tier+"_"+step.machine());
        consumers.add(at);
        machines.add(new Cell(at,block,front,out,true,step.circuit(),0));
        if (node.extra()!=null && !node.merge())
            feed.add(new Cell(at.above(),Blocks.HOPPER,Direction.DOWN,Direction.UP,false,-1,0));
    }

    static LinePlan create(String name, String tier, String metal) {
        var layout = new FactoryLayout(tier);
        int pairs = name.equals("六路矿冶厂") ? 3 : 4;
        for (int pair=pairs-1; pair>=0; pair--) {
            int width = 0;
            for (int side=1; side>=0; side--) {
                int row = pair*2+side;
                int z = -5*pair-2*side;
                Direction front = side==0 ? Direction.SOUTH : Direction.NORTH;
                int last = switch (name) {
                    case "六路矿冶厂" -> layout.chain(z,front,"macerator","electric_furnace");
                    case "八路金属厂" -> layout.chain(z,front,"electric_furnace",METAL[row%4]);
                    case "元件制造中心" -> layout.stations(z,front,BENCHES[row]);
                    case "综合技术园" -> row < 4
                            ? layout.chain(z,front,"macerator","electric_furnace",METAL[row])
                            : layout.stations(z,front,BENCHES[row]);
                    default -> throw new IllegalArgumentException("没有这张工厂蓝图");
                };
                width = Math.max(width,last);
            }
            int bus = -5*pair-1;
            for (int x=width; x>=-1; x--) layout.wires.add(new BlockPos(x,0,bus));
            if (pair>0) for (int dz=1; dz<5; dz++) layout.wires.add(new BlockPos(-1,0,bus+dz));
        }
        return layout.assemble(name,LinePlan.resolve("gtceu:"+metal+"_hex_cable"));
    }

    private void station(int x,int z,Direction front,String kind) {
        var pos = new BlockPos(x,0,z);
        var machine = LinePlan.resolve("gtceu:"+tier+"_"+kind);
        int circuit = kind.equals("wiremill") || kind.equals("bender") ? 1 : -1;
        consumers.add(pos);
        machines.add(new Cell(pos,machine,front,Direction.EAST,true,circuit,0));
    }

    private void barrel(int x,int z,Direction front) {
        machines.add(new Cell(new BlockPos(x,0,z),Blocks.BARREL,front,Direction.UP,false,-1,0));
    }

    private int chain(int z,Direction front,String... kinds) {
        barrel(kinds.length+1,z,front);
        for (int i=kinds.length; i>0; i--) station(i,z,front,kinds[i-1]);
        feed.add(new Cell(new BlockPos(0,0,z),Blocks.HOPPER,Direction.EAST,Direction.UP,false,-1,0));
        return kinds.length;
    }

    private int stations(int z,Direction front,String[] kinds) {
        for (int i=kinds.length-1; i>=0; i--) {
            barrel(2*i+1,z,front);
            station(2*i,z,front,kinds[i]);
        }
        return 2*(kinds.length-1);
    }

    private LinePlan assemble(String name,Block cable) {
        var cells = new ArrayList<Cell>();
        // Lay short branches first. Keep the ends of the aisles open to the
        // depot until the stations have been delivered, then close the spine.
        var spine = new ArrayList<Cell>();
        for (var pos : wires) {
            int mask = 0;
            for (var dir : Direction.Plane.HORIZONTAL) {
                var next = pos.relative(dir);
                if (wires.contains(next) || consumers.contains(next)) mask |= LinePlan.bit(dir);
            }
            (pos.getX()==-1 ? spine : cells).add(new Cell(pos,cable,Direction.UP,Direction.UP,false,-1,mask));
        }
        cells.addAll(machines);
        cells.addAll(spine);
        cells.addAll(feed);
        if (cells.size()>LinePlan.LIMIT) throw new IllegalArgumentException("工厂超出蓝图容量");
        return new LinePlan(tier.toUpperCase(Locale.ROOT)+" "+name,List.copyOf(cells));
    }
}
