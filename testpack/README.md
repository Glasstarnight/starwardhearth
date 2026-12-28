# 风味原语测试包（testpack）

覆盖全部 36 个原语类型（含 `domain_mob` 的黑 / 白名单两种写法、旧 `domain_rules` 兼容写法）的测试数据包。
数据包作者用它一条一条验证「这个原语到底会不会生效」，不用先做整合包。

## 安装

1. 把整个 `testpack/` 文件夹复制到世界存档的 `datapacks/` 下：

   ```
   .minecraft/saves/<你的世界>/datapacks/testpack/
     pack.mcmeta
     data/starwardhearth/flavors/*.json
   ```

2. 进世界后执行 `/reload`（或重新进入世界），再执行：

   ```
   /datapack list
   ```

   应该能看到 `file/testpack` 且已启用。没启用就 `/datapack enable "file/testpack"`。

3. 用 `/starwardhearth flavor list` 确认，应该多出 **19 个** `starwardhearth:test_*` 风味。
   如果数量不对或某个风味没出现，看启动日志里 `风味 xxx 的 ...` 的 `warn`。

> `testpack/` 放在项目根、**不在** `src/main/resources` 下，所以不会被打进模组 jar。

## 通用准备

- 准备一台**已激活的星核**，且星引等级 ≥ 2（默认 `domainMinLevel = 2`，1 级没有领域，
  所有 `domain_*` 原语都看不到效果）。等级由结构决定——项目自带
  `data/starwardhearth/multiblock/star_altar_level_i2.json`（四角 `forge:stone` + 十字位
  `forge:storage_blocks/amethyst`，共 1 星核 + 8 块），照它搭即可。
- 两种附加方式，效果等价：
  - **命令**（快）：`/starwardhearth flavor attach <星核坐标> <风味ID> [等级]`
  - **丢物品**（真实路径）：创造模式拿出材料物品，丢到星核**上方**让它落地。
- 想清场：`/starwardhearth flavor detach <星核坐标> <风味ID> 99`（或者直接打掉星核）。
- 站立看星核悬停框的**净结果**，蹲下看**逐条明细**——两者应该对得上。

## 测试清单

| # | 风味 ID | 材料 | 测什么 | 预期 |
|---|---|---|---|---|
| 1 | `test_domain_rules` | 纸 | 四条领域规则 | 领域内免摔 / 不刷怪 / 方块防爆 / 白天可睡；悬停框四条各一行 |
| 2 | `test_domain_geometry` | 玻璃 | 几何倍率与自身上限 | 2 级即触顶：水平 ×2.00（1.5²=2.25 被 `radius_cap: 2.0` 夹住）、垂直 ×0.25（全局下限）；3 级不再变大 |
| 3 | `test_player_status` | 苹果 | 药水状态 | 1 级力量 II、2 级力量 III；无气泡粒子但右上角有图标 |
| 4 | `test_search` | 指南针 | 搜索倍率 + 搜索费用 | 占星仪可搜半径每级 ×1.5（2 级 ×2.25）；每次「开始搜索」扣 1 级经验 × 风味等级（2 级扣 2 级）；开始即扣、取消不退 |
| 5 | `test_teleport` | 末影珍珠 | 露天判定 + 传送费 | 给星核盖屋顶再传送**不**触发失谐——屋顶只能挡住「露天」那条，别压到星核正上方三格（站人空间，风味绕不过）；传送扣 2 饥饿 + 1 级经验 + 1 面包（不够则拒绝），落地后虚弱 10 秒 |
| 6 | `test_on_break` | 砖 | 破坏产物 | 打掉星核掉 5 星尘，不掉星核，精准采集也无效 |
| 7 | `test_presentation` | 糖 | 粒子 / 音效 | 丢糖附加时冒火星；激活星引时一声紫水晶音；拆掉这台星核时炸出一圈末影尘（不需要 `on_break` 配合） |
| 8 | `test_domain_clear` | 牛奶桶 | 清除效果 | 领域内喝下中毒 / 用凋零箭打自己，1 秒内被清掉 |
| 9 | `test_domain_feed_breath` | 海带 | 不饿 / 不耗氧 | 饥饿值被钉在 15；水下氧气被钉在 100（不会淹死但也不是满的） |
| 10 | `test_domain_flight` | 羽毛 | 飞行授权 | 领域内双击空格能飞；飞出领域飞行被收回（半空会给 3 秒缓降） |
| 11 | `test_domain_mob` | 腐肉 | 刷怪黑名单 | 领域内夜里不刷僵尸 / 骷髅 |
| 12 | `test_domain_mob_whitelist` | 骨头 | 刷怪白名单 | 领域内只刷怪物，动物 / 环境生物不刷 |
| 13 | `test_domain_rates` | 铁锭 | 四条玩家倍率 | 受伤更疼、被击退更短、挖得快（客户端进度与服务端一致、不闪回）、经验更多；2 级时倍率按乘方 |
| 14 | `test_domain_pulse` | 金苹果 | 每秒节拍 | 每秒 +2 血 −1 血（净 +1）；主手 / 副手 / 背包耐久 +2、护甲 −1（磨到 1 点停）；经验每秒 −1 点；饥饿消耗度上升 |
| 15 | `test_domain_damage_window` | 黑曜石 | 伤害窗口 | 每次受到伤害**正好 3 点**（上限 1 < 下限 3，下限赢） |
| 16 | `test_domain_attributes` | 兔子脚 | 属性加成 | 走得更快、护甲 +4、幸运 +2（钓鱼更容易出宝藏）；2 级 = 速度 ×1.44、护甲 +8、幸运 +4 |
| 17 | `test_domain_gate` | 粘液球 | 进出代价 | 第一次进入不收费；**之后每次走进都扣** 1 饥饿 + 1 级经验；离开获得 **60 秒**虚弱并扣 1 级经验 |
| 18 | `test_leave_multi` | 蜂蜜块 | 多离开效果 | 离开时**同时**获得虚弱 10 秒 + 缓慢 30 秒（两条都施加、各自时长） |
| 19 | `test_legacy_rules` | 圆石 | 旧复合写法 | 与 #1 的**前三条**等价（免摔 / 不刷怪 / 防爆，**没有睡眠**）；悬停框应显示成三条独立规则，而不是一条复合 |

