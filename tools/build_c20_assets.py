"""Author the HV C-20, LP-2 and modular lunar hardware.

Run Blender --background --factory-startup --python tools/build_c20_assets.py -- --render.
The legacy geometry helpers are imported into a private module; existing assets are untouched.
"""
from collections import Counter
from pathlib import Path
import importlib.util
import json
import math
import sys

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'forge/src/main/resources'
spec = importlib.util.spec_from_file_location('c20_geometry', ROOT/'tools/build_p01_assets.py')
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)
box, beam, square, tube, mesh = g.box, g.beam, g.square, g.tube, g.mesh
ORIGINS = {
    'c20_stage1': (0,0,0), 'c20_stage2': (0,0,25.22),
    'c20_service': (0,0,38.02), 'c20_capsule': (0,0,43.02),
    'c20_hatch': (2.30,.675,43.45), 'c20_docking': (0,0,47.65),
    'c20_escape': (0,0,48.05), 'c20_parachute': (0,0,51),
    'lp2_base': (0,0,0), 'lp2_tower': (9,0,5),
    'lp2_elevator': (9,0,5), 'lp2_walkway': (9,0,48.65),
    'lp2_gate_front': (9,0,5), 'lp2_gate_side': (9,0,5),
    'lp2_umbilical': (9,2.2,25),
    'lunar_transfer': (0,0,0), 'lunar_descent': (0,0,0),
    'lunar_ascent': (0,0,3.32), 'lunar_hatch': (2.10,.675,5.0),
    'lunar_docking': (0,0,9.20), 'lunar_dock_cover': (0,0,9.20),
    'c20_return_cover': (0,0,47.65), 's0_lunar_berth': (0,0,0),
    's0_solar': (0,0,0), 's0_radiator': (0,0,0), 's0_docking': (0,0,0),
}
HIDDEN = {'c20_parachute'}
FAMILIES = {'medium': ('c20_', 'lp2_'), 'lunar': ('lunar_', 's0_')}
HARDPOINTS = {
    'c20': {'stage1_engine_exit': [0,0,0], 'stage2_engine_exit': [0,25.22,0],
        'service_engine_exit': [0,38.02,0], 'seat': [0,44.10,-.40],
        'eye': [0,45.60,-.40], 'passenger_seat': [-1.30,44.10,-.40],
        'passenger_eye': [-1.30,45.60,-.40], 'cabin_floor': [0,43.35,0],
        'hatch_inside': [1.7,43.50,0], 'hatch_outside': [3.1,43.50,0],
        'hatch_center': [2.30,44.65,0], 'dock': [0,48.05,0],
        'dock_direction': [0,1,0], 'parachute_attach': [0,47.4,0],
        'fuel_port': [3.64,8.1,-2.2], 'oxygen_port': [3.64,19.1,-2.2]},
    'lp2': {'rocket_foot': [0,5.3,0], 'elevator_bottom': [9,5,0],
        'elevator_top': [9,48.65,0], 'elevator_travel': [0,43.65,0],
        'boarding_floor': [4.5,48.85,0], 'crew_exit': [3.1,48.8,0],
        'elevator_floor_bottom': [9,5.2,0], 'elevator_floor_top': [9,48.85,0],
        'elevator_lower_call': [10.55,6.50,-2.20],
        'elevator_upper_call': [7.05,50.15,-1.07],
        'elevator_cabin_control': [10.28,6.65,-.70],
        'elevator_lower_entry': [9,5.2,-1.4],
        'elevator_upper_exit': [7.6,48.85,0]},
    'lunar': {'transfer_engine_exit': [0,0,0], 'transfer_dock': [0,8.0,0],
        'descent_engine_exit': [0,.2,0], 'ascent_engine_exit': [0,3.32,0],
        'ascent_floor': [0,5,0], 'seat': [0,5.75,-.35], 'eye': [0,7.25,-.35],
        'hatch_inside': [1.55,5.05,0], 'hatch_outside': [2.85,5.05,0],
        'dock': [0,9.66,0], 'dock_direction': [0,1,0]},
}


def translated_new(part, start, offset):
    for p in g.PARTS[part][start:]:
        p['verts'] = [tuple(v[i]+offset[i] for i in range(3)) for v in p['verts']]


def engine(part, name, base, radius, height):
    first = len(g.PARTS.get(part, []))
    tube(part, name+'_double_wall_bell', [(0,radius),(.45*height,.73*radius),(height,.25*radius)],
         inner=[(0,radius-.085),(.45*height,.73*radius-.065),(height-.04,.18*radius)], segments=20)
    tube(part, name+'_closed_chamber', [(height,.28*radius),(height+.5,.34*radius)], 'carbon',16)
    for sign in (-1,1):
        beam(part,name+'_feed_'+str(sign),(sign*radius*.7,.3,height+.5),(sign*radius*.7,.3,height*.65),.13,'fuel' if sign<0 else 'oxygen')
        beam(part,name+'_mount_'+str(sign),(sign*radius,0,height+.55),(sign*radius*.3,0,height),.14)
    translated_new(part, first, base)


def lunar_jets():
    """Body frame +Y is up, with the ascent stage origin at authored height 5."""
    axes = ((1, 0, 0), (0, 1, 0), (0, 0, 1))
    center = (0, 1.82, 0)
    arm = 2.28

    def offset(axis, thrust, sign, recess):
        return [center[i] + axis[i]*arm*sign - thrust[i]*recess for i in range(3)]

    jets = []
    for index, axis in enumerate(axes):
        position_axis = axes[2] if index == 0 else axes[0]
        couple_axis = axes[2] if index != 2 else axes[0]
        moment_thrust = tuple(axis[(i+1)%3]*couple_axis[(i+2)%3] -
                              axis[(i+2)%3]*couple_axis[(i+1)%3] for i in range(3))
        for separation, direction, recess in ((position_axis, axis, .12), (couple_axis, moment_thrust, .16)):
            for sign in (1, -1):
                for side in (1, -1):
                    thrust = [direction[i]*sign*(side if recess == .16 else 1) for i in range(3)]
                    jets.append({"nozzle": offset(separation, thrust, side, recess), "thrust": thrust})
    return jets


def lunar_thrusters(part):
    for jet_index, jet in enumerate(lunar_jets()):
        x, y, z = jet['nozzle']
        a, b, c = jet['thrust']
        outlet = (x, -z, y + 5)
        inlet = (x+a*.19, -z-c*.19, y+5+b*.19)
        mount = (x*.88, -z*.88, y + 5)
        beam(part, f'rcs_nozzle_{jet_index}', inlet, outlet, .15, 'alloy')
        beam(part, f'rcs_mount_{jet_index}', mount, inlet, .17, 'carbon')
        axis = next(i for i, value in enumerate((a, -c, b)) if value)
        size = [.12, .12, .12]
        size[axis] = .032
        box(part, f'rcs_exit_{jet_index}', outlet, size, 'carbon')


