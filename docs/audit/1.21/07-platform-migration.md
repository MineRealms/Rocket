# 07 加载器 / 平台 / 构建工具链迁移审计（Forge 1.20.1 → 1.21 系列）

> 初查存档。版本选型、缺失项与兼容性以[开发服复核](11-runtime-check.md)和[版本矩阵](10-version-matrix.md)为准。

- 审计日期：2026-12-12
- 范围：加载器分叉、元数据与加载、核心 API、原版数据/注册、构建链、平台层内容缺失
- 取证说明：本环境 `WebFetch` 报 `CODEBUDDY_WEBFETCH_DISABLE_LOCAL_FALLBACK=1`、`curl` 经代理返回 `CONNECT tunnel failed, response 502`，因此**无法直接抓取网页全文**。所有外部证据来自 `WebSearch` 返回的官方页面正文片段与官方仓库/文档镜像，均注明 URL；非官方来源一律标注「非官方」。本地证据来自工作区文件（含行号）。凡官方页面未覆盖的细节写「未找到证据」，不做推断式结论。
- 证据等级：`[官方]` = neoforged.net / docs.neoforged.net / docs.minecraftforge.net / forums.minecraftforge.net / GitHub 官方组织 / Mojang 发布数据；`[Wiki]` = minecraft.wiki（社区权威，非 Mojang 官方）；`[三方]` = 第三方教程/镜像/索引。

---

## ① 结论速览

1. **分叉是事实且不可逆**。NeoForge 自 1.20.2 起采用 `<MC minor>.<MC patch>.<build>` 独立版本号（`21.0.x` = 1.21，`21.1.x` = 1.21.1），与 Forge 的 `51.x`/`52.x` 无对应关系；两边包名、元数据文件名、注册表、能力、网络、事件总线全部已分叉，模组不能跨加载器直接使用。[官方]
2. **Java 21 是 1.21 / 1.21.1 的硬要求**（原版 1.20.5 起），Astra 的 `JavaLanguageVersion.of(17)` 必须改。[官方]
3. **Forge 1.21 未被放弃，但 1.21 本身已是「最小支持」**：Forge 官方 tiered support policy 把 `1.21` 列入 minimal（应改用 1.21.1），把 `1.21.1` 与 `1.20.1` 列入 full support；Forge 1.21.1 的 `52.1.x` 到 2026 年仍在发版。因此「1.20.1 Forge 生态事实停在 1.20.1」指的是**社区/整合包采用率**，不是 Forge 项目停止维护。[官方]
4. **NeoForge 侧 1.21.1 才是长期支持主线**：官方 2024 年回顾明确「立即放弃 1.21 支持、首发 1.21.1 无 beta」并「继续支持 1.21.1」，且称 1.21.1 上有 4000+ 模组、为首个广泛采用版本。[官方]
5. **元数据层**：`META-INF/mods.toml` → `META-INF/neoforge.mods.toml`（NeoForge 20.5 起唯一识别）；`mandatory=true` → `type="required"`；`modId="forge"` → `"neoforge"`；`loaderVersion` 与 NeoForge 版本解耦；`accessTransformers = []` → `[[accessTransformers]]`；新增 `[[mixins]]`、`enumExtensions`、`showAsDataPack`、`features.javaVersion`。Forge 1.21.1 则**保留** `mods.toml` / `mandatory=true` / `loaderVersion="[52,)"`。[官方]
6. **构建链是最大阻塞**：Astra 的 `net.minecraftforge.gradle` 7.x + `net.minecraftforge.renamer` 1.1.8 + `gradle/dev-mods.gradle` 整套建立在 **SRG 运行时命名 / srg-to-named refmap 重映射** 之上；NeoForge 自 20.2 起「using MojMaps everywhere」，对应物是 `net.neoforged.moddev`（ModDevGradle），无 Renamer 等价 DSL。`dev-mods.gradle` 判定为**阻塞级不可用**。[官方 + 本地]
7. **推荐目标平台：NeoForge 21.1.x（Minecraft 1.21.1）**，理由见 ④；Forge 1.21.1 是「表面迁移成本更低、长期生态与工具链更弱」的次选，且 Astra 的 FG7/Renamer 链在 Forge 1.21.1 上是否仍适用**未找到官方证据**。

---

## ② 逐项证据（含官方 URL）

### 1. Forge 1.21.x 与 NeoForge 1.21.x 的分叉事实

| 事实 | 证据 |
|---|---|
| NeoForge 版本号格式 `<MC minor>.<MC patch>.<build>`，1.20.2 全部为 `20.2.*`；`-beta` 表示不稳定 | `https://neoforged.net/news/20.2release` [官方] |
| 版本号规则详解：major = MC minor，minor = MC patch，patch = NeoForge 实际构建号；`20.2.59` 是 1.20.2 的第 60 个版本；Maven Version Range 与 semver「大部分但不完全兼容」（pre 标签不参与排序） | `https://docs.neoforged.net/docs/1.21.4/gettingstarted/versioning`、`https://docs.neoforged.net/docs/gettingstarted/versioning/` [官方] |
| 「所有包改为 `net.neoforged`」「NeoForge 新 modid 是 `neoforge`」「tags 暂留 forge 命名空间，1.21 起与 Fabric 统一约定」「MojMaps everywhere」「Gradle 插件改名 NeoGradle」 | `https://neoforged.net/news/20.2release` [官方] |
| NeoForge 21.0 首发 `21.0.0-beta`（2024-06-13）；1.21 生命周期变更汇总（1.20.2 包重命名/事件总线/注册表；1.20.3 能力重做；1.20.4 Data Maps/网络重构/Fabric Mixin；1.20.5 mods.toml 改名/二次网络重构/Tick 事件重构；1.20.6 移除 Event.Result） | `https://neoforged.net/news/21.0release` [官方] |
| 1.21 稳定版 `21.0.143`（2024-07-28）；1.21.1 发布后「立即放弃 1.21 支持、无 beta 期直接发 1.21.1」；「we will continue to support 1.21.1」；1.21.1 上 4000+ mods；NeoForge 曾在 1.20.1 短暂发版后主动放弃该分支、社区直到 1.21 才迁移 | `https://neoforged.net/news/2024-retrospection/` [官方] |
| 版本列表（1.21 = 21.0.167；1.21.1 = 21.1.268；后续到 21.11） | `https://www.neoforged.net/categories/releases`、`https://mcjarhub.com/jar/neoforge/1.21.1` [官方 / 三方索引] |
| Java 21：MC 1.20.5 起使用 Java 21，`java.toolchain.languageVersion = JavaLanguageVersion.of(21)`，NeoGradle ≥ 7.0.105、Gradle ≥ 8.6 | `https://neoforged.net/news/20.5release/` [官方] |
| Java 版本对照表：1.20.6–1.21.11 = Forge 50.x–61.x = Java 21；1.18–1.20.4 = Java 17；1.20.1 属 full support tier | `https://forums.minecraftforge.net/leaderboard?custom_date_end=1699963200&custom_date_start=1699963200`（Forge 官方 FAQ 摘要）[官方] |
| 原版 1.21 / 1.21.1 最低 Java 版本 Java SE 21 | `https://minecraft.wiki/w/Java_Edition_1.21`、`https://zh.minecraft.wiki/w/Java%E7%89%881.21.1` [Wiki] |
| Forge 三层支持策略（full / legacy / minimal），2026 年 FAQ 列 full support 含 1.21.1 与 1.20.1；`1.21 → 1.21.1`、`1.21.2 → 1.21.3` 等列入 minimal | `https://forums.minecraftforge.net/topic/144690-new-tiered-support-policy` [官方] |
| Forge 1.21.1 首发 `52.0.0`（基于 51.0.33），明确「1.21.0 已移至 minimal support，请改用 1.21.1」 | `https://forums.minecraftforge.net/topic/151373-how-to-override-the-loot-tables-of-the-other-mods` [官方论坛发布帖] |
| Forge 1.21.1 仍发版：`52.1.20`（installer 日期 2026-10-15，Java 21）；`52.1.21` 亦被索引；Forge 1.21 停在 `51.0.33` | `https://mcjarhub.com/jar/forge/1.21.1`、`https://mcjars.com/forge/1.21.1`、`https://mcreference.com/guides/forge-versions-for-calendar-releases` [三方索引] |
| Forge 官方最新入门文档明确要求 Java 21 JDK，示例 version 写 `1.21.1-1.0.0.0` | `https://docs.minecraftforge.net/en/latest/gettingstarted/` [官方] |
| Forge 与 NeoForge 的 API 差异（同一 codebase 分叉后不同演化、模组不互通） | 未找到 Forge/NeoForge 官方联合对照表；仅第三方对比文章（如 `https://www.terminusclient.com/zh/learn/neoforge-vs-forge`）[三方]，本报告以双方各自官方文档逐项对照替代 |

