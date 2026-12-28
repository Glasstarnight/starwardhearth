package com.glasstarnight.starwardhearth.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 资源展示函数（{@link FlavorResource#describe(Object, FlavorDescribeContext)}）的上下文。
 *
 * <p>为什么要有上下文：同一个资源值在不同世界、不同星核位置上可能有不同说法；玩家视角的
 * 文本（例如费用按玩家算）也需要知道是谁在看。没有上下文时，附属只能把世界 / 坐标编进
 * 资源值或存死字符串。悬停框的净结果由服务端方块实体刷新时生成，那时没有具体查看者，
 * {@link #viewer()} 为 {@code null}；附属自己给某名玩家生成展示行时可以把查看者带上。</p>
 *
 * <p>所有字段都可为空：调用方可能只有其中一部分信息（例如只拿到了规则快照）。
 * 展示函数里不要假设 {@link #level()} / {@link #pos()} 一定存在。本上下文只在服务端主线程
 * 使用，用于展示，不携带客户端语言——需要多语言时请用 {@link FlavorSummaryRow} 的可翻译字段
 * 或 {@link FlavorText}。</p>
 *
 * @param level  服务端维度，可为 {@code null}
 * @param pos    星核 / 领域所在的方块坐标，可为 {@code null}
 * @param starId 星核身份，可为 {@code null}（例如未激活星核或只有位置信息时）
 * @param viewer 查看者，可为 {@code null}（悬停框刷新时没有具体查看者）
 */
public record FlavorDescribeContext(@Nullable ServerLevel level, @Nullable BlockPos pos,
                                    @Nullable UUID starId, @Nullable ServerPlayer viewer) {

    /** 没有任何上下文的空上下文。 */
    public static final FlavorDescribeContext EMPTY = new FlavorDescribeContext(null, null, null, null);

    /**
     * 只带世界 / 坐标 / 星核身份的上下文（悬停框刷新用，没有具体查看者）。
     *
     * @param level  服务端维度
     * @param pos    星核坐标
     * @param starId 星核身份，可为 {@code null}
     * @return 上下文
     */
    public static FlavorDescribeContext of(ServerLevel level, BlockPos pos, @Nullable UUID starId) {
        return new FlavorDescribeContext(level, pos, starId, null);
    }

    /**
     * 带完整字段的上下文（附属需要按玩家生成展示行时用）。
     *
     * @param level  服务端维度，可为 {@code null}
     * @param pos    方块坐标，可为 {@code null}
     * @param starId 星核身份，可为 {@code null}
     * @param viewer 查看者，可为 {@code null}
     * @return 上下文
     */
    public static FlavorDescribeContext of(@Nullable ServerLevel level, @Nullable BlockPos pos,
                                           @Nullable UUID starId, @Nullable ServerPlayer viewer) {
        return new FlavorDescribeContext(level, pos, starId, viewer);
    }
}
