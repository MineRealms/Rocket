def gt(i,u,v,z,m):
    x,y=((u,v),(v,-u-1),(-u-1,-v-1),(-v-1,u))[i]
    tile(int(x),int(y),int(z),m)

_ab,_ac,_ar,_as,_agt=B,C,R,S,gt
for i in range(4):
    _du=.5+(.5,-.5,-.5,.5)[i]
    _dv=-.5+(.5,.5,-.5,-.5)[i]
    def _adapt(fn):
        def mapped(i,u,v,*args,**kw):
            return fn(i,_du-u,v+_dv,*args,**kw)
        return mapped
    B,C,S=map(_adapt,(_ab,_ac,_as))
    def R(i,p,q,*args,**kw):
        def tr(t):
            return (_du-t[0],t[1]+_dv,t[2])
        return _ar(i,tr(p),tr(q),*args,**kw)
    def gt(i,u,v,z,m):
        return _agt(i,int(_du-u-1),int(v+_dv),z,m)
    g('Access Load Transfer')
    for a in (1,-1):
        for u in (7,9):
            x=u if a==1 else -u-1
            for z in range(31):
                gt(i,x,87,z,'gt_robust' if z%6<2 or z>28 else 'gt_frame')
            p=x+.5
            for z in (0,29):
                gt(i,x,86,z,'gt_robust')
            R(i,(p,87,25),(p,82,30.8),.44,'base')
            B(i,p,84.6,30.65,.78,5.1,.64,'steel')
            B(i,p,86.67,15.5,.38,.48,30.8,'base')
            for z in range(2,30,6):
                B(i,p,86.52,z,.76,.62,.48,'uv')
                C(i,p,86.16,z,.13,.16,'steel','Y',8)

    g('Service Shaft')
    for d in (-1,1):
        x=8.5+d*.91
        B(i,x,85.68,15.5,.24,.31,31,'steel')
        B(i,x,85.49,15.5,.12,.09,30.6,'uv')
        for z in range(0,30,5):
            B(i,x,86.22,z+.28,.41,1.52,.38,'uv')
            B(i,x,85.42,z+2.55,.085,.064,3.94,'white')
            B(i,x,86.26,z+1.32,.15,1.03,1.62,'ink')
            R(i,(x,85.72,z+2.08),(x,86.8,z+4.9),.145,'steel')
            for j in range(3):
                B(i,x,85.433,z+.15+j*.125,.32,.073,.085,
                  'gold' if j!=1 else 'black')
        for v in (85.6,87.84):
            B(i,x,v,32.61,.12,.12,1.22,'uv')
        for z in (32.52,33.2):
            B(i,x,86.72,z,.105,2.38,.11,'steel')
        B(i,x,86.72,32.12,.13,2.33,.2,'gold')
    for z in (33.09,33.34):
        B(i,8.5,87.84,z,1.94,.11,.105,'uv')
    S(i,8.5,88.012,32.53,'M%02d'%(i+1),.29,'white')

    g('Cryogenic Power Riser')
    for z in range(31):
        gt(i,-9,87,z,'gt_power' if z%4==0 else 'gt_robust')
    for x in (-9.36,-9.02,-8.68):
        B(i,x,85.97,15.5,.195,.34,31,'copper')
        for z in range(2,31,5):
            for h in (-.22,0,.22):
                C(i,x,85.97,z+h,.163,.136,'ivory')
    for x,r in ((-8.09,.29),(-7.43,.19)):
        C(i,x,86,15.5,r,31,'steel','Z',24)
        for z in range(2,31,5):
            C(i,x,86,z,r+.075,.48,'ivory')
            C(i,x,86,z,r+.089,.11,'teal')
            C(i,x,86,z+.31,r+.045,.09,'ice')
    for z in range(2,31,5):
        B(i,-8.5,86.55,z,2.86,.34,.43,'base')
        B(i,-8.5,85.51,z-.57,2.77,.16,.19,'uv')

B,C,R,S,gt=_ab,_ac,_ar,_as,_agt
_marked=set()
g('Concourse Dispatch')
for i,T,Z,num in LANES:
    m='ice' if num%2 else 'amber'
    x=T+(3.5 if i in (0,3) else -3.5)
    y=57.5 if i<2 else 56.5
    gt(i,int(x-.5),int(y-.5),32,'gt_control')
    B(i,x,y,33.075,1.12,1.06,.14,'ivory')
    B(i,x,y-.2,33.42,.97,.22,.64,'ink')
    B(i,x,y-.075,33.43,.85,.045,.48,'glass')
    S(i,x,y-.044,33.43,('P' if num%2 else 'C')+'-%02d'%num,.21,m)
    B(i,x,y+.34,33.174,.79,.09,.055,m)
    d=1 if T>0 else -1
    for u in range(-8+2*d,17*d,3*d):
        for k in (-1,1):
            R(i,(u,65,32.036),(u-d*.58,65+k*.39,32.036),.069,m)
    for v in (63,60,57):
        for k in (-1,1):
            R(i,(T,v,32.04),(T+k*.42,v+.59,32.04),.077,m)
    if i not in _marked:
        _marked.add(i)
        _shaft=-8+(.5,-.5,-.5,.5)[i]
        for v in (76,73,70,67):
            for k in (-1,1):
                R(i,(_shaft,v,32.04),(_shaft+k*.43,v+.62,32.04),.078,'white')
