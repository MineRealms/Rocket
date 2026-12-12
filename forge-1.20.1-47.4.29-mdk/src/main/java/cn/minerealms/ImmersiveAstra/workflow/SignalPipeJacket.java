package cn.minerealms.ImmersiveAstra.workflow;

import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;

public final class SignalPipeJacket {
    private SignalPipeJacket() {}

    public static double radius(IPipeNode<?, ?> pipe) {
        return Math.min(.482, pipe.getPipeType().getThickness() / 2 + .072);
    }

    public static double outerEnd(double radius) { return Math.min(.499, radius + .164); }

    public static AABB hub(double radius) {
        return new AABB(.5 - radius, .5 - radius, .5 - radius, .5 + radius, .5 + radius, .5 + radius);
    }

    public static AABB collar(Direction face, double crossRadius, double start, double end) {
        double lo = .5 - crossRadius, hi = .5 + crossRadius;
        double from = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? .5 + start : .5 - end;
        double to = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? .5 + end : .5 - start;
        return switch (face.getAxis()) {
            case X -> new AABB(from, lo, lo, to, hi, hi);
            case Y -> new AABB(lo, from, lo, hi, to, hi);
            case Z -> new AABB(lo, lo, from, hi, hi, to);
        };
    }

    public static VoxelShape[] coverShapes(ICoverable holder) {
        if (holder.getCovers().stream().noneMatch(SignalPipeCover.class::isInstance)
                || !(holder.getLevel().getBlockEntity(holder.getPos()) instanceof IPipeNode<?, ?> pipe)) {
            return holder.addCoverCollisionBoundingBox();
        }
        double radius = radius(pipe);
        var shapes = new ArrayList<VoxelShape>();
        shapes.add(Shapes.create(hub(radius)));
        for (var face : Direction.values()) {
            var cover = holder.getCoverAtSide(face);
            if (cover instanceof SignalPipeCover) {
                shapes.add(Shapes.create(collar(face, radius - .014, radius - .005, outerEnd(radius))));
            } else if (cover != null && holder.getCoverPlateThickness() > 0) {
                shapes.add(ICoverable.getCoverPlateBox(face, holder.getCoverPlateThickness()));
            }
        }
        return shapes.toArray(VoxelShape[]::new);
    }
}