**「1.20.1 Forge 生态事实停在 1.20.1」的准确表述**：NeoForge 官方回顾称分叉时最新版是 1.20.1，社区直到 1.21 才整体迁移，NeoForge 因此放弃 1.20.1 分支；同时 Forge 官方 FAQ 至今把 1.20.1 列在 full support。即：**生态采用率停留 ≠ 加载器停止维护**。[官方]

### 2. 元数据与加载

- `META-INF/neoforge.mods.toml`：**20.5 起唯一识别的元数据文件**，`mods.toml` 必须改名，Gradle `processResources` 里的 `mods.toml` 也要改；无该文件的 jar 会被静默跳过。理由是与仍在用 `mods.toml` 的 MinecraftForge 区分。`https://neoforged.net/news/20.5release/` [官方]
- 非 mod 专属属性：`modLoader`（默认 `javafml`）、`loaderVersion`（语言加载器版本范围，Maven Version Range，官方最新文档称 javafml 当前版本为 1，示例 `[1,)`，空串匹配任意）、`license`、`showAsResourcePack`、`showAsDataPack`、`services`、`properties`、`issueTrackerURL`。`https://docs.neoforged.net/docs/gettingstarted/modfiles/` [官方]
- `loaderVersion` 与 NeoForge 版本解耦：`gradle.properties` 注释「the loader versioning is decoupled from NeoForge versioning」，`loader_version_range=[1,)`；`neo_version_range=[20.6.62,20.7)`、`minecraft_version_range=[1.20.6,1.21)` 另设。`https://docs.neoforged.net/docs/1.21.3/gettingstarted/modfiles`、`https://mcmod.cn/post/4403.html` [官方 / 三方译文]
- `[[mods]]`：`modId`（必填）、`version`、`displayName`、`description`、`logoFile`、`logoBlur`、`updateJSONURL`、`displayURL`/`modUrl`、`credits`、`authors`、`displayTest`（默认 `MATCH_VERSION`）、`namespace`、`enumExtensions`（21.0.10-beta 起，枚举扩展改为数据驱动 JSON，通过 `[[mods]]` 的 `enumExtensions` 键指定）。`https://zh-neoforge.netlify.app/docs/1.20.4/gettingstarted/modfiles`（官方 1.20.4 文档中译镜像）、`https://docs.neoforged.net/docs/gettingstarted/modfiles/`、`https://neoforged.net/news/21.0release` [官方]
- `[[dependencies.<modid>]]`：`modId`（必填）、`type`（默认 `required`，可选 `required`/`optional`/`incompatible`/`discouraged`）、`reason`、`versionRange`（Maven Version Range，默认 `""` 匹配任意）、`ordering`（`NONE`/`BEFORE`/`AFTER`）、`side`（`BOTH`/`CLIENT`/`SERVER`）、`referralUrl`；循环 ordering 会崩。`https://docs.neoforged.net/docs/gettingstarted/modfiles/` [官方]
- Forge 1.21.1 官方 `mods.toml` 示例：`loaderVersion="[52,)"`、`clientSideOnly=false`、`displayTest="MATCH_VERSION"`、`modId="forge" ... mandatory=true versionRange="[52,)"`、`modId="minecraft" ... mandatory=true versionRange="[1.21.1,)"`；`loaderVersion` 对 `javafml`/`lowcodefml` 是 **Forge 版本的主版本号**。`https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/` [官方]
- `versionRange` 语法差异：**语法本身同为 Maven Version Range，没有证据显示 NeoForge 改了语法**；差异在键名/默认值/语义——NeoForge 用 `type` 表达强弱依赖且默认空范围，Forge 用 `mandatory` 布尔且必填 `versionRange`；NeoForge 官方警告 snapshots / pre-releases / release candidates 不遵循 Maven 版本规范、排序不保证。`https://docs.neoforged.net/docs/1.21.3/gettingstarted/modfiles`、`https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/` [官方]
- `features`：`[[features.<modid>]]`，官方 1.20.4 文档列 `javaVersion`（Maven 范围，应为 MC 支持的 Java 版本）与 `openGLVersion`（MC 要求 ≥3.2）；Astra 1.20.1 `mods.toml` 仅注释了 `openGLVersion` 一项。1.21.1 官方文档对 features 段的完整现状**未找到证据**（既不确认新增也不确认移除）。`https://zh-neoforge.netlify.app/docs/1.20.4/gettingstarted/modfiles` [官方 1.20.4 版]
- `displayTest`：Forge 1.20.1 注释列 `MATCH_VERSION`/`IGNORE_SERVER_VERSION`/`IGNORE_ALL_VERSION`/`NONE`，`NONE` 需自行用 `IExtensionPoint.DisplayTest` 实现；NeoForge 1.20.4 文档列 `displayTest` 默认 `MATCH_VERSION`、示例 `NONE`。**未找到 1.21.1 NeoForge 官方对 displayTest 枚举/IExtensionPoint 等价物的明确变更说明**。`https://docs.minecraftforge.net/en/latest/gettingstarted/modfiles/`、`https://zh-neoforge.netlify.app/docs/1.20.4/gettingstarted/modfiles` [官方] + 本地 `src/main/resources/META-INF/mods.toml:36-42`
- Access Transformer：默认仍为 `META-INF/accesstransformer.cfg`；20.3 起可在元数据里用 `[[accessTransformers]] file="..."`
  声明**多个** AT 并按顺序应用，未声明则回退默认路径；「两种格式在可预见的未来都会接受」。`https://neoforged.net/news/20.3release/`、`https://docs.neoforged.net/docs/1.21.5/advanced/accesstransformers/` [官方]
