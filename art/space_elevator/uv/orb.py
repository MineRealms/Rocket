g('UV Dock Armor')
for i,f in enumerate('SNEW'):
    a=i<2
    h=12 if a else 8
    d=(-1,1,1,-1)[i]
    def P(u,t,z):
        return (12.5+u,8.5+d*(8.5+t),z) if a else (12.5+d*(12.5+t),8.5+u,z)
    def B(u,t,z,w,l,k,m):
        b(*P(u,t,z),w if a else l,l if a else w,k,m)
    B(0,.06,5.5,2*h+1,.12,2.96,'ink')
    for z in (4.14,6.86):
        B(0,.17,z,2*h+1,.22,.24,'steel')
    for u in range(-h,h,4):
        q=u+2
        B(q,.16,5.64,3.88,.18,2.04,'ivory')
        B(q,.27,6.36,3.78,.06,.44,'uv')
        B(q,.21,4.44,3.72,.15,.22,'uv')
        for j in (-1,1):
            B(q+j*1.7,.29,5.49,.16,.08,1.16,'steel')
            B(q+j*1.7,.34,5.88,.12,.04,.22,'gold')
        if abs(q)>2:
            for k in range(5):
                B(q-.72+k*.36,.27,5.34,.19,.06,.64,'base')
            B(q,.28,5.9,1.66,.07,.065,'ice')
    B(0,.31,5.52,6.5,.12,1.48,'ink')
    B(0,.375,4.88,6.2,.04,.06,'violet')
    s(*P(0,.38,5.58),'UV  /  PORT  0'+str(i+1),.69,'white',f)
    for j in (-1,1):
        B(j*3.44,.31,5.5,.26,.16,2.4,'gold')
        B(j*h,.19,5.5,.48,.32,2.92,'ivory')
g('Transit Markings')
for y in (7.18,9.82):
    for x in (4.5,12.5,20.5):
        for j in (-1,1):
            b(x+j*2.44,y,1.012,2.78,.085,.02,'ivory',.005)
        b(x,y,1.013,1.86,.12,.022,'gold',.005)
for x in range(2,24):
    b(x,8.5,1.012,.54,.055,.02,'uv',.004)
