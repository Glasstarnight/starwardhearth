package com.glasstarnight.starwardhearth.teleport;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Objects;

/**
 * 传送失败原因：一条动作栏翻译键 + 可选参数。
 *
 * <p><b>为什么单独成类型</b>：三种传送入口以前各自拼中文字符串（或散落翻译键）并直接发动作栏，
 * 英文客户端会看到中文，附属也无法按原因区分处理。这里把每条原因收成固定常量，发送统一走
 * {@link #send(ServerPlayer)}；翻译键写字面量，{@code check_docs} 能逐个校验键是否存在。入口之间
 * 文案不同的（例如普通传送与观星镜对跨维度的说法不同）保留各自常量，不强行合并。</p>
 */
public record TeleportFailure(String messageKey, List<Object> args) {

    /**
     * 无参数原因：绝大多数失败只有一句提示。
     *
     * @param messageKey 翻译键
     */
    public TeleportFailure(String messageKey) {
        this(messageKey, List.of());
    }

    /**
     * 复制参数列表并拒绝空键，避免调用方后续改动共享常量。
     *
     * @param messageKey 翻译键
     * @param args       翻译参数
     */
    public TeleportFailure {
        messageKey = Objects.requireNonNull(messageKey, "messageKey");
        args = List.copyOf(args);
    }

    /** 普通星核传送总开关关闭。 */
    public static final TeleportFailure STARGAZING_DISABLED =
            new TeleportFailure("message.starwardhearth.teleport.disabled");

    /** 引路星总开关关闭。 */
    public static final TeleportFailure GUIDING_DISABLED =
            new TeleportFailure("message.starwardhearth.teleport.guiding_disabled");

    /** 普通星核的目标维度解析不出来。 */
    public static final TeleportFailure DIMENSION_UNREACHABLE =
            new TeleportFailure("message.starwardhearth.teleport.dimension_unreachable");

    /** 引路星的目标维度解析不出来。 */
    public static final TeleportFailure GUIDING_DIMENSION_UNREACHABLE =
            new TeleportFailure("message.starwardhearth.teleport.guiding_dimension_unreachable");

    /** 服务器关闭跨维度传送（普通星核 / 引路星共用）。 */
    public static final TeleportFailure CROSS_DIMENSION_DENIED =
            new TeleportFailure("message.starwardhearth.teleport.cross_dimension_denied");

    /** 目标星引已不在注册表里（身份 / 坐标对不上）。 */
    public static final TeleportFailure STAR_LOST =
            new TeleportFailure("message.starwardhearth.teleport.star_lost");

    /** 玩家没有记录过这颗私有星引。 */
    public static final TeleportFailure NOT_RECORDED =
            new TeleportFailure("message.starwardhearth.teleport.not_recorded");

    /** 玩家主动忽略了这颗星。 */
    public static final TeleportFailure IGNORED =
            new TeleportFailure("message.starwardhearth.teleport.ignored");

    /** 服务器要求站在已激活星核上才能传送。 */
    public static final TeleportFailure NEED_STANDING_CORE =
            new TeleportFailure("message.starwardhearth.teleport.need_standing_core");

    /** 目标是玩家脚下这台星核。 */
    public static final TeleportFailure SAME_CORE =
            new TeleportFailure("message.starwardhearth.teleport.same_core");

    /** 目标星核方块已不在 / 身份变了（复用已有的星核失联文案）。 */
    public static final TeleportFailure TARGET_CORE_MISSING =
            new TeleportFailure("message.starwardhearth.star.core_missing");

    /** 普通星核周围找不到安全落点。 */
    public static final TeleportFailure NO_SAFE_LANDING =
            new TeleportFailure("message.starwardhearth.teleport.no_safe_landing");

    /** 引路星触地模式找不到安全落点。 */
    public static final TeleportFailure GUIDING_NO_SAFE_LANDING =
            new TeleportFailure("message.starwardhearth.teleport.guiding_no_safe_landing");

    /** 引路星高空模式找不到可投放的天空。 */
    public static final TeleportFailure GUIDING_NO_SKY_SPACE =
            new TeleportFailure("message.starwardhearth.teleport.guiding_no_sky_space");

    /** 出发星核的风味传送费用付不起。 */
    public static final TeleportFailure TOLL_INSUFFICIENT =
            new TeleportFailure("message.starwardhearth.teleport.toll_insufficient");

    /** 传送被其它模组或世界规则拦下。 */
    public static final TeleportFailure WORLD_RULE_DENIED =
            new TeleportFailure("message.starwardhearth.teleport.world_rule_denied");

    /** 观星镜总开关关闭。 */
    public static final TeleportFailure MIRROR_DISABLED =
            new TeleportFailure("message.starwardhearth.mirror.disabled");

    /** 观星传送总开关关闭（观星镜受它约束）。 */
    public static final TeleportFailure MIRROR_GAZING_DISABLED =
            new TeleportFailure("message.starwardhearth.mirror.gazing_disabled");

    /** 观星镜冷却中。 */
    public static final TeleportFailure MIRROR_COOLDOWN =
            new TeleportFailure("message.starwardhearth.mirror.cooldown");

    /** 观星镜尚未绑定星引。 */
    public static final TeleportFailure MIRROR_UNBOUND =
            new TeleportFailure("message.starwardhearth.mirror.unbound");

    /** 观星镜绑定的星引此刻不存在或身份对不上。 */
    public static final TeleportFailure MIRROR_LOST =
            new TeleportFailure("message.starwardhearth.mirror.lost");

    /** 观星镜的跨维度提示（保留它原有的较短文案）。 */
    public static final TeleportFailure MIRROR_CROSS_DIMENSION_DENIED =
            new TeleportFailure("message.starwardhearth.mirror.cross_denied");

    /** 绑定的星引对玩家不可见。 */
    public static final TeleportFailure MIRROR_INVISIBLE =
            new TeleportFailure("message.starwardhearth.mirror.invisible");

    /** 玩家已忽略绑定的那颗星。 */
    public static final TeleportFailure MIRROR_IGNORED =
            new TeleportFailure("message.starwardhearth.mirror.ignored");

    /** 玩家已经站在镜中星引上了。 */
    public static final TeleportFailure MIRROR_SAME_CORE =
            new TeleportFailure("message.starwardhearth.mirror.same");

    /** 观星镜充能耗尽后碎裂（成功传送后的提示）。 */
    public static final TeleportFailure MIRROR_SHATTERED =
            new TeleportFailure("message.starwardhearth.mirror.shattered");

    /**
     * 观星镜充能不足：带最大层数参数。
     *
     * @param maxCharge 镜子最大充能层数
     * @return 失败原因
     */
    public static TeleportFailure mirrorEmpty(int maxCharge) {
        return new TeleportFailure("message.starwardhearth.mirror.empty", List.of(maxCharge));
    }

    /**
     * 渲染成翻译文本组件。
     *
     * @return 可直接显示的文本
     */
    public Component message() {
        return Component.translatable(messageKey, args.toArray());
    }

    /**
     * 以动作栏消息发给玩家：所有传送失败提示的唯一发送口。
     *
     * @param player 接收提示的服务端玩家
     */
    public void send(ServerPlayer player) {
        player.displayClientMessage(message(), true);
    }
}
