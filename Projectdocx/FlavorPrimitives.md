# 风味效果原语框架

> 本文是风味系统的**原语台账与实现追踪**。`ProjectNote.md` 只保留职责概览，具体到每个原语的参数、消费点、风险都记在这里。加原语时先改本文档，再改代码。
> **只想查「参数怎么填、最终夹到多少」请看 [FlavorReference.md](./FlavorReference.md)**——那份是给数据包作者用的尺子，本文是实现账本。
>
> **最后核对**：2026-12-12（原语清单对照 `FlavorEffectKind`；通用字段 `per_level` 见 3.29。上一次逐参数核对为 2026-12-01 @ 35bb179）

## 1. 数据流

```
data/<命名空间>/flavors/*.json
  └─ FlavorLoader           扫描所有命名空间，/reload 生效
       └─ FlavorType        解析 name / icon / ingredient / max_level / effects
            └─ FlavorEffects.fromJson
                 └─ FlavorEffectKind        按 type 查台账（唯一清单）
                      └─ FlavorEffectParsers 对应的解析函数
                           └─ FlavorEffect   具体 record（kind / text / positive / scales）
                                ├─ face()    DOMAIN（位置面）或 STAR（星核面）
                                └─ merge(level, FlavorMerger)
                                     ├─ DomainRules.Accumulator  位置面槽位
                                     └─ StarStats.Accumulator    星核面槽位
                                          → DomainRules / StarStats（不可变快照）
                                               → 消费点（事件 / tick / 传送 / 搜索 / 破坏 / 表现）
```

关键约定：

- **原语只负责“我想设定什么”**，不负责“和已有的怎么合并”——合并策略在累加器里。
- **面决定进哪个容器**：位置面可以领域重叠合并，星核面永远不合并（没有 `combine`）。
- **解析失败是局部的**：一个块坏了只丢这一块，并 `warn` 点名风味 ID 与原始字符串。
- **未知 type 有日志**：拼错不会再静默丢整份风味。

## 2. 原语总表

| type | 面 | 槽位 | 主要参数 | 消费点 | 动协议？ |
|---|---|---|---|---|---|
| `domain_fall_damage` | DOMAIN | `fallDamage` | `value` | `DomainHandler.onLivingFall` | 否 |
| `domain_spawn` | DOMAIN | `spawn` | `value` | `DomainHandler.onFinalizeSpawn` | 否 |
| `domain_explosion` | DOMAIN | `explosion` | `value` | `DomainHandler.onExplosionDetonate` | 否 |
| `domain_rules`（旧） | DOMAIN | 拆成上面三条 | `fall_damage` / `spawn` / `explosion` | 同上 | 否 |
| `domain_geometry` | DOMAIN | `multiplyGeometry` | `radius_multiplier` / `vertical_multiplier` / `radius_cap` / `vertical_cap` | `DomainIndex.rebuild` | 否 |
| `player_status` | DOMAIN | `addPlayerEffect` | `effect` / `amplifier_base` / `amplifier_per_level` / `duration_ticks` | `DomainEffectHandler` | 否 |
| `search` | STAR | `multiplySearch` | `radius_multiplier` | `AstrolabeSearchService.searchRadiusFor` | 否 |
| `teleport` | STAR | `treatAsOutdoors` | `treat_as_outdoors` | `StarTeleportHandler` → `TeleportRegularity` | 否 |
| `on_break` | STAR | `shatter` | `shatter` / `dust` | `StarCoreBlock.onRemove` | 否 |
| `particle` | STAR | `addParticle` | `particle` / `count` / `radius` / `height` / `speed` / `trigger` | `FlavorPresentation` | 否 |
| `sound` | STAR | `addSound` | `sound` / `volume` / `pitch` / `trigger` | `FlavorPresentation` | 否 |
| `domain_clear` | DOMAIN | `clearEffect` | `clear`（药水效果 ID 数组） | `DomainEffectHandler` | 否 |
| `domain_feed` | DOMAIN | `keepFed` | `food` / `saturation` | `DomainEffectHandler` | 否 |
| `domain_breath` | DOMAIN | `keepBreath` | `air` | `DomainEffectHandler` | 否 |
| `domain_flight` | DOMAIN | `allowFlight` | `value` | `DomainFlightService`（`DomainEffectHandler` 调用） | 否 |
| `domain_mob` | DOMAIN | `blockMob` / `blockCategory` | `mobs` / `categories` | `DomainHandler.onFinalizeSpawn` | 否 |
| `teleport_toll` | STAR | `addToll` | `hunger` / `experience` / `item` / `count` / `effect` / `duration_ticks` | `TeleportToll` → `StarTeleportHandler` | 否 |
| `domain_sleep` | DOMAIN | `sleep` | `value` | `DomainPlayerHandler.onSleepingTimeCheck` | 否 |
| `domain_damage` | DOMAIN | `multiplyDamageTaken`（`DomainRates`） | `multiplier` | `DomainPlayerHandler.onLivingDamage` | 否 |
| `domain_knockback` | DOMAIN | `multiplyKnockback`（`DomainRates`） | `multiplier` | `DomainPlayerHandler.onLivingKnockBack` | 否 |
| `domain_mine_speed` | DOMAIN | `multiplyMineSpeed`（`DomainRates`） | `multiplier` | `ClientDomainBreakSpeedHandler`（服务端随星空快照下发倍率） | 是（快照加字段，协议 39） |
| `domain_exp` | DOMAIN | `multiplyExpGain`（`DomainRates`） | `multiplier` | `DomainPlayerHandler.onPickupXp` | 否 |
| `domain_heal` | DOMAIN | `heal(amount, living)`（`DomainPulse`） | `amount` / `target` | `DomainEffectHandler` | 否 |
| `domain_bleed` | DOMAIN | `bleed(amount, living, lethal, type)`（`DomainPulse`） | `amount` / `target` / `lethal` / `damage_type` | `DomainEffectHandler` | 否 |
| `domain_repair` | DOMAIN | `repair(amount, slots)`（`DomainPulse`） | `amount` / `slots` | `DomainEffectHandler` | 否 |
| `domain_armor_wear` | DOMAIN | `armorWear(amount, slots)`（`DomainPulse`） | `amount` / `slots` | `DomainEffectHandler` | 否 |
| `domain_drain_xp` | DOMAIN | `drainExperience`（`DomainPulse`） | `amount` | `DomainEffectHandler` | 否 |
| `domain_starve` | DOMAIN | `starve`（`DomainPulse`） | `amount` | `DomainEffectHandler` | 否 |
| `domain_damage_cap` | DOMAIN | `damageCap`（`DomainDamageWindow`） | `amount` | `DomainPlayerHandler.onLivingDamage` | 否 |
| `domain_damage_floor` | DOMAIN | `damageFloor`（`DomainDamageWindow`） | `amount` | `DomainPlayerHandler.onLivingDamage` | 否 |
| `domain_speed` | DOMAIN | `multiplySpeed`（`DomainAttributes`） | `multiplier` | `DomainAttributeService` | 否 |
| `domain_armor` | DOMAIN | `addArmor`（`DomainAttributes`） | `amount` | `DomainAttributeService` | 否 |
| `domain_luck` | DOMAIN | `addLuck`（`DomainAttributes`） | `amount` | `DomainAttributeService` | 否 |
| `domain_entry_toll` | DOMAIN | `addEntryToll`（`DomainGate`） | `hunger` / `experience` / `item` / `count` / `effect` / `duration_ticks` | `DomainEdgeService` | 否 |
| `domain_leave_penalty` | DOMAIN | `addLeavePenalty`（`DomainGate`） | `effect` / `duration_ticks` / `experience` | `DomainEdgeService` | 否 |
| `discovery_toll` | STAR | `addSearchToll`（`StarStats`） | `experience` | `AstrolabeSearchService` | 否 |
| `domain_mob`（`only: true`） | DOMAIN | `onlyMob` / `onlyCategory`（`DomainExtras`） | `mobs` / `categories` / `only` | `DomainHandler.onFinalizeSpawn` | 否 |

> 「动协议？」指是否需要在网络包里加字段。星空快照里的「领域边界颜色」是**风味 JSON 顶层字段 `color`**，不是原语；净结果（同步 NBT）新增的七个组件也不占网络包。表里这些新原语全部走已有的同步通道。另外「空中挖掘不受惩罚」是**全局配置**（`stargazing.mineAirPenalty`），与风味无关，不在本表里。
>
> **极性（`polarity`）**：除四条领域规则（`domain_fall_damage` / `domain_spawn` / `domain_explosion` / `domain_sleep`）与旧的复合写法 `domain_rules` 由 `value` 重推、忽略 `polarity` 之外，其余原语都读显式 `polarity`，缺省值各自不同：
> - `search` / `domain_geometry` / `domain_mine_speed` / `domain_exp` 按「≥1 正面」推（数值变大是好事）；
> - `domain_damage` / `domain_knockback` 按「≤1 正面」推（受伤 / 击退变小才是好事，方向与上面相反）；
> - `on_break` 按是否粉碎、`teleport_toll` 默认负面、其余默认正面。
>
> `polarity` 只决定悬停框 / 物品 tooltip 的颜色，**不参与任何执行**；写成非字符串时降级为缺省值并 `warn`，不会毁掉整份风味。

## 3. 逐条详解

### 3.1 四条领域规则

| type | 效果 |
|---|---|
| `domain_fall_damage` | 领域内玩家落地**免摔**（`value=true` 开、`false` 关） |
| `domain_spawn` | 领域内**抑制自然刷怪**（默认只拦 `NATURAL` / `CHUNK_GENERATION`，刷怪笼可配） |
| `domain_explosion` | 领域内**方块免疫爆炸**（只保方块，伤害 / 音效 / 粒子照旧） |
| `domain_sleep` | 领域内**随时可睡**（`value=true` 白天也能上床，详见 3.16） |

- `value` 是**必填布尔**，写字符串 `"false"` 会被当作非法并 `warn`。
- 极性由 `value` 推出：开启保护 = 正面（绿），关闭 = 负面（红）。
- 合并是**先到先得**：同一台星核上按附加顺序，第一条给出该规则的风味说了算。
- 悬停框会把被覆盖的那条**加删除线**（判定 = 该行声明值 ≠ 净结果最终值）。
- 领域规则只在**真有领域**时显示净结果；1 级星引没有领域，规则不参与。

```json
{ "type": "domain_spawn",
  "text": { "zh_cn": "领域内不再抑制刷怪", "en_us": "No spawn suppression" },
  "value": false }
```

### 3.2 `domain_rules`（旧复合写法）

一个块里塞 `fall_damage` / `spawn` / `explosion` 三个布尔。解析时**拆成最多三条独立规则**，极性按各自的 `value` 重推。只为兼容旧数据包，新写法请用 3.1 的四条。

### 3.3 `domain_geometry` — 领域几何

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `radius_multiplier` | 1.0 | 0.1~10 | 水平半径倍率 |
| `vertical_multiplier` | 1.0 | 0.1~10 | 垂直半高倍率 |
| `radius_cap` | 不设 | >1，≤4.0 | **这一条**风味贡献的水平倍率上限（乘方后夹） |
| `vertical_cap` | 不设 | >1，≤4.0 | 同上，垂直半高 |