- AT 格式与通配符 `*()`：官方规范「`*` 通配符可替代方法名或字段名」「方法以成员名后的括号标识」，示例 `public net.minecraft.world.biome.Biome *()` = 把该类所有方法变 public，`protected net.minecraft.client.gui.GuiIngame *` = 所有字段。`https://github.com/TRUNKSNEO/ModLauncher/blob/master/FMLAT.md`（FML AT 规范副本）、`https://github.com/neoforged/AccessTransformers`（README 指向 FML Access Transformer specification）、`https://github.com/ChampionAsh5357/NeoForge-Docs/blob/d1ea5a1f80cdcebf65e41b7b8df15eb8e31fe450/docs/advanced/accesstransformers.md` [官方规范 / 官方组织]
- AT 解析器变化：1.21.2/1.21.3 起「ANTLR 不再随 NeoForge 提供，因 AT 系统重写为自定义解析器」——**不影响 1.21.1**。`https://neoforged.net/news/2024-retrospection/` [官方]
- `[[mixins]]`：`config`（必填）、`requiredMods`、`behaviorVersion`（Fabric Mixin 行为版本）；`[[accessTransformers]]`；`[modproperties.<modid>]`；入口点 `javafml` + `@Mod`，构造器可注入 `IEventBus`/`ModContainer`/`FMLModContainer`/`Dist`；`@Mod(dist = Dist.CLIENT)` 分离客户端入口；一个 toml 条目可对应 0 / 1 / 多个 `@Mod` 类。`https://docs.neoforged.net/docs/gettingstarted/modfiles/` [官方]
- Mixin 声明迁移：20.3 起「Mixin configs inside mods.toml」「No Gradle support is needed anymore to use Mixins」；FML PR #31 明确「旧的 manifest 条目与 `--mixin.config` 仍可用但不推荐」，新增 `--fml.mixinConfig`（在 mod list 计算完成后才添加配置）。`https://neoforged.net/news/20.3release/`、`https://github.com/neoforged/FancyModLoader/pull/31` [官方]
- `showAsDataPack` / `showAsResourcePack`：默认 false 时资源/数据合并进「Mod Resources」「Mod Data」包。`https://docs.neoforged.net/docs/gettingstarted/modfiles/` [官方]

### 3. 核心 API

- **事件总线**：根包 `net.minecraftforge.eventbus` → `net.neoforged.bus`，API 在 `net.neoforged.bus.api`；`@Cancelable` → `ICancellableEvent`；`post` 返回事件本身而非是否取消；`IEventListener` → `EventListener` 抽象类；`@SubscribeEvent` 不再继承、私有方法可用；抽象事件不可被监听；`IModBusEvent` 只能上 mod bus。`https://neoforged.net/news/20.2eventbus-changes` [官方]
- **Event.Result**：1.20.6 起移除，改用专用结果类；`@Event.HasResult` 弃用。`https://neoforged.net/news/21.0release`、`https://neoforged.net/news/2024-retrospection/` [官方]
- **注册表**：20.2 注册表重做，`IForgeRegistry` → 原版 `Registry` + `IRegistryExtension`；`ForgeRegistries.ITEMS.getValue(...)` → `BuiltInRegistries.ITEM.get(...)`；Forge 自定义注册表 → `NeoForgeRegistries` / `NeoForgeRegistries.Keys`（不再是 Supplier 包装）；`RegistryObject` → `DeferredHolder`（实现原版 `Holder`）；`RegisterEvent` 与 `DeferredRegister` 保留（后者是前者包装）；`DeferredRegister.Blocks/Items/DataComponents/Entities` 特化。`https://neoforged.net/news/20.2registry-rework/`、`https://docs.neoforged.net/docs/concepts/registries/` [官方]
- **能力（Capability）**：20.3 起拆为两套系统——`Data attachments`（`AttachmentType` + `NeoForgeRegistries.Keys.ATTACHMENT_TYPES`，支持 `IAttachmentSerializer`/`INBTSerializable`/Codec，`getData`/`hasData`/`setData`，`copyOnDeath`）与 `Capabilities`（`BlockCapability`/`EntityCapability`/`ItemCapability`，`Capabilities.ItemHandler.BLOCK/ITEM` 等）；注册 provider 用 `RegisterCapabilitiesEvent#registerBlockEntity/registerEntity/registerItem/registerBlock`，provider 类型为 `net.neoforged.neoforge.capabilities.ICapabilityProvider<O,C,T>`；查询走 `IItemStackExtension#getCapability`、`ILevelExtension#getCapability`。**注意同名不同义**：Forge 1.20.1 的 `net.minecraftforge.common.capabilities.ICapabilityProvider` 是「对象自身实现 + `LazyOptional`」，NeoForge 的 `ICapabilityProvider` 是「注册到事件里的 provider 函数」。Level attachments 被移除（改用 `SavedData`）；可序列化物品栈附件自动同步客户端。`https://neoforged.net/news/20.3capability-rework`、`https://aldak0.ru/javadoc/26.1.x/net/neoforged/neoforge/capabilities/RegisterCapabilitiesEvent.html`、`https://aldak0.ru/javadoc/1.21.1-21.1.x/net/neoforged/neoforge/common/extensions/IItemStackExtension.html`、`https://aldak0.ru/javadoc/1.21.1-21.1.x/net/neoforged/neoforge/common/extensions/ILevelExtension.html` [官方公告 + 三方 javadoc 镜像]
- **物品 NBT → Data Components**：1.20.5 起 `ItemStack` 不再有 `CompoundTag`，改为 `DataComponentType` 键值；`stack.getOrCreateTag().getInt("energy")` → `stack.getOrDefault(ENERGY, 0)`，`set`/`remove`/`update`；组件值必须不可变且正确实现 `equals`/`hashCode`；`ItemStack` 的栈附件（stack data attachments）被移除；`DataComponentType.Builder` 有 `persistent(Codec)`/`networkSynchronized(StreamCodec)`/`cacheEncoding`/`ignoreSwapAnimation`；`DataComponentMap`/`PatchedDataComponentMap`/`DataComponentPatch`；`DeferredRegister.DataComponents`。`https://neoforged.net/news/20.5release/`、`https://docs.neoforged.net/docs/items/datacomponents/` [官方]
- **ITeleporter / 跨维度传送**：`ITeleporter`（`net.neoforged.neoforge.common.util.ITeleporter`，含 `getPortalInfo`/`placeEntity`/`isVanilla`/`playTeleportSound`）在 1.20.6-neoforge javadoc 仍存在；**1.21 原版把 `PortalInfo` 全面替换为 `DimensionTransition`**（含目标 level、位置、速度、朝向、missingRespawnBlock、PostDimensionTransition），`Entity#changeDimension(ServerLevel)` → `changeDimension(DimensionTransition)`，新增 `Entity#canUsePortal`/`canChangeDimensions`/`setAsInsidePortal`、`Portal`/`PortalProcessor`，`findDimensionEntryPoint` → `Portal#getPortalDestination`，`handleNetherPortal` → `handlePortal`，`teleportToWithTicket` 移除。**NeoForge 1.21 未提供 ITeleporter 的一对一等价 hook（未找到证据）**，跨维度传送改为遵循原版 `DimensionTransition`/`Portal` 路径；NeoForge 侧仍有 `EntityTravelToDimensionEvent`（1.21 issue 讨论其触发位置）。`https://github.com/The-Stray-Moon/MobChatter/blob/main/docs/version-differences/03-1.20.6-to-1.21/10.md`（ChampionAsh5357 1.20.6→1.21 Primer 文本，官方 21.0release 指向该 primer）、`https://mappings.dev/1.21/net/minecraft/world/level/portal/DimensionTransition.html`、`https://github.com/neoforged/NeoForge/issues/1263`、`https://nekoyue.github.io/ForgeJavaDocs-NG/javadoc/1.20.6-neoforge/net/neoforged/neoforge/common/util/ITeleporter.html` [Primer(官方推荐) / 官方 issue / javadoc 镜像]
- **网络**：Forge 1.20.1 `net.minecraftforge.network` 的 `NetworkRegistry.ChannelBuilder` / `SimpleChannel` / `PacketDistributor.PLAYER.with(...)` / `NetworkEvent.Context#setPacketHandled` / `enqueueWork`；Forge 1.21 javadoc 中 `PacketDistributor` 已变为 `record`、`with(Supplier)` → `with(T)`、`SimpleChannel.send` → `Channel.send(Object, PacketTarget)`。NeoForge 侧为 `net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent` + `net.neoforged.neoforge.network.registration.PayloadRegistrar` + `net.neoforged.neoforge.network.PacketDistributor` + 原版 `CustomPacketPayload`/`StreamCodec`/`ByteBufCodecs`/`NeoForgeStreamCodecs`；`event.registrar("1")` 设置网络版本；`play*`/`configuration*`/`common*` 与 `*ToClient`/`*ToServer`/`*Bidirectional`；`RegisterClientPayloadHandlersEvent`；`IPayloadContext#enqueueWork`、`HandlerThread.NETWORK/MAIN`；客户端 payload ≤1 MiB、服务端 payload <32 KiB。`https://docs.neoforged.net/docs/1.21.1/networking/payload`、`https://docs.neoforged.net/docs/1.20.6/networking/payload/`、`https://neoforged.net/news/20.5release/`、`https://docs.minecraftforge.net/en/1.20.1/networking/simpleimpl/`、`https://mcstreetguy.github.io/ForgeJavaDocs/1.21-latest/net/minecraftforge/network/PacketDistributor.html` [官方 + javadoc 镜像]
- **IForge\* 扩展接口** → `net.neoforged.neoforge.common.extensions.I*Extension`（`IItemStackExtension`、`ILevelExtension`、`IRegistryExtension`、`IBlockGetterExtension` 等），1.21.1 javadoc 中 `IItemStackExtension` 已**不再继承** `ICapabilityProvider`/`ICapabilitySerializable`/`INBTSerializable`，改为直接提供 `getCapability(ItemCapability...)`。`https://aldak0.ru/javadoc/1.21.1-21.1.x/net/neoforged/neoforge/common/extensions/IItemStackExtension.html`、`https://neoforged.net/news/20.2registry-rework/` [javadoc 镜像 + 官方公告]
- **dist 判定**：`DistExecutor` 在 21.0 被移除且无替代；改用 `if (FMLLoader.dist == ...)`、分离入口点、`@Mod(dist = Dist.CLIENT)`、构造器注入 `Dist`；`net.minecraftforge.api.distmarker.Dist` → `net.neoforged.api.distmarker.Dist`（20.2 重命名脚本）；`FMLJavaModLoadingContext#get` 移除，mod bus 由构造器参数提供；`ModLoadingContext#registerConfig` → `ModContainer#registerConfig`。`https://neoforged.net/news/21.0release`、`https://docs.neoforged.net/docs/gettingstarted/modfiles/`、`https://gist.github.com/Technici4n/facbcdf18ce1a556b76e6027180c32ce/revisions` [官方]
- **注册与握手差异**：NeoForge 的 `RegisterEvent`、`RegisterPayloadHandlersEvent`、`RegisterCapabilitiesEvent` 都在 **mod bus**；`event.registrar("1")` 承担原 Forge `networkProtocolVersion` 的角色；配置阶段（configuration phase）payload 与 `Configuration Tasks` 是 1.20.2 起原版引入的新握手阶段，20.4 网络重构专门适配。`https://docs.neoforged.net/docs/1.21.1/networking/payload`、`https://neoforged.net/news/20.2release`、`https://neoforged.net/news/21.0release` [官方]