## 专项验证（对应 2026-12-01 的两处修复）

### A. `duration_ticks` 不再被解析器截断

用 `test_domain_gate`（第 17 项）：离开后虚弱应该是 **60 秒**（1200 tick）。
如果只有 30 秒，说明又被 `clamp(..., 600)` 截断了——去查
`FlavorEffectParsers.leavePenalty` 与 `FlavorLimits.MAX_LEAVE_EFFECT_TICKS` 是否还一致。

### B. 多离开效果不再互相串时长

用 `test_leave_multi`（第 18 项）：离开时两条效果**都在**，虚弱 10 秒、缓慢 30 秒。
旧实现只会保留一条，而且虚弱会拿到 30 秒。

再测一次「两个领域重叠」：搭两台 2 级星核、领域相交，一台贴 `test_domain_gate`、
另一台贴 `test_leave_multi`，从重叠区走出去——应该同时拿到虚弱（取最长 60 秒）+
缓慢 30 秒；同效果取最长、不同效果各自保留。

### C. 净结果里不该出现空的 `minecraft:`

所有测试风味的悬停框里**都不该**出现「离开领域获得 minecraft:（0.0 秒）」这种行。
那是 2026-12-01 第 8 次修改引入、第 9 次修掉的回归：`DomainGate` 没有离开效果时把字段写成
空字符串，而 `ResourceLocation.tryParse("")` 会解析成 `minecraft:` 而不是 null。
用 `test_presentation`（粒子与音效）最容易看出来——它完全没有 gate 效果。

## 已知边界 / 注意

- **测 `test_domain_gate` 前先 `/xp add @s 10 levels`**：进入代价要扣经验等级。付不起时不拒绝进入，
  而是**逐项结算**——够的项按声明扣、不够的项扣光（经验 / 饥饿各自独立，物品不够就不动），
  任一不够追加 3 秒失明；进入效果（缓慢 10 秒）不管付不付得起都照给。
  现在进出收费有 2 秒去抖（同一玩家 2 秒内重复进出只收一次），但连续测试仍会很快把经验花光。
- **领域类原语需要 ≥ 2 级星引**。1 级只能测星核面的（`search` / `teleport` / `on_break` /
  `particle` / `sound` / `teleport_toll` / `discovery_toll`）。
- `domain_feed` / `domain_breath` 是**覆盖式**设置：别的模组把饥饿 / 氧气改回去也会被我们压回来。
- `domain_mob_whitelist` 与黑名单同属「额外拦」：白名单先只放行匹配的（`mobs` / `categories`，
  测试里用的是 `categories: ["monster"]`），黑名单再从中剔除。
- `domain_flight` 只给 `mayfly` 能力，不强制起飞；创造 / 旁观模式本来就飞得动，退出领域不会被收回。
- `test_domain_pulse` 同时有回血和流血，悬停框会把两笔账都列出来（净结果 ≠ 只显示一笔）。
- `domain_bleed` 默认**不可致死**、不走 `hurt`：不会红闪、不吃护甲 / 受伤倍率 / 伤害窗口。
- 测试完把这些风味 detach 掉，别留在正式存档的星核上。
- **2026-12-01 第 15 次修改新增的可选参数都有测例**：
  - `test_domain_geometry`：`radius_cap: 2.0`（每级 ×1.5、最多 ×2）——2 级就已经是 1.5²=2.25，被夹到 2.00；
    3 级不会再变大（垂直 3 级 0.125 也会被全局下限兜在 ×0.25）。
  - `test_domain_pulse`：`domain_repair` 的 `slots: ["mainhand","offhand","inventory"]`；
    装备面板里主手 / 副手 / 背包里的可损坏物品应当一起回耐久，且**只广播一次**（不连刷）。
  - `test_teleport`：`teleport_toll` 的 `effect: weakness` + `duration_ticks: 200`——传完落地应当带 10 秒虚弱；
    **效果不参与付不起的判定**（不会因为「给不起虚弱」而拒绝），但饥饿 / 经验 / 面包三项照旧检查，少一样就拒绝。
  - `test_domain_gate`：`domain_entry_toll` 的 `effect: slowness`——走进领域应当带 10 秒缓慢，**即使付不起也照给**。
  - `test_presentation`：`particle` 的 `trigger: "shatter"`——砸掉这台星核时应当炸出一圈末影尘，
    **不需要 `on_break` 配合**（这个风味没有粉碎）。