- 等级放大是**乘方**：N 级 = 原倍率^N；各风味之间再相乘，最后夹到 0.25~4.0。
- 只对**有领域**的星引有意义（默认 2 级及以上）。
- **同一条原语可以写两次**（2026-12-12）：想让「水平扩大、垂直压扁」同时出现，就写两条
  `domain_geometry`，各自只给一个方向的倍率、极性相反。合并层是**相乘**，所以两边各自生效，
  tooltip 也能按正负分成两行（内置「地平」就是这么写的）。只给 `radius_multiplier` 时
  `vertical_multiplier` 默认 1.0，反之亦然。
- **自身上限**（`radius_cap` / `vertical_cap`，2026-12-01 新增）：夹的是「这条风味贡献到多大」，
  乘方之后夹一次——`每级 ×1.1、最多 ×1.5` 写到 5 级也是 1.5。上限只作用于自己这一条，
  各风味夹完仍然相乘；全局 4.0 兜底不变。写成 ≤1 会点名警告并当作没写（那是笔误不是玩法）。
- 合并入口：`DomainGeometryRules#of`——**独立于位置面 `DomainRules`**。倍率是星核自己的属性（与玩家站在哪儿无关），所以**不参与领域重叠的 `combine`**，`combine` 里也不再出现倍率。
- 消费点：`DomainGeometry#of` → `DomainIndex.rebuild`（领域索引）与悬停框净结果。

```json
{ "type": "domain_geometry",
  "text": { "zh_cn": "领域范围扩大（每级 ×1.1，最多 ×1.5）" },
  "radius_multiplier": 1.1, "vertical_multiplier": 1.1,
  "radius_cap": 1.5, "vertical_cap": 1.5 }
```

### 3.4 `player_status` — 领域内药水效果

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `effect` | 必填 | 已注册药水效果 | 例如 `minecraft:strength` |
| `amplifier_base` | 0 | 0~9 | **1 级时的基础强度**（0 = I 级，1 = II 级…） |
| `amplifier_per_level` | 0 | 0~9 | 每升一级增加的强度（0 = 不随等级成长） |
| `duration_ticks` | 40 | ≥40，≤600 | 刷新时长；下限是**两个刷新间隔**，避免边界闪烁 |

- 实际强度 `amplifier = amplifier_base + amplifier_per_level × (level - 1)`。
- 想让 1 级就直接给 II 级：写 `"amplifier_base": 1`（旧写法 `amplifier_per_level` 在 1 级时恒为 0，**不能**用来给基础强度）。
- `DomainEffectHandler` 每 20 tick 补一次短时长效果，离开领域自然过期。
- 同一种效果在多风味之间**取最高强度、最长时长**。
- **不给药水气泡粒子**：`visible = false`，右上角图标保留。领域每秒重刷，带粒子会一直糊在玩家身上；玩家自己喝的同类药水仍按自己的实例显示（同强度下领域时长更短，原版不会覆盖对方）。
- **作者决定不夹最终强度**：整合包写 `max_level: 16` + `amplifier_per_level: 9` 会得到 135 级，这是作者的自由。

```json
{ "type": "player_status",
  "text": { "zh_cn": "领域内获得力量 II（10 秒）" },
  "effect": "minecraft:strength", "amplifier_base": 1, "amplifier_per_level": 0, "duration_ticks": 200 }
```

### 3.5 `search` — 占星仪搜索半径

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `radius_multiplier` | 1.0 | 0.1~10 | 每级搜索半径倍率（同样按等级乘方） |

- **星核级属性**：1 级星引（没有领域）也照样生效。
- 消费点：`AstrolabeSearchService.searchRadiusFor`。

```json
{ "type": "search",
  "text": { "zh_cn": "占星仪搜索范围扩大（每级 ×1.2）" },
  "radius_multiplier": 1.2 }
```

### 3.6 `teleport` — 视为露天

| 参数 | 默认 | 含义 |
|---|---|---|
| `treat_as_outdoors` | false | 是否把这台星核视为露天 |

- 只绕过引星失谐的**第一条**（正上方不能有遮光方块），**不绕过**头顶三格站人空间。
- 消费点：`StarTeleportHandler` 传给 `TeleportRegularity.isProper`。

```json
{ "type": "teleport",
  "text": { "zh_cn": "传送判定视为露天" },
  "treat_as_outdoors": true }
```

### 3.7 `on_break` — 破坏产物

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `shatter` | false | 布尔 | 星核被破坏时是否粉碎（不掉星核） |
| `dust` | 3 | 0~64 | 粉碎时掉落的星尘数量 |

- 只在 `shatter = true` 时生效；`dust` 取多风味之间的最大值。
- 消费点：`StarCoreBlock.onRemove`（玩家挖掘 / 爆炸 / 命令替换都走同一条路，不会重复掉落）。
- 带这个风味的星核**不再掉落星核物品**（精准采集也不带信息）。

```json
{ "type": "on_break",
  "text": { "zh_cn": "被破坏后粉碎，掉落 3 星尘" },
  "shatter": true, "dust": 3 }
```

### 3.8 `particle` — 触发点粒子

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `particle` | 必填 | 已注册粒子 | 例如 `minecraft:flame` |
| `count` | 8 | 1~64 | 单次数量（按等级放大，最终夹到 64） |
| `radius` | 1.5 | 0.1~8 | 水平扩散半径 |
| `height` | 1.0 | 0~8 | 相对星核**顶面**的抬高 |
| `speed` | 0.01 | 0~1 | 粒子速度 |
| `trigger` | `activate` | `activate` / `attach` | 触发时机 |

- 纯服务端：`ServerLevel#sendParticles`，不需要客户端代码。
- 同粒子 + 同触发点去重，参数取较大值；表现条目上限 16。
- 消费点：`FlavorPresentation.play`，由 `StarCoreBlock` 在激活 / 附加成功时调用。
- **不进悬停框**：净结果（`NetFlavorSummary`）没有表现字段，所以贴风味不会把 HUD 撑长；但会出现在手记的风味图鉴里（图鉴按效果列表生成）。
- **不进物品 tooltip（2026-12-12）**：`FlavorEffect#presentation()` 为真的效果会被
  `FlavorDefinitionsMessage` 跳过——表现只有观感、没有数值，混在「+ 正面 / - 代价」清单里
  会让人以为它参与权衡。手记图鉴仍列出（那里是「看看什么味道」的场景）。
- **抬高基准是星核顶面**（2026-12-12 修）：原来从方块中心（`y + 0.5`）起步，星核常被祭坛结构包着，
  粒子有一段埋在方块里，看起来就像「没播」。现在从 `y + 1.0` 开始算 `height`。
- **固定音效会让位**（2026-12-12）：附加成功原本无条件播一声紫水晶；若风味自带 `attach` 音效，
  就不再播那一声——同位置、同音色族叠在一起，玩家往往只听到固定的那个，误以为风味音效没生效。
- **附加的两条链路共用同一反馈**（2026-12-12 修）：丢材料（`applyFlavor`）与贴回结晶
  （`applyCrystal`）都走 `FlavorOperations#playAttachFeedback`——风味自带 `attach` 表现就播它，
  否则播兜底的紫水晶。此前只有材料那条接了 `FlavorPresentation.play`，所以**用结晶贴任何风味
  都只听到固定的紫水晶**，风味自己的粒子 / 音效一次都不播。
- **表现只播「本次附加的那批风味」**（2026-12-12 修）：`playAttachFeedback` 收的是
  「ID → 新等级」的局部表，不是星核上的全部风味。写成全部的话，贴着自大的星核再贴任何结晶，
  都会把自大那声爆炸一起播一遍。丢材料时若一个物品命中多种风味，这一批里都算。
- **播了什么都记 info 日志**：`FlavorPresentation` 在真正播出内容时打一行
  「风味表现 `{trigger}` @ `{pos}`：粒子 N 条 / 音效 M 条」。**有这行 = 服务端确实发出去了**
  （那么问题在客户端可见性）；**没有这行 = 触发点没对上，或解析时就丢了**（去查更早的 `warn`）。
  只在 `count > 0` 时记，触发点又全是一次性的，不会刷屏。

```json
{ "type": "particle",
  "text": { "zh_cn": "附加时迸出火星" },
  "particle": "minecraft:flame",
  "count": 12, "radius": 1.2, "height": 0.8, "speed": 0.03, "trigger": "attach" }
```

### 3.9 `sound` — 触发点音效

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `sound` | 必填 | 已注册音效 | 例如 `minecraft:block.amethyst_cluster.place` |
| `volume` | 1.0 | 0~4 | 音量 |
| `pitch` | 1.0 | 0.5~2 | 音调 |
| `trigger` | `activate` | `activate` / `attach` | 触发时机 |

- 纯服务端：`Level#playSound`，不需要客户端代码。
- 音效不随等级变化（音量 / 音调取多风味之间的较大值）。
- 消费点：同 `particle`。

```json
{ "type": "sound",
  "text": { "zh_cn": "附加时一声轻响" },
  "sound": "minecraft:block.amethyst_cluster.place",
  "volume": 0.8, "pitch": 1.4, "trigger": "attach" }
```

### 3.10 `domain_clear` — 领域内清除药水效果

| 参数 | 默认 | 含义 |
|---|---|---|
| `clear` | 必填 | 要清除的药水效果 ID 数组 |

- 只清数据包点名的效果，不自动判断正负面。
- 每秒由 `DomainEffectHandler` 清一次；离开领域后不再清，已经赋予的效果不会补回去。
- 多个风味取并集；单条上限 16 种。

```json
{ "type": "domain_clear",
  "text": { "zh_cn": "领域内清除中毒与凋零" },
  "clear": ["minecraft:poison", "minecraft:wither"] }
```

### 3.11 `domain_feed` — 领域内不饿

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `food` | 20 | 0~20 | 每秒设置的饥饿值 |
| `saturation` | 20 | 0~20 | 每秒设置的饱和度 |
| `value` | — | 布尔 | 旧写法；显式 `false` 时整条不生效 |

- 每秒把饥饿值与饱和度**覆盖**成给定值。1.20.1 没有“饥饿不下降”的钩子，覆盖是最稳的实现。
- **是覆盖，不是保底**：其它模组把饱和度设得更高时会被压回给定值。
- 属于位置面，多个风味各取较大值。
- **`text` 不会自动拼接数值**：模组只显示数据包写的那句话。参数不是满值时，文案里要自己写清楚（如「饥饿值保持在 15」）。

```json
{ "type": "domain_feed", "food": 20, "saturation": 20,
  "text": { "zh_cn": "领域内饥饿与饱和度保持满值", "en_us": "Hunger and saturation stay full" } }
```

### 3.12 `domain_breath` — 领域内不耗氧

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `air` | 300 | 0~3000 | 每秒设置的氧气值（原版最大 300） |
| `value` | — | 布尔 | 旧写法；显式 `false` 时整条不生效 |

- 每秒把氧气值**覆盖**成给定值；水下领域可以当作长期呼吸区。
- 属于位置面，多个风味取较大值。
- **`text` 不会自动拼接数值**：参数不是原版满值时，文案里要自己写清楚（如「氧气值保持在 100」）。

```json
{ "type": "domain_breath", "air": 300,
  "text": { "zh_cn": "领域内氧气保持满值", "en_us": "Air stays full" } }
```

### 3.13 `domain_mob` — 领域内不生成指定生物

| 参数 | 默认 | 含义 |
|---|---|---|
| `mobs` | 空 | 实体类型 ID 数组（如 `minecraft:zombie`） |
| `categories` | 空 | 生物类别名数组（`monster` / `creature` / `ambient` / `axolotls` / `underground_water_creature` / `water_creature` / `water_ambient` / `misc`） |

