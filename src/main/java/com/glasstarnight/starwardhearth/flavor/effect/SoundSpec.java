package com.glasstarnight.starwardhearth.flavor.effect;

import net.minecraft.resources.ResourceLocation;

/**
 * 合并后的一条音效表现（同一音效 + 同一触发点只留一条）。
 *
 * @param sound   音效 ID
 * @param volume  音量
 * @param pitch   音调
 * @param trigger 触发时机
 */
public record SoundSpec(ResourceLocation sound, float volume, float pitch,
                        PresentationTrigger trigger) {
}