### 4. 1.21 原版数据 / 注册变化

- **ResourceLocation**：构造器私有化，改用 `fromNamespaceAndPath` / `parse` / `withDefaultNamespace` 及 `tryBuild`/`tryParse`。`https://neoforged.net/news/21.0release` [官方]
- **数据包目录去复数化（depluralisation）**：`tags/blocks→tags/block`、`tags/entity_types→tags/entity_type`、`tags/fluids→tags/fluid`、`tags/items→tags/item`、`tags/game_events→tags/game_event`、`tags/functions→tags/function`；`recipes→recipe`、`advancements→advancement`、`structures→structure`、`loot_tables→loot_table`、`predicates→predicate`、`item_modifiers→item_modifier`、`functions→function`。`https://neoforged.net/news/21.0release`、`https://minecraft.wiki/w/Template:Data_pack_format` [官方 + Wiki]
- **Codec / 数据驱动注册表**：附魔不再是静态内置注册表而是数据包注册表，方法改接 `Holder`，`Enchantments` 字段改为 `ResourceKey`，效果由 `EnchantmentEffectComponents` 驱动；需通过 `RegistryAccess`/`HolderLookup.Provider` 查询。`https://neoforged.net/news/21.0release`、`https://github.com/The-Stray-Moon/MobChatter/blob/main/docs/version-differences/03-1.20.6-to-1.21/06.md` [官方 + Primer]
- **pack_format**：1.20/1.20.1 资源包 = 15、数据包 = 15；**1.21 / 1.21.1 资源包 = 34、数据包 = 48**；1.21 数据包格式 48 的破坏性变更含「数据驱动附魔/画作，item sub-predicate 的 `enchantment`→`enchantments`，`loot_tables` 与 `tags/items` 等旧目录改名，`functions`→`function`，属性改为单个 resource location id」；1.20.5/1.20.6 数据包格式 41 已把「物品栈上的非结构化 NBT」替换为结构化组件并移除 item predicate 的 `durability`/`potions`/`nbt`/`enchantments` 字段。`https://minecraft.wiki/w/Java_Edition_1.21`、`https://zh.minecraft.wiki/w/Java%E7%89%881.21.1`、`https://minecraft.wiki/w/Template:Data_pack_format`、`https://minepacks.org/guides/reference/pack-format` [Wiki + 三方]
- **pack.mcmeta 字段**：1.21/1.21.1 仍是单个 `pack_format` 整数；`min_format`/`max_format` 是 1.21.9 起（格式 88）才引入、且 `supported_formats` 被弃用，与本目标版本无关。`https://zh.minecraft.wiki/w/Template:Data_pack_format`、`https://minepacks.org/guides/reference/pack-format` [Wiki + 三方]
- **dimension / dimension_type**：维度定义 JSON 仍在 `data/<命名空间>/dimension/`，维度类型在 `data/<命名空间>/dimension_type/`，维度标签在 `data/<命名空间>/tags/dimension/`；根对象为 `type`（维度类型）+ `generator`（`debug`/`flat`/`noise`）；维度定义只在服务端启动时加载一次、`/reload` 无效；Wiki 历史表中 1.21 → 1.21.1 无目录/格式变更（1.21.2 才加 `overworld_winter_drop` 预设）。`https://zh.minecraft.wiki/w/%E7%BB%B4%E5%BA%A6%E5%AE%9A%E4%B9%89%E6%A0%BC%E5%BC%8F?variant=zh-cn`、`https://minecraft.gamepedia.com/zh/wiki/%E8%87%AA%E5%AE%9A%E4%B9%89%E7%BB%B4%E5%BA%A6?variant=zh-hant` [Wiki]
- **资源包/语言文件合并**：NeoForge 默认把 mod 资源合并进「Mod Resources」资源包、数据合并进「Mod Data」数据包；`showAsResourcePack`/`showAsDataPack` 可改为独立显示；`displayName`/`description` 支持语言文件本地化（Translating Mod Metadata）。`https://docs.neoforged.net/docs/gettingstarted/modfiles/`、`https://zh-neoforge.netlify.app/docs/1.20.4/gettingstarted/modfiles` [官方]
- **数据组件对旧存档 NBT 迁移的影响**：原版 1.20.5 已把物品栈 NBT 换成组件（数据包格式 41），跨 1.20 → 1.21 的世界升级依赖原版 DataFixer（Botania 1.21 迁移笔记写「support world upgrades from 1.20, will need datafixers」）；自定义组件需自带 `persistent(Codec)` 才能随存档持久化。Astra `docs/16-independent-build.md` 的迁移是 **`level.dat` 中 `Data.WorldGenSettings.dimensions` 的 Immersive Portals 维度定义清理**（`tools/migrate_ip_world.py`），与物品栈 NBT→组件不是同一问题，不因 1.21 组件化而自动失效，但 1.21 世界生成数据格式升级会另行影响旧存档。`https://minecraft.wiki/w/Template:Data_pack_format`、`https://github.com/VazkiiMods/Botania/blob/1.20.x/doc/1.21-notes.md`、`https://docs.neoforged.net/docs/items/datacomponents/` [Wiki + 三方 + 官方]

