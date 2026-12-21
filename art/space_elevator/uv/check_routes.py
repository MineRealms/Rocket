from pathlib import Path
import math
root=Path(__file__).resolve().parent
boxes=[]
cells={}
def g(name):
    global group
    group=name
def b(x,y,z,dx,dy,dz,m,v=.025):
    boxes.append((group, (x-dx/2,y-dy/2,z-dz/2),(x+dx/2,y+dy/2,z+dz/2)))
def tile(i,j,k,m):
    assert (i,j,k) not in cells
    cells[i,j,k]=m
    b(i+.5,j+.5,k+.5,1,1,1,m)
def c(x,y,z,r,depth,m,axis='Z',n=16):
    d=[2*r]*3
    d['XYZ'.index(axis)]=depth
    b(x,y,z,*d,m)
def rail(a,d,w,m):
    b(*[(u+v)/2 for u,v in zip(a,d)],*[abs(u-v)+w for u,v in zip(a,d)],m)
def s(*args):pass
for k in ('base','deck','rail','guard','patch'):
    exec((root/(k+'.py')).read_text(encoding='utf-8-sig'),globals().copy())
assert len(cells)==1089+128*5-3*(5+3+3+3)+1089-200-9
assert cells[13,0,1]=='control'
print('Tiles',len(cells),'solids',len(boxes))
def check(title,lo,hi):
    hits=[(group,p,q) for group,p,q in boxes if group!='Transit EVA' and all(high>a+.001 and low<d-.001 for high,low,a,d in zip(hi,lo,p,q))]
    print(title, 'blocked '+str(hits[:2]) if hits else 'clear')
    assert not hits
check('entry',(15.1,-.1,1.1),(17.9,2,3.2))
check('ladder approach',(16,1.9,1.09),(17,4.14,3.2))
check('ladder shaft',(16,3.23,1.1),(17,4.14,10.95))
check('top landing',(16,3.5,9.1),(17,7,11))
check('platform cross aisle',(6.5,5.10,9.1),(26.5,8.05,11))
for x in (7.5,13.5,19.5,25.5):
    check('panel approach '+str(x),(x-.89,6.5,9.09),(x+.89,9.68,11))
    if x in (7.5,19.5):
        check('boarding '+str(x),(x-.94,9.6,9.09),(x+.94,13.3,11))
check('service',(5,15.27,9.1),(28,17.73,11))
for x in (1.01,31.99):
    check('side access '+str(x),(x-.38,6.4,9.1),(x+.38,26,11))
check('cargo',(3.6,25.15,9.11),(29.4,26.24,11))