def collar(part, z, radius):
    for s in (-1,1):
        box(part,'band_x_'+str((z,s)),(s*(radius+.017),0,z),(.034,radius*2-.18,.14))
        box(part,'band_y_'+str((z,s)),(0,s*(radius+.017),z),(radius*2-.18,.034,.14))


def rcs(part, z, radius):
    for x in (-1,1):
        for y in (-1,1):
            box(part,'rcs_valve_'+str((z,x,y)),(x*radius,y*radius,z),(.32,.32,.36),'carbon')
            for axis in (0,1):
                a=[x*radius,y*radius,z]; b=a.copy();b[axis]+=(x if axis==0 else y)*.42
                beam(part,'rcs_thruster_'+str((z,x,y,axis)),a,b,.19,'alloy')
                c=b.copy();c[axis]+=(x if axis==0 else y)*.03
                size=[.17,.17,.17];size[axis]=.04
                box(part,'rcs_dark_exit_'+str((z,x,y,axis)),c,size,'carbon')


def ring(part, name, center, outer, inner, depth, mat='alloy'):
    x,y,z=center
    for side in (-1,1):
        box(part,name+'_x_'+str(side),(x+side*(outer+inner)/2,y,z), (outer-inner,outer*2,depth),mat)
        box(part,name+'_y_'+str(side),(x,y+side*(outer+inner)/2,z),(inner*2,outer-inner,depth),mat)


def docking(part,z,cover=None):
    ring(part,'pressure_collar',(0,0,z+.12),.91,.67,.24,'carbon')
    ring(part,'docking_face',(0,0,z+.32),1.02,.67,.16)
    box(cover or part,'sealed_docking_pressure_cover',(0,0,z+.04),(1.34,1.34,.08),'alloy')
    beam(cover or part,'docking_cover_handle',(-.25,0,z+.13),(.25,0,z+.13),.065,'yellow')
    for x in (-1,1):
        for y in (-1,1):
            box(part,'capture_latch_'+str((x,y)),(x*.88,y*.88,z+.34),(.18,.18,.24),'orange')


def station_seal(part):
    # Form an exterior gasket around the real side opening, leaving the tunnel free.
    outline = ((-.76, 43.59), (-.91, 43.76), (-.91, 45.73), (-.69, 45.93),
               (.69, 45.93), (.91, 45.73), (.91, 43.76), (.76, 43.59))
    for i, a in enumerate(outline):
        b = outline[(i+1) % len(outline)]
        beam(part, f'station_seal_{i}', (2.48, *a), (2.48, *b), .10, 'carbon')
    for i, (side, height) in enumerate(((-1,44.06), (1,44.06), (-1,45.28), (1,45.28))):
        box(part, f'station_collar_latch_{i}', (2.51, side*.89, height), (.12, .20, .18), 'alloy')


def mating_ring(part, point):
    for i in range(12):
        angle = i*math.tau/12
        following = (i+1)*math.tau/12
        beam(part, f'guide_ring_{i}', point(.87,angle,.075), point(.87,following,.075), .15, 'alloy')
        beam(part, f'inner_gasket_{i}', point(.73,angle,.04), point(.73,following,.04), .07, 'carbon')
        if i % 3 == 0:
            beam(part, f'capture_shoe_{i}', point(.98,angle,.17), point(.98,angle,.015), .18, 'orange')


def axial_docking(part, cover, plane):
    def point(radius, angle, inset):
        return (math.sin(angle)*radius, math.cos(angle)*radius, plane-inset)
    mating_ring(part, point)
    tube(part, 'pressure_flange', [(plane-.42,.92),(plane-.14,.91)],
         inner=[(plane-.42,.68),(plane-.14,.68)], segments=12)
    box(cover, 'sealed_pressure_cover', (0,0,plane-.32), (1.34,1.34,.08), 'alloy')
    beam(cover, 'pressure_cover_handle', (-.25,0,plane-.22), (.25,0,plane-.22), .065, 'yellow')


def station_lunar_berth():
    part = 's0_lunar_berth'
    # Render origin is the station collar base block. x = -.22 is the actual mating plane.
    def point(radius, angle, inset):
        return (-.22+inset, -.5+math.cos(angle)*radius, 2+math.sin(angle)*radius)
    mating_ring(part, point)
    for y in (-1.48, .48):
        beam(part, 'flange_bolt_'+str(y), (.11,y,.93), (.11,y,3.07), .18, 'alloy')
        beam(part, 'pressure_sensor_cable_'+str(y), (-.08,y,1.13), (-.08,y,2.84), .065, 'oxygen')
    for z in (.88, 3.12):
        beam(part, 'flange_crossbar_'+str(z), (.1,-1.48,z), (.1,.48,z), .16, 'carbon')


