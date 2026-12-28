package com.glasstarnight.starwardhearth.meteor;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 单个维度的流星触发规则——{@code meteor.venues} 里一行解析后的结果。
 *
 * <p>每一项都是「可选覆盖」：{@code null} 表示沿用配置里的全局值，
 * 只有维度条目里显式写了对应参数时才不为 {@code null}。这样旧配置
 * （只写 {@code 维度ID=群系1,群系2}）解析出来的规则与「全部走全局」完全等价，
 * 老存档 / 老配置文件不用改一个字。</p>
 *
 * <p>规则对象由 {@code Config} 在加载配置 / 保存地点清单时一次性构建，
 * 运行期只读；{@link MeteorSpawner} 触发判定时只查表，不做字符串解析，
 * 保证「每维度每刻一次」的开销仍是 O(1)。</p>
 *
 * @param biomes           该维度允许触发的群系集合；空集合 = 全群系（{@code *}）
 * @param windowStartTicks 时间窗起点（可选，覆盖 {@code meteor.windowStartTicks}）
 * @param windowEndTicks   时间窗终点（可选，与起点成对出现；{@code 0 / 24000} 表示全天）
 * @param chancePerRoll    每次掷骰的触发概率（可选，百分比，覆盖 {@code meteor.chancePerRoll}）
 * @param rollsPerMinute   每分钟掷骰次数（可选，覆盖 {@code meteor.rollsPerMinute}）
 * @param cooldownSeconds  该维度两次流星之间的最小间隔秒数（可选，覆盖 {@code meteor.cooldownSeconds}）
 * @param targetRadius     落点散布半径（可选，格，覆盖 {@code meteor.targetRadius}）
 */
public record MeteorRule(
        Set<ResourceLocation> biomes,
        @Nullable Integer windowStartTicks,
        @Nullable Integer windowEndTicks,
        @Nullable Double chancePerRoll,
        @Nullable Integer rollsPerMinute,
        @Nullable Integer cooldownSeconds,
        @Nullable Integer targetRadius)
{
    /** 防御性复制群系集合：规则对外只读，避免调用方改动内部集合。 */
    public MeteorRule
    {
        biomes = Set.copyOf(biomes);
    }

    /**
     * 判断该维度是否允许某个群系触发流星。
     *
     * @param biome 群系 ID
     * @return 空集合（全群系）或命中集合时返回 {@code true}
     */
    public boolean allowsBiome(ResourceLocation biome)
    {
        return biomes.isEmpty() || biomes.contains(biome);
    }

    /**
     * 判断这一条规则是否显式指定了时间窗。
     *
     * <p>解析器保证起点与终点成对写入：{@code window=always} 会写成 {@code 0 / 24000}，
     * {@code window=起:止} 会校验两端范围，所以这里只判起点是否为 {@code null} 即可。</p>
     *
     * @return 指定了时间窗返回 {@code true}，否则沿用全局窗口
     */
    public boolean hasWindow()
    {
        return windowStartTicks != null && windowEndTicks != null;
    }
}
