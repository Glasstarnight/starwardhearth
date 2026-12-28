package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.DoubleConsumer;

/**
 * 配置界面里的数值滑条（原版 {@link AbstractSliderButton} 的最小改造）。
 *
 * <p>与其它自制配置界面最大的不同：本类**不保存状态**，拖动时直接回调
 * {@link ConfigOption} 给的写入器（也就是 {@code Config.setXxx}），显示值每次都从
 * “滑条位置 → 数值（按步长吸附、夹到上下限）”现算。这样界面永远和配置的真实值一致，
 * 不会出现“滑条显示 3、实际是 4”的两套状态。</p>
 *
 * <p>视觉完全是原版滑条：没有自制贴图与配色，和原版选项界面同一观感。显示文字只放
 * “数值 + 单位”（如“2.5 秒”），左侧的名称由 {@link StarwardConfigScreen} 单独绘制。</p>
 */
public class ConfigSlider extends AbstractSliderButton
{
    /** 允许的最小值。 */
    private final double min;

    /** 允许的最大值。 */
    private final double max;

    /** 步长（0.1 表示按一位小数吸附，1 表示只能取整数）。 */
    private final double step;

    /** 是否只取整数（粒子数、层数这类）。 */
    private final boolean integer;

    /** 单位翻译键（{@code %1$s 秒} 这种），为 {@code null} 表示不带单位。 */
    private final String unitKey;

    /** 数值变化时的回调（内部即 {@code Config.setXxx}）。 */
    private final DoubleConsumer onChange;

    /**
     * 构造数值滑条。
     *
     * @param x       控件左边界
     * @param y       控件上边界（内容坐标）
     * @param width   控件宽度
     * @param height  控件高度
     * @param value   初始值
     * @param min     最小值
     * @param max     最大值
     * @param step    步长
     * @param integer 是否只取整数
     * @param unitKey 单位翻译键，可为 {@code null}
     * @param onChange 数值变化回调
     */
    public ConfigSlider(int x, int y, int width, int height, double value,
                        double min, double max, double step, boolean integer,
                        String unitKey, DoubleConsumer onChange)
    {
        // 原版滑条的内部值是 0~1 的比例，这里把实际值换算成比例再交给父类
        super(x, y, width, height, Component.empty(), StarwardConfigValues.normalize(value, min, max));
        this.min = min;
        this.max = max;
        this.step = step;
        this.integer = integer;
        this.unitKey = unitKey;
        this.onChange = onChange;
        // 父类构造不保证会刷新文案，这里自己刷一次，保证首帧就是正确数值
        this.updateMessage();
    }

    /**
     * 当前滑条对应的实际数值：比例 → 原始值 → 按步长吸附 → 夹到上下限。
     *
     * @return 可以直接写进配置的数值
     */
    public double numericValue()
    {
        return StarwardConfigValues.sliderValue(this.value, this.min, this.max, this.step, this.integer);
    }

    /** 拖动 / 点击时把新数值写进配置（父类在每次数值变化后自动调用）。 */
    @Override
    protected void applyValue()
    {
        if (this.onChange != null)
        {
            this.onChange.accept(this.numericValue());
        }
    }

    /** 刷新滑条上的文字：“数值 + 单位”。 */
    @Override
    protected void updateMessage()
    {
        String text = StarwardConfigValues.formatSliderValue(this.numericValue(), this.step, this.integer);
        this.setMessage(this.unitKey == null
                ? Component.literal(text)
                : Component.translatable(this.unitKey, text));
    }
}
