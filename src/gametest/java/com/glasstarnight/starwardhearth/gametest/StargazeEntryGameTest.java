package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.guide.GuideStep;
import com.glasstarnight.starwardhearth.stargazing.StargazeEntryHandler;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.UUID;

/**
 * 观星入口服务端校验（{@code StargazeEntryHandler}）与「首次观星」进度授予的 GameTest。
 *
 * <p><b>为什么必须用 GameTest</b>：{@code StargazeEntryRules} 的判定用了真实玩家姿态
 * （脚位、视线俯仰、蹲下状态）与真实方块状态（星核是否激活），{@code GuideService#award}
 * 又要走服务端 advancement 管理器与玩家进度数据；纯逻辑自测一样都给不了。这一段写错不会
 * 编译报错，只会让「站在星核上抬头」永远拿不到进度，或者蹲着 / 平视也能刷到进度。</p>
 *
 * <p><b>覆盖内容</b>：未激活 / 蹲下 / 平视 / 不站在正上方都不授予；站在已激活星核上、
 * 抬头、不蹲时授予；{@code guide.enabled} 关闭时不授予，重新打开后同一入口恢复授予。
 * 真实客户端发包、日志文本与客户端观星状态机仍只能 {@code runClient} 手测。</p>
 *
 * <p><b>为什么改配置</b>：最后一段切换 {@code Config.setGuideEnabled} 用来锁住
 * {@code GuideService#award} 的总开关边界，所以声明独占 batch {@code stargazeEntry}，
 * 避免与并行测试互相改全局配置；结束在 finally 里移除方块 / 假玩家并还原配置快照。</p>
 */
@GameTestHolder("starwardhearth")
public final class StargazeEntryGameTest {

    /** 星核在空模板里的相对坐标（沿用 3×3×3 空板，(1,1,1) 在板内）。 */
    private static final BlockPos CORE = new BlockPos(1, 1, 1);

    /** 玩家脚部相对星核方块中心的水平偏移（站在正上方）。 */
    private static final double STAND_XZ_OFFSET = 0.5D;

    /** 玩家脚部相对星核底面的竖直偏移（站在星核顶面 = 星核 y + 1）。 */
    private static final double STAND_Y_OFFSET = 1.0D;

    /** 抬头时的视线俯仰（负值向上；默认阈值 -1°，-30 显然超过阈值）。 */
    private static final float LOOK_UP_PITCH = -30.0F;

    /** 工具类。 */
    private StargazeEntryGameTest() {
    }

