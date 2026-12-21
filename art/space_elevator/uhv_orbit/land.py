for i in range(4):
    g('Landings / GT pressure decks')
    for z in (25,48,-13):
        a=2 if z<0 else 5
        for x in range(-a,a):
            for y in (range(85,89) if z<0 else range(82,92)):
                if z>0 and -1<=x<1 and 87<=y<89:
                    continue
                j=abs(2*x+1)//2
                m='deck'
                if j==a-1: m='robust'
                if z>0 and j==1 and 86<=y<=89: m='steel'
                if z>0 and j==2 and y in (86,89): m='uvh'
                G(i,x,y,z,m)
    for z in (26,49):
        for d in (-1,1):
            B(i,d*1.52,88,z+.014,.13,2.85,.028,'gold',.006)
            B(i,d*2.15,86.63,z+.015,1.35,.13,.03,'gold',.006)
            B(i,d*2.15,89.37,z+.015,1.35,.13,.03,'gold',.006)

    g('Landings / Shaft pressure jackets')
    for d in (-1,1):
        B(i,d*1.52,87.7,46,.32,3.8,4.04,'base')
        B(i,0,87.7+d*1.76,46,2.74,.28,4.04,'carbon')
        for e in (-1,1):
            B(i,d*1.55,87.7+e*1.72,46,.42,.42,4.08,'steel')
        for z in (45,47):
            B(i,d*1.705,87.7,z,.12,2.95,1.76,'ivory')
            B(i,0,87.7+d*1.945,z,2.5,.13,1.76,'ivory')
        B(i,d*1.78,87.7,46,.14,3.5,.23,'uv')
        B(i,0,87.7+d*2.02,46,3.6,.14,.23,'uv')

    g('Landings / Inner isolation bulkhead')
    B(i,0,56.78,30,10.02,1.12,8.02,'ink')
    B(i,0,57.46,32.73,9.96,.42,2.52,'base')
    B(i,0,57.71,32.72,8.72,.14,1.65,'ivory')
    S(i,0,57.798,32.91,'TITAN   /   INNER LOCK',.61,'ink')
    S(i,0,57.799,32.26,'VACUUM     //     ISOLATED',.29,'uv')
    for d in (-1,1):
        B(i,d*4.29,57.53,28.76,1.4,.74,5.52,'steel')
        B(i,d*4.29,57.93,28.78,1.08,.12,4.98,'uv')
        B(i,d*4.29,58.02,29.3,.21,.08,2.96,'amber')
        B(i,d*1.78,57.46,28.66,3.49,.22,5.29,'carbon')
        B(i,d*1.85,57.605,28.73,3.09,.12,4.86,'ivory')
        B(i,d*1.85,57.691,28.6,3.12,.075,.63,'uv')
        B(i,d*.19,57.72,28.66,.22,.21,5.26,'steel')
        for z in (26.68,30.73):
            B(i,d*1.88,57.71,z,2.63,.105,.17,'base')
        for k in range(3):
            x=d*(.87+.66*k)
            R(i,(x-.13,57.76,28.38),(x+.13,57.76,28.82),.12,'gold')
    B(i,0,57.81,31.42,7.15,.22,.22,'amber')

    def passage(lo,hi,z,H,w,n,cap):
        g('Landings / '+('Kepler skybridge' if cap else 'Command docking vestibule'))
        L=hi-lo
        mid=(lo+hi)/2
        p=L/n
        B(i,0,mid,z+H+.12,2*w,L,.24,'base')
        for d in (-1,1):
            x=d*(w-.24)
            B(i,x,mid,z+H/2,.44,L,H,'ink')
            for h in (.28,H-.27):
                B(i,x,mid,z+h,.66,L,.48,'steel')
            B(i,d*(w-.79),mid,z+H-.036,.18,L-.12,.072,'white',.012)
            B(i,d*(w-1.12),mid,z+.016,.105,L-.15,.032,'ice',.005)
            for k in range(n):
                y=lo+p*(k+.5)
                for e in (-1,1):
                    xx=x+d*e*.245
                    B(i,xx,y,z+H*.51,.09,p-.29,H-1.05,'glass')
                    B(i,xx+d*e*.065,y,z+.64,.08,p-.32,.17,'teal')
                B(i,x,y,z+.26,.74,p-.24,.34,'ivory')
            for k in range(n+1):
                y=lo+.13+(L-.26)*k/n
                B(i,x,y,z+H/2,.78,.26,H,'ivory')
                B(i,x,y,z+H*.73,.82,.29,.27,'uv')
                if not cap:
                    R(i,(d*(w-.48),y,z+H-1.12),
                      (d*(w-1.55),y,z+H-.13),.24,'steel')
        if cap:
            B(i,0,hi-.22,z+H/2,2*w-.9,.44,H,'base')
            for d in (-1,1):
                B(i,d*2.25,hi-.48,z+H/2,3.66,.14,H-.32,'ivory')
                B(i,d*2.25,hi-.57,z+1.23,3.7,.08,.28,'uv')
        else:
            for y in (lo+.27,hi-.27):
                B(i,0,y,z+H-.43,2*w-.7,.54,.86,'base')
                B(i,0,y,z+H-.89,5.8,.33,.09,'ice')
                S(i,0,y+.285,z+H-.39,'KEPLER   /   COMMAND',.43,'white')
    passage(64,95,49,2.53,4.92,8,True)
    if i==2:
        passage(98,111,26,5.6,5.04,4,False)
