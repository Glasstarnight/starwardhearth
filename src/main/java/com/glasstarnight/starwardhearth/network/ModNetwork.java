package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.FlavorColors;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.star.GuidingStarData;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 模组网络通道：负责星空数据下发、观星传送请求与星星改名。
 *
 * <p>网络注册在 {@code FMLCommonSetupEvent} 中由主类调用，遵循“主类只负责调用”的规范。</p>
 */
public final class ModNetwork {

    /** 协议版本；服务端与客户端不一致时直接断开，避免旧客户端收到新格式崩溃。
     * 版本 2：星空同步改为携带名字档案（坐标 + 创建者 + 自定义名），并新增改名两包。
     * 版本 3：移除传送落地特效包（改用原版 `sendParticles` + `overrideLimiter`）。
     * 版本 4：传送粒子改为纯客户端生成，新增 `StarTeleportEffectMessage`（只搬起点 / 落点坐标）。
     * 版本 5：跨维度传送准备——星空同步改为整份下发（维度 → 列表）、传送请求带目标维度、
     *         特效包改为“起点 / 落点各可为空”（跨维度时两边分别广播）。
     * 版本 6：新增 `DimensionListMessage`（服务端 → 客户端下发全部维度 ID），
     *         配置界面的“维度星星颜色”据此列出所有维度（含其它模组加入的维度）。
     * 版本 7：星引新增“公有 / 私有”属性与“记录（发现）”机制——星空快照按玩家可见性
     *         过滤下发，档案携带 ownerUuid 与 public；改名两包携带 public 与权限校验；
     *         新增记录请求包。
     * 版本 9：新增占星仪结构搜索——打开界面、搜索请求、进度、结果四个包。
     * 版本 10：占星仪界面改版——新增“终止搜索”与“导出星图”两个包，结果包新增“冷却”状态码。
     * 版本 11：占星仪目录条目改为携带集合内结构 ID（显示名按 {@code structure.*} 翻译兜底）。
     * 版本 12：占星仪新增“群系模式”——打开包多带一份群系目录、搜索 / 进度 / 结果 / 导出
     *         四包全部带上目标类型（结构 / 群系），历史记录条目也带类型。
     * 版本 13：搜索请求包新增“群系采样高度档位”（地表 / 深层），用于探测地下群系。
     * 版本 14：新增引路星——占星仪把一条已发现坐标设为引路星、服务端下发自己的引路星、
     *         客户端按下蹲键解除流星形态；“导出星图”包被“设为引路星”取代。
     * 版本 15：新增星引建造预览——手持星引之钥蹲下右键未激活星核时，服务端把“还差的部件”
     *         发给触发者，客户端画成金色线框；形状完全由数据包配方现算。
     * 版本 16：建造预览支持蹲下 + 滚轮切换候选配方（新增 C2S 切换包）。
     * 版本 17：建造预览每格改为携带候选方块列表（标签件 1~8 个），供客户端准星对准时
     *         每秒轮换显示半透明 ghost 方块。
     * 版本 18：新增星引手记的规则快照包 {@code GuideRulesPayload}——服务端把书里要印的
     *         掉落率 / 搜索半径 / 效果时长等权威数值下发，客户端缓存后渲染。
     * 版本 19：新增「重力絮乱」随机倍率包 {@code GravityDisorderMessage}——效果第一次出现时
     *         服务端掷一次最终重力倍率（0.5~1.5 倍可配），客户端据此在本地补速度。
     * 版本 21：新增风味星核——{@code FlavorDefinitionsMessage} 把数据包里的风味定义
     *         （名字 / 图标 / 效果行）下发给客户端，供星核悬停框显示。
     * 版本 22：星空快照的星核档案新增风味映射（ID → 等级）——悬停框优先从客户端星空缓存读，
     *         附加 / 升级后服务端重发快照；风味也混进了可见快照指纹。
     * 版本 23：新增 {@code StarCoreStateMessage}——星核状态（名字 / 激活 / 风味）在变化那一刻
     *         主动推给该维度玩家，悬停框优先读它；方块实体 NBT 的实时下发不可靠
     *         （实测要退出重进才更新），这条包不依赖区块跟踪。
     * 版本 24：星核状态包改按**方块实体实例 ID** 缓存（同坐标破坏后放新星核不会串台），
     *         并新增清除包（方块实体销毁时让客户端删缓存）。
     * 版本 25：回退为**按坐标缓存 + 清除包**——实例 ID 本身也要靠方块实体同步才能到客户端，
     *         会绕回“HUD 不实时”；坐标来自准星射线，是客户端唯一不依赖同步的键，
     *         同坐标串台由破坏时的清除包解决。
     * 版本 26：风味定义包新增 `enabled`（服务端 `flavor.enabled` 的权威值）——总开关关闭时
     *         悬停框要在风味标题行右侧标红字「风味玩法已停用」；联机服上客户端本地 toml
     *         与服务器无关，只能靠服务端下发。
     * 版本 27：风味定义包再带每个风味的**材料条件**（客户端做物品 tooltip 反向查询：
     *         “这件东西能当哪些风味的材料、会带来哪些正负效果”）；星核状态包新增
     *         {@code NetFlavorSummary} **净结果**（悬停框下半段：倍率相乘后是否抵消、
     *         三态规则先到先得的结果）。
     * 版本 28：星核状态包新增**维度**字段——客户端缓存由“按坐标”改为“按维度 + 坐标”。
     *         主世界与下界同 x/z 的星核很常见，只按坐标缓存会在换维度后读出上一台的名字 /
     *         风味 / 净结果。
     * 版本 29：星核状态包的风味净结果新增三个**实际格数**（领域半径 / 垂直半高 / 搜索半径），
     *         与倍率一起下发——悬停框直接显示“111 格（×1.73）”，客户端不再自己乘配置值；
     *         星引未激活时格数为 0，只显示倍率。
     * 版本 30：**删除星核状态包**（{@code StarCoreStateMessage}）——名字 / 激活 / 风味 / 净结果
     *         改为随原版方块实体同步通道下发（{@code getUpdateTag} / {@code getUpdatePacket}），
     *         客户端直接读方块实体。少一个协议、少一套缓存与清除包、少一组补推点。
     * 版本 33：星空快照的每颗星核附带**领域几何**（水平半径 / 垂直半高，已叠好风味倍率）——
     *         客户端据此做“接近星引领域边界”的纯视觉提示；客户端不再自己乘配置值，
     *         也不依赖星核所在区块是否加载。
     * 版本 34：为星引手记补两块展示数据——{@code GuideRulesPayload} 增加星引领域 8 项与风味 3 项
     *         （领域开关 / 起始等级 / 半径 / 垂直半高 / 三条规则 / 风味开关 / 种类上限 / 仅拥有者），
     *         {@code FlavorDefinitionsMessage} 的每种风味增加等级上限（风味图鉴要印“最高 N 级”）。
     * 版本 36：建造预览包带**原标签 + 序号 / 总数 / 等级**——材料 HUD 要显示「任意台阶 ×4」与
     *         「3/5 · 1 级星引」，不再把标签件写死成候选首项那个方块；序号信息改由 HUD 常驻
     *         显示，{@code preview.shown} / {@code preview.done} 两条动作栏消息随之取消。
     * 版本 37：新增观星入口「星影球」——客户端在星核上抬头右键即可进入观星，另发一条
     *         {@code StargazeEnterMessage} 让服务端校验并补授「首次观星」进度（观星本身
     *         仍是纯客户端状态，服务端只做校验与授奖，不保存任何观星数据）。 */
    /**
     * 版本 40：星空快照每颗星多带一个「领域边界颜色」（风味 {@code color}），
     * 净结果（方块实体同步 NBT）新增每秒节拍 / 伤害窗口 / 属性加成 / 进出代价 / 搜索费用。
     * 两者都必须两端同版本，否则旧客户端会按旧结构读错位。
     */
    /**
     * 版本 41：净结果（方块实体同步 NBT）不再用 {@code flags1} / {@code flags2} 位标志编码
     * 「有没有这一项」，改成每个字段一个独立 key + 缺 key 即为空。语义不变、字段值不变，
     * 但**旧端读新包会全部读成空**（看不到领域 / 规则 / 粉碎），所以必须升版本号把它们挡在门外。
     */
    /**
     * 版本 42：新增星锚设置界面——打开包（坐标 / 每台启停 / 半径 / 服主总开关）与保存包；
     * 每台星锚的范围从全局配置 {@code starAnchor.radiusChunks} 迁到方块实体 NBT
     * （{@code radiusChunks} / {@code enabled}），两端必须同版本才能正确解释这两个新包。
     */
    /**
     * 版本 43：{@code GuideRulesPayload} 末尾新增 {@code crossDimensionEnabled}
     * （{@code stargazing.teleport.crossDimensionEnabled} 的服务端权威值）——
     * 单星维度模式下客户端据此决定是否显示其它维度的星星。
     */
    /**
     * 版本 44：占星仪打开包的 {@code TaskSummary} 新增任务所在维度
     * （主世界与下界同坐标时，客户端需要它判断任务是否属于当前这台占星仪）。
     */
    /**
     * 版本 45：新增占星仪历史分页的请求 / 应答两包
     * （{@code AstrolabeHistoryRequestMessage} / {@code AstrolabeHistoryPageMessage}）。
     */
    /**
     * 版本 46：占星仪搜索算法可由玩家在界面选择——打开包末尾新增结构 / 群系两份
     * 服务端允许的算法候选（ID + 展示名），搜索请求包末尾新增一个可空的算法 ID。
     */
    private static final String PROTOCOL_VERSION = "46";

