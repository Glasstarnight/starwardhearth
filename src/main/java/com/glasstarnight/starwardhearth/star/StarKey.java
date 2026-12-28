package com.glasstarnight.starwardhearth.star;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.UUID;

/**
 * 一颗星星（星核）的**唯一标识**：星核身份 + 所在维度 + 星核坐标。
 *
 * <p><b>身份是 {@link #id}，不是坐标</b>。这是本轮的核心修正：坐标只回答“它此刻在哪儿”，
 * 回答不了“它是谁”。同一地点先后放下两台星核，坐标可能一模一样，但它们是两台完全不同的
 * 星核（新方块 = 新方块实体 = 新 UUID）。若用坐标当身份，“玩家 A 记录过的那个坐标”在星核
 * 重建后会被误认成同一颗星——A 就能凭空看见别人的私有星引，甚至传送过去。</p>
 *
 * <p><b>为什么同时带维度与坐标</b>：{@code id} 负责“认出是哪一台”，维度 + 坐标负责
 * “它在哪、我该往哪传送 / 往哪投影星点”。两者职责不同，缺一不可：</p>
 * <ul>
 *     <li>客户端缓存索引、选星锁定、传送请求、服务端校验以 {@code id} 对齐身份；</li>
 *     <li>渲染投影、落点搜索、区块预热按 {@code dimension + pos} 定位。</li>
 * </ul>
 *
 * <p>{@link #equals} 由 record 自动生成，会同时比较三个字段；因为 {@code id} 全局唯一，
 * 同一台星核的维度 + 坐标必然一致，所以“id 相同 ⇒ 同一台”成立，不会出现身份相同而位置打架的情况。</p>
 *
 * <p>坐标在构造时复制成不可变副本：{@link BlockPos} 是可变的（{@code move} 会改自身），
 * 若直接持有调用方传入的实例，后续被改动会让哈希索引失效。</p>
 *
 * @param id        星核唯一身份（随星核方块实体走，星核被破坏重建即换新）
 * @param dimension 维度 ID（如 {@code minecraft:overworld}）
 * @param pos       绑定的星核坐标（构造时复制成不可变实例）
 */
public record StarKey(UUID id, ResourceLocation dimension, BlockPos pos) {

    /**
     * 规范化构造：三个字段都不允许为空，坐标统一转成不可变副本。
     */
    public StarKey {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(dimension, "dimension");
        pos = Objects.requireNonNull(pos, "pos").immutable();
    }

    /**
     * 便于日志阅读的字符串形式（{@code 维度@坐标#身份}）。
     *
     * <p>默认的 record 输出是 {@code StarKey[id=..., dimension=..., pos=...]}，
     * 一条传送日志里出现两次就长得没法看；这里压成
     * {@code minecraft:overworld@[10, 64, 10]#1-2-3-4}（身份取 UUID 前段，够区分即可）。</p>
     *
     * @return 简短描述
     */
    @Override
    public String toString() {
        return dimension + "@" + pos.toShortString() + "#" + shortId();
    }

    /**
     * 身份 UUID 的前 8 位，仅用于日志 / 调试展示。
     *
     * @return 8 位十六进制串
     */
    public String shortId() {
        return id.toString().substring(0, 8);
    }
}
