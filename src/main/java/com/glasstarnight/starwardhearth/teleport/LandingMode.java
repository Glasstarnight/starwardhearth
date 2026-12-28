package com.glasstarnight.starwardhearth.teleport;

import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/**
 * 引路星的**落点方式**。
 *
 * <p>两种模式解决的是“占星仪搜到的坐标是别人的世界结构，直接落到坐标上可能悬空 / 埋进方块”这件事：</p>
 * <ul>
 *     <li>{@link #GROUND}（触地）：从目标地点附近的高空自上而下检测，找到第一处“脚与头可通行、
 *         脚下有实心支撑、不在危险方块里”的位置，把玩家直接投放进去——像投石机把玩家丢到地面；</li>
 *     <li>{@link #SKY}（高空）：把玩家送到目标地点正上方的天空里，获得「星云滑行」效果，
 *         以流星形态**竖直**坠落；按下蹲键可以主动解除流星形态，并免疫那一次坠落伤害。</li>
 * </ul>
 *
 * <p>模式记在**每一颗引路星自己的记录**里（生成时在占星仪界面选择），因此同一位玩家
 * 不同时期生成的引路星可以各用一种落法；“同时只能存在一颗”的顶替规则不受影响。</p>
 */
public enum LandingMode {

    /** 触地：自上而下找到安全落点后直接投放。 */
    GROUND((byte) 0, "screen.starwardhearth.astrolabe.landing.ground",
            "hud.starwardhearth.landing.ground",
            "screen.starwardhearth.astrolabe.landing.ground.tooltip"),

    /** 高空：送到目标上空，以流星形态坠落。 */
    SKY((byte) 1, "screen.starwardhearth.astrolabe.landing.sky",
            "hud.starwardhearth.landing.sky",
            "screen.starwardhearth.astrolabe.landing.sky.tooltip");

    /** 网络与存档里使用的稳定编号（不要随意改动，旧存档按它还原）。 */
    private final byte id;

    /** 生成界面上按钮文本的翻译键（带“落点：”前缀）。 */
    private final String labelKey;

    /** 只表示落法本身的名词翻译键（“触地 / 高空”，用于提示与日志拼接）。 */
    private final String nameKey;

    /** 按钮悬停说明的翻译键。 */
    private final String tooltipKey;

    LandingMode(byte id, String labelKey, String nameKey, String tooltipKey) {
        this.id = id;
        this.labelKey = labelKey;
        this.nameKey = nameKey;
        this.tooltipKey = tooltipKey;
    }

    /**
     * 稳定编号。
     *
     * @return 0 = 触地，1 = 高空
     */
    public byte id() {
        return id;
    }

    /**
     * 按编号还原模式（认不出的编号一律按触地处理，避免旧包 / 坏存档把玩家丢到高空）。
     *
     * @param id 编号
     * @return 落点模式
     */
    public static LandingMode byId(byte id) {
        return id == SKY.id ? SKY : GROUND;
    }

    /**
     * 空值 / 未知值兜底。
     *
     * @param mode 模式，可为 {@code null}
     * @return 非空模式（默认触地）
     */
    public static LandingMode orDefault(@Nullable LandingMode mode) {
        return mode == null ? GROUND : mode;
    }

    /**
     * 在两种模式之间循环（界面按钮用）。
     *
     * @return 另一种模式
     */
    public LandingMode next() {
        return this == GROUND ? SKY : GROUND;
    }

    /**
     * 按钮文本（如“落点：触地”）。
     *
     * @return 文本组件
     */
    public Component displayName() {
        return Component.translatable(labelKey);
    }

    /**
     * 落法本身的名词（“触地 / 高空”），用于提示与日志拼接，避免出现“落点：落点：触地”。
     *
     * @return 文本组件
     */
    public Component shortName() {
        return Component.translatable(nameKey);
    }

    /**
     * 按钮悬停说明。
     *
     * @return 文本组件
     */
    public Component tooltip() {
        return Component.translatable(tooltipKey);
    }
}
