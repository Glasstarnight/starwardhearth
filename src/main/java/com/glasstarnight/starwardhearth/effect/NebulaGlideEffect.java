package com.glasstarnight.starwardhearth.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * 星云滑行（{@code nebula_glide}）：引路星「高空」落点方式给玩家的“流星形态”。
 *
 * <p><b>效果本体刻意不写 {@code applyEffectTick}</b>：1.20.1 的效果 tick 在服务端与客户端
 * 各跑一遍，直接在里面改 {@code setDeltaMovement} 会与客户端预测打架（画面一顿一顿）。
 * 下坠限速、落地移除、坠落伤害免疫全部放在服务端 {@code PlayerTickEvent} /
 * {@code LivingFallEvent}（{@code event/MeteorFormHandler}）里做，效果只承担三件事：
 * <b>存在标记、HUD 图标、计时兜底</b>。玩家按下蹲键时由客户端发包，服务端提前移除效果。</p>
 *
 * <p>类别是 {@link MobEffectCategory#BENEFICIAL}：它不是伤害，而是“你在天上飞着”的正面状态；
 * 颜色取引路星的青，方便在 HUD 上一眼认出来。</p>
 */
public class NebulaGlideEffect extends MobEffect {

    /** HUD 图标与粒子使用的主题色（青色，与引路星一致）。 */
    public static final int COLOR = 0x4CE0E0;

    /** 构造效果：正面、青色。 */
    public NebulaGlideEffect() {
        super(MobEffectCategory.BENEFICIAL, COLOR);
    }
}
