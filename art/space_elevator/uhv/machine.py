for i in range(4):
    for j in range(3):
        g('Titan Hall %d - Process Banks'%i)
        y=71-9*j
        t=y+3.5
        H=15+3*j
        for d in (-1,1):
            p=d>0
            case='zpm' if p else 'uvh'
            cell='zb' if p else 'ub'
            light='amber' if p else 'ice'
            paint='gold' if p else 'uv'
            def U(x): return x if p else -x-1
            def D(x,v,z,a,b,h,m,f=.025):
                B(i,d*x,v,z,a,b,h,m,f)
            for k,(a,e,h) in enumerate(((6,10,8+2*j),(10,16,H),(16,21,22+2*j))):
                for x in range(a,e):
                    for v in range(y,y+7):
                        for z in range(h):
                            q=z%5
                            m=cell if p else 'coil'
                            if k==2: m='pall' if p else 'mk3'
                            if q==0: m=case
                            if q==4: m='power' if k else 'vent'
                            if (x==a or x==e-1) and v in (y,y+6):
                                m='robust' if z%4==0 else case
                            elif v==y+3 and x==a:
                                m=('control','cpu','assembly','vent','cold')[q]
                            elif v==y+6 and x==a+1:
                                m=('power','cpu','control','vent','assembly')[q]
                            if z==0: m='robust'
                            if z==h-1: m=('cold','mk2','mk3')[k]
                            G(i,U(x),v,z,m)
                w=e-a
                x=(a+e)/2
                D(x,t,h+.12,w-.16,6.8,.24,'base')
                for l in (a+.32,e-.32):
                    D(l,y+7.13,h/2,.45,.26,h-.22,'ink')
                    D(l,y+7.29,h/2,.23,.09,h-.65,'ivory')
                for z in range(1,h-1,5):
                    D(x,y+7.17,z,w-.3,.38,.32,'steel')
                    D(x,y+7.39,z,w-.7,.09,.13,light)
                    D(a+.34,y+7.38,z+.55,.52,.24,.63,paint)
                D(x,y+7.25,h-1.08,w-.35,.55,1.35,'ink')
                D(x,y+7.55,h-.55,w-.6,.08,.14,'uv')
                S(i,d*x,y+7.56,h-1.16,
                  ('ZPM  /  ' if p else 'UV  /  ')+str(j+1)+chr(65+k),.39,'white')
                for v in (y+.32,y+6.68):
                    D(a-.14,v,h/2,.28,.5,h-.2,'base')
                    D(a-.31,v,h/2,.12,.27,h-.65,'ivory')
                    for z in range(2,h,5):
                        D(a-.39,v,z,.17,.48,.54,paint)
                for z in range(4,h,5):
                    D(a-.16,t,z,.32,6.45,.38,'ink')
                    D(a-.35,t,z,.09,5.63,.105,light)
                for n in range(3):
                    v=y+1.5+n*2
                    x=a+1.15
                    z=h+.24
                    D(x,v,z+.26,1.18,1.18,.52,'steel',.035)
                    D(x,v,z+.95+n*.145,.86,.86,.86+n*.29,'ivory',.055)
                    D(x,v,z+1.49+n*.29,.78,.78,.22,paint,.025)
            for v in (y+1.38,y+5.62):
                D(5.76,v,2.38,.47,.74,4.52,'ink')
                D(5.48,v,2.55,.14,.53,3.8,'steel')
                for z in (1,1.45,3.65):
                    D(5.37,v,z,.1,.38,.19,light)
            D(5.8,t,2.4,.41,2.65,2.27,'base')
            D(5.55,t,2.63,.14,2.34,1.27,'black')
            for n in range(7):
                D(5.46,t-.88+n*.29,2.32+.045*(n%4),
                  .06,.16,.37+.09*(n%4),light,.008)
            for v in (y+.9,y+6.1):
                R(i,(d*9.58,v,H-4),(d*5.35,t,H+2.42),.34,'steel')
            for v in (t-.85,t+.85):
                D(13,v,H+.48,1.24,1.24,.48,'copper',.035)
                D(13,v,H+1.55,1.12,1.12,1.66,'ivory',.055)
                D(13,v,H+2.54,1.32,1.32,.32,'uv',.03)
            for x in (17.5,19.5):
                for v in (y+1,y+6):
                    D(x,v,26.9,1.22,1.25,5.8,'ink')
                    D(x,v+.66,27,.73,.13,5.42,'steel')
        g('Titan Hall %d - Overhead Transfer'%i)
        for x in range(-14,14):
            G(i,x,y+3,H+3,'power' if x%4 else 'coil')
        for d in (-1,1):
            B(i,0,t+d*.91,H+3.37,27.8,.55,.69,'copper')
            B(i,0,t+d*1.25,H+3.38,28,.2,1.36,'base')
            B(i,0,t+d*1.39,H+3.63,27.6,.1,.14,'ice')
        for x in range(-12,13,4):
            B(i,x,t,H+3.33,.34,3.05,1.69,'ivory')
            B(i,x,t,H+2.44,.24,2.62,.12,'white')
        B(i,0,t+1.63,H+3.38,6,.29,1.43,'uv')
        S(i,0,t+1.8,H+3.38,'TITAN   //   BUS  0%d'%(j+1),.47,'white')
    g('Titan Hall %d - Visitor Spine'%i)
    for d in (-1,1):
        B(i,d*4.68,66,.045,.58,27.965,.09,'steel',.012)
        for v in range(52,80):
            B(i,d*4.68,v+.5,.102,.15,.78,.024,
              'amber' if d>0 else 'ice',.005)
            if v%2==0:
                B(i,d*4.03,v+.5,.031,.13,.68,.062,'gold',.009)
