/**
 * 星引手记的界面层（纯客户端，只在物理客户端加载）。
 *
 * <p>本包有三类：</p>
 * <ul>
 *     <li>{@code GuideBookScreen}——书页本体：居中的深紫金边面板、左栏两级目录、右栏可滚动正文、
 *         底栏页码与关闭按钮；内容来自 {@code assets/starwardhearth/guide/<语言>/book.json}；</li>
 *     <li>{@code GuideBookLayout}——手记布局与导航纯逻辑（面板 / 分栏几何、首页章按钮格子与命中、
 *         目录行命中、滚动夹取 / 当前节可见调整），不依赖 Minecraft，由 {@code GuideBookScreen} 调用；</li>
 *     <li>{@code GuideBookNavigation}——手记导航与视图纯逻辑（节拍平、章内目录行、翻节夹取、
 *         滚轮落栏、功能关闭时整章替换判定与提示键），不依赖 Minecraft，由 {@code GuideBookScreen} 调用；</li>
 *     <li>{@code GuideBookRender}——手记绘制调度（薄绘制接口 {@code Surface} + {@code GuiGraphics} 适配器：
 *         面板、首页、侧栏、正文、底栏、滚动条与章按钮 tooltip），由 {@code GuideBookScreen#render} 调用；</li>
 *     <li>{@code GuideBookPlaceholders}——手记占位符纯逻辑（占位语法、替换转义、未知键回调、
 *         数字去尾零与时刻换算），不依赖 Minecraft，由 {@code GuideBookRenderer} 调用；</li>
 *     <li>{@code GuideBookBlocks}——手记内容块排版几何纯逻辑（物品格列数 / 格位、块高、
 *         步骤缩进、参数表两列分宽），不依赖 Minecraft，由 {@code GuideBookRenderer} 调用；</li>
 *     <li>{@code GuideBookRenderer}——正文渲染器：占位符替换（服务端规则快照 / 本地配置 / 客户端配方表）、
 *         7 种内容块的排版与测量、滚动条所需的行高计算；</li>
 *     <li>{@code GuideBookCatalog}——自动生成的书末「物品图鉴」章：扫描注册表列物品、按 lang 取
 *         一句话介绍、按客户端配方表补合成材料，新增物品不用改任何内容文件。</li>
 * </ul>
 *
 * <p>界面**不使用任何贴图**：面板由 {@code GuiGraphics#fill} 自绘，物品图标走原版
 * {@code renderItem}，所以新物品、新语言、整合包换配方都不会让书出现缺图。</p>
 *
 * <p>包级空值注解与 Minecraft 自身一致：<b>形参默认非空、返回值默认非空</b>。
 * 重写 {@code Screen} 的钩子（{@code init} / {@code render} / {@code mouseClicked} / {@code mouseScrolled}）
 * 时不必逐处标 {@code @Nonnull}；真正可能返回空的位置仍用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.client.book;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
