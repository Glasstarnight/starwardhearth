package com.glasstarnight.starwardhearth.multiblock;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 服务端「星引建造预览」的唯一入口。
 *
 * <p>触发方式是<b>手持星引之钥 + 蹲下 + 右键未激活星核</b>，再次同样操作即**关闭**
 * （明确的退出方式；星核被砸 / 拆掉时也会自动清掉）。打开后**蹲下 + 滚轮**在候选配方之间
 * 快速切换——切换时<b>不必再把准星对准星核</b>，玩家可以一边摆方块一边翻配方（锚点由客户端
 * 从预览缓存里带上来，服务端仍按会话锚点复核）。所有数据都从 {@link StructureRecipeLoader}
 * 的配方现算，因此整合包怎么改结构，预览就怎么变——不会出现“文案写着默认祭坛、整合包里
 * 根本没有”的误导。</p>
 *
 * <p><b>切换蓝图</b>：第一次打开给“最像玩家正在搭的那份”（规则见
 * {@link MultiblockValidator#findPreviews}）；滚轮按排序上 / 下翻，到头回卷。序号 / 等级 /
 * 进度随包下发，客户端的材料 HUD 常驻显示「3/5 · 1 级星引 · 还差 8 格」——**完成度是按候选算的，
 * 搭好 1 级不代表 3 级也完成**，所以任何一份完成都不会挡住预览。</p>
 *
 * <p><b>会自己跟着世界变</b>：{@link #onServerTick} 每 20 tick 按玩家错开给还在 32 格内的
 * 会话各自重算一次——玩家摆上 / 拆下一件，线框与 HUD 的还差格数都会跟着变（原来只有重新
 * 打开或切换时才重算）。重算后内容没变的会话不再整包重发，只在半个存活时长到达时重发
 * 一次作为续期。顺带把「人走远 / 换维度 / 星核被拆或已激活 / 过期」的会话清掉并给客户端
 * 发清除包。</p>
 *
 * <p><b>入口校验</b>：{@link #show} 与 {@link #cycle} 在建立 / 切换会话前都确认目标仍是同维度、
 * 32 格内的未激活星核——{@code CycleStructurePreviewMessage} 的坐标来自客户端，不能信任。
 * 服务端停止时由 {@link #reset} 清掉全部会话与节流状态，避免单机存档切换时把旧世界的
 * tick / 会话带进新世界。</p>
 *
 * <p><b>节流</b>：打开预览 1 秒最多一次；切换只限 4 tick（0.2 秒）——切换是玩家的主动输入，
 * 不该被 1 秒卡住。包本身默认祭坛约 1~2 KB（每格带 1~8 个候选方块）；内容没变时不重发，
 * 只有变化或半个存活时长到期才发一次整包。</p>
 *
 * <p><b>上限</b>：一次最多发 {@link #MAX_ENTRIES} 个缺失部件。整合包塞进一份上千件的
 * 巨型结构时，预览退化成“线框只画一部分 + HUD 报真实件数”，不把包撑大。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructurePreviewService {

    /** 新建一次预览的最短间隔（tick，1 秒）。 */
    private static final int COOLDOWN_TICKS = 20;

    /** 切换下一份候选的最短间隔（tick，0.2 秒），防止连点把顺序转飞。 */
    private static final int SWITCH_COOLDOWN_TICKS = 4;

    /** 定期重算已打开的预览的间隔（tick，1 秒）。 */
    private static final int REFRESH_INTERVAL_TICKS = 20;

    /** 玩家离星核超过这个距离就把预览丢掉（格），与客户端的 MAX_DISTANCE 一致。 */
    private static final double MAX_DISTANCE = 32.0D;

    /** 单次最多下发的缺失部件数。 */
    private static final int MAX_ENTRIES = StructurePreviewMessage.MAX_ENTRIES;

    /** 每个玩家上次新建预览的游戏时间（节流用）。 */
    private static final Map<UUID, Long> LAST_SHOWN = new HashMap<>();

    /** 每个玩家当前正在浏览的预览会话（决定“再点一下切到哪份”）。 */
    private static final Map<UUID, PreviewSession> SESSIONS = new HashMap<>();

    /**
     * 已经播过「预览操作说明」的玩家（按登录会话）。
     *
     * <p>每个世界会话只提示一次：第一次打开预览时播，之后反复开关 / 切换配方都不再刷聊天框。
     * 玩家退出（{@link #forgetPlayer}）与服务器停止（{@link #reset}）时清理，
     * 所以重新进入世界会再提示一次；换维度 / 重生不清理、不重发。</p>
     */
    private static final Set<UUID> HINT_SHOWN = new HashSet<>();

    /** 工具类，禁止实例化。 */
    private StructurePreviewService() {
    }

    /**
     * 一次预览会话：锚点 + 候选配方顺序 + 当前序号。
     *
     * <p>候选顺序在会话建立时固定（按“最像”排序），之后玩家摆上方块也不会重排——
     * 否则玩家刚摆一件，下一份就换人了，切换顺序会变得不可预期。</p>
     */
    private static final class PreviewSession {

        /** 会话锚点（星核坐标）；换一台星核就重建会话。 */
        private final BlockPos corePos;

        /** 会话所在维度；玩家换维度 / 世界卸载时整份作废。 */
        private final ResourceKey<Level> dimension;

        /** 候选配方（已按“最像”排序，且只保留有可画缺失件的）。 */
        private final List<StructureRecipe> recipes;

        /** 当前显示第几份（0 起）。 */
        private int index;

        /** 会话过期时刻（tick）。 */
        private long expireTick;

        /** 上次展示时刻（tick），用于切换节流。 */
        private long lastShowTick;

        /** 下一次定期重算的 tick（按玩家错开，避免所有会话挤在同一 tick 一起算）。 */
        private long nextRefreshTick;

        /** 上次真正下发预览包的 tick（用于半个存活时长的续期）。 */
        private long lastSentTick;

        /** 上次下发内容的指纹（锚点 + 头 + 条目）；相同就不必整包重发。 */
        private int lastSignature;

        /** 是否已经发过至少一次（未发过时指纹 0 不能当作“没变化”）。 */
        private boolean hasSent;

        private PreviewSession(BlockPos corePos, ResourceKey<Level> dimension,
                               List<StructureRecipe> recipes, long now, int refreshOffset) {
            this.corePos = corePos;
            this.dimension = dimension;
            this.recipes = recipes;
            this.index = 0;
            this.expireTick = now + durationTicks();
            this.lastShowTick = now;
            this.nextRefreshTick = now + refreshOffset;
            this.lastSentTick = now;
        }
    }

    /**
     * 预览会话的存活时长（tick）。
     *
     * <p>配置项是秒（默认 180）。人在 32 格内时每一秒都会被重算续期，所以这个值实际决定的是
     * 「人离开之后多久才彻底作废」。用 {@code int} 而不是 {@code long}：配置上限 3600 秒 × 20
     * = 72000，离 int 上限很远，而网络包里的时长字段本来就是 int。</p>
     *
     * @return 存活 tick 数（下限 1 秒）
     */
    private static int durationTicks() {
        return Math.max(20, Config.previewDurationSeconds * 20);
    }

    /**
     * 蹲下右键星核：没有预览就打开，已有预览就关闭（开关）。
     *
     * <p>做成开关是为了给玩家一个**明确的退出方式**——否则只能等过期或走远。
     * 打开成功与关闭都给一句动作栏反馈（HUD 在为星核悬停框让位时，这是「已开启」的唯一信号）；
     * <b>第一次</b>打开时还会在聊天框留一句操作说明（每个世界会话一次，见 {@link #HINT_SHOWN}），
     * 之后反复开关不再刷屏。</p>
     *
     * @param player 触发预览的玩家
     * @param level  星核所在世界
     * @param pos    星核坐标
     */
    public static void show(ServerPlayer player, Level level, BlockPos pos) {
        long now = level.getGameTime();
        UUID playerId = player.getUUID();

        // 同一台星核、会话未过期 → 再点一次就是“退出预览”
        PreviewSession session = SESSIONS.get(playerId);
        if (session != null && session.corePos.equals(pos)
                && session.dimension.equals(level.dimension()) && now < session.expireTick) {
            SESSIONS.remove(playerId);
            ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.preview.closed"), true);
            return;
        }

        // 目标必须是同维度、32 格内、尚未激活的星核。滚轮包的坐标来自客户端，
        // show 又是它没有会话时的兜底入口——必须在这里复核，不能只信调用方。
        if (!isValidTarget(player, level, pos)) {
            return;
        }

        // 打开：1 秒节流，避免连点每次都重算全部配方
        Long last = LAST_SHOWN.get(playerId);
        if (last != null && now - last < COOLDOWN_TICKS) {
            return;
        }
        LAST_SHOWN.put(playerId, now);

        if (StructureRecipeLoader.recipes().isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.preview.none"), true);
            return;
        }

        List<StructureRecipe> candidates = buildCandidates(level, pos);
        if (candidates.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.preview.unresolved"), true);
            return;
        }
        session = new PreviewSession(pos, level.dimension(), candidates, now,
                Math.floorMod(playerId.hashCode(), REFRESH_INTERVAL_TICKS));
        SESSIONS.put(playerId, session);

        // 操作说明（怎么开关、怎么用钥匙看方块、怎么滚轮切配方）每个世界会话只播一次：
        // 第一次打开预览时播，之后反复开关 / 切换配方都不再刷聊天框。
        // 玩家退出 / 服务器停止时清标记（见 forgetPlayer / reset），重新进世界会再提示一次。
        if (HINT_SHOWN.add(playerId)) {
            player.displayClientMessage(
                    Component.translatable("message.starwardhearth.preview.hint"), false);
        }
        if (!render(player, level, pos, session, true, false)) {
            // 连一个可下发条目都构建不出来：明确结束会话并撤掉客户端线框，
            // 不让客户端拿着上一份预览数据继续画。
            SESSIONS.remove(playerId);
            ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
            return;
        }
        // 打开成功给动作栏反馈：星核悬停框会把材料 HUD 挤掉，玩家光看画面不一定知道
        // 预览已经开了；与关闭时的「已关闭建造预览」对称。切换配方不重复播这条。
        player.displayClientMessage(
                Component.translatable("message.starwardhearth.preview.opened"), true);
    }

    /**
     * 切换建造预览的候选配方（蹲下 + 滚轮）。
     *
     * <p>没有会话时滚轮先当成“打开预览”，方向忽略；已有会话则把序号 +1 / -1，到头回卷。
     * 客户端在预览有效时会把<b>预览锚点</b>（而不是准星目标）带上来，因此玩家低头摆砖时
     * 也能正常翻配方；服务端这里仍以会话锚点为准，目标换了一台星核就重开会话。</p>
     *
     * @param player    触发玩家
     * @param level     星核所在世界
     * @param pos       星核坐标
     * @param direction 切换方向（+1 下一份，-1 上一份）
     */
    public static void cycle(ServerPlayer player, Level level, BlockPos pos, int direction) {
        long now = level.getGameTime();
        // 滚轮包里的坐标来自客户端：目标被拆 / 被激活 / 玩家走远后，既不能继续切，
        // 也不能把旧会话留着——明确撤掉客户端的线框
        if (!isValidTarget(player, level, pos)) {
            SESSIONS.remove(player.getUUID());
            ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
            return;
        }
        PreviewSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.corePos.equals(pos)
                || !session.dimension.equals(level.dimension()) || now >= session.expireTick) {
            show(player, level, pos);
            return;
        }
        if (now - session.lastShowTick < SWITCH_COOLDOWN_TICKS) {
            return;
        }
        session.index = Math.floorMod(session.index + direction, session.recipes.size());
        // 切换节流只在这里更新：定期重算（onServerTick）不能动 lastShowTick，
        // 否则每秒一次的重算会把玩家滚轮打成「永远在冷却」
        session.lastShowTick = now;
        if (!render(player, level, pos, session, true, false)) {
            SESSIONS.remove(player.getUUID());
            ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
        }
    }

    /**
     * 把会话当前这一份按当前世界状态重算并下发。
     *
     * <p>“这一份已完成”不再被当成整台结构已完成：只清掉线框并显示完成标记，会话保留，
     * 玩家还能滚轮去看别的候选——毕竟搭好 1 级不等于搭好 3 级。</p>
     *
     * @param player  触发玩家
     * @param level   星核所在世界
     * @param pos     星核坐标
     * @param session 会话
     * @param notify   是否允许发「配方解析失败」的动作栏提示（定期重算传 {@code false}，
     *                 否则一份坏配方会每秒刷一条）
     * @param periodic 是否是定期重算（内容没变时省掉整包重发，只在续期时发送）
     * @return {@code true} 会话可以保留；{@code false} 表示这一份连可下发条目都构建不出来，
     *         调用方需要删掉会话并给客户端发清除包
     */
    private static boolean render(ServerPlayer player, Level level, BlockPos pos, PreviewSession session,
                                  boolean notify, boolean periodic) {
        long now = level.getGameTime();
        session.expireTick = now + durationTicks();

        MultiblockValidator.PreviewMatch preview = MultiblockValidator.previewOf(
                session.recipes.get(session.index), level, pos, preferredTransform(player));

        // 这一份候选的“身份 + 进度”摘要：序号 / 候选总数 / 等级 / 已就位件数 / 配方总件数。
        // 后两个是**精确值**（按整份配方算，不受下面 128 条截断影响），客户端据此画进度条；
        // 最后一个布尔由服务端判定「是否截断」——客户端拿收到的条数去猜会把它认成截断
        // （客户端会跳过自己认不出的方块，条数天生偏少）
        StructurePreviewMessage.Header header = new StructurePreviewMessage.Header(
                session.index + 1, session.recipes.size(), preview.recipe().level(),
                preview.matched(), preview.total(),
                preview.total() - preview.matched() > MAX_ENTRIES);

        // 这一份已经搭好了：清掉线框但保留会话（滚轮还能看别的），「已完成」交给材料 HUD
        // 常驻显示——动作栏那条一闪即过，看不看得清全凭手气。
        // 注意发的是**空条目包**（clear=false + 真实锚点 + 时长），不是清除包：客户端据此
        // 保留“会话开着”的状态，滚轮切换才不会在滚到已完成配方时突然变回切物品栏。
        if (preview.matched() >= preview.total()) {
            return sendUnlessUnchanged(player, session,
                    new StructurePreviewMessage(pos, List.of(), durationTicks(), header), now, periodic);
        }

        List<StructurePreviewMessage.Entry> entries = buildEntries(preview);
        if (entries.isEmpty()) {
            // 配方一个可画的缺失件都解析不出来：这是「配置坏了」而不是状态提示，仍留在动作栏。
            // 定期重算不发提示，否则一份坏配方会每秒刷一条
            if (notify) {
                player.displayClientMessage(
                        Component.translatable("message.starwardhearth.preview.unresolved"), true);
            }
            return false;
        }
        // 序号 / 等级 / 进度随包下发，材料 HUD 常驻显示「3/5 · 1 级星引 · 还差 8 格」+ 进度条，
        // 因此 preview.shown 不再发动作栏消息（每次切换都闪一条，玩家根本没空看）。
        return sendUnlessUnchanged(player, session,
                new StructurePreviewMessage(pos, entries, durationTicks(), header), now, periodic);
    }

    /**
     * 下发一份预览包；周期重算时若内容指纹没变就跳过整包。
     *
     * <p><b>为什么还要按期重发一次</b>：客户端的过期判定基于最后一次收到的
     * {@code durationTicks}。只跳过不发会让一直在旁边搭的玩家在默认 180 秒后突然丢线框，
     * 与「人在 32 格内预览就一直有效」的语义冲突。因此取存活时长的半个周期作为最迟重发点：
     * 内容变了立刻发，内容没变最多半小时（默认 90 秒）发一次纯续期。</p>
     *
     * @param player   接收玩家
     * @param session  会话
     * @param message  要发送的包（内容已算好）
     * @param now      当前 gameTime
     * @param periodic 是否是定期重算（{@code false} 是玩家主动开/切，无条件发送）
     * @return 恒为 {@code true}，供渲染路径统一返回
     */
    private static boolean sendUnlessUnchanged(ServerPlayer player, PreviewSession session,
                                               StructurePreviewMessage message, long now, boolean periodic) {
        int signature = Objects.hash(message.corePos(), message.header(), message.entries());
        boolean changed = !session.hasSent || signature != session.lastSignature;
        boolean renewDue = now - session.lastSentTick
                >= Math.max(REFRESH_INTERVAL_TICKS, durationTicks() / 2);
        if (periodic && !changed && !renewDue) {
            return true;
        }
        ModNetwork.sendToPlayer(player, message);
        session.lastSignature = signature;
        session.lastSentTick = now;
        session.hasSent = true;
        return true;
    }

    /**
     * 定期重算已经打开的预览（每会话 20 tick 一次，按玩家错开）。
     *
     * <p>预览是“施工图”，玩家每摆上一件，线框与 HUD 的还差格数都该跟着变；原来只有
     * 重新打开 / 切换配方时才会重算，于是摆完还得再操作一次才看得见进度。这里每 20 tick
     * 对到点的会话重算一次（每次只算一份配方的 8 个朝向、上限 128 件，开销可以忽略），
     * 顺带完成三件事：续期（人在旁边就一直有效）、清理（走远 / 换维度 / 星核没了或被激活 /
     * 过期 → 发清除包），以及让「已完成」判定跟着世界状态走。</p>
     *
     * <p><b>按会话错开而不是全服一个节拍</b>：每个会话带着自己的下次重算 tick，
     * 初始偏移由玩家 UUID 决定。多人同时看不同结构时不会在同一 tick 挤在一起重算；
     * 也不再有「全服一个 lastRefreshTick 跨存档残留」的问题。</p>
     *
     * <p><b>注意不要在这里动 {@code lastShowTick}</b>：那是滚轮切换的节流基准，每秒重算会把
     * 玩家的切换打成「永远在冷却」。</p>
     *
     * @param event 服务端 tick 事件
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        // 与 show / cycle / render 用同一个时间基准（各维度共享主世界的 gameTime），
        // 不能拿 server.getTickCount() 比 —— 两个计数器的起点不同，过期判断会立刻出错
        long now = server.overworld().getGameTime();
        List<UUID> stale = new ArrayList<>();
        for (Map.Entry<UUID, PreviewSession> entry : SESSIONS.entrySet()) {
            PreviewSession session = entry.getValue();
            if (now < session.nextRefreshTick) {
                continue;
            }
            // 到点先排下一次：无论这一轮清掉还是保留，下一轮的起点都已定好
            session.nextRefreshTick = now + REFRESH_INTERVAL_TICKS;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                stale.add(entry.getKey());
                continue;
            }
            ServerLevel level = server.getLevel(session.dimension);
            BlockState coreState = level == null ? null : level.getBlockState(session.corePos);
            // 走远 / 换维度 / 过期 / 星核已被拆或已激活：会话作废，并把客户端的线框一起撤掉。
            // 已激活必须单独判：别的玩家可能还对着这台星核开着预览，激活后线框不该继续显示。
            if (level == null || player.level() != level || now >= session.expireTick
                    || player.distanceToSqr(Vec3.atCenterOf(session.corePos)) > MAX_DISTANCE * MAX_DISTANCE
                    || coreState == null || !coreState.is(ModBlocks.STAR_CORE.get())
                    || coreState.getValue(StarCoreBlock.ACTIVATED)) {
                stale.add(entry.getKey());
                continue;
            }
            if (!render(player, level, session.corePos, session, false, true)) {
                stale.add(entry.getKey());
            }
        }
        for (UUID playerId : stale) {
            SESSIONS.remove(playerId);
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
            }
        }
    }

    /**
     * 立刻清掉这位玩家客户端上的预览（激活成功、结构被拆等场合）。
     *
     * @param player 目标玩家
     */
    public static void clear(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
        ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
    }

    /**
     * 这位玩家当前是否有一个仍被服务端保留的预览会话。
     *
     * <p>只读查询，供 {@code MultiblockGameTest} 断言入口校验是否真的拒绝了请求、
     * {@link #cycle} 遇到非法目标时是否撤掉了旧会话；不改变任何状态与发包。</p>
     *
     * @param playerId 玩家 UUID
     * @return 有会话返回 {@code true}
     */
    public static boolean hasSession(UUID playerId) {
        return SESSIONS.containsKey(playerId);
    }

    /**
     * 玩家退出时清掉他的显示节流时间戳与「操作说明已播」标记，让下次进入世界能重新提示一次。
     *
     * <p>{@code LAST_SHOWN} 只按玩家 UUID 记，退出不清会随历史玩家数在长服里一直增长；
     * 他的会话也一并删掉（服务端定期清理本来就是兜底，这里能更快回收）。</p>
     *
     * @param playerId 退出玩家的 UUID
     */
    public static void forgetPlayer(UUID playerId) {
        LAST_SHOWN.remove(playerId);
        HINT_SHOWN.remove(playerId);
        SESSIONS.remove(playerId);
    }

    /**
     * 服务器停止时清空全部预览状态：会话、显示节流、「操作说明已播」标记。
     *
     * <p>这些字段都是静态的，单机“退回标题 → 再进世界”会跨服务器实例保留。会话里带着
     * 旧世界的坐标与 tick；清理后新世界第一次打开预览会重新建立，操作提示也会重新播一次。</p>
     */
    public static void reset() {
        SESSIONS.clear();
        LAST_SHOWN.clear();
        HINT_SHOWN.clear();
    }

    /**
     * 星核被破坏 / 拆除 / 激活时，立刻清掉所有玩家在这台星核上的预览。
     *
     * <p>客户端每帧也会校验“星核还在不在”，但那要等渲染时才生效；服务端这一刀更及时，
     * 也顺手把会话删掉，避免玩家再滚轮时拿到一份目标已经不存在的预览。
     * <b>必须按维度匹配</b>：同一个坐标在不同维度可以是两台不同的星核，只比坐标会把
     * 另一个维度里正在看预览的玩家一起踢掉。</p>
     *
     * @param level 发生破坏的世界
     * @param pos   被破坏的星核坐标
     */
    public static void clearAt(Level level, BlockPos pos) {
        if (level.isClientSide || !(level instanceof ServerLevel serverLevel)) {
            return;
        }
        List<UUID> affected = new ArrayList<>();
        for (Map.Entry<UUID, PreviewSession> entry : SESSIONS.entrySet()) {
            if (entry.getValue().corePos.equals(pos)
                    && entry.getValue().dimension.equals(serverLevel.dimension())) {
                affected.add(entry.getKey());
            }
        }
        for (UUID playerId : affected) {
            SESSIONS.remove(playerId);
            ServerPlayer player = serverLevel.getServer().getPlayerList().getPlayer(playerId);
            if (player != null) {
                ModNetwork.sendToPlayer(player, new StructurePreviewMessage());
            }
        }
    }

    /**
     * 判断一次预览请求是否指向合法目标：同维度、32 格内、尚未激活的星核。
     *
     * <p>统一收在入口：{@link #show} 既可能由玩家右键星核进入，也可能由滚轮包
     * （客户端给的坐标）兜底进入，不能依赖调用方已经验过。</p>
     *
     * <p><b>为什么是 public</b>：{@code MultiblockGameTest} 直接对这一判定逐条断言
     * （非星核 / 已激活 / 越界 / 跨维度），不必从假连接里反解是否真的建了会话。
     * 生产代码只应通过 {@link #show} / {@link #cycle} 调用它。</p>
     *
     * @param player 请求预览的玩家
     * @param level  请求方声称的维度
     * @param pos    目标坐标
     * @return 合法返回 {@code true}
     */
    public static boolean isValidTarget(ServerPlayer player, Level level, BlockPos pos) {
        if (level.isClientSide || player.level() != level) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.is(ModBlocks.STAR_CORE.get())
                || state.getValue(StarCoreBlock.ACTIVATED)) {
            return false;
        }
        return player.distanceToSqr(Vec3.atCenterOf(pos)) <= MAX_DISTANCE * MAX_DISTANCE;
    }

    /**
     * 把玩家面朝的朝向折算成预览候选的变换索引，让非对称配方默认正对玩家。
     *
     * <p>{@link StructureRecipe#TRANSFORMS} 的前四项是绕 Y 轴的 0° / 90° / 180° / 270°
     * 旋转（0° 的「结构正面」取北方），所以北 / 东 / 南 / 西依次对应 0 / 1 / 2 / 3。
     * 它只在「已就位件数」打平时优先，不改变谁更匹配。</p>
     *
     * @param player 玩家
     * @return 变换索引（0~3）；朝向无法对应时返回 -1
     */
    private static int preferredTransform(ServerPlayer player) {
        return switch (player.getDirection()) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> -1;
        };
    }

    /**
     * 建立候选配方列表：按“最像”排序，并去掉“没有任何可画缺失件”的配方。
     *
     * <p>去掉这类配方是为了切换体验：空标签 / 未知方块 ID 的配方画不出东西，
     * 留在候选里只会让玩家切到一份空白。全都被去掉时由调用方报 `unresolved`。</p>
     *
     * @param level 星核所在世界
     * @param pos   星核坐标
     * @return 候选配方（只读）
     */
    private static List<StructureRecipe> buildCandidates(Level level, BlockPos pos) {
        List<StructureRecipe> candidates = new ArrayList<>();
        for (MultiblockValidator.PreviewMatch match : MultiblockValidator.findPreviews(level, pos)) {
            // 已完成的配方保留——玩家可能想滚过去确认“这个我搭好了”，不能因为完成就被踢出候选；
            // 只有“既没完成、又画不出任何缺失件”的配方（空标签 / 未知方块 ID）才过滤
            boolean complete = match.matched() >= match.total();
            if (complete || !match.missing().isEmpty()) {
                candidates.add(match.recipe());
            }
        }
        return List.copyOf(candidates);
    }

    /**
     * 把预览结果转成网络包里的条目（跳过没有注册 ID 的方块，并限制总条数）。
     *
     * @param preview 预览结果
     * @return 可下发的条目（每格带 1~8 个候选方块 ID + 可选标签 ID）
     */
    private static List<StructurePreviewMessage.Entry> buildEntries(MultiblockValidator.PreviewMatch preview) {
        List<StructurePreviewMessage.Entry> entries = new ArrayList<>(preview.missing().size());
        for (MultiblockValidator.PreviewPart part : preview.missing()) {
            List<Block> candidates = part.candidates();
            List<ResourceLocation> blockIds = new ArrayList<>(candidates.size());
            for (Block candidate : candidates) {
                ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(candidate);
                // 方块没有注册 ID（理论上不会发生）时跳过；客户端拿到也没法还原
                if (blockId != null) {
                    blockIds.add(blockId);
                }
            }
            if (blockIds.isEmpty()) {
                continue;
            }
            // 标签本身也要下发：HUD 显示「任意台阶」靠它，客户端从候选里反推不出来
            ResourceLocation tagId = part.tag() == null ? null : part.tag().location();
            entries.add(new StructurePreviewMessage.Entry(part.offset(), blockIds, tagId));
            if (entries.size() >= MAX_ENTRIES) {
                break;
            }
        }
        return entries;
    }
}