- **语义是“额外拦”**：在配置的刷怪抑制规则之上追加，不替换。所以「领域内不刷动物」只需写 `categories: ["creature"]`。
- 只拦自然生成 / 区块生成 / 刷怪笼（与现有生成原因过滤一致）；刷怪蛋、繁殖、命令召唤不受影响。
- 多个风味取并集；实体上限 64、类别上限 16。
- **注意**：为了让“拦动物”生效，`DomainHandler.onFinalizeSpawn` 现在会先查领域索引、再判阵营——每次刷怪多一次带区块标记的查询，可接受。

```json
{ "type": "domain_mob",
  "text": { "zh_cn": "领域内不再生成亡灵" },
  "categories": ["monster"],
  "mobs": ["minecraft:zombie", "minecraft:skeleton"] }
```

### 3.14 `teleport_toll` — 传送费用

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `hunger` | 0 | 0~20 | 消耗的饥饿点数 |
| `experience` | 0 | 0~100 | 消耗的经验等级 |
| `item` | 无 | 已注册物品 | 额外消耗的物品 |
| `count` | 1 | 1~64 | 物品数量 |
| `effect` | 无 | 已注册药水效果 | 传送成功后施加的效果 |
| `duration_ticks` | 20 | 20~72000 | 效果时长（只在有 `effect` 时读） |

- **先检查、后扣除**：付不起直接拒绝传送（动作栏提示）；付得起则在**传送成功之后**扣。
- **只对普通星核传送生效**：引路星不是星核，按既有约定不结算任何代价。
- 费用取自**出发星核**；玩家没站在星核上时出发属性为空，自然不收费。
- 多个风味的费用累加。
- **效果代价**（`effect` + `duration_ticks`，2026-12-01 新增）：扣费成功后施加，例如
  「传完获得 10 秒虚弱」。**不参与付不起的判定**——它不构成「付不起」，只在成功后照给。
  多个风味各给不同效果时**先到先得**（同效果出现两次才取最长时长），不叠加成一串 debuff。
  时长与离开惩罚共用 `FlavorLimits` 的同一对常量（`clampOneShotTicks`），别在解析器里另写数字。

```json
{ "type": "teleport_toll",
  "text": { "zh_cn": "传送消耗 2 点饥饿，传完虚弱 10 秒" },
  "hunger": 2, "effect": "minecraft:weakness", "duration_ticks": 200 }
```

### 3.15 `domain_flight` — 领域内允许创造飞行

| 参数 | 默认 | 含义 |
|---|---|---|
| `value` | true | 是否允许 |

- 只给“可以飞”的能力（`mayfly`），不强制起飞——玩家仍然要自己双击空格 / 按空格升降。
- 创造与旁观模式本来就飞得动：服务端不记录、离开时也不收回它们的能力。
- 离开领域时收回能力；如果玩家正飞在半空，先取消飞行并给 3 秒缓降，避免直接摔下去。
- 状态由 `DomainFlightService` 统一管理：一张“已授权玩家”集合区分“我们发出去的飞行”，玩家退出 / 服务器停止时清理。
- 属于位置面，多个风味任一开启即为真。
- **净结果**：站立时的悬停框会显示「领域内可以飞行」（`NetFlavorSummary.Extras#allowFlight`），与 `domain_clear` / `domain_feed` / `domain_breath` / `domain_mob` / `teleport_toll` 同属 2026-11-22 补进净结果的附加项。

```json
{ "type": "domain_flight",
  "text": { "zh_cn": "领域内可以飞行", "en_us": "Flight is allowed in the domain" } }
```

### 3.16 `domain_sleep` — 领域内随时可睡

| 参数 | 默认 | 含义 |
|---|---|---|
| `value` | 必填 | `true` = 领域内任何时间都能上床（白天也算）；`false` = 关闭，回到原版时间限制（夜晚才能睡） |

- 与另外三条领域规则同一组语义：**由 `value` 推极性、忽略 `polarity`**，合并「先到先得」，悬停框支持删除线。
- 消费点：`DomainPlayerHandler#onSleepingTimeCheck`——给 Forge 的 `SleepingTimeCheckEvent` 设
  `Result.ALLOW`。**不要改用 `PlayerSleepInBedEvent`**：那个事件只拦“尝试上床”，原版“白天不能睡”
  的判定在 `ServerPlayer#startSleepInBed` 里，清掉结果仍会走原版时间检查。
- **只放开时间、不放开安全**：附近有怪物（`NOT_SAFE`）仍然按原版拦人。想连怪物一起放开要另做，
  当前不提供。
- 这个事件同时覆盖“入睡检查”与“已在睡的持续检查”：领域拆掉、玩家离开后，下一次检查失败会按
  原版逻辑把睡觉的人叫醒。
- **多人服**：原版要求所有玩家都入睡才跳时间，领域内白天睡只是“能躺下”，不会加速白天；单人游戏里
  会按原版睡到次日早晨（相当于跳过一整个白天）。

```json
{ "type": "domain_sleep",
  "text": { "zh_cn": "领域内随时可以睡觉", "en_us": "You can sleep anytime in the domain" },
  "value": true }
```

### 3.17 `domain_damage` — 受伤倍率

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `multiplier` | 1.0 | 0.1~10 | 每级受伤倍率（等级放大是乘方） |

- **只对玩家生效**：判定“玩家站在领域里”。用 `LivingDamageEvent`——它在护甲与附魔减免**之后**、
  真正扣血之前触发，改的是**最终扣血**；**不要**再挂 `LivingHurtEvent`，否则同一次伤害会被乘两次。
- 多个风味相乘，最终由 `DomainRates` 夹到 0.1~10；领域重叠时也相乘。
- 极性方向与“大小”相反：`<= 1` 默认正面（减伤）、`> 1` 默认负面（挨打更疼）。
- 倍率 0.1 不是免疫：原版伤害仍会按护甲后数值扣，只是极小；要“完全免伤”请用别的手段。

```json
{ "type": "domain_damage",
  "text": { "zh_cn": "领域内受到的伤害 ×1.5" },
  "multiplier": 1.5 }
```

### 3.18 `domain_knockback` — 击退倍率

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `multiplier` | 1.0 | 0.1~10 | 每级被击退倍率（等级放大是乘方） |

- **只对玩家生效**：消费点 `LivingKnockBackEvent`，只改 `setStrength(...)`，不改
  `setRatioX` / `setRatioZ`（那是方向比例，改了会把击退方向拧歪）。
- **1.20.1 没有 `setRatio`**：事件只有 `getStrength / setStrength` 与
  `getRatioX / setRatioX`、`getRatioZ / setRatioZ`。
- 事件**没有攻击者字段**，所以语义只能是“玩家在领域里被击退时”的倍率，做不到“领域内玩家打人击退更强”。
- 方向同受伤：`<= 1` 正面（抗击退）、`> 1` 负面（被打飞更远）。

```json
{ "type": "domain_knockback",
  "text": { "zh_cn": "领域内受到的击退降低 50%" },
  "multiplier": 0.5 }
```

### 3.19 `domain_mine_speed` — 挖掘速度倍率

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `multiplier` | 1.0 | 0.1~10 | 每级挖掘速度倍率（等级放大是乘方） |

- **只对玩家生效**：这条和另外四条不同，**必须客户端参与**。1.20.1 的方块破坏进度由客户端
  自己的 `getDestroyProgress` 计算，只改服务端的 `PlayerEvent.BreakSpeed` 玩家看不到。
- 做法：服务端把每颗**可见**星核的 `domain_mine_speed` 合并结果（已按等级乘方、各风味相乘）
  随星空快照下发（`SyncStarsMessage#mineRates`）；客户端
  `ClientDomainBreakSpeedHandler` 在 `BreakSpeed` 事件里按玩家位置查
  `ClientStarCache#mineSpeedAt`，重叠领域相乘，最后夹 0.1~10。**服务端
  `DomainPlayerHandler#onBreakSpeed` 也要乘同一倍率**——两端进度必须一致，只改客户端会
  出现“客户端先挖完、服务端还没完”的方块闪回。
- **只改可见星核**：私有且未记录的星核不在快照里，它的挖掘倍率对看不到的玩家不生效——
  挖掘速度是个人体验，按可见性处理是刻意的；这种情况下客户端倍率 ≤ 服务端，进度只会更慢，
  由服务端先破坏，不会闪回。
- 不改变工具等级：挖不动需要正确工具的方块时，倍率再高也挖不动（与急迫效果一致）。
- 方向：`>= 1` 正面（挖得快）、`< 1` 负面。

```json
{ "type": "domain_mine_speed",
  "text": { "zh_cn": "领域内挖掘速度 ×1.5" },
  "multiplier": 1.5 }
```

### 3.20 `domain_exp` — 经验倍率

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `multiplier` | 1.0 | 0.1~10 | 每级经验倍率（等级放大是乘方） |

- **只对玩家生效**：消费点 `PlayerXpEvent.PickupXp`——玩家碰到经验球、还没给经验之前，直接改
  `ExperienceOrb#value`（1.20.1 是 **public 字段**，没有 setter）放大这一球。挖矿、熔炉、钓鱼、
  击杀掉落的经验球全都覆盖；这一点比 `LivingExperienceDropEvent`（只覆盖生物死亡掉落）更完整。
- 倍率 1.0 直接跳过；结果夹到 `Integer.MAX_VALUE / 2`，防止大倍率把 int 撑爆。
- 方向同挖掘：`>= 1` 正面（经验更多）、`< 1` 负面。

```json
{ "type": "domain_exp",
  "text": { "zh_cn": "领域内获得经验 ×1.5" },
  "multiplier": 1.5 }
```

### 3.21 每秒节拍（`domain_heal` / `domain_bleed` / `domain_repair` / `domain_armor_wear` / `domain_drain_xp` / `domain_starve`）

| type | 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|---|
| `domain_heal` | `amount` / `target` | 1 / `player` | 0 ~ 不设上限 | 每轮回血点；`target: "living"` 时领域内所有生物一起回 |
| `domain_bleed` | `amount` / `target` / `lethal` / `damage_type` | 1 / `player` / false / 专用类型 | 0 ~ 不设上限 | 每轮掉血点；`target: "living"` 影响生物；`lethal: true` 才可能致死 |
| `domain_repair` | `amount` / `slots` | 1 / `["mainhand"]` | 0 ~ 不设上限 | 每轮修复指定槽位物品耐久点 |
| `domain_armor_wear` | `amount` / `slots` | 1 / `["armor"]` | 0 ~ 不设上限 | 每轮磨损指定槽位物品耐久点（磨到剩 1 点就停，**不碎**） |
| `domain_drain_xp` | `amount` | 1 | 0 ~ 不设上限 | 每轮扣经验点（不扣成负数） |
| `domain_starve` | `amount` | 2 | 0 ~ 不设上限 | 每轮饥饿消耗度（约 4 点换 1 点饥饿） |

