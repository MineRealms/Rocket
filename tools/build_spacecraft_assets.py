"""Original curved spacecraft assets. Run with Python for JSON, or Blender for source/previews.

python tools/build_spacecraft_assets.py
blender --background --python tools/build_spacecraft_assets.py
Live Blender MCP: exec(compile(open(PATH).read(), PATH, 'exec'))
"""
from pathlib import Path
import json
import math
import struct
import zlib
import sys

ROOT = Path(__file__).resolve().parents[1]
ART = ROOT / "art/spacecraft"
OUT = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/spacecraft"
PALETTE = {
    "ivory": (.83, .85, .84, 1), "white": (.94, .95, .93, 1),
    "black": (.035, .045, .045, 1), "structure": (.13, .16, .17, 1),
    "metal": (.49, .55, .57, 1), "silver": (.66, .71, .72, 1),
    "heatshield": (.18, .12, .10, 1), "cabin": (.65, .70, .68, 1),
    "seat": (.15, .23, .25, 1), "panel": (.055, .085, .09, 1),
    "green": (.20, .87, .59, 1), "amber": (1, .60, .13, 1),
    "red": (.72, .13, .10, 1), "tower": (.56, .18, .13, 1),
    "concrete": (.35, .38, .37, 1), "cloth": (.91, .92, .85, 1),
    "orange": (.86, .28, .12, 1), "rope": (.67, .67, .58, 1),
    "panel_flight": (.06, .1, .1, 1), "panel_nav": (.06, .1, .1, 1), "panel_systems": (.06, .1, .1, 1),
    "glass": (.35, .65, .72, .23),
}
BOXES, PAD, POINTS, MESHES = [], [], [], []
SLA_PANELS = {}
CAPSULE_VALIDATION = {}


def mc(p, anchor=113):
    return [round(p[0], 5), round(p[2] - anchor, 5), round(-p[1], 5)]


def vec(p):
    return [round(p[0],5), round(p[2],5), round(-p[1],5)]