def cabin(part, hatch, z, radius, height):
    # Every panel is a closed solid; no volume spans the walkable cabin.
    box(part,'ablative_heatshield',(0,0,z+.10),(radius*2+.18,radius*2+.18,.20),'carbon')
    box(part,'pressure_floor',(0,0,z+.25),(radius*2,radius*2,.16),'alloy')
    box(part,'port_pressure_wall',(-radius+.09,0,z+height/2),(.18,radius*2,height),'ceramic')
    box(part,'rear_pressure_wall',(0,radius-.09,z+height/2),(radius*2-.36,.18,height),'ceramic')
    # Front window: actual opening and a separate thin transparent pane.
    window_z=z+2.55
    box(part,'front_window_sill',(0,-radius+.09,z+1),(radius*2-.36,.18,2),'ceramic')
    box(part,'front_window_header',(0,-radius+.09,z+(height+3.1)/2),(radius*2-.36,.18,height-3.1),'ceramic')
    for s in (-1,1):
        box(part,'window_jamb_'+str(s),(s*(radius+.86)/2,-radius+.09,window_z),(radius-.86,.18,1.1),'ceramic')
    box(part,'clear_flight_window',(0,-radius+.09,window_z),(1.72,.045,1.10),'glass')
    # Starboard hatch aperture is 1.35 wide and 2.30 high.
    for s in (-1,1):
        box(part,'hatch_side_wall_'+str(s),(radius-.09,s*(radius+.675)/2,z+height/2),(.18,radius-.675,height),'ceramic')
    box(part,'hatch_threshold',(radius-.09,0,z+.24),(.18,1.35,.42),'alloy')
    box(part,'hatch_header',(radius-.09,0,z+(height+2.73)/2),(.18,1.35,height-2.73),'ceramic')
    for y in (-.74,.74):box(part,'hatch_frame_'+str(y),(radius+.005,y,z+1.60),(.23,.13,2.55),'alloy')
    for zz in (z+.40,z+2.80):box(part,'hatch_frame_cross_'+str(zz),(radius+.005,0,zz),(.23,1.61,.12),'alloy')
    box(hatch,'closed_pressure_door',(radius,0,z+1.58),(.18,1.35,2.30),'ceramic')
    box(hatch,'hatch_lock_spine',(radius+.12,0,z+1.60),(.08,.10,1.72),'orange')
    for zz in (z+.76,z+2.38):
        box(hatch,'door_latch_'+str(zz),(radius+.14,-.38,zz),(.12,.40,.13),'alloy')
        box(hatch,'door_hinge_'+str(zz),(radius,.71,zz),(.27,.14,.20),'carbon')
    beam(hatch,'inner_release_handle',(radius-.14,-.35,z+1.5),(radius-.14,.10,z+1.5),.09,'yellow')
    # Roof surrounds a real docking tunnel rather than a filled cube.
    ring(part,'pressure_roof',(0,0,z+height-.10),radius,.67,.20,'ceramic')
    for s in (-1,1):
        box(part,'cabin_light_'+str(s),(s*(radius-.15),0,z+height-.45),(.07,1.6,.09),'cloth')
        box(part,'life_support_cabinet_'+str(s),(s*(radius-.45),radius-.43,z+1.2),(.55,.60,1.40),'alloy')
        beam(part,'interior_handhold_'+str(s),(s*(radius-.27),-.9,z+1.5),(s*(radius-.27),-.9,z+2.5),.075,'yellow')
    if part == 'c20_capsule':
        passenger_x = HARDPOINTS['c20']['passenger_seat'][0]
        box(part, 'passenger_seat_pedestal', (passenger_x, .40, z+.59), (.76,.78,.55), 'carbon')
        box(part, 'passenger_seat_cushion', (passenger_x, .40, z+.98), (.88,.93,.20), 'carbon')
        box(part, 'passenger_seat_back', (passenger_x, .88, z+1.55), (.88,.20,1.25), 'carbon')
        box(part, 'passenger_headrest', (passenger_x, .88, z+2.20), (.50,.20,.25), 'alloy')
        for side in (-1,1):
            box(part, 'passenger_seat_arm_'+str(side), (passenger_x+side*.54,.26,z+1.29), (.15,.90,.14), 'alloy')
            beam(part, 'passenger_restraint_'+str(side), (passenger_x+side*.24,.755,z+2.0),
                 (passenger_x+side*.24,.40,z+1.05), .055, 'orange')
    box(part,'seat_pedestal',(0,.40,z+.59),(.76,.78,.55),'carbon')
    box(part,'crew_seat_cushion',(0,.40,z+.98),(.88,.93,.20),'carbon')
    box(part,'crew_seat_back',(0,.88,z+1.55),(.88,.20,1.25),'carbon')
    box(part,'crew_headrest',(0,.88,z+2.20),(.50,.20,.25),'alloy')
    for s in (-1,1):
        box(part,'seat_arm_'+str(s),(s*.54,.26,z+1.29),(.15,.90,.14),'alloy')
        beam(part,'restraint_'+str(s),(s*.24,.755,z+2.0),(s*.24,.40,z+1.05),.055,'orange')
    box(part,'instrument_console',(0,-radius+.59,z+1.22),(2.1,.73,.78),'carbon')
    for x in (-.67,0,.67):
        box(part,'flight_display_'+str(x),(x,-radius+.20,z+1.65),(.52,.055,.34),'screen')
        for i in range(3):box(part,'console_control_'+str((x,i)),(x+(i-1)*.14,-radius+.39,z+1.64),(.075,.12,.065),'yellow' if i==0 else 'alloy')
    beam(part,'attitude_controller',(.54,-.24,z+1.35),(.54,-.24,z+1.70),.09,'carbon')


def rocket():
    p='c20_stage1'
    for x,y in ((-1.65,-1.65),(1.65,-1.65),(-1.65,1.65),(1.65,1.65)):
        engine(p,'booster_'+str((x,y)),(x,y,0),1.14,2.55)
    square(p,'closed_engine_deck',3.18,3.60,3.50,3.50,'carbon')
    square(p,'closed_fuel_vessel',3.62,13.35,3.50,3.50)
    square(p,'closed_oxidizer_vessel',13.37,24.1,3.50,3.50)
    square(p,'closed_forward_bulkhead',24.12,25.20,3.50,3.10,'carbon')
    for z in (3.9,13.35,23.8):collar(p,z,3.50)
    # The skirt surrounds the next nozzle; closed panels preserve a hollow engine bay.
    for side in (-1,1):
        box(p,'interstage_skirt_x_'+str(side),(side*3.05,0,26.70),(.12,6.0,2.96),'ceramic')
        box(p,'interstage_skirt_y_'+str(side),(0,side*3.05,26.70),(6.22,.12,2.96),'ceramic')
        box(p,'roll_stripe_'+str(side),(side*2.10,-3.525,20),(.42,.05,4.8),'carbon')
        box(p,'orange_mission_band_'+str(side),(0,side*3.53,8.2),(2.50,.06,.62),'orange')
    for z in (8.1,19.1):box(p,'fill_port_'+str(z),(3.56,2.2,z),(.16,.38,.38),'carbon')
    for x in (-1,1):
        for y in (-1,1):box(p,'hold_down_shoe_'+str((x,y)),(x*3.42,y*2.5,3.3),(.26,.65,.38),'alloy')
    p='c20_stage2';engine(p,'upper',(0,0,25.22),1.7,2.25)
    square(p,'closed_upper_engine_deck',28.20,28.52,3.10,3.10,'carbon')
    square(p,'upper_fuel_vessel',28.54,33.0,3.10,3.10)
    square(p,'upper_oxidizer_vessel',33.02,37.68,3.10,3.10)
    square(p,'closed_payload_deck',37.70,38.0,3.10,2.40,'carbon')
    for z in (28.8,33,37.4):collar(p,z,3.10)
    for s in (-1,1):box(p,'upper_roll_stripe_'+str(s),(s*1.9,-3.125,35.7),(.32,.05,2.5),'carbon')
    p='c20_service';engine(p,'service',(0,0,38.02),.9,1.22)
    square(p,'service_closed_aft_deck',39.9,40.12,2.4,2.4,'carbon')
    square(p,'service_pressure_vessels',40.14,42.77,2.4,2.4,'alloy')
    square(p,'service_closed_forward_deck',42.79,43,2.4,2.4,'carbon')
    for s in (-1,1):
        box(p,'service_radiator_'+str(s),(s*2.43,0,41.4),(.06,3.4,1.8),'ceramic')
        for yy in (-1.2,-.6,0,.6,1.2):box(p,'radiator_channel_'+str((s,yy)),(s*2.47,yy,41.4),(.025,.045,1.65),'alloy')
        box(p,'service_equipment_'+str(s),(0,s*2.44,41.4),(1.60,.08,1.7),'carbon')
    rcs(p,42.2,2.45)
    cabin('c20_capsule','c20_hatch',43.02,2.30,4.63)
    station_seal('c20_capsule')
    rcs('c20_capsule',46.30,2.28)
    axial_docking('c20_docking','c20_return_cover',48.05)
    p='c20_escape'
    for x in (-1,1):
        for y in (-1,1):beam(p,'escape_tower_leg_'+str((x,y)),(x*.78,y*.78,48.05),(x*.42,y*.42,50.55),.12,'alloy')
    for z,r in ((48.4,.72),(49.4,.58),(50.4,.43)):ring(p,'escape_brace_'+str(z),(0,0,z),r,r-.06,.10)
    square(p,'escape_motor',50.55,51.75,.48,.48,'ceramic')
    square(p,'escape_nose',51.75,52,.48,.06,'orange')
    for x,y in ((-.42,0),(.42,0),(0,-.42),(0,.42)):
        beam(p,'escape_canted_nozzle_'+str((x,y)),(x,y,50.65),(x*1.75,y*1.75,50.25),.23,'carbon')
    tube('c20_parachute','inflated_recovery_canopy',[(53,5.4),(54.6,4.5),(55.5,2.6),(55.8,.40)],'cloth',24)
    for i in range(12):
        a=i*math.tau/12;beam('c20_parachute','suspension_'+str(i),(0,0,47.4),(5.4*math.cos(a),5.4*math.sin(a),53),.032,'cloth')
    for p in g.PARTS['c20_parachute']:p['hidden']=True;p['collision']='none'


