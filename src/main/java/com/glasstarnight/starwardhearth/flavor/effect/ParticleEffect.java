package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

/**
 * 表现原语：在触发点放一圈粒子。
 *
 * <p>纯服务端实现（{@code Level#sendParticles}），不需要任何客户端代码或新网络包——
 * 这正是它比“自定义渲染”便宜的地方。粒子以星核为中心、水平铺开 {@code radius} 格、
 * 抬高 {@code height} 格后向四周扩散。</p>
 *
 * <p><b>属于星核面</b>：它跟着这台星核走（激活 / 附加时播），与玩家站在哪里无关，
 * 所以由 {@code StarStats} 收，不参与领域重叠合并。</p>
 *
 * @param text    展示文本（悬停框逐条明细用）
 * @param positive 是否正面（表现类默认中性偏正面）
 * @param particle 原版 / 模组粒子 ID（解析时已校验存在）
 * @param count    单次粒子数量（按等级放大，上限 64）
 * @param radius   水平扩散半径（格）
 * @param height   相对星核中心的抬高（格）
 * @param speed    粒子速度
 * @param trigger  触发时机
 */
public record ParticleEffect(FlavorText text, boolean positive, ResourceLocation particle,
                             int count, double radius, double height, double speed,
                             PresentationTrigger trigger) implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.PARTICLE;
    }

    /** @return 数量随等级放大，悬停框追加等级符号 */
    @Override
    public boolean scalesWithLevel() {
        return true;
    }

    /** @return 纯表现，没有收益或代价 */
    @Override
    public boolean presentation() {
        return true;
    }

    /** 写进星核面累加器：数量按等级放大并夹到 64，同粒子同触发点去重。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        int scaled = Math.min(64, count * Math.max(1, level));
        merger.addParticle(new ParticleSpec(particle, scaled, radius, height, speed, trigger));
    }
}