def box(name, part, lo, hi, material="ivory", pad=False):
    a, b = mc(lo, 0 if pad else 113), mc(hi, 0 if pad else 113)
    tile = list(PALETTE).index(material)
    item = dict(name=name, part=part, **{"from": [min(x, y) for x, y in zip(a, b)],
                "to": [max(x, y) for x, y in zip(a, b)]}, material=material,
                uv=[(tile % 8) / 8, (tile // 8) / 8, (tile % 8 + 1) / 8, (tile // 8 + 1) / 8])
    assert all(x < y for x, y in zip(item["from"], item["to"])), name
    (PAD if pad else BOXES).append(item)


def centered(name, part, c, size, mat="ivory", pad=False):
    box(name, part, [c[i] - size[i] / 2 for i in range(3)],
        [c[i] + size[i] / 2 for i in range(3)], mat, pad)


def point(name, part, p, direction=None, **extra):
    data = dict(name=name, part=part, position=mc(p), **extra)
    if direction is not None:
        data["direction"] = vec(direction)
    POINTS.append(data)


def surface(name, part, profile, mat, inner=False, cuts=False, center=(0, 0), segments=48,
            angle_start=0, angle_end=math.tau):
    positions, normals, uv, indices = [], [], [], []
    for j, ((r0, z0), (r1, z1)) in enumerate(zip(profile, profile[1:])):
        horizontal = abs(z1-z0) < .00001
        def gradient(index):
            lo, hi = max(0, index-1), min(len(profile)-1, index+1)
            return (profile[hi][0]-profile[lo][0]) / (profile[hi][1]-profile[lo][1]) if abs(profile[hi][1]-profile[lo][1]) > .00001 else 0
        for i in range(segments):
            a = angle_start + (angle_end-angle_start)*i/segments
            b = angle_start + (angle_end-angle_start)*(i+1)/segments
            mid = (a + b) / 2
            x, y = math.cos(mid) * (r0 + r1) / 2, math.sin(mid) * (r0 + r1) / 2
            if cuts:
                if z0 >= 112.6 and z1 <= 114.31 and (y > 2.4 or abs(x) > 3.1 and y > 0):
                    continue
                if z0 >= 111.2 and z1 <= 114.31 and x > 3.05 and -1.8 < y < .2:
                    continue
            coords = [(r0, z0, a), (r0, z0, b), (r1, z1, b), (r1, z1, a)]
            start = len(positions)
            for k, (r, z, t) in enumerate(coords):
                positions.append(mc((center[0] + r * math.cos(t), center[1] + r * math.sin(t), z)))
                sign = -1 if inner else 1
                slope = gradient(j if k < 2 else j+1)
                length = math.sqrt(1 + slope * slope)
                normals.append(vec((0, 0, -math.copysign(1, r1-r0))) if horizontal else vec((sign * math.cos(t) / length, sign * math.sin(t) / length, -sign * slope / length)))
                uv.append([round(i / segments if k in [0, 3] else (i + 1) / segments,5), round(j / max(1, len(profile)-1) if k < 2 else (j+1) / max(1, len(profile)-1),5)])
            quad = [start, start + 1, start + 2, start, start + 2, start + 3]
            if inner != (not horizontal and z1 < z0):
                quad = [quad[0], quad[2], quad[1], quad[3], quad[5], quad[4]]
            indices.extend(quad)
    MESHES.append(dict(name=name, part=part, material=mat, positions=positions, normals=normals, uv=uv, indices=indices))


def ring(name, part, z0, z1, radius, wall=.32, mat="ivory", step=1, cuts=False, caps=(True,True)):
    surface(name + "_outer", part, [(radius, z0), (radius, z1)], mat, cuts=cuts)
    surface(name + "_inner", part, [(max(.02, radius-wall), z0), (max(.02, radius-wall), z1)], mat, inner=True, cuts=cuts)
    if not cuts:
        if caps[1]:
            surface(name + "_top", part, [(radius, z1), (max(.02, radius-wall), z1)], mat)
        if caps[0]:
            surface(name + "_bottom", part, [(max(.02, radius-wall), z0), (radius, z0)], mat)


def frustum(name, part, z0, z1, r0, r1, mat="ivory", wall=.2, cuts=False):
    surface(name + "_outer", part, [(r0, z0), (r1, z1)], mat, cuts=cuts)
    surface(name + "_inner", part, [(max(.02, r0-wall), z0), (max(.02, r1-wall), z1)], mat, inner=True, cuts=cuts)


def flat_quad(name, part, vertices, normal, material):
    positions = [mc(p) for p in vertices]
    n = vec(normal)
    u = [positions[1][i]-positions[0][i] for i in range(3)]
    v = [positions[2][i]-positions[0][i] for i in range(3)]
    cross = [u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]]
    indices = [0,1,2,0,2,3] if sum(cross[i]*n[i] for i in range(3)) > 0 else [0,2,1,0,3,2]
    MESHES.append(dict(name=name,part=part,material=material,positions=positions,normals=[n]*4,
                       uv=[[0,0],[1,0],[1,1],[0,1]],indices=indices))


def sla_geometry():
    # Four continuous, solid-edged panels enclose the unchanged SPS bell up to the SM skin.
    z0, z1, r0, r1, wall = 95.15, 104.3, 5, 4.05, .22
    ring("SLA_lower_attachment_collar", "adapter", 94.9, 95.4, 5.08, .42, "structure")
    ring("SLA_lower_retaining_ring", "adapter", 95.25, 95.43, 5.13, .25, "metal")
    for i in range(4):
        part = f"adapter{i+1}"
        t = i*math.pi/2
        start, end = t-math.pi/4, t+math.pi/4
        args = dict(segments=16,angle_start=start,angle_end=end)
        surface(part+"_outer",part,[(r0,z0),(r1,z1)],"white",**args)
        surface(part+"_inner",part,[(r0-wall,z0),(r1-wall,z1)],"cabin",inner=True,**args)
        surface(part+"_top_edge",part,[(r1,z1),(r1-wall,z1)],"metal",**args)
        surface(part+"_bottom_edge",part,[(r0-wall,z0),(r0,z0)],"metal",**args)
        for edge, a in [("left",start),("right",end)]:
            vertices = [(r0*math.cos(a),r0*math.sin(a),z0),
                        (r1*math.cos(a),r1*math.sin(a),z1),
                        ((r1-wall)*math.cos(a),(r1-wall)*math.sin(a),z1),
                        ((r0-wall)*math.cos(a),(r0-wall)*math.sin(a),z0)]
            sign = -1 if edge == "left" else 1
            flat_quad(part+"_"+edge+"_edge",part,vertices,
                      (-sign*math.sin(a),sign*math.cos(a),0),"structure")
        hinge = (5.05*math.cos(t),5.05*math.sin(t),z0)
        axis = (-math.sin(t),math.cos(t),0)
        outward = (math.cos(t),math.sin(t),0)
        SLA_PANELS[part] = dict(pivot=mc(hinge),axis=vec(axis),open_degrees=65,
                                deploy_seconds=4,release_direction=vec(outward),
                                thickness=wall,blender_angle_degrees=i*90)
        point(part+"_hinge",part,hinge,axis,animation="outward",max_degrees=65,
              release_direction=vec(outward),deploy_seconds=4)
        centered(part+"_hinge_housing", "adapter", hinge, (.36,.36,.45), "metal")
    # This ring belongs to the SM and remains after the SLA panels are discarded.
    ring("SM_SLA_upper_interface", "sm", 104.17, 104.43, 4.13, .32, "metal")
    point("CSM_SLA_separation", "sm", (0,0,104.2),(0,0,1))


def engine(prefix, part, x, y, bottom, radius, height, kind):
    # Lathed Rao-inspired bell profile, continuous 64-sided surface and open exit.
    profile = [(radius * (.24 + .76 * (1 - t / 16) ** 1.55), bottom + height * t / 16) for t in range(17)]
    surface(prefix + "_bell", part, profile, "structure", center=(x, y),segments=32)
    surface(prefix + "_bell_inside", part, [(r - .09, z) for r, z in profile], "black", inner=True, center=(x, y),segments=32)
    # Separate silver lip and three structural cooling bands.
    before = len(MESHES)
    for i in [0, 4, 9]:
        r, z = profile[i]
        ring(prefix + "_cooling" + str(i), part, z, z + .09, r + .04, .08, "metal")
    for item in MESHES[before:]:
        for p in item["positions"]:
            p[0] += x
            p[2] -= y
    centered(prefix + "_chamber", part, (x, y, bottom + height + .3), (.6, .6, .6), "metal")
    point(prefix + "_exit", part, (x, y, bottom), (0, 0, -1), radius=radius * .85, engine=kind)
    point(prefix + "_gimbal", part, (x, y, bottom + height), (0, 0, -1), limit_degrees=6)


def rcs(prefix, part, x, y, z, small=False):
    s = .28 if small else .45
    centered(prefix + "_block", part, (x, y, z), (s * 2, s * 2, s * 2), "metal")
    # Four orthogonal jets per SM quad, three per CM quad.
    directions = [(1, 0, 0), (-1, 0, 0), (0, 1, 0)] if small else [(1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1)]
    for i, d in enumerate(directions):
        p = [x + d[0] * s * 1.6, y + d[1] * s * 1.6, z + d[2] * s * 1.6]
        dims = [s * .7] * 3
        dims[next(j for j in range(3) if d[j])] = s * 1.4
        centered(f"{prefix}_nozzle{i}", part, p, dims, "black")
        point(f"{prefix}_jet{i}", part, p, d, radius=s * .25, engine="cm_rcs" if small else "sm_rcs")


def flight_geometry():
    for part, z0, z1, radius in [("s1", 6, 40, 7), ("s2", 50, 72, 7), ("s3", 80, 94, 5)]:
        for i in range(math.ceil((z1 - z0) / 4)):
            a, b = z0 + 4 * i, min(z1, z0 + 4 * (i + 1))
            ring(f"{part}_tank{i}", part, a, b, radius, .35, "white" if i % 3 else "ivory",caps=(a==z0,b==z1))
        for z in [z0, z0 + 2, z1 - 1, z1 - .25]:
            ring(f"{part}_reinforcement{z}", part, z, z + .22, radius + .08, .25, "metal")
        for x in [-1, 1]:
            centered(f"{part}_feedline{x}", part, (x * (radius + .16), 0, (z0 + z1) / 2), (.28, .42, z1 - z0), "ivory")
        # Distinct black roll markings and vertical ribs.
        for side in [-1, 1]:
            centered(f"{part}_rollmark{side}", part, (side * (radius + .02), 0, z1 - 2.4), (.15, 3, 3.5), "black")
        for j in range(12):
            angle = j * math.tau / 12
            centered(f"{part}_rib{j}", part, ((radius + .05) * math.cos(angle), (radius + .05) * math.sin(angle), z0 + 1), (.16, .16, 2), "silver")
    for part, a, b, r in [("s1", 3, 6, 7), ("interstage12", 40, 46, 7), ("s2", 46, 50, 7)]:
        ring(part + "_skirt", part, a, b, r, .38, "black")
        for j in range(16):
            t = j * math.tau / 16
            centered(f"{part}_stringer{j}", part, ((r + .04) * math.cos(t), (r + .04) * math.sin(t), (a + b) / 2), (.22, .22, b - a), "ivory")
    frustum("interstage23", "interstage23", 72, 77, 7, 5, "ivory")
    for name,part,z,r in [("S1_INTER12_joint","interstage12",40,7),
                           ("INTER12_S2_joint","s2",46,7),
                           ("S2_INTER23_joint","interstage23",72,7),
                           ("INTER23_S3_joint","s3",77,5)]:
        ring(name,part,z-.12,z+.16,r+.1,.34,"metal")
    ring("s3_skirt", "s3", 77, 80, 5, .35, "structure")
    ring("instrument_ring", "iu", 94, 95, 5, .35, "black")
    sla_geometry()
    for i, (x, y) in enumerate([(0, 0), (-3.35, -3.35), (-3.35, 3.35), (3.35, -3.35), (3.35, 3.35)]):
        engine(f"S1_ENGINE_{i}", "s1", x, y, 0, 1.6, 3.4, "f1")
    for i, (x, y) in enumerate([(0, 0), (-3.1, -3.1), (-3.1, 3.1), (3.1, -3.1), (3.1, 3.1)]):
        engine(f"S2_ENGINE_{i}", "s2", x, y, 46.2, 1.25, 3, "j2")
    engine("S3_ENGINE", "s3", 0, 0, 77.1, 1.9, 3.5, "j2")
    for i in range(4):
        for j in range(5):
            # Axis-aligned stepped fins, always inside the design's 20-block tail envelope.
            if i % 2:
                centered(f"fin{i}_{j}", "s1", (0, (-1 if i == 1 else 1) * (7.2 + j * .5), 2 + j * .6), (.32, .55, 4 - j * .5), "ivory")
            else:
                centered(f"fin{i}_{j}", "s1", ((-1 if i == 0 else 1) * (7.2 + j * .5), 0, 2 + j * .6), (.55, .32, 4 - j * .5), "ivory")
    ring("sm_body", "sm", 104.2, 110, 4, .3, "silver", step=.8)
    engine("SPS", "sm", 0, 0, 102.05, 1.7, 2.2, "sps")
    for i in range(4):
        t = math.pi / 4 + i * math.pi / 2
        x, y = 3.1 * math.cos(t), 3.1 * math.sin(t)
        rcs(f"SM_RCS_Q{i + 1}", "sm", x * 1.42, y * 1.42, 107.5)
        centered(f"SM_radiator{i}", "sm", (x * 1.3, y * 1.3, 106.8), (.7, .7, 3.5), "ivory")
    centered("SM_antenna_support", "sm", (-4.4, 0, 105.2), (1.5, .2, .2), "metal")
    for x in [-5.2, -4.7]:
        centered("SM_antenna_element" + str(x), "sm", (x, 0, 105.2), (.16, 1.6, 1.2), "structure")
    point("SM_antenna_hinge", "sm", (-4, 0, 105.2), (0, 1, 0))
    for part, z in [("s1", 40), ("interstage12", 46), ("s2", 72), ("interstage23", 77), ("s3", 94), ("adapter", 104.2), ("sm", 110), ("les", 116)]:
        point(part + "_separation", part, (0, 0, z), (0, 0, -1))
    capsule()
    escape_recovery()


def pressure_hull():
    # Every aperture boundary participates in the same surface grid, avoiding
    # T-junctions, oversized cutouts and disconnected shoulder/roof radii.
    apertures = [(name, a-.18, a+.18, 112.72, 114.18, "cm", "glass")
                 for name,a in [("window_0",math.pi/2+.48),("window_1",math.pi/2),("window_2",math.pi/2-.48),
                                ("window_side-1",math.pi-.22),("window_side1",.22)]]
    apertures.append(("hatch", math.tau-.46, math.tau, 111.2, 114.1, "hatch", "ivory"))
    angles = sorted(set([math.tau*i/64 for i in range(65)] + [a for item in apertures for a in item[1:3]]))
    profile = [(0,110), (2.4,110.01), (3.2,110.04), (3.7,110.10), (3.95,110.25),
               (4,110.4), (3.9,111.2), (3.9-(114.55-111.2)*.1343,114.55), (1,115.9), (.85,116), (0,116)]
    zs = sorted(set([z for r,z in profile] + [z for item in apertures for z in item[3:5]]))
    def radius(z):
        for (r0,z0),(r1,z1) in zip(profile,profile[1:]):
            if z0 <= z <= z1 and z0 != z1:
                return r0+(r1-r0)*(z-z0)/(z1-z0)
        return .85
    batches = {}
    envelope = []
    def quad(label, part, mat, coords, inward=False, exterior=False):
        key = (label,part,mat)
        item = batches.setdefault(key, dict(name=label,part=part,material=mat,positions=[],normals=[],uv=[],indices=[]))
        p = [mc(c) for c in coords]
        for tri in [(0,1,2),(0,2,3)]:
            t = list(reversed(tri)) if inward else list(tri)
            v = [[p[t[j]][k]-p[t[0]][k] for k in range(3)] for j in [1,2]]
            n = [v[0][1]*v[1][2]-v[0][2]*v[1][1],v[0][2]*v[1][0]-v[0][0]*v[1][2],v[0][0]*v[1][1]-v[0][1]*v[1][0]]
            length = math.sqrt(sum(x*x for x in n))
            if length < 1e-10:
                continue
            start = len(item["positions"])
            item["positions"].extend(p[i] for i in t)
            for i in t:
                normal = [x/length for x in n]
                if label.endswith(("_outer","_inner")) and abs(normal[1]) < .9999:
                    radial=math.hypot(p[i][0],p[i][2])
                    if radial > .001:
                        sign=-1 if inward else 1
                        horizontal=math.sqrt(1-normal[1]*normal[1])
                        normal=[sign*horizontal*p[i][0]/radial,normal[1],sign*horizontal*p[i][2]/radial]
                item["normals"].append([round(x,6) for x in normal])
            item["uv"].extend([[0,0],[1,0],[1,1]])
            item["indices"].extend([start,start+1,start+2])
            if exterior:
                envelope.append([tuple(p[i]) for i in t])
    def coords(a,b,z0,z1,offset=0):
        return [(max(0,radius(z)-offset)*math.cos(t),max(0,radius(z)-offset)*math.sin(t),
                 z-offset*.2 if z>=115.9 else z+offset*.2 if z<=110.4 else z)
                for t,z in [(a,z0),(b,z0),(b,z1),(a,z1)]]
    for z0,z1 in zip(zs,zs[1:]):
        for a,b in zip(angles,angles[1:]):
            aperture = next((p for p in apertures if p[1] <= (a+b)/2 <= p[2] and p[3] <= (z0+z1)/2 <= p[4]), None)
            label,part,mat = (aperture[0],aperture[5],aperture[6]) if aperture else ("CM_pressure_shell","cm","heatshield" if z1<=110.4 else "silver")
            outer = coords(a,b,z0,z1)
            quad(label+"_outer",part,mat,outer,exterior=True)
            inner = coords(a,b,z0,z1,.20)
            if part == "hatch":
                # Bevel the moving leaf slightly inside the fixed jamb so its
                # perimeter has thickness without coincident closed faces.
                middle=math.tau-.23
                inner=[(math.hypot(x,y)*math.cos(middle+(math.atan2(y,x)%math.tau-middle)*.99),
                        math.hypot(x,y)*math.sin(middle+(math.atan2(y,x)%math.tau-middle)*.99),
                        112.65+(z-112.65)*.995) for x,y,z in inner]
            # A single glass pane closes the pressure boundary. Opaque regions
            # retain the habitable cavity and a separate inner skin.
            if mat != "glass":
                quad(label+"_inner",part,"cabin",inner,inward=True)
            if aperture:
                fixed_inner = coords(a,b,z0,z1,.20)
                for edge, at_boundary in [(0,abs(z0-aperture[3])<1e-8),(1,abs(b-aperture[2])<1e-8),
                                          (2,abs(z1-aperture[4])<1e-8),(3,abs(a-aperture[1])<1e-8)]:
                    if at_boundary:
                        j=(edge+1)%4
                        quad(label+"_reveal", "cm", "structure", [outer[edge],fixed_inner[edge],fixed_inner[j],outer[j]])
                        if part == "hatch":
                            quad("hatch_leaf_edge", "hatch", "ivory", [outer[edge],outer[j],inner[j],inner[edge]])
    for a,b in zip(angles,angles[1:]):
        rim=[(.85*math.cos(a),.85*math.sin(a),116),(.85*math.cos(b),.85*math.sin(b),116),(0,0,116),(0,0,116)]
        quad("CM_nose_cap","cm","ivory",rim,exterior=True)
        inner=[(.65*math.cos(a),.65*math.sin(a),115.96),(.65*math.cos(b),.65*math.sin(b),115.96),(0,0,115.96),(0,0,115.96)]
        quad("CM_nose_cap_inner","cm","cabin",inner,inward=True)
    MESHES.extend(batches.values())
    edges = {}
    for triangle in envelope:
        for a,b in zip(triangle,triangle[1:]+triangle[:1]):
            key=tuple(sorted((a,b)))
            edges[key]=edges.get(key,0)+1
    bad=sum(count!=2 for count in edges.values())
    CAPSULE_VALIDATION.update(method="Welded exterior triangle edges including closed hatch and five glass panes",triangles=len(envelope),edges=len(edges),open_or_nonmanifold_edges=bad,glass_panes=5)
    if bad:
        raise RuntimeError(f"Capsule exterior has {bad} unsealed edges")
    for name,a,b,z0,z1,part,mat in apertures[:5]:
        t=(a+b)/2
        point(name,"cm",(radius(113.5)*math.cos(t),radius(113.5)*math.sin(t),113.5),(math.cos(t),math.sin(t),0),opening=[1.3,1.46])


def capsule():
    pressure_hull()
    centered("cabin_floor", "cabin", (0, 0, 110.95), (5.4, 5.4, .2), "cabin")
    for i, x in enumerate([-1.55, 0, 1.55]):
        y = -1.35
        centered(f"seat{i}_cushion", "cabin", (x, y, 111.65), (1.15, 1.15, .25), "seat")
        centered(f"seat{i}_back", "cabin", (x, y - .52, 112.25), (1.15, .22, 1.4), "seat")
        centered(f"seat{i}_headrest", "cabin", (x, y - .48, 113.05), (.7, .3, .45), "seat")
        for side in [-1, 1]:
            centered(f"seat{i}_arm{side}", "cabin", (x + side * .61, y, 112.05), (.12, .95, .15), "metal")
            centered(f"seat{i}_harness{side}", "cabin", (x + side * .25, y - .37, 112.25), (.11, .09, 1.2), "amber")
            centered(f"seat{i}_leg{side}", "cabin", (x + side * .4, y, 111.27), (.14, .6, .5), "metal")
        point(f"seat_{i}", "cabin", (x, -.9, 111.83), (0, 1, 0))
        point(f"eye_{i}", "cabin", (x, -.9, 113.45), (0, 1, 0))
    # Three physical instrument surfaces below the window sightline.
    for i, x in enumerate([-1.55, 0, 1.55]):
        centered(f"panel_{i}_frame", "cabin", (x, 1.25, 112.55), (1.45, .24, 1.2), "cabin")
        centered(f"panel_{i}_display", "cabin", (x, 1.105, 112.7), (1.20, .035, .66), ["panel_flight","panel_nav","panel_systems"][i])
        BOXES[-1]["uv"] = [i/3,0,(i+1)/3,1]
        for j in range(4):
            centered(f"panel{i}_switch{j}", "cabin", (x - .47 + j * .3, 1.07, 112.16), (.09, .12, .13), "amber" if j == 3 else "metal")
        for j in range(3):
            centered(f"panel{i}_annunciator{j}", "cabin", (x - .43 + j * .36, 1.075, 113.12), (.18, .04, .07), "green" if j < 2 else "red")
        point(f"panel_{i}", "cabin", (x, 1.075, 112.7), (0, -1, 0),
              width=1.2, height=.66, u_axis=[1, 0, 0], v_axis=[0, 1, 0],
              controls=["attitude", "navigation", "systems"][i], texture="panel_labels.png")
    centered("DSKY_keypad", "cabin", (.7, .3, 111.98), (.64, .55, .12), "structure")
    for row in range(3):
        for col in range(3):
            centered(f"DSKY_key{row}_{col}", "cabin", (.49 + col * .2, .15 + row * .17, 112.06), (.13, .11, .045), "ivory")
    for x in [-.7, .7]:
        centered("controller" + str(x), "cabin", (x, -.2, 112.15), (.12, .12, .35), "black")
        centered("controller_grip" + str(x), "cabin", (x, -.2, 112.35), (.21, .16, .15), "red" if x < 0 else "metal")
    # Hatch is starboard, behind the instrument row. Width 1.5, clear height 2.8.
    centered("hatch_handle", "hatch", (3.48, -.85, 112.7), (.13, .65, .12), "amber")
    point("hatch_hinge", "hatch", (3.32, -1.65, 112.65), (0, 0, 1), max_degrees=105)
    point("hatch_interact", "hatch", (3.15, -.85, 112.65), (1, 0, 0))
    point("hatch_exit", "hatch", (4.7, -.85, 111.05), (1, 0, 0))
    point("cabin_entry", "cabin", (2.6, -.85, 111.05), (-1, 0, 0))
    for x in [-2.35, 2.35]:
        centered("rear_equipment" + str(x), "cabin", (x, -2.1, 112), (.6, .65, 1.65), "cabin")
        centered("oxygen_label" + str(x), "cabin", (x, -1.75, 112.2), (.4, .04, .3), "green")
        centered("cabin_grabrail" + str(x), "cabin", (x, .1, 113.8), (.09, 1.5, .09), "amber")
    for i in range(4):
        t = math.pi / 4 + i * math.pi / 2
        rcs(f"CM_RCS_Q{i + 1}", "cm", 2.8 * math.cos(t), 2.8 * math.sin(t), 114.8, True)
    point("CM_nose_jettison", "cm", (0, 0, 115.9), (0, 0, 1))


def escape_recovery():
    for x in [-.75, .75]:
        for y in [-.75, .75]:
            centered(f"LES_leg{x}_{y}", "les", (x, y, 119), (.19, .19, 6), "structure")
    for z in [116.3, 118, 120, 121.8]:
        for side in [-1, 1]:
            centered(f"LES_cross_x{z}_{side}", "les", (0, side * .75, z), (1.7, .18, .18), "ivory")
            centered(f"LES_cross_y{z}_{side}", "les", (side * .75, 0, z), (.18, 1.7, .18), "ivory")
    ring("LES_motor", "les", 122, 126.4, .85, .3, "ivory", step=.4)
    for i in range(4):
        t = i * math.pi / 2
        centered(f"LES_nozzle{i}", "les", (math.cos(t), math.sin(t), 122.1), (.45, .45, .6), "structure")
        point(f"LES_jet{i}", "les", (math.cos(t), math.sin(t), 121.8), (math.cos(t) * .3, math.sin(t) * .3, -.95), engine="les", radius=.2)
    surface("LES_ogive", "les", [(.85,126.4),(.8,126.8),(.62,127.2),(.38,127.6),(.01,128)], "ivory")
    for part, count, rad, height in [("chute_drogue", 2, 2.2, 124), ("chute_pilot", 3, 1.5, 131), ("chute_main", 3, 6, 141)]:
        for i in range(count):
            x = (i - (count - 1) / 2) * rad * 2.4
            y = 0 if part == "chute_main" else 4
            # Inflated domed canopy, separate from the runtime's reefing transform.
            profile = [(max(.01,rad*math.cos(j*math.pi/16)), height+rad*.45*math.sin(j*math.pi/16)) for j in range(9)]
            surface(f"{part}_{i}_canopy",part,profile,"cloth",center=(x,y))
            surface(f"{part}_{i}_lining",part,[(r,z-.035) for r,z in profile],"orange",inner=True,center=(x,y))
            for side in [-1, 1]:
                centered(f"{part}_{i}_line{side}", part, (x + side * rad * .5, y, height - 3), (.055, .055, 6), "rope")
            point(f"{part}_{i}_riser", part, (side * .5, 0, 115.5), (0, 0, 1), canopy=mc((x, y, height)), reefed_scale=.25)
    for x in [-3, 3]:
        centered("recovery_float" + str(x), "recovery", (x, 0, 110.7), (1.3, 4, 1.3), "orange")
    centered("recovery_beacon", "recovery", (0, 0, 117), (.3, .3, 1), "amber")
    point("recovery_lift", "recovery", (0, 0, 116), (0, 0, 1))


def ground_geometry():
    def p(name, part, c, size, mat):
        centered(name, part, c, size, mat, True)
    # A true central flame opening, with two long exhaust trenches.
    for x in [-22, 22]:
        p("platform_slab" + str(x), "platform", (x, 0, 4), (20, 56, 8), "concrete")
    for y in [-22, 22]:
        p("platform_cross" + str(y), "platform", (0, y, 4), (24, 12, 8), "concrete")
    for x in [-10, 10]:
        p("flame_trench_wall" + str(x), "platform", (x, 0, -3), (2, 56, 6), "heatshield")
    p("flame_trench_floor", "platform", (0, 0, -5.7), (18, 56, .6), "heatshield")
    for i in range(6):
        p(f"deflector{i}", "platform", (0, 3 * i - 7.5, -4.7 + i * .8), (17, 3, 1), "metal")
    # Tower center x=22. Crew arm runs to the starboard hatch at x=3.73.
    for x in [16, 28]:
        for y in [-6, 6]:
            p(f"tower_leg{x}_{y}", "tower", (x, y, 68), (.8, .8, 136), "tower")
    for k in range(18):
        z = k * 7.5
        for y in [-6, 6]:
            p(f"tower_cross{k}_{y}", "tower", (22, y, z + .3), (12.8, .5, .6), "tower")
            # Stair-step diagonal braces keep the entire game asset cuboid-based.
            for j in range(6):
                p(f"tower_brace{k}_{y}_{j}", "tower", (16 + j * 2 + 1, y, z + (j if k % 2 == 0 else 5 - j) * 1.1 + 1), (2.3, .32, .45), "tower")
        for x in [16, 28]:
            p(f"tower_depth{k}_{x}", "tower", (x, 0, z + .3), (.5, 12.6, .6), "tower")
        p(f"tower_landing{k}", "tower", (22, 0, z + .1), (11.6, 11.6, .18), "metal")
        for j in range(10):
            p(f"stairs{k}_{j}", "tower", (19 + j * .55, 3.8, z + j * .75), (.7, 1.4, .16), "metal")
    p("tower_top_crane", "tower", (17, 0, 135.3), (31, .9, .9), "tower")
    for i, z in enumerate([15, 31, 43, 59, 70, 84, 95, 105, 111.05], 1):
        end = 4.45 if i >= 8 else (7.7 if i < 6 else 5.5)
        length = 16 - end
        p(f"arm{i}_deck", f"arm{i}", ((end + 16) / 2, -.85, z), (length, 2, .25), "metal")
        for y in [-1.85, .15]:
            p(f"arm{i}_rail{y}", f"arm{i}", ((end + 16) / 2, y, z + 1.1), (length, .12, .12), "amber")
            for x in [end, (end + 16) / 2, 16]:
                p(f"arm{i}_post{x}_{y}", f"arm{i}", (x, y, z + .6), (.12, .12, 1.2), "metal")
        p(f"arm{i}_hinge", f"arm{i}", (16, -.85, z + .4), (.7, .7, 1.4), "structure")
    for y in [-2, .3]:
        p("white_room_wall" + str(y), "arm9", (5.5, y, 112.55), (2.8, .12, 3), "white")
    p("white_room_roof", "arm9", (5.5, -.85, 114.15), (2.8, 2.5, .18), "white")
    p("elevator_floor", "elevator", (22, -2, 111.05), (3, 3, .22), "amber")
    p("elevator_roof", "elevator", (22, -2, 114.05), (3, 3, .18), "metal")
    for x in [20.5, 23.5]:
        p("elevator_side" + str(x), "elevator", (x, -2, 112.55), (.12, 3, 3), "structure")
        p("elevator_guide" + str(x), "tower", (x, -3.7, 66), (.14, .14, 132), "silver")
    for i, (x, y) in enumerate([(-6, -6), (-6, 6), (6, -6), (6, 6)]):
        p(f"clamp{i}_base", "clamps", (x, y, 7.8), (2.4, 2.4, 1.2), "structure")
        p(f"clamp{i}_jaw", "clamps", (x, y, 8.8), (1, 1, 1.5), "amber")
    for i, y in enumerate([-12, 0, 12]):
        p(f"service_mast{i}", "platform", (-11, y, 10), (1.3, 1.3, 5), "metal")
    for x in [-29, 29]:
        p("deluge_main" + str(x), "platform", (x, 0, 8.3), (.45, 52, .45), "silver")
        for y in range(-24, 25, 8):
            p(f"deluge_outlet{x}_{y}", "platform", (x - math.copysign(.7, x), y, 8.4), (1.4, .22, .22), "silver")
    p("ground_control_pedestal", "platform", (-24, -24, 9), (3, 1.5, 2), "structure")
    for i, mat in enumerate(["red", "amber", "green"]):
        p(f"ground_status_{mat}", "platform", (-25 + i, -24.8, 9.5), (.35, .12, .35), mat)


def png(path, width, height, pixels):
    def chunk(t, data):
        return struct.pack(">I", len(data)) + t + data + struct.pack(">I", zlib.crc32(t + data) & 0xffffffff)
    rows = b"".join(b"\0" + bytes(pixels[y * width * 4:(y + 1) * width * 4]) for y in range(height))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def textures():
    pixels = bytearray(256 * 256 * 4)
    for tile, (name, color) in enumerate(PALETTE.items()):
        ox, oy = tile % 8 * 32, tile // 8 * 32
        for y in range(32):
            for x in range(32):
                shade = -.09 if x in [0, 31] or y in [0, 31] else (.035 if (x // 8 + y // 8) % 2 else 0)
                if x in [3, 28] and y in [3, 28]:
                    shade = -.19
                rgba = [max(0, min(255, round((c + shade) * 255))) for c in color[:3]] + [255]
                i = ((oy + y) * 256 + ox + x) * 4
                pixels[i:i + 4] = bytes(rgba)
    png(OUT / "voxel_atlas.png", 256, 256, pixels)
    # Instrument artwork is deliberately static: runtime supplies all numeric data.
    width = 1536
    pixels = bytearray([14, 22, 24, 255] * (width * 256))
    for y in range(256):
        for x in range(width):
            if x % 512 in [4, 507] or y in [4, 45, 210, 251]:
                i = (y * width + x) * 4
                pixels[i:i + 4] = bytes([91, 109, 106, 255])
    # Fine grid and tick marks for three separately addressable instrument regions.
    for center in [256, 768, 1280]:
        for y in range(65, 190, 12):
            for x in range(center - 54, center + 55):
                if abs(x - center) < 2 or abs(y - 125) < 2 or abs(x - center) > 45:
                    i = (y * width + x) * 4
                    pixels[i:i + 4] = bytes([67, 131, 109, 255])
    font = {
        'A':['01110','10001','10001','11111','10001','10001','10001'],
        'B':['11110','10001','10001','11110','10001','10001','11110'],
        'C':['01111','10000','10000','10000','10000','10000','01111'],
        'E':['11111','10000','10000','11110','10000','10000','11111'],
        'F':['11111','10000','10000','11110','10000','10000','10000'],
        'G':['01111','10000','10000','10111','10001','10001','01110'],
        'H':['10001','10001','10001','11111','10001','10001','10001'],
        'I':['111','010','010','010','010','010','111'],
        'L':['10000','10000','10000','10000','10000','10000','11111'],
        'M':['10001','11011','10101','10101','10001','10001','10001'],
        'N':['10001','11001','10101','10011','10001','10001','10001'],
        'O':['01110','10001','10001','10001','10001','10001','01110'],
        'P':['11110','10001','10001','11110','10000','10000','10000'],
        'R':['11110','10001','10001','11110','10100','10010','10001'],
        'S':['01111','10000','10000','01110','00001','00001','11110'],
        'T':['11111','00100','00100','00100','00100','00100','00100'],
        'V':['10001','10001','10001','10001','10001','01010','00100'],
        'W':['10001','10001','10001','10101','10101','11011','10001'],
        'X':['10001','10001','01010','00100','01010','10001','10001'],
        'Y':['10001','10001','01010','00100','00100','00100','00100'],
    }
    def text(label, x0, y0, scale=2):
        for letter in label:
            glyph = font.get(letter,['000']*7)
            for row,line in enumerate(glyph):
                for col,value in enumerate(line):
                    if value == '1':
                        for dy in range(scale):
                            for dx in range(scale):
                                i=((y0+row*scale+dy)*width+x0+col*scale+dx)*4
                                pixels[i:i+4]=bytes([147,216,187,255])
            x0+=(len(glyph[0])+1)*scale
    for index,label in enumerate(['FLIGHT','NAV','SYSTEMS']):
        text(label,index*512+20,15,3)
        text(['ALT   VEL','ORBIT   RCS','PWR   OXY'][index],index*512+20,225,2)
    png(OUT / "panel_labels.png", width, 256, pixels)


def document(boxes, ground=False):
    return dict(schema_version=1, name="Asterion Launch Complex" if ground else "Asterion 128",
                units="blocks", coordinates="Minecraft local X,Y,Z; Blender X,Z,-Y",
                anchor_blender=[0, 0, 0 if ground else 113],
                materials={k: dict(color=list(v), **({"texture":"immersiveastra:spacecraft/panel_labels.png"} if k.startswith("panel_") else {})) for k, v in PALETTE.items()},
                texture="immersiveastra:spacecraft/voxel_atlas.png", boxes=boxes,
                meshes=[] if ground else MESHES)


def export():
    ART.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    flight_geometry()
    ground_geometry()
    ship, pad = document(BOXES), document(PAD, True)
    ship.update(hardpoints=POINTS, default_hidden=["chute_drogue", "chute_pilot", "chute_main", "recovery"],
                dimensions=dict(height=128, base_diameter=14, command_module_diameter=8),
                cabin=dict(bounds=[[-2.7, -1.9, -2.7], [2.7, 1.3, 2.7]], floor_y=-1.95,
                           eye=[0, .45, .9], seat=[0, -1.17, .9], hatch_side="+X",
                           exit=[4.7, -1.95, .85], safe_corridor=[[-2.7, -1.9, -.7], [2.7, .4, .4]]),
                animations=dict(hatch=dict(pivot=[3.32, -.35, 1.65], axis=[0, 1, 0], open_degrees=-105),
                                adapter=dict(petals=4,panel_parts=list(SLA_PANELS),lower_collar_part="adapter",
                                             sequence=["s3_cutoff","ullage_coast","panels_open","panels_release","csm_separate"]),
                                **SLA_PANELS,
                                parachutes=dict(reefed_scale=.25, main_count=3, drogue_count=2, pilot_count=3)))
    pad.update(dimensions=dict(platform=[64, 8, 56], tower_height=136),
               rocket_offset=[0, 8.1, 0], crew_walkway=dict(deck_y=119.15, hatch_side="+X"),
               animations={f"arm{i}": dict(pivot=[16, z, .85], axis=[0, 1, 0], open_degrees=-85)
                           for i, z in enumerate([15, 31, 43, 59, 70, 84, 95, 105, 111.05], 1)})
    # Ground equipment is authored at deck coordinates. Shift all equipment above the platform
    # by rocket_offset for a physically aligned assembly; tower height remains 136.
    for item in PAD:
        if item["part"].startswith("arm") or item["part"] == "elevator":
            item["from"][1] += 8.1
            item["to"][1] += 8.1
    for data in pad["animations"].values():
        data["pivot"][1] += 8.1
    for name, data in [("saturn.json", ship), ("launch_pad.json", pad)]:
        (OUT / name).write_text(json.dumps(data, separators=(',',':')) + "\n", encoding="utf-8")
    textures()
    (ART / "capsule_enclosure_validation.json").write_text(json.dumps(CAPSULE_VALIDATION,indent=2)+"\n",encoding="utf-8")
    (ART / "asset_manifest.json").write_text(json.dumps(dict(rocket_boxes=len(BOXES), rocket_meshes=len(MESHES), triangles=sum(len(m['indices'])//3 for m in MESHES), pad_boxes=len(PAD), hardpoints=POINTS, sla_panels=SLA_PANELS,
        coordinate_transform="Blender (x,y,z) -> Minecraft (x,z-113,-y); pad anchor z=0",
        assets=["saturn.json", "launch_pad.json", "voxel_atlas.png", "panel_labels.png"],
        regeneration="python tools/build_spacecraft_assets.py; run the same file in Blender bpy for source scene and previews",
        runtime_verification="Pending Minecraft camera, material, animation and collision validation"), indent=2) + "\n", encoding="utf-8")
    print(json.dumps(dict(rocket_boxes=len(BOXES), rocket_meshes=len(MESHES), pad_boxes=len(PAD), hardpoints=len(POINTS))))
    return ship, pad


def blender_source(ship, pad):
    import bpy
    from mathutils import Vector, Quaternion
    name = "ROCKET_MASTER"
    old = bpy.data.scenes.get(name)
    if old and old.get("rocket_generator"):
        for obj in list(old.objects):
            bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.scenes.remove(old)
    elif old:
        name = "ROCKET_MASTER_GENERATED"
    scene = bpy.data.scenes.new(name)
    scene["rocket_generator"] = True
    if bpy.context.window:
        bpy.context.window.scene = scene
    def save_source():
        versions = bpy.context.preferences.filepaths.save_version
        bpy.context.preferences.filepaths.save_version = 0
        try:
            source = sys.argv[sys.argv.index("--source-output")+1] if "--source-output" in sys.argv else "asterion_spacecraft_sealed.blend"
            bpy.ops.wm.save_as_mainfile(filepath=str(ART / source))
        finally:
            bpy.context.preferences.filepaths.save_version = versions
    # Save before construction so this named file owns the work from the first edit.
    save_source()
    flight = bpy.data.collections.new("FLIGHT")
    ground = bpy.data.collections.new("GROUND")
    review = bpy.data.collections.new("REVIEW")
    hp = bpy.data.collections.new("HARDPOINTS")
    for c in [flight, ground, review, hp]:
        scene.collection.children.link(c)
    materials, curved_materials = {}, {}
    atlas = bpy.data.images.load(str(OUT / "voxel_atlas.png"), check_existing=True)
    atlas.reload()
    atlas.pack()
    instruments = bpy.data.images.load(str(OUT / "panel_labels.png"), check_existing=True)
    instruments.reload()
    instruments.pack()
    for key, color in PALETTE.items():
        mat = bpy.data.materials.new("ROCKET_" + key)
        mat.diffuse_color = color
        mat.use_nodes = True
        node = next(n for n in mat.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
        node.inputs["Base Color"].default_value = color
        node.inputs["Roughness"].default_value = .64 if key not in ["metal", "silver"] else .4
        node.inputs["Metallic"].default_value = .65 if key in ["metal", "silver"] else .05
        node.inputs["Alpha"].default_value = color[3]
        tex = mat.node_tree.nodes.new("ShaderNodeTexImage")
        tex.image = instruments if key.startswith("panel_") else atlas
        tex.interpolation = "Closest"
        mat.node_tree.links.new(tex.outputs["Color"], node.inputs["Base Color"])
        if key.startswith("panel_"):
            mat.node_tree.links.new(tex.outputs["Color"], node.inputs["Emission Color"])
            node.inputs["Emission Strength"].default_value = .45
        if key in ["green", "amber"]:
            node.inputs["Emission Color"].default_value = color
            node.inputs["Emission Strength"].default_value = .35
        materials[key] = mat
        curved = mat.copy()
        curved.name = "ROCKET_CURVED_" + key
        curved_node = next(n for n in curved.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
        for link in list(curved.node_tree.links):
            if link.to_socket == curved_node.inputs["Base Color"]:
                curved.node_tree.links.remove(link)
        curved_materials[key] = curved
    corners = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (0, 0, 1), (1, 0, 1), (1, 1, 1), (0, 1, 1)]
    faces = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]
    groups = {}
    def group(parent, part):
        key = (parent.name, part)
        if key not in groups:
            collection = bpy.data.collections.new(part.upper())
            parent.children.link(collection)
            pivot = bpy.data.objects.new(part.upper() + "_PIVOT", None)
            collection.objects.link(pivot)
            pivot["part_id"] = part
            groups[key] = (collection, pivot)
        return groups[key]
    for data, parent, offset in [(ship, flight, 8.1), (pad, ground, 0)]:
        for item in data["boxes"]:
            part = item["part"]
            collection, pivot = group(parent, part)
            a, b = item["from"], item["to"]
            # Reconstruct Blender design coordinates, placing the rocket on the deck.
            lo = (a[0], -b[2], a[1] + (113 if parent == flight else 0) + offset)
            hi = (b[0], -a[2], b[1] + (113 if parent == flight else 0) + offset)
            verts = [tuple(lo[j] + (hi[j] - lo[j]) * v[j] for j in range(3)) for v in corners]
            mesh = bpy.data.meshes.new(item["name"])
            mesh.from_pydata(verts, [], faces)
            mesh.materials.append(materials[item["material"]])
            uv = mesh.uv_layers.new(name="atlas")
            u0, v0, u1, v1 = item["uv"]
            for polygon in mesh.polygons:
                for li, coords in zip(polygon.loop_indices, [(u0, 1-v1), (u1, 1-v1), (u1, 1-v0), (u0, 1-v0)]):
                    uv.data[li].uv = coords
            obj = bpy.data.objects.new(item["name"], mesh)
            collection.objects.link(obj)
            obj.parent = pivot
            obj["part_id"] = part
            if part in ship["default_hidden"] and parent == flight:
                obj.hide_render = True
                obj.hide_set(True)
        for item in data.get("meshes", []):
            part = item["part"]
            collection, pivot = group(parent, part)
            verts = [(p[0], -p[2], p[1]+(113 if parent == flight else 0)+offset) for p in item["positions"]]
            triangles = [item["indices"][i:i+3] for i in range(0,len(item["indices"]),3)]
            mesh = bpy.data.meshes.new(item["name"])
            mesh.from_pydata(verts, [], triangles)
            mesh.materials.append(curved_materials[item["material"]])
            for poly in mesh.polygons:
                poly.use_smooth = True
            mesh.normals_split_custom_set_from_vertices([(n[0],-n[2],n[1]) for n in item["normals"]])
            uv = mesh.uv_layers.new(name="surface")
            for loop in mesh.loops:
                uv.data[loop.index].uv = item["uv"][loop.vertex_index]
            obj = bpy.data.objects.new(item["name"], mesh)
            collection.objects.link(obj)
            obj.parent = pivot
            obj["part_id"] = part
            if part in ship["default_hidden"] and parent == flight:
                obj.hide_render = True
                obj.hide_set(True)
    # Functional origins and a short review timeline; runtime uses the JSON hardpoints.
    stage_z = dict(s1=40, interstage12=46, s2=72, interstage23=77, s3=94, iu=94,
                   adapter=95, sm=110, cm=113, cabin=113, les=116, hatch=112.65)
    exploded_x = dict(s1=-30, interstage12=-25, s2=-17, interstage23=-10, s3=-3,
                      iu=-3, adapter=9, sm=21, cm=34, cabin=34, hatch=34, les=48)
    for (parent_name, part), (collection, pivot) in groups.items():
        children = [o for o in collection.objects if o.parent == pivot]
        world_matrices = [(o,o.matrix_world.copy()) for o in children]
        if parent_name == flight.name:
            if part in SLA_PANELS:
                p = SLA_PANELS[part]["pivot"]
                pivot.location = (p[0],-p[2],p[1]+121.1)
            else:
                pivot.location = (3.32,-1.65,120.75) if part == "hatch" else (0,0,stage_z.get(part,113)+8.1)
        elif part.startswith("arm"):
            p = pad["animations"][part]["pivot"]
            pivot.location = (p[0],-p[2],p[1])
        bpy.context.view_layer.update()
        for obj, matrix in world_matrices:
            obj.matrix_world = matrix
        pivot.keyframe_insert(data_path="location", frame=1)
        pivot.keyframe_insert(data_path="location", frame=100)
        pivot.keyframe_insert(data_path="rotation_euler", frame=1)
        if part in SLA_PANELS:
            animation = SLA_PANELS[part]
            axis = animation["axis"]
            pivot.rotation_mode = "QUATERNION"
            pivot.rotation_quaternion = Quaternion()
            pivot.keyframe_insert(data_path="rotation_quaternion",frame=1)
            pivot.rotation_quaternion = Quaternion(Vector((axis[0],-axis[2],axis[1])),math.radians(animation["open_degrees"]))
            pivot.keyframe_insert(data_path="rotation_quaternion",frame=97)
            outward = animation["release_direction"]
            pivot.location += Vector((9+outward[0]*5,-outward[2]*5,outward[1]*5))
            pivot.keyframe_insert(data_path="location",frame=180)
            pivot["runtime_animation"] = json.dumps(animation)
        elif part.startswith("arm"):
            pivot.rotation_euler.z = math.radians(-85)
            pivot.keyframe_insert(data_path="rotation_euler", frame=80)
            pivot.rotation_euler.z = 0
        elif parent_name == flight.name and part in exploded_x:
            pivot.location.x += exploded_x[part]
            pivot.keyframe_insert(data_path="location", frame=180)
            pivot.location.x -= exploded_x[part]
        if part == "hatch":
            pivot.rotation_euler.z = math.radians(-105)
            pivot.keyframe_insert(data_path="rotation_euler", frame=80)
            pivot.rotation_euler.z = 0
    scene.frame_end = 180
    scene.frame_set(1)
    for data in POINTS:
        p = data["position"]
        obj = bpy.data.objects.new(data["name"], None)
        hp.objects.link(obj)
        obj.location = (p[0], -p[2], p[1] + 121.1)
        obj.empty_display_size = .25
        obj["metadata"] = json.dumps(data)
    # Actual local collision volumes are exported separately from the visual shell.
    collision = bpy.data.collections.new("COLLISION")
    scene.collection.children.link(collision)
    for n, a, b in [("cabin_walkable", (-2.7, -2.7, 111.05), (2.7, 2.7, 114.3)),
                    ("hatch_clearance", (3.2, -1.6, 111.2), (5.6, 0, 114.1))]:
        obj = bpy.data.objects.new(n, None)
        collision.objects.link(obj)
        obj.empty_display_size = 1
        obj["bounds_blender"] = json.dumps([a, b])
    world = bpy.data.worlds.new("ROCKET_REVIEW_WORLD")
    scene.world = world
    world.use_nodes = True
    bg = next(n for n in world.node_tree.nodes if n.type == "BACKGROUND")
    bg.inputs["Color"].default_value = (.10, .14, .17, 1)
    bg.inputs["Strength"].default_value = .55
    def light(n, p, power, size):
        d = bpy.data.lights.new(n, type="AREA")
        d.energy, d.shape, d.size = power, "DISK", size
        o = bpy.data.objects.new(n, d)
        review.objects.link(o)
        o.location = p
        o.rotation_euler = (Vector((0, 0, 70)) - o.location).to_track_quat("-Z", "Y").to_euler()
    light("key", (50, 30, 130), 300000, 70)
    light("fill", (-40, -40, 100), 200000, 60)
    light("engine_review_fill", (0, 0, -12), 35000, 14)
    sun = bpy.data.lights.new("ROCKET_sun", "SUN")
    sun.energy = 2
    sunobj = bpy.data.objects.new("ROCKET_sun", sun)
    review.objects.link(sunobj)
    sunobj.rotation_euler = (.5, -.4, -.4)
    lamp = bpy.data.lights.new("cabin_lamp", "POINT")
    lamp.energy, lamp.shadow_soft_size = 100, .4
    obj = bpy.data.objects.new("cabin_lamp", lamp)
    review.objects.link(obj)
    obj.location = (0, 0, 122.1)
    cameras = {}
    def camera(n, pos, target, ortho=None):
        d = bpy.data.cameras.new(n)
        o = bpy.data.objects.new(n, d)
        review.objects.link(o)
        o.location = pos
        o.rotation_euler = (Vector(target) - o.location).to_track_quat("-Z", "Y").to_euler()
        if ortho:
            d.type, d.ortho_scale = "ORTHO", ortho
        else:
            d.lens = 20
        d.clip_start, d.clip_end = .03, 1500
        cameras[n] = o
        return o
    camera("assembly", (190, 250, 155), (4, 0, 70), 170)
    camera("front", (0, 270, 70), (0, 0, 70), 158)
    camera("engine_cluster", (18, 24, -10), (0, 0, 11), 28)
    camera("cabin_eye", (0, -.9, 121.55), (0, 3, 121.5))
    cameras["cabin_eye"].data.lens = 16
    camera("cabin_overview", (0, -2.8, 122.2), (0, 1, 120.8))
    camera("hatch_walkway", (8.5, -7, 122.4), (3.5, 0, 120.7))
    camera("exploded", (180, 230, 135), (2, 0, 70), 176)
    camera("sla_closed", (32, 40, 124), (0, 0, 112), 34)
    camera("sla_open", (32, 40, 124), (0, 0, 112), 34)
    camera("sla_exploded", (95, 110, 145), (17, 0, 114), 75)
    camera("interstage12_closed", (24, 30, 58), (0, 0, 54), 20)
    camera("interstage23_closed", (24, 30, 89), (0, 0, 84), 21)
    camera("capsule_front", (0,19,125), (0,0,121), 12)
    camera("capsule_starboard", (18,-9,125), (0,0,121), 12)
    camera("capsule_rear", (-15,-16,127), (0,0,121), 12)
    camera("capsule_hatch_open", (18,-9,125), (0,0,121), 12)
    scene.camera = cameras["assembly"]
    scene.render.resolution_x, scene.render.resolution_y = 1200, 1200
    scene.render.resolution_percentage = 100
    try:
        scene.render.engine = "CYCLES"
        scene.cycles.samples = 24
        scene.cycles.use_denoising = True
    except (TypeError, AttributeError):
        pass
    scene.render.image_settings.file_format = "PNG"
    scene.view_settings.view_transform = "AgX"
    scene["asset_metadata"] = json.dumps(ship["cabin"])
    scene["gameplay_validation"] = "Minecraft runtime unverified"
    checks = []
    for label,z,allowed in [
        ("SLA_lower",95.3,["adapter",*SLA_PANELS]),
        ("SLA_middle",99,list(SLA_PANELS)),
        ("SPS_enclosure",102.2,list(SLA_PANELS)),
        ("SLA_SM_joint",104.25,["sm",*SLA_PANELS]),
        ("INTER12",43,["interstage12"]),("S2_nozzles",47.5,["s2"]),
        ("INTER23",75,["interstage23"]),("S3_nozzle",78.3,["s3"])]:
        count = 0
        for i in range(16):
            a = math.tau*(i+.25)/16
            hit = scene.ray_cast(bpy.context.evaluated_depsgraph_get(),
                                 Vector((8*math.cos(a),8*math.sin(a),z+8.1)),
                                 Vector((-math.cos(a),-math.sin(a),0)),distance=8)
            count += int(hit[0] and hit[4].get("part_id") in allowed)
        checks.append(dict(section=label,enclosed_rays=count,total=16))
    scene.frame_set(97)
    bpy.context.view_layer.update()
    hit = scene.ray_cast(bpy.context.evaluated_depsgraph_get(),Vector((8,0,110.3)),Vector((-1,0,0)),distance=8)
    visible_sps = hit[4].name if hit[0] else None
    scene.frame_set(1)
    (ART / "enclosure_validation.json").write_text(json.dumps(dict(
        method="Blender scene ray casts, 16 azimuths per closed section",
        closed_checks=checks,opened_sps_first_hit=visible_sps,
        cabin_and_engine_coordinates="Unchanged from previous asset version",
        runtime_verification="Minecraft mission timing remains runtime-owned"),indent=2)+"\n",encoding="utf-8")
    if any(check["enclosed_rays"] != check["total"] for check in checks) or visible_sps != "SPS_bell":
        raise RuntimeError("SLA/interstage enclosure verification failed")
    for area in (bpy.context.screen.areas if bpy.context.screen else []):
        if area.type == "VIEW_3D":
            area.spaces.active.clip_end = 2000
            area.spaces.active.region_3d.view_distance = 220
            area.spaces.active.region_3d.view_location = (4, 0, 70)
    save_source()
    if "--render-previews" in sys.argv:
        selected = sys.argv[sys.argv.index("--preview-cameras")+1].split(",") if "--preview-cameras" in sys.argv else list(cameras)
        for name in selected:
            scene.frame_set(80 if name == "capsule_hatch_open" else 97 if name == "sla_open" else 180 if name in ["exploded","sla_exploded"] else 1)
            scene.camera = cameras[name]
            ground.hide_render = name.startswith("capsule_") or name in ["engine_cluster", "exploded","sla_closed","sla_open","sla_exploded",
                                          "interstage12_closed","interstage23_closed"]
            scene.render.filepath = str(ART / (name+".png"))
            bpy.ops.render.render(write_still=True)
        scene.frame_set(1)
        ground.hide_render = False
        scene.camera = cameras["assembly"]
        save_source()
    print("Saved ROCKET_MASTER source with unrelated scenes preserved")


if __name__ == "__main__":
    assets = export()
    try:
        import bpy
    except ImportError:
        print("JSON and textures generated. Execute this script in Blender for .blend and previews.")
    else:
        blender_source(*assets)
