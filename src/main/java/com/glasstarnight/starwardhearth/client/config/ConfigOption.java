package com.glasstarnight.starwardhearth.client.config;

import com.glasstarnight.starwardhearth.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * 配置界面里的一行“配置项”模型（{@link ConfigNode} 的两种实现之一，另一种是可折叠栏目
 * {@link ConfigGroup}）。
 *
 * <p>一个配置项自带四样东西：名称翻译键、说明翻译键、读写回调、取值范围。界面只管按
 * {@link StarwardConfigSchema} 给的顺序排布，**不认识任何具体配置**——要加新选项只需在
 * schema 里加一行，界面代码不用动。</p>
 *
 * <p>翻译键按配置路径自动拼：路径 {@code stargazing.teleport.holdSeconds} 对应
 * {@code config.starwardhearth.stargazing.teleport.holdSeconds}（名称）与同键加
 * {@code .tooltip}（鼠标悬停说明）。</p>
 */
public interface ConfigOption extends ConfigNode
{
    /** 名称翻译键（画在行左侧）。 */
    String labelKey();

    /** 说明翻译键（鼠标悬停时显示）。 */
    String descriptionKey();

    /**
     * 行名称（画在左侧的组件）。
     *
     * <p>默认由 {@link #labelKey()} 翻译得到；名称由数据决定的条目可以覆盖本方法。</p>
     *
     * @return 名称组件
     */
    default Component label()
    {
        return Component.translatable(labelKey());
    }

    /**
     * 行说明（鼠标悬停显示的组件）。
     *
     * <p>默认由 {@link #descriptionKey()} 翻译得到；带参数的说明可以覆盖本方法。</p>
     *
     * @return 说明组件
     */
    default Component description()
    {
        return Component.translatable(descriptionKey());
    }

    /**
     * 把本项展开成若干实际显示的行。
     *
     * <p>绝大多数配置项就是它自己（默认实现）。需要按运行期数据展开成多行的条目
     * 可以覆盖本方法——界面因此完全不需要知道“哪些行是动态的”。</p>
     *
     * @return 实际排布的行（顺序即显示顺序）
     */
    default List<ConfigOption> expand()
    {
        return List.of(this);
    }

    /**
     * 本项展开前是否要额外插一行“分组小标题”。
     *
     * <p>展开成多行的条目可能需要一个小标题，免得那些行看起来像零散选项。返回
     * {@code true} 时界面会在这一组**上方**插一行缩进的灰字，文案取自
     * {@code <path>.group}。</p>
     *
     * @return 需要小标题返回 {@code true}（默认不需要）
     */
    default boolean hasGroupHeader()
    {
        return false;
    }

    /**
     * 创建本项对应的控件（开关按钮、数值滑条或颜色循环按钮）。
     *
     * @param x      控件左边界（屏幕坐标）
     * @param y      控件上边界（内容坐标，渲染时整体按滚动量平移）
     * @param width  控件宽度
     * @param height 控件高度
     * @return 新控件
     */
    AbstractWidget createWidget(int x, int y, int width, int height);

    /**
     * 由配置路径拼出名称翻译键。
     *
     * @param path 配置路径，如 {@code starfield.layers}
     * @return 名称翻译键
     */
    static String labelKeyOf(String path)
    {
        return "config.starwardhearth." + path;
    }

    /**
     * 布尔开关（右侧一颗“开 / 关”按钮，点击翻转）。
     *
     * @param path   配置路径
     * @param getter 读当前值
     * @param setter 写新值（内部即 {@code Config.setXxx}）
     * @return 配置项
     */
    static ConfigOption toggle(String path, BooleanSupplier getter, Consumer<Boolean> setter)
    {
        return new Toggle(path, getter, setter);
    }