### 5. 构建链

- **ModDevGradle (`net.neoforged.moddev`)**：官方插件页示例 `version '1.0.11'`，`neoForge { version = "21.0.103-beta" }`，明确「We currently only support NeoForge versions later than 21.0.x」；兼容 Gradle 8.8、支持 configuration cache；`validateAccessTransformers`；`runs { client/client(); data/data(); server/server() }` 与 `gameTestServer`；`mods { <name> { sourceSet sourceSets.main } }`；`neoFormVersion` Vanilla-mode；`neoForge.parchment.*`；`unitTest`/JUnit；`addModdingDependenciesTo`；`net.neoforged.moddev.repositories` settings 插件。`https://docs.neoforged.net/toolchain/docs/plugins/mdg/`、`https://docs.neoforged.net/toolchain/docs/plugins/mdg` [官方]
- **Java 21 toolchain**：MDG 官方示例在 `settings.gradle` 用 `org.gradle.toolchains.foojay-resolver-convention` 自动下载 JDK；NeoForge 20.5 起要求 Java 21 / Gradle ≥ 8.6；Forge 官方入门亦要求 Java 21。`https://docs.neoforged.net/toolchain/docs/plugins/mdg/`、`https://neoforged.net/news/20.5release/`、`https://docs.minecraftforge.net/en/latest/gettingstarted/` [官方]
- **官方 mappings**：NeoForge 20.2 起「MojMaps everywhere」，2025 回顾称 official mappings 自 1.17 起为 Forge/NeoForge 唯一支持的映射集，26.1 起 Mojang 干脆去掉混淆；MDG 通过 NeoForm 生成已命名（Mojang 名）的 Minecraft jar，可选 Parchment 补参数名/Javadoc。`https://neoforged.net/news/20.2release`、`https://neoforged.net/news/2025-retrospection`、`https://forge.moddedmc.wiki/toolchain/docs/parchment` [官方]
- **Mixin AP / MixinExtras**：20.3 起「MixinExtras ships with NeoForge and is enabled automatically ... nothing required in your build.gradle」；20.3 起 `[[mixins]]` 声明使「No Gradle support is needed anymore to use Mixins」；20.4 起改用 Fabric 版 Mixin；`[[mixins]]` 的 `behaviorVersion` 可指定 Fabric Mixin 行为版本。`https://neoforged.net/news/20.3release/`、`https://neoforged.net/news/21.0release`、`https://neoforged.net/news/2024-retrospection/`、`https://docs.neoforged.net/docs/gettingstarted/modfiles/` [官方]
- **JarJar**：NeoForge 侧同样在构建时生成 `META-INF/jarjar/metadata.json`；用 `jarJar(implementation(...)) { version { prefer '2.0' } }`，可 `strictly '[2.0,3.0)'` 指定兼容范围；支持 `jarJar files(...)`（文件名作 artifact-id、MD5 作版本）与 `jarJar project(":coremod")`；FML 依据 group/artifact-id 去重、嵌入 jar 的 Java module name 需唯一。**1.21.8 及以前**（含 1.21.1）开发运行时还需 `additionalRuntimeClasspath` 把非 MC 库加到 runs；1.21.9 起 classpath 上任意依赖自动加载。`https://docs.neoforged.net/toolchain/docs/dependencies/jarinjar/`、`https://docs.neoforged.net/toolchain/docs/plugins/mdg`、`https://forge.moddedmc.wiki/toolchain/docs/dependencies/nonmclibs` [官方]
- **旧 Forge JarJar 语法**（对照）：`jarJar.enable()`、`jarJar(group/name/version)`、`jarJar.pin`、`jarJar.fromRuntimeConfiguration()`、`META-INF/jarjar/metadata.json`。`https://docs.minecraftforge.net/en/fg-5.x/dependencies/jarinjar/` [官方]
- **`MixinConfigs` manifest 与 `--mixin`**：NeoForge 推荐 `[[mixins]]`；FML PR #31 明确旧 manifest 条目和 `--mixin.config` 仍可用但 discourage，新增 `--fml.mixinConfig`；Astra 用的是 `MixinConfigs` manifest 属性 + `--mixin <config>` 运行参数 + `mixin.env.remapRefMap`/`mixin.env.refMapRemappingFile`。`https://github.com/neoforged/FancyModLoader/pull/31` [官方]
- **refmap 重映射**：NeoForge 官方 20.2release 的「MojMaps everywhere」与 20.3release 的「No Gradle support is needed anymore」意味着 SRG refmap 重映射链消失；第三方资料明确「NeoForge 1.20.2+ 官方映射，不需要 refmap」「NeoForge 从 1.20.5 起运行时不再用 SRG」，但**NeoForge 官方未发布单篇「移除运行时 SRG」的公告**（2025 回顾只说 26.1 起不再混淆）。`https://github.com/Huziyang520/minecraft-mod-dev-public/blob/main/references/05-mixin-api.md`、`https://jar.tools/kb/minecraft-mappings-explained` [三方]
- **ForgeGradle 7 / Renamer 现状**：本地 `build.gradle` 用 `net.minecraftforge.gradle [7.0,8)` + `net.minecraftforge.renamer 1.1.8+`，`renamer.mappings.from minecraft.dependency.toSrgFile`、`renamer.classes(...)`、`renamer.convert(...)`；第三方 FG7 CI 测试工程显示 FG7 可用于 Java 21 + `mappings channel: official` + `accessTransformers = true` + `net.minecraftforge.jarjar` 插件，并注明「Forge 1.21.6+ 使用 EventBus 7 需 eventbus-validator AP」；spark 的 Forge 1.21 构建则仍用 FG6 + `reobf` + `createMcpToSrg`。**Forge 官方对 1.21.1 应使用 FG6 还是 FG7、Renamer 是否适用，未找到明确证据**。`https://github.com/Choonster-Minecraft-Mods/ForgeGradle7CITestMod/blob/master/build.gradle`、`https://github.com/aromaa/spark/blob/master/spark-forge/build.gradle` [三方]

### 6. `gradle/dev-mods.gradle` 可用性结论

本地 `gradle/dev-mods.gradle` 的关键依赖点：

| 行 | 用到的 API | NeoForge 21.1 / MDG 下 |
|---|---|---|
| `:7-31` | `rewriteWildcardAccess` 把 `META-INF/accesstransformer.cfg` 中 `*()` 临时补 `V` 再还原（注释：Renamer 2.2.3 经 ASM 传 Forge 通配方法描述符） | 为 Renamer 缺陷的绕过；MDG 无 Renamer，逻辑无对象。AT 规范本身仍支持 `*()` |
| `:61-69` | Gradle `ivy { ... metadataSources { artifact() } }` 本地 Ivy | Gradle 原生能力，**可保留**（但 bundle 里 28 个 jar 是 1.20.1 Forge SRG 产物） |
| `:84-91`, `:105-142` | `renamer.dependency(artifact.coordinate) { ... }` 重映射 28 个生产 JAR、嵌套 JiJ 替换 | **无对应 API**，MDG 无 `renamer.*` 扩展 |
| `:182-187` | `renamer.convert('devSrgToNamed', minecraft.dependency.toSrgFile, 'SRG')` 生成 `srg-to-named.srg` | **无对应 API**（Mojang 名运行时，不需要 srg→named） |
| `:189-196` | `minecraft.runs.configureEach { args '--mixin', ...; systemProperty 'mixin.env.remapRefMap', 'true'; ...refMapRemappingFile }` | `minecraft.runs` 扩展不存在；应改 `neoForge.runs` 的 `programArguments`/`systemProperties`，且 refmap 属性不再需要 |
| `:215-225` | `minecraft.runs.named('client') { extraLibraries ... }`、`tasks.matching { it.name == 'runClient' }` | MDG 用 `neoForge { runs { ... } }` + `mods { ... }` / `additionalRuntimeClasspath`，`extraLibraries` 未找到对应物 |

