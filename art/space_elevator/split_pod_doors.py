"""Split the named OBJ door groups out of the Blender GLBs. Run after export_merged_glb."""
import json
from pathlib import Path
from struct import pack, unpack_from, iter_unpack

ROOT = Path(__file__).resolve().parents[2]/"forge/src/main/resources/assets/immersiveastra/spacecraft/elevator"


def split(path):
    raw = path.read_bytes()
    size = unpack_from("<I", raw, 12)[0]
    doc = json.loads(raw[20:20+size])
    if doc["asset"].get("extras", {}).get("slidingDoors"):
        return
    binary = raw[28+size:]
    vertices, masks = [], {}
    leaf = False
    obj = ROOT / path.parent.name / (path.stem.removesuffix("_inside") + ".obj")
    for line in obj.read_text().splitlines():
        if line.startswith("v "):
            x,y,z = map(float,line.split()[1:])
            vertices.append(pack("<fff",x,y,-z))
        elif line.startswith("o "):
            leaf = "_door_leaves_" in line
        elif leaf and line.startswith("f "):
            for item in line.split()[1:]:
                v = vertices[int(item.split("/")[0])-1]
                masks[v] = -1 if unpack_from("<f", v)[0] < 0 else 1
    def view(i):
        b=doc["bufferViews"][i]
        a=b.get("byteOffset",0)
        return binary[a:a+b["byteLength"]]
    def data(i):
        return view(doc["accessors"][i]["bufferView"])
    groups = {k:[] for k in (-1,0,1)}
    for p in doc["meshes"][0]["primitives"]:
        pos = data(p["attributes"]["POSITION"])
        sides=[masks.get(pos[i:i+12],0) for i in range(0,len(pos),12)]
        indices={k:[] for k in groups}
        for tri in iter_unpack("<3H",data(p["indices"])):
            which={sides[i] for i in tri}
            assert not (0 in which and len(which)>1), (path,tri,which)
            side=0 if 0 in which else (-1 if sum(unpack_from("<f",pos,i*12)[0] for i in tri)<0 else 1)
            if side and all(unpack_from("<f",pos,i*12)[0]==0 for i in tri):
                normal=data(p["attributes"]["NORMAL"])
                side=-1 if unpack_from("<f",normal,tri[0]*12)[0]>0 else 1
            indices[side].extend(tri)
        for side, ids in indices.items():
            if ids:
                groups[side].append((p,ids))
    left,right=(sum(len(ids) for _,ids in groups[k]) for k in (-1,1))
    assert left and left==right, (path,left,right)
    print(path.stem, left//3, "triangles per leaf")
    for side, suffix in [(-1,"_left"),(1,"_right"),(0,"")]:
        out=json.loads(json.dumps(doc))
        blob=bytearray()
        pris=out["meshes"][0]["primitives"]=[]
        out["bufferViews"],out["accessors"]=[],[]
        def write(b,target=None):
            while len(blob)%4: blob.append(0)
            v=dict(buffer=0,byteLength=len(b),byteOffset=len(blob))
            if target: v["target"]=target
            out["bufferViews"].append(v)
            blob.extend(b)
            return len(out["bufferViews"])-1
        def accessor(i,b,n):
            a=doc["accessors"][i].copy()
            a.update(bufferView=write(b,34963 if a["type"]=="SCALAR" else 34962),count=n)
            if "min" in a:
                xyz=list(iter_unpack("<3f",b))
                a["min"],a["max"]=[[func(col) for col in zip(*xyz)] for func in (min,max)]
            out["accessors"].append(a)
            return len(out["accessors"])-1
        used=[]
        for p,ids in groups[side]:
            lookup={i:j for j,i in enumerate(dict.fromkeys(ids))}
            attrs={}
            for key,i in p["attributes"].items():
                buf=data(i)
                stride=8 if key=="TEXCOORD_0" else 12
                attrs[key]=accessor(i,b"".join(buf[j*stride:(j+1)*stride] for j in lookup),len(lookup))
            idx=accessor(p["indices"],pack("<%dH"%len(ids),*(lookup[i] for i in ids)),len(ids))
            used.append(p["material"])
            pris.append(dict(attributes=attrs,indices=idx,material=len(used)-1))
        out["materials"],out["textures"],out["images"]=[],[],[]
        for i in used:
            mat=json.loads(json.dumps(doc["materials"][i]))
            tex=mat["pbrMetallicRoughness"]["baseColorTexture"]
            old=doc["textures"][tex["index"]]
            img=doc["images"][old["source"]]
            tex["index"]=len(out["textures"])
            out["materials"].append(mat)
            out["textures"].append(dict(old,source=len(out["images"])))
            out["images"].append(dict(img,bufferView=write(view(img["bufferView"]))))
        while len(blob)%4: blob.append(0)
        out["asset"]["extras"]={"slidingDoors":True}
        out["buffers"]=[dict(byteLength=len(blob))]
        header=json.dumps(out,separators=(",",":")).encode()
        header+=b" "*(-len(header)%4)
        output=pack("<4sIII4s",b"glTF",2,28+len(header)+len(blob),len(header),b"JSON")+header+pack("<I4s",len(blob),b"BIN\0")+blob
        path.with_name(path.stem+suffix+".glb").write_bytes(output)


if __name__=="__main__":
    for path in sorted((ROOT/"compiled").glob("*_modules/*_pod_*.glb")):
        if not path.stem.endswith(("_left","_right")):
            split(path)