- **`slots` 扩展（修复 / 磨损，2026-12-01）**：作用域数组，取值 `mainhand` / `offhand` / `armor`
  （四件护甲）/ `inventory`（主背包 36 格）。**不写或写空时按各自默认值**
  （修复 → `mainhand`、磨损 → `armor`），所以旧数据包行为完全不变。想表达「全部」就写
  `["mainhand", "offhand", "armor", "inventory"]`——没有 `all` 这个别名。
  - 作用域取**并集**、数量取**较大值**：两个风味都要修装备时不会退化成「只修先附加的那个槽」。
  - 按身份去重：主手 / 副手本来就在背包里，写 `["mainhand", "inventory"]` 不会把主手修两遍。
  - 多槽位的修复 / 磨损**只广播一次**容器变化（每件广播一次会让背包界面连刷）。
  - 写错的项逐个 `warn` 并跳过；一个都认不出来时退回默认槽位，而不是让整条效果消失。
- 六条共用 `DomainPulse` 与 `DomainEffectHandler` 的每秒轮询，执行顺序固定：
  **feed → starve → heal → bleed → repair → armorWear → drainXp**。
  顺序不是随手写的：「吃饱 + 消耗」「回血 + 流血」「修复 + 磨损」的组合只有在固定顺序下才有确定的净结果。
- **等级放大是线性**（`amount × 等级`），不是乘方。2 点/秒在 3 级是 6 点/秒；乘方会变成 8 点/秒，
  在数量型原语上等于直接秒杀 / 秒回。倍率型原语（`domain_damage` 等）仍然乘方，这条差异只对数量型成立。
- 多个风味之间**各字段取大**，不做加减：回血 2 + 流血 3 = 每秒净 -1，悬停框把两笔账都列出来。
- `domain_heal` 与 `domain_feed` 的分工：feed 覆盖饱食度（并因此触发原版自然回血），
  heal 是**战斗中超过自然回血速度**的那一档；两者同时存在时叠加。
- `domain_bleed` 默认不可致死，且**不走伤害结算链**：护甲、抗性、受伤倍率、伤害窗口全都不参与（见下）。
- **不再设玩法上限**（2026-12-01）：`amount` 没有上限，只有“非负”兜底。整合包的生命值 /
  耐久 / 经验尺度可能远大于原版，真正的夹取在消费点——`heal` 不超过最大生命、
  `bleed` 不超过当前生命、`repair` / `wear` 不超过物品耐久、`drain_xp` 不超过现有经验。
  数据包作者自己负责数值，与 `player_status` 的“不夹最终强度”同一口径。
- **`target` 扩展（回血 / 流血）**：默认 `player`；写 `"living"`（`"all"` 同义）后，
  领域内每个非玩家生物也吃这一份节拍。执行端由 `DomainEffectHandler#onLevelTick`
  **按维度驱动**（每 20 tick 遍历该维度的领域，只对声明了 living 的领域做 AABB 查询），
  与玩家位置无关——玩家站在领域外、领域在附近时依然生效；未加载的区块没有实体可查，
  也不会因此加载区块。默认 `player` 时是空循环，零成本。
- **`lethal`（流血）**：默认 `false` = 保底留 1 点血；`true` 时扣到 0 会调 `die(source)`。
  **流血不走 `hurt`**：直接改血量，因此没有受击红闪 / 屏幕抖动 / 受击音效 / 无敌帧，
  也不触发任何伤害事件——受伤倍率、伤害窗口、护甲、抗性全都不影响它。这正是它作为
  “内部损耗”的语义，也顺带解决了“`domain_damage_floor` 把保底留血抬成必死”的组合坑。
- `damage_type` 只在致死时用于**死亡归因**（缺省 `starwardhearth:domain_pulse`）；
  数据包里没有这个类型时退化为魔法伤害（`ModDamageTypes.byId` 兜底）。
- **为什么必须分开**：`domain_damage_floor` 会把任何一次伤害抬到下限；如果流血也吃窗口，
  “保底留 1 点血”就形同虚设，两者叠起来必定把人磨死。现在流血压根不进入伤害结算链，
  这条组合坑从根上消失。
- `domain_repair` / `domain_armor_wear` 只改耐久值、不走损坏逻辑，改完广播一次容器变化
  （否则客户端手上的耐久条不刷新）。
- **`domain_repair` 不自带代价**：想“修复耗经验”就同时贴一条 `domain_drain_xp`，想“修复耗血”配 `domain_bleed`。
  原语只做一件事，代价交给组合——这是本批原语的统一设计口径。

```json
{ "type": "domain_heal", "amount": 2,
  "text": { "zh_cn": "领域内每秒回复 2 点生命", "en_us": "Regain 2 health per second" } }
{ "type": "domain_bleed", "amount": 3,
  "text": { "zh_cn": "领域内每秒流失 3 点生命", "en_us": "Lose 3 health per second" } }
{ "type": "domain_bleed", "amount": 3, "target": "living", "lethal": true,
  "damage_type": "starwardhearth:star_dissonance",
  "text": { "zh_cn": "领域内所有生物每秒流失 3 点生命（可以致死）",
            "en_us": "All living things lose 3 health per second (can kill)" } }
```

### 3.22 伤害窗口（`domain_damage_cap` / `domain_damage_floor`）

| type | 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|---|
| `domain_damage_cap` | `amount` | 1 | 1 ~ 不设上限 | 单次伤害**上限**（按等级线性：3 级 = 3 倍） |
| `domain_damage_floor` | `amount` | 1 | 1 ~ 不设上限 | 单次伤害**下限**（按等级线性） |

- 与 `domain_damage` 的倍率**正交**：倍率管“整体疼不疼”，窗口管“会不会被一下秒 / 有没有保底”。
- **执行顺序固定**：倍率 → 上限 → 下限。因此 `cap < floor` 时**下限赢**（代价语义优先于愿望语义）。
- 倍率在 `DomainPlayerHandler.onLivingDamage` 里一次算完，别在别处再乘一次。
- 合并方向不对称：上限取**最小**、下限取**最大**（不是附加项那套“取大”）。
- 下限能穿透伤害吸收：吸收先扣、扣完 amount 变 0，floor 再把 0 抬回来——这正是它作为负面原语的价值。
- `0` 表示“没有这一头”，不是“上限 0 点”。

```json
{ "type": "domain_damage_cap", "amount": 3,
  "text": { "zh_cn": "单次伤害最多 3 点", "en_us": "Damage per hit capped at 3" } }
{ "type": "domain_damage_floor", "amount": 2,
  "text": { "zh_cn": "单次伤害至少 2 点", "en_us": "At least 2 damage per hit" } }
```

### 3.23 属性加成（`domain_speed` / `domain_armor` / `domain_luck`）

| type | 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|---|
| `domain_speed` | `multiplier` | 1.0 | 0.1~10（最终夹 0.5~2.0） | 移动速度倍率，**双面**：`<1` 迟缓、`>1` 健步 |
| `domain_armor` | `amount` | 2 | 不设上限（负值 = 破甲） | 附赠护甲点数 |
| `domain_luck` | `amount` | 1 | 不设上限（负值 = 厄运） | 幸运加成（影响钓鱼宝藏与 `luck` 条件战利品） |

- 三条都是**原版属性**，由 `DomainAttributeService` 用固定 UUID 的临时修饰符管理生命周期：
  每秒幂等重建、离开领域时摘掉。**不是药水效果，也不碰 Mixin。**
- `domain_speed` 用 `MULTIPLY_TOTAL`（`1.2` 倍写 `0.2`）；`domain_armor` / `domain_luck` 用 `ADDITION`。
- **等级放大按项不同**：速度乘方、点数量线性。3 点护甲在 3 级是 9 点，不是 27 点。
- 移动速度是唯一一条“数值变大对玩家不一定是好事”的体感原语，**极性请显式写**，别让客户端替你猜。
- 死亡重生 / 换维度会重建属性实例（我们加的修饰符随之消失），下一轮轮询自动补回。

```json
{ "type": "domain_speed", "multiplier": 1.2,
  "text": { "zh_cn": "领域内移动速度 ×1.2", "en_us": "Movement speed ×1.2 in the domain" } }
{ "type": "domain_armor", "amount": 4,
  "text": { "zh_cn": "领域内护甲 +4", "en_us": "Armor +4 in the domain" } }
```

### 3.24 进出领域（`domain_entry_toll` / `domain_leave_penalty`）

| type | 参数 | 默认 | 范围 |
|---|---|---|---|
| `domain_entry_toll` | `hunger` / `experience` / `item` / `count` / `effect` / `duration_ticks` | 0 / 0 / 无 / 1 / 无 / 20 | 饥饿 0~20（原版上限）/ 经验 0~不设上限 / 物品 1~64（原版堆叠）/ 时长 20~72000 tick |
| `domain_leave_penalty` | `effect` / `duration_ticks` / `experience` | 无 / 200 / 0 | 时长 20~72000 tick（1 秒 ~ 1 小时）/ 经验 0~不设上限 |

- 由 `DomainEdgeService` 每秒做边沿检测（复用 `DomainEffectHandler` 的轮询，零额外扫描），最多 1 秒延迟。
- **第一次出现在领域里不收费**（登录 / 换维度 / 重生）：否则落点恰好在领域里、或刚重生就被扣一笔。
  注意「第一次」只指这几种会话初始化；**正常走出领域再走回来是第二次**，照常收费——实现上靠
  「不在任何领域时也保留一条空记录」来记住“已经初始化过”，删掉空记录会让进入收费永远不触发。
- **付不起不拒绝进入**：**逐项扣**——够的项按声明扣、不够的项扣光（经验 / 饥饿），物品不够就不动；
  只要有一项不够就追加 **3 秒失明**。这样「只差 1 级经验」不会把满饥饿一起清零。拒绝进入会在边界上反复触发。
- 离开时用**上一轮缓存的领域**（那里才有它的代价）；换维度 / 死亡会清缓存，不会误报离开。
- 与 `teleport_toll` 的区别：那个是**用星核传送**要钱（星核面），这个是**走进这片地**要钱（位置面）。
- **进入效果**（`effect` + `duration_ticks`，2026-12-01 新增）：踏进来的那一刻施加，例如
  「进入这片领地就虚弱 10 秒」。**不参与付不起的判定**——付不起时照样扣光能扣的并追加失明，
  效果不因此取消（它表达的是「入场的代价」，不是「费用」）。多个风味各给不同效果时先到先得，
  同一效果出现两次才取最长时长。
- **多领域重叠时的合并口径**：进入费用（饥饿 / 经验）累加、进入物品先到先得；离开惩罚**按效果 ID 合并**
  ——不同效果各自保留、每条都施加，同一效果出现两次才取最长时长。旧实现只有一个效果槽位、
  且跨效果取最大值，会让「领域 A 的虚弱」拿到「领域 B 的缓慢」的时长。
- 费用与经验按等级线性放大；离开效果的时长不放大（想更久就写 `duration_ticks`）。
- **进出收费有 2 秒去抖**：同一玩家 2 秒内重复「进入 / 离开」只播表现、不再收费或惩罚。
  边沿检测是每秒采样，玩家在领域边缘来回走、或领域垂直范围很薄时会被反复判定进出；
  不去抖的话第一次进入扣光经验、第二次就「付不起」，直接被扣光饥饿 + 失明（真实踩过的坑）。
  正常进出远慢于 2 秒，不会误伤。
- 经验等级与效果时长**不设玩法上限**；饥饿仍按原版 20 上限、物品数量按原版堆叠 64。
- **时长的上下限只有一份**：解析器与 `DomainGate` 共用 `FlavorLimits.MIN_LEAVE_EFFECT_TICKS` /
  `MAX_LEAVE_EFFECT_TICKS`，`DomainEdgeService` 也读同一个下限。2026-12-01 曾因解析器写死
  `20~600`、构造器却放宽到 `72000`，数据包写 7200 被静默截成 600（无 warn）——改这类边界
  必须动常量，**不要在解析器里单独写数字**。
