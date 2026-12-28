package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * 配置界面里的整数输入框（第五种控件，替代滑条用于“输入具体数字”）。
 *
 * <p>为什么单独做一种控件：搜索半径这类数值跨度极大（几百到一百万格），滑条会把
 * 大部分区间挤成几个像素、根本拖不准；输入框让玩家直接敲数字，所见即所得。</p>
 *
 * <p>行为约定：</p>
 * <ul>
 *     <li>只接受数字（{@link EditBox#setFilter}），最长 9 位（覆盖 1,000,000 上限，
 *         见 {@link StarwardConfigValues#MAX_DIGITS}）；下界为负时额外允许一个前导负号
 *         （否则 -200 这类配置项在界面里无法改成其他负数）；</li>
 *     <li>输入过程中实时把**夹取后的值**写进配置，保证配置里永远没有越界值；
 *         文本本身不强制改写，避免玩家敲 “5” 时被立刻改成下限而打断输入；</li>
 *     <li>回车提交、失焦提交（由 {@link StarwardConfigScreen} 在点击别处 / 关闭界面时调用
 *         {@link #commit()}）：提交时才把文本回写成夹取后的值，视觉上“补齐”到合法数字。</li>
 * </ul>
 */
public class ConfigTextField extends EditBox
{
    /** 合法下界。 */
    private final int min;

    /** 合法上界。 */
    private final int max;

    /** 读当前值（配置静态字段）。 */
    private final IntSupplier getter;

    /** 写新值（Config.setXxx）。 */
    private final IntConsumer setter;

    /**
     * 构造整数输入框。
     *
     * @param font   字体（由 ConfigOption 从 Minecraft 取）
     * @param x      左边界（内容坐标）
     * @param y      上边界（内容坐标）
     * @param width  宽度
     * @param height 高度
     * @param min    合法下界
     * @param max    合法上界
     * @param getter 读当前值
     * @param setter 写新值
     */
    public ConfigTextField(Font font, int x, int y, int width, int height,
                           int min, int max, IntSupplier getter, IntConsumer setter)
    {
        super(font, x, y, width, height, Component.empty());
        this.min = min;
        this.max = max;
        this.getter = getter;
        this.setter = setter;

        boolean signed = min < 0;
        this.setMaxLength(signed ? StarwardConfigValues.MAX_DIGITS + 1 : StarwardConfigValues.MAX_DIGITS);
        this.setFilter(signed ? StarwardConfigValues::acceptsSignedIntInput
                : StarwardConfigValues::acceptsIntInput);
        // 先写初值、再挂 responder：setValue 不应触发一次“回写配置”
        this.setValue(String.valueOf(getter.getAsInt()));
        this.setResponder(this::onTextChanged);
    }

    /**
     * 输入变化：解析后夹取并写入配置。
     *
     * <p>空串 / 非法输入时退回当前配置值——玩家清空准备重敲时不会把配置写成 0。</p>
     *
     * @param text 输入框当前文本
     */
    private void onTextChanged(String text)
    {
        this.setter.accept(StarwardConfigValues.clampInt(text, this.getter.getAsInt(), this.min, this.max));
    }

    /**
     * 提交输入：夹取到合法范围、回写文本、写入配置。
     *
     * <p>回车、失焦、关闭界面三条路径都会走到这里，所以不存在“输入了但没生效”的情况。</p>
     */
    public void commit()
    {
        int value = StarwardConfigValues.clampInt(this.getValue(), this.getter.getAsInt(), this.min, this.max);
        this.setValue(String.valueOf(value));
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
