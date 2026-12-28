package cn.minerealms.ImmersiveAstra.fauna;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/** All local coordinates are relative to the floor. The ray and grazer use larger model units. */
final class OuterModel extends HierarchicalModel<OuterMob> {
    // Material rectangles in tools/build_outer_life_textures.py.
    private enum Surface {
        SHELL(0, 0, 32, 14), PLATE(0, 14, 24, 10), JOINT(0, 24, 16, 8),
        TRIM(16, 24, 16, 8), LENS(24, 14, 8, 10);
        final int u, v, width, height;

        Surface(int u, int v, int width, int height) {
            this.u = u;
            this.v = v;
            this.width = width;
            this.height = height;
        }

        CubeListBuilder box(float x, float y, float z, int w, int h, int d) {
            if (2 * (w + d) > width || h + d > height)
                throw new IllegalArgumentException("Outer fauna UV exceeds " + name());
            return CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d);
        }
    }

    private final OuterKind kind;
    private final ModelPart root, frame;
    private final ModelPart[] moving;
    private final float scale;

    OuterModel(OuterKind kind) {
        this.kind = kind;
        scale = switch (kind) {
            case LEVIATHAN -> 2f;
            case GRAZER -> 1.42f;
            case RELIC -> 1.2f;
            default -> 1;
        };
        var mesh = new MeshDefinition();
        var body = mesh.getRoot().addOrReplaceChild("frame", CubeListBuilder.create(), PartPose.offset(0, 24, 0));
        var pivots = new ArrayList<String>();
        switch (kind) {
            case CINDER, SCAVENGER -> crawler(body, pivots, kind == OuterKind.CINDER);
            case LEECH -> leech(body, pivots);
            case FILTER -> filter(body, pivots);
            case GRAZER -> grazer(body, pivots);
            case RELIC -> relic(body, pivots);
            case ARTISAN -> artisan(body, pivots);
            case PROBE -> probe(body, pivots);
            case SPORE -> spore(body, pivots);
            case LEVIATHAN -> ray(body, pivots);
        }
        root = LayerDefinition.create(mesh, 32, 32).bakeRoot();
        frame = root.getChild("frame");
        moving = pivots.stream().map(frame::getChild).toArray(ModelPart[]::new);
    }

    private static PartDefinition pivot(PartDefinition parent, List<String> names, String id, float x, float y, float z) {
        names.add(id);
        return parent.addOrReplaceChild(id, CubeListBuilder.create(), PartPose.offset(x, y, z));
    }

    private static void box(PartDefinition parent, String id, Surface surface, float x, float y, float z, int w, int h, int d) {
        parent.addOrReplaceChild(id, surface.box(x, y, z, w, h, d), PartPose.ZERO);
    }

    /** Symmetrical boxes start at the inner edge and extend outward from the centre. */
    private static void pair(PartDefinition parent, String id, Surface surface, float x, float y, float z, int w, int h, int d) {
        box(parent, id + "L", surface, -x - w, y, z, w, h, d);
        box(parent, id + "R", surface, x, y, z, w, h, d);
    }

    private static void crawler(PartDefinition body, List<String> pivots, boolean volcanic) {
        box(body, "thorax", Surface.JOINT, -1.5f, -4, -2, 3, 2, 5);
        box(body, "shell", Surface.SHELL, -3.5f, -6, -3, 7, 3, 7);
        box(body, "cap", Surface.PLATE, -2.5f, -7, -1, 5, 1, 5);
        var head = pivot(body, pivots, "head", 0, -4, -3);
        box(head, "mask", Surface.PLATE, -2.5f, -1, -2, 5, 3, 2);
        pair(head, "eye", Surface.LENS, 1, -.4f, -2.35f, 1, 1, 1);
        for (int s : new int[]{-1, 1}) {
            if (volcanic) {
                box(body, "vent" + s, Surface.TRIM, s * 2 - .5f, -7.5f, .5f, 1, 1, 3);
                box(head, "mandible" + s, Surface.JOINT, s * 1.5f - .5f, 1, -4, 1, 1, 3);
            } else {
                var pincer = pivot(body, pivots, "claw" + s, s * 3, -3, -2);
                box(pincer, "palm", Surface.PLATE, s - 1.5f, -1, -3, 3, 2, 3);
                box(pincer, "tip", Surface.TRIM, s * 1.8f - .5f, -1, -5, 1, 2, 2);
                box(pincer, "thumb", Surface.JOINT, -.5f, -.5f, -4, 1, 1, 2);
                box(head, "whisker" + s, Surface.TRIM, s * 2 - .5f, -2, -4, 1, 1, 3);
            }
        }
        for (int i = 0; i < 6; i++) {
            int s = (i & 1) == 0 ? -1 : 1;
            var leg = pivot(body, pivots, "leg" + i, s * 2, -3, i / 2 * 2.5f - 2);
            box(leg, "coxa", Surface.TRIM, s < 0 ? -3 : 0, -.5f, -.5f, 3, 1, 1);
            box(leg, "foot", Surface.JOINT, s * 2.75f - .5f, -.5f, -.5f, 1, 3, 1);
        }
    }

    private static void leech(PartDefinition body, List<String> pivots) {
        for (int i = 0; i < 6; i++) {
            var segment = pivot(body, pivots, "ring" + i, 0, -2, i * 2 - 5);
            int w = i == 5 ? 2 : i == 4 ? 3 : 4;
            box(segment, "skin", Surface.SHELL, -w * .5f, -1.5f, -1.2f, w, 3, 3);
            box(segment, "ridge", Surface.PLATE, -w * .5f, -2, -.7f, w, 1, 1);
            if (i == 0) {
                box(segment, "sucker", Surface.TRIM, -2.5f, -2.4f, -2, 5, 5, 1);
                box(segment, "throat", Surface.JOINT, -1.5f, -1.4f, -2.2f, 3, 3, 1);
                pair(segment, "barb", Surface.LENS, .65f, -.4f, -2.6f, 1, 1, 1);
            } else if (i < 5) {
                pair(segment, "gill", Surface.TRIM, w * .5f - .1f, -.6f, -.6f, 1, 1, 2);
            }
        }
    }

    private static void filter(PartDefinition body, List<String> pivots) {
        box(body, "tube", Surface.SHELL, -2.5f, -5, -2, 5, 4, 7);
        box(body, "siphon", Surface.PLATE, -1.5f, -4.5f, 5, 3, 3, 2);
        box(body, "mouth", Surface.JOINT, -2, -4.5f, -3, 4, 3, 2);
        pair(body, "eye", Surface.LENS, 1, -5.5f, -2.75f, 1, 1, 1);
        for (int i = 0; i < 8; i++) {
            var fan = pivot(body, pivots, "frond" + i, 0, -4.1f, -2.75f);
            box(fan, "stalk", Surface.TRIM, -.5f, -4.1f, -1, 1, 4, 1);
            box(fan, "plume", Surface.PLATE, -1, -5.75f, -1.25f, 2, 3, 1);
            box(fan, "dot", Surface.LENS, -.5f, -6, -1.5f, 1, 1, 1);
        }
    }

    private static void grazer(PartDefinition body, List<String> pivots) {
        box(body, "barrel", Surface.SHELL, -4, -10, -4, 8, 6, 8);
        box(body, "rump", Surface.SHELL, -3.5f, -9, 4, 7, 5, 3);
        box(body, "mane", Surface.PLATE, -3, -11, -3, 6, 2, 6);
        for (int i = 0; i < 3; i++)
            pair(body, "tussock" + i, Surface.TRIM, 2.9f, -10.4f, i * 3 - 3, 1, 3, 2);
        var head = pivot(body, pivots, "head", 0, -7, -4);
        box(head, "brow", Surface.PLATE, -3, -2, -4, 6, 5, 4);
        box(head, "muzzle", Surface.JOINT, -2, .5f, -6, 4, 3, 3);
        pair(head, "eye", Surface.LENS, 1.6f, -.55f, -4.35f, 1, 1, 1);
        pair(head, "horn", Surface.TRIM, 2.65f, -3.5f, -3, 1, 3, 2);
        pair(head, "tip", Surface.TRIM, 2.7f, -4, -2, 1, 1, 3);
        for (int i = 0; i < 4; i++) {
            var leg = pivot(body, pivots, "foot" + i, i % 2 == 0 ? -2.5f : 2.5f, -5, i < 2 ? -2.2f : 4.5f);
            box(leg, "knee", Surface.SHELL, -1.5f, 0, -1.5f, 3, 4, 3);
            box(leg, "hoof", Surface.JOINT, -1.5f, 3, -2, 3, 2, 4);
        }
    }

    private static void relic(PartDefinition body, List<String> pivots) {
        box(body, "chassis", Surface.SHELL, -4, -10, -4, 8, 6, 8);
        box(body, "hatch", Surface.PLATE, -3, -11, -3, 6, 1, 6);
        box(body, "coupler", Surface.JOINT, -2, -12, -1.5f, 4, 1, 3);
        var head = pivot(body, pivots, "turret", 0, -12, 0);
        box(head, "housing", Surface.PLATE, -3, -3, -2, 6, 3, 4);
        box(head, "sensor", Surface.JOINT, -2.5f, -2.5f, -2.4f, 5, 2, 1);
        box(head, "lens", Surface.LENS, -1.5f, -2, -2.8f, 3, 1, 1);
        pair(body, "strut", Surface.TRIM, 3, -7, -6, 1, 2, 4);
        var cutter = pivot(body, pivots, "cutter", 0, -5, -6);
        box(cutter, "drum", Surface.PLATE, -4.5f, -1.5f, -1.5f, 9, 3, 3);
        for (int i = 0; i < 5; i++)
            box(cutter, "tooth" + i, Surface.TRIM, i * 2 - 4.5f, -2.25f, -.75f, 1, 5, 1);
        for (int s : new int[]{-1, 1}) {
            var track = pivot(body, pivots, "track" + s, s * 4.25f, -2, 0);
            box(track, "tread", Surface.SHELL, -1.5f, -2, -5, 3, 4, 10);
            for (int j = 0; j < 3; j++)
                box(track, "roller" + j, Surface.JOINT, s - .5f + .2f * s, -1, j * 3 - 4, 1, 2, 2);
            box(body, "stack" + s, Surface.JOINT, s * 3 - 1, -12, 3.5f, 2, 6, 2);
        }
    }

    private static void artisan(PartDefinition body, List<String> pivots) {
        box(body, "parka", Surface.SHELL, -3.5f, -19, -2.5f, 7, 9, 5);
        box(body, "skirt", Surface.PLATE, -4, -11, -2, 8, 3, 4);
        box(body, "bib", Surface.PLATE, -2.5f, -17, -3, 5, 5, 1);
        box(body, "valve", Surface.TRIM, -.5f, -15.75f, -3.5f, 2, 2, 1);
        pair(body, "tank", Surface.SHELL, .2f, -18, 2.35f, 3, 8, 3);
        pair(body, "cap", Surface.TRIM, .7f, -19, 3, 2, 2, 2);
        var head = pivot(body, pivots, "hood", 0, -18.5f, 0);
        box(head, "helmet", Surface.SHELL, -4, -8, -4, 8, 8, 6);
        box(head, "seal", Surface.PLATE, -4, -7, -4.5f, 8, 5, 1);
        box(head, "visor", Surface.JOINT, -3.5f, -6, -5, 7, 3, 1);
        pair(head, "glint", Surface.LENS, .5f, -5.3f, -5.2f, 2, 1, 1);
        box(head, "mask", Surface.TRIM, -2, -3, -5.5f, 4, 2, 2);
        pair(head, "filter", Surface.JOINT, 2, -3, -5.2f, 1, 2, 2);
        for (int i = 0; i < 4; i++) {
            int side = (i & 1) == 0 ? -1 : 1;
            boolean arm = i < 2;
            var limb = pivot(body, pivots, "limb" + i, side * (arm ? 5 : 2), arm ? -17 : -9, 0);
            box(limb, "sleeve", Surface.SHELL, -1.5f, 0, -2, 3, 7, 4);
            box(limb, "band", Surface.TRIM, -1.5f, 5, -2.1f, 3, 1, 4);
            box(limb, "glove", Surface.JOINT, -1.5f, 6, -2.5f, 3, 3, 5);
            if (i == 0) {
                box(limb, "flask", Surface.LENS, -1, 7, -4.5f, 2, 4, 2);
                box(limb, "lid", Surface.TRIM, -1, 6, -4.5f, 2, 1, 2);
            }
        }
    }

    private static void probe(PartDefinition body, List<String> pivots) {
        box(body, "core", Surface.SHELL, -3, -9, -3, 6, 6, 6);
        box(body, "base", Surface.PLATE, -2.5f, -4, -2.5f, 5, 2, 5);
        box(body, "mast", Surface.JOINT, 1, -12, .5f, 1, 4, 1);
        box(body, "beacon", Surface.LENS, .5f, -12.5f, 0, 2, 1, 2);
        var lens = pivot(body, pivots, "eye", 0, -6, -2);
        box(lens, "rim", Surface.TRIM, -2.5f, -2.5f, -2, 5, 5, 2);
        box(lens, "aperture", Surface.JOINT, -2, -2, -2.4f, 4, 4, 1);
        box(lens, "sensor", Surface.LENS, -1, -1, -2.75f, 2, 2, 1);
        for (int s : new int[]{-1, 1}) {
            var fin = pivot(body, pivots, "panel" + s, s * 3, -6, 0);
            box(fin, "frame", Surface.PLATE, s < 0 ? -4 : 0, -.5f, -3, 4, 1, 6);
            for (int i = 0; i < 2; i++)
                box(fin, "cell" + i, Surface.JOINT, s * 2 - 1.5f, -.7f, -2.5f + i * 3, 3, 1, 2);
            box(fin, "light", Surface.LENS, s * 3.9f - .5f, -.35f, -1, 1, 1, 2);
        }
    }

    private static void spore(PartDefinition body, List<String> pivots) {
        box(body, "bulb", Surface.SHELL, -3, -9, -3, 6, 6, 6);
        box(body, "rim", Surface.PLATE, -3, -6, -3, 6, 2, 6);
        box(body, "neck", Surface.JOINT, -2, -10, -2, 4, 3, 4);
        var cap = pivot(body, pivots, "cap", 0, -9, 0);
        box(cap, "bell", Surface.SHELL, -4, -2, -4, 8, 3, 8);
        box(cap, "crown", Surface.PLATE, -2.5f, -3.5f, -2.5f, 5, 2, 5);
        pair(cap, "pore", Surface.TRIM, 2, -2.6f, -3.25f, 1, 1, 2);
        for (int i = 0; i < 6; i++) {
            var root = pivot(body, pivots, "root" + i, 0, -5, 0);
            box(root, "vine", Surface.TRIM, -.5f, 0, 2, 1, 4, 1);
            box(root, "drop", Surface.LENS, -1, 3, 1.5f, 2, 2, 2);
        }
    }

    private static void ray(PartDefinition body, List<String> pivots) {
        box(body, "body", Surface.SHELL, -3, -6, -5, 6, 4, 10);
        box(body, "mantle", Surface.PLATE, -2.5f, -6.5f, -4, 5, 1, 6);
        box(body, "snout", Surface.PLATE, -4, -5, -7, 8, 3, 3);
        pair(body, "eye", Surface.LENS, 2, -4.5f, -7.4f, 1, 1, 1);
        pair(body, "horn", Surface.TRIM, 3, -3.5f, -10, 1, 1, 4);
        for (int s : new int[]{-1, 1}) {
            var wing = pivot(body, pivots, "wing" + s, s * 2.75f, -4, 0);
            box(wing, "shoulder", Surface.SHELL, s < 0 ? -4 : 0, -1, -4, 4, 2, 9);
            box(wing, "foil", Surface.SHELL, s < 0 ? -8 : 4, -.75f, -2, 4, 1, 7);
            box(wing, "tip", Surface.PLATE, s < 0 ? -11 : 8, -.75f, 0, 3, 1, 5);
            box(wing, "tracer", Surface.TRIM, s < 0 ? -8 : 4, -.9f, -2.2f, 4, 1, 1);
            box(wing, "mark", Surface.LENS, s * 9.4f - .5f, -.9f, .5f, 1, 1, 2);
        }
        var tail = pivot(body, pivots, "tail", 0, -4, 4.5f);
        box(tail, "root", Surface.PLATE, -1.5f, -1, 0, 3, 2, 6);
        box(tail, "whip", Surface.TRIM, -.5f, -.5f, 5, 1, 1, 6);
        box(tail, "barb", Surface.LENS, -1, -.5f, 10, 2, 1, 2);
    }

    @Override public ModelPart root() { return root; }

    @Override public void setupAnim(OuterMob mob, float stride, float speed, float age, float yaw, float pitch) {
        frame.resetPose();
        frame.xScale = frame.yScale = frame.zScale = scale;
        for (var part : moving) part.resetPose();
        float clock = age + (mob.getId() & 31);
        float breathe = Mth.sin(clock * .14f);
        float lunge = Mth.sin(attackTime * Mth.PI);
        float turn = Mth.clamp(yaw * Mth.DEG_TO_RAD, -.65f, .65f);
        float tilt = Mth.clamp(pitch * Mth.DEG_TO_RAD, -.42f, .42f);
        var front = moving[0];
        switch (kind) {
            case CINDER, SCAVENGER -> {
                front.yRot = turn * .65f;
                front.xRot = tilt - lunge * .4f;
                int first = moving.length - 6;
                if (first == 3) {
                    moving[1].yRot = .38f + breathe * .1f - lunge * .62f;
                    moving[2].yRot = -moving[1].yRot;
                }
                for (int i = 0; i < 6; i++) {
                    var leg = moving[first + i];
                    float side = (i & 1) == 0 ? -1 : 1;
                    float step = stride * 1.24f + (i / 2 + i % 2) * Mth.PI;
                    leg.yRot = side * ((1 - i / 2) * .45f + Mth.cos(step) * speed * .44f);
                    leg.zRot = -side * Math.max(0, Mth.sin(step)) * speed * .32f;
                }
            }
            case LEECH -> {
                for (int i = 0; i < moving.length; i++) {
                    float ripple = clock * .26f + stride * .6f - i * .92f;
                    moving[i].x += Mth.sin(ripple) * (.32f + speed * .82f);
                    moving[i].yRot = -Mth.cos(ripple) * (.13f + speed * .28f);
                    moving[i].z -= lunge * (6 - i) * .34f;
                }
            }
            case FILTER -> {
                for (int i = 0; i < moving.length; i++) {
                    moving[i].zRot = i * Mth.PI / 4 + breathe * .07f;
                    moving[i].xRot = .58f + .2f * Mth.sin(clock * .13f + i * .65f) + speed * .26f;
                }
            }
            case GRAZER, ARTISAN -> {
                boolean grazer = kind == OuterKind.GRAZER;
                front.yRot = turn;
                front.xRot = tilt + (grazer ? .19f + .13f * breathe : .03f * breathe);
                for (int i = 0; i < 4; i++) {
                    float walk = Mth.cos(stride * .666f + (i == 0 || i == 3 ? 0 : Mth.PI)) * speed;
                    moving[i + 1].xRot = walk * (grazer ? .55f : .78f);
                }
                if (!grazer) {
                    moving[1].xRot = moving[1].xRot * .3f - .9f + .06f * breathe - lunge;
                    moving[2].zRot = -.1f;
                }
            }
            case RELIC -> {
                front.yRot = turn + .16f * Mth.sin(clock * .09f);
                front.xRot = tilt * .55f;
                moving[1].xRot = stride * .86f + lunge;
                moving[2].xRot = .07f * speed * Mth.cos(stride);
                moving[3].xRot = -moving[2].xRot;
            }
            case PROBE -> {
                frame.y += .6f * breathe;
                front.yRot = turn * .5f;
                front.xRot = tilt;
                moving[1].zRot = .08f + .11f * breathe;
                moving[2].zRot = -moving[1].zRot;
            }
            case SPORE -> {
                front.xScale = front.zScale = 1 + .08f * breathe;
                front.yScale = 1 - .12f * breathe;
                for (int i = 1; i < moving.length; i++) {
                    moving[i].yRot = i * Mth.PI / 3;
                    moving[i].xRot = .36f + .18f * Mth.sin(clock * .2f + i);
                }
            }
            case LEVIATHAN -> {
                float beat = clock * .115f + stride * .24f;
                frame.y += .55f * Mth.sin(beat - 1);
                frame.xRot = tilt * .55f - .08f * Mth.cos(beat);
                moving[0].zRot = Mth.sin(beat) * (.18f + speed * .22f);
                moving[1].zRot = -moving[0].zRot;
                moving[2].yRot = Mth.sin(beat - 1.5f) * .27f - turn * .4f;
                moving[2].xRot = Mth.cos(beat) * .11f;
            }
        }
    }
}
