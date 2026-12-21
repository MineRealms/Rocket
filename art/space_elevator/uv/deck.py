g('Transfer Structure')
for x in (3.5,10.5,22.5,29.5):
    b(x,16.5,7.69,.72,29,.62,'base')
    b(x,16.5,7.39,.9,29,.12,'steel')
    for y in (6.5,16.5,26.5):
        b(x,y,6.95,1.2,1.5,1.9,'ink',.12)
        for z in (6.18,7.65):
            b(x,y,z,1.55,1.85,.3,'steel')
for y in (6.5,16.5,26.5):
    b(16.5,y,7.7,30,.65,.6,'ink')
    b(16.5,y,7.4,30,.85,.12,'steel')

g('Recessed Thermal Belt')
for swap in (0,1):
    for d in (1,-1):
        def P(u,t,z):
            a=16.5-d*(15-t)
            return (a,u,z) if swap else (u,a,z)
        def B(u,t,z,w,h,l,m):
            b(*P(u,t,z),*((h,w) if swap else (w,h)),l,m)
        for z in (6.18,7.83):
            B(16.5,0,z,30.8,.95,.34,'base')
            B(16.5,-.5,z,30.6,.08,.12,'steel')
        for i in range(6):
            u=1.5+6*i
            B(u,0,7,1.04,1.18,2,'ink')
            B(u,-.6,7,.67,.16,1.6,'uv')
            B(u,-.7,7.45,.45,.06,.12,'ice')
            if i==5: continue
            u+=3
            B(u,.12,7,4.8,.56,1.44,'black')
            for k in range(6):
                B(u,-.23,6.46+k*.21,4.28,.22,.095,'steel')
            for a in (-1,1):
                rail(P(u+a*2.44,-.43,6.3),P(u+a*1.65,-.43,7.7),.19,'base')
                B(u+a*2.25,-.4,7.61,.32,.15,.16,'gold')

g('Upper Deck')
X=(7.5,13.5,19.5,25.5)
for i in range(33):
    for j in range(33):
        if 15<=i<18 and 2<=j<5: continue
        if (10<=j<15 or 18<=j<23) and any(abs(i+.5-x)<2.5 for x in X):
            continue
        tile(i,j,8,'armor' if i in (0,32) or j in (0,32) else 'deck')

g('Docking Sumps')
for x in X:
    for y in (12.5,20.5):
        b(x,y,8.1,5,5,.2,'ink',.015)
        b(x,y,8.185,4.45,4.45,.03,'base',.01)

g('Fall Protection')
def fence(x,y,X1,Y1,n):
    for i in range(n+1):
        t=i/n
        a=x+(X1-x)*t
        h=y+(Y1-y)*t
        b(a,h,9.54,.115,.115,1.08,'steel')
        b(a,h,9.1,.24,.24,.2,'ink')
        b(a,h,10.05,.15,.15,.13,'gold')
    for z,w,m in ((9.46,.065,'base'),(10.02,.095,'steel')):
        rail((x,y,z),(X1,Y1,z),w,m)
for a in (.16,32.84):
    fence(a,.16,a,32.84,11)
    fence(.16,a,32.84,a,11)
for a in (14.86,18.14):
    fence(a,1.86,a,4.91,2)
fence(14.86,1.86,18.14,1.86,2)
s(16.5,1.12,9.017,'LIFT  /  02',.42,'ivory','UP')

g('Wayfinding')
def line(x,y,w,h,m):
    b(x,y,9.018,w,h,.035,m,.008)
line(16.5,5.68,.14,1.36,'ice')
line(16.5,6.35,30.8,.105,'ice')
line(16.5,25.62,30.8,.105,'amber')
for x in (1.1,31.9):
    line(x,10.95,.105,9.3,'ice')
    line(x,20.6,.105,10.1,'amber')
    for y in (8,12,16,20,24):
        line(x+.22,y,.085,.68,'ivory')
for x in (10.5,16.5,22.5):
    for y in (12.5,20.5):
        fence(x,y-2.25,x,y+2.25,2)
for x in (7.5,25.5):
    s(x,16.5,9.02,'SERVICE',.4,'ivory','UP')