    /**
     * 入口校验全流程：未激活 / 蹲下 / 平视 / 不在正上方都被拒，站上去抬头才授予；
     * 总开关关闭时不授予、重新打开后恢复。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "stargazeEntry")
    public static void entryValidationAndGuideAward(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        GameTestIsolation.ConfigSnapshot previous = GameTestIsolation.ConfigSnapshot.capture();
        BlockPos coreAbs = helper.absolutePos(CORE);
        ServerPlayer rejected = null;
        ServerPlayer disabled = null;
        try {
            // 1) 星核存在但未激活：站上去抬头也不授予（isActivatedCore 这一条）
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
            rejected = joinMockServerPlayer(level);
            standOnLookUp(rejected, coreAbs);
            StargazeEntryHandler.handle(rejected);
            assertStargaze(helper, level, rejected, false, "星核未激活时不应授予「首次观星」");

            // 2) 激活后蹲下：不授予（蹲下保留给改名 / 建造预览）
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            rejected.setShiftKeyDown(true);
            StargazeEntryHandler.handle(rejected);
            assertStargaze(helper, level, rejected, false, "蹲下时不应授予「首次观星」");
            rejected.setShiftKeyDown(false);

            // 3) 平视：xRot = 0 大于默认阈值 -1，不授予
            rejected.setXRot(0.0F);
            StargazeEntryHandler.handle(rejected);
            assertStargaze(helper, level, rejected, false, "视线未超过抬头阈值时不应授予「首次观星」");

            // 4) 离星核中心水平 2 格：不在正上方，不授予
            rejected.setXRot(LOOK_UP_PITCH);
            rejected.setPos(coreAbs.getX() + 2.5D, coreAbs.getY() + STAND_Y_OFFSET,
                    coreAbs.getZ() + STAND_XZ_OFFSET);
            StargazeEntryHandler.handle(rejected);
            assertStargaze(helper, level, rejected, false, "不在星核正上方时不应授予「首次观星」");

            // 5) 正上方 + 已激活 + 抬头 + 不蹲：授予
            standOnLookUp(rejected, coreAbs);
            StargazeEntryHandler.handle(rejected);
            assertStargaze(helper, level, rejected, true, "站在已激活星核上抬头时应当授予「首次观星」");

            // 6) 总开关关闭：入口规则通过也不授予（GuideService.award 的唯一闸门）
            Config.setGuideEnabled(false);
            disabled = joinMockServerPlayer(level);
            standOnLookUp(disabled, coreAbs);
            StargazeEntryHandler.handle(disabled);
            assertStargaze(helper, level, disabled, false, "guide.enabled 关闭时不应授予「首次观星」");
            Config.setGuideEnabled(true);
            StargazeEntryHandler.handle(disabled);
            assertStargaze(helper, level, disabled, true, "重新打开 guide.enabled 后同一入口应当授予「首次观星」");
        } finally {
            helper.setBlock(CORE, Blocks.AIR);
            removePlayer(level, rejected);
            removePlayer(level, disabled);
            previous.restore();
        }
        helper.succeed();
    }

    /**
     * 把玩家放到星核正上方并抬头（不蹲下）。
     *
     * @param player  假玩家
     * @param coreAbs 星核绝对坐标
     */
    private static void standOnLookUp(ServerPlayer player, BlockPos coreAbs) {
        player.setShiftKeyDown(false);
        player.setXRot(LOOK_UP_PITCH);
        player.setPos(coreAbs.getX() + STAND_XZ_OFFSET, coreAbs.getY() + STAND_Y_OFFSET,
                coreAbs.getZ() + STAND_XZ_OFFSET);
    }

    /**
     * 断言「首次观星」进度的完成状态。
     *
     * @param helper   脚手架
     * @param level    服务端世界
     * @param player   假玩家
     * @param expected 期望是否已完成
     * @param message  失败说明
     */
    private static void assertStargaze(GameTestHelper helper, ServerLevel level, ServerPlayer player,
                                       boolean expected, String message) {
        Advancement advancement = level.getServer().getAdvancements()
                .getAdvancement(GuideStep.STARGAZE.advancementId());
        helper.assertTrue(advancement != null,
                "数据包应提供进度 " + GuideStep.STARGAZE.advancementId());
        boolean actual = advancement != null
                && player.getAdvancements().getOrStartProgress(advancement).isDone();
        helper.assertTrue(actual == expected, message + "（实际 " + actual + "）");
    }

    /**
     * 造一个真正登记进 {@code level.players()} 的假玩家（与 {@code AstrolabeSearchGameTest} 同一做法）。
     *
     * <p>1.20.1 的 {@code GameTestHelper#makeMockServerPlayerInLevel()} 传入的
     * {@code Connection} 没有 Netty channel，Forge 登录补丁会 NPE；先用
     * {@code EmbeddedChannel} 把连接接上，再走同一条 {@code PlayerList#placeNewPlayer}
     * 登录路径。清理走 {@code PlayerList#remove}。</p>
     *
     * @param level 目标服务端世界
     * @return 已登录的假玩家
     */
    private static ServerPlayer joinMockServerPlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "agent-stargaze-test");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // EmbeddedChannel 触发 channelActive，Connection 的 channel 字段由此被填上
        @SuppressWarnings("unused")
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        return player;
    }

    /**
     * 按真实登出路径移除假玩家（同时离开全局玩家表与 {@code level.players()}）。
     *
     * @param level  服务端世界
     * @param player 假玩家；{@code null} 时跳过（在建玩家之前就失败的情况）
     */
    private static void removePlayer(ServerLevel level, ServerPlayer player) {
        if (player != null) {
            level.getServer().getPlayerList().remove(player);
        }
    }
}
