"""Check post-mission ground operations in the isolated, already built GT site."""
import json
import time

from launch_complex_suite import ROOT, capture, client, exit_hold, operate


def main():
    events = []

    def snapshot(action='status'):
        state = operate(action)
        state.pop('fits', None)
        events.append({'action': action, **state})
        (ROOT / '.local-cache/launch-ground-regression.json').write_text(
            json.dumps(events, indent=2) + '\n', encoding='utf-8')
        return state

    def await_state(predicate, seconds=30):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            state = snapshot()
            if predicate(state):
                return state
            time.sleep(.5)
        raise AssertionError(state)

    state = snapshot()
    if state['vehicle'] != 'null':
        snapshot('exit-hatch')
        await_state(lambda s: s['exitStatus'] == 'ready', 5)
        assert exit_hold()['vehicle'] == 'null'
    state = snapshot('view')
    assert state.get('phase') == 'PAD' and state['vehicle'] == 'null', state
    if state['bridge'] > .01:
        snapshot('bridge')
    snapshot('lift-up')
    await_state(lambda s: s['lift'] > 119.14 and s['bridge'] < .01)
    snapshot('at-hatch')
    time.sleep(.5)
    assert snapshot('hatch-interact')['vehicle'] != 'null'
    assert snapshot('shift')['vehicle'] != 'null', 'Sneak bypassed hatch confirmation'
    snapshot('exit-hatch')
    time.sleep(.5)
    assert snapshot()['exitStatus'] == 'ready'
    assert exit_hold(1)['vehicle'] != 'null', 'Short hold bypassed confirmation'
    state = exit_hold(3.6)
    assert state['vehicle'] == 'null', state
    time.sleep(.5)
    state = snapshot()
    assert state['ground'] and float(state['player'].split(',')[1]) > 319, state
    capture('bridge-egress')

    previous = state['rocketId']
    snapshot('view')
    snapshot('retire')
    snapshot('recover')
    snapshot('seed')
    snapshot('assemble')
    state = await_state(lambda s: s.get('rocketId') not in (None, previous))
    assert state['phase'] == 'PAD'
    broken = snapshot('break')
    assert not broken['formed'] and not broken['active'], broken
    snapshot('restore')
    state = await_state(lambda s: s['formed'] and s['commissioned'] and s['active'])
    assert state['rocketId'] != previous
    client('c.options.hideGui=false;c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);reply.complete(null);')
    capture('ground-complete')
    print(json.dumps({'passed': True, 'events': len(events), 'state': state}, indent=2), flush=True)


if __name__ == '__main__':
    main()
