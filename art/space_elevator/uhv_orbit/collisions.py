"""Replace obsolete continuous ring colliders. Hull, ladders and deck use real blocks."""
import json
from pathlib import Path

def rebuild(data):
    path = data/'elevator_collision.json'
    collision = json.loads(path.read_text(encoding='utf8'))
    boxes = []
    def add(i, u, v, h, w, d, height, label):
        for _ in range(i):
            u, v, w, d = v, -u, d, w
        boxes.append(dict(mesh=label, center=[u,h,v], half=[w/2,height/2,d/2],
                          axes=[[1,0,0],[0,1,0],[0,0,1]]))
    for i in range(4):
        add(i,18,18,37,4,4,146,'column')
        for u in range(-56,57,16):
            add(i,u,75,34.25,1.7,2,16.5,'pillar')
        for t in (-17,17):
            for sign in (-1,1):
                add(i,t+3.53*sign,50.75,-9.8,.95,1.2,4.4,'gate')
        for sign in (-1,1):
            add(i,sign*21.8,85.5,-9.5,.4,8.2,5,'bulkhead')
            add(i,sign*4.7,79.5,50.25,.44,31,2.5,'wall')
        add(i,0,56.8,30,10,1.12,8,'lock')
        if i%2:
            add(i,0,160.5,57,9.8,187,9,'longeron')
            for v in (143,189,235):
                for side in (-1,1):
                    add(i,side*56.5,v,57,97,37.5,.65,'array')
        else:
            for side in (-1,1):
                add(i,side*19.75,110,60,23,84,1,'radiator')
    for v,h,w,d in ((59.9,57,42,7.8),(53.5,53,34,5)):
        add(2,31,v,h-.475,w,d,.95,'bridge')
    for u in (12,50):
        for j in range(32):
            add(2,u,46.15625+j*.3125,49+(j+1)*.25-.14,3.8,.314,.28,'steps')
    collision['heavy_orbit']={'boxes':boxes,'surfaces':[]}
    path.write_text(json.dumps(collision,ensure_ascii=False,separators=(',',':')),encoding='utf8')

if __name__=='__main__':
    rebuild(Path(__file__).resolve().parents[3]/'forge/src/main/resources/data/immersiveastra')