**结论：整体不可直接用**。可复用的只有 Gradle 原生部分（Ivy 仓库定义、`bundle.json` 校验、`devBundleStatus` 的 SHA-256/路径校验、客户端 shaderpack 复制）；所有 `renamer.*`、`minecraft.dependency.toSrgFile`、`minecraft.runs.*`、`extraLibraries`、refmap 系统属性必须重写或删除。且 28 个 JAR 作为 1.20.1 Forge 产物本身不跨版本（属依赖审计范围，本组只指出平台层原因）。

---

## ③ API / 配置 / 构建差异清单（1.20.1 Forge → 1.21 对应物）

> 「Forge 1.21.1」列仅在该项有官方 1.21.1 / 1.21-latest 证据时填写，否则「未找到证据」。

| # | 1.20.1 Forge（Astra 现状） | Forge 1.21.1 | NeoForge 21.1.x（1.21.1） | 证据 |
|---|---|---|---|---|
| 1 | `META-INF/mods.toml` | 仍 `mods.toml`（官方示例） | `META-INF/neoforge.mods.toml`（20.5 起唯一） | [官方] |
| 2 | `loaderVersion="[47,)"`（FML/Forge 主版本） | `loaderVersion="[52,)"` | 加载器版本与 NeoForge 版本解耦，`[1,)`/目标 MDK `loader_version_range` | [官方] |
| 3 | `modId="forge"` 依赖 | 仍 `forge` | `modId="neoforge"` | [官方] |
| 4 | `mandatory=true/false` | 仍 `mandatory` | `type="required"/"optional"/"incompatible"/"discouraged"` | [官方] |
| 5 | `versionRange` Maven range（必填） | 同语法 | 同语法，默认 `""` 匹配任意；另有 `reason`/`referralUrl` | [官方] |
| 6 | `displayTest`（含 `IExtensionPoint.DisplayTest`） | 仍 `displayTest="MATCH_VERSION"` | `displayTest`（默认 `MATCH_VERSION`）；1.21.1 枚举细节未找到证据 | [官方] |
| 7 | `clientSideOnly` | 仍支持，`showAsResourcePack` | 官方 1.21.1 文档未列 `clientSideOnly`；新增 `showAsDataPack`；分离入口用 `@Mod(dist=...)` | [官方] |
| 8 | `accessTransformers = []`（数组） | 未找到证据 | `[[accessTransformers]] file=...`（可多个），默认 `META-INF/accesstransformer.cfg` | [官方] |
| 9 | `META-INF/accesstransformer.cfg`（SRG 名） | 未找到证据 | 路径不变、改为 Mojang 名描述符；`*()` 通配仍受规范支持；1.21.2 起解析器重写 | [官方] |
| 10 | `#[features.<id>]`（仅 `openGLVersion` 注释） | 未找到证据 | `[[features.<id>]]` 含 `javaVersion`/`openGLVersion`（1.20.4 官方） | [官方] |
| 11 | jar manifest `MixinConfigs` + `--mixin` + `mixin.env.refMapRemappingFile` | 未找到证据 | `[[mixins]] config=...`（可带 `requiredMods`/`behaviorVersion`）；`--fml.mixinConfig`；MixinExtras 内置；无需 refmap | [官方] |
| 12 | `net.minecraftforge.eventbus.api` / `@Cancelable` / `Event.Result` | 未找到证据 | `net.neoforged.bus.api` / `ICancellableEvent` / 专用结果类 | [官方] |
| 13 | `FMLJavaModLoadingContext#get()`、`DistExecutor` | 未找到证据 | 构造器注入 `IEventBus`/`ModContainer`/`Dist`；`FMLLoader.dist` | [官方] |
| 14 | `ForgeRegistries` / `IForgeRegistry` / `RegistryObject` | 未找到证据 | `BuiltInRegistries` / `NeoForgeRegistries` / 原版 `Registry`+`IRegistryExtension` / `DeferredHolder` | [官方] |
| 15 | `DeferredRegister` / `RegisterEvent` | 未找到证据 | 同名保留，`net.neoforged.neoforge.registries`；特化 `DeferredRegister.Blocks/Items/DataComponents/Entities` | [官方] |
| 16 | `IForge*` 扩展接口 | 未找到证据 | `net.neoforged.neoforge.common.extensions.I*Extension` | [官方/javadoc] |
| 17 | `Capability<T>` / `@CapabilityInject` / `LazyOptional` / `AttachCapabilitiesEvent` | 未找到证据 | `BlockCapability`/`EntityCapability`/`ItemCapability` + `RegisterCapabilitiesEvent` + `ICapabilityProvider<O,C,T>`；数据侧 `AttachmentType`（`NeoForgeRegistries.Keys.ATTACHMENT_TYPES`） | [官方] |
| 18 | `ItemStack#getOrCreateTag()` / `CompoundTag` | 已随原版 1.20.5 移除（数据包格式 41） | `DataComponentType` / `DataComponentMap` / `DataComponentPatch` / `ItemStack#set,getOrDefault,update,remove` | [官方/Wiki] |
| 19 | `ITeleporter` + `PortalInfo` + `Entity#changeDimension(ServerLevel)` | 未找到证据 | 原版 `DimensionTransition` + `Portal`/`PortalProcessor` + `changeDimension(DimensionTransition)`；无 NeoForge 等价 hook | [Primer/官方] |
| 20 | `net.minecraftforge.network` + `SimpleChannel` + `ChannelBuilder` + `PacketDistributor.<X>.with(Supplier)` | `PacketDistributor` 变 `record`；`Channel.send(Object, PacketTarget)`；`with(T)` | `net.neoforged.neoforge.network.*` + `RegisterPayloadHandlersEvent` + `PayloadRegistrar` + `CustomPacketPayload`/`StreamCodec` + `PacketDistributor.sendToServer/sendToPlayer/...` | [官方/javadoc] |
| 21 | `networkProtocolVersion()` 握手 | 未找到证据 | `event.registrar("1")` + configuration phase payload / Configuration Tasks | [官方] |
| 22 | Java 17 toolchain、`mappings channel: official` + SRG 运行时 | Java 21；mappings 仍 official | Java 21；Mojang 名运行时，无 SRG | [官方] |
| 23 | FG7 `[7.0,8)` + `net.minecraftforge.renamer 1.1.8+`、`renamer.*`、`reobf`/`renameJar` | FG6/FG7 归属未找到官方证据 | `net.neoforged.moddev`（MDG）或 `net.neoforged.gradle`（NeoGradle）；`neoForge { version; runs; mods; parchment; validateAccessTransformers }` | [官方] |
| 24 | `spaceDynamics` 自定义配置 + 手写 `META-INF/jarjar/metadata.json` | Forge JarJar（FG5 `jarJar.enable()`/`pin`） | `jarJar(implementation(...)) { version { prefer; strictly } }`；同样生成 `META-INF/jarjar/metadata.json`；1.21.8- 需 `additionalRuntimeClasspath` | [官方] |
| 25 | `pack.mcmeta` `pack_format=15` | 资源包 34 / 数据包 48 | 同左（原版事实） | [Wiki] |
| 26 | `data/<ns>/recipes/`、`loot_tables/`、`tags/items/` | 同原版去复数化 | `recipe/`、`loot_table/`、`tags/item/` 等 | [官方] |
| 27 | `data/<ns>/dimension/`、`dimension_type/` | 不变 | 不变 | [Wiki] |
| 28 | `net.minecraftforge.api.distmarker.Dist` | 未找到证据 | `net.neoforged.api.distmarker.Dist`；`FMLLoader.dist` | [官方] |