- 经验的输入不设上限，**扣取时按玩家现有等级夹**（`DomainEdgeService#chargeEntry` / `#chargeLeave`），
  写超过玩家持有量也不会扣成负数。

```json
{ "type": "domain_entry_toll", "experience": 1,
  "text": { "zh_cn": "进入领域消耗 1 级经验", "en_us": "Entering costs 1 experience level" } }
{ "type": "domain_leave_penalty", "effect": "minecraft:weakness", "duration_ticks": 200,
  "text": { "zh_cn": "离开领域获得 10 秒虚弱", "en_us": "Leaving applies Weakness for 10s" } }
```

### 3.25 搜索费用（`discovery_toll`）

| 参数 | 默认 | 范围 | 含义 |
|---|---|---|---|
| `experience` | 1 | 1~100 | 每次占星仪搜索消耗的经验**等级**（按等级线性） |

- 星核面属性：1 级星引（没有领域）照样生效；与 `search` 的半径倍率是同一台星核的两面。
- 消费点 `AstrolabeSearchService#requestSearch`：目标校验之后、任务建立之前扣，**开始即扣、取消不退**。
- 经验不足回 `STATUS_NO_EXPERIENCE`（13），界面把按钮切回“开始搜索”，与冷却同一套处理。

```json
{ "type": "discovery_toll", "experience": 2,
  "text": { "zh_cn": "每次搜索消耗 2 级经验", "en_us": "Searching costs 2 experience levels" } }
```

### 3.26 白名单刷怪（`domain_mob` 的 `only`）

| 参数 | 默认 | 含义 |
|---|---|---|
| `only` | false | `true` = **只允许**点名的生物自然生成（白名单），其余一律拦 |

- 与黑名单是两条并列的“额外拦”：黑名单点名拦，白名单反向只放行点名的。两者同时存在时都生效
  （白名单先只放行几个，黑名单再从这几个里剔掉点名的）。
- 语义是“刷怪塔 / 竞技场”：`{"categories": ["monster"], "only": true}` 让领域内**只刷怪**。
- 多个风味的白名单**取并集**（各自都表达“允许这些”）；取交集会叠成“什么都不刷”，不是任何风味的本意。
- 极性默认负面（只允许某些 = 限制），想表达“只刷需要的动物”这类正向用法就显式写 `polarity`。

```json
{ "type": "domain_mob", "categories": ["monster"], "only": true,
  "text": { "zh_cn": "领域内只生成怪物", "en_us": "Only monsters spawn here" } }
```

### 3.27 表现触发点扩展（`particle` / `sound` 的 `trigger`）

`trigger` 现在有六个取值，全部是**一次性**、都在已有调用点触发，不需要 tick 扫描：

| trigger | 时机 | 调用点 |
|---|---|---|
| `activate` | 星引点亮 | `StarCoreBlock` |
| `attach` | 风味附加成功 | `StarCoreBlock` / `FlavorOperations` |
| `enter` | 玩家踏进领域 | `DomainEdgeService`（每秒边沿检测） |
| `leave` | 玩家离开领域 | `DomainEdgeService` |
| `arrive` | 传送到这台星核 | `StarTeleportHandler` 成功分支 |
| `depart` | 从这台星核传送走 | `StarTeleportHandler` 成功分支 |
| `shatter` | 星核被破坏 | `StarCoreBlock#onRemove`（产出掉落物之前） |

- 仍然**不做周期性 / 领域内持续**：那要每 tick 扫实体，是红线。持续视觉走客户端渲染（领域边界粒子）。
- 旧数据包只写 `activate` / `attach`，行为不变；写错触发点时 `byId` 回退到 `activate` 并 `warn`。
- **`shatter` 与 `on_break` 是两件事**（2026-12-01 新增）：`on_break` 决定「拆掉掉什么」，
  `trigger: "shatter"` 只管「拆掉那一刻有没有一声响 / 一阵粒子」。带 `shatter` 触发点的粒子与音效
  **不需要** `on_break` 配合，也不会因为没粉碎就不播。

### 3.28 风味颜色（JSON 顶层 `color`）

```json
{ "color": "#7FB2FF" }
```

- 0xRRGGBB，或 `"#RRGGBB"` / `"0xRRGGBB"` 字符串；写错只 `warn`、按默认暖金处理（装饰字段不毁整份风味）。
- 消费点：`ModNetwork#blendedColorOf`（由 `sendSnapshot` 调用）把身上所有带 `color` 的风味按等级加权、
  **在 linear 空间混合**成一个 0xRRGGBB 写进星空快照；客户端 `ClientDomainBounds` /
  `DomainEdgeParticles` 用它给领域边界星尘上色。混合算法在 `flavor/FlavorColors`（纯函数，有自测）。
- **为什么不再「先到先得」（2026-12-12 改）**：褪星露只能剥**最后附加**的那一级，而颜色若取第一个，
  玩家能操作的栈顶与颜色所在的栈底正好错开——想换色必须把整台星核清空再按目标顺序重贴。
  混合与顺序无关：附加、升级、剥掉任何一层都会立刻反映在颜色上。
- 混合规则：没写 `color` 的风味**不参与**（可以当纯数值插件，不抢颜色）；只有一个带颜色的风味时
  **原样返回**（不做 gamma 往返，避免「只贴一种却变了色」）；多个时按等级加权（Lv5 是 Lv1 的 5 倍）
  并在 linear 空间平均——直接在 sRGB 上平均会把深色算脏、亮暗混合发灰。
- 星空快照仍为每颗星只带**一个 int**；净结果（同步 NBT）不涉及颜色。**协议与客户端零改动**，
  `color` 的 JSON 写法也不变。
- 内置 11 个风味**都已写 `color`**（2026-12-12）：贴第二种风味时领地颜色会随之偏向新组合（不是切换成它），
  想恢复单一颜色就把其余风味剥掉。

### 3.29 `per_level` — 单条原语不随等级放大（2026-12-12）

```json
{ "type": "domain_damage", "multiplier": 1.2, "per_level": false,
  "text": { "zh_cn": "领域内受到的伤害 ×1.2（不随等级放大）" } }
```

- 写在**效果块里**（与 `type` / `text` / `polarity` 同级），**不是**风味顶层字段。
- `false` = 这一条固定按 **1 级**结算；**省略 = 随等级放大**（旧数据包一个字节都不用改）。
- **为什么需要它**：倍率型原语的等级放大是乘方。想「给一点固定代价」时，×1.2 写到 5 级会变成
  ×2.49；有了这个开关就能把代价钉在 1.2，让等级只放大正面。
- **对所有原语通用，包括以后新加的**：实现在 `flavor/effect/FixedLevelEffect`，由
  `FlavorEffects#fromJson` 这个唯一出口统一包一层，原语类与解析器**一行都不用改**。
  选装饰器而不是逐原语加组件，是因为真正吃 `level` 的有十几个 effect 类，其中
  `DomainPulseEffect`（6 个原语）、`DomainAttributeEffect`（3 个）、`DomainDamageWindowEffect`
  （2 个）共用命名工厂，加组件会牵动工厂签名与全部调用点。
- **1 级正好是基准值**，所以「强制传 1」对三种放大方式都等价于「不放大」：乘方
  `pow(x, 1) = x`；数量 `amount × 1 = amount`；`player_status` 的
  `amplifier_base + amplifier_per_level × 0 = amplifier_base`。不需要按原语分支。
- **不显示等级符号**：被包装的效果 `scalesWithLevel()` 恒为 `false`，悬停框不会出现
  「明明不放大却标着 Lv5」。
- 本来就不随等级变化的原语（四条领域规则 / 名单 / 布尔开关 / 表现）写它会被忽略并 `warn`；
  写成非布尔值降级为 `true` 并 `warn`，不毁掉整条效果。
- **玩家看得到**（2026-12-12）：`per_level: false` 让该效果的 `scalesWithLevel()` 变成 false，
  这个值随风味定义包下发（`FlavorDefinitionsMessage.Line#scales`），客户端在物品 tooltip 的
  效果行末尾追加「（不随等级）」。**只在 `max_level > 1` 的风味里显示**——上限 1 级的风味
  本来就升不上去，标了等于没标。所以数据包作者不必把这句话写进 `text`（写了会重复）。

## 4. 加一种新原语的步骤

1. **台账**：在 `FlavorEffectKind` 加一行（id / 面 / 说明 / 解析函数）。
2. **解析**：在 `FlavorEffectParsers` 加一个静态方法（签名同 `FlavorEffectParser`）。不存在的 ID 一律 `warn` 后返回空。
3. **效果类**：在 `flavor/effect/` 新建 record，实现 `kind` / `text` / `positive` / `scalesWithLevel` / `merge`。
   `kind()` 返回 `FlavorEffectKind` 里的枚举常量（**不要返回字符串**）：`type()` 与 `face()` 都是从它
   派生的默认方法，写错枚举名编译不过，漏写 `kind()` 也编译不过。
4. **槽位**（槽位方法按资源分在 `flavor/effect/slot/` 下的九个窄接口里，**全部是 `default` 空实现**）：
   - 复用已有槽位 → 容器**不用改**；
   - 需要新槽位 → 先往对应资源接口加一个 `default` 空实现（`DomainRuleSlots` / `DomainRateSlots` /
     `DomainExtraSlots` / `DomainPulseSlots` / `DomainWindowSlots` / `DomainAttributeSlots` /
     `DomainGateSlots` / `StarSlots` / `GeometrySlots`）；九个都不是，才新建接口并让 `FlavorMerger` 多 extends 一个；
   - 属于**位置面·附加项**（清除效果 / 不饿 / 不耗氧 / 不生成 / 允许飞行这一类会持续增长的设置）→ 在 `flavor/DomainExtras.java` 加槽位方法 + 字段 + `Accumulator` 实现，`DomainRules` 主 record **不用改**（只需在它的累加器里委托一句）；
   - 属于**玩家数值倍率**（受伤 / 击退 / 挖掘 / 经验这一类「相乘 + 夹 0.1~10」的连续量）→ 在 `flavor/DomainRates.java` 加字段 + 合并方法，`FlavorMerger` 加槽位、`DomainRules.Accumulator` 实现一句；**不要**塞进 `DomainExtras`（那边的合并策略是取大 / 并集 / 或，倍率必须相乘）；
   - 属于**几何倍率** → 只改 `flavor/DomainGeometryRules.java` 的 `Accumulator`，`DomainRules` / `StarStats` 都不用动；
   - 需要其它新槽位 → 在 `FlavorMerger` 加方法，**并且写成 `default` 空实现**（2026-11-30 起的新约定）：
     只让真正关心的那个累加器 override，另外两个面的累加器一行都不用改。新一批原语（每秒节拍 / 伤害窗口 /
     属性 / 进出代价 / 搜索费用 / 白名单）全部按这条走；
   - 属于**每秒节拍**（回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度）→ `DomainPulse` 加字段 + `combine` 各取大，
     **在本类加一个命名工厂**（`DomainPulse.ofXxx`）并让 `DomainRules.Accumulator` 调它——
     **不要**在累加器里 `new DomainPulse(0, false, 0, ...)` 写位置参数（12 个组件、类型交错，错位不报错）；
     执行顺序写在 `DomainEffectHandler#applyPulse` 里；
   - 属于**伤害窗口** → `DomainDamageWindow` 加字段 + **自己的合并方向**（这里上限取小、下限取大，
     **不要**套附加项的“取大”），调用点走 `ofCap` / `ofFloor`；执行顺序与倍率一起写在 `LivingDamageEvent` 里；
   - 属于**玩家属性**（速度 / 护甲 / 幸运）→ `DomainAttributes` 加字段与合并方法（命名工厂 `ofSpeed` /
     `ofArmor` / `ofLuck`），消费点 `DomainAttributeService`；
   - 属于**进出代价** → `DomainGate` 加字段（命名工厂 `ofEntry` / `ofLeave`），消费点 `DomainEdgeService`；
   - 属于**星核级费用** → `StarStats` 加字段，消费点在搜索 / 传送的成功路径上。
