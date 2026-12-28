package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarAnchorBlockEntity;
import com.glasstarnight.starwardhearth.chunk.StarAnchorTickets;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;

/**
 * 星锚的 GameTest：把「ticket 记账」从手测里拿出来，变成可重复的断言。
 *
 * <p><b>能测什么</b>：Forge 的强制加载 ticket 最终落在 {@link ForcedChunksSavedData}
 * 的 block ticket 表里。这里直接读这张表，断言：放下后自身区块被 ticking ticket 覆盖、
 * 默认半径 0 不碰邻区块、拆掉后 ticket 撤销、方块实体改半径 1 覆盖 3×3、半径改回 0
 * 清掉外圈、这台星锚停用 / 重新启用、服主总开关关闭时不申请；以及读档路径——
 * {@code getUpdateTag()} 带出本台设置（不能是空标签）、{@code load + onLoad} 按读回的
 * 启停 / 半径重建 ticket、旧存档缺键按「启用 + 仅自身」处理、越界半径夹到上限。
 * 这些分支的手测很容易看错（走远后到底加没加载、重启后还在不在），但读表是确定的。</p>
 *
 * <p><b>不能测什么</b>：GameTest 世界里的区块始终是加载的，所以「没有玩家时区块真的
 * 继续 tick」这件事在这里证不了——它取决于 Forge 的 ticket 级别与区块卸载时机，
 * 仍然需要实机走远观察一次（见 DOCS-TODO 的手测步骤）。同样，真正的服务器重启（世界
 * 卸载 → 重新读档）不在 GameTest 覆盖范围；读档路径里本模组自己的
 * {@code BlockEntity#load + onLoad} 重建 ticket 已用保存的 NBT 模拟覆盖。</p>
 *
 * <p><b>为什么四段写在同一个方法里</b>：{@code Config.setAnchor*} 是全局静态配置，拆成
 * 多个 {@code @GameTest} 方法后条与条之间可能同时跑、互相改配置。一个方法内顺序执行、
 * 末尾在 finally 里恢复原值，断言才不会被另一条测试的状态污染。</p>
 */
@GameTestHolder("starwardhearth")
public final class StarAnchorGameTest {

    /** 星锚在模板里的相对坐标；模板沿用 3×3×3 的空板，(1,1,1) 在板内。 */
    private static final BlockPos ANCHOR = new BlockPos(1, 1, 1);

    /** 工具类。 */
    private StarAnchorGameTest() {
    }

