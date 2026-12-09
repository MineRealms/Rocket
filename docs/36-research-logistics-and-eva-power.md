# Research, Station Logistics and EVA Power

2026-12-09 follow-up to [34](34-material-chain-and-equipment-audit.md) and [35](35-equipment-models-and-eva.md).

**Status: COMPILED ONLY / 未运行验证.** This change receives compile-only verification by the coordinating agent. No client, dedicated server, game, Rosetta session or runtime test is run for this change. The earlier runtime evidence in documents 34 and 35 belongs to those earlier snapshots and does not verify the features below. Compile output, when recorded, establishes source compatibility only.

## Research and Certificates

The existing ground-test, P-01 guidance and L-10 orbital progression remains. All three new research operations require the Overworld and run on the actual formed GT machines, with the server-side actor UUID persisted alongside work progress and research mode.

| Operation | Prerequisites and consumed inputs | Work and result |
| --- | --- | --- |
| TEST `vacuum_test` | Actor has orbital research; one life support unit and four seals removed at start | 600 ticks at 480 EU/t and 2 mB/t of oxygen gas from fluid port 1: 288000 EU and 1200 mB total. No fuel. Produces authoritative vacuum certification. |
| TELEMETRY `crew_certify` | Actor has vacuum qualification and owns a collected, landed, completed, genuinely uncrewed C-20 orbital flight returned to its home dimension | 200 ticks at 480 EU/t: 96000 EU. Produces authoritative crew certification. |
| TELEMETRY `analyze_sample` | Overworld only; actor owns an unspent issued lunar sample | One sample enters persisted analysis escrow; 200 ticks at 480 EU/t: 96000 EU. Produces lunar research data and marks the sample analyzed once. |

Power/oxygen shortages pause work. Completion waits for output capacity before changing research authority or marking a sample spent. `HvProgramData` persists vacuum and crew proof UUIDs using additive Schema 1 fields. Certificate NBT is checked against the world ledger; arbitrary certificate items do not grant qualification. Crew certification is idempotent. Legacy missions without occupancy evidence cannot establish the new uncrewed qualification.

Crew visits require crew qualification; unmanned construction, return tests and service flights can establish the necessary infrastructure first. Station commissioning now checks orbital, vacuum and crew qualifications, consumes a transfer stage and 100000 EU. Lander deployment also checks crew qualification.

## Lunar Provenance

`LunarResearchData` stores a world UUID plus each issued sample's random ID/proof, owner, station, lander flight UUID and lunar dimension. Issuance requires the actual landed lunar craft, completed dimension transfer and propellant use. The existing persisted `sampled` flag remains, with the ledger also preventing a second issue for the same flight UUID. A full player inventory blocks issuance.

Analysis checks item type and all provenance fields against the saved record, then keeps the spent record permanently. A copied item cannot produce another analysis result. Research data has its own proof; `validData` and `hasResearch` query authority. The data API returns a result stack without editing machine inventory; the machine performs the inventory transaction. Older sample items lacking ledger issuance do not count as research samples.

## LP-2 Mission Purposes

`HvMissionPurpose` distinguishes `CREW`, `CONSTRUCTION`, `UNCREWED_TEST`, `SUPPLY` and `REPAIR`. LP-2 exposes selection for unmanned return tests, supply flights and repair flights alongside construction and crew selection. Non-crew purposes reject passengers. Return-test and service flights return automatically after orbital docking; service delivery requires the corresponding real mission and station ownership.

`StationLogistics` persists shipments as PREPARED, FLYING, DELIVERED, RECOVERED or LOST. Cargo is held in the world ledger across entity transfer, docking, unloading and recovery. Pending shipments prevent overlapping service cargo for a station.

An uncrewed craft can dock externally even if the station becomes DAMAGED after launch. A 120-second docking timeout aborts delivery and returns the unspent cargo. Successful service or return-test docking waits 30 seconds before automatic deorbit. The station cannot depart while a service craft is pending or returning. A hold during countdown restores a shipment to PREPARED so it can be resumed or unloaded.

| Flight | Cargo preparation | Delivery / return |
| --- | --- | --- |
| Supply | Four oxygen/scrubber cartridges, 1000000 EU, 1000 mB pure fuel and 1800 mB liquid oxygen per flight | Refills station stores up to their caps. Larger shipments use repeated flights. Vehicle propellant is loaded separately. Unused cargo and resources return. |
| Repair | Actual missing template block items, four seals and 500000 EU; obstructed cells reject preparation | Replaces missing air cells, closes the hatch, checks pressure vessel and GT formation; spends 1000 EU per replacement operation and works in batches of up to eight. Stops after 120 unsuccessful delivery attempts and returns unused cargo. |

