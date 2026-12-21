def tiecell(i,u,v,z,m):
    for _ in range(i):
        u,v=v,-u-1
    tile(u,v,z,m)

for k,(h,r) in enumerate(((100,74),(149,67),(196,59))):
    g('Titan | Radial load transfer %02d'%(k+1))
    for i in range(4):
        for d in (-1,1):
            a=3*d
            def T(u,v,z,m):
                tiecell(i,u if d>0 else -1-u,v,z,'gt_'+m)
            for v in range(27,r):
                for u in (2,3):
                    for z in (-2,1):
                        T(u,v,h+z,'power' if u==2 and z==1 else 'robust')
            nodes=list(range(29,r-5,6))+[r-3]
            for j,v in enumerate(nodes):
                for z in (-1,0):
                    for u in (2,3):
                        T(u,v,h+z,'steel')
                B(i,4.16*d,v+.5,h,.32,1.22,4.44,'uv' if j%3==0 else 'ivory')
                for z in (-1.52,1.52):
                    C(i,4.39*d,v+.5,h+z,.23,.22,'steel','X')
                B(i,a,v+.5,h+2.16,2.24,1.3,.32,'base')
                B(i,4.19*d,v+.5,h+1.99,.35,.67,.16,'amber')
                if j:
                    p=nodes[j-1]
                    z=(-1)**j*1.15
                    R(i,(a,p+.6,h+z),(a,v+.4,h-z),.56,'steel')
                for z in (-.53,.53):
                    C(i,4.65*d,v+.5,h+z,.31,.57,'ink','Y')
                    B(i,4.42*d,v+.5,h+z,.52,.3,.35,'steel')
            for z in (-.53,.53):
                C(i,4.65*d,(29+r-2)/2,h+z,.158,r-31,'copper','Y')
            for v,q in ((29,1),(r-3,-1)):
                B(i,a,v+.5,h,2.6,1.38,5.6,'base')
                for z in (-1,1):
                    R(i,(a,v+.5,h+z*2.62),(a,v+.5+q*5,h+z*1.78),.54,'ivory')
                B(i,4.47*d,v+.5,h,.24,1.64,3.6,'uv')
                B(i,4.61*d,v+.5,h,.07,.94,.22,'ice')
        for v in range(31,r-3,6):
            B(i,0,v+.5,h+1.48,4.14,.62,.68,'base')

g('Titan | Crown diagonal shear keys')
for i in range(4):
    for z in (195,197):
        R(i,(21,21,z),(48,48,z),.83,'base')
    for j in range(6):
        t=21+5*j
        B(i,t,t,196,1.55,1.55,3.15,'uv' if j in (0,5) else 'steel')
        z=(-1)**j
        R(i,(t,t,196+z),(min(t+5,48),)*2+(196-z,),.38,'steel')

g('Titan | Open extension splice')
for i in range(4):
    for u in range(-6,6):
        for v in (26,27,28):
            tiecell(i,u,v,251,'gt_robust' if v!=27 else 'gt_steel')
    for u in (-5,-3,3,5):
        B(i,u,29.13,251.5,1.43,.26,1.38,'ivory')
        C(i,u,29.34,251.5,.32,.24,'base','Y',8)
        C(i,u,29.49,251.5,.17,.1,'steel','Y',6)