def rail(part,name,a,b):
    beam(part,name+'_top',(a[0],a[1],a[2]+1.1),(b[0],b[1],b[2]+1.1),.08,'yellow')
    beam(part,name+'_mid',(a[0],a[1],a[2]+.55),(b[0],b[1],b[2]+.55),.06,'alloy')
    length=math.dist(a,b);count=max(1,math.ceil(length/2))
    for i in range(count+1):
        p=tuple(a[k]+(b[k]-a[k])*i/count for k in range(3));beam(part,name+'_post_'+str(i),p,(p[0],p[1],p[2]+1.1),.075,'alloy')


def lift_panel(part, name, x, y, z, cabin=False):
    if not cabin:
        beam(part,name+'_post',(x,y,z-1.35),(x,y,z),.09,'alloy')
    box(part,name+'_housing',(x,y,z),(.34,.12,.56),'carbon')
    box(part,name+'_display',(x,y+.07,z+.12),(.25,.025,.14),'screen')
    for dz,mat in ((-.06,'yellow'),(-.19,'orange')):
        box(part,name+'_button_'+mat,(x,y+.08,z+dz),(.15,.035,.085),mat)


def pad():
    p='lp2_base'
    box(p,'west_closed_foundation',(-9.25,0,2.5),(10.5,25,5),'concrete')
    box(p,'east_foundation_floor',(9.25,0,.30),(10.5,25,.60),'concrete')
    box(p,'east_foundation_ceiling',(9.25,0,4.75),(10.5,25,.50),'concrete')
    box(p,'east_outer_wall',(14.2,0,2.5),(.60,25,4.0),'concrete')
    box(p,'east_inner_wall',(4.30,0,2.5),(.60,25,4.0),'concrete')
    box(p,'rear_equipment_wall',(9.25,12.20,2.5),(9.3,.60,4.0),'concrete')
    for x in (6.0,12.6):box(p,'equipment_door_jamb_'+str(x),(x,-12.2,2.5),(3.2,.60,4.0),'concrete')
    box(p,'equipment_door_lintel',(9.25,-12.2,4.1),(3.3,.60,1.0),'concrete')
    for i in range(10):
        height=(i+1)*.5
        box(p,'crew_access_step_'+str(i),(9,18.2-i*.6,height/2),(2.4,.6,height),'concrete')
    for x in (7.8,10.2):
        rail(p,'crew_stair_rail_'+str(x),(x,18.5,0),(x,12.5,5))
    box(p,'front_foundation',(0,-9.5,2.5),(8,6,5),'concrete')
    verts=[(-4,-6.5,0),(4,-6.5,0),(4,12.5,0),(-4,12.5,0),(-4,-6.5,4.4),(4,-6.5,4.4),(4,12.5,.40),(-4,12.5,.40)]
    mesh(p,'closed_flame_deflector',verts,[(0,3,2,1),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],'refractory')
    for s in (-1,1):
        box(p,'trench_edge_'+str(s),(s*4.12,3,5.04),(.20,19,.16),'yellow')
        for y in (-8,-3,2,7):box(p,'deck_plate_'+str((s,y)),(s*8.2,y,5.015),(5.4,3.8,.03),'alloy')
    for x in (-1,1):
        for y in (-1,1):
            box(p,'hold_down_pedestal_'+str((x,y)),(x*3.85,y*2.5,6.8),(.65,.75,3.6),'carbon')
            beam(p,'release_jaw_'+str((x,y)),(x*3.85,y*2.5,8.6),(x*3.42,y*2.5,8.6),.25,'orange')
    for x in (6.1,12.4):
        box(p,'equipment_cabinet_'+str(x),(x,8.5,1.8),(1.8,2.3,2.4),'ceramic')
        box(p,'equipment_indicator_'+str(x),(x,7.32,2.25),(1.1,.06,.45),'screen')
    for i,mat in enumerate(('fuel','oxygen','screen','yellow')):
        box(p,'control_interface_'+str(i),(-3+i*2,-12.55,2.5),(1.5,.10,1.6),'carbon')
        box(p,'interface_lamp_'+str(i),(-3+i*2,-12.62,2.8),(1.05,.06,.32),mat)
    p='lp2_tower'
    for x in (7.25,10.75):
        for y in (-1.8,1.8):beam(p,'tower_column_'+str((x,y)),(x,y,5),(x,y,56),.27,'alloy')
    for z in range(5,54,4):
        for y in (-1.8,1.8):
            beam(p,'tower_tie_'+str((z,y)),(7.25,y,z),(10.75,y,z),.19,'alloy')
            if not (z==5 and y==1.8):
                beam(p,'tower_diagonal_'+str((z,y)),(7.25,y,z),(10.75,y,min(54,z+4)),.13,'carbon')
        for x in (7.25,10.75):
            if not (z==49 and x==7.25):
                beam(p,'tower_cross_'+str((z,x)),(x,-1.8,z),(x,1.8,z),.19,'alloy')
    # Side platforms leave the lift shaft and boarding side clear.
    for z in (5,17,29,41,48.65,53.6):
        box(p,'service_landing_'+str(z),(11.8,0,z),(2.1,4.7,.18),'alloy')
        rail(p,'landing_rail_'+str(z),(12.8,-2.25,z+.09),(12.8,2.25,z+.09))
    box(p,'lower_lift_access_landing',(9,2.3,5.09),(3.4,.9,.18),'alloy')
    lift_panel(p,'lower_lift_call',10.55,2.12,6.50)
    for x in (7.5,10.5):beam(p,'lift_guide_'+str(x),(x,1.48,5),(x,1.48,52),.10,'carbon')
    box(p,'lift_machine_house',(9,0,55.2),(3.0,3.0,.8),'ceramic')
    p='lp2_elevator'
    box(p,'lift_floor',(9,0,5.10),(2.8,2.8,.20),'alloy')
    box(p,'lift_roof',(9,0,8.28),(2.8,2.8,.16),'alloy')
    box(p,'lift_back',(9,-1.35,6.7),(2.8,.10,3.0),'carbon')
    for x in (7.65,10.35):
        beam(p,'lift_frame_'+str(x),(x,1.35,5.2),(x,1.35,8.2),.10,'alloy')
        if x>9:
            rail(p,'lift_side_'+str(x),(x,-1.35,5.2),(x,1.35,5.2))
        else:
            for a,b in ((-1.35,-.95),(.95,1.35)):
                rail(p,'lift_exit_jamb_'+str(a),(x,a,5.2),(x,b,5.2))
    for a,b in ((7.65,8.05),(9.95,10.35)):
        rail(p,'lift_entry_jamb_'+str(a),(a,1.35,5.2),(b,1.35,5.2))
    lift_panel(p,'cabin_lift_control',10.28,.62,6.65,cabin=True)
    # The two vertically sliding gates share the cabin origin and travel.
    for p,side in (('lp2_gate_front',False),('lp2_gate_side',True)):
        for offset in (-.86,.86):
            center=(7.65,offset,6.35) if side else (9+offset,1.35,6.35)
            box(p,'gate_upright_'+str(offset),center,(.07,.07,2.30),'yellow')
        for z in (5.25,5.8,6.35,6.9,7.45):
            center=(7.65,0,z) if side else (9,1.35,z)
            box(p,'gate_slat_'+str(z),center,(.07,1.79,.07) if side else (1.79,.07,.07),'yellow')
    p='lp2_walkway'
    box(p,'crew_bridge_deck',(4.925,0,48.75),(5.25,1.8,.20),'alloy')
    for y in (-.88,.88):rail(p,'crew_bridge_rail_'+str(y),(2.35,y,48.85),(7.55,y,48.85))
    for x in (3.2,5.8):beam(p,'bridge_underbrace_'+str(x),(x,0,48.6),(min(7.5,x+1.3),0,47.9),.17,'carbon')
    lift_panel(p,'upper_lift_call',7.05,.99,50.15)
    p='lp2_umbilical'
    for z,mat in ((13.4,'fuel'),(24.4,'oxygen'),(46.7,'alloy')):
        beam('lp2_tower',mat+'_ground_pipe',(13.3,2.2,5.2),(12.8,2.2,5.2),.18,mat)
        beam('lp2_tower',mat+'_riser',(12.8,2.2,5.2),(12.8,2.2,z),.18,mat)
        beam('lp2_tower',mat+'_fixed_supply_header',(12.8,2.2,z),(9,2.2,z),.18,mat)
        beam(p,mat+'_retracting_arm',(9,2.2,z),(4.7,2.2,z),.29,'carbon')
        beam(p,mat+'_sliding_pipe',(4.7,2.2,z),(3.64 if z<30 else 2.5,2.2,z),.15,mat)
        box(p,mat+'_disconnect',(3.64 if z<30 else 2.5,2.2,z),(.18,.38,.38),'orange')


