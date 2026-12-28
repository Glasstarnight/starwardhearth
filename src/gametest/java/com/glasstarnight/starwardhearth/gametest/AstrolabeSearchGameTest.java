package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.flavor.StarStats;
import com.glasstarnight.starwardhearth.network.AstrolabeProgressMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryPageMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import com.glasstarnight.starwardhearth.search.AstrolabeSearchService;
import com.glasstarnight.starwardhearth.search.BiomeCatalog;
import com.glasstarnight.starwardhearth.search.SearchBudget;
import com.glasstarnight.starwardhearth.api.SearchDepth;
import com.glasstarnight.starwardhearth.search.SearchGrid;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.search.SearchReplies;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.star.GuidingStarData;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.star.StarDiscoveryData;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 占星仪搜索服务端的 GameTest：打开界面 / 开始搜索 / 终止 / 设为引路星这几条对外链路。
 *
 * <p><b>为什么必须用 GameTest</b>：{@code SearchGate} 的纯逻辑断言已经锁住校验顺序、
 * 拒绝原因与状态码映射，但「检查链通过后有没有真的建任务、扣经验、顶替旧任务、写发现记录、
 * 回对应的消息 / 进度包 / 结果包」依赖真实 {@code ServerLevel}、玩家列表、星引注册表、
 * 群系目录与任务推进，裸 JVM 跑不了。</p>
 *
 * <p><b>怎么断言“发了什么”</b>：服务把动作栏与四类发包收进 {@link SearchReplies}，
 * 生产入口走 {@link SearchReplies#LIVE}，测试注入记录型 {@link Recorder}。这样不用从假连接里
 * 反解 Forge 通道的包，直接逐项检查拒绝消息的翻译键 / 参数、结果包状态码与目标、
 * 进度包、打开包里的目录 / 半径 / 任务摘要、引路星同步次数。</p>
 *
 * <p><b>为什么三段写进同一个 @GameTest</b>：{@code Config.set*} 是全局静态配置，
 * 条与条之间可能同时跑、互相改配置（与 {@code StarAnchorGameTest} 同一个理由）；
 * 一个方法内顺序执行、末尾在 finally 里撤掉假玩家 / 方块 / 登记项并还原配置，
 * 断言才不会被同批次其它测试的状态污染。</p>
 */
@GameTestHolder("starwardhearth")
public final class AstrolabeSearchGameTest {

    /** 占星仪在空模板里的相对坐标（9×5×9 空板内）。 */
    private static final BlockPos ASTROLABE = new BlockPos(4, 1, 4);

    /** 附近星引在模板里的相对坐标（只登记进星引注册表，不放真实方块）。 */
    private static final BlockPos STAR = new BlockPos(5, 1, 4);

    /** 测试用风味：自带「搜索范围 ×1.2 / 每次搜索收 1 级经验」，来自正式数据包。 */
    private static final ResourceLocation EXPLORATION = new ResourceLocation("starwardhearth", "exploration");

    /** 工具类。 */
    private AstrolabeSearchGameTest() {
    }

    /**
     * 顺序跑三段：打开界面与拒绝链 → 开始搜索的拒绝 / 扣费 / 顶替 / 结果 → 取消 / 校验 / 引路星。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "astrolabeSearch")
    public static void searchServiceFlow(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        GameTestIsolation.ConfigSnapshot previous = GameTestIsolation.ConfigSnapshot.capture();
        long previousGameTime = level.getGameTime();
        ServerPlayer player = null;
        GameTestIsolation.RegistryScope registryScope = null;
        BlockPos astrolabeAbs = helper.absolutePos(ASTROLABE);
        BlockPos starAbs = helper.absolutePos(STAR);
        try {
            applyTestSettings();
            // 测试世界跨多次 gameTestServer 复用存档，可能残留别的星引；先按本维度暂存并清空，
            // 保证「附近没有可见星引」不受外部数据影响（本测试自己的星引在 openPhase 成功打开那步才登记）
            registryScope = GameTestIsolation.RegistryScope.suspend(level);
            helper.setBlock(ASTROLABE, ModBlocks.ASTROLABE.get());
            player = joinMockServerPlayer(level);
            player.setPos(astrolabeAbs.getX() + 0.5D, astrolabeAbs.getY() + 1.0D,
                    astrolabeAbs.getZ() + 0.5D);
            // 探索 1 级：搜索范围 ×1.2，并每次搜索收 1 级经验（真实数据包风味，不造假）
            StarEntry star = new StarEntry(UUID.randomUUID(), starAbs, player.getGameProfile().getName(),
                    player.getUUID().toString(), "", 1, true, Map.of(EXPLORATION, 1));
            int toll = StarStats.of(star).searchToll();
            helper.assertTrue(toll > 0, "测试前置：探索风味 1 级应产生大于 0 的搜索收费，实际 " + toll);
            helper.assertTrue(StarStats.of(star).searchMultiplier() > 1.0D,
                    "测试前置：探索风味应带大于 1 的搜索倍率");

            ResourceLocation target = biomeAt(level, firstCenter(level, star, astrolabeAbs));
            helper.assertTrue(BiomeCatalog.find(level, target) != null,
                    "测试前置：目标群系必须在当前维度的群系目录里：" + target);
            Recorder replies = new Recorder();

            // 星引在 openPhase 的「成功打开」那一步才登记（先保证「附近没有星引」可测，再登记）
            openPhase(helper, level, player, star, astrolabeAbs, target, toll, replies);
            searchPhase(helper, level, player, astrolabeAbs, target, toll, replies);
            cancelAndGuidingPhase(helper, level, player, astrolabeAbs, target, replies);
        } finally {
            if (player != null) {
                // 先终止任何残留任务（失败路径可能留下），再按真实登出路径移除玩家
                AstrolabeSearchService.requestCancel(player, new Recorder());
                GuidingStarData.get(level).remove(player.getUUID());
                level.getServer().getPlayerList().remove(player);
            }
            helper.setBlock(ASTROLABE, Blocks.AIR);
            StarRegistryData.get(level).remove(level, starAbs);
            if (registryScope != null) {
                registryScope.restore();
            }
            ((ServerLevelData) level.getLevelData()).setGameTime(previousGameTime);
            previous.restore();
        }
        helper.succeed();
    }

    /**
     * 第一段：打开界面的拒绝链与成功包（总开关关闭 / 占星仪不在 / 没有星引 / 成功 / 半径兜底 16 格）。
     *
     * @param helper      脚手架
     * @param level       服务端世界
     * @param player      假玩家
     * @param star        测试星引档案（含风味倍率）
     * @param astrolabeAbs 占星仪绝对坐标
     * @param target      目标群系 ID
     * @param toll        搜索收费等级数
     * @param replies     记录型应答出口
     */
    private static void openPhase(GameTestHelper helper, ServerLevel level, ServerPlayer player, StarEntry star,
                                  BlockPos astrolabeAbs, ResourceLocation target, int toll, Recorder replies) {
        // 1) 总开关关闭：回动作栏提示，不下发打开包
        Config.setSearchEnabled(false);
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.disabled");
        helper.assertTrue(replies.opens.isEmpty(), "总开关关闭时不应下发打开包");
        replies.clear();

        // 2) 总开关开、占星仪方块不在：回 unavailable
        Config.setSearchEnabled(true);
        helper.setBlock(ASTROLABE, Blocks.AIR);
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.unavailable");
        helper.assertTrue(replies.opens.isEmpty(), "占星仪不在时不应下发打开包");

        // 3) 放下占星仪但附近没有可见星引：回 no_star
        helper.setBlock(ASTROLABE, ModBlocks.ASTROLABE.get());
        replies.clear();
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.no_star");

        // 4) 登记一颗附近公有星引：成功打开，打开包内容完整
        StarRegistryData.get(level).add(level, star);
        replies.clear();
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        helper.assertTrue(replies.messages.isEmpty(), "成功打开不应再发动作栏提示");
        helper.assertTrue(replies.opens.size() == 1,
                "成功打开应恰好发一份打开包，实际 " + replies.opens.size());
        OpenAstrolabeMessage open = replies.opens.get(0);
        helper.assertTrue(open.astrolabePos().equals(astrolabeAbs), "打开包应带占星仪坐标");
        helper.assertTrue(open.starLevel() == 1, "打开包应带借到的星引等级 1，实际 " + open.starLevel());
        // 半径 = 等级配置 420 格 × 探索 1 级倍率 1.2 = 504 格（测试同时锁住「风味倍率参与半径」）
        helper.assertTrue(open.radiusBlocks() == 504,
                "打开包半径应为 420 × 1.2 = 504 格，实际 " + open.radiusBlocks());
        helper.assertTrue(open.task() == null, "没有进行中的任务时摘要应为 null");
        helper.assertTrue(!open.structures().isEmpty(), "结构目录不应为空");
        helper.assertTrue(!open.biomes().isEmpty(), "群系目录不应为空");
        helper.assertTrue(open.biomes().contains(target), "目标群系应出现在打开包的群系目录里");
        helper.assertTrue(open.history().isEmpty(), "新玩家的历史记录应为空");

        // 5) 半径兜底：等级配置乘上倍率后低于 16 格时，打开包仍按至少 16 格下发
        Config.setSearchRadiusLevel1(1);
        replies.clear();
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        helper.assertTrue(replies.opens.size() == 1, "修改半径配置后仍应成功打开");
        helper.assertTrue(replies.opens.get(0).radiusBlocks() == 16,
                "搜索半径应兜到至少 16 格，实际 " + replies.opens.get(0).radiusBlocks());

        // 恢复测试基准半径，后续搜索段按 504 格算第一个圆心
        Config.setSearchRadiusLevel1(420);
        replies.clear();
    }

    /**
     * 第二段：开始搜索的拒绝回应 / 扣费 / 进行中摘要 / 顶替旧任务 / 结果包与发现记录。
     *
     * @param helper       脚手架
     * @param level        服务端世界
     * @param player       假玩家
     * @param astrolabeAbs 占星仪绝对坐标
     * @param target       目标群系 ID
     * @param toll         搜索收费等级数
     * @param replies      记录型应答出口
     */
    private static void searchPhase(GameTestHelper helper, ServerLevel level, ServerPlayer player,
                                    BlockPos astrolabeAbs, ResourceLocation target, int toll, Recorder replies) {
        // 1) 总开关关闭：消息 + 结果包 STATUS_DISABLED，不扣费
        Config.setSearchEnabled(false);
        player.experienceLevel = 10;
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.disabled");
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_DISABLED);
        helper.assertTrue(player.experienceLevel == 10, "被总开关拒绝的搜索不应扣费");
        replies.clear();

        // 2) 不存在的群系：走真实群系目录读取，回 INVALID_TARGET 与结果包，不扣费
        Config.setSearchEnabled(true);
        ResourceLocation missing = new ResourceLocation("starwardhearth", "not_a_real_biome");
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, missing,
                SearchDepth.CURRENT, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.invalid_target");
        assertSingleResult(helper, replies, SearchKind.BIOME, missing,
                AstrolabeSearchResultMessage.STATUS_INVALID_SET);
        helper.assertTrue(player.experienceLevel == 10, "目标非法的搜索不应扣费");
        replies.clear();

        // 3) 经验不足：提示带所需等级参数 + 结果包；不建任务、不扣成负数
        player.experienceLevel = 0;
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.no_experience");
        helper.assertTrue(replies.messages.get(0).args().equals(List.of((Object) toll)),
                "经验不足提示应带所需等级参数 " + toll + "，实际 " + replies.messages.get(0).args());
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_NO_EXPERIENCE);
        helper.assertTrue(player.experienceLevel == 0, "经验不足时等级不应被扣成负数");
        replies.clear();
        AstrolabeSearchService.requestCancel(player, replies);
        helper.assertTrue(replies.messages.isEmpty() && replies.results.isEmpty(),
                "经验不足的请求不应留下搜索任务");

        // 3b) 半径过大：半径校验排在收费之前，不能扣经验
        player.experienceLevel = 10;
        Config.setSearchRadiusLevel1(1_000_000);
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.radius_too_large");
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_RADIUS_TOO_LARGE);
        helper.assertTrue(player.experienceLevel == 10,
                "半径超限的搜索不应扣费，实际剩余 " + player.experienceLevel);
        replies.clear();
        Config.setSearchRadiusLevel1(420);

        // 4) 有效搜索：扣费 + 初始进度包；进行中打开界面能看到任务摘要
        player.experienceLevel = 10;
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        helper.assertTrue(player.experienceLevel == 10 - toll,
                "有效搜索应扣 " + toll + " 级经验，实际剩余 " + player.experienceLevel);
        helper.assertTrue(replies.progress.size() == 1,
                "开始搜索应立刻回一条初始进度包，实际 " + replies.progress.size());
        AstrolabeProgressMessage firstProgress = replies.progress.get(0);
        helper.assertTrue(firstProgress.percent() == 0, "初始进度应为 0，实际 " + firstProgress.percent());
        helper.assertTrue(firstProgress.kind() == SearchKind.BIOME
                        && firstProgress.targetId().equals(target),
                "初始进度包应带目标类型与目标 ID");
        helper.assertTrue(replies.results.isEmpty(), "刚开始的任务不应立刻有结果包");
        replies.clear();
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        helper.assertTrue(replies.opens.size() == 1, "搜索进行中仍应能打开界面");
        helper.assertTrue(replies.opens.get(0).task() != null, "进行中打开界面应带任务摘要");
        helper.assertTrue(replies.opens.get(0).task().kind() == SearchKind.BIOME
                        && replies.opens.get(0).task().targetId().equals(target)
                        && replies.opens.get(0).task().astrolabePos().equals(astrolabeAbs),
                "任务摘要应保留任务绑定的占星仪 / 类型 / 目标");
        helper.assertTrue(replies.opens.get(0).task().dimension().equals(level.dimension().location()),
                "任务摘要应带任务所在维度");
        helper.assertTrue(replies.messages.isEmpty(), "成功打开界面不应发动作栏提示");
        replies.clear();
        // ETA 开关同样管重新打开时的摘要，不能在关闭后仍下发预计时间
        Config.setSearchShowEta(false);
        AstrolabeSearchService.openFor(player, astrolabeAbs, replies);
        helper.assertTrue(replies.opens.size() == 1 && replies.opens.get(0).task() != null
                        && replies.opens.get(0).task().etaSeconds() == 0,
                "关闭 ETA 后，重新打开界面的任务摘要也不应带预计时间");
        Config.setSearchShowEta(true);
        replies.clear();

        // 5) 顶替：换一个群系再开一次，旧任务被换掉，只应收到新目标的结果包
        ResourceLocation other = null;
        for (ResourceLocation id : BiomeCatalog.entries(level)) {
            if (!id.equals(target)) {
                other = id;
                break;
            }
        }
        helper.assertTrue(other != null, "测试前置：当前维度至少应有两个群系");
        int beforeSecond = player.experienceLevel;
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, other,
                SearchDepth.CURRENT, replies);
        helper.assertTrue(player.experienceLevel == beforeSecond - toll,
                "第二次搜索应再次扣费 " + toll + " 级");
        helper.assertTrue(replies.progress.size() == 1, "第二次搜索应立刻回一条新的初始进度包");
        int guard = 0;
        while (replies.results.isEmpty() && guard++ < 80) {
            AstrolabeSearchService.tick(level, replies);
        }
        helper.assertTrue(!replies.results.isEmpty(), "推进 80 轮后应收到搜索结束结果包");
        helper.assertTrue(replies.results.size() == 1,
                "同一玩家只应有一个任务（旧任务应被顶替），实际结果数 " + replies.results.size());
        AstrolabeSearchResultMessage result = replies.results.get(0);
        helper.assertTrue(result.kind() == SearchKind.BIOME && result.targetId().equals(other),
                "结果应是顶替后的新目标 " + other + "，实际 " + result.targetId());
        helper.assertTrue(result.dimension() != null
                        && result.dimension().equals(level.dimension().location()),
                "结果包应带搜索所在维度");
        if (result.status() == AstrolabeSearchResultMessage.STATUS_FOUND) {
            helper.assertTrue(result.pos() != null, "找到时结果包应带命中坐标");
            boolean recorded = false;
            for (DiscoveryEntry entry : StarDiscoveryData.get(level).entries(player.getUUID(), 50)) {
                if (entry.kind() == SearchKind.BIOME && entry.structureSet().equals(other)
                        && entry.pos().equals(result.pos())) {
                    recorded = true;
                    break;
                }
            }
            helper.assertTrue(recorded, "找到的结果应写入该玩家的已发现记录");
            helper.assertTrue(replies.messages.isEmpty(), "找到结果不再发动作栏提示");
        } else {
            helper.assertTrue(result.status() == AstrolabeSearchResultMessage.STATUS_NOT_FOUND,
                    "结果状态只能是 FOUND / NOT_FOUND，实际 " + result.status());
            assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.not_found");
        }
        replies.clear();
    }

    /**
     * 第三段：终止搜索 / 占星仪被拆时的周期校验取消 / 设为引路星的成功与拒绝。
     *
     * @param helper       脚手架
     * @param level        服务端世界
     * @param player       假玩家
     * @param astrolabeAbs 占星仪绝对坐标
     * @param target       目标群系 ID
     * @param replies      记录型应答出口
     */
    private static void cancelAndGuidingPhase(GameTestHelper helper, ServerLevel level, ServerPlayer player,
                                              BlockPos astrolabeAbs, ResourceLocation target, Recorder replies) {
        ResourceLocation dimension = level.dimension().location();
        player.experienceLevel = 10;

        // 1) 没有任务时终止：静默
        AstrolabeSearchService.requestCancel(player, replies);
        helper.assertTrue(replies.messages.isEmpty() && replies.results.isEmpty(),
                "没有任务时终止搜索应静默");

        // 1b) 已找到候选但还没扫完时终止：候选不能丢，按 FOUND 落记录并回结果。
        // 临时把每 tick 圆心上限压到 1：默认 8 个圆心时，第一个圆心命中后扫到第三个就会
        // 因剪枝（圆心距离 - 小圆半径 > 当前最优）清空队列并 finish，一次 tick 就能跑完，
        // 走不到“中途终止”。压到 1 后第一个圆心命中、任务仍有剩余圆心。
        Config.setSearchMaxCallsPerTick(1);
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        replies.clear();
        AstrolabeSearchService.tick(level, replies);
        helper.assertTrue(replies.results.isEmpty(),
                "每 tick 只处理 1 个圆心时不应一次完成 25 个圆心的任务");
        AstrolabeSearchService.requestCancel(player, replies);
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_FOUND);
        AstrolabeSearchResultMessage preserved = replies.results.get(0);
        helper.assertTrue(preserved.pos() != null, "终止时保留的候选应带坐标");
        boolean recorded = false;
        for (DiscoveryEntry entry : StarDiscoveryData.get(level).entries(player.getUUID(), 100)) {
            if (entry.kind() == SearchKind.BIOME && entry.structureSet().equals(target)
                    && entry.pos().equals(preserved.pos())) {
                recorded = true;
                break;
            }
        }
        helper.assertTrue(recorded, "终止时保留的候选应写入已发现记录");
        helper.assertTrue(replies.messages.isEmpty(), "保留候选后不再发笼统的取消提示");
        replies.clear();
        Config.setSearchMaxCallsPerTick(8);

        // 2) 开始搜索后立即终止（还没扫到候选）：取消结果包 + 动作栏提示；重复终止静默
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        replies.clear();
        AstrolabeSearchService.requestCancel(player, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.cancelled");
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_CANCELLED);
        replies.clear();
        AstrolabeSearchService.requestCancel(player, replies);
        helper.assertTrue(replies.messages.isEmpty() && replies.results.isEmpty(),
                "重复终止搜索应静默");

        // 3) 占星仪被拆：到校验周期时任务被取消并回结果包
        AstrolabeSearchService.requestSearch(player, astrolabeAbs, SearchKind.BIOME, target,
                SearchDepth.CURRENT, replies);
        replies.clear();
        helper.setBlock(ASTROLABE, Blocks.AIR);
        ((ServerLevelData) level.getLevelData()).setGameTime(level.getGameTime() + 40L);
        AstrolabeSearchService.tick(level, replies);
        assertSingleResult(helper, replies, SearchKind.BIOME, target,
                AstrolabeSearchResultMessage.STATUS_CANCELLED);
        helper.setBlock(ASTROLABE, ModBlocks.ASTROLABE.get());
        replies.clear();

        // 4) 设为引路星：已记录坐标成功，写入档案并同步一次引路星
        BlockPos recordedPos = astrolabeAbs.offset(2, 0, 2);
        StarDiscoveryData.get(level).record(new DiscoveryEntry(player.getUUID(),
                player.getGameProfile().getName(), dimension, target, target, recordedPos,
                level.getGameTime(), SearchKind.BIOME));
        AstrolabeSearchService.setGuidingStar(player, astrolabeAbs, SearchKind.BIOME, target,
                dimension, recordedPos, LandingMode.GROUND, replies);
        helper.assertTrue(replies.guidingStars == 1,
                "设为引路星成功应同步引路星包一次，实际 " + replies.guidingStars);
        helper.assertTrue(replies.messages.isEmpty(), "设为引路星成功不发动作栏提示");
        GuidingStarEntry guiding = GuidingStarData.get(level).get(player.getUUID());
        helper.assertTrue(guiding != null, "引路星应写入数据");
        helper.assertTrue(guiding != null && guiding.pos().equals(recordedPos)
                        && guiding.targetId().equals(target) && guiding.kind() == SearchKind.BIOME
                        && guiding.dimension().equals(dimension)
                        && guiding.mode() == LandingMode.GROUND,
                "引路星档案应保留类型 / 目标 / 坐标 / 维度 / 落点");

        // 5) 未记录的坐标：拒绝、不同步、已有引路星不动
        replies.clear();
        AstrolabeSearchService.setGuidingStar(player, astrolabeAbs, SearchKind.BIOME, target,
                dimension, recordedPos.offset(64, 0, 64), LandingMode.GROUND, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.not_recorded");
        helper.assertTrue(replies.guidingStars == 0, "未记录的坐标不应同步引路星");
        helper.assertTrue(GuidingStarData.get(level).get(player.getUUID()).pos().equals(recordedPos),
                "拒绝时不应改动已有引路星");

        // 6) 引路星总开关关闭：先于其它阶段被拒
        replies.clear();
        Config.setGuidingStarEnabled(false);
        AstrolabeSearchService.setGuidingStar(player, astrolabeAbs, SearchKind.BIOME, target,
                dimension, recordedPos, LandingMode.GROUND, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.guiding_disabled");
        helper.assertTrue(replies.guidingStars == 0, "引路星总开关关闭时不应同步引路星");
        Config.setGuidingStarEnabled(true);

        // 7) 历史分页：往存档里放 205 条同目标记录，按 offset 分段取（每页 200）
        StarDiscoveryData discoveries = StarDiscoveryData.get(level);
        long baseTime = level.getGameTime();
        for (int i = 0; i < 205; i++) {
            discoveries.record(new DiscoveryEntry(player.getUUID(), player.getGameProfile().getName(),
                    dimension, target, target, new BlockPos(1000 + i, 64, 2000 + i),
                    baseTime + i, SearchKind.BIOME));
        }
        int allCount = discoveries.entriesForTarget(player.getUUID(), SearchKind.BIOME, target, 0, 10000).size();
        helper.assertTrue(allCount >= 205, "测试前置：目标历史应至少有 205 条，实际 " + allCount);

        replies.clear();
        AstrolabeSearchService.requestHistory(player, astrolabeAbs, SearchKind.BIOME, target, 0, replies);
        helper.assertTrue(replies.historyPages.size() == 1, "请求历史应回一页");
        AstrolabeHistoryPageMessage firstPage = replies.historyPages.get(0);
        helper.assertTrue(firstPage.kind() == SearchKind.BIOME && firstPage.targetId().equals(target),
                "历史应答应回带目标类型与目标");
        helper.assertTrue(firstPage.entries().size() == 200,
                "第一页应恰好 200 条，实际 " + firstPage.entries().size());
        helper.assertTrue(firstPage.hasMore(), "超过 200 条时第一页应提示还有更早记录");
        helper.assertTrue(firstPage.entries().get(0).gameTime() >= firstPage.entries().get(199).gameTime(),
                "历史页应按发现时间倒序");
        helper.assertTrue(replies.messages.isEmpty(), "分页成功不应发动作栏提示");

        replies.clear();
        AstrolabeSearchService.requestHistory(player, astrolabeAbs, SearchKind.BIOME, target, 200, replies);
        helper.assertTrue(replies.historyPages.size() == 1, "第二页请求应回一页");
        AstrolabeHistoryPageMessage secondPage = replies.historyPages.get(0);
        helper.assertTrue(secondPage.entries().size() == allCount - 200,
                "第二页应剩 " + (allCount - 200) + " 条，实际 " + secondPage.entries().size());
        helper.assertTrue(!secondPage.hasMore(), "取完最后一段后 hasMore 应为 false");

        replies.clear();
        ResourceLocation unknownTarget = new ResourceLocation("minecraft", "no_such_biome");
        AstrolabeSearchService.requestHistory(player, astrolabeAbs, SearchKind.BIOME, unknownTarget, 0, replies);
        helper.assertTrue(replies.historyPages.size() == 1
                        && replies.historyPages.get(0).entries().isEmpty()
                        && !replies.historyPages.get(0).hasMore(),
                "没有记录的目标应回空页且 hasMore=false");

        // 校验链失败：回提示 + 空页且 hasMore=true（客户端保留按钮可重试）
        replies.clear();
        Config.setSearchEnabled(false);
        AstrolabeSearchService.requestHistory(player, astrolabeAbs, SearchKind.BIOME, target, 0, replies);
        assertLastMessage(helper, replies, "message.starwardhearth.astrolabe.disabled");
        helper.assertTrue(replies.historyPages.size() == 1
                        && replies.historyPages.get(0).entries().isEmpty()
                        && replies.historyPages.get(0).hasMore(),
                "分页校验失败应回空页且 hasMore=true");
        Config.setSearchEnabled(true);
        replies.clear();
    }

    /**
     * 造一个真正登记进 {@code level.players()} 的假玩家（与 {@code MeteorShowerGameTest} 同一做法）。
     *
     * <p>1.20.1 的 {@code GameTestHelper#makeMockServerPlayerInLevel()} 传入的 {@code Connection}
     * 没有 Netty channel，Forge 登录补丁会 NPE；先用 {@code EmbeddedChannel} 把连接接上，
     * 再走同一条 {@code PlayerList#placeNewPlayer} 登录路径。清理走 {@code PlayerList#remove}。</p>
     *
     * @param level 目标服务端世界
     * @return 已登录的假玩家
     */
    private static ServerPlayer joinMockServerPlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "agent-search-test");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // EmbeddedChannel 触发 channelActive，Connection 的 channel 字段由此被填上
        @SuppressWarnings("unused")
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        return player;
    }

    /**
     * 取该坐标上的群系 ID（区块已加载，读的就是气候噪声取样结果；与 {@code BiomeSearch} 同源）。
     *
     * @param level 服务端世界
     * @param pos   坐标
     * @return 群系 ID
     */
    private static ResourceLocation biomeAt(ServerLevel level, BlockPos pos) {
        return level.getBiome(pos).unwrapKey().orElseThrow().location();
    }

    /**
     * 按服务的真实公式算出任务队列的第一个圆心：测试把「该圆心气候采样下的群系」当目标，
     * 任务一开始就能在该圆心命中，结果不依赖测试世界当前位置是什么群系。
     *
     * <p>公式与 {@code AstrolabeSearchService#GateProbe#radius} / {@code layersFor} 同源：
     * 半径 = 等级配置 × 风味倍率并至少 16 格；群系当前高度档只取占星仪所在的一层；
     * 网格步长由 {@link SearchBudget#chooseGridStep} 选择。</p>
     *
     * @param level        服务端世界
     * @param star         借等级的星引档案（含风味倍率）
     * @param astrolabePos 占星仪坐标
     * @return 第一个圆心坐标
     */
    private static BlockPos firstCenter(ServerLevel level, StarEntry star, BlockPos astrolabePos) {
        int radiusBlocks = Math.max(16,
                (int) Math.round(Config.searchRadiusForLevel(star.level()) * StarStats.of(star).searchMultiplier()));
        int radiusChunks = Math.max(1, (radiusBlocks + 15) / 16);
        int[] layers = {SearchGrid.clampY(astrolabePos.getY(), level.getMinBuildHeight(),
                level.getMaxBuildHeight() - 1)};
        int step = SearchBudget.chooseGridStep(radiusChunks, Config.searchSmallRadiusChunks, layers.length,
                SearchBudget.MAX_CENTERS);
        if (step < 0) {
            throw new IllegalStateException("测试前置：搜索配置导致圆心数量超限");
        }
        List<SearchGrid.Center> centers = SearchGrid.buildCenters(astrolabePos, radiusChunks, step, layers);
        return centers.get(0).pos();
    }

    /**
     * 断言最后一条动作栏消息的翻译键。
     *
     * @param helper  脚手架
     * @param replies 记录型应答出口
     * @param key     期望的完整翻译键
     */
    private static void assertLastMessage(GameTestHelper helper, Recorder replies, String key) {
        helper.assertTrue(!replies.messages.isEmpty(), "应至少有一条动作栏提示，期望 " + key);
        Recorder.Message last = replies.messages.get(replies.messages.size() - 1);
        helper.assertTrue(key.equals(last.key()),
                "最后一条动作栏提示应为 " + key + "，实际 " + last.key());
    }

    /**
     * 断言恰好回了一条结果包，且类型 / 目标 / 状态码都符合期望。
     *
     * @param helper  脚手架
     * @param replies 记录型应答出口
     * @param kind    期望的目标类型
     * @param target  期望的目标 ID
     * @param status  期望的状态码
     */
    private static void assertSingleResult(GameTestHelper helper, Recorder replies, SearchKind kind,
                                           ResourceLocation target, byte status) {
        helper.assertTrue(replies.results.size() == 1,
                "应恰好回一条结果包，实际 " + replies.results.size());
        AstrolabeSearchResultMessage result = replies.results.get(0);
        helper.assertTrue(result.kind() == kind,
                "结果包类型应为 " + kind + "，实际 " + result.kind());
        helper.assertTrue(target.equals(result.targetId()),
                "结果包目标应为 " + target + "，实际 " + result.targetId());
        helper.assertTrue(result.status() == status,
                "结果包状态应为 " + status + "，实际 " + result.status());
    }

    /** 记录型应答出口：只收集调用，不发包也不发消息。 */
    private static final class Recorder implements SearchReplies {

        /** 一条动作栏提示：翻译键 + 参数快照。 */
        private record Message(String key, List<Object> args) {
        }

        /** 收到的动作栏提示。 */
        private final List<Message> messages = new ArrayList<>();

        /** 收到的打开界面包。 */
        private final List<OpenAstrolabeMessage> opens = new ArrayList<>();

        /** 收到的进度包。 */
        private final List<AstrolabeProgressMessage> progress = new ArrayList<>();

        /** 收到的结果包。 */
        private final List<AstrolabeSearchResultMessage> results = new ArrayList<>();

        /** 收到的历史分页包。 */
        private final List<AstrolabeHistoryPageMessage> historyPages = new ArrayList<>();

        /** 引路星同步次数。 */
        private int guidingStars;

        /**
         * 记录一条动作栏提示。
         *
         * @param player 目标玩家（测试不关心）
         * @param key    完整翻译键
         * @param args   翻译参数
         */
        @Override
        public void message(ServerPlayer player, String key, Object... args) {
            this.messages.add(new Message(key, List.of(args)));
        }

        /**
         * 记录打开界面包。
         *
         * @param player  目标玩家
         * @param message 打开包
         */
        @Override
        public void open(ServerPlayer player, OpenAstrolabeMessage message) {
            this.opens.add(message);
        }

        /**
         * 记录进度包。
         *
         * @param player  目标玩家
         * @param message 进度包
         */
        @Override
        public void progress(ServerPlayer player, AstrolabeProgressMessage message) {
            this.progress.add(message);
        }

        /**
         * 记录结果包。
         *
         * @param player  目标玩家
         * @param message 结果包
         */
        @Override
        public void result(ServerPlayer player, AstrolabeSearchResultMessage message) {
            this.results.add(message);
        }

        /**
         * 记录历史分页包。
         *
         * @param player  目标玩家
         * @param message 历史分页包
         */
        @Override
        public void history(ServerPlayer player, AstrolabeHistoryPageMessage message) {
            this.historyPages.add(message);
        }

        /**
         * 记录一次引路星同步。
         *
         * @param player 目标玩家
         */
        @Override
        public void guidingStar(ServerPlayer player) {
            this.guidingStars++;
        }

        /** 清空本次已记录的全部调用，便于按阶段逐项断言。 */
        private void clear() {
            this.messages.clear();
            this.opens.clear();
            this.progress.clear();
            this.results.clear();
            this.historyPages.clear();
            this.guidingStars = 0;
        }
    }

    /**
     * 测试用的确定性配置：半径 420 格（配探索 ×1.2 后 504 格 = 32 区块圆心网格含正中心），
     * 关掉 TPS 自适应与慢调用熔断、调高单 tick 预算，让一次 {@code tick} 能稳定推完整个小任务。
     */
    private static void applyTestSettings() {
        Config.setSearchEnabled(true);
        Config.setSearchRadiusLevel1(420);
        Config.setSearchSmallRadiusChunks(16);
        Config.setSearchMaxCallsPerTick(8);
        Config.setSearchTaskBudgetMs(200);
        Config.setSearchAdaptiveTps(false);
        Config.setSearchSlowCallMs(100000);
        Config.setSearchCooldownSeconds(0);
        Config.setSearchAstrolabeRange(64);
        Config.setSearchBiomeSamplingInterval(16);
        Config.setSearchBiomeMinSeparation(256);
        Config.setSearchSharedDiscoveries(false);
        Config.setFlavorEnabled(true);
        Config.setGuidingStarEnabled(true);
    }
}
