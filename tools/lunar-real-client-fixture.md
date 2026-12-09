# Real client lunar fixture

Use a disposable fresh test world. Set `-Dastra.lunar.clientFixture=true` on the
server JVM, or on the Minecraft client JVM for an integrated server. Do not enable
the separate automated `astra.lunar.fixture` fixture. Join with a real online
player, keep four main inventory slots empty, and run as an operator:

```text
/astra lunar client setup PlayerName
/astra lunar client status
```

Setup clears the test sites and creates real LP2 structures with controllers at
`0 81 80` (delivery) and `64 81 80` (crew). It refuses existing block entities in
the cleared area, existing stations/missions, and a different fixture owner. The
saved fixture provisions hardware once; repeated setup never replenishes it. If
setup fails after beginning mutations, use a fresh world. Back up any world you
care about before opting in. Pads keep their chunks loaded.

Each pad input receives one manufactured C20 kit. The delivery pad also receives
the exact stacked `StationTemplate.bill()` and station kit. Use the delivery
controller's New Station, Assemble, Load, and Launch buttons: the production
launch operation takes cargo through its normal escrow. After construction is
READY, complete the vacuum qualification, launch and recover an additional
unmanned C20 from the original pad, and certify the crew at the telemetry
station. These steps need their own hardware, fuel and power. The fixture
supplies two C20 kits for construction and the crewed visit. See
[the research sequence](../docs/36-research-logistics-and-eva-power.md#首次研究顺序).
After certification, select the READY station on the crew pad, assemble,
load, physically board, and launch through the real UI. Players perform every
mission action.

Ground certification, guidance, and orbital prerequisites are explicitly
TEST-SEEDED. The real player's UUID owns all manually created missions. Transfer
stage, lander, life support, and EVA kit are placed in that player's inventory.
These inputs test manufactured hardware and client interaction, not the ore or
research chain.

Each pad has a finite saved source of 60,000 mB light fuel, 108,000 mB LOX and
8,000,000 EU. Every tick the fixture fills actual GT hatches and debits only what
they accept; normal pad loading transfers those resources into the vehicle.
After the player's station is READY, get its UUID from status and opt in once:

```text
/astra lunar client station_supply <station-uuid>
/astra lunar client status
```

This assigns a single finite station source of 200,000 mB fuel, 360,000 mB LOX and
8,000,000 EU. It feeds the station's real fluid and energy hatches; ordinary
station logic consumes them. Repeating the command does not refill the source
or assign another station. Commissioning, life support, departure, landing,
sampling, ascent, and return remain player actions with production gates.

Optional safe ground convenience for the fixture owner, while dismounted:

```text
/astra lunar client ground 0
/astra lunar client ground 1
```

No command teleports to orbit or the Moon, creates READY stations, advances a
phase, launches, boards, or accelerates simulation. Sources persist in overworld
SavedData `immersiveastra_lunar_client_fixture`. Status reports the owner UUID,
remaining sources, pad state, craft phase, and owned station summaries. Removing
the JVM property disables fixture commands and supply ticks.

On the Moon, hold G from the open cabin to exit onto the checked ground outside
the landing legs. With an empty hand, crouch and use the ground by the exit to
take one sample. Use the same ground while standing to board again.