Prepared cargo can be unloaded before launch with `cancel_cargo`. Ground recovery returns remaining items, power and fluids only when all destinations have capacity. `cargo_refund_full` preserves the pending return until space exists. Lost flights retain the lost record and do not refund delivered or destroyed cargo. Shipment records are retained for replay protection; the current archive accepts fewer than 4096 records.

The C-20 cargo flight model uses provisional gameplay masses of 1100 kg for the unmanned cargo bus and 10 kg per construction or supply item. Fuel and LOX use the same 0.8 kg and 1.14 kg per gameplay mB as the existing propulsion model. Construction, repair and supply are checked against a 4000 kg total payload limit. The saved flight state carries the loaded mass and drops delivered cargo from the return trajectory. The parked vehicle's remaining mass counts towards station burns. Repair covers the current station template, preserves matching block entities and does not overwrite non-air obstructions. S-0 construction begins once one or more deliveries supply the complete bill of materials.

## Uses of Lunar Research

The assembler retains all base recipes and adds two HV alternatives requiring a non-consumed lunar data item. `eva_supply_cartridge_researched` keeps the original inputs and one-item output but takes 100 ticks instead of 200; `hv_thermal_shield_researched` keeps the original inputs and output but takes 350 ticks instead of 700. Both remain at 480 EU/t. No lunar data is needed for the first lunar landing. Like existing manufacturing research catalysts, these recipes match the item type; submission and qualification authority remain in the world ledger.

## EVA Electrical Supply

`EvaSuitPower` stores independent suit charge in `EvaEnergyEU`: 1600000 EU capacity, HV tier 3. Newly crafted suits and legacy suits without this field start discharged. Oxygen/scrubber capacity remains 1800 seconds. Vacuum protection requires the worn chest-slot suit to have both consumables and at least 512 EU; exposed vacuum operation consumes 512 EU each second alongside one consumable second. Habitable station/cabin areas do not consume these vacuum resources.

When GTM is present, the suit exposes its electric-item capability. It accepts HV-or-higher charging with a normal 512 EU transfer limit and cannot power other equipment externally. The station `charge_suit` action charges the worn suit from actual station energy, capped by suit capacity; it requires ownership, READY status and idle travel. The tooltip shows charge/capacity and charging locations. Consumable refill and electrical charging remain separate resources.

## Source and Remaining Verification

### 本轮编译记录

- `gradlew.bat compileJava --offline`：通过。
- 最终源码执行 `gradlew.bat renameJar --offline`：通过，17 秒；执行编译、资源处理、jar 与重映射任务。
- 产物：`forge-1.20.1-47.4.29-mdk/build/libs/immersiveastra-1.0.0.jar`。
- **未运行验证**：没有执行 `test`、`check`、`verifyProgression`、`verifyHvFlights`、`verifyCelestial`，没有启动或操作新版客户端、专服、Rosetta 测试。

### 首次研究顺序

原地面试验 → P-01 数据 → L-10 轨道研究 → 地面真空试验 → 无人 C-20 建站 → C-20 无人返航试飞并回收 → 遥测台载人认证 → 载人访问母站并完成调试 → 登月取样 → 将样本带回主世界遥测台分析。真空试验和无人建站可调换先后，但载人发射与站点调试都必须先取得载人资格。

HV 装配机的地面试验件使用模式 22，S-0 站框架使用模式 23。编程电路在制作后保留。

月球研究数据用于两条后续 HV 加速制造配方，不会反过来锁住首登。新服和旧服都应先补足电量，再离开安全舱；换氧气芯不会给电池充电。

Primary implementation files beneath `forge-1.20.1-47.4.29-mdk/src/main/java/cn/minerealms/ImmersiveAstra/`:

- `hv/HvProgramData.java`, `hv/HvMissionPurpose.java`, `hv/HvRocketEntity.java`, `hv/gt/HvGroundMachine.java`.
- `lunar/LunarCraftEntity.java`, `lunar/LunarResearchData.java`, `lunar/LunarEVA.java`.
- `station/StationLogistics.java`, `station/StationService.java`, `station/StationMachine.java`.
- `equipment/EvaSuitPower.java`, `equipment/GtEvaSuitPower.java`, `equipment/EvaSuitItem.java`.

Runtime behavior remains **未运行验证**: resource pauses, restart persistence, output-full retries, copied proofs, automatic return, repair obstruction, refund capacity and actual GT charging have not been exercised for this change. This document records implementation and costs, not a completed survival progression or gameplay acceptance result.
