g('Zenith Command')
X,Y=12.5,8.5
for z,w,d,h,m in [(7.4,17,12,.8,'base'),(8,16,11,.5,'ivory'),(9,12,9,1.6,'ivory'),(9.9,11,8,.35,'uv'),(10.6,9,7,1.1,'ink'),(11.3,10,8,.4,'ivory'),(11.8,6,5,.65,'steel'),(12.2,5,4,.25,'ivory')]:
 b(X,Y,z,w,d,h,m,.14)
for a in [-1,1]:
 b(X,Y+a*3.52,10.7,8,.08,.48,'glass')
 b(X,Y+a*3.58,10.45,7,.06,.06,'ice')
 for i in range(-3,4):
  b(X+i*1.2,Y+a*3.6,10.65,.1,.15,1,'steel')
 for i in range(9):
  b(X+a*6.6,5+i*.86,8.9,1.55,.33,1.5,'steel')
 for i in range(3):
  x=X+a*(1+i*.65)
  c(x,9,13,.14,1.5,'base')
  c(x,9,13.8,.045,2.3-i*.5,'ivory')
  c(x,9,14.95-i*.25,.06,.1,'red')
s(X,3.97,9,'UV  //  COMMAND',.77,'uv')
g('Helios Arrays')
for a in [-1,1]:
 def p(t,y,z):return(X+a*t,y,z)
 for y in [4,13]:
  rail(p(5,y,8),p(13,y,11.8),.42,'ivory')
  rail(p(5,y,11),p(13,y,11.8),.34,'steel')
  rail(p(8,y,11.8),p(35,y,11.8),.32,'ivory')
  c(*p(9,y,11.8),.55,2,'uv','Y')
 b(*p(22,Y,12),26,12,.22,'ink')
 for i in range(13):
  for j in range(6):
   b(*p(10+i*2,3.5+j*2,12.15),1.91,1.91,.09,'glass')
 for y in [2.5,14.5]:
  b(*p(22,y,12.2),26.5,.35,.4,'uv')
 for t in [9,17,27,35]:
  b(*p(t,Y,12.2),.34,12,.36,'uv')
  b(*p(t,2.3,12.2),.25,.1,.18,'ice')
