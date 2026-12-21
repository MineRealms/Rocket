for i,T,Z,num in LANES:
    D=1 if T>0 else -1
    L='ice' if num%2 else 'amber'
    A='teal' if num%2 else 'gold'
    ID=('P' if num%2 else 'C')+f'{num:02d}'
    F='NESW'[i]
    def P(x,y,z):
        return (*((x,y),(y,-x),(-x,-y),(-y,x))[i],z)
    def B(x,y,z,w,h,t,m,v=.035):
        b(*P(x,y,z),*((w,h) if i%2==0 else (h,w)),t,m,v)
    def R(a,q,w,m):
        rail(P(*a),P(*q),w,m)
    def S(x,y,z,text,size,m):
        s(*P(x,y,z),text,size,m,F)
    def fence(a,q,y):
        n=max(1,round(abs(q-a)/3))
        for j in range(n+1):
            B(a+(q-a)*j/n,y,32.58,.125,.16,1.16,'steel')
        for z,w,m in [(32.15,.15,'ink'),(32.65,.07,'steel'),(33.16,.115,'ivory')]:
            R((a,y,z),(q,y,z),w,m)
    g('Concourse | Curtain Wall')
    for a,q,n in [(31,47,4),(50,75,5)]:
        x=D*(a+q)/2
        w=q-a
        B(x,79.12,43.5,w-.08,.24,10.96,'glass')
        for z in (38.22,48.78):
            B(x,79.54,z,w,.95,.42,'steel')
        for j in range(n+1):
            u=D*(a+j*w/n)
            B(u,79.68,43.5,.38,1.08,10.97,'base')
            B(u,80.26,43.5,.17,.16,10.48,'ivory')
            if j<n:
                z=38.6 if j%2 else 48.4
                R((u,79.94,z),(u+D*w/n,79.94,87-z),.29,'steel')
        B(x,80.27,53.42,w+.28,1.15,1.32,'ivory',.14)
        B(x,80.31,49.22,w,.85,.38,'uv')
        B(x,80.58,37.7,w-.2,1.32,.48,'base')
        B(x,81.27,37.72,w-1,.08,.105,'ice')
    B(D*62.5,80.24,51.05,14,.65,3.16,'ink')
    S(D*62.5,80.61,51.05,'UHV',2.66,'white')
    g('Concourse | Titan Portal')
    x=D*28
    B(x,78.6,43,2.18,2.7,22,'base',.19)
    B(x,80.03,42,1.32,.38,18,'ivory',.13)
    B(x,80.26,41,.3,.12,14,'uv')
    R((x,78.32,40),(D*20,78.32,47.5),1.05,'steel')
    if D<0:
        B(0,78.7,50.35,55,3.15,8.1,'ink',.32)
        B(0,80.47,50.55,52.8,.68,6.84,'uv',.24)
        S(0,80.86,50.6,'TITAN',6.05,'white')
        B(0,79.3,54.54,57,4,.65,'ivory',.16)
        B(0,80.37,46.68,51,.32,.16,'white')
        fence(-12.7,12.7,54.24)
        fence(-5.6,5.6,79.72)
    fence(D*10.5,D*26.6,79.72)
    fence(D*21.24,D*53.7,54.22)
    g('Platform | Trussed Canopies')
    for y in (60,74):
        for a in (-1,1):
            x=T+a*7.25
            B(x,y,36.36,.55,.68,8.72,'base')
            B(x,y,32.55,.91,.95,1.1,'steel')
            R((x,y,38),(x-a*3,y,40.75),.38,'ivory')
        for z in (40.65,42):
            B(T,y,z,16,.42,.35,'steel')
        for j in range(8):
            x=T-8+j*2
            z=40.77 if j%2 else 41.88
            R((x,y,z),(x+2,y,82.65-z),.19,'ivory')
    for a in (-1,1):
        B(T+a*5.21,67,42.38,5.68,17,.48,'ivory',.12)
        B(T+a*7.92,67,42.16,.47,17.3,.94,'uv')
        B(T+a*4,67,42.08,.22,16,.13,'white')
    B(T,67,42.28,4.7,16.96,.22,'glass')
    B(T,74,39.48,8,.54,1.88,'ink')
    S(T,74.31,39.5,ID+'  /  '+('TRANSIT' if num%2 else 'CARGO'),1.02,L)
    g('Platform | Boarding Thresholds')
    for a in (-1,1):
        x=T+a*3.53
        B(x,50.85,35.1,.93,1.46,6.2,'base',.13)
        B(x,51.6,35.06,.72,.22,5.78,'ivory')
        B(x,51.76,35.45,.24,.13,4.36,L)
        B(x,51.59,32.54,.88,.39,1.08,A)
        R((x,51.72,33.13),(x,54,33.13),.13,'steel')
        B(x,53.91,32.58,.17,.19,1.16,'base')
        B(T+a*2.83,62,32.018,.115,22,.032,A,.008)
        for j in range(6):
            c(*P(T+a*2.52,52+j*3.5,32.035),.115,.06,L)
    B(T,50.93,38.58,8.14,1.67,1.83,'ink',.16)
    B(T,51.81,39.34,7.75,.16,.24,L)
    S(T,51.82,38.48,ID,1.29,'white')
    B(T,51.84,37.91,1.56,.12,.12,L if Z==30 else 'red')
    g('Concourse | Waiting Bays')
    for j in range(5):
        x=D*(30+j*1.4)
        B(x,62,32.47,1.29,.76,.17,'ivory')
        B(x,62.34,32.94,1.28,.15,.8,'base')
        B(x,62,32.22,.26,.54,.44,'steel')
    B(D*37,61.99,33.69,.72,.62,3.38,'ink')
    B(D*37,62.34,34.12,.56,.12,2.1,L)
    B(D*37.5,54.62,32.023,31.7,.16,.04,'gold',.009)
