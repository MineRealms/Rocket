package cn.minerealms.ImmersiveAstra.client.render;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Reconstructs a sky direction from (NDC x, NDC y, 1) for a perspective camera. */
public final class SkyProjection {
    private SkyProjection() {}

    public static Matrix3f inverse(Matrix4fc projection, Matrix4fc view) {
        // Directions have w = 0. Keep clip x, y and w, dropping depth and any
        // translation, including the part of view bob baked into the projection.
        Matrix4f clip = new Matrix4f(projection).mul(view);
        return new Matrix3f(
                clip.m00(), clip.m01(), clip.m03(),
                clip.m10(), clip.m11(), clip.m13(),
                clip.m20(), clip.m21(), clip.m23()).invert();
    }
}