def lunar():
    p='lunar_transfer';engine(p,'restartable_vacuum',(0,0,0),1.25,1.90)
    square(p,'closed_engine_deck',2.55,2.8,2.5,2.5,'carbon')
    square(p,'transfer_fuel_tank',2.82,5.15,2.5,2.5,'alloy')
    square(p,'transfer_oxidizer_tank',5.17,7.55,2.5,2.5,'ceramic')
    square(p,'closed_transfer_forward_deck',7.57,7.75,2.5,2.5,'carbon')
    docking(p,7.60);rcs(p,6.8,2.5)
    for z in (3,5.15,7.3):collar(p,z,2.5)
    p='lunar_descent';engine(p,'throttleable_descent',(0,0,.20),1.05,1.25)
    square(p,'descent_engine_deck',2.15,2.35,2.7,2.7,'carbon')
    square(p,'closed_descent_propellant_unit',2.37,3.30,2.7,2.7,'alloy')
    for x in (-1,1):
        for y in (-1,1):
            beam(p,'landing_shock_'+str((x,y)),(x*2.35,y*2.35,2.9),(x*3.9,y*3.9,.35),.20,'alloy')
            beam(p,'landing_diagonal_'+str((x,y)),(x*1.3,y*1.3,1.9),(x*3.9,y*3.9,.35),.13,'carbon')
            box(p,'landing_foot_'+str((x,y)),(x*3.9,y*3.9,.12),(1.05,1.05,.24),'alloy')
    engine('lunar_ascent','separate_ascent',(0,0,3.32),.78,1.05)
    cabin('lunar_ascent','lunar_hatch',4.67,2.10,4.53)
    lunar_thrusters('lunar_ascent');axial_docking('lunar_docking','lunar_dock_cover',9.66)
    # A landing platform and ladder leave the hatch swinging outward above them.
    box('lunar_descent','hatch_egress_platform',(2.8,0,4.72),(1.6,1.6,.16),'alloy')
    for y in (-.48,.48):beam('lunar_descent','ladder_side_'+str(y),(3.5,y,.35),(3.5,y,4.75),.09,'alloy')
    for z in (.55,1.1,1.65,2.2,2.75,3.3,3.85,4.4):beam('lunar_descent','ladder_rung_'+str(z),(3.5,-.48,z),(3.5,.48,z),.08,'yellow')
    # S-0 uses real blocks for its inhabited structure; these are external modules only.
    for s in (-1,1):
        beam('s0_solar','deployment_spar_'+str(s),(0,0,0),(s*6,0,0),.16,'alloy')
        for x in (s*2.5,s*5.1):
            box('s0_solar','photovoltaic_panel_'+str(x),(x,0,.08),(2.45,4,.12),'screen')
            for y in (-1.94,1.94):box('s0_solar','panel_border_'+str((x,y)),(x,y,.16),(2.45,.08,.10),'alloy')
            for yy in (-1.2,-.4,.4,1.2):box('s0_solar','cell_bus_'+str((x,yy)),(x,yy,.15),(2.35,.025,.025),'alloy')
    box('s0_radiator','radiator_panel',(0,0,0),(3.8,5,.18),'ceramic')
    for x in (-1.8,-.9,0,.9,1.8):box('s0_radiator','heat_pipe_'+str(x),(x,0,.11),(.06,4.8,.05),'alloy')
    beam('s0_radiator','thermal_loop_inlet',(-.4,0,-.15),(-.4,0,-1.2),.14,'oxygen')
    beam('s0_radiator','thermal_loop_outlet',(.4,0,-.15),(.4,0,-1.2),.14,'fuel')
    docking('s0_docking',0)
    station_lunar_berth()


