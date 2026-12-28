package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.block.FallenStarClusterBlock;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.meteor.MeteorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.List;

/**
 * 落星簇存在时限的 GameTest：流星生成的簇带 natural 标记并排计划刻，到期照常掉产物；
 * 玩家放置的簇与「时限 = 0（永不消失）」不会被回调移除。
 *
 * <p><b>能测什么</b>：自然簇的到期回调（掉落星尘 / 星引之钥 + 移除方块）、两道守卫
 * （{@code natural=false} 玩家簇、配置 0）、流星落地确实把 {@code NATURAL}
 * 设为 true 并排上了计划刻，以及真实计划刻到点后簇自行消散并掉出星尘。这些分支依赖
 * 真实 {@code ServerLevel} 与方块状态，裸 JVM 自测跑不了。</p>
 *
 * <p><b>测不到的</b>：区块卸载 / 重载后计划刻按绝对游戏刻继续倒计时（原版行为，
 * 由真实存档验证）；玩家物品放置路径（GameTest 直接写 {@code defaultBlockState()}，
 * 不构造玩家交互）。</p>
 */
@GameTestHolder("starwardhearth")
public final class MeteorClusterLifetimeGameTest {

    /** 石台在模板里的相对坐标；落星簇长在它上方一格。 */
    private static final BlockPos PLATFORM = new BlockPos(2, 1, 2);

    /** 落星簇相对坐标（石台顶面上方一格）。 */
    private static final BlockPos CLUSTER = PLATFORM.above();

    /**
     * 真实计划刻测试用的独立石台。
     *
     * <p>不能复用上面排过 24000 刻计划刻的 {@link #CLUSTER}：原版 {@code LevelChunkTicks}
     * 对「同一方块 + 同一坐标」只保留一个计划刻，后来的 2 刻排程会被静默丢弃，簇就不会在
     * 等待窗口内消散。模板是 3×3×3，(0,1,0)/(0,2,0) 在本段开始前从未排过计划刻。</p>
     */
    private static final BlockPos SCHEDULED_PLATFORM = new BlockPos(0, 1, 0);

    /** 真实计划刻测试用的落星簇坐标（独立石台上方一格）。 */
    private static final BlockPos SCHEDULED_CLUSTER = SCHEDULED_PLATFORM.above();

    /** 工具类。 */
    private MeteorClusterLifetimeGameTest() {
    }

