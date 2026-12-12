"""Embed the same albedo finish in Blender sources and their glTF exports."""

from pathlib import Path
from tempfile import TemporaryDirectory

import bpy

from surface_grain import albedo_png, planar_uv


def _srgb(linear):
    return 12.92 * linear if linear <= 0.0031308 else 1.055 * linear ** (1 / 2.4) - 0.055


def finish_material(mat, shader, rgb, finish):
    with TemporaryDirectory() as directory:
        path = Path(directory) / (finish + ".png")
        albedo_png(path, tuple(_srgb(channel) for channel in rgb), finish)
        image = bpy.data.images.load(str(path))
        image.name = mat.name + " Albedo"
        image.pack()
    node = mat.node_tree.nodes.new("ShaderNodeTexImage")
    node.label = "Fine surface grain"
    node.image = image
    mat.node_tree.links.new(node.outputs["Color"], shader.inputs["Base Color"])
    mat["surface_finish"] = finish


def project_surface(mesh, mat):
    if "surface_finish" not in mat:
        return
    uv = mesh.uv_layers.new(name="Surface UV")
    for polygon in mesh.polygons:
        for corner in polygon.loop_indices:
            vertex = mesh.vertices[mesh.loops[corner].vertex_index]
            uv.data[corner].uv = planar_uv(vertex.co, polygon.normal)