g('Boarding Gates')
for i,x in enumerate(X):
    for d,y,low,m,face in ((-1,10,8.5,'ice','S'),(1,23,24.5,'amber','N')):
        num='%02d'%(i*2+(1 if d<0 else 2))
        L=3.65 if d<0 else 2.62
        line(x,y+d*L/2,.115,L,m)
        for a in (-1,1):
            line(x+a*1.42,y+d*1.08,.065,2.16,'ivory' if d<0 else 'gold')
            line(x+a*1.88,y+d*.14,1.12,.18,'gold')
            for k in range(3):
                line(x+a*(1.51+k*.34),y+d*.14,.14,.19,'ink')
            b(x+a*1.43,y+d*.22,9.47,.17,.22,.94,'ink')
            b(x+a*1.43,y+d*.22,9.92,.18,.23,.15,m)
            for k in range(2):
                h=y+d*(.77+k*.55)
                rail((x+a*.35,h+d*.23,9.04),(x,h,9.04),.06,m)
        q=x+2
        b(q,low,9.12,.76,.68,.24,'steel')
        b(q,low,9.83,.55,.46,1.5,'ink',.065)
        b(q,low,10.38,.83,.56,.84,'base',.065)
        b(q,low+d*.29,10.4,.72,.055,.68,'black')
        s(q,low+d*.33,10.47,num,.39,'white',face)
        b(q,low+d*.33,10.18,.51,.05,.055,m)
        b(q,low+d*.29,9.83,.46,.21,.24,'uv')
        b(q,low+d*.41,9.83,.26,.035,.09,m)
        b(q,low,10.83,.77,.45,.075,m)
        if d<0:
            s(x-.83,7.69,9.025,num,.54,'ivory','UP')
        else:
            for k in range(4):
                line(x-2.23+k*.22,24.9,.115,.56,'gold')

g('Utility Skids')
for x,name,col in ((6,'EXTRACT','ice'),(16.5,'MINING','amber'),(27,'ASSEMBLY','violet')):
    b(x,29.2,9.21,7.5,5.35,.42,'ink',.09)
    b(x,29.2,9.45,7.28,5.15,.15,'steel')
    for a in (-1,1):
        b(x+a*3.44,29.2,9.59,.26,5.2,.22,'uv')
        for y in (26.83,31.54):
            b(x+a*3.45,y,9.47,.48,.48,.88,'base')
            b(x+a*3.45,y,9.93,.42,.42,.12,'gold')
    q=x-2.31
    b(q,28.5,10.62,1.88,3.67,2.2,'base',.1)
    b(q,26.64,10.5,1.64,.12,1.62,'ink')
    for k in range(5):
        b(q,26.55,9.96+k*.23,1.42,.12,.17,'steel')
    b(q,26.53,11.48,1.98,.2,.53,'uv')
    s(q,26.41,11.48,name,.265,'white')
    b(q,26.45,11.13,1.5,.08,.065,col)
    for a in (-1,1):
        b(q+a*.72,26.45,10.19,.1,.11,.62,'gold')
    b(x,31.37,10.05,6.45,.54,1.05,'base')
    for a in (-1,0,1):
        c(x+a*.48,31.68,10.09,.17,.25,'copper','Y')

g('Triple Extraction')
for x in (5.55,7.02,8.49):
    c(x,29.28,11.07,.67,2.91,'ivory')
    for z in (9.76,10.16,12.04,12.46):
        c(x,29.28,z,.72,.16,'teal' if z in (10.16,12.04) else 'steel')
    c(x,29.28,12.64,.44,.23,'base')
    c(x,29.28,12.91,.17,.36,'copper')
    b(x,28.599,11.11,.095,.045,1.31,'ice')
    rail((x,28.8,9.85),(x,27.48,9.85),.21,'copper')
rail((5.55,29.28,13.08),(8.49,29.28,13.08),.24,'copper')
b(7.02,27.47,9.91,4.21,.45,.65,'teal')

g('Ore Hopper')
x=17.52
b(x,29.55,10.15,3.55,2.64,1.25,'base')
b(x,29.55,10.93,4.2,2.98,.46,'ink')
for a in (-1,1):
    b(x+a*2.03,29.55,11.32,.2,3.1,.54,'gold')
    b(x,29.55+a*1.45,11.32,4.24,.2,.54,'gold')
    for h in (-1,1):
        rail((x+a*1.44,29.55+h*.91,9.64),(x+a*2.04,29.55+h*1.44,11.43),.23,'steel')
for k in range(10):
    b(x-1.8+k*.4,29.55,11.26,.135,2.8,.16,'steel')
b(x,27.45,9.77,2.25,1.82,.45,'black')
for k in range(6):
    c(x,26.73+k*.27,10,.13,2.14,'steel','X',10)
for k in range(5):
    c(x-.73+k*.35,27.08+(k%2)*.42,10.24,.22,.31,'copper' if k%2 else 'base','Z',6)

g('Assembly Manipulator')
b(28,27.74,9.84,3.55,1.84,.62,'base')
b(28,27.74,10.19,3.36,1.68,.12,'steel')
b(27.6,27.74,10.52,1.12,.93,.56,'ivory')
b(27.6,27.74,10.82,.73,.62,.09,'uv')
c(29,30,9.91,.85,.78,'ink')
c(29,30,10.39,.68,.25,'gold')
A=(29,30,10.68)
B=(28.58,30.1,12.63)
C=(27.6,27.74,12.08)
for p,q in ((A,B),(B,C)):
    rail(p,q,.48,'gold')
for p in (A,B,C):
    c(*p,.36,.72,'base','X')
    c(p[0]+.38,p[1],p[2],.22,.08,'ivory','X')
c(27.6,27.74,11.65,.19,.74,'steel')
b(27.6,27.74,11.28,.88,.36,.22,'ink')
for a in (-1,1):
    b(27.6+a*.39,27.74,11.04,.13,.28,.43,'gold')
