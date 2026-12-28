package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * 算法找到的一个候选结果。
 *
 * @param pos   命中坐标（会被核心校验在目标半径内）
 * @param hitId 实际命中的目标 ID；结构模式下是具体的结构 ID，缺省（{@code null}）时核心按
 *              请求里的目标 ID 处理
 */
public record SearchHit(BlockPos pos, @Nullable ResourceLocation hitId) {

    /**
     * 规范化构造：坐标不能为空且保存不可变副本。
     */
    public SearchHit {
        pos = Objects.requireNonNull(pos, "pos").immutable();
    }
}
