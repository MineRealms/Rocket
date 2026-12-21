g('KEPLER | Flight Operations')
def flight_deck():
    i=2
    def p(*a): B(i,*a)
    def r(*a): R(i,*a)
    def label(u,v,h,t,z,m='white'):
        s(-u,-v,h,t,z,m,'N')
    for u,w,v,d,h in [(31,42,59.9,7.8,57),(31,34,53.5,5,53)]:
        p(u,v,h-.52,w,d,.86,'base')
        p(u,v,h-.085,w,d,.17,'steel')
        for y in (v-d/2+.18,v+d/2-.18):
            p(u,y,h-.51,w,.29,.58,'ink')
            p(u,y-.153,h-.36,w,.035,.085,'gold')
    for x in (12,50):
        for j in range(32):
            y=46.15625+j*.3125
            z=49+(j+1)*.25
            p(x,y,z-.14,3.8,.314,.28,'steel',.012)
            if j%4==3:p(x,y-.13,z+.012,3.75,.05,.025,'gold',.005)
        for a in (x-1.84,x+1.84):
            for dz,m,w in [(-.28,'base',.34),(1,'steel',.09)]:
                r((a,46,49+dz),(a,56,57+dz),w,m)
            for j in range(6):
                r((a,46+j*2,49+j*1.6),(a,46+j*2,50+j*1.6),.095,'steel')
    for v,h in [(51,53),(56,57)]:
        for z in (.48,1.04):p(31,v+.09,h+z,34,.09,.085,'steel')
        for x in range(14,49,2):
            p(x,v+.09,h+.52,.105,.13,1.04,'base')
            p(x,v+.09,h+1.06,.15,.15,.1,'gold')
    for x in range(15,48,4):
        for v,n in [(52,3),(56,7),(62,7)]:
            for j in range(n):
                for a in (x,x+1):
                    G(i,a,v,49+j,('robust','vent','power','zpm','steel','cold','control')[j])
        r((x+1,57,52),(x+1,61.8,55.9),.32,'steel')
    for k,x in enumerate(range(18,49,6)):
        m='amber' if k<3 else 'ice'
        for v,h in [(62,57),(54.6,53)]:
            if x==48 and h==53:continue
            def q(a,d,z,*args):p(x+a,v+d,h+z,*args)
            for a in (-2,1):
                G(i,x+a,int(v),h,'control')
            q(0,.15,1.08,4.9,1.55,.2,'ivory')
            q(0,-.65,1.06,4.7,.06,.11,'uv')
            q(0,.51,1.8,4.65,.23,1.35,'ink')
            q(0,.382,1.8,4.39,.04,1.14,'glass')
            label(x,v-.35+ .7,h+2.13,'KPL  /  %02d     %s'%(k+1,'CARGO' if k<3 else 'TRANSIT'),.22,m)
            for j in range(5):
                a=-1.8+j*.9
                z=1.54+(.16 if j in (1,2) else 0)
                q(a,.335,z,.115,.04,.115,m)
                if j<4:
                    r((x+a,v+.333,h+z),(x+a+.9,v+.333,h+1.54+(.16 if j in (0,1) else 0)),.027,'teal')
            for a in (-1.55,0,1.55):
                q(a,-.19,1.205,1.24,.58,.055,'black')
                q(a,-.18,1.239,1.06,.39,.018,'glass')
                q(a,-.35,1.255,.72,.026,.015,m,.003)
            q(0,-1.81,.32,.55,.58,.64,'steel')
            q(0,-1.81,.67,1.18,1.04,.24,'carbon')
            q(0,-2.27,1.19,1.16,.23,1.27,'ivory')
            q(0,-2.12,1.25,.88,.14,1.02,'ink')
            q(0,-2.25,1.94,.68,.31,.33,'carbon')
            for a in (-.49,.49):
                q(a,-1.88,.96,.14,.88,.17,'base')
                r((x+a,v-2.1,h+1.7),(x+a*.65,v-1.75,h+.83),.085,'gold')
        p(x,48,64.57,.46,31.6,.82,'ivory')
        for y in (39,48,58):
            p(x,y,64.06,.66,6,.22,'ink')
            p(x,y,63.925,.38,5.6,.06,'white')
        for a in (-1,0,1):
            for j in range(5):
                G(i,x+a,33,49+j,('robust','cpu','assembly','vent','cold')[j])
        p(x,33.5,54.55,4,2.7,1.1,'ivory')
        S(i,x,34.87,54.55,'KEPLER   /   A%02d'%(k+1),.35,'ink')
        p(x,60,63.52,4.5,1.5,1.22,'base')
        for a in range(-4,5):p(x+a*.44,60,62.87,.29,1.23,.1,'steel')
    for y,m in [(42,'copper'),(42.6,'steel'),(55,'uv')]:
        p(31,y,63.74,42,.31,.34,m)
    for x in (21,39):
        for y in (56.8,60.8):p(x,y,63.83,.12,.12,2.34,'steel')
        p(x,58.8,62.05,.26,5,1.3,'ink')
        s(-x+.145,-58.8,62.06,'TITAN  /  %s'%('FREIGHT' if x==21 else 'PAX'),.4,'amber' if x==21 else 'ice','E')
flight_deck()