    /**
     * 放下 / 拆除 / 改半径 / 关总开关时，block ticket 表必须跟着变。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "starAnchor")
    public static void ticketsFollowPlacementConfigAndRemoval(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        ChunkPos center = new ChunkPos(helper.absolutePos(ANCHOR));

        // 记下全部运行时配置：GameTest 可能和别的测试共用同一个服务器进程，结束必须还原
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        try {
            // 1) 默认（启用、半径 0）：放下即给自身区块挂 ticking ticket，邻区块不碰
            Config.setAnchorEnabled(true);
            helper.setBlock(ANCHOR, ModBlocks.STAR_ANCHOR.get());
            assertTicking(helper, level, center, true, "放下星锚后自身区块应当有 ticking ticket");
            assertTicking(helper, level, new ChunkPos(center.x + 1, center.z), false,
                    "半径 0 时邻区块不应被星锚加载");

            // 2) 拆掉：onRemove 必须撤销 ticket，不能把加载留成孤儿
            helper.setBlock(ANCHOR, Blocks.AIR);
            assertTicking(helper, level, center, false, "拆掉星锚后自身区块 ticket 应当撤销");

            // 3) 重新放下，走右键 GUI 的等效入口（直接改方块实体设置）：半径 1 → 3×3 共 9 个
            helper.setBlock(ANCHOR, ModBlocks.STAR_ANCHOR.get());
            StarAnchorBlockEntity anchor = anchor(helper);
            anchor.applyConfig(true, 1);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    assertTicking(helper, level, new ChunkPos(center.x + dx, center.z + dz), true,
                            "半径 1 时 3×3 内的区块都应被加载（dx=" + dx + ", dz=" + dz + "）");
                }
            }

            // 4) 半径改回 0：外圈票必须被清掉，自身还在（验证 GUI 调小范围真的会释放）
            anchor.applyConfig(true, 0);
            assertTicking(helper, level, center, true, "半径改回 0 后自身区块仍应加载");
            assertTicking(helper, level, new ChunkPos(center.x + 1, center.z), false,
                    "半径改回 0 后邻区块应当撤销 ticket");

            // 5) 这台星锚停用 / 重新启用
            anchor.applyConfig(false, 0);
            assertTicking(helper, level, center, false, "星锚停用后自身区块 ticket 应当撤销");
            anchor.applyConfig(true, 0);
            assertTicking(helper, level, center, true, "星锚重新启用后自身区块应当恢复加载");
            helper.setBlock(ANCHOR, Blocks.AIR);

            // 6) 服主总开关关闭：即使放下也不申请
            Config.setAnchorEnabled(false);
            helper.setBlock(ANCHOR, ModBlocks.STAR_ANCHOR.get());
            assertTicking(helper, level, center, false, "总开关关闭时星锚不应申请 ticket");
            helper.setBlock(ANCHOR, Blocks.AIR);

            // 7) 更新标签 / 存档字段：saveWithoutMetadata 必须带出本台设置（getUpdateTag 不能是空标签）
            Config.setAnchorEnabled(true);
            helper.setBlock(ANCHOR, ModBlocks.STAR_ANCHOR.get());
            StarAnchorBlockEntity saved = anchor(helper);
            saved.applyConfig(false, 1);
            CompoundTag written = saved.getUpdateTag();
            helper.assertTrue(written.contains("enabled") && !written.getBoolean("enabled"),
                    "getUpdateTag 应带出这台星锚的停用状态（saveWithoutMetadata 不能是空标签）");
            helper.assertTrue(written.getInt("radiusChunks") == 1,
                    "getUpdateTag 应带出这台星锚的半径 1，实际 " + written.getInt("radiusChunks"));

            // 8) 模拟读档（第一步）：拆掉旧方块 → 重新放下（默认启用 + 半径 0）→ load 读回停用设置
            helper.setBlock(ANCHOR, Blocks.AIR);
            helper.setBlock(ANCHOR, ModBlocks.STAR_ANCHOR.get());
            StarAnchorBlockEntity reloaded = anchor(helper);
            reloaded.load(written);
            helper.assertTrue(!reloaded.isEnabled(), "load 应读回停用状态");
            helper.assertTrue(reloaded.radiusChunks() == 1, "load 应读回半径 1");
            // 读档后服务器会调 onLoad：停用状态必须把放置时默认申请的 ticket 撤销
            reloaded.onLoad();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    assertTicking(helper, level, new ChunkPos(center.x + dx, center.z + dz), false,
                            "读回停用星锚后 onLoad 不应申请 ticket（dx=" + dx + ", dz=" + dz + "）");
                }
            }

            // 9) 模拟读档（第二步）：读回启用 + 半径 1，onLoad 应把 3×3 的 ticket 重新申请回来
            CompoundTag enabledTag = written.copy();
            enabledTag.putBoolean("enabled", true);
            reloaded.load(enabledTag);
            reloaded.onLoad();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    assertTicking(helper, level, new ChunkPos(center.x + dx, center.z + dz), true,
                            "读回启用星锚（半径 1）后 onLoad 应恢复 3×3 ticket（dx=" + dx + ", dz=" + dz + "）");
                }
            }

            // 10) 旧存档缺键：按「启用 + 仅自身」处理，不能把缺键当停用（否则升级后旧星锚静默失效）
            reloaded.load(new CompoundTag());
            helper.assertTrue(reloaded.isEnabled(), "缺 enabled 键时应按启用处理");
            helper.assertTrue(reloaded.radiusChunks() == 0, "缺 radiusChunks 键时应按半径 0 处理");
            reloaded.onLoad();
            assertTicking(helper, level, center, true, "旧存档星锚 onLoad 后应恢复自身区块 ticket");
            assertTicking(helper, level, new ChunkPos(center.x + 1, center.z), false,
                    "旧存档星锚缺键按半径 0 处理，不应加载邻区块");

            // 11) 越界半径：读入时夹到上限，onLoad 按夹取后的值申请 3×3
            CompoundTag outOfRange = new CompoundTag();
            outOfRange.putBoolean("enabled", true);
            outOfRange.putInt("radiusChunks", 99);
            reloaded.load(outOfRange);
            helper.assertTrue(reloaded.radiusChunks() == StarAnchorTickets.MAX_RADIUS_CHUNKS,
                    "读档半径超限应夹到上限 " + StarAnchorTickets.MAX_RADIUS_CHUNKS
                            + "，实际 " + reloaded.radiusChunks());
        } finally {
            // 先清方块（避免留下一个会继续申请 ticket 的星锚），再还原配置
            helper.setBlock(ANCHOR, Blocks.AIR);
            config.restore();
        }
        helper.succeed();
    }

    /**
     * 取星锚方块实体（先判类型，避免强转 NPE）。
     *
     * @param helper 脚手架
     * @return 星锚方块实体
     */
    private static StarAnchorBlockEntity anchor(GameTestHelper helper) {
        helper.assertTrue(helper.getBlockEntity(ANCHOR) instanceof StarAnchorBlockEntity,
                "星锚必须创建自己的方块实体（方块要实现 EntityBlock 并重写 newBlockEntity）");
        return (StarAnchorBlockEntity) helper.getBlockEntity(ANCHOR);
    }

    /**
     * 断言某个区块是否被本模组的 ticking block ticket 覆盖。
     *
     * @param helper   脚手架（失败时收集消息）
     * @param level    服务端世界
     * @param chunk    目标区块
     * @param expected 期望是否有 ticket
     * @param message  失败说明
     */
    private static void assertTicking(GameTestHelper helper, ServerLevel level, ChunkPos chunk,
                                      boolean expected, String message) {
        boolean actual = hasTickingTicket(level, chunk);
        helper.assertTrue(actual == expected,
                message + "（区块 " + chunk + "，实际 " + actual + "）");
    }

    /**
     * 读 Forge 的 block ticket 表，判断目标区块有没有 ticking ticket。
     *
     * <p>只看 {@code getTickingChunks()}：星锚恒以 {@code ticking = true} 申请，若以后有人
     * 改成 false，这里会正确报红——「常加载但不 tick」不是这个方块要的语义。</p>
     *
     * @param level 服务端世界
     * @param chunk 目标区块
     * @return 被 ticking ticket 覆盖返回 {@code true}
     */
    private static boolean hasTickingTicket(ServerLevel level, ChunkPos chunk) {
        ForcedChunksSavedData data = level.getDataStorage().get(ForcedChunksSavedData::load, "chunks");
        if (data == null) {
            return false;
        }
        long packed = chunk.toLong();
        for (LongSet chunks : data.getBlockForcedChunks().getTickingChunks().values()) {
            if (chunks.contains(packed)) {
                return true;
            }
        }
        return false;
    }
}
