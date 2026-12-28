/**
 * 星引遥乡的配置界面（纯原版控件，不引入任何第三方配置库）。
 *
 * <p>本包职责分四块：</p>
 * <ul>
 *     <li>{@code StarwardConfigSchema} + {@code ConfigGroup} + {@code ConfigOption} + {@code ConfigNode}——
 *         界面内容树（服务端 / 客户端两套清单、可折叠栏目、每一行的读写回调），**唯一事实来源**；
 *         要在界面上加选项 / 加栏目，只改这几个类里的声明；</li>
 *     <li>{@code StarwardConfigScreen}——界面本体：标签页、折叠、滚动、悬停说明与落盘；行布局计算
 *         （行高 / 展开收起 / 警告行 / 嵌套栏目 / 分组小标题 / 控件位置 / 内容总高）拆在
 *         {@code StarwardConfigLayout}（纯逻辑，可自测），鼠标交互与滚动（内容区判定 / 滚动夹取 /
 *         坐标换算 / 悬停行 / 栏目标题命中 / 屏外可见性 / 点击分发方案）拆在 {@code StarwardConfigInput}（纯逻辑，可自测），
 *         绘制调度（标题 / 说明 / 底板 / 行 / 折叠箭头 / 滚动条 / 截断 / tooltip 折行）拆在 {@code StarwardConfigRender}
 *         （薄绘制接口 {@code Surface} + {@code GuiGraphics} 适配器）；</li>
 *     <li>{@code ConfigSlider} / {@code ConfigTextField} / {@code ConfigDecimalField}——自绘控件
 *         （数值滑条、整数输入框、小数输入框）；
 *         滑条比例 / 吸附 / 取整 / 显示格式与输入框过滤 / 解析 / 提交夹取拆在
 *         {@code StarwardConfigValues}（纯逻辑，可自测）；</li>
 *     <li>{@code DimensionColors} / {@code DimensionColorScreen} / {@code StarColorPickerScreen} /
 *         {@code ActivationDimensionScreen} / {@code MeteorVenuesScreen} /
 *         {@code StabilityRepairMaterialsScreen}——维度名与“全部已知维度”的收集、
 *         维度配色子屏与取色屏、星引激活维度选择子屏、流星坠落地点子屏、稳定度修复材料子屏。</li>
 * </ul>
 *
 * <p>包级空值注解与 Minecraft 自身一致：<b>形参默认非空、返回值默认非空</b>。
 * 本包里重写了原版 {@code Screen} 的多个方法（{@code init} / {@code render} / {@code mouseClicked} 等），
 * 加上这两条默认值后不必逐处标 {@code @Nonnull}；真正可能为空的地方（例如
 * {@code findHoveredRow} 找不到命中行时）仍用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
