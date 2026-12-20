"""IA / IV-01. One unit per MC block. Run with Python 3 + numpy to verify the draft."""
import itertools, math, json, collections
from pathlib import Path
HERE=Path(__file__).resolve().parent
XY=[(x,y) for x in range(-4,5) for y in range(-4,5) if x*x+y*y<=20]
ring=[(x,y) for x,y in XY if x*x+y*y>12]
RCS={}
for side in (-1,1):
    for a in (-1,1):
        RCS[4*side,a,-1]=(side,0,0)
        RCS[0,4*side,-1+3*a]=(0,side,0)
        RCS[3*a,0,-1+5*side]=(0,0,side)
def hull():
    blocks={}
    for z in range(-6,5):
        for x,y in XY:
            r=max(abs(x),abs(y))
            if z==4 and r<=2:k='glass'
            elif z==-6 and r<=1:continue
            elif z==-6 and r==2:k='mate'
            elif z==-6 and abs(x)==3 and abs(y)==2:k='drive'
            elif z in (-6,4) or (x,y) in ring:k='frame'
            elif -5<=z<=-3 and r==2:k='machine'
            else:continue
            blocks[x,y,z]=k
    for p in RCS:
        assert blocks[p]=='frame'
        blocks[p]='rcs'
    for x,y,t in [(0,-2,'core'),(2,0,'import_item'),(-2,0,'export_item'),
                  (2,-1,'import_fluid'),(-2,-1,'export_fluid'),(0,2,'energy')]:
        assert blocks[x,y,-4]=='machine'
        blocks[x,y,-4]=t
    blocks[0,-1,2]='helm'
    blocks[0,-2,2]='base'
    blocks[0,-3,2]='base'
    return blocks

def port():
    # 13 x 11 x 5 stepped collar, three structural ribs and a 5 x 5 throat
    b={}
    for x,y,z in itertools.product(range(-6,7),range(-5,6),range(-12,-7)):
        r=max(abs(x),abs(y))
        if r<=1:continue
        if r==2:k='sleeve'
        elif abs(x)+abs(y)>9:continue
        elif max(abs(x)-1,abs(y))==5 and z%2==0:k='rib'
        elif abs(x)==6 and abs(y) in [0,2] or abs(y)==5 and abs(x) in [0,3]:k='rail'
        elif z==-10 and (x==0 or y==0 or abs(abs(x)-abs(y))<=1):k='web'
        elif abs(x) in (4,5) and abs(y)<=1:k='arm_base'
        else:continue
        b[x,y,z]=k
    for pos,t in [((0,2,-12),'controller'),((-2,0,-12),'export_item'),((2,0,-12),'import_item'),
             ((-2,-1,-12),'export_fluid'),((2,-1,-12),'import_fluid'),((0,-2,-12),'energy'),
             ((-1,-2,-12),'maintenance'),((1,-2,-12),'data')]:
        assert b[pos]=='sleeve'
        b[pos]=t
    return b

def check(b):
    seen=set()
    stack=[next(iter(b))]
    while stack:
        p=stack.pop()
        if p in seen:continue
        seen.add(p)
        for d in range(3):
            for sign in [-1,1]:
                c=list(p)
                c[d]+=sign
                if tuple(c) in b:stack.append(tuple(c))
    assert len(seen)==len(b),(len(seen),len(b),set(b)-seen)
    return dict(collections.Counter(b.values()))
def verify():
    import numpy as np
    a,b=hull(),port()
    assert all(max(map(abs,p))<=7 for p in a)
    assert len([p for p,k in a.items() if k=='glass'])==25
    assert not set(b).intersection(a)
    assert all((x,y,z) not in a and (x,y,z) not in b for x,y,z in itertools.product(range(-1,2),range(-1,2),range(-12,2)))
    assert all(tuple(np.add(p,n)) not in a for p,n in RCS.items())
    cols=[]
    for p,n in RCS.items():
        f=-np.array(n)
        cols.append(np.r_[f,np.cross(np.subtract(p,(0,0,-1)),f)])
    A=np.array(cols).T
    assert np.linalg.matrix_rank(A)==6 and not np.any(A.sum(1))
    # All twelve signed unit wrenches with nonnegative, bounded valve openings.
    U=np.linalg.pinv(A)@np.c_[np.eye(6),-np.eye(6)]
    U-=np.minimum(U.min(axis=0),0)
    assert np.allclose(A@U,np.c_[np.eye(6),-np.eye(6)]) and U.max()<=1
    # Test frame over the initial straight withdrawal and ascent, jaws stowed
    for t in range(0,13):
        assert not {(x,y,z+t) for x,y,z in a}.intersection(b)
    for t in range(0,30):
        assert not {(x,y+t,z+12) for x,y,z in a}.intersection(b)
    summary=dict(hull=len(a),hull_parts=check(a),dock=len(b),dock_parts=check(b),section=len(XY),ring=len(ring),rank=6,
                 max_duty=round(float(U.max()),5),directions=[dict(pos=p,normal=n) for p,n in RCS.items()])
    print(summary)
    def cells(b):return [[*p,k] for p,k in sorted(b.items())]
    (HERE/'layout.json').write_text(json.dumps(dict(summary=summary,ship=cells(a),station=cells(b)),separators=(',',':'))+'\n')
if __name__=='__main__':verify()
