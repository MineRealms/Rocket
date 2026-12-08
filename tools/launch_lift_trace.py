"""Measure camera motion while standing in the isolated site's moving elevator."""
import json
import sys
import time

from launch_complex_suite import ROOT, client, operate


def main():
    label=sys.argv[1] if len(sys.argv)>1 else 'current'
    state=operate()
    assert state['vehicle']=='null', state
    operate('ready')
    client('c.setScreen(null);c.setCameraEntity(c.player);c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);reply.complete("lift view");')
    time.sleep(1)
    client('''
var samples=new com.google.gson.JsonArray();long began=System.nanoTime();
var pad=c.level.getEntitiesOfClass(cn.minerealms.ImmersiveAstra.rocket.LaunchPadEntity.class,c.player.getBoundingBox().inflate(160)).stream().findFirst().orElseThrow();
java.util.function.Consumer<net.minecraftforge.event.TickEvent.RenderTickEvent>[] watcher=new java.util.function.Consumer[1];
watcher[0]=e->{
 if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
 double elapsed=(System.nanoTime()-began)/1e9;
 if(elapsed>16){net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(watcher[0]);System.setProperty("immersiveastra.lift.trace",samples.toString());return;}
 var row=new com.google.gson.JsonArray();row.add(elapsed);row.add(c.player.getY());
 row.add(c.gameRenderer.getMainCamera().m_90583_().f_82480_);row.add(pad.getY()+pad.liftRender(e.renderTickTime));
 row.add(c.player.onGround());samples.add(row);
};
System.clearProperty("immersiveastra.lift.trace");net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL,false,net.minecraftforge.event.TickEvent.RenderTickEvent.class,watcher[0]);reply.complete("recording");
''')
    operate('lift-down' if state['lift']>60 else 'lift-up')
    deadline=time.monotonic()+24
    while time.monotonic()<deadline:
        rows=client('reply.complete(System.getProperty("immersiveastra.lift.trace","pending"));')
        if rows!='pending':
            break
        time.sleep(1)
    else:
        raise RuntimeError('Frame trace did not finish')
    if isinstance(rows,str):
        rows=json.loads(rows)
    moving=[r for i,r in enumerate(rows) if i>0 and abs(r[3]-rows[i-1][3])>.001]
    residuals=[r[2]-r[3] for r in moving]
    jumps=[]
    for a,b in zip(rows,rows[1:]):
        expected=b[3]-a[3]
        actual=b[2]-a[2]
        if abs(expected)>.001 and actual*expected<-.0001 and abs(actual)>.05:
            jumps.append({'time':b[0],'cameraDelta':actual,'floorDelta':expected})
    report={'frames':len(rows),'movingFrames':len(moving),'cameraFloorRange':max(residuals)-min(residuals) if residuals else None,'reverseJumps':jumps,'rows':rows,'state':operate()}
    output=ROOT/f'.local-cache/lift-trace-{label}.json'
    output.write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({k:v for k,v in report.items() if k not in ('rows','state')},indent=2))


if __name__=='__main__':
    main()
