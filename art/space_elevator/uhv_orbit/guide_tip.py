
g('Kepler Lower Guideway')
for i in range(4):
    h=13
    B(i,1,25,h,50,2,2,'base')
    for z in (-1,1):
        B(i,1,25,h+z,50,2.1,.18,'steel')
    for a in (-1,1):
        for x in (11.5,17):
            B(i,a*x,21.5,h,1.8,5.2,1.8,'base')
            R(i,(a*x,19,h-4),(a*x,24.6,h),.65,'steel')
        R(i,(a*17,19,h),(a*22.5,25,h),.85,'carbon')
        B(i,a*17,27,h,13,2.2,1.6,'ink')
        for x in (11.5,22.5):
            B(i,a*x,28.9,h,2,2.3,2.4,'base')
            B(i,a*x,29.7,h,1.65,.58,2.8,'uv')
            for k in (-1,1):
                R(i,(a*x,26,h),(a*x,29.8,min(14.5,h+5*k)),.42,'steel')
    for u in (-23,-12,11,22):
        x=u+.5
        B(i,x,30.23,7.5,1,.46,15,'base')
        B(i,x,30.62,7.5,.73,.34,15,'copper')
        B(i,x,30.87,7.5,.54,.19,15,'steel')
        for a in (-1,1):
            B(i,x+a*.41,30.61,7.5,.13,.32,15,'ink')
        for h in range(2,15,7):
            B(i,x,29.85,h,1.28,.34,1.6,'carbon')
            B(i,x,30.974,h,.12,.016,1.1,'ice',.003)