5. **消费点**：接上真正执行的地方（事件 / tick / 传送 / 搜索 / 破坏 / 表现）。
6. **净结果**（玩家能看见的那一层）：`NetFlavorSummary` 加字段 + `computeSummary` 填值 +
    `StarCoreHoverNet#NET_ENTRIES` 加一行 + `NetFlavorSummary#filledFields()` 加一项。
   **不做这一步等于白加**——效果在跑，悬停框里看不见，而客户端 `NET_ENTRIES` 与 `filledFields`
   两处名字对不上时会在 debug 日志里点名（`warnUnrenderedFields`）。
7. **文档**：更新本文件的表格与详解。
8. **`per_level` 不用管**：新原语自动支持「不随等级放大」这个开关（装饰器在解析出口统一包），
   不需要在 effect 类或解析器里写任何东西。

## 5. 实现追踪

| type | 效果类 | 解析函数 | 槽位 | 消费点 |
|---|---|---|---|---|
| `domain_fall_damage` | `DomainRuleEffect` | `FlavorEffectParsers.domainRule` | `fallDamage` | `DomainHandler.onLivingFall` |
| `domain_spawn` | `DomainRuleEffect` | 同上 | `spawn` | `DomainHandler.onFinalizeSpawn` |
| `domain_explosion` | `DomainRuleEffect` | 同上 | `explosion` | `DomainHandler.onExplosionDetonate` |
| `domain_rules` | 拆成 `DomainRuleEffect` | `legacyDomainRules` | 同上 | 同上 |
| `domain_geometry` | `DomainGeometryEffect` | `domainGeometry` | `multiplyGeometry`（`DomainGeometryRules`） | `DomainGeometry#of` → `DomainIndex.rebuild` / 悬停框净结果 |
| `player_status` | `PlayerStatusEffect` | `playerStatus` | `addPlayerEffect` | `DomainEffectHandler` |
| `search` | `SearchEffect` | `search` | `multiplySearch` | `AstrolabeSearchService.searchRadiusFor` |
| `teleport` | `TeleportEffect` | `teleport` | `treatAsOutdoors` | `StarTeleportHandler` |
| `on_break` | `OnBreakEffect` | `onBreak` | `shatter` | `StarCoreBlock.onRemove` |
| `particle` | `ParticleEffect` | `particle` | `addParticle` | `FlavorPresentation.play` |
| `sound` | `SoundEffect` | `sound` | `addSound` | `FlavorPresentation.play` |
| `domain_clear` | `DomainClearEffect` | `domainClear` | `clearEffect` | `DomainEffectHandler` |
| `domain_feed` | `DomainFeedEffect` | `domainFeed` | `keepFed` | `DomainEffectHandler` |
| `domain_breath` | `DomainBreathEffect` | `domainBreath` | `keepBreath` | `DomainEffectHandler` |
| `domain_flight` | `DomainFlightEffect` | `domainFlight` | `allowFlight` | `DomainFlightService`（`DomainEffectHandler` 调用） |
| `domain_mob` | `DomainMobEffect` | `domainMob` | `blockMob` / `blockCategory` | `DomainHandler.onFinalizeSpawn` |
| `teleport_toll` | `TeleportTollEffect` | `teleportToll` | `addToll` | `TeleportToll` → `StarTeleportHandler` |
| `domain_sleep` | `DomainRuleEffect` | `domainRule` | `sleep` | `DomainPlayerHandler.onSleepingTimeCheck` |
| `domain_damage` | `DomainDamageEffect` | `domainDamage` | `multiplyDamageTaken`（`DomainRates`） | `DomainPlayerHandler.onLivingDamage` |
| `domain_knockback` | `DomainKnockbackEffect` | `domainKnockback` | `multiplyKnockback`（`DomainRates`） | `DomainPlayerHandler.onLivingKnockBack` |
| `domain_mine_speed` | `DomainMineSpeedEffect` | `domainMineSpeed` | `multiplyMineSpeed`（`DomainRates`） | `ClientDomainBreakSpeedHandler`（服务端随星空快照下发倍率） |
| `domain_exp` | `DomainExpEffect` | `domainExp` | `multiplyExpGain`（`DomainRates`） | `DomainPlayerHandler.onPickupXp` |
| `domain_heal` | `DomainPulseEffect`（`Kind.HEAL`） | `domainPulse` | `heal(amount, living)`（`DomainPulse`） | `DomainEffectHandler#applyPulse` / `#applyLivingPulse` |
| `domain_bleed` | `DomainPulseEffect`（`Kind.BLEED`） | `domainPulse` | `bleed(amount, living, lethal, type)`（`DomainPulse`） | 同上 |
| `domain_repair` | `DomainPulseEffect`（`Kind.REPAIR`） | `domainPulse` | `repair(amount, slots)`（`DomainPulse`） | 同上 |
| `domain_armor_wear` | `DomainPulseEffect`（`Kind.ARMOR_WEAR`） | `domainPulse` | `armorWear(amount, slots)`（`DomainPulse`） | 同上 |
| `domain_drain_xp` | `DomainPulseEffect`（`Kind.DRAIN_XP`） | `domainPulse` | `drainExperience`（`DomainPulse`） | 同上 |
| `domain_starve` | `DomainPulseEffect`（`Kind.STARVE`） | `domainPulse` | `starve`（`DomainPulse`） | 同上 |
| `domain_damage_cap` | `DomainDamageWindowEffect`（`Kind.CAP`） | `damageWindow` | `damageCap`（`DomainDamageWindow`） | `DomainPlayerHandler.onLivingDamage` |
| `domain_damage_floor` | `DomainDamageWindowEffect`（`Kind.FLOOR`） | `damageWindow` | `damageFloor`（`DomainDamageWindow`） | 同上 |
| `domain_speed` | `DomainAttributeEffect`（`Kind.SPEED`） | `attribute` | `multiplySpeed`（`DomainAttributes`） | `DomainAttributeService` |
| `domain_armor` | `DomainAttributeEffect`（`Kind.ARMOR`） | `attribute` | `addArmor`（`DomainAttributes`） | 同上 |
| `domain_luck` | `DomainAttributeEffect`（`Kind.LUCK`） | `attribute` | `addLuck`（`DomainAttributes`） | 同上 |
| `domain_entry_toll` | `EntryTollEffect` | `entryToll` | `addEntryToll`（`DomainGate`） | `DomainEdgeService#chargeEntry` |
| `domain_leave_penalty` | `LeavePenaltyEffect` | `leavePenalty` | `addLeavePenalty`（`DomainGate`） | `DomainEdgeService#chargeLeave` |
| `discovery_toll` | `SearchTollEffect` | `searchToll` | `addSearchToll`（`StarStats`） | `AstrolabeSearchService#requestSearch` |

## 5.1 命令（排查入口，2026-11-22 新增）

| 命令 | 权限 | 用途 |
|---|---|---|
| `/starwardhearth flavor list` | 0 | 已加载风味的 ID / 最高级 / 材料 / 效果条数 |
| `/starwardhearth flavor validate` | 2 | 材料物品 ID 是否已注册、存档里是否挂着数据包已删除的风味、总开关状态、哪些原语没有任何已加载风味在用 |
| `/starwardhearth flavor attach <pos> <flavor> [level]` | 2 | 直接设定等级（测试用） |
| `/starwardhearth flavor detach <pos> <flavor> [count]` | 2 | 降级 / 移除（清理脏数据也用它） |

> **测试数据包**：项目根 `testpack/` 覆盖全部 36 个原语（19 个风味，含黑 / 白名单与旧写法），
> 材料与内置 11 个风味不冲突；用法见其中的 `README.md`。它不在 `src/main/resources` 下，
> **不会被打进 jar**。

> **禁用某种风味**：放一份**同 ID** 的数据包 JSON，内容写 `{ "disabled": true }`。
> 资源栈只能覆盖不能移除，这是「删除」唯一可行的写法；加载时会静默跳过。

- 根命令只在 `command/ModCommands` 注册一次（Brigadier 同名根是覆盖不是合并，两个类各注册会互相吞掉子树）。
- `attach` / `detach` 走 `flavor/FlavorOperations#setFlavorLevel`，与玩家丢物品共用同一套同步；不吃材料、不校验 `flavor.enabled` / `flavor.ownerOnly`（权限等级已约束），但改写后经 `flavor/FlavorAccess#auditCommand` 记一条审计（独立 logger `starwardhearth.flavor.access`）。
- **权限收口**：玩家链路的附加 / 取下 / 贴回只问 `FlavorAccess#check`（允许 / 无主放行 / 拒绝三档）；拒绝与「第三方成功」都写审计日志，正常拥有者操作不记。
- **风味丢弃不再打事件日志**：原来那三条 `info` 已删，排查请用这两条命令。

## 6. 风险与限制

### 面选错

- 表现：**它在本该生效的地方不生效**，或**在重叠领域里出现意外结果**，不会编译报错。
- 判断：问自己“这个效果会不会因为玩家站在别处而不同”。会 → `DOMAIN`；不会 → `STAR`。

### 消费点漏接

- 架构管不了。加原语后必须手动接消费点，并在本文件登记。
- 可以在日志里对照：`FlavorLoader` 启动时打印已加载的风味数，`FlavorEffectParsers` 对非法 ID 逐条 `warn`。

### 类型名与归属面已收成单一事实源（2026-12-01）

- `FlavorEffect` 现在只要求 `kind()` 返回 `FlavorEffectKind` 常量；`type()` 与 `face()` 是**默认方法**，
  从 `kind()` 派生。effect 类里不再有硬编码的类型名字符串，`face()` 也不再「查不到就兜底星核面」。
- `FlavorEffects#fromJson` 解析后逐条核对「效果的 kind 与本次查表的 kind 一致」（唯一例外是旧写法
  `domain_rules` 拆出的三条领域规则），不一致时点名风味与原语 `warn`。它抓的是两类**不报编译错**的
  错误：解析器把 kind 传错、内部枚举指错了台账条目。
- 多用途类（每秒节拍 / 伤害窗口 / 属性 / 领域规则）的内部枚举改为持有 `FlavorEffectKind`，
  `typeId()` 由它派生；record 组件名随之从 `kind` 改成 `beat` / `bound` / `stat`（`kind()` 已是接口方法）。
- `flavor validate` 增加「零使用原语」清单：哪些原语没有任何已加载风味在用——加原语前先看这里，
  多数新原语会长期零使用。

### 容器与净结果的防错收口（2026-12-01）