    /**
     * 布尔开关，但按钮上写的是两个状态各自的名字，而不是“开 / 关”。
     *
     * <p>有些开关的两个状态对玩家是有名字的（比如星点版式：方块星星 / 精灵星星），
     * 写成“开 / 关”等于让玩家自己猜哪边是哪边——按钮上直接写名字，点之前就知道切过去是什么样。
     * 不走这个重载的开关仍然是“开 / 关”。</p>
     *
     * @param path    配置路径
     * @param getter  读当前值
     * @param setter  写新值（内部即 {@code Config.setXxx}）
     * @param onKey   开关为 true 时的按钮文案键
     * @param offKey  开关为 false 时的按钮文案键
     * @return 配置项
     */
    static ConfigOption toggle(String path, BooleanSupplier getter, Consumer<Boolean> setter,
                               String onKey, String offKey)
    {
        return new Toggle(path, getter, setter, onKey, offKey);
    }

    /**
     * 整数滑条（粒子数、层数、像素半径这类只能取整数的配置）。
     *
     * @param path   配置路径
     * @param min    最小值
     * @param max    最大值
     * @param unitKey 单位翻译键，可为 {@code null}
     * @param getter 读当前值
     * @param setter 写新值
     * @return 配置项
     */
    static ConfigOption integer(String path, int min, int max, String unitKey,
                                IntSupplier getter, IntConsumer setter)
    {
        return new Ranged(path, min, max, 1.0D, true, unitKey,
                () -> (double) getter.getAsInt(),
                value -> setter.accept((int) Math.round(value)));
    }

    /**
     * 小数滑条（秒数、角度、倍率这类允许小数的配置）。
     *
     * @param path    配置路径
     * @param min     最小值
     * @param max     最大值
     * @param step    步长（决定吸附精度与显示的小数位）
     * @param unitKey 单位翻译键，可为 {@code null}
     * @param getter  读当前值
     * @param setter  写新值
     * @return 配置项
     */
    static ConfigOption decimal(String path, double min, double max, double step, String unitKey,
                                DoubleSupplier getter, DoubleConsumer setter)
    {
        return new Ranged(path, min, max, step, false, unitKey, getter, setter);
    }

    /**
     * 颜色选择（预设色板，点一下切到下一色）。
     *
     * <p>颜色本质上是三个 0~255 的数，滑条与开关都表达不了，所以这里单独做一种控件：
     * 按钮文字显示当前颜色名（正好是某个预设时）或 {@code #RRGGBB}（手工改过配置文件时）。
     * 想要任意颜色不必受预设限制——直接改 toml 里的十六进制即可，界面会如实显示。</p>
     *
     * @param path   配置路径
     * @param getter 读当前颜色（0xRRGGBB）
     * @param setter 写新颜色（0xRRGGBB）
     * @return 配置项
     */
    static ConfigOption palette(String path, IntSupplier getter, IntConsumer setter)
    {
        return new Palette(path, getter, setter);
    }

    /**
     * 动作按钮（不对应某个具体数值，点击后执行一段回调，如“打开流星地点编辑屏”）。
     *
     * <p>与开关 / 滑条不同，动作按钮不读写配置值——它只是一行“名称 + 按钮”的入口。
     * 名称与悬停说明仍按配置路径取翻译键（{@code config.starwardhearth.<路径>} 与
     * 同名 {@code .tooltip}），按钮上的文字由调用方给定。</p>
     *
     * @param path    配置路径（用于拼名称 / 说明翻译键）
     * @param text    按钮文字（每次渲染前求值，可显示动态状态）
     * @param onPress 点击回调
     * @return 配置项
     */
    static ConfigOption actionButton(String path, Supplier<Component> text, Runnable onPress)
    {
        return new ActionButton(path, text, onPress);
    }

    /**
     * 整数输入框（第五种控件，替代滑条用于“必须输入具体数字”的配置）。
     *
     * <p>搜索半径这类跨度极大的数值用滑条很难拖准，输入框让玩家直接敲数字；
     * 只接受数字、回车或失焦提交，越界值会被夹取到 {@code min~max}。</p>
     *
     * @param path   配置路径
     * @param min    最小值
     * @param max    最大值
     * @param getter 读当前值
     * @param setter 写新值
     * @return 配置项
     */
    static ConfigOption intField(String path, int min, int max, IntSupplier getter, IntConsumer setter)
    {
        return new IntField(path, min, max, getter, setter);
    }

