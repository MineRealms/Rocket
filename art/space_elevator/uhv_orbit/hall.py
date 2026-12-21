for i in range(4):
    def A(u,v,h,x,y,z,m,f=.025):
        B(i,u,v,h,x,y,z,m,f)
    def T(u,v,h,t,k,m):
        x,y=((u,v),(v,-u),(-u,-v),(-v,u))[i]
        s(x,y,h,t,k,m,('W','N','E','S')[i])
    g('KEPLER / Concourse '+str(i+1))
    for d in (-1,1):
        for a,w in ((16,15),(32,15),(46,11)):
            u=d*a
            A(u,58.26,33.9,w,.58,15.75,'base')
            for z,h,m in ((27.1,2.1,'ink'),(30,3.55,'carbon'),(35,6.2,'chalk'),(39.8,3.1,'steel')):
                A(u,58.62,z,w-.13,.26,h,m)
            A(u,58.81,31.82,w,.18,.19,'uv')
            if a==16:
                A(u,58.94,34.95,13.8,.5,5.55,'ink')
                A(u,59.22,34.95,13.43,.1,5.18,'glass')
                S(i,u,59.29,36.78,'KEPLER   /   DEPARTURES',.72,'white')
                for j,t in enumerate(('T 084     TITAN CORE     04     BOARDING',
                                      'K 211     HIGH ORBIT     08     12:45',
                                      'T 106     TRANSFER       02     13:10',
                                      'F 730     CARGO HUB      16     HOLD')):
                    S(i,u,59.3,35.65-j*.89,t,.47,('ice','white','white','amber')[j])
            else:
                S(i,u,58.79,35.7,'TITAN' if a==32 else 'UHV',1.8,'base')
                S(i,u,58.8,33.54,'ORBITAL  /  '+str(i+1)+'0'+str(a//10),.63,'uv')
        for a in (7,24,40,52):
            u=d*a
            A(u,58.87,34.1,1.44,1.76,16.3,'ink')
            A(u,59.81,34.3,1,.2,14.6,'steel')
            A(u,59.95,29.3,1.06,.13,2.65,'uv')
            A(u,62,40.86,1,7.6,.68,'base')
            R(i,(u,59.6,37.4),(u,63,40.7),.34,'steel')
        for a in (12,16,20):
            u=d*a
            for x in (u-1,u):
                for z,m in enumerate(('robust','control','cpu')):
                    G(i,x,60,26+z,m)
            A(u,61.1,28.27,1.79,.26,1.23,'ink')
            A(u,61.25,28.38,1.52,.07,.78,'glass')
            S(i,u,61.3,28.4,'CHECK IN',.235,'ice')
            A(u,61.32,27.56,1.84,.63,.14,'steel')
            A(u,60.5,29.11,2.08,1.14,.2,'ivory')
            A(u,61.09,29.1,1.75,.06,.09,'ice')
        for a in (29,35):
            u=d*a
            A(u,61.8,26.49,5.3,.52,.32,'steel')
            for x in (-2,2):
                A(u+x,61.8,26.25,.36,.83,.5,'base')
            for x in range(-2,3):
                A(u+x,61.88,26.75,.94,1,.24,'carbon',.08)
                A(u+x,61.43,27.25,.94,.24,1.14,'teal',.08)
        for x in range(42,50):
            for z,m in enumerate(('robust','power','coil','uvh','vent')):
                G(i,d*x-(d<0),60,26+z,m)
        u=46*d
        A(u,63.06,26.44,5.25,2.17,.77,'ink',.13)
        A(u,63.06,26.95,5.47,2.27,.55,'gold',.09)
        for x in (-2,2):
            for y in (-1,1):
                C(i,u+x,63.06+y,26.45,.42,.29,'black','Y',12)
                A(u+x,63.06+y*1.15,27,.56,.07,.15,'amber')
        for x in range(-2,2):
            for y in (62,63):
                G(i,u+x,y,27+1,'assembly')
        A(u,63,27.61,4.35,2.1,.79,'base')
        for x in (-2.85,2.85):
            A(u+x,64.57,26.69,.22,.24,1.38,'gold')
        A(u,64.57,27.26,5.9,.2,.2,'gold')
    for v,z,r,m in ((60.6,39.6,.46,'steel'),(61.78,39.6,.46,'teal'),(63,39.7,.32,'steel')):
        C(i,0,v,z,r,106,m,'X',12)
    for v in (64,64.55):
        A(0,v,39.89,106,.29,.55,'copper')
    for u in (-52,-40,-24,-7,7,24,40,52):
        A(u,62.38,39.73,.27,5.5,1.65,'base')
    for u in (-36,-11,11,36):
        A(u,68,41.74,.44,6.5,.4,'steel')
        for v in (65.5,70.5):
            A(u,v,37.23,.17,.17,9.5,'steel')
        A(u,68,32.35,.49,5.98,2.1,'ink')
        A(u-.26,68,33.26,.06,5.85,.13,'ice')
        T(u-.26,68,32.63,'>>  LIFTS  0'+str(i+1),.59,'white')
        T(u-.26,68,31.84,'TRANSFER   /   TITAN',.34,'ice')
    for v,m in ((64.85,'gold'),(65.33,'teal'),(70.68,'teal'),(71.1,'gold')):
        A(0,v,26.013,108,.13,.024,m,0)
    for u in range(-50,51,5):
        A(u,68,26.014,2,.085,.026,'steel',0)
        for d in (-1,1):
            for j in range(5):
                A(u-d*abs(j-2)*.24,68+d*1.42+(j-2)*.19,26.018,.43,.184,.033,'teal',0)