    /** 模组主通道。 */
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            // 用单参构造 "命名空间:路径"：1.20.1 的 ResourceLocation(String, String) 已标记过时（removal），
            // 而 fromNamespaceAndPath 是 1.21 才引入的、这里用不了；单参构造在 1.20.1 既可用又无警告
            new ResourceLocation(StarwardHearth.MOD_ID + ":main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals);

    /** 消息自增 ID，每注册一种消息加一。 */
    private static int messageId;

    /** 日志记录器，便于确认星空同步是否发出。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 玩家 UUID → 上次已下发（或已判定“无需下发”）的可见快照指纹。
     *
     * <p>只在服务端主线程读写。玩家退出时由 {@link #forgetPlayer(UUID)} 清、
     * 服务器停止时由 {@link #clearFingerprints()} 清，避免单人游戏“退回标题再进
     * 另一个世界”时旧指纹被当成新世界的内容。</p>
     */
    private static final Map<UUID, Long> LAST_SNAPSHOT_FINGERPRINT = new HashMap<>();

    /** 工具类，禁止实例化。 */
    private ModNetwork() {
    }

    /**
     * 传送者本人那一份落点粒子延后多少服务端刻再发。
     *
     * <p>传送发生的同一刻就发特效包时，客户端还没处理完位置包、跨维度的 Respawn 包和目的地方块 /
     * 区块包：跨维度会在切维度时把粒子清掉，远距离会在目的地区块尚未下发时把粒子生到未加载区域
     * （无光照或还没进画面就过期）。隔几刻再发，让这个连接上先排进位置包与目的地区块包，
     * 客户端按 TCP 顺序先建好世界再收到粒子包。</p>
     */
    private static final int TELEPORTER_EFFECT_DELAY_TICKS = 3;

    /**
     * 把传送者本人的落点粒子延后发出。
     *
     * <p>周围其他玩家仍走即时广播（他们本来就在目标维度、目标区块也在视野里）；
     * 只有传送者自己在“客户端还没切过去”的窗口期里。</p>
     *
     * @param teleporter       传送者
     * @param destinationLevel 到达维度
     * @param destination      落点（玩家脚部坐标）
     */
    private static void scheduleSelfArrivalEffect(ServerPlayer teleporter, ServerLevel destinationLevel,
                                                  Vec3 destination) {
        MinecraftServer server = teleporter.getServer();
        if (server == null) {
            return;
        }
        server.tell(new TickTask(server.getTickCount() + TELEPORTER_EFFECT_DELAY_TICKS, () -> {
            // 期间又传送 / 退出 / 被移除：这一发已不代表当前位置，丢掉，避免旧落点残留粒子
            if (teleporter.isRemoved() || teleporter.hasDisconnected()) {
                return;
            }
            if (teleporter.serverLevel() != destinationLevel) {
                return;
            }
            if (teleporter.position().distanceToSqr(destination) > 64.0D) {
                return;
            }
            // 只发落点这一半：对传送者本人来说，起点已经在视线之外，补发会浪费或误落在同维度旧位置
            sendToPlayer(teleporter, new StarTeleportEffectMessage(null, destination));
        }));
    }

    /**
     * 注册全部网络消息，由主类在公共初始化阶段调用。
     */
    public static void register() {
        // Forge 1.20.1 的 consumerMainThread 要求 (消息, 上下文) 两个参数，
        // 回调本身已经保证在客户端主线程执行
        CHANNEL.messageBuilder(SyncStarsMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncStarsMessage::encode)
                .decoder(SyncStarsMessage::new)
                .consumerMainThread((message, context) -> SyncStarsMessage.handle(message))
                .add();
        // 客户端 → 服务端：个人视图上的忽略 / 取消 / 从星空移除（只影响自己，不删全局记录）
        CHANNEL.messageBuilder(SetStarIgnoredMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetStarIgnoredMessage::encode)
                .decoder(SetStarIgnoredMessage::new)
                .consumerMainThread(SetStarIgnoredMessage::handle)
                .add();
        // 客户端 → 服务端的观星传送请求（目标星核坐标）
        CHANNEL.messageBuilder(StarTeleportMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StarTeleportMessage::encode)
                .decoder(StarTeleportMessage::new)
                .consumerMainThread(StarTeleportMessage::handle)
                .add();
        // 服务端 → 客户端：改名请求校验通过后，打开改名界面
        CHANNEL.messageBuilder(OpenStarRenameMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenStarRenameMessage::encode)
                .decoder(OpenStarRenameMessage::new)
                .consumerMainThread((message, context) -> OpenStarRenameMessage.handle(message))
                .add();
        // 客户端 → 服务端：提交新名字
        CHANNEL.messageBuilder(RenameStarMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RenameStarMessage::encode)
                .decoder(RenameStarMessage::new)
                .consumerMainThread(RenameStarMessage::handle)
                .add();
        // 客户端 → 服务端：请求打开改名界面（空手 + 蹲下 + 右键星核时发出）
        CHANNEL.messageBuilder(OpenStarRenameRequestMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(OpenStarRenameRequestMessage::encode)
                .decoder(OpenStarRenameRequestMessage::new)
                .consumerMainThread(OpenStarRenameRequestMessage::handle)
                .add();
        // 服务端 → 客户端：传送视觉通知（起点 + 落点坐标），粒子由客户端按本机配置自行生成
        CHANNEL.messageBuilder(StarTeleportEffectMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StarTeleportEffectMessage::encode)
                .decoder(StarTeleportEffectMessage::new)
                .consumerMainThread((message, context) -> StarTeleportEffectMessage.handle(message))
                .add();
        // 服务端 → 客户端：全部维度 ID 清单（配置界面的“维度星星颜色”据此列出所有维度）
        CHANNEL.messageBuilder(DimensionListMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DimensionListMessage::encode)
                .decoder(DimensionListMessage::new)
                .consumerMainThread((message, context) -> DimensionListMessage.handle(message))
                .add();
        // 客户端 → 服务端：请求记录（发现）一台非公有的星引
        CHANNEL.messageBuilder(DiscoverStarRequestMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(DiscoverStarRequestMessage::encode)
                .decoder(DiscoverStarRequestMessage::new)
                .consumerMainThread(DiscoverStarRequestMessage::handle)
                .add();
        // 服务端 → 客户端：打开占星仪搜索界面（等级 / 半径 / 目录 / 历史 / 任务摘要）
        CHANNEL.messageBuilder(OpenAstrolabeMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenAstrolabeMessage::encode)
                .decoder(OpenAstrolabeMessage::new)
                .consumerMainThread((message, context) -> OpenAstrolabeMessage.handle(message))
                .add();
        // 客户端 → 服务端：在占星仪上搜索某个结构集合
        CHANNEL.messageBuilder(AstrolabeSearchRequestMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AstrolabeSearchRequestMessage::encode)
                .decoder(AstrolabeSearchRequestMessage::new)
                .consumerMainThread(AstrolabeSearchRequestMessage::handle)
                .add();
        // 服务端 → 客户端：搜索进度与预计剩余时间
        CHANNEL.messageBuilder(AstrolabeProgressMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AstrolabeProgressMessage::encode)
                .decoder(AstrolabeProgressMessage::new)
                .consumerMainThread((message, context) -> AstrolabeProgressMessage.handle(message))
                .add();
        // 服务端 → 客户端：搜索最终结果（坐标 + 距离，不传送）
        CHANNEL.messageBuilder(AstrolabeSearchResultMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AstrolabeSearchResultMessage::encode)
                .decoder(AstrolabeSearchResultMessage::new)
                .consumerMainThread((message, context) -> AstrolabeSearchResultMessage.handle(message))
                .add();
        // 客户端 → 服务端：终止当前搜索（右下角按钮从“终止搜索”触发）
        CHANNEL.messageBuilder(AstrolabeCancelMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AstrolabeCancelMessage::encode)
                .decoder(AstrolabeCancelMessage::new)
                .consumerMainThread(AstrolabeCancelMessage::handle)
                .add();
        // 客户端 → 服务端：请求某目标的下一条历史记录（右栏“加载更早记录”）
        CHANNEL.messageBuilder(AstrolabeHistoryRequestMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AstrolabeHistoryRequestMessage::encode)
                .decoder(AstrolabeHistoryRequestMessage::new)
                .consumerMainThread(AstrolabeHistoryRequestMessage::handle)
                .add();
        // 服务端 → 客户端：一段按目标过滤的历史记录
        CHANNEL.messageBuilder(AstrolabeHistoryPageMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AstrolabeHistoryPageMessage::encode)
                .decoder(AstrolabeHistoryPageMessage::new)
                .consumerMainThread((message, context) -> AstrolabeHistoryPageMessage.handle(message))
                .add();
        // 客户端 → 服务端：把一条已发现坐标设为引路星（取代旧的“导出星图”）
        CHANNEL.messageBuilder(SetGuidingStarMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetGuidingStarMessage::encode)
                .decoder(SetGuidingStarMessage::new)
                .consumerMainThread(SetGuidingStarMessage::handle)
                .add();
        // 服务端 → 客户端：这位玩家当前的引路星（每人最多一颗，顶替后整份覆盖）
        CHANNEL.messageBuilder(SyncGuidingStarMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SyncGuidingStarMessage::encode)
                .decoder(SyncGuidingStarMessage::new)
                .consumerMainThread((message, context) -> SyncGuidingStarMessage.handle(message))
                .add();
        // 客户端 → 服务端：按下蹲键主动解除流星形态
        CHANNEL.messageBuilder(ReleaseMeteorFormMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ReleaseMeteorFormMessage::encode)
                .decoder(ReleaseMeteorFormMessage::new)
                .consumerMainThread(ReleaseMeteorFormMessage::handle)
                .add();
        // 服务端 → 客户端：星引建造预览（还差的部件位置 + 该放什么方块）
        CHANNEL.messageBuilder(StructurePreviewMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StructurePreviewMessage::encode)
                .decoder(StructurePreviewMessage::new)
                .consumerMainThread((message, context) -> StructurePreviewMessage.handle(message))
                .add();
        // 客户端 → 服务端：蹲下 + 滚轮切换建造预览的候选配方
        CHANNEL.messageBuilder(CycleStructurePreviewMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(CycleStructurePreviewMessage::encode)
                .decoder(CycleStructurePreviewMessage::new)
                .consumerMainThread(CycleStructurePreviewMessage::handle)
                .add();
        // 服务端 → 客户端：星引手记的规则快照（书里印的掉落率 / 半径 / 时长等权威数值）
        CHANNEL.messageBuilder(GuideRulesPayload.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GuideRulesPayload::encode)
                .decoder(GuideRulesPayload::new)
                .consumerMainThread((message, context) -> GuideRulesPayload.handle(message))
                .add();
        // 服务端 → 客户端：本次「重力絮乱」随机到的最终重力倍率（客户端本地补速度）
        CHANNEL.messageBuilder(GravityDisorderMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(GravityDisorderMessage::encode)
                .decoder(GravityDisorderMessage::new)
                .consumerMainThread((message, context) -> GravityDisorderMessage.handle(message))
                .add();
        // 客户端 → 服务端：抬头右键进入观星后补授「首次观星」进度（观星本身是纯客户端状态）
        CHANNEL.messageBuilder(StargazeEnterMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StargazeEnterMessage::encode)
                .decoder(StargazeEnterMessage::new)
                .consumerMainThread(StargazeEnterMessage::handle)
                .add();
        // 服务端 → 客户端：风味定义的展示数据（名字 / 图标 / 效果行），星核悬停框用
        CHANNEL.messageBuilder(FlavorDefinitionsMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(FlavorDefinitionsMessage::encode)
                .decoder(FlavorDefinitionsMessage::new)
                .consumerMainThread((message, context) -> FlavorDefinitionsMessage.handle(message))
                .add();
        // 服务端 → 客户端：打开星锚设置界面（坐标 / 每台启停 / 半径 / 服主总开关）
        CHANNEL.messageBuilder(OpenStarAnchorMessage.class, messageId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(OpenStarAnchorMessage::encode)
                .decoder(OpenStarAnchorMessage::new)
                .consumerMainThread((message, context) -> OpenStarAnchorMessage.handle(message))
                .add();
        // 客户端 → 服务端：保存这台星锚自己的启停与加载半径
        CHANNEL.messageBuilder(SetStarAnchorConfigMessage.class, messageId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetStarAnchorConfigMessage::encode)
                .decoder(SetStarAnchorConfigMessage::new)
                .consumerMainThread(SetStarAnchorConfigMessage::handle)
                .add();
    }

    /**
     * 把一条消息发给服务端（仅客户端调用）。
     *
     * @param message 待发送的消息
     * @param <MSG>   消息类型
     */
    public static <MSG> void sendToServer(MSG message) {
        CHANNEL.sendToServer(message);
    }

    /**
     * 把一条消息发给指定玩家（仅服务端调用）。
     *
     * @param player  目标玩家
     * @param message 待发送的消息
     * @param <MSG>   消息类型
     */
    public static <MSG> void sendToPlayer(ServerPlayer player, MSG message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    /**
     * 把**最新的规则快照**发给所有在线玩家。
     *
     * <p>配置加载 / 重载、配置界面保存后调用：手记与“空中挖掘”等客户端逻辑读的是服务端
     * 下发的 {@link GuideRulesPayload}，配置变化后不重发，客户端会继续用旧值（例如挖掘进度
     * 两端不一致，出现预测回弹）。没有运行中的服务端（纯客户端连远程服）时直接返回。</p>
     */
    public static void resendGuideRulesToAll() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        GuideRulesPayload payload = GuideRulesPayload.fromServer();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendToPlayer(player, payload);
        }
    }

    /**
     * 把星星变化广播给在线玩家（按各自可见性过滤）。
     *
     * <p>星引激活、消失、改名、切换公有私有、被记录时调用。**大服优化第 2 层**：
     * 这里不再“无脑全量重发”，而是先算每位玩家可见快照的指纹，只有内容真的变了的人
     * 才会收到 {@link SyncStarsMessage}——一台私有星被改名 / 激活 / 记录时，其余玩家零流量；
     * 公有星变化会让所有人的指纹都变，仍按全量下发。</p>
     *
     * <p>维度清单与引路星**不在这里重发**：它们与星星变化无关，只在登录 / 换维度 / 重生
     * （{@link #sendTo}）与设定引路星（{@link #sendGuidingStar}）时发送。</p>
     *
     * @param level 发生变化的服务端维度（只用于日志，数据本身是全局快照）
     */
    public static void sync(ServerLevel level) {
        List<ServerPlayer> players = level.getServer().getPlayerList().getPlayers();
        LOGGER.debug("[StarwardHearth] 星空变化广播：触发维度 {}，在线 {} 人（按指纹跳过未变化者）",
                level.dimension().location(), players.size());
        for (ServerPlayer player : players) {
            syncIfChanged(player);
        }
    }

    /**
     * 只在该玩家可见快照内容确实变化时下发。
     *
     * <p>指纹覆盖客户端真正会展示的字段（见 {@link StarRegistryData#visibleFingerprint}），
     * 与本次要发的快照一一对应，所以“指纹相同”就等于“客户端缓存不需要更新”。</p>
     *
     * @param player 目标玩家
     */
    private static void syncIfChanged(ServerPlayer player) {
        UUID playerId = player.getGameProfile().getId();
        String playerName = player.getGameProfile().getName();
        StarRegistryData data = StarRegistryData.get(player.serverLevel());
        long fingerprint = data.visibleFingerprint(playerId, playerName);
        Long last = LAST_SNAPSHOT_FINGERPRINT.get(playerId);
        if (last != null && last.longValue() == fingerprint) {
            // 该玩家可见的内容没变：跳过构建与序列化，这是大服里最省的一步
            return;
        }
        sendSnapshot(player, data, playerId, playerName, fingerprint);
    }

    /**
     * 构建并下发该玩家的整份可见星空快照，同时记下指纹。
     *
     * @param player       目标玩家
     * @param data         全局星引注册表
     * @param playerId     玩家 UUID
     * @param playerName   玩家名字
     * @param fingerprint  本次快照的指纹
     */
    private static void sendSnapshot(ServerPlayer player, StarRegistryData data, UUID playerId,
                                     String playerName, long fingerprint) {
        // 领域几何：把每颗**可见**星核的实际半径 / 垂直半高整理出来，随星空快照一起下发。
        // 客户端只拿它做“接近边界”的视觉提示——风味倍率在这里已经由 DomainGeometry 算进格数，
        // 客户端不需要、也拿不到那些数值；1 级星核与被单独关掉领域的星核不出现
        Map<UUID, DomainGeometry> bounds = new LinkedHashMap<>();
        // 领域挖掘速度：客户端的破坏进度要用（1.20.1 由客户端计算），
        // 这里给每颗星单星核合并后的倍率（已含等级乘方与各风味相乘），客户端只负责按位置相乘
        Map<UUID, Double> mineRates = new LinkedHashMap<>();
        // 领域边界颜色：带 color 的风味按等级加权混合（服务端算成一个 int，客户端只负责上色）
        Map<UUID, Integer> colors = new LinkedHashMap<>();
        for (ResourceLocation dimension : data.dimensions()) {
            for (StarEntry entry : data.visibleStarsIn(playerId, playerName, dimension)) {
                if (!data.isDomainActive(entry.id())) {
                    continue;
                }
                DomainGeometry geometry = DomainGeometry.of(entry.level(), entry.flavors());
                if (geometry.hasDomain()) {
                    bounds.put(entry.id(), geometry);
                    Double mineRate = DomainRules.of(entry).rates().mineSpeed();
                    if (mineRate != null && mineRate != 1.0D) {
                        mineRates.put(entry.id(), mineRate);
                    }
                    int color = blendedColorOf(entry);
                    if (color >= 0) {
                        colors.put(entry.id(), color);
                    }
                }
            }
        }
        SyncStarsMessage message = new SyncStarsMessage(
                data.snapshotVisible(playerId, playerName), bounds, mineRates, colors,
                data.ignoredIds(playerId));
        sendToPlayer(player, message);
        LAST_SNAPSHOT_FINGERPRINT.put(playerId, fingerprint);
        LOGGER.debug("[StarwardHearth] 向玩家 {} 同步星空：{} 个维度 / {} 颗星引（按可见性过滤，{} 个领域）",
                playerName, message.starsByDimension().size(), message.totalStars(), bounds.size());
    }

    /**
     * 一颗星核的领域边界颜色：把身上所有带 {@code color} 的风味按**等级**加权混合。
     *
     * <p><b>为什么不再「先到先得」</b>：取第一个颜色时，玩家只能操作栈顶（褪星露剥最后附加的），
     * 颜色却取栈底——想换色必须把整台星核清空再按目标顺序重贴。混合与顺序无关，
     * 附加 / 升级 / 剥掉任何一层都会立刻反映在颜色上，正好补上这个缺口。</p>
     *
     * <p>没写 {@code color} 的风味不参与（当作纯数值插件，不抢颜色）。
     * 协议仍然只有每颗星一个 {@code int}：混合在服务端做完，客户端行为零变化。</p>
     *
     * @param entry 星星档案
     * @return 0xRRGGBB；没有任何风味给颜色时返回 -1（客户端用默认暖金）
     */
    private static int blendedColorOf(StarEntry entry) {
        List<Integer> colors = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> applied : entry.flavors().entrySet()) {
            FlavorType flavor = FlavorRegistry.byId(applied.getKey());
            if (flavor != null && flavor.color() >= 0) {
                colors.add(flavor.color());
                weights.add(applied.getValue());
            }
        }
        return FlavorColors.blend(colors, weights);
    }

    /**
     * 把该玩家**可见**的星空数据单独发给他（整份快照 + 维度清单 + 引路星）。
     *
     * <p>用于登录、换维度、重生等“客户端刚进入一个世界”的时机。跨维度传送会触发
     * 原版的 {@code PlayerChangedDimensionEvent}，因此传送完成后这里会再下发一次，
     * 玩家在新维度里的星空与传送目标立即就是最新的。</p>
     *
     * <p>只下发该玩家可见的星星（公有 + 自己的 + 已记录的），私有且未记录的星星不会泄露。</p>
     *
     * @param player 目标玩家
     */
    public static void sendTo(ServerPlayer player) {
        UUID playerId = player.getGameProfile().getId();
        String playerName = player.getGameProfile().getName();
        StarRegistryData data = StarRegistryData.get(player.serverLevel());
        // 整份快照：登录 / 换维度时客户端缓存可能为空或已过期，必须无条件下发并刷新指纹
        sendSnapshot(player, data, playerId, playerName,
                data.visibleFingerprint(playerId, playerName));
        // 紧接着把“服务端一共有哪些维度”也告诉客户端：1.20.1 不同步维度注册表，
        // 客户端光靠本地世界列表是列不全的（尤其是其它模组加入的维度）
        sendToPlayer(player, createDimensionListMessage(player.serverLevel()));
        // 引路星单独一条包：它不是星核，不进星引快照（那份快照还带着可见性过滤等语义）
        sendToPlayer(player, createGuidingStarMessage(player));
        // 星引手记的规则快照：手记是纯客户端界面，书里印的掉落率 / 半径 / 时长必须是
        // 服务端的权威值。跟着登录 / 换维度 / 重生一起发一次，不随世界变化重发
        sendToPlayer(player, GuideRulesPayload.fromServer());
        // 风味定义：数据包里的风味 JSON 客户端读不到，悬停框要显示效果名与极性，
        // 因此登录 / 换维度 / 重生时整份下发一次（/reload 后另有 OnDatapackSyncEvent 补发）
        sendToPlayer(player, FlavorDefinitionsMessage.fromServer());
    }

    /**
     * 忘掉一位玩家的快照指纹（退出时调用）。
     *
     * <p>玩家 UUID 不会复用，留着只会让静态 Map 随历史玩家数增长；而重新登录时
     * {@link #sendTo} 无论如何都会整份下发并写回新指纹。</p>
     *
     * @param playerId 玩家 UUID
     */
    public static void forgetPlayer(UUID playerId) {
        LAST_SNAPSHOT_FINGERPRINT.remove(playerId);
    }

    /**
     * 清空所有快照指纹（服务器停止时调用）。
     *
     * <p>单人游戏退回标题再进另一个世界时，旧世界的内容不应被当成本世界已同步过的状态。</p>
     */
    public static void clearFingerprints() {
        LAST_SNAPSHOT_FINGERPRINT.clear();
    }

    /**
     * 单独把这位玩家的引路星发给他（生成 / 顶替引路星后调用）。
     *
     * @param player 目标玩家
     */
    public static void sendGuidingStar(ServerPlayer player) {
        sendToPlayer(player, createGuidingStarMessage(player));
    }

    /**
     * 构造这位玩家当前的引路星同步包（没有引路星时发空包，客户端据此清空缓存）。
     *
     * @param player 目标玩家
     * @return 同步消息
     */
    private static SyncGuidingStarMessage createGuidingStarMessage(ServerPlayer player) {
        GuidingStarEntry entry = GuidingStarData.get(player.serverLevel())
                .get(player.getGameProfile().getId());
        if (entry == null) {
            return new SyncGuidingStarMessage();
        }
        return new SyncGuidingStarMessage(entry.id(), entry.dimension(), entry.pos(),
                entry.kind(), entry.targetId(), entry.mode());
    }

    /**
     * 构造“全部维度 ID”清单消息（取自服务端的维度注册表）。
     *
     * <p>配置界面的“维度星星颜色”要靠它才能列出**所有**维度——包括玩家自己还没去过的、
     * 以及以后其它模组加入的维度。1.20.1 的注册表同步不含 {@code Registries.LEVEL_STEM}，
     * 客户端本地压根没有一个“全维度列表”可用。</p>
     *
     * @param level 任意服务端维度（用它拿服务器实例与注册表访问器）
     * @return 维度清单消息
     */
    private static DimensionListMessage createDimensionListMessage(ServerLevel level) {
        List<ResourceLocation> dimensions = new ArrayList<>();
        // 1.20.1 的 Registry#keySet() 返回 ResourceKey，取 ID 的方法名在本版本里不是 location()，
        // 所以改走“值 → getKey(值)”这条只依赖 Registry#getKey(Object) 的稳定路子
        Registry<LevelStem> stems = level.getServer().registryAccess().registryOrThrow(Registries.LEVEL_STEM);
        for (LevelStem stem : stems)
        {
            ResourceLocation id = stems.getKey(stem);
            if (id != null)
            {
                dimensions.add(id);
            }
        }
        return new DimensionListMessage(dimensions);
    }

    /**
     * 把一次传送的视觉通知广播给“看得见的人”。
     *
     * <p>服务端在这里只负责“把坐标搬过去”，不生成任何粒子、也不读粒子数量配置：
     * 收包之后由各客户端 {@code client/StarTeleportEffect} 按自己那份配置决定画不画、画多少颗，
     * 因此同一个服务器上的玩家可以各看各的效果。</p>
     *
     * <p><b>跨维度时分成两份发</b>：起点只在出发维度里存在、落点只在到达维度里存在，
     * 把另一边的坐标发给一个永远看不到它的客户端毫无意义（而且会让人误以为要画）。
     * 因此：</p>
     * <ul>
     *     <li>同维度：一条包带「起点 + 落点」，发给该维度的玩家（与原来完全一致）；</li>
     *     <li>跨维度：出发维度的人只收到「起点」，到达维度的人只收到「落点」；
     *         传送者本人此刻已经在到达维度，因此他一定收得到落点那一份。</li>
     * </ul>
     *
     * <p><b>传送者本人的落点粒子延后几刻发</b>：同一刻立刻发会撞上客户端还没切完维度 /
     * 还没收到目的地区块的窗口（跨维度切换会清空粒子引擎、远距离目的地区块尚未下发），
     * 主视角看不到粒子。其他玩家仍即时收到（见 {@link #scheduleSelfArrivalEffect}）。</p>
     *
     * @param teleporter       传送者本人
     * @param originLevel      出发维度
     * @param origin           出发位置（玩家脚部坐标）
     * @param destinationLevel 到达维度
     * @param destination      落点位置（玩家脚部坐标）
     * @return 收到通知的玩家数（同一维度只算一次），便于日志排查
     */
    public static int broadcastTeleportEffect(ServerPlayer teleporter, ServerLevel originLevel, Vec3 origin,
                                              ServerLevel destinationLevel, Vec3 destination) {
        if (originLevel == destinationLevel) {
            StarTeleportEffectMessage message = new StarTeleportEffectMessage(origin, destination);
            for (ServerPlayer player : originLevel.players()) {
                if (player == teleporter) {
                    continue;
                }
                sendToPlayer(player, message);
            }
            scheduleSelfArrivalEffect(teleporter, destinationLevel, destination);
            return originLevel.players().size();
        }
        int sent = 1;
        StarTeleportEffectMessage departure = new StarTeleportEffectMessage(origin, null);
        for (ServerPlayer player : originLevel.players()) {
            if (player == teleporter) {
                continue;
            }
            sendToPlayer(player, departure);
            sent++;
        }
        StarTeleportEffectMessage arrival = new StarTeleportEffectMessage(null, destination);
        for (ServerPlayer player : destinationLevel.players()) {
            if (player == teleporter) {
                continue;
            }
            sendToPlayer(player, arrival);
            sent++;
        }
        scheduleSelfArrivalEffect(teleporter, destinationLevel, destination);
        return sent;
    }
}
