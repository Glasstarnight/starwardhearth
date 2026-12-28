package com.glasstarnight.starwardhearth.star;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;

/**
 * 一颗星引的稳定度快照（纯数据）。
 *
 * <p><b>为什么需要 {@code closed} 而不是只看数值是否等于下限</b>：稳定值跌到下限后领域关闭，
 * 但只要还没用材料演变到 0 以上，它就必须一直关着——玩家若用材料只修到 -50（没越过 0），
 * 领域不能因为“高于下限”就提前打开。因此关闭是一个单独的锁存位，只在数值越过 0 时清除。</p>
 *
 * <p><b>{@code nextChangeTick} 的意义</b>：下一次自然演变 / 恶化的服务端游戏刻；{@link #NO_SCHEDULE}
 * 表示没有排定变化（已满、已平衡、停在下限或尚未启用）。关闭锁存不是停表理由：只要材料把
 * 已关闭的负值修回到下限之上，它仍会按规则继续往下掉。把它存在状态里，才能跨存档、跨区块加载
 * 按“经过了多久”补齐，而不是靠每颗星每秒轮询重算。</p>
 *
 * @param value          当前稳定值
 * @param nextChangeTick 下一次自然变化的服务端游戏刻；{@link #NO_SCHEDULE} = 不排定
 * @param closed         是否因跌至下限而关闭了领域（演变到 0 以上才会清除）
 */
public record StabilityState(double value, long nextChangeTick, boolean closed) {

    /** 没有排定自然变化（服务端游戏刻从 0 开始，负数不可能与合法时间撞上）。 */
    public static final long NO_SCHEDULE = -1L;

    /**
     * 是否还有排定的自然变化。
     *
     * @return 有排定返回 {@code true}
     */
    public boolean hasScheduledChange() {
        return nextChangeTick >= 0L;
    }

    /**
     * 写入 NBT（值 / 下次变化刻 / 关闭锁存）。
     *
     * <p>键与存档、物品携带共用同一份格式：同一段数据两处读写，搬家 / 重新激活时不会丢字段。</p>
     *
     * @param tag 目标 NBT
     */
    public void writeTo(CompoundTag tag) {
        tag.putDouble("value", value);
        tag.putLong("nextChangeTick", nextChangeTick);
        tag.putBoolean("closed", closed);
    }

    /**
     * 从 NBT 读取；没有稳定度字段时返回 {@code null}（旧存档 / 没启用过机制的星核）。
     *
     * <p>以 {@code value} 键是否存在作为判据：旧存档的星核从未写过稳定度，缺字段时不能当成
     * “稳定值为 0 且已关闭”误读；数值不是有限数（NaN / Infinity）同样视为损坏，按缺失处理。</p>
     *
     * @param tag 源 NBT；可为 {@code null}
     * @return 稳定度快照；缺失时返回 {@code null}
     */
    @Nullable
    public static StabilityState readFrom(@Nullable CompoundTag tag) {
        if (tag == null || !tag.contains("value", Tag.TAG_DOUBLE)) {
            return null;
        }
        double value = tag.getDouble("value");
        if (!Double.isFinite(value)) {
            return null;
        }
        return new StabilityState(value, tag.getLong("nextChangeTick"),
                tag.getBoolean("closed"));
    }
}
