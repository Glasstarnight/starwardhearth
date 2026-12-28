package com.glasstarnight.starwardhearth.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * 重力絮乱（{@code gravity_disorder}）：引星失谐给玩家的负面状态（可选，默认关闭）。
 *
 * <p><b>效果本体仍然刻意留空</b>——它只承担三件事：<b>存在标记、HUD 图标、计时</b>。
 * 真正的规则拆在两侧，都不在 {@link MobEffect} 里：</p>
 * <ul>
 *     <li>服务端 {@code event/GravityDisorderHandler}：效果<b>从无到有</b>时掷一次最终重力倍率
 *         （默认 0.5~1.5 倍，幅度可配），并把倍率同步给本人；</li>
 *     <li>客户端 {@code client/GravityDisorderClient}：每个 tick 在 {@code travel} 之前补一个
 *         速度差额，等效 h 倍重力（1.20.1 没有重力属性，物理只能这样做）。</li>
 * </ul>
 *
 * <p><b>为什么不用 {@code applyEffectTick}</b>：1.20.1 的效果 tick 在服务端与客户端各跑一遍，
 * 两端同时改 {@code setDeltaMovement} 会与客户端预测互相拉扯；而且倍率每次随机、是浮点数，
 * {@code MobEffectInstance} 的原版同步只带整数 {@code amplifier}（HUD 会显示成效果等级），
 * 塞不下 0.5~1.5，所以规则与同步都必须放在效果类之外。</p>
 *
 * <p>类别是 {@link MobEffectCategory#HARMFUL}：它是错误传送的惩罚，不是增益。
 * 图标当前是占位图（`textures/mob_effect/gravity_disorder.png`）。</p>
 */
public class GravityDisorderEffect extends MobEffect {

    /** HUD 图标的主题色（深紫：与“失衡 / 不安定”的语义对上，也区别于星云滑行的青）。 */
    public static final int COLOR = 0x6B4CA8;

    /** 构造效果：负面、深紫。 */
    public GravityDisorderEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
    }
}
