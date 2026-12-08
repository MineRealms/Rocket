"""Exercise real cabin input and confirmed egress on the isolated GT test site."""
import json
import time
import sys

from launch_complex_suite import ROOT, capture, client, exit_hold, operate


def main():
    events = []

    def snapshot(label):
        state = operate()
        state.pop('fits', None)
        events.append({'check': label, **state})
        (ROOT / '.local-cache/launch-v2-egress.json').write_text(
            json.dumps(events, indent=2) + '\n', encoding='utf-8')
        return state

    def wait_for(predicate, timeout=12):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            state = snapshot('waiting')
            if predicate(state):
                return state
            time.sleep(.25)
        raise AssertionError(state)

    state = snapshot('initial')
    assert state.get('phase') == 'PAD', state
    if state['vehicle'] == 'null':
        operate('board')
    operate('seat')
    operate('survival')
    client('c.setCameraEntity(c.player);c.setScreen(null);c.options.hideGui=false;'
           'c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);'
           'cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.action(2);reply.complete("release restraints");')
    wait_for(lambda s: s['cabinFree'])
    assert snapshot('released')['exitStatus'] == 'hatch'

    # This uses the actual client movement packet, not a cabinPosition field assignment.
    try:
        client('c.player.setYRot(-75);c.player.setXRot(0);c.options.keyUp.setDown(true);reply.complete("walking to hatch");')
        wait_for(lambda s: s['exitStatus'] == 'ready')
    finally:
        client('c.options.keyUp.setDown(false);reply.complete("movement released");')
    time.sleep(.35)
    state = snapshot('naturally reached hatch')
    assert state['exitStatus'] == 'ready', state
    capture('v2-natural-hatch')
    assert operate('shift')['vehicle'] != 'null', 'Shift bypassed confirmation'
    assert exit_hold(1)['vehicle'] != 'null', 'Short G hold bypassed confirmation'
    state = exit_hold(3.6)
    assert state['vehicle'] == 'null', state
    time.sleep(.6)
    state = snapshot('survival confirmed exit')
    assert state['ground'] and state['health'] == state['maxHealth'], state
    capture('v2-survival-egress')

    operate('creative')
    operate('board')
    operate('seat')
    time.sleep(.3)
    assert not snapshot('creative seated recovery')['cabinFree']
    assert exit_hold(1)['vehicle'] != 'null'
    assert exit_hold(3.6)['vehicle'] == 'null'
    time.sleep(.4)
    state = snapshot('creative confirmed recovery')
    assert state['ground'], state
    print(json.dumps({'passed': True, 'events': len(events), 'state': state}, indent=2))


if __name__ == '__main__':
    if '--inspect' in sys.argv:
        print(json.dumps(operate(), indent=2))
        print(client('''
var j=new com.google.gson.JsonObject();j.addProperty("paused",c.isPaused());
var r=(cn.minerealms.ImmersiveAstra.rocket.RocketEntity)c.player.getVehicle();
j.addProperty("tick",r==null?-1:r.f_19797_);
for(String name:new String[]{"sequence","action"}){var f=cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.class.getDeclaredField(name);f.setAccessible(true);j.addProperty(name,f.get(null).toString());}
reply.complete(j.toString());
'''))
    else:
        main()