    /**
     * 小数输入框（跨度大、滑条拖不准的小数配置用）。
     *
     * @param path   配置路径
     * @param min    最小值
     * @param max    最大值
     * @param getter 读当前值
     * @param setter 写新值
     * @return 配置项
     */
    static ConfigOption decimalField(String path, double min, double max,
                                     DoubleSupplier getter, DoubleConsumer setter)
    {
        return new DecimalField(path, min, max, getter, setter);
    }

    /**
     * 布尔开关的实现：按钮文字直接显示当前状态，点一下就翻转并立刻写进配置。
     */
    final class Toggle implements ConfigOption
    {
        /** 开关打开时的按钮文案键。 */
        private static final String ON_KEY = "screen.starwardhearth.config.on";

        /** 开关关闭时的按钮文案键。 */
        private static final String OFF_KEY = "screen.starwardhearth.config.off";

        private final String path;

        private final BooleanSupplier getter;

        private final Consumer<Boolean> setter;

        /** 自定义的“开”文案键；为 null 表示沿用通用的“开 / 关”。 */
        private final String onKey;

        /** 自定义的“关”文案键；为 null 表示沿用通用的“开 / 关”。 */
        private final String offKey;

        Toggle(String path, BooleanSupplier getter, Consumer<Boolean> setter)
        {
            this(path, getter, setter, null, null);
        }

        Toggle(String path, BooleanSupplier getter, Consumer<Boolean> setter,
               String onKey, String offKey)
        {
            this.path = path;
            this.getter = getter;
            this.setter = setter;
            this.onKey = onKey;
            this.offKey = offKey;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return Button.builder(stateText(this.getter.getAsBoolean()), button -> {
                // 状态从 getter 读而不是从按钮文字反推，保证与配置真实值一致
                boolean newValue = !this.getter.getAsBoolean();
                this.setter.accept(newValue);
                button.setMessage(stateText(newValue));
            }).bounds(x, y, width, height).build();
        }

        /**
         * 生成按钮文案：没给自定义键就写“开 / 关”，给了就写两个状态各自的名字。
         *
         * @param value 当前状态
         * @return 按钮文字
         */
        private Component stateText(boolean value)
        {
            if (this.onKey != null && this.offKey != null)
            {
                return Component.translatable(value ? this.onKey : this.offKey);
            }
            return Component.translatable(value ? ON_KEY : OFF_KEY);
        }
    }

    /**
     * 数值滑条的实现：把读写回调与取值范围交给 {@link ConfigSlider}。
     */
    final class Ranged implements ConfigOption
    {
        private final String path;

        private final double min;

        private final double max;

        private final double step;

        private final boolean integer;

        private final String unitKey;

        private final DoubleSupplier getter;

        private final DoubleConsumer setter;

        Ranged(String path, double min, double max, double step, boolean integer, String unitKey,
               DoubleSupplier getter, DoubleConsumer setter)
        {
            this.path = path;
            this.min = min;
            this.max = max;
            this.step = step;
            this.integer = integer;
            this.unitKey = unitKey;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return new ConfigSlider(x, y, width, height, this.getter.getAsDouble(),
                    this.min, this.max, this.step, this.integer, this.unitKey, this.setter);
        }
    }

    /**
     * 颜色选择的实现：按钮显示“当前色”，点一下循环到 {@link Config#STAR_COLOR_PRESETS} 的下一色。
     *
     * <p>与开关一样，状态只从 getter 读、不缓存——配置文件被外部改动后重开界面，
     * 按钮显示的就是真实值。</p>
     */
    final class Palette implements ConfigOption
    {
        /** 颜色名翻译键的前缀（后接预设短名，如 {@code ...color.red}）。 */
        private static final String COLOR_KEY_PREFIX = "config.starwardhearth.color.";

        private final String path;

        private final IntSupplier getter;

        private final IntConsumer setter;

        Palette(String path, IntSupplier getter, IntConsumer setter)
        {
            this.path = path;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return Button.builder(colorText(this.getter.getAsInt()), button -> {
                int next = nextColor(this.getter.getAsInt());
                this.setter.accept(next);
                button.setMessage(colorText(next));
            }).bounds(x, y, width, height).build();
        }