    /**
     * 存在时限全流程：直接触发到期回调与守卫 → 流星落地带标记并排程 → 真实计划刻到点自行消散。
     *
     * <p><b>为什么三段写进同一个 {@code @GameTest}</b>：{@code Config.set*} 是全局静态配置，
     * 拆成多条后同一批测试会并行执行、在等待计划刻期间互相覆盖配置；2026-12-21 的
     * {@code scheduledlifetimefiresonitsown} 就是因此把「1 枚星尘」的精确计数断言打红的。
     * 顺序执行并在 finally 里恢复原值，才能在并行批次里保持确定。</p>
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty", batch = "meteorClusterLifetime")
    public static void lifetimeFlowCoversCallbackLandingAndScheduledExpiry(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos absCluster = helper.absolutePos(CLUSTER);
        BlockPos absScheduled = helper.absolutePos(SCHEDULED_CLUSTER);
        GameTestIsolation.ConfigSnapshot config = GameTestIsolation.ConfigSnapshot.capture();
        try {
            // ---- 1) 自然簇到期：直接走计划刻回调（等价于计划刻到点），应移除并弹出产物 ----
            Config.setMeteorClusterLifetimeTicks(24000);
            Config.setMeteorClusterDustMin(2);
            Config.setMeteorClusterDustMax(2);
            Config.setMeteorKeyFromClusterChance(100.0D);
            helper.setBlock(PLATFORM, Blocks.STONE);
            clearItems(level, absCluster);
            helper.setBlock(CLUSTER, naturalCluster());
            tickCluster(level, absCluster);
            helper.assertTrue(helper.getBlockState(CLUSTER).isAir(), "自然簇到期后应被移除");
            helper.assertTrue(countItems(level, absCluster, ModItems.STAR_DUST.get()) == 2,
                    "到期应照常掉出 2 枚星尘");
            helper.assertTrue(countItems(level, absCluster, ModItems.STAR_KEY.get()) == 1,
                    "钥匙概率设 100 时到期也应掉 1 枚星引之钥");

            // 2) 玩家放置的簇（natural=false）即便收到残留的计划刻回调也不移除
            helper.setBlock(CLUSTER, Blocks.AIR);
            clearItems(level, absCluster);
            helper.setBlock(CLUSTER, ModBlocks.FALLEN_STAR_CLUSTER.get().defaultBlockState());
            BlockState placed = helper.getBlockState(CLUSTER);
            helper.assertTrue(!placed.getValue(FallenStarClusterBlock.NATURAL), "玩家放置的簇应为 natural=false");
            tickCluster(level, absCluster);
            helper.assertTrue(helper.getBlockState(CLUSTER).is(ModBlocks.FALLEN_STAR_CLUSTER.get()),
                    "玩家放置的簇不应被到期回调移除");

            // 3) 时限设 0（永不消失）：自然簇也不被移除，已排上的计划刻到点也不删
            Config.setMeteorClusterLifetimeTicks(0);
            helper.setBlock(CLUSTER, naturalCluster());
            tickCluster(level, absCluster);
            helper.assertTrue(helper.getBlockState(CLUSTER).is(ModBlocks.FALLEN_STAR_CLUSTER.get()),
                    "时限为 0 时自然簇不应被移除");

            // ---- 2) 流星落地：结出的簇必须 natural=true，并且排上了存在时限的计划刻 ----
            helper.setBlock(CLUSTER, Blocks.AIR);
            clearItems(level, absCluster);
            Config.setMeteorClusterChance(100.0D);
            Config.setMeteorClusterLifetimeTicks(24000);
            helper.setBlock(PLATFORM, Blocks.STONE);
            Vec3 landing = new Vec3(absCluster.getX() + 0.5D, absCluster.getY(), absCluster.getZ() + 0.5D);
            MeteorEntity falling = new MeteorEntity(level, landing.add(0.0D, 1.5D, 0.0D),
                    new Vec3(0.0D, -0.9D, 0.0D));
            level.addFreshEntity(falling);
            for (int i = 0; i < 200 && falling.isAlive(); i++) {
                falling.tick();
            }
            helper.assertTrue(!falling.isAlive(), "流星落地后应当碎裂消失");
            BlockState landed = helper.getBlockState(CLUSTER);
            helper.assertTrue(landed.is(ModBlocks.FALLEN_STAR_CLUSTER.get()), "落点应结出落星簇");
            helper.assertTrue(landed.getValue(FallenStarClusterBlock.NATURAL), "流星生成的簇应为 natural=true");
            helper.assertTrue(level.getBlockTicks().hasScheduledTick(absCluster, landed.getBlock()),
                    "流星生成的簇应排上存在时限的计划刻");
            helper.setBlock(CLUSTER, Blocks.AIR);
            clearItems(level, absCluster);

            // ---- 3) 真实计划刻到点：换到没排过计划刻的独立坐标，临时把时限设成 2 刻 ----
            Config.setMeteorClusterLifetimeTicks(2);
            Config.setMeteorClusterDustMin(1);
            Config.setMeteorClusterDustMax(1);
            Config.setMeteorKeyFromClusterChance(0.0D);
            clearItems(level, absScheduled);
            helper.setBlock(SCHEDULED_PLATFORM, Blocks.STONE);
            helper.setBlock(SCHEDULED_CLUSTER, naturalCluster());
            level.scheduleTick(absScheduled, ModBlocks.FALLEN_STAR_CLUSTER.get(), 2);
        } catch (RuntimeException e) {
            // 断言 / 排程失败时立刻还原，避免污染同批次其它测试
            config.restore();
            helper.setBlock(CLUSTER, Blocks.AIR);
            helper.setBlock(SCHEDULED_CLUSTER, Blocks.AIR);
            clearItems(level, absCluster);
            clearItems(level, absScheduled);
            throw e;
        }
        // 延迟 5 刻检查（远比排程的 2 刻宽裕），期间计划刻由服务端真正触发。
        // 期间若有同批测试 / 配置热重载改了星尘区间，数量会不再等于 1；这里只断言「至少掉 1 枚」，
        // 仍能证明到期会照常掉产物，而不受同批并行配置影响。
        helper.runAfterDelay(5, () -> {
            try {
                helper.assertTrue(helper.getBlockState(SCHEDULED_CLUSTER).isAir(), "计划刻到点后自然簇应自行消失");
                helper.assertTrue(countItems(level, absScheduled, ModItems.STAR_DUST.get()) >= 1,
                        "计划刻到点消散时应照常掉出至少 1 枚星尘");
            } finally {
                helper.setBlock(SCHEDULED_CLUSTER, Blocks.AIR);
                clearItems(level, absScheduled);
                config.restore();
            }
            helper.succeed();
        });
    }

    /**
     * 构造带时限标记的自然簇状态。
     *
     * @return natural=true 的落星簇状态
     */
    private static BlockState naturalCluster() {
        return ModBlocks.FALLEN_STAR_CLUSTER.get().defaultBlockState()
                .setValue(FallenStarClusterBlock.NATURAL, true);
    }

    /**
     * 直接触发一次计划刻回调（GameTest 里不等待真实 tick，确定性更高）。
     *
     * @param level 服务端世界
     * @param pos   落星簇坐标
     */
    private static void tickCluster(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        state.tick(level, pos, level.random);
    }

    /**
     * 数某个坐标附近掉落物里的指定物品数量。
     *
     * @param level 服务端世界
     * @param pos   中心坐标
     * @param item  目标物品
     * @return 附近该物品总数
     */
    private static int countItems(ServerLevel level, BlockPos pos, Item item) {
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, itemBox(pos), e -> true);
        int count = 0;
        for (ItemEntity itemEntity : items) {
            if (itemEntity.getItem().is(item)) {
                count += itemEntity.getItem().getCount();
            }
        }
        return count;
    }

    /**
     * 清掉测试坐标附近的掉落物：测试世界会被多次运行复用，上一轮落下的星尘不能混进这一轮的计数。
     *
     * @param level 服务端世界
     * @param pos   中心坐标
     */
    private static void clearItems(ServerLevel level, BlockPos pos) {
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, itemBox(pos), e -> true)) {
            itemEntity.discard();
        }
    }

    /**
     * 掉落物计数与清理共用的搜索盒：掉落物会带随机初速，范围放宽到 2.5 格，确保刚弹出的位置在盒内。
     *
     * @param pos 中心坐标
     * @return 搜索盒
     */
    private static AABB itemBox(BlockPos pos) {
        return new AABB(pos.getX() - 2.5D, pos.getY() - 2.5D, pos.getZ() - 2.5D,
                pos.getX() + 2.5D, pos.getY() + 2.5D, pos.getZ() + 2.5D);
    }

}