def validate(p):
    edges=Counter(tuple(sorted((a,b))) for f in p['faces'] for a,b in zip(f,f[1:]+f[:1]))
    directed=Counter((a,b) for f in p['faces'] for a,b in zip(f,f[1:]+f[:1]))
    assert all(n==2 for n in edges.values()),p['name']
    assert all(n==directed[(b,a)] for (a,b),n in directed.items()),(p['name'],'winding')
    volume=0
    for f in p['faces']:
        a=p['verts'][f[0]]
        for i in range(1,len(f)-1):
            b,c=p['verts'][f[i]],p['verts'][f[i+1]]
            volume+=sum(a[j]*(b[(j+1)%3]*c[(j+2)%3]-b[(j+2)%3]*c[(j+1)%3]) for j in range(3))/6
    assert volume>0,(p['name'],volume)
    return dict(name=p['name'],boundary_errors=0,inconsistent_winding_edges=0,positive_signed_volume=round(volume,6),uv=True,explicit_obj_normals=True)


def export():
    rocket();pad();lunar();manifests={}
    lp2_only='--lp2-only' in sys.argv
    docking_only='--docking-only' in sys.argv
    seats_only='--c20-seats-only' in sys.argv
    docking_parts={'lunar_docking', 'lunar_dock_cover', 'c20_docking', 's0_lunar_berth', 'c20_return_cover', 'c20_capsule', 'lunar_ascent'}
    bake_spec=importlib.util.spec_from_file_location('c20_render_bake',ROOT/'tools/build_hv_render_json.py')
    bake=importlib.util.module_from_spec(bake_spec);bake_spec.loader.exec_module(bake)
    models=RES/'data/immersiveastra/assimp_collision_models/hv'
    profiles=RES/'data/immersiveastra/assimp_mesh_collisions'
    models.mkdir(parents=True,exist_ok=True);profiles.mkdir(parents=True,exist_ok=True)
    for family,prefixes in FAMILIES.items():
        if (lp2_only or seats_only) and family!='medium':continue
        out=RES/'assets/immersiveastra/spacecraft'/family
        art=ROOT/'art/spacecraft'/('medium' if family=='medium' else 'orbit')
        out.mkdir(parents=True,exist_ok=True);art.mkdir(parents=True,exist_ok=True)
        if not lp2_only and not docking_only and not seats_only:
            for name,color in g.COLORS.items():g.tex_png(out/(name+'.png'),color)
            (out/'proto.mtl').write_text('\n'.join(line for name in g.COLORS for line in ['newmtl '+name,'Kd 1 1 1','Ks .15 .15 .15','Ns 32','illum 2',*(['d 0.24'] if name=='glass' else []),'map_Kd '+name+'.png','']),encoding='ascii')
        preserved={p['id']:p for p in json.loads((out/'manifest.json').read_text())['parts']} if lp2_only or docking_only or seats_only else {}
        parts=[];collision_records=[]
        for part,pieces in g.PARTS.items():
            if not part.startswith(prefixes):continue
            if lp2_only and not part.startswith('lp2_') or docking_only and part not in docking_parts or seats_only and part != 'c20_capsule':
                info=preserved[part];parts.append(info)
                if info['collision']!='none':collision_records.append(dict(part=part,center=info['origin_minecraft'],collision=True))
                continue
            origin=ORIGINS[part];g.export_obj(out/(part+'.obj'),pieces,origin,ground=part.startswith('lp2_'))
            points=[v for p in pieces for v in p['verts']]
            fill='none' if part in HIDDEN else 'surface'
            info=dict(id=part,obj=part+'.obj',origin_blender=list(origin),origin_minecraft=[origin[0],origin[2],-origin[1]],
                parent=part.split('_')[0],triangles=sum(len(f)-2 for p in pieces for f in p['faces']),
                bounds_blender=[[min(v[i] for v in points) for i in range(3)],[max(v[i] for v in points) for i in range(3)]],
                hidden=part in HIDDEN,collision=fill,closed_mesh_edge_errors=0,mesh_validation=[validate(p) for p in pieces])
            parts.append(info);bake.bake(out,info)
            render_path=out/(part+'.json');render=json.loads(render_path.read_text())
            render['materials']['glass']['color']=[1,1,1,.24]
            render_path.write_text(json.dumps(render,separators=(',',':'))+'\n',encoding='ascii')
            if fill!='none':
                collision = models/(part+'.obj')
                g.export_obj(collision, pieces, origin)
                lines=[line for line in collision.read_text().splitlines() if not line.startswith(('mtllib ','usemtl '))]
                (models/(part+'.obj')).write_text('\n'.join(lines)+'\n',encoding='ascii')
                cube_size={'lp2_elevator':.125,'lp2_gate_front':.125,'lp2_gate_side':.125,
                    'lp2_walkway':.125,'lp2_tower':.25}.get(part,.5 if part.startswith('lp2') else .20)
                profile=dict(version=1,model='immersiveastra:assimp_collision_models/hv/'+part+'.obj',cubeSize=cube_size,mergeBoxes=True,maxBoxes=4096,maxVoxels=4000000,fill=fill)
                if part=='lp2_base':
                    profile['meshRules']=[dict(mesh='crew_access_step_*',cubeSize=.0625),
                        dict(mesh='east_foundation_ceiling',cubeSize=.125)]
                (profiles/('hv_'+part+'.json')).write_text(json.dumps(profile,indent=2)+'\n',encoding='ascii')
                collision_records.append(dict(part=part,center=info['origin_minecraft'],collision=True))
        for prefix in prefixes:
            if lp2_only and prefix!='lp2_' or docking_only and prefix not in ('c20_', 'lunar_', 's0_') or seats_only and prefix != 'c20_':continue
            g.export_obj(out/(prefix.rstrip('_')+'_assembled.obj'),[p for name,items in g.PARTS.items() if name.startswith(prefix) for p in items if not p['hidden']],ground=prefix=='lp2_')
        manifest=dict(schema=1,technology_tier='HV',units='metres / Minecraft blocks',parts=parts,
            coordinates='Blender (x,y,z) -> OBJ (x,z,y), reverse winding; Assimp Z reflection -> MC (x,z,-y)',
            obj_coordinates='Each part rebased to listed origin. C20 engine exit/pad underside; lunar modules independent origins.',
            dimensions={'c20_height':52,'c20_core_width':7,'lp2_base':[29,25,5],'lunar_transfer':[5,5,8],'lunar_lander':[8.85,8.85,9.6]},
            assembly={'rocket_foot_minecraft':[0,5.3,0]},hardpoints=HARDPOINTS,
            lunar_rcs=lunar_jets() if family=='lunar' else [],
            animation={'c20_hatch':{'rotation_axis_minecraft':[0,1,0],'open_degrees':105},
                'lunar_hatch':{'rotation_axis_minecraft':[0,1,0],'open_degrees':105},
                'lp2_elevator':{'translation_minecraft':[0,43.65,0]},
                'lp2_gate_front':{'translation_minecraft':[0,2.5,0],'parent':'lp2_elevator'},
                'lp2_gate_side':{'translation_minecraft':[0,2.5,0],'parent':'lp2_elevator'},
                'lp2_walkway':{'translation_minecraft':[5.5,0,0]},
                'lp2_umbilical':{'translation_minecraft':[5.5,0,0]}},
            collision_note='All authored components closed with positive volume. Surface fitting required to retain cabin, windows, door apertures, shaft and nozzle cavities. No inhabited station mesh is supplied.',
            triangles={prefix.rstrip('_'):sum(p['triangles'] for p in parts if p['id'].startswith(prefix) and not p['hidden']) for prefix in prefixes},lod='LOD0')
        if family=='medium':
            assert manifest['triangles']['c20']<=10000 and manifest['triangles']['lp2']<=18000
            manifest['seams']=[{'lower':'c20_stage1','upper':'c20_stage2','height':25.21,'gap':.02},{'lower':'c20_stage2','upper':'c20_service','height':38.01,'gap':.02},{'lower':'c20_service','upper':'c20_capsule','height':43.01,'gap':.02}]
        for target in (out/'manifest.json',art/('asset_manifest.json' if family=='medium' else 'lunar_asset_manifest.json')):target.write_text(json.dumps(manifest,indent=2)+'\n',encoding='ascii')
        (models/(family+'_manifest.json')).write_text(json.dumps(collision_records,indent=2)+'\n',encoding='ascii')
        manifests[family]=manifest
    print(json.dumps({k:v['triangles'] for k,v in manifests.items()}));return manifests


