package cn.minerealms.ImmersiveAstra.venus;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

// Baked from Blender mesh bounds and UV origins by art/venus_wells/build.py.
final class WellMeshes {
    private WellMeshes() {}

    static LayerDefinition layer(DeepVenus.Kind kind) {
        return switch (kind) {
            case WELL_PATROL -> well_patrol();
            case LIGHT_GATHERER -> light_gatherer();
            case SILENT_PRIEST -> silent_priest();
            case ECHO_GUARD -> echo_guard();
            case BLIND_PRELATE -> blind_prelate();
            case MIRROR_MOTH -> mirror_moth();
            case RIFT_BORER -> rift_borer();
            case WELL_LISTENER -> well_listener();
        };
    }

    private static LayerDefinition well_patrol() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(64, 64).addBox(4, -11, -1, 2, 6, 2)
                .texOffs(64, 64).addBox(-6, -11, -1, 2, 6, 2)
                .texOffs(0, 32).addBox(-1, -10, -5, 2, 1, 2)
                .texOffs(64, 0).addBox(-1, -12, -3, 2, 3, 6)
                .texOffs(64, 32).addBox(-1, -5, -6, 2, 1, 1)
                .texOffs(0, 32).addBox(-1, -2, -6, 2, 1, 1)
                .texOffs(64, 0).addBox(-2, -2, -5, 4, 2, 1)
                .texOffs(64, 96).addBox(1, -5, -6, 2, 1, 1)
                .texOffs(64, 96).addBox(-3, -5, -6, 2, 1, 1)
                .texOffs(0, 96).addBox(-4, -6, -5, 8, 4, 1)
                .texOffs(0, 32).addBox(-5, -9, -5, 10, 2, 10)
                .texOffs(0, 0).addBox(-4, -7, -4, 8, 7, 8),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, 3, -5, 2, 2, 1)
                .texOffs(0, 32).addBox(-1, 1, -4, 2, 7, 1)
                .texOffs(64, 0).addBox(-5, 8, -4, 10, 3, 8)
                .texOffs(0, 0).addBox(-4, 0, -3, 8, 12, 6),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(-6, 3, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(-2, 13, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(6, 3, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(2, 13, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition light_gatherer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(64, 0).addBox(4, -7, -2, 2, 5, 4)
                .texOffs(64, 32).addBox(-3, -5, -8, 2, 2, 1)
                .texOffs(64, 64).addBox(-4, -6, -7, 4, 4, 1)
                .texOffs(0, 32).addBox(-1, -2, -6, 2, 1, 1)
                .texOffs(64, 0).addBox(-2, -2, -5, 4, 2, 1)
                .texOffs(64, 96).addBox(1, -5, -6, 2, 1, 1)
                .texOffs(64, 96).addBox(-3, -5, -6, 2, 1, 1)
                .texOffs(0, 96).addBox(-4, -6, -5, 8, 4, 1)
                .texOffs(0, 32).addBox(-5, -9, -5, 10, 2, 10)
                .texOffs(0, 0).addBox(-4, -7, -4, 8, 7, 8),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-3, 1, 3, 6, 8, 3)
                .texOffs(64, 32).addBox(-1, 3, -5, 2, 2, 1)
                .texOffs(0, 32).addBox(-1, 1, -4, 2, 7, 1)
                .texOffs(64, 0).addBox(-5, 8, -4, 10, 3, 8)
                .texOffs(0, 0).addBox(-4, 0, -3, 8, 12, 6),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(-6, 3, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(-2, 13, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(6, 3, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(2, 13, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition silent_priest() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(64, 64).addBox(4, -11, -1, 2, 6, 2)
                .texOffs(64, 64).addBox(-6, -11, -1, 2, 6, 2)
                .texOffs(64, 64).addBox(-1, -4, -6, 2, 4, 1)
                .texOffs(64, 32).addBox(-3, -5, -6, 6, 1, 1)
                .texOffs(0, 96).addBox(-4, -7, -5, 8, 7, 1)
                .texOffs(64, 32).addBox(-1, -11, -4, 2, 2, 1)
                .texOffs(64, 0).addBox(-3, -13, -2, 6, 2, 5)
                .texOffs(64, 0).addBox(-4, -11, -3, 8, 2, 7)
                .texOffs(0, 32).addBox(-5, -9, -5, 10, 2, 10)
                .texOffs(0, 0).addBox(-4, -7, -4, 8, 7, 8),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-1, 11, -5, 2, 8, 1)
                .texOffs(64, 0).addBox(-5, 11, -4, 10, 8, 8)
                .texOffs(64, 32).addBox(-1, 3, -5, 2, 2, 1)
                .texOffs(0, 32).addBox(-1, 1, -4, 2, 7, 1)
                .texOffs(64, 0).addBox(-5, 8, -4, 10, 3, 8)
                .texOffs(0, 0).addBox(-4, 0, -3, 8, 12, 6),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(-6, 3, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(-2, 13, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(6, 3, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(2, 13, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition echo_guard() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-1, -10, -4, 2, 4, 8)
                .texOffs(64, 32).addBox(-2, -5, -6, 4, 1, 1)
                .texOffs(64, 0).addBox(-4, -5, -5, 8, 5, 1)
                .texOffs(0, 32).addBox(-5, -9, -5, 10, 2, 10)
                .texOffs(0, 0).addBox(-4, -7, -4, 8, 7, 8),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, 3, -5, 2, 2, 1)
                .texOffs(0, 32).addBox(-1, 1, -4, 2, 7, 1)
                .texOffs(64, 0).addBox(-5, 8, -4, 10, 3, 8)
                .texOffs(0, 0).addBox(-4, 0, -3, 8, 12, 6),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(-6, 3, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(-2, 13, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(6, 3, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(2, 13, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition blind_prelate() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(64, 32).addBox(6, -13, 0, 2, 5, 2)
                .texOffs(64, 64).addBox(4, -11, -1, 2, 6, 2)
                .texOffs(64, 32).addBox(-8, -13, 0, 2, 5, 2)
                .texOffs(64, 64).addBox(-6, -11, -1, 2, 6, 2)
                .texOffs(64, 96).addBox(-1, -4, -7, 2, 1, 1)
                .texOffs(64, 32).addBox(-1, -6, -6, 2, 5, 1)
                .texOffs(0, 96).addBox(-4, -6, -5, 8, 6, 1)
                .texOffs(0, 32).addBox(-5, -9, -5, 10, 2, 10)
                .texOffs(0, 0).addBox(-4, -7, -4, 8, 7, 8),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, 11, -6, 2, 8, 1)
                .texOffs(64, 64).addBox(-2, 10, -5, 4, 10, 1)
                .texOffs(64, 0).addBox(-6, 10, -4, 12, 11, 8)
                .texOffs(64, 32).addBox(-1, 3, -5, 2, 2, 1)
                .texOffs(0, 32).addBox(-1, 1, -4, 2, 7, 1)
                .texOffs(64, 0).addBox(-5, 8, -4, 10, 3, 8)
                .texOffs(0, 0).addBox(-4, 0, -3, 8, 12, 6),
                PartPose.offset(0, 1, 0));
        root.addOrReplaceChild("halo", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-2, -10, -1, 4, 4, 3)
                .texOffs(64, 64).addBox(9, -7, 0, 1, 14, 2)
                .texOffs(64, 64).addBox(-10, -7, 0, 1, 14, 2)
                .texOffs(64, 64).addBox(-10, 7, 0, 20, 1, 2)
                .texOffs(64, 64).addBox(-10, -8, 0, 20, 1, 2),
                PartPose.offset(0, -5, 4));
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(-6, 3, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(-2, 13, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-1, -2, -5, 2, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -4, 4, 2, 1)
                .texOffs(0, 32).addBox(-3, -3, -3, 6, 4, 6)
                .texOffs(0, 32).addBox(-2, 6, -3, 4, 2, 5)
                .texOffs(64, 0).addBox(-2, 8, -2, 4, 3, 4)
                .texOffs(0, 0).addBox(-2, -1, -2, 4, 7, 4),
                PartPose.offset(6, 3, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(0, 64).addBox(-2, 8, -3, 4, 3, 5)
                .texOffs(64, 0).addBox(-2, 0, -2, 4, 8, 4),
                PartPose.offset(2, 13, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition mirror_moth() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(64, 96).addBox(-1, -1, -7, 2, 1, 1)
                .texOffs(0, 96).addBox(1, -1, -7, 1, 1, 1)
                .texOffs(0, 96).addBox(-2, -1, -7, 1, 1, 1)
                .texOffs(0, 32).addBox(-1, -1, 6, 2, 2, 4)
                .texOffs(64, 32).addBox(-2, -1, -6, 4, 2, 1)
                .texOffs(64, 0).addBox(-2, -2, -5, 4, 4, 11),
                PartPose.offset(0, 14, 0));
        root.addOrReplaceChild("right", CubeListBuilder.create()
                .texOffs(64, 64).addBox(-2, -3, -10, 1, 1, 5)
                .texOffs(64, 0).addBox(-3, -2, 6, 1, 1, 1)
                .texOffs(64, 32).addBox(-4, -1, 5, 3, 1, 2)
                .texOffs(64, 32).addBox(-6, -1, 5, 2, 1, 3)
                .texOffs(0, 32).addBox(-6, -1, 4, 6, 1, 1)
                .texOffs(0, 0).addBox(-6, 0, 4, 6, 1, 4)
                .texOffs(64, 0).addBox(-5, -2, 1, 1, 1, 1)
                .texOffs(64, 32).addBox(-6, -1, 0, 3, 1, 2)
                .texOffs(64, 32).addBox(-9, -1, 0, 2, 1, 3)
                .texOffs(0, 32).addBox(-9, -1, -1, 9, 1, 1)
                .texOffs(0, 0).addBox(-9, 0, -1, 9, 1, 4)
                .texOffs(64, 0).addBox(-6, -2, -4, 1, 1, 1)
                .texOffs(64, 32).addBox(-7, -1, -5, 3, 1, 2)
                .texOffs(64, 32).addBox(-11, -1, -5, 2, 1, 3)
                .texOffs(0, 32).addBox(-11, -1, -6, 11, 1, 1)
                .texOffs(0, 0).addBox(-11, 0, -6, 11, 1, 4),
                PartPose.offset(-1, 14, 0));
        root.addOrReplaceChild("left", CubeListBuilder.create()
                .texOffs(64, 64).addBox(2, -3, -10, 1, 1, 5)
                .texOffs(64, 0).addBox(3, -2, 6, 1, 1, 1)
                .texOffs(64, 32).addBox(2, -1, 5, 3, 1, 2)
                .texOffs(64, 32).addBox(4, -1, 5, 2, 1, 3)
                .texOffs(0, 32).addBox(0, -1, 4, 6, 1, 1)
                .texOffs(0, 0).addBox(0, 0, 4, 6, 1, 4)
                .texOffs(64, 0).addBox(4, -2, 1, 1, 1, 1)
                .texOffs(64, 32).addBox(3, -1, 0, 3, 1, 2)
                .texOffs(64, 32).addBox(7, -1, 0, 2, 1, 3)
                .texOffs(0, 32).addBox(0, -1, -1, 9, 1, 1)
                .texOffs(0, 0).addBox(0, 0, -1, 9, 1, 4)
                .texOffs(64, 0).addBox(5, -2, -4, 1, 1, 1)
                .texOffs(64, 32).addBox(4, -1, -5, 3, 1, 2)
                .texOffs(64, 32).addBox(9, -1, -5, 2, 1, 3)
                .texOffs(0, 32).addBox(0, -1, -6, 11, 1, 1)
                .texOffs(0, 0).addBox(0, 0, -6, 11, 1, 4),
                PartPose.offset(1, 14, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition rift_borer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("segment0", CubeListBuilder.create()
                .texOffs(0, 64).addBox(5, 1, -2, 2, 3, 2)
                .texOffs(0, 64).addBox(-7, 1, -2, 2, 3, 2)
                .texOffs(0, 32).addBox(-1, -6, -1, 2, 2, 2)
                .texOffs(64, 32).addBox(-5, -2, -3, 10, 1, 1)
                .texOffs(0, 0).addBox(-5, -4, -2, 10, 4, 3)
                .texOffs(64, 0).addBox(-5, 0, -2, 10, 3, 4),
                PartPose.offset(0, 20, -7));
        root.addOrReplaceChild("segment1", CubeListBuilder.create()
                .texOffs(0, 64).addBox(5, 1, -2, 2, 3, 2)
                .texOffs(0, 64).addBox(-7, 1, -2, 2, 3, 2)
                .texOffs(0, 32).addBox(-1, -6, -1, 2, 2, 2)
                .texOffs(64, 32).addBox(-5, -2, -3, 10, 1, 1)
                .texOffs(0, 0).addBox(-5, -4, -2, 10, 4, 3)
                .texOffs(64, 0).addBox(-5, 0, -2, 10, 3, 4),
                PartPose.offset(0, 20, -3));
        root.addOrReplaceChild("segment2", CubeListBuilder.create()
                .texOffs(0, 64).addBox(4, 1, -2, 2, 3, 2)
                .texOffs(0, 64).addBox(-6, 1, -2, 2, 3, 2)
                .texOffs(0, 32).addBox(-1, -6, -1, 2, 2, 2)
                .texOffs(64, 32).addBox(-4, -2, -3, 8, 1, 1)
                .texOffs(0, 0).addBox(-4, -4, -2, 8, 4, 3)
                .texOffs(64, 0).addBox(-4, 0, -2, 8, 3, 4),
                PartPose.offset(0, 20, 1));
        root.addOrReplaceChild("segment3", CubeListBuilder.create()
                .texOffs(0, 64).addBox(4, 1, -2, 2, 3, 2)
                .texOffs(0, 64).addBox(-6, 1, -2, 2, 3, 2)
                .texOffs(0, 32).addBox(-1, -6, -1, 2, 2, 2)
                .texOffs(64, 32).addBox(-4, -2, -3, 8, 1, 1)
                .texOffs(0, 0).addBox(-4, -4, -2, 8, 4, 3)
                .texOffs(64, 0).addBox(-4, 0, -2, 8, 3, 4),
                PartPose.offset(0, 20, 5));
        root.addOrReplaceChild("segment4", CubeListBuilder.create()
                .texOffs(0, 64).addBox(3, 1, -2, 2, 3, 2)
                .texOffs(0, 64).addBox(-5, 1, -2, 2, 3, 2)
                .texOffs(0, 32).addBox(-1, -6, -1, 2, 2, 2)
                .texOffs(64, 32).addBox(-3, -2, -3, 6, 1, 1)
                .texOffs(0, 0).addBox(-3, -4, -2, 6, 4, 3)
                .texOffs(64, 0).addBox(-3, 0, -2, 6, 3, 4),
                PartPose.offset(0, 20, 9));
        root.addOrReplaceChild("jaw", CubeListBuilder.create()
                .texOffs(64, 96).addBox(-1, -2, -2, 2, 1, 1)
                .texOffs(0, 32).addBox(2, -1, -3, 2, 3, 3)
                .texOffs(0, 32).addBox(-4, -1, -3, 2, 3, 3),
                PartPose.offset(0, 20, -9));
        return LayerDefinition.create(mesh, 128, 128);
    }

    private static LayerDefinition well_listener() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("core", CubeListBuilder.create()
                .texOffs(64, 96).addBox(-1, -2, -6, 2, 4, 1)
                .texOffs(0, 96).addBox(-3, -3, -5, 6, 6, 1)
                .texOffs(64, 32).addBox(-4, -4, -4, 8, 8, 8),
                PartPose.offset(0, 9, 0));
        root.addOrReplaceChild("shell0", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 7, 6, 4, 3, 2)
                .texOffs(64, 32).addBox(-1, -5, 9, 2, 8, 1)
                .texOffs(0, 32).addBox(-4, -8, 5, 8, 2, 5)
                .texOffs(0, 0).addBox(-4, -8, 6, 8, 15, 3),
                PartPose.offset(0, 9, 0));
        root.addOrReplaceChild("shell1", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 7, 6, 4, 3, 2)
                .texOffs(64, 32).addBox(-1, -5, 9, 2, 8, 1)
                .texOffs(0, 32).addBox(-4, -8, 5, 8, 2, 5)
                .texOffs(0, 0).addBox(-4, -8, 6, 8, 15, 3),
                PartPose.offset(0, 9, 0));
        root.addOrReplaceChild("shell2", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 7, 6, 4, 3, 2)
                .texOffs(64, 32).addBox(-1, -5, 9, 2, 8, 1)
                .texOffs(0, 32).addBox(-4, -8, 5, 8, 2, 5)
                .texOffs(0, 0).addBox(-4, -8, 6, 8, 15, 3),
                PartPose.offset(0, 9, 0));
        root.addOrReplaceChild("shell3", CubeListBuilder.create()
                .texOffs(0, 32).addBox(-2, 7, 6, 4, 3, 2)
                .texOffs(64, 32).addBox(-1, -5, 9, 2, 8, 1)
                .texOffs(0, 32).addBox(-4, -8, 5, 8, 2, 5)
                .texOffs(0, 0).addBox(-4, -8, 6, 8, 15, 3),
                PartPose.offset(0, 9, 0));
        root.addOrReplaceChild("crown", CubeListBuilder.create()
                .texOffs(64, 32).addBox(-3, -3, -3, 6, 2, 6)
                .texOffs(0, 32).addBox(-5, -1, -5, 10, 2, 10),
                PartPose.offset(0, -2, 0));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
