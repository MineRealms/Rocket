for i,row in enumerate(((1,0,2),(0,3,1),(3,4,2),(2,1,0))):
 for a,t in zip((-56,0,56),row):
  tag='P%02d'%(i*3+a//56+2)
  g('KEPLER Dock '+tag)
  def p(x,y,z,w,d,h,m):
   B(i,a+x,y,z,w,d,h,m)
  def r(x,y,z,X,Y,Z,w,m):
   R(i,(a+x,y,z),(a+X,Y,Z),w,m)
  def q(x,y,z,w,d,m,ax='Z'):
   C(i,a+x,y,z,w,d,m,ax,12)
  def label(y,z,txt,k):
   S(i,a,y,z,txt,k,'white')
  paint=('gold','uv','teal','gold','uv')[t]
  p(0,97,25.47,12,2,1.06,'base')
  p(0,97,34.65,12.6,2,1.3,'ivory')
  p(0,98.05,34.65,8,.16,.95,'ink')
  label(98.15,34.65,tag+' / '+('LOCK' if not t else 'LINK'),.55)
  for j in (-1,1):
   x=j*5.65
   p(x,97,30,1.3,2,8,'steel')
   p(x,98.08,30,1.05,.18,7.8,paint)
   p(j*4.5,97,26.035,.16,2,.07,'amber' if t!=4 else 'ice')
   for z in (27,33):
    p(x,97.5,z,1.75,1.6,1.26,'ink')
    p(x,98.38,z,1.34,.2,.87,'copper')
    p(x,98.5,z,.75,.08,.23,'amber' if not t else 'ice')
   if not t:
    p(j*2.5,96.31,30,4.98,.62,7.98,'carbon')
    p(j*2.55,96.68,30,4.65,.16,6.7,'base')
    p(j*.25,96.8,30,.22,.12,6.5,'gold')
    for z in (28,32):
     r(j*.65,96.84,30,j*4.6,96.84,z,.28,'steel')
  if not t: continue
  if t==4:
   g('TITAN Pressure Command')
   p(0,109.5,25.5,11,23,1,'base')
   for j in (-1,1):
    for y in range(99,112,2):
     p(j*5.2,y,26.7,.32,.32,1.45,'steel')
    p(j*5.2,105,27.45,.32,14,.19,'ice')
    p(j*4,105,26.04,.2,14,.08,'ivory')
    r(j*4.6,96,21,j*4.6,115,25.3,.72,'steel')
    p(j*5.15,116,30,.7,10,8,'ivory')
    for y in (112,119.8):
     p(j*5.52,y,30,.34,1.5,7.7,'uv')
   p(0,116,34.3,11.4,10.4,.85,'ivory')
   p(0,120.5,27.7,10,1,3.4,'uv')
   p(0,120.46,31.65,9.7,.91,4.5,'glass')
   for x in (-4.6,-2.3,0,2.3,4.6):
    p(x,121,31.65,.19,.27,4.5,'steel')
   label(121.03,27.75,'UHV',2.65)
   p(0,121.23,34.28,8,.13,.17,'ice')
   continue
  w,d,h,name=((17,15,13,'ASSEMBLY'),(15,17,13,'EXTRACT'),(19,19,15,'MINING'))[t-1]
  g('TITAN '+name+' '+tag)
  e=96+d
  H=24+h
  for x in range(-w//2+1,w//2+1):
   for y in range(98,e):
    for z in range(24,H):
     X=abs(x)
     if 26<=z<34 and -5<=x<5 and y<e-4: continue
     if -5<=x<5 and y>=e-3 and 26<=z<H-3: continue
     if X<w//2-1 and 26<=z<H-1 and 99<=y<e-4: continue
     m='robust'
     if z==25: m='deck'
     elif z==H-1: m='vent' if X<4 else 'steel'
     elif z in (27,H-3): m='uvh'
     elif y%5==0: m='zpm'
     elif y==e-4: m=('assembly','cold','power')[t-1]
     G(i,a+x,y,z,m)
  for j in (-1,1):
   x=j*(w/2+.12)
   for y in (100,e-2):
    p(x,y,H-h/2,.35,2,h-.35,'ivory')
    p(x*1.006,y,30,.46,2.1,2.8,paint)
   for z in (25,H-1):
    p(x,97+d/2,z,.42,d-2,.65,'steel')
   r(x,101,25,x,e-3,H-1,.39,'ivory')
   p(j*(w/2-1),e+.11,30,1.5,.25,8,'ivory')
  p(0,e+.13,H-1.55,w-.6,.3,2.6,paint)
  label(e+.3,H-1.55,name,1.27)
  for j in (-1,1):
   if t==1:
    r(j*4,e-2,27,j*3,e-1,32,.85,'gold')
    r(j*3,e-1,32,j*.9,e-1,30,.69,'ivory')
    for x,z in ((4,27),(3,32),(.9,30)):
     q(j*x,e-1.5,z,.63,2.8,'steel','Y')
   elif t==2:
    q(j*2.45,e-1.5,30,1.47,8,'steel')
    for z in (27,33):
     q(j*2.45,e-1.5,z,1.55,.67,'teal')
   else:
    p(j*2.5,e-1.6,31,4.6,2.8,9.8,'ink')
    for z in range(27,36):
     p(j*2.5,e-.18,z,4.3,.59,.43,'steel')
    p(j*2.5,e+.18,31,.35,.22,9,'ice')
 g('KEPLER Roof Utilities')
 a=42
 p(0,42,68.55,16,13,1.1,'base')
 q(0,42,71.7,3,12,'steel','Y')
 for y in (37,46):
  q(0,y,71.7,3.15,1.3,'foil','Y')
 for j in (-1,1):
  p(j*5,42,70,3,9,2,'ivory')
  p(j*5,30,68.4,.8,14,.8,'steel')
 p(6,44,74,.65,.65,6,'steel')
 p(6,44,77,.8,.8,.45,'red')
