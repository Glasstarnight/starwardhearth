package com.glasstarnight.starwardhearth.flavor.effect;

import com.glasstarnight.starwardhearth.api.FlavorText;
import net.minecraft.resources.ResourceLocation;

/**
 * 表现原语：在触发点播一个音效。
 *
 * <p>走原版 {@code Level#playSound}，同样不需要客户端代码。音量 / 音调可调，
 * 不会随等级变化——音效的“强弱”很难靠等级做得自然，保持固定更稳。</p>
 *
 * <p><b>属于星核面</b>：与位置无关，由 {@code StarStats} 收。</p>
 *
 * @param text    展示文本
 * @param positive 是否正面
 * @param sound   音效 ID（解析时已校验存在）
 * @param volume  音量（0 ~ 4）
 * @param pitch   音调（0.5 ~ 2）
 * @param trigger 触发时机
 */
public record SoundEffect(FlavorText text, boolean positive, ResourceLocation sound,
                          float volume, float pitch, PresentationTrigger trigger)
        implements FlavorEffect {

    /** @return 数据包里的原语名 */
    @Override
    public FlavorEffectKind kind() {
        return FlavorEffectKind.SOUND;
    }

    /** @return 音效不随等级变化，悬停框不追加符号 */
    @Override
    public boolean scalesWithLevel() {
        return false;
    }

    /** @return 纯表现，没有收益或代价 */
    @Override
    public boolean presentation() {
        return true;
    }

    /** 写进星核面累加器：同音效同触发点去重，音量 / 音调取较大值。 */
    @Override
    public void merge(int level, FlavorMerger merger) {
        merger.addSound(new SoundSpec(sound, volume, pitch, trigger));
    }
}