def lp2_review():
    import bpy
    from mathutils import Vector
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
    scene=bpy.context.scene;scene.name='LP2_ACCESS_REVIEW'
    art=ROOT/'art/spacecraft/medium'
    mats={}
    for name,color in g.COLORS.items():
        material=bpy.data.materials.new(name);material.diffuse_color=(*color,1)
        material.use_nodes=True
        shader=material.node_tree.nodes.get('Principled BSDF')
        shader.inputs['Base Color'].default_value=(*color,1)
        shader.inputs['Metallic'].default_value=.45 if name=='alloy' else .05
        shader.inputs['Roughness'].default_value=.5
        mats[name]=material
    for part,pieces in g.PARTS.items():
        if not part.startswith('lp2_'):continue
        collection=bpy.data.collections.new(part);scene.collection.children.link(collection)
        pivot=bpy.data.objects.new(part+'_ROOT',None);collection.objects.link(pivot)
        origin=Vector(ORIGINS[part]);pivot.location=origin
        pivot['part_id']=part;pivot['origin_minecraft']=[origin.x,origin.z,-origin.y]
        for p in pieces:
            data=bpy.data.meshes.new(p['name']);data.from_pydata([Vector(v)-origin for v in p['verts']],[],p['faces']);data.update()
            data.materials.append(mats[p['material']])
            ob=bpy.data.objects.new(p['name'],data);collection.objects.link(ob);ob.parent=pivot
        for frame,height in ((1,0),(40,21.825),(80,43.65)):
            pivot.location=origin
            if part in ('lp2_elevator','lp2_gate_front','lp2_gate_side'):
                pivot.location.z+=height
                if (part=='lp2_gate_front' and frame==1) or (part=='lp2_gate_side' and frame==80):pivot.location.z+=2.5
            pivot.keyframe_insert(data_path='location',frame=frame)
    hardpoints=bpy.data.collections.new('HARDPOINTS_MC');scene.collection.children.link(hardpoints)
    for name,mc in HARDPOINTS['lp2'].items():
        ob=bpy.data.objects.new(name,None);hardpoints.objects.link(ob)
        ob.location=(mc[0],-mc[2],mc[1]);ob.empty_display_size=.15;ob['minecraft']=mc
    scene.world.use_nodes=True
    scene.world.node_tree.nodes['Background'].inputs['Color'].default_value=(.16,.19,.22,1)
    scene.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.65
    for name,location,energy,size in (('key',(-22,30,65),30000,25),('fill',(30,16,40),20000,20),('rim',(8,-25,58),24000,18)):
        data=bpy.data.lights.new(name,'AREA');data.energy=energy;data.shape='DISK';data.size=size
        ob=bpy.data.objects.new(name,data);scene.collection.objects.link(ob);ob.location=location
        ob.rotation_euler=(Vector((6,0,25))-ob.location).to_track_quat('-Z','Y').to_euler()
    for name,location,target,scale in (('overview',(-43,66,48),(2,3,26),65),('lower_access',(-3,19,12),(9,2,6),15),('upper_access',(-3,13,55),(6,0,50),13)):
        data=bpy.data.cameras.new(name);data.type='ORTHO';data.ortho_scale=scale
        ob=bpy.data.objects.new(name,data);scene.collection.objects.link(ob);ob.location=location
        ob.rotation_euler=(Vector(target)-ob.location).to_track_quat('-Z','Y').to_euler()
        if name=='overview':scene.camera=ob
    scene.frame_end=80;scene.frame_set(1);scene.render.engine='CYCLES';scene.cycles.samples=32
    scene.render.resolution_x=1400;scene.render.resolution_y=1600;scene.render.resolution_percentage=100
    scene.view_settings.view_transform='AgX';scene.render.image_settings.file_format='PNG'
    scene.render.filepath=str(art/'lp2_access_overview.png')
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(art/'lp2_access.blend'))
    bpy.ops.render.render(write_still=True)
    print('LP2_REVIEW',len([ob for ob in scene.objects if ob.type=='MESH']),'meshes',len(HARDPOINTS['lp2']),'hardpoints')


