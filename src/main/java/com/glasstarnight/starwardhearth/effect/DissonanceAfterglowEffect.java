package com.glasstarnight.starwardhearth.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * 失谐余温（{@code dissonance_afterglow}）：引星失谐累积下来的状态。
 *
 * <p><b>效果本体仍然刻意留空</b>——它只承担三件事：<b>存在标记、HUD 图标、计时</b>，
 * 等级由原版整数 {@code amplifier} 表示（0 = I 级，不封顶）。真正的规则拆在两侧，
 * 都不在 {@link MobEffect} 里：</p>
 * <ul>
 *     <li>服务端 {@code teleport/StarTeleportHandler#applyDissonance}：失谐时按<b>当前等级</b>
 *         扣血，随后把等级 +1 并刷新时长（没有余温时按 0 级计，所以第一次失谐只升到 I 级）；</li>
 *     <li>服务端 {@code event/DissonanceAfterglowHandler}：自然到期且等级大于 I 时，补上
 *         低一级的效果并重新计时；拥有余温时受到的 {@code meteor_strike} 伤害也会乘以
 *         当前余温等级（伤害类型不变）。</li>
 * </ul>
 *
 * <p>为什么规则不写进 {@code applyEffectTick}：1.20.1 的效果 tick 在服务端与客户端各跑一遍，
 * 规则放外面才能保证只结算一次（与 {@link GravityDisorderEffect} 同一套理由）。</p>
 */
public class DissonanceAfterglowEffect extends MobEffect {

    /** HUD 图标的主题色（灰紫：与重力絮乱的深紫区分）。 */
    public static final int COLOR = 0x8A6E9E;

    /** 构造效果：负面、灰紫。 */
    public DissonanceAfterglowEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
    }
}
