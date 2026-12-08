"""Bounded runtime operations for the isolated launch-complex validation profile."""
import json
import os
from pathlib import Path
import sys
import time

ROOT=Path(__file__).resolve().parents[1]
GAME=ROOT/'.local-cache/gcyr-client'
os.environ.setdefault('ROCKET_BRIDGE_PORT','48792')
os.environ.setdefault('ROCKET_BRIDGE_TOKEN_FILE',str(GAME/'RosettaRemoteDebugBridge/remote-token.txt'))
from flight_probe import request
from srg_probe import srg,members
from flight_runtime_suite import execute


def client(code):
    return execute(srg('''
net.minecraft.client.Minecraft c=net.minecraft.client.Minecraft.getInstance();
java.util.concurrent.CompletableFuture<String> reply=new java.util.concurrent.CompletableFuture<>();
c.execute(()->{try{@CODE@}catch(Throwable error){reply.completeExceptionally(error);}});
return reply.get(45,java.util.concurrent.TimeUnit.SECONDS);
'''.replace('@CODE@',code)))


def walk(seconds=4):
    try:
        client('c.player.setYRot(90);c.player.setXRot(0);c.options.keyUp.setDown(true);reply.complete("walking");')
        time.sleep(seconds)
    finally:
        client('c.options.keyUp.setDown(false);reply.complete("stopped");')


def capture(label):
    name='launch-complex-'+label+'.png'
    client('net.minecraft.client.Screenshot.m_92295_(c.gameDirectory,"'+name+'",c.getMainRenderTarget(),message->{});reply.complete("captured");')
    return GAME/'screenshots'/name


def exit_hold(seconds=3.6):
    try:
        client('cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.EXIT.setDown(true);reply.complete("exit held");')
        time.sleep(seconds)
    finally:
        client('cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.EXIT.setDown(false);reply.complete("released");')
    return operate()


def operate(action='status'):
    code=(ROOT/'tools/probes/launch_complex.java').read_text('utf-8')
    for name in ('getInventory','size','getEntity'):
        code=code.replace('.'+name+'(','.probe_'+name+'(')
    code=srg(code)
    fields=members()[1]
    for variable in ('position','p'):
        for axis in ('x','y','z'):
            code=code.replace(variable+'.'+axis,variable+'.'+fields[('net/minecraft/world/phys/Vec3',axis)])
    for name in ('getInventory','size','getEntity'):
        code=code.replace('.probe_'+name+'(','.'+name+'(')
    response=request('exec',{'code':code,'args':[action]})
    if not response.get('ok'):
        raise RuntimeError(json.dumps(response,ensure_ascii=False))
    value=response['result']['result'].rsplit('  [',1)[0]
    return json.loads(value)


if __name__=='__main__':
    action=sys.argv[1] if len(sys.argv)>1 else 'status'
    print(json.dumps(exit_hold() if action=='exit-hold' else operate(action),ensure_ascii=False,indent=2))
