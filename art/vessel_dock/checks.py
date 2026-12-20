"""Offline design checks only. No Minecraft process or loaded world."""
from pathlib import Path
from layout import hull, port, RCS
import numpy as np
import json, math
HERE=Path(__file__).resolve().parent
def allocation(com, disabled=()):
    # Positive throttle is a reaction against the local exhaust vector.
    cols=[]
    for p,n in RCS.items():
        if p in disabled: continue
        force=-np.array(n)
        cols.append(np.r_[force,np.cross(np.subtract(p,com),force)])
    A=np.array(cols).T.astype(float)
    rank=int(np.linalg.matrix_rank(A))
    # Reference manifold has identical opposing nozzles. For arbitrary layouts
    # use a bounded solver, not this symmetric common offset shortcut.
    if len(cols)!=12:return rank, np.min(A,axis=1).tolist()
    assert np.allclose(A.sum(axis=1),0)
    W=np.c_[np.eye(6),-np.eye(6)]
    U=np.linalg.pinv(A)@W
    U-=np.minimum(0,U.min(axis=0))
    assert np.max(abs(A@U-W))<1e-8
    return [round(float(1/d),4) for d in U.max(axis=0)[:6]]
def ease(x):
    x=min(max(0,x),1)
    return x*x*x*(10+x*(-15+6*x))
def altitude(age,half,start):
    # 64 ticks in occupied airspace. Stop at top during context readiness checks.
    return start+(384-start)*ease(age/64)+(6000-384)*ease((age-64)/(half-64))
def trip(duration,reverse,late):
    y0,y1=(176,128) if reverse else (128,176)
    h=duration//2
    ys=[]
    for t in range(duration+late+1):
        if t<h:y=altitude(t,h,y0)
        elif t<h+late:y=6000
        else:y=altitude(duration+late-t,h,y1)
        ys.append(y)
    assert ys[0]==y0 and ys[-1]==y1 and max(ys)==6000
    assert min(np.diff(ys[:h+1]))>=0 and max(np.diff(ys[h:]))<=0
    assert all(y==6000 for y in ys[h:h+late+1])
    return round(float(max(abs(np.diff(ys)))),3)
def sample_ports():
    # Separate maximum rotating queue and translation only final lane.
    # Occupied hull surfaces include half-block corners about origin.
    result={}
    for name,dims in [('IV base',(9,9,-6,4)),('IV expanded',(15,15,-6,7)),('LuV',(19,19,-6,13)),
                      ('ZPM',(23,23,-6,19)),('UV',(27,27,-6,25)),('UHV',(31,31,-6,31))]:
        w,h,a,b=dims
        radius=math.sqrt((w/2)**2+(h/2)**2+(max(abs(a),b)+.5)**2)
        z=math.ceil(radius+3.5)
        # retractable arms reach z=-2.9; must not extend before settling
        assert z-radius>0
        result[name]=dict(radius=round(radius,3),holdZ=z,lane=w+4)
    return result
def design():
    ship=hull()
    unit=np.mean(list(ship),axis=0)
    load=(np.array([2,0,6])*180+unit*len(ship))/(len(ship)+180)
    r,negative=allocation((0,0,-1),[(0,4,-4),(0,4,2)])
    assert r==6 and negative[1]==0 # rank alone misses loss of downward thrust
    assert not set(ship).intersection(port())
    # verify the continuous straight sweep against block occupancy by checking all discrete
    # contacts (unit grid, no rotation). An artificial block must reject the same approach.
    def clear(obs):
        return not any((x,y,z+dz) in obs for x,y,z in ship for dz in range(13))
    assert clear(port()) and not clear(set(port())|{(0,0,13)})
    result={'baseCOM':unit.round(4).tolist(),'testPayloadCOM':load.round(4).tolist(),
            'axisResponseAtOrigin':allocation((0,0,-1)),'axisResponseEqualCellMass':allocation(unit),
            'axisResponseTestPayload':allocation(load),'ports':sample_ports(),'trips':[]}
    for duration in (3000,2100,1500,1000,320):
        peaks=[trip(duration,back,late) for back in [True,False] for late in [0,40,200]]
        result['trips'].append(dict(ticks=duration,peakBlocksPerTick=max(peaks)))
    print(json.dumps(result,indent=2))
    (HERE/'checks.json').write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':design()