---

## ③附 平台层内容缺失（1.20.1 Forge 有、1.21 NeoForge 无直接对应）

按「是否有等价物」分类，均为**机制级**缺口，不是单纯改名：

1. **SRG 运行时命名体系**：无对应物。NeoForge 20.2 起 MojMaps everywhere，运行时直接使用 Mojang 名；`srg-to-named.srg`、`toSrgFile`、`renameJar`/`reobf` 无意义。[官方]
2. **Renamer 插件及其整套 Gradle DSL**：`renamer.dependency`、`renamer.classes`、`renamer.convert`、`renamer.mappings.from`、`renamer.enableMixinRefmaps`、`renamer.mixin.generatedMappings` 在 MDG/NeoGradle 无对应物。[官方 + 本地]
3. **生产 JAR / 开发 JAR 重映射的开发时依赖模型**：`gradle/dev-mods.gradle` 用本地 Ivy + Renamer 重映射 28 个 SRG 生产 JAR；NeoForge 侧开发依赖直接是 Mojang 名的 mod 制品，无「重映射后加入 classpath」这一步。[官方 + 本地]
4. **SRG refmap 握手**：`mixin.env.remapRefMap` / `mixin.env.refMapRemappingFile` 组合无对应物；Mixin 配置改由 `[[mixins]]` 声明，MixinExtras 内置。[官方 + 三方]
5. **Forge Capability 的单体模型**：`Capability<T>` + `@CapabilityInject` + `ICapabilityProvider`（对象自身实现）+ `LazyOptional` + `AttachCapabilitiesEvent` 被拆成 Attachments + 三类 Capability + `RegisterCapabilitiesEvent`，**不是一一替换**；`net.minecraftforge.common.capabilities.ICapabilityProvider` 与 `net.neoforged.neoforge.capabilities.ICapabilityProvider` 同名不同义。[官方]
6. **`ITeleporter` 钩子**：NeoForge 1.21 无直接等价 hook（未找到证据）；跨维度传送必须按原版 `DimensionTransition`/`Portal`/`PortalProcessor` 重写，Astra 的「自研有界预载握手」需重新挂接（`EntityTravelToDimensionEvent` 语义与触发位置在 1.21 也被调整过）。[Primer + 官方 issue]
7. **`ForgeRegistries` / `IForgeRegistry` / `RegistryObject` 三件套**：改为原版注册表 + `BuiltInRegistries`/`NeoForgeRegistries`/`DeferredHolder`，没有 Forge 独立注册表层。[官方]
8. **`IForge*` 扩展接口体系**：改为 `I*Extension`，且 1.21.1 `IItemStackExtension` 不再继承 capability 接口，原以 `IForgeItemStack.getCapability` 为入口的代码无直接对应。[官方/javadoc]
9. **`SimpleChannel` / `NetworkRegistry` 握手模型**：`ChannelBuilder` + `networkProtocolVersion()` + `NetworkEvent.Context#setPacketHandled` 无对应物，改为 `CustomPacketPayload` + `StreamCodec` + `PayloadRegistrar` + configuration tasks。[官方]
10. **`DistExecutor` / `FMLJavaModLoadingContext#get` / `ModLoadingContext#registerConfig`**：21.0 明确「DistExecutor was removed without replacement」。[官方]
11. **`@Cancelable` / `Event.Result` / `@Event.HasResult` / 泛型事件**：改为 `ICancellableEvent`、专用结果类，泛型事件弃用待移除。[官方]
12. **`mods.toml` 的 `mandatory` / `clientSideOnly` / `accessTransformers = []` / `clientSideOnly` 驱动的隐式 displayTest**：NeoForge 官方 1.21.1 文档未列 `clientSideOnly`，改由 `@Mod(dist=...)` 与 `type` 显式承担（后者为「无直接对应」）。[官方]
13. **Forge 1.20.1 的 `loaderVersion` = FML/Forge 主版本**：NeoForge 加载器版本与 NeoForge 版本解耦，`[47,)`/`[52,)` 这类写法无对应语义。[官方]

---

## ④ 对 Astra 的影响分级与推荐目标平台

### 阻塞（必须先解决，否则无法编译/加载）

| ID | 项 | 依据（本地文件 : 行） |
|---|---|---|
| B1 | Java 17 → Java 21 toolchain；Gradle/wrapper 与 JDK 下载策略 | `build.gradle:18`、`gradle.properties`（`minecraft_version=1.20.1`） |
| B2 | FG7 + Renamer 工具链整体替换；`renamer.mappings.from minecraft.dependency.toSrgFile`、`renamer.classes(...)`、`renameJar` 发布产物 | `build.gradle:9-10, 200, 209-224, 236` |
| B3 | `gradle/dev-mods.gradle` 的 `renamer.*` / `minecraft.runs.*` / `extraLibraries` / refmap 属性全部失效；28 个 1.20.1 SRG 生产 JAR 不能重映射复用 | `gradle/dev-mods.gradle:7-31, 84-142, 182-196, 215-225`；`build.gradle:125` |
| B4 | 元数据文件名与依赖键：`mods.toml`→`neoforge.mods.toml`、`modId="forge"`→`neoforge`、`mandatory`→`type`、`loaderVersion` | `src/main/resources/META-INF/mods.toml:9, 42, 48, 55-95`；`build.gradle:171` |
| B5 | 构建脚本的 `minecraft { ... }` 块、`minecraft.dependency(...)`、`minecraft.mavenizer`、`maven fg.forgeMaven` 等 FG7 专有 DSL 与仓库 | `build.gradle:24-27, 68-78, 117` |
| B6 | 物品栈 NBT 全面 Data Components 化（涉及装备能量、火箭/货物/舱段数据等所有 `getOrCreateTag` 路径） | 本地 `src` 中 `CompoundTag`/`getOrCreateTag` 广泛出现；`https://neoforged.net/news/20.5release/` |
| B7 | `ITeleporter` + 自研有界预载握手需按 `DimensionTransition`/`Portal` 重写 | `src/main/java/cn/minerealms/ImmersiveAstra/transition/FlightTeleporter.java`、`FlightTransferCoordinator.java`、`src/main/java/cn/minerealms/ImmersiveAstra/FlightDimensionTransition.java`（注意后者是 Astra 自研类，与原版 1.21 `DimensionTransition` 同名不同物） |
| B8 | 网络层从 `SimpleChannel`/`ChannelBuilder` 改为 Payload 注册，涉及 `RocketNetwork`/`FlightNetwork`/`TerrainNetwork`/`IntegrationNetwork`/`StationNetwork`/`TelemetryScreenNetwork` 等 | 本地 `src/main/java/cn/minerealms/ImmersiveAstra/network/*`、`station/StationNetwork.java`、`telemetry/TelemetryScreenNetwork.java` |
| B9 | 注册表/事件总线/扩展接口包名与类型全量改写；`FMLJavaModLoadingContext`/`DistExecutor` 等移除 | `src/main/java/cn/minerealms/ImmersiveAstra/ExampleMod.java` 等 |
| B10 | 4 个 mixin 配置的声明方式与 refmap 模型；`MixinConfigs` manifest 属性 | `build.gradle:187`；`gradle/dev-mods.gradle:189-196`；`src/main/resources/*.mixins.json` |

### 需改写（有等价物，工作量可控但需逐项验证）