- **合并层不写位置参数**：在 `DomainRules.Accumulator` 里塞单条效果一律走命名工厂
  （`DomainPulse.ofHeal` / `ofBleed` / `ofRepair` / `ofArmorWear` / `ofDrainExperience` / `ofStarve`、
  `DomainGate.ofEntry` / `ofLeave`、`DomainAttributes.ofSpeed` / `ofArmor` / `ofLuck`、
  `DomainDamageWindow.ofCap` / `ofFloor`）。这几个 record 的组件类型在
  `int` / `boolean` / `ResourceLocation` / `float` 之间交错，
  `new DomainPulse(0, 0, durability, 0, 0, 0.0F)` 这种写法**编译器拦不住错位**——漏一个 0
  只会让值落到隔壁字段（回血变流血、修复变磨损）。6 参的 `DomainPulse` 兼容构造已删；
  加字段时只需要改工厂一处，所有调用点不用动。
- **净结果不再用位标志**：`NetFlavorSummary` 改成每个字段一个独立 key，「缺 key = 没有这一项」。
  旧实现把“有没有”压进 `flags1`（8 个位**已经用满**）/ `flags2` / `flags3` / `flags4`，
  加一个三态规则就得找空位、改两处位运算，错了不报错、只表现为“明明设了却不显示”。
  现在 `flags1` / `flags2` 只出现在 `decodeLegacyFlags` 里读旧同步包（协议 41 之前的格式），
  `flags3` 也只保留 bit0 给「允许飞行」的旧包兜底。**新代码不要再写位。**
- **净结果 → 展示行收成一张表**：`StarCoreHoverNet#NET_ENTRIES`（一个字段一行，表顺序即展示顺序），
  取代原来 160 行的 `if` 链。它与 `NetFlavorSummary#filledFields()` 逐次比对，有值却没被任何表项
  认领的字段会在 debug 日志里点名（`warnUnrenderedFields`，同一字段只报一次）。
  加原语时是四处：字段 / `computeSummary` 填值 / 表项 / `filledFields` 一项。

### 加一条原语后的验收清单

准入三问（见下文「原语的准入标准」）决定“加不加”，这张清单决定“加完对不对”。**下面每一条失败时
都不会报编译错**，只能靠手动验收：

1. **类型名与面**：effect 类的 `kind()` 返回台账枚举；启动日志里没有
   「解析成了『…』——类型名与归属面会按后者走」这条 `warn`。
2. **合并方向**：写对容器——规则先到先得、玩家数值倍率相乘、附加项取大 / 并集、数量型各取大、
   伤害窗口上限取小下限取大；**倍率不要塞进 `DomainExtras`**。
3. **槽位真的被 override**：`FlavorMerger` 的槽位**现在全部是 `default` 空实现**
   （见 `flavor/effect/slot/`），新原语必须在对应累加器里 override，否则编译通过、效果永不生效。
   **这条比 2026-12-12 之前更要紧**：那时至少还有 22 个抽象方法逼着编译器兜底，
   现在漏写不报编译错。**已加机器兜底**：`check_invariants.ps1` 的 2.7 从「effect 实际调用了
   `merger.xxx(`」反查对应累加器，漏 override 与空实现都会报红并指到调用行。
   但它只管「有没有实现」——「实现得对不对」仍要人工按第 4 条实际观察。
   同一段还校验「`slot/` 目录里每个接口都在累加器映射表里」：漏登记等于 2.7 静默跳过它。
4. **消费点接上**：用 `/starwardhearth flavor attach <pos> <flavor>` 在测试星核上贴一条，
   实际观察到效果——不是只看悬停框有没有这一行。
5. **净结果能看见**：`NetFlavorSummary` 加字段（**追加在末尾**、`save` / `load` 成对）、
   `computeSummary` 填值、`StarCoreHoverNet#NET_ENTRIES` 加一行、`NetFlavorSummary#filledFields()`
   加一项、中英各一条 lang。**前四步漏一步**都会被 `warnUnrenderedFields` 在 debug 日志里点名
   （它拿 `filledFields()` 减去 `NET_ENTRIES` 登记过的字段），但“字段有值却没人画”仍要靠这条日志发现。
6. **同资源顺序**：与已有原语抢同一份资源（饥饿 / 生命 / 耐久 / 伤害 / 经验…）时，
   先在「同一资源上的对称原语」表登记顺序，再动执行点。
7. **数量型溢出**：`amount × 等级` 走 `FlavorLimits.saturatedInt` / `saturatedIntSigned`。
8. **状态型清理**：会持续改变玩家状态的原语，接上退出 / 死亡 / 换维度的收回路径。
9. **文档**：本文件三处（总表 / 逐条详解 / 实现追踪）同步。

### 玩家数值倍率只对玩家

- 四条事件型原语（`domain_sleep` / `domain_damage` / `domain_knockback` / `domain_exp`）的消费点
  全部先判 `ServerPlayer`：`LivingDamageEvent` / `LivingKnockBackEvent` 在客户端预测路径也会触发，
  而客户端没有领域规则数据，两端都改会变成“本地预测和服务端各乘一次”；领域内怪物也不受影响。
- `domain_mine_speed` 例外：服务端只在星空快照里下发每颗星的倍率，真正的乘法在客户端
  `ClientDomainBreakSpeedHandler` 的 `BreakSpeed` 事件里做（1.20.1 的破坏进度由客户端计算）；
  服务端不要自己也乘一次，否则会被双端叠加。
- 事件里只做一次 `DomainIndex.rulesAt`。
- `domain_damage` / `domain_knockback` 的缺省极性是“≤1 正面”，与几何 / 搜索相反；加同类倍率时
  先想清楚“数值变大对玩家是好是坏”。
- 倍率在解析层夹一次、在 `DomainRates` 构造器再夹一次；删掉任何一层都可能让 16 级乘方溢出或
  悬停框显示与落地不一致的数字。

### 协议

- 只有**客户端要看到的东西**才需要动协议（`FlavorDefinitionsMessage` / `NetFlavorSummary` / 星空快照）。
- 动协议必须升 `ModNetwork.PROTOCOL_VERSION`，否则新旧端会读错位。
- **协议 40（2026-11-30）**：星空快照每颗星多带一个「领域边界颜色」（风味顶层 `color`）；
  净结果（方块实体同步 NBT，不走网络包）新增 `search_toll` + `Pulse` / `Window` / `Attributes` / `Gate`
  四段。旧同步包缺段时一律读成空值，所以**读档兼容**，但联机两端必须同版本。
- **协议 41（2026-12-01）**：净结果（方块实体同步 NBT）改用「每字段一个独立 key」的编码，
  不再写 `flags1` / `flags2` / `flags3` / `flags4` 位标志（见「容器与净结果的防错收口」）。
  **字段语义与数值完全没变**，只是“有没有这一项”从位标志搬到 key 存在性；旧包靠
  `decodeLegacyFlags` 仍能读，**但旧端读新包会把领域 / 规则 / 粉碎全读成空**，所以必须升版本号。
- **协议 41 之后的字段增补不升版本**：2026-12-01 给净结果加了 `toll_effect` /
  `toll_effect_ticks` / `gate_entry_effect` / `gate_entry_effect_ticks` 四个 key，
  都是「缺 key = 没有」的可选字段——旧端只读它认识的 key，最多少显示两行悬停框文案，
  **不会读错位**。判断标准：改编码方式（位标志 → key 存在性）要升版本；只加可选字段不升。
- **2026-12-19 外部原语展示行**：净结果 NBT 可选追加 `extra_rows`（`NetFlavorSummary#extraRows`），
  服务端把附属资源的合并值翻成多语言文本行后下发；缺 key 读成空列表、旧端忽略未知 key，
  属于「只加可选字段」，所以仍保持协议 `"42"`、不升版本。

### 同一资源上的对称原语：顺序写在同一处

合并层只决定“值是多少”，**顺序决定“谁先谁后”**，两者不能混着管。凡是抢同一份资源的原语对，
顺序一律写在执行点，并且在本表登记：

| 资源 | 对称原语 | 固定顺序 | 写在哪 |
|---|---|---|---|
| 饥饿 | `domain_feed` / `domain_starve` | 先覆盖饥饿值、再累计饥饿消耗度 | `DomainEffectHandler#onPlayerTick` |
| 生命 | `domain_heal` / `domain_bleed` | 先回血、再流血 | `DomainEffectHandler#applyPulse` |
| 耐久 | `domain_repair` / `domain_armor_wear` | 先修主手、再磨护甲 | `DomainEffectHandler#applyPulse` |
| 伤害 | `domain_damage` / `cap` / `floor` | 倍率 → 上限 → 下限（`cap < floor` 时下限赢） | `DomainPlayerHandler#onLivingDamage` |
| 经验 | `domain_exp` / `domain_drain_xp` | 拾取时放大、每秒流失，两个消费点互不干涉 | 各自的事件 / 轮询 |

- 加新原语时如果它和已有原语抢同一份资源，**先在这张表登记**，再动执行点；否则只有“两种风味同时贴”
  时才出问题，是最难查的一类 bug。
- 顺序正确性**不靠** `FlavorMerger` 的形状：接口怎么长都不影响执行顺序。

### 数量型原语的溢出（2026-12-01）

- 去掉玩法上限之后，`amount × 等级` 可能远超 `int`。所有数量型放大都走
  `FlavorLimits.saturatedInt`（非负）或 `saturatedIntSigned`（可负）：
  直接 `(int) Math.round(...)` 在 double 超出 `long` 时会先饱和到 `long`、再被强转截断成
  低 32 位——**可能变成负数**（回血变流血、修复变磨损、加护甲变破甲）。
- 可负的数量（护甲 / 幸运）必须用 `saturatedIntSigned`，否则破甲会被归零。
- 累加（`DomainAttributes.combine` / `DomainGate.combine`）用饱和加法，
  防止“两个极大值相加溢出成相反符号”。
- 消费点仍然按实际尺度夹：`heal` 不超过最大生命、`bleed` 不超过当前生命、
  `repair` / `wear` 不超过物品耐久、`drain_xp` 不超过现有经验。构造器只负责“非负”。

### 伤害下限与每秒流血（2026-11-30，2026-12-01 修订）

- 这两条叠起来会绕过“保底留血”：`domain_bleed` 的保底是“这次伤害最多扣到 1 点血”，
  但 `domain_damage_floor` 把任何一次伤害抬到下限——如果流血也吃窗口，1 点血的玩家会直接死。
- **现在的隔离是结构性的**：流血根本不走 `hurt`，直接改血量（`setHealth`），
  并在允许致死的场合调 `die(source)`。因此它不触发 `LivingDamageEvent`，
  `floor` / 倍率 / 护甲 / 抗性都不会影响它——`DomainPlayerHandler` 里不需要任何特例。
- 副作用也是想要的：没有受击红闪、屏幕抖动、受击音效与无敌帧。每秒一次的“内部损耗”
  不该长得像“每秒被打一下”。
- `lethal = true` 时扣到 0 才调用 `die`，死亡消息走数据包伤害类型
  `starwardhearth:domain_pulse`（lang 键 `death.attack.domain_pulse`）；换 `damage_type` 时
  记得同步补它的死亡消息。
- 对生物（`target: living`）同样是 setHealth + die，没有窗口概念。
- **两条路径分开（2026-12-01 定稿）**：
  - `lethal: false`（默认）**只改血量**（`setHealth`），保底留 1 点。不涉及死亡，也就没有
    “谁负责掉落 / 死亡消息”的问题；读到的 health 与写入之间没有其它代码，且
    `next = health - amount` 单调不增，不会把被打掉的血抬回去（`health < 1` 时直接跳过）。
  - `lethal: true` **交回 `hurt`**：死亡消息 / 掉落 / 击杀统计 / 战斗记录全部原生正确，
    代价是这一次有受击反馈（一次性）。**不清 `invulnerableTime`**——被无敌帧吞掉就吞掉，
    流血不该变成无视无敌帧的伤害。