def blender_source():
    import bpy
    from mathutils import Vector
    for family,prefixes in FAMILIES.items():
        bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False)
        scene=bpy.context.scene;scene.name='C20_LP2_ASSEMBLY' if family=='medium' else 'LUNAR_MODULES_S0_EXTERNALS'
        out=RES/'assets/immersiveastra/spacecraft'/family
        art=ROOT/'art/spacecraft'/('medium' if family=='medium' else 'orbit')
        mats={}
        for name,color in g.COLORS.items():
            m=bpy.data.materials.new(family+'_'+name);m.use_nodes=True;m.diffuse_color=(*color,.24 if name=='glass' else 1)
            bs=m.node_tree.nodes.get('Principled BSDF');bs.inputs['Metallic'].default_value=.5 if name=='alloy' else .05;bs.inputs['Roughness'].default_value=.48
            if name=='glass':bs.inputs['Transmission Weight'].default_value=.95;bs.inputs['Roughness'].default_value=.10
            t=m.node_tree.nodes.new('ShaderNodeTexImage');t.image=bpy.data.images.load(str(out/(name+'.png')));t.image.pack();m.node_tree.links.new(t.outputs['Color'],bs.inputs['Base Color']);mats[name]=m
        pivots={}
        for part,pieces in g.PARTS.items():
            if not part.startswith(prefixes):continue
            col=bpy.data.collections.new(part);scene.collection.children.link(col)
            pivot=bpy.data.objects.new(part+'_ROOT',None);col.objects.link(pivot);origin=Vector(ORIGINS[part]);offset=Vector((0,0,5.3 if part.startswith('c20') else 0))
            if family=='lunar':offset=Vector(((-9 if part=='lunar_transfer' else 10 if part.startswith('s0') else 0),(-8 if part=='s0_solar' else 4 if part=='s0_radiator' else 0),0))
            pivot.location=origin+offset;pivot['part_id']=part;pivot['obj_resource']='immersiveastra:spacecraft/'+family+'/'+part+'.obj';pivots[part]=pivot
            for p in pieces:
                me=bpy.data.meshes.new(p['name']);me.from_pydata([Vector(v)-origin for v in p['verts']],[],p['faces']);me.update();me.materials.append(mats[p['material']]);uv=me.uv_layers.new(name='UVMap')
                for poly in me.polygons:
                    for li, coord in zip(poly.loop_indices, g.face_uv(p['verts'], p['faces'][poly.index], p['material'], part.startswith('lp2_'))):
                        uv.data[li].uv=coord
                ob=bpy.data.objects.new(p['name'],me);col.objects.link(ob);ob.parent=pivot;ob.hide_render=p['hidden'];ob.hide_set(p['hidden'])
            pivot.keyframe_insert(data_path='location',frame=1);pivot.keyframe_insert(data_path='rotation_euler',frame=1)
            if part=='lunar_hatch':pivot.rotation_euler.z=math.radians(105)
            elif part=='c20_hatch':pivot.location.z+=1.95
            elif part in ('c20_return_cover','lunar_dock_cover'):pivot.location.x+=1.43
            if part=='lp2_elevator':pivot.location.z+=43.65
            pivot.keyframe_insert(data_path='location',frame=40);pivot.keyframe_insert(data_path='rotation_euler',frame=40)
            pivot.location=origin+offset
            if part=='lunar_hatch':pivot.rotation_euler.z=math.radians(105)
            elif part=='c20_hatch':pivot.location.z+=1.95
            elif part in ('c20_return_cover','lunar_dock_cover'):pivot.location.x+=1.43
            elif part=='lp2_elevator':pivot.location.z+=43.65
            elif part=='lp2_walkway':pivot.location.x+=5.5
            elif part=='lp2_umbilical':pivot.location.x+=5.5
            elif part=='c20_stage1':pivot.location.x-=11
            elif part=='c20_stage2':pivot.location.x-=5
            elif part=='c20_escape':pivot.location.x+=6
            elif part in ('lunar_ascent','lunar_docking'):pivot.location.z+=3
            if part=='lunar_hatch':pivot.location.z+=3
            pivot.keyframe_insert(data_path='location',frame=80);pivot.keyframe_insert(data_path='rotation_euler',frame=80)
        # Human scale reference is a single 1.8 m mannequin, excluded from exports.
        col=bpy.data.collections.new('REVIEW_ONLY');scene.collection.children.link(col)
        def review_cube(name,location,size):
            bpy.ops.mesh.primitive_cube_add(size=1,location=location);ob=bpy.context.object;ob.name=name;ob.scale=size;ob.data.materials.append(mats['orange'])
        review_cube('1.8m_scale_reference',(5,-6,.9 if family=='lunar' else 5.9),(.60,.35,1.8))
        scene.frame_end=80;scene.frame_set(1);scene.world.use_nodes=True
        scene.world.node_tree.nodes['Background'].inputs['Color'].default_value=(.18,.20,.21,1);scene.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.6
        target=Vector((0,0,28 if family=='medium' else 4))
        for name,loc,power,size in [('key',(22,-30,60),21000,28),('fill',(-30,-15,35),16000,24),('rim',(10,25,50),19000,20)]:
            d=bpy.data.lights.new(name,'AREA');d.energy=power*(1 if family=='medium' else .45);d.size=size;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(target-ob.location).to_track_quat('-Z','Y').to_euler()
        d=bpy.data.lights.new('cabin_review_light','POINT');d.energy=110;d.shadow_soft_size=.55;ob=bpy.data.objects.new('cabin_review_light',d);scene.collection.objects.link(ob);ob.location=(.65,-.3,51.2 if family=='medium' else 7.7)
        views=[('assembly',(66,-85,68),(1,0,29),73,1),('separation',(65,-90,65),(1,0,29),75,80),('pad_detail',(38,-48,35),(1,0,12),42,1),('cabin_open',(12,-13,55),(0,0,50),11,40)] if family=='medium' else [('lunar_assembly',(26,-32,24),(-1,0,4),29,1),('lunar_separation',(24,-30,23),(-1,0,6),30,80),('lander_hatch',(12,-15,11),(1,0,6.3),12,40),('s0_external_modules',(27,-31,23),(10,-1,1),20,1)]
        views.append(('cabin_interior' if family=='medium' else 'lander_interior',
            (1.6,1.5,51.10 if family=='medium' else 7.45),
            (-.05,-1.2,49.9 if family=='medium' else 6.3),4.4,40))
        cameras={}
        for name,loc,look,scale,frame in views:
            d=bpy.data.cameras.new(name);d.type='PERSP' if name.endswith('_interior') else 'ORTHO';d.ortho_scale=scale;d.lens=19 if name.endswith('_interior') else 50;d.clip_start=.03;ob=bpy.data.objects.new(name,d);scene.collection.objects.link(ob);ob.location=loc;ob.rotation_euler=(Vector(look)-ob.location).to_track_quat('-Z','Y').to_euler();cameras[name]=ob
        scene.camera=cameras[views[0][0]];scene.render.engine='CYCLES';scene.cycles.samples=20;scene.render.resolution_x=1100;scene.render.resolution_y=1250 if family=='medium' else 900;scene.render.resolution_percentage=100;scene.view_settings.view_transform='AgX'
        bpy.context.preferences.filepaths.save_version=0;bpy.ops.wm.save_as_mainfile(filepath=str(art/('c20_medium.blend' if family=='medium' else 'station_modules.blend')))
        if '--render' in sys.argv or '--interiors-only' in sys.argv:
            for name,loc,look,scale,frame in views:
                if '--interiors-only' in sys.argv and not name.endswith('_interior'):continue
                scene.frame_set(frame);scene.camera=cameras[name]
                if name=='cabin_open':
                    for part,pivot in pivots.items():
                        if part.startswith('lp2') or part=='c20_escape':
                            for ob in pivot.children:ob.hide_render=True
                scene.render.filepath=str(art/(name+'.png'));bpy.ops.render.render(write_still=True)


if __name__=='__main__':
    if '--lp2-review' in sys.argv:
        pad();lp2_review()
    else:
        export()
        try:import bpy
        except ImportError:pass
        else:
            if '--lp2-only' not in sys.argv and '--c20-seats-only' not in sys.argv:blender_source()
