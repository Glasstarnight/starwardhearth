package com.glasstarnight.starwardhearth.flavor.effect;

import net.minecraft.resources.ResourceLocation;

/**
 * 合并后的一条粒子表现（同一粒子 + 同一触发点只留一条）。
 *
 * <p>从 {@code StarStats} 里拆出来单独成 record：{@link FlavorMerger} 需要引用它，
 * 而合并槽位属于 {@code flavor.effect} 包——留在容器内部会让依赖方向拧过来。</p>
 *
 * @param particle 粒子 ID
 * @param count    单次数量（已按等级放大并夹到 64）
 * @param radius   水平扩散半径
 * @param height   相对星核中心的抬高
 * @param speed    粒子速度
 * @param trigger  触发时机
 */
public record ParticleSpec(ResourceLocation particle, int count, double radius, double height,
                           double speed, PresentationTrigger trigger) {
}