| ID | 项 | 依据 |
|---|---|---|
| R1 | `pack.mcmeta` `pack_format` 15 → 34（资源）/ 48（数据）语义核对 | `build.gradle:171` |
| R2 | 资源/数据目录去复数化（recipes/tags/loot_tables/advancements…）与配方/战利品表/标签 JSON 字段 | `https://neoforged.net/news/21.0release` |
| R3 | Orekit 12.2.1 的 `spaceDynamics` 手写 `META-INF/jarjar/metadata.json` → MDG `jarJar(implementation(...))` + `strictly/prefer`；1.21.8- 还需 `additionalRuntimeClasspath` | `build.gradle:80-83, 120, 138-149, 160-161` |
| R4 | `dynamicsMetadata` 自定义任务可保留思路，但应优先采用官方 JarJar 生成器（含 FML 去重的 group/artifact-id 规则） | `build.gradle:138-149` |
| R5 | `DeferredRegister`/`RegisterEvent`/`RegisterCapabilitiesEvent` 注册点重挂；若有 Forge Capability 使用需拆成 AttachmentType + Capability | 本地 `RocketRegistry.java`、`LaunchComplexRegistration.java` 等 |
| R6 | dist 判定与客户端/服务端入口分离（`@Mod(dist=Dist.CLIENT)`、构造器注入 `Dist`） | `https://neoforged.net/news/21.0release` |
| R7 | `displayTest` / `features` / `[[accessTransformers]]` / `[[mixins]]` / `enumExtensions` 元数据补齐 | `mods.toml:36-48, 96-100` |
| R8 | `ResourceLocation` 构造器 → `fromNamespaceAndPath`/`parse`；大量 `new ResourceLocation(...)` 调用 | `https://neoforged.net/news/21.0release` |
| R9 | 旧世界 NBT 迁移工具需重新验证：1.21 世界生成/存档格式升级叠加 Data Components，现有 `tools/migrate_ip_world.py` 只处理 `Data.WorldGenSettings.dimensions` | `docs/16-independent-build.md` |
| R10 | `devBundleStatus` 的 SHA-256 / 路径校验、shaderpack 复制、Ivy 仓库定义可保留，但与 MDG `mods { }`/`runs` 整合 | `gradle/dev-mods.gradle:53-69, 152-180, 197-213` |

### 无影响 / 影响很小

| ID | 项 | 理由 |
|---|---|---|
| N1 | `META-INF/jarjar/metadata.json` 路径本身 | NeoForge JarJar 仍生成同一路径 [官方] |
| N2 | `data/<ns>/dimension/`、`dimension_type/` 目录布局 | 1.21/1.21.1 无目录变更 [Wiki] |
| N3 | `META-INF/accesstransformer.cfg` 默认路径与 `*()` 通配符语法 | 规范仍支持，默认路径不变（1.21.2 才重写解析器）[官方] |
| N4 | Maven Version Range 语法本身 | 两边一致，差异在键名/默认值 [官方] |
| N5 | Gradle 原生 Ivy 仓库、`JsonSlurper`、`MessageDigest` 校验逻辑 | 与加载器无关 |
| N6 | Astra 自研 `FlightDimensionTransition` 的**类名** | 只是与新增原版类同名，需改 import/避免歧义，属 R 级而非阻塞 |
| N7 | `official` mapping channel 的选择 | NeoForge 同样以 Mojang 名为唯一支持映射集，开发体验一致 [官方] |

### 推荐目标平台

| 维度 | Forge 1.21.1（52.1.x） | NeoForge 21.1.x（21.1.2xx） |
|---|---|---|
| 官方支持状态 | 1.21.1 在 full support；52.1.20 于 2026-10 仍在发版；1.21（51.x）已 minimal [官方] | 官方明确「continue to support 1.21.1」，2024 回顾称 4000+ mods、首个广泛采用版本；1.21（21.0.x）已被放弃 [官方] |
| 元数据改动 | 保留 `mods.toml`、`mandatory`、`modId="forge"`，只需 `loaderVersion="[52,)"`、`versionRange` 调整 [官方] | 需改名 + 全部依赖键改写 [官方] |
| API 改动 | 保留 `net.minecraftforge.*`；但 `PacketDistributor` 已变 record、`SimpleChannel`→`Channel` [javadoc] | 全量包名/类型重构，但有完整官方迁移博客与 1.21.1 专属文档版本 `docs.neoforged.net/docs/1.21.1/...` [官方] |
| 工具链确定性 | **Forge 官方对 1.21.1 该用 FG6 还是 FG7、Renamer 是否适用未找到明确证据**；第三方显示 FG6（含 reobf/createMcpToSrg）与 FG7（Java 21）并存 [三方] | MDG 官方明确「only support NeoForge versions later than 21.0.x」，`version = "21.0.103-beta"` 起，Gradle 8.8、Java 21、Parchment、JUnit、JarJar 均有官方页 [官方] |
| Mixin / MixinExtras | 未找到 1.21.1 官方说明 | 官方：`[[mixins]]`、MixinExtras 内置、无需 Gradle 支持、Fabric Mixin [官方] |
| 生态（1.21.1） | 有对应构建，但 NeoForge 侧 4000+ mods 与官方推荐更明确 [官方] | 更广 |

**推荐：NeoForge 21.1.x / Minecraft 1.21.1，配 ModDevGradle `net.neoforged.moddev` + Java 21 + official mappings（可叠 Parchment）。**

理由：(a) 官方唯一明确「持续支持 1.21.1」并给出 1.21.1 专属文档版本的平台；(b) 工具链路径完全有官方证据（MDG 只支持 21.0.x 以上，正好覆盖 21.1.x），而 Forge 1.21.1 的 FG6/FG7 归属不明；(c) Astra 的 FG7+Renamer+SRG refmap 链**无论选哪个平台都要重写**，Forge 侧「元数据不用改」的省力优势远小于工具链不确定性；(d) 1.21（非 1.21.1）在两边都已被降级/放弃，不应作为目标。

**次选：Forge 1.21.1** —— 仅当 Astra 的 28 个 1.20.1 依赖（GTCEu / GCYR / KubeJS / AssimpLoader / JEI 等）被证实只有 Forge 1.21.1 版本时再考虑；这属于依赖生态审计范围，本组不越界判定。若选 Forge，仍需 B1/B2/B3/B5/B6/B7/B8 等阻塞项，只是省去 B4 的一部分与包名改写。

---

## 附：明确「未找到证据」的点

1. Forge 与 NeoForge 官方联合发布的 1.21 API 对照表 / 迁移 primer（NeoForge 官方只指向 ChampionAsh5357 的 1.21 primer）。
2. Forge 官方对 Minecraft 1.21.1 应使用 ForgeGradle 6 还是 7、以及 `net.minecraftforge.renamer` 是否适用于 1.21.1 的明确说明。
3. NeoForge 官方单篇声明「运行时 SRG 在具体哪一版被移除」（只有 20.2 的 MojMaps everywhere、20.5 的 Java 21/metadata 变更与 2025 回顾的 26.1 去混淆；1.20.5 说来自第三方）。
4. NeoForge 1.21.1 官方文档中 `displayTest` 枚举完整清单、`IExtensionPoint.DisplayTest` 等价物、`clientSideOnly` 是否仍受支持。
5. NeoForge 1.21.1 是否存在 `ITeleporter` 的一对一等价 hook。
6. NeoForge 1.21.1 官方对 `features` 段的完整现状说明（只找到 1.20.4 版官方页）。
7. Forge 1.21.1 官方对 `[[mixins]]`、`[[accessTransformers]]`、`showAsDataPack` 的说明。
8. ModDevGradle 中 `extraLibraries` 的等价属性名（只找到 `mods { }`、`loadedMods`、`additionalRuntimeClasspath`）。
