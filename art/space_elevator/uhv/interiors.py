for i,T,Z,num in LANES:
    pax=num%2
    for d in (-1,1):
        def P(x,y,h,a,b,c,m,f=.018):
            B(i,T+d*x,y,Z+h,a,b,c,m,f)
        def D(x,y,h,r,l,m,axis='Z'):
            C(i,T+d*x,y,Z+h,r,l,m,axis,12)
        def L(x,y,h,X,Y,H,w,m):
            R(i,(T+d*x,y,Z+h),(T+d*X,Y,Z+H),w,m)
        def A(x,y,h,t,k,m):
            S(i,T+d*x,y,Z+h,t,k,m)
        def Q(x,y,h,m):
            G(i,int(T+x if d>0 else T-x-1),y,int(Z+h),m)
        col='ice' if pax else 'amber'
        for x,w,m in ((2.73,.055,'steel'),(2.89,.085,col),(3.08,.035,'ink')):
            P(x,40.91,2.009,w,14.78,.018,m,.004)
        for y in range(35,49,2):
            P(1.58,y-.36,2.007,1.99,.028,.014,'steel',.003)
            P(2.46,y-.47,2.015,.19,.045,.018,col,.003)
        if pax:
            # Recessed service spine and overhead luggage galleries
            for y in range(35,47):
                Q(6,y,6,('uvh','vent','cold','zpm')[y%4])
                Q(5,y,6,('mk3','cpu','vent','uvh','control','vent')[y%6])
            for x,h,w,t,m in ((6.42,5.01,1.76,.105,'base'),
                               (5.56,5.12,.085,.23,'steel'),
                               (5.51,5.16,.034,.058,'ice'),
                               (5.32,5.91,.19,.13,'ivory')):
                P(x,40.78,h,w,11.55,t,m)
            for j,y in enumerate((35.22,37.84,40.46,43.08,45.7)):
                P(6.43,y,5.55,1.72,.078,.91,'steel')
                L(5.55,y,5.09,5.19,y,5.92,.075,'ivory')
                if j<4:
                    P(6.35,y+1.26,5.42,1.23,1.93,.68,('ink','teal','base','uv')[j],.09)
                    for a in (.63,1.87):
                        P(6.35,y+a,5.43,1.26,.085,.71,'steel')
                    P(5.71,y+1.25,5.46,.065,.38,.085,'black')
            # Suspended hand grips
            P(5.16,40.48,5.05,.085,10.62,.085,'steel')
            for y in (35.5,37,38.5,42,43.5,45):
                P(5.16,y,5.45,.065,.076,.81,'steel')
                P(5.16,y,4.82,.065,.095,.44,'copper')
                for a in (-1,1):
                    L(5.16,y,4.63,5.16,y+a*.185,4.32,.05,'gold')
                D(5.16,y,4.32,.043,.39,'ink','Y')
            # Twin portal grab frames, clear sightline along center
            for y in (37.1,43.65):
                for a in (-1,1):
                    v=y+a*1.02
                    D(3.4,v,3.48,.055,2.94,'steel')
                    D(3.4,v,2.09,.145,.16,'base')
                    D(3.4,v,3.42,.072,.75,'teal')
                    L(3.4,v,4.94,3.4,v-a*.24,5.21,.108,'steel')
                P(3.4,y,5.21,.11,1.61,.11,'steel')
                P(3.4,y,3.07,.085,2.03,.085,'steel')
                P(3.4,y,3.14,.095,1.94,.045,'gold')
            # Fare validators
            for h,m in ((2,'zpm'),(3,'control')):
                Q(4,40,h,m)
            P(4.5,40.5,4.13,1.09,1.1,.26,'ivory')
            P(4.5,41.065,3.66,.87,.126,.86,'ink')
            P(4.5,41.135,3.74,.73,.027,.49,'glass')
            A(4.5,41.157,3.79,'TRANSIT',.124,'ice')
            P(4.5,41.16,3.39,.45,.08,.055,'ice')
            P(3.95,40.5,3.84,.094,.84,.34,'teal')
            # Aft avionics and door-side power cabinets
            for h,m in enumerate(('robust','zb','cpu','vent'),2):
                Q(4,34,h,m)
            for x in (5,6):
                for h in range(2,7):
                    Q(x,47,h,('zpm','ub','pall','vent','uvh')[h-2] if x==6 else
                      ('robust','power','assembly','cpu','mk3')[h-2])
            P(5.97,33.86,4.38,1.8,.72,4.49,'base')
            for h in (3.12,4.29,5.46):
                P(5.97,34.25,h,1.59,.12,.96,'ivory')
                P(5.97,34.33,h,1.34,.053,.73,'glass')
                for a in range(3):
                    P(5.86,34.365,h+.19-a*.18,.88-a*.16,.022,.041,'ice')
            P(4.12,35.04,4.04,.075,.09,3.78,'white')
            P(5.08,48.045,4.47,.105,.1,4.67,'uv')
        else:
            for x,m in ((3.39,'steel'),(3.77,'gold')):
                P(x,40.89,2.094,.135,14.69,.18,m)
            for j,y in enumerate((34,39,44)):
                H=(4,3,4)[j]
                for x in range(4,7):
                    for v in range(y,y+4):
                        for h in range(H):
                            Q(x,v,2+h,('ub','coil','uvh','pall','mk2','power','zb','cold')[(x+v+h+3*j)%8])
                for v in (y+.09,y+3.91):
                    P(3.93,v,2+H/2,.16,.18,H+.08,'steel')
                    P(3.66,v,2.28,.68,.42,.29,'base')
                    D(3.55,v,2.49,.13,.19,'gold')
                for h in (2.14,1.86+H):
                    P(3.88,y+2,h,.15,4.06,.19,'uv')
                    P(5.5,y+4.06,h,3.08,.14,.18,'steel')
                L(3.84,y+.19,2.29,3.84,y+3.81,1.71+H,.105,'steel')
                P(5.5,y+4.09,3.48,2.23,.12,.69,'ink')
                A(5.5,y+4.164,3.49,'UHV / C0'+str(j+1),.29,'amber')
                P(3.78,y+2,2.39,.09,1.16,.082,'amber')