        /**
         * 生成按钮文案：当前值正好是某个预设时显示颜色名，否则显示 {@code #RRGGBB}。
         *
         * <p>显示十六进制的意义：玩家在配置文件里手写了任意颜色后，界面不会假装它是
         * 某个预设，而是如实给出色值——点一下才会从这个自定义色跳到第一个预设。</p>
         *
         * @param rgb 当前颜色（0xRRGGBB）
         * @return 按钮文字
         */
        private static Component colorText(int rgb)
        {
            for (Config.StarColorPreset preset : Config.STAR_COLOR_PRESETS)
            {
                if (preset.rgb() == rgb)
                {
                    return Component.translatable(COLOR_KEY_PREFIX + preset.name());
                }
            }
            return Component.literal(String.format("#%06X", rgb & 0xFFFFFF));
        }

        /**
         * 求下一个预设颜色（到末尾后回到第一个）。
         *
         * @param current 当前颜色
         * @return 下一个预设的 0xRRGGBB；当前是自定义色时返回第一个预设
         */
        private static int nextColor(int current)
        {
            List<Config.StarColorPreset> presets = Config.STAR_COLOR_PRESETS;
            for (int i = 0; i < presets.size(); i++)
            {
                if (presets.get(i).rgb() == current)
                {
                    return presets.get((i + 1) % presets.size()).rgb();
                }
            }
            return presets.get(0).rgb();
        }

    }

    /**
     * 动作按钮的实现：一行“名称 + 按钮”，点击执行回调，不读写任何配置值。
     *
     * <p>按钮文字由 {@link Supplier} 给出，因此可以显示动态内容（例如
     * “编辑流星坠落地点（N 条）”）。点击后界面上其余控件不受影响。</p>
     */
    final class ActionButton implements ConfigOption
    {
        private final String path;

        private final Supplier<Component> text;

        private final Runnable onPress;

        ActionButton(String path, Supplier<Component> text, Runnable onPress)
        {
            this.path = path;
            this.text = text;
            this.onPress = onPress;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return Button.builder(this.text.get(), button -> this.onPress.run())
                    .bounds(x, y, width, height).build();
        }
    }

    /**
     * 整数输入框的实现：把读写回调与取值范围交给 {@link ConfigTextField}。
     *
     * <p>宽度沿用配置界面的统一控件宽度（略宽于数字本身），保证每行右对齐、观感一致。</p>
     */
    final class IntField implements ConfigOption
    {
        /** 配置路径。 */
        private final String path;

        /** 合法下界。 */
        private final int min;

        /** 合法上界。 */
        private final int max;

        /** 读当前值。 */
        private final IntSupplier getter;

        /** 写新值。 */
        private final IntConsumer setter;

        IntField(String path, int min, int max, IntSupplier getter, IntConsumer setter)
        {
            this.path = path;
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return new ConfigTextField(Minecraft.getInstance().font, x, y, width, height,
                    this.min, this.max, this.getter, this.setter);
        }
    }

    /**
     * 小数输入框的实现：把读写回调与取值范围交给 {@link ConfigDecimalField}。
     *
     * <p>外观与整数输入框一致，只是面板接受一个小数点（倍率这类需要精确输入的值不再用
     * 滑条——跨度大时滑条拖不准）。</p>
     */
    final class DecimalField implements ConfigOption
    {
        /** 配置路径。 */
        private final String path;

        /** 合法下界。 */
        private final double min;

        /** 合法上界。 */
        private final double max;

        /** 读当前值。 */
        private final DoubleSupplier getter;

        /** 写新值。 */
        private final DoubleConsumer setter;

        DecimalField(String path, double min, double max, DoubleSupplier getter, DoubleConsumer setter)
        {
            this.path = path;
            this.min = min;
            this.max = max;
            this.getter = getter;
            this.setter = setter;
        }

        @Override
        public String labelKey()
        {
            return labelKeyOf(this.path);
        }

        @Override
        public String descriptionKey()
        {
            return labelKeyOf(this.path) + ".tooltip";
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width, int height)
        {
            return new ConfigDecimalField(Minecraft.getInstance().font, x, y, width, height,
                    this.min, this.max, this.getter, this.setter);
        }
    }
}
