package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/**
 * 配置界面里的小数输入框（给跨度大、滑条拖不准的数值用）。
 *
 * <p>与 {@link ConfigTextField} 同样的交互约定：输入过程中只有解析成功才把夹取后的值写进
 * 配置，非法 / 半截文本退回当前值；回车或失焦提交时把文本回写成规范化后的数字。
 * 这里允许最多一个小数点，下界为负时额外允许前导负号。</p>
 */
public class ConfigDecimalField extends EditBox
{
    /** 合法下界。 */
    private final double min;

    /** 合法上界。 */
    private final double max;

    /** 读当前值（配置静态字段）。 */
    private final DoubleSupplier getter;

    /** 写新值（Config.setXxx）。 */
    private final DoubleConsumer setter;

    /**
     * 构造小数输入框。
     *
     * @param font   字体
     * @param x      左边界（内容坐标）
     * @param y      上边界（内容坐标）
     * @param width  宽度
     * @param height 高度
     * @param min    合法下界
     * @param max    合法上界
     * @param getter 读当前值
     * @param setter 写新值
     */
    public ConfigDecimalField(Font font, int x, int y, int width, int height,
                              double min, double max, DoubleSupplier getter, DoubleConsumer setter)
    {
        super(font, x, y, width, height, Component.empty());
        this.min = min;
        this.max = max;
        this.getter = getter;
        this.setter = setter;

        boolean signed = min < 0.0D;
        this.setMaxLength(StarwardConfigValues.MAX_DIGITS + (signed ? 2 : 1));
        this.setFilter(text -> StarwardConfigValues.acceptsDecimalInput(text, signed));
        // 先写初值、再挂 responder：setValue 不应触发一次“回写配置”
        this.setValue(StarwardConfigValues.formatDecimal(getter.getAsDouble()));
        this.setResponder(this::onTextChanged);
    }

    /**
     * 输入变化：解析后夹取并写入配置；非法 / 半截输入退回当前配置值。
     *
     * @param text 输入框当前文本
     */
    private void onTextChanged(String text)
    {
        this.setter.accept(StarwardConfigValues.clampDecimal(
                text, this.getter.getAsDouble(), this.min, this.max));
    }

    /**
     * 提交输入：夹取到合法范围、回写规范化文本、写入配置。
     */
    public void commit()
    {
        double value = StarwardConfigValues.clampDecimal(
                this.getValue(), this.getter.getAsDouble(), this.min, this.max);
        this.setValue(StarwardConfigValues.formatDecimal(value));
        this.setter.accept(value);
    }

    /**
     * 键盘输入：回车等价于提交，其余交给父类。
     *
     * @param keyCode   键码
     * @param scanCode  扫描码
     * @param modifiers 修饰键
     * @return 是否已消费
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers)
    {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
        {
            this.commit();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
