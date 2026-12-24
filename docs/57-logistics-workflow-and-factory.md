# 星际物流与自动化工厂

## 跨天体货运

`FREIGHTER` 服役后可以把地表仓口和轨道仓口混合编成一条路线。源端和目标端可以分别位于不同天体的地表、轨道站，母站必须位于路线两端之一的天体。路线仍然检查所有权、密封中心、筛选器、泊位、能源、燃料、容量、信号和往返费用。

自动补货从真实源仓口取出物品或流体，货船在目标端卸货并等待目标端签收；容量不足、区块未加载、母站离线、撤销权限或燃料不足会保持订单状态并按原路退款。跨天体路线不通过 JSON 直接改库存。

## 节点编辑器

工作流链接器先绑定遥测中心，再右击要控制的端点。除现有发射台、信号端点、货运口和仓段外，任意 GTCEu `MetaMachine` 都可以作为 `machine` 端点绑定。绑定时校验中心访问权、机台所有者和服务端距离，端点位置写入 `WorkflowStore`，区块重载后重新解析实际机台。

新增节点：

- `machine_stock`、`machine_status`、`machine_progress`：读取机台物品库存、工作状态和进度。
- `machine_control`：按权限启停 `IControllable` 机台；不会替换机台配方逻辑。
- `ae2_craft`、`ae2_craft_wait`、`ae2_craft_status`：通过相邻的 AE2 bridge 使用真实 ME crafting service。计算和提交在服务端异步进行，工作流每 10 tick 轮询状态，不阻塞服务器 tick。

AE2 节点要求 bridge 有频道、供电、有效 ME 网络和可合成配方；没有 AE2 或网络不可用时节点不可用，不会伪造产物。

## 实体管道交接

`cargo_handoff` 已从旧的存档回执路径改为物理端点动作。源端和目标端必须在同一加载维度，并由连续的 GT 物品管或流体管连接；节点会检查每段管线的双向连接状态，再通过真实端点 capability 做模拟插入、实际抽取和实际插入。管线未接通、仓位不足或库存不足时走 `waiting` 分支，超时后走 `failed`。

物品管、流体管和 EU 电缆上的信号 cover 仍由 `pipe_metric`、`pipe_threshold`、`pipe_gate` 和 `pipe_switch` 控制。关闭闸门会阻断真实管线通行，计数器记录端面实际通过量；远处两个库存不会因为工作流节点而瞬移。

## 双端与保存

Forge 和 NeoForge 使用同一套节点定义、权限语义和 SavedData 字段。机器绑定、路线参数、工作流图和货运回执都随世界存档保存；区块卸载只会让读数暂时不可用，不会清空路线或库存。

验证命令：

```text
Forge:    gradlew.bat verifyInterplanetaryFreight verifyWorkflowNodes
NeoForge: gradlew.bat verifyInterplanetaryFreight verifyWorkflowNodes
```
