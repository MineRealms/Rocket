for i in range(4):
    for x in range(-6,6):
        for y in range(55,59):
            for z in range(32,42):
                a=abs(2*x+1)//2
                m=('robust','pall','power','cpu','control','cpu','cold','vent','assembly','frame')[z-32]
                if a==5:m=('uvh','mk3','coil','ub')[z%4]
                elif y==58 and z in (40,41):m=('vent','cpu','power')[x%3]
                G(i,x,y,z,m)
        for y in (59,60):
            G(i,x,y,32,'deck')
            if x%3!=0:G(i,x,y,33,'assembly' if y==60 else 'control')
    B(i,0,59.16,37.45,11.86,.32,4.96,'ivory',.09)
    B(i,0,59.36,37.45,11.58,.14,4.68,'ink')
    B(i,0,59.45,37.45,11.34,.06,4.44,'black')
    B(i,0,59.5,38.53,11.12,.025,.035,'steel')
    lane_pairs = ((2,3),(1,8),(6,7),(4,5))
    lanes = lane_pairs[i] + lane_pairs[(i+2)%4]
    S(i,2.56,59.54,39.04,'TITAN   /   DEPARTURES',.42,'white')
    S(i,-3.87,59.54,39.04,'TO ORBIT',.34,'ice')
    for j,num in enumerate(lanes):
        h=38.08-j*.76
        passenger=bool(num%2)
        t='ice' if passenger else 'amber'
        code=('P' if passenger else 'C')+'%02d'%num
        kind='PASSENGER' if passenger else 'CARGO'
        flying=num in (2,5,8)
        state='IN FLIGHT' if flying else 'DOCKED'
        B(i,5.43,59.51,h,.075,.035,.43,t)
        S(i,4.66,59.54,h,code,.35,t)
        S(i,2.19,59.54,h,kind,.29,t)
        S(i,-.84,59.54,h,'ORBIT',.29,'white')
        S(i,-3.73,59.54,h,state,.29,t if flying else 'white')
        B(i,0,59.5,h-.35,10.96,.02,.025 if j==1 else .016,
          'steel' if j==1 else 'base')
    for x in (-5,-2,1,4):
        u=x+.5
        B(i,u,60.44,34.09,1.87,1.08,.18,'ivory')
        B(i,u,60.63,34.48,1.57,.22,.68,'ink')
        B(i,u,60.76,34.48,1.42,.06,.55,'black')
        num=lanes[(4-x)//3]
        code=('P' if num%2 else 'C')+'%02d'%num
        S(i,u,60.81,34.55,'LIFT  /  '+code,.135,'ice' if num%2 else 'amber')
        for k in range(5):
            B(i,u-.48+k*.24,60.81,34.32,.16,.03,.045,'amber' if k==4 else 'ice')
    for d in (-1,1):
        for u in (5.82,3.08):
            B(i,d*u,59.19,40.98,.16,.37,1.92,'uv')
        B(i,d*2.82,59.21,40.19,5.38,.43,.17,'white')
        def cell(a,y,z,m):
            G(i,a if d==1 else -a-1,y,z,m)
        for a in range(28,41):
            for y in range(55,60):
                for z in range(32,52):
                    if 33<=a<36 and 35<=z<47:continue
                    q=(a-28)%8
                    m=('zpm','zb') if a<34 else ('uvh','ub')
                    mat=m[1] if q in (1,2,3) else m[0]
                    if z%5==2:mat='mk2' if a<34 else 'mk3'
                    if z%5==1:mat='coil'
                    if z in (32,33,50,51):mat=('pall','power','vent','cold')[z%4]
                    if 33<=a<36:mat=('cpu','assembly','control')[a%3]
                    cell(a,y,z,mat)
        for a,label,t in ((30.5,'ZPM','ice'),(38.5,'UV','amber')):
            u=d*a
            for k in (-1,1):
                B(i,u+k*2.29,60.13,42,.32,.39,19.8,'ivory')
                B(i,u+k*2.29,60.36,42,.095,.08,19.26,'uv')
                for h in (34,39,44,49):
                    B(i,u+k*2.29,60.44,h,.44,.18,.36,'steel')
            for h in (36.5,41.5,46.5,51.5):
                B(i,u,60.13,h,4.22,.29,.31,'ink')
                B(i,u,60.31,h,3.86,.09,.085,t)
            B(i,u,60.21,48.62,3.96,.42,1.59,'base')
            S(i,u,60.45,48.86,label+'  /  %02d'%(i+1),.52,'white')
            S(i,u,60.45,48.26,'TRACTION  POWER',.24,t)
        for a in range(33,36):
            u=d*(a+.5)
            C(i,u,59.43,41,.29,12,'copper' if a==34 else 'steel')
            for h in range(36,47,2):
                C(i,u,59.43,h,.37,.19,'ink')
        for a in range(28,41):
            for z in (39,40):
                cell(a,60,z,'vent' if z==39 else 'cold')
            if a%3==1:
                R(i,(d*(a+.5),60,45),(d*(a+.5),66.5,40.6),.18,'steel')
                B(i,d*(a+.5),63.75,40.4,.24,5.5,.32,'base')
        B(i,d*34.5,66.4,40.12,12.86,.68,.46,'ivory')
        B(i,d*34.5,66.4,39.85,12.52,.47,.09,'white')
        for a in range(28,41):
            for z in range(32,35):
                cell(a,76,z,'control' if a<32 else 'robust')
            u=d*(a+.5)
            if a<32:
                cell(a,75,32,'assembly')
                cell(a,75,33,'cpu')
                B(i,u,75.48,34.38,.94,.77,.76,'ivory')
                B(i,u,75.06,34.38,.79,.09,.56,'black')
                B(i,u,75,34.45,.61,.04,.075,'ice')
                B(i,u,75,34.25,.36,.04,.06,'amber')
            else:
                B(i,u,75.92,33.5,.91,.14,2.83,'base')
                B(i,u,75.82,33.64,.72,.09,2.47,'steel')
                B(i,u,75.75,33.52,.14,.09,.35,'black')
                B(i,u,75.69,33.62,.08,.04,.06,'ice')
        for a in (28.2,40.8):
            for y in (61,64,67):
                C(i,d*a,y,32.55,.065,1.1,'steel')
            for h in (32.48,33.09):
                R(i,(d*a,61,h),(d*a,67,h),.085,'gold')
