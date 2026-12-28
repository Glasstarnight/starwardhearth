package com.glasstarnight.starwardhearth.teleport;

import javax.annotation.Nullable;

/**
 * 三种传送入口共用的前置判定（纯逻辑，从各入口拆出）。
 *
 * <p><b>为什么只共享条件、不共享文案</b>：普通星核、引路星、观星镜的判定条件相同（总开关、跨维度、
 * 是否站在星核上、是否传送到脚下），但玩家看到的提示不同（观星镜对跨维度的说法更短）。每个方法
 * 返回调用方传入的失败常量，只把条件收在一处；入口之间改文案不会动到逻辑，改条件只改这里一次。</p>
 *
 * <p>目标维度解析（{@link StarTeleportHandler#resolveLevel}）与星核实物校验不在这里：前者依赖
 * 服务端对象，后者只在普通星核 / 观星镜路径里出现，且两条路径的拒绝原因不同。全部方法返回
 * {@code null} 表示通过。</p>
 */
public final class TeleportGate {

    /** 工具类，禁止实例化。 */
    private TeleportGate() {
    }

    /**
     * 某个传送入口的总开关：关闭时返回入口自己的提示。
     *
     * @param enabled  总开关值
     * @param disabled 关闭时使用的失败原因
     * @return 关闭时返回 {@code disabled}；开启时返回 {@code null}
     */
    @Nullable
    public static TeleportFailure checkEnabled(boolean enabled, TeleportFailure disabled) {
        return enabled ? null : disabled;
    }

    /**
     * 跨维度传送的服务器开关。
     *
     * @param crossDimension 本次传送是否跨维度
     * @param allowed        服务器是否开启跨维度传送
     * @param denied         被拒绝时使用的失败原因
     * @return 跨维度且被禁止时返回 {@code denied}；其余返回 {@code null}
     */
    @Nullable
    public static TeleportFailure checkCrossDimension(boolean crossDimension, boolean allowed,
                                                      TeleportFailure denied) {
        return crossDimension && !allowed ? denied : null;
    }

    /**
     * “传送要求站在已激活星核上”的开关校验；观星镜不调用这一条。
     *
     * @param required      是否要求站桩
     * @param standingOnCore 玩家此刻是否站在已激活星核上
     * @param missing       不满足时使用的失败原因
     * @return 要求站桩但没站着时返回 {@code missing}；其余返回 {@code null}
     */
    @Nullable
    public static TeleportFailure checkStandingCore(boolean required, boolean standingOnCore,
                                                    TeleportFailure missing) {
        return required && !standingOnCore ? missing : null;
    }

    /**
     * 拒绝传送到自己正站着的星核（观星镜与观星长按共用；引路星目标不是星核，不适用）。
     *
     * @param sameTarget 目标是否就是脚下这台星核
     * @param denied     被拒绝时使用的失败原因
     * @return 命中自身时返回 {@code denied}；其余返回 {@code null}
     */
    @Nullable
    public static TeleportFailure checkSameCore(boolean sameTarget, TeleportFailure denied) {
        return sameTarget ? denied : null;
    }
}
