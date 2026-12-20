"""Bake the flat Blender LOD swatches into GLB textures for the Assimp entity pass."""
import json
import struct
import zlib
from pathlib import Path


def paint(linear):
    # Fine rolled metal grain with a dark seam. glTF base colours are linear, PNG is sRGB.
    rgb = [round(255 * (1.055 * c ** (1/2.4) - .055 if c > .0031308 else 12.92*c)) for c in linear[:3]]
    pixels = bytearray()
    for y in range(32):
        pixels.append(0)
        for x in range(32):
            grain = (x*91 + y*13 + (x*y)%11) % 7 - 3
            grain += -9 if x == 0 else 3 if x == 1 else 0
            pixels.extend(max(0, min(255, v + grain)) for v in rgb)

    def chunk(name, payload):
        return struct.pack(">I", len(payload))+name+payload+struct.pack(">I", zlib.crc32(name+payload))
    return (bytes.fromhex("89504e470d0a1a0a") + chunk(b"IHDR",struct.pack(">2I5B",32,32,8,2,0,0,0))
            + chunk(b"IDAT", zlib.compress(pixels, 9)) + chunk(b"IEND", b""))


def bake(path):
    data = path.read_bytes()
    assert data[:4] == b"glTF"
    end = 20 + struct.unpack_from("<I", data, 12)[0]
    doc = json.loads(data[20:end])
    if doc.get("images"):
        return
    buf = bytearray(data[end+8:])
    views = doc["bufferViews"]
    accessors = doc["accessors"]

    def append(blob):
        buf.extend(bytes(-len(buf) % 4))
        views.append(dict(buffer=0,byteOffset=len(buf),byteLength=len(blob)))
        buf.extend(blob)
        return len(views)-1

    def vectors(idx):
        accessor = accessors[idx]
        assert accessor["componentType"] == 5126 and accessor["type"] == "VEC3"
        view = views[accessor["bufferView"]]
        base = view.get("byteOffset",0) + accessor.get("byteOffset",0)
        return (struct.unpack_from("<fff",buf,base+i*view.get("byteStride",12)) for i in range(accessor["count"]))

    doc["images"],doc["textures"] = [],[]
    for index,mat in enumerate(doc["materials"]):
        pbr = mat["pbrMetallicRoughness"]
        image = paint(pbr.pop("baseColorFactor"))
        doc["images"].append(dict(bufferView=append(image),mimeType="image/png",name=path.stem+"_"+str(index)))
        doc["textures"].append(dict(source=index))
        pbr.update(baseColorTexture=dict(index=index),metallicFactor=.36,roughnessFactor=.68)
    for mesh in doc["meshes"]:
        for primitive in mesh["primitives"]:
            attr = primitive["attributes"]
            coords = bytearray()
            for (x,y,z),(nx,ny,nz) in zip(vectors(attr["POSITION"]),vectors(attr["NORMAL"])):
                a,b = (x,z) if abs(ny)>.75 else (z if abs(nx)>abs(nz) else x,y)
                coords.extend(struct.pack("<ff",a*.5,b*.25))
            attr["TEXCOORD_0"] = len(accessors)
            view = append(coords)
            views[view]["target"] = 34962
            accessors.append(dict(bufferView=view,componentType=5126,count=len(coords)//8,type="VEC2"))
    doc["buffers"][0]["byteLength"] = len(buf)
    buf.extend(bytes(-len(buf)%4))
    meta = json.dumps(doc,separators=(",",":")).encode()
    meta += b" "*(-len(meta)%4)
    path.write_bytes(struct.pack("<4sIII4s", b"glTF",2,28+len(meta)+len(buf),len(meta),b"JSON") + meta
                     + struct.pack("<II",len(buf),0x004e4942) + buf)


if __name__=="__main__":
    folder=Path(__file__).resolve().parents[2]/"forge/src/main/resources/assets/immersiveastra/spacecraft/elevator/compiled"
    for target in folder.glob("*_modules/*_cable_32m_lod*.glb"):
        bake(target)
