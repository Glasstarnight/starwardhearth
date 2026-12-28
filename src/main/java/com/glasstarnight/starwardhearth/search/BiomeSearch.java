package com.glasstarnight.starwardhearth.search;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import javax.annotation.Nullable;

/**
 * 群系模式的“单次调用”：从一个圆心向外找最近的、属于目标群系的采样点。
 *
 * <p><b>为什么用 {@code findBiomeHorizontal}</b>：它就是原版 {@code /locate biome} 的实现，
 * 只做气候噪声采样（{@code getNoiseBiome}），**不读取、也不生成任何区块**——这与结构定位
 * “命中区块后才可能现算 structure starts”相比更便宜，也没有“单次调用偶发上百毫秒”的极端情况。
 * 代价是它返回的是“采样点”而不是“区域中心”，所以它最适合“最近的一片这类群系在哪”这种问法。</p>
 *
 * <p><b>采样高度由调用方给</b>：这个方法本身只认 {@code center} 的 y。本地档传占星仪所在高度
 * （观测设备在哪层就看哪层），深层档把同一 (x, z) 拆成几个固定深度各调一次——<b>洞穴群系就是
 * 靠换这一层才看得见的</b>，调用方把高度当圆心的一部分来管理，这里不替它决定。</p>
 *
 * <p><b>成本模型</b>：1.20.1 的这个方法按方形逐圈扫描，采样点数量约等于
 * {@code (2 × 半径 / 步长)²}。默认小圆 16 区块（256 格）+ 步长 16 格时约 1000 个采样点，
 * 一次调用约 1~3 ms；把步长调到 4 格会涨到十几毫秒——这正是
 * {@code search.biomeSamplingInterval} 存在的原因，也是任务仍然要走慢调用熔断的原因。</p>
 *
 * <p><b>为什么要固定随机源</b>：原版方法接收一个 {@link RandomSource}。若每次调用都新建一个
 * 随机源，“同一个圆心、同一个目标”两次采样可能落到不同坐标，重复搜索的去重与“同一片群系”
 * 判定就会失效。这里用「圆心坐标 + 目标 ID」派生的固定种子，保证同一输入永远得到同一结果——
 * 记录才靠得住。</p>
 */
public final class BiomeSearch {

    /** 工具类，禁止实例化。 */
    private BiomeSearch() {
    }

    /**
     * 在一个圆内找最近的、属于目标群系的采样点。
     *
     * @param level            服务端维度（只用它的群系源、气候采样器与海平面，不加载区块）
     * @param target           目标群系
     * @param center           圆心
     * @param radiusBlocks     小圆半径（格）
     * @param samplingInterval 采样步长（格，越小越精确、越贵）
     * @return 命中采样点（不可变副本）；该圆内没有目标群系时返回 {@code null}
     */
    @Nullable
    public static BlockPos findNearest(ServerLevel level, Holder<Biome> target, BlockPos center,
                                       int radiusBlocks, int samplingInterval) {
        ResourceKey<Biome> key = target.unwrapKey().orElse(null);
        if (key == null) {
            // 没有注册键的群系无法在网络 / 存档里标识，搜到了也没法记录
            return null;
        }
        BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
        // 1.20.1 的两个重载都以 Climate.Sampler 收尾：它由该维度的 RandomState 提供
        // （原版 /locate biome 走的是同一条路径）；取它是主线程上的只读操作，不加载区块
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        Pair<BlockPos, Holder<Biome>> result = source.findBiomeHorizontal(
                center.getX(),
                // 采样高度由圆心携带：本地档是占星仪所在 y，深层档是固定四层之一。
                // 1.18+ 的群系按三维噪声取值，换一层就能看到另一层世界（洞穴群系靠的就是这个）
                center.getY(),
                center.getZ(),
                Math.max(1, radiusBlocks),
                Math.max(1, samplingInterval),
                // 直接比 value 引用：两者都来自同一份群系注册表，既准确又避开额外分配
                holder -> holder.value() == target.value(),
                RandomSource.create(seedOf(center, key)),
                true,
                sampler);
        return result == null ? null : result.getFirst().immutable();
    }

    /**
     * 由「圆心 + 目标群系」派生固定随机种子。
     *
     * @param center 圆心
     * @param key    目标群系键
     * @return 种子
     */
    private static long seedOf(BlockPos center, ResourceKey<Biome> key) {
        // 混入注册键的字符串哈希，让不同群系的采样网格互不相同（同一圆心搜两种群系时坐标更自然）
        long mixed = 0x9E3779B97F4A7C15L ^ center.asLong();
        mixed ^= (long) key.location().toString().hashCode() << 17;
        return mixed;
    }
}