- **仍然保留的有意差异**：非致死路径不吃护甲 / 抗性 / 无敌帧，也不触发
  `LivingDamageEvent`（伤害数字类模组看不到这次伤害）——这正是“内部损耗”与“被打”的区别。
- **引星失谐的边界**（2026-12-01）：失谐走 `hurt`（一次性、有受击反馈、可被护甲减免），
  但 `DomainPlayerHandler` 对 `star_dissonance` 跳过领域倍率与窗口——失谐是传送本身的代价，
  不该被落点领地改写。流星击中不跳过（真实伤害，落在领域里就该吃减伤）。

### 原语的准入标准（2026-11-30）

每次想加一条原语，先问三句：

1. 它有没有**正交的资源**？同一资源上除了正负对偶，第二条不加。
2. 它能不能进**净结果**（`NetFlavorSummary` + 悬停框一行）？进不了 = 玩家看不见 = 不加。
3. 它和已有原语是不是只能**数学抵消**？是 = 不加。

按这把尺子，**34 条是写下这句时的健康区间；台账现在已经 36 条**（数量以 `check_all` 输出的
「原语台账可解析：N 种」为准，别在文档里手抄）。**容器已于 2026-12-12 按资源重组**——
`FlavorMerger` 的 40 个方法声明拆成 `flavor/effect/slot/` 下的九个窄接口、全部 `default` 空实现，
三个累加器的方法体从 82 个降到 38 个（`DomainRules` 30 / `StarStats` 7 / `DomainGeometryRules` 1）。
所以再加一条原语的成本回到「一个 `default` + 一句 override」；但**到 50 条左右仍要刹车**，
下一个收益点不是加原语，而是消费点与数据包内容。

### 几何倍率已移出位置面（2026-11-22）

- `DomainRules` 不再持有 `radiusMultiplier` / `verticalMultiplier`，`combine` 也不会再合并倍率——倍率是星核自己的属性（与坐标无关），合并它没有任何消费点。
- 倍率现在由 `DomainGeometryRules#of` 单独合并，消费点是 `DomainGeometry#of`（读**单颗星核**）。
- 加几何类原语时：改 `DomainGeometryEffect` + `DomainGeometryRules.Accumulator` 即可，**别把倍率塞回 `DomainRules`**。

### 附属模组扩展 API（2026-12-19 第二版：边界隔离 + 只读扩展；2026-12-20 兼容增量：生命周期事件 / 丢弃诊断 / 上下文展示 / 动作事件）

对外入口在 `api` 包（内部 `flavor.*` / `domain.*` / `bridge.*` 不承诺稳定）。第二版把
`api` 包与内部包**真正隔开**：`api/` 不 import 主模组的其它包，公开签名只依赖 `api` 类型、
MC / Forge 类型与标准库；由 `tools/check_invariants.ps1` 的「api 包不依赖内部包」守卫持续检查。
`API_VERSION = 2`（2026-12-20 的上下文展示 / 可翻译文本 / 动作事件 / 注册生命周期事件均为
向后兼容新增，旧附属无需重编译，主版本不变）。

- **值类型**：`api.FlavorFace`（位置面 / 星核面）与 `api.FlavorText`（按语言分开的展示文本）
  是公开类型；它们在 `flavor` / `flavor/effect` 包的旧位置已删除。
- **注册原语**：实现 `api.FlavorPrimitive`（`id` / `face` / `description` / `parse`），
  `FlavorPrimitiveRegistry#register` 登记。type 必须写成已规范化的小写 `modid:path`，
  `starwardhearth` 命名空间保留给内置原语；重复注册、与内置撞名、冻结后注册都会抛异常。
  内置原语由主模组启动时通过 `installBuiltins(BuiltinSource)` 注入（`bridge.ApiInstaller`），
  查询仍保持「内置优先、外部随后」；第一次数据包重载（`FlavorLoader`）时冻结注册表。
  冻结前会先发 `StarwardHearthEvents.RegistriesFreezing`（最后一个注册窗口），冻结后发
  `RegistriesFrozen`（只读通知，只在首次冻结时各发一次）；冻结后注册的异常会直接写明
  「第一次数据包重载时冻结」与三个可用入口。
- **原语的效果契约**：`parse` 返回 `List<api.PrimitiveEffect>`。`PrimitiveEffect` 提供展示字段
  （`kind` / `text` / `positive` / `scalesWithLevel` / `presentation` / `face`）与
  `contribute(int level, FlavorSink sink)`；**`FlavorSink` 只开 `offer(resource, value)`**。
  内置规则 / 倍率 / 节拍槽位属于内部 `FlavorMerger`，不是公开契约，外部原语不能再在合并时直写它们；
  行为与消费点由附属自己订阅事件或查询实现。主模组用 `bridge.ExternalFlavorEffect` 把外部效果
  适配进内部引擎。
- **注册资源**：`FlavorResource<T>` 声明 `id` / 面 / 默认值 / `merge(first, second)` / 可选的
  `describe(value)` 与 `describe(value, context)`；`FlavorResourceRegistry#register` 登记，
  同一 ID 必须用同一对象贡献（累加器按对象身份校验）。原语在 `contribute` 里调
  `sink.offer(resource, value)`，
  值进入 `DomainRules.resources()`（位置面）或 `StarStats.resources()`（星核面）；
  `DomainRules.combine` 按资源自己的 `merge` 合并重叠领域的两份快照。
  未注册 / 用错对象 / null 值 / 面不匹配的贡献会被忽略并记一次性 `WARN`（带资源 ID 与原因），
  不再静默丢弃；主模组内置夹取不适用于外部资源，需要上下限时在 `merge` / `contribute` 自行夹取。
- **消费/执行**：内置执行点不读外部资源。附属通过 `StarwardHearthEvents`（`DomainPlayerTick` /
  `DomainTick` / `DomainEnter` / `DomainLeave` / `DomainDamage`）或 Forge 原版事件，再加
  `StarwardHearthApi` 查询上下文，自己执行语义。`DomainDamage` 在 `LivingDamageEvent` 的
  `LOWEST` 发出、可写回最终伤害，且只在受害者或攻击者在领域内时触发。
  需要统一动作前置入口时监听可取消的 `DomainAction`（`BREAK` / `PLACE` / `ATTACK` / `JUMP`）：
  事件只在玩家位于领域内时触发，带所在坐标的叠加规则 `rules`、`targetPos` / `target`。
  破坏在结构权限检查放行后发；放置 / 攻击在对应 Forge 事件 `LOWEST` 发；跳跃在
  `LivingJumpEvent` 发，取消会清零竖直速度（原版跳跃统计 / 食物消耗可能已记录）。
  冷却、提示节流与重复触发去重仍由附属自己维护。
- **查询上下文**：`StarwardHearthApi#domainsAt`（位置 / 实体 / 玩家）→ `List<DomainContext>`；
  `DomainContext` 带风味等级、`DomainRuleView` / `StarStatView` 只读摘要、`DomainGeometryView`
  （`domain_geometry` 合并出的水平 / 垂直倍率；真实格数仍以 `radius()` / `verticalRadius()` 为准）
  与 `effects` 列表，
  `effectsOf(primitiveId)` 返回 `List<PrimitiveEffect>`（外部原语返回附属解析时产出的原对象，
  可直接强转取参数；内置原语返回只读视图）。`api` 不再有接收内部 `Domain` 的
  `contextOf` / `contextsOf`；二者已移到内部 `bridge.DomainContexts`。
  `DomainRuleView` 是摘要（不包含每秒节拍的作用域 / 致死性等高级字段）。
- **星核只读查询**：`StarwardHearthApi#visibleStars(viewer, dimension)`、`#visibleStars(viewer)`、
  `#star(viewer, id)` → `StarView`（维度 / 身份 / 坐标 / 拥有者名与 UUID / 自定义名 / 等级 /
  公有 / 风味 / 领域开关）；全部沿用星引注册表的可见性过滤（公有、本人、已记录，个人隐藏不返回），
  没有全量重载。
- **事件签名**：`DomainPlayerTick#rules()` 返回 `DomainRuleView`；其余事件里的 `DomainContext`
  是公开类型；`DomainDamage` 不变。新增只读生命周期与传送事件：`StarCoreActivated` /
  `StarCoreRemoved` / `FlavorChanged` / `StarTeleportCompleted`（字段与触发时机见
  [ProjectNote.md](./ProjectNote.md) 的「附属模组扩展 API」节）。
- **启动时序**：主模组在 `StarwardHearth` 构造器里调用 `bridge.ApiInstaller.install()`
  （内置原语来源 + 领域查询实现）→ 其他模组构造 / `FMLCommonSetupEvent` → 服务器第一次数据包
  重载时 `FlavorLoader` 发 `RegistriesFreezing`（最后注册窗口）→ 冻结两张注册表 →
  发 `RegistriesFrozen` → 解析风味。附属必须在 `mods.toml` 里依赖 `starwardhearth` 并声明
  `ordering="AFTER"`，不要早于主模组构造去注册原语或调用查询；可在构造、
  `FMLCommonSetupEvent` 或 `RegistriesFreezing` 中注册。
- **净结果展示**：覆盖了 `describe` 的资源由 `StarCoreBlockEntity#computeSummary` 调
  `resources().describe(describeContext)` 生成 `FlavorSummaryRow`（上下文带世界 / 星核坐标 /
  星核身份，悬停框没有查看者），存进 `NetFlavorSummary.extraRows`
   （NBT key `extra_rows`），客户端 `StarCoreHoverNet.NET_ENTRIES` 的 `extraRows` 统一渲染——
  文本由服务端算好下发，客户端不装附属也能准确显示；位置面（`FlavorFace.DOMAIN`）的行只在星核真有领域时显示。
  需要物品 / 实体名本地化时给 `FlavorSummaryRow` 传 `FlavorTranslatable`（翻译键 + 字符串参数），
  客户端优先按玩家语言解析、失败回退服务端文本；同步只用可选的 `translation_key` /
  `translation_args`，不升协议号。悬停框显示的是**本星自身风味**的合并值，实际执行按玩家所在
  位置的多领域叠加结算；`DomainRuleView.resources()` 是叠加口径，两者数值可以不同。该口径
  写在 API javadoc 与本文档中，悬停框本身不额外画提示行。
- **局限（与设计约定一致）**：外部原语不参与主模组的「设置快照」内部合并（除非用上述资源），
  所以主模组的固定字段、客户端自动摘要与内置消费点不会自动识别新语义；不要把「注册成功」
  当成「效果自动生效」。外部资源也不套用内置夹取；冷却 / 节流是附属职责。

### 红线（不要碰）

- **Mixin**：岩浆流速、作物随机刻、领域内时间 / 天气，一律不做。
- **每 tick 扫描实体**：领域内生物行为、掉落物吸引——最容易卡服的写法。
- **服务端持续粒子**：应该走客户端渲染，而不是每 tick 发包。

### 旧写法

- `domain_rules` 保留兼容，但新数据包用三条独立原语。
- 删除一种原语时，旧存档里的 ID 会静默失效（`FlavorRegistry.byId` 返回 null），不做破坏性处理。
