/**
 * 风味星核所在的包。
 *
 * <p>“风味”是贴在星核上的一组属性，由数据包 {@code flavors/*.json} 定义。包内职责：</p>
 * <ul>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.FlavorType}——一种风味的完整定义
 *         （名称 / 图标 / 材料条件 / 等级上限 / 效果原语列表）；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.FlavorIngredient}——一条材料条件
 *         （具体物品或物品标签），从 FlavorType 里单独拆出来；</li>
 *     <li>{@code flavor.effect} 包——效果原语，<b>一种效果一个文件</b>
 *         （{@link com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect} 接口与
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.DomainRuleEffect}、
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.DomainGeometryEffect}、
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.PlayerStatusEffect}、
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.TeleportEffect}、
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.SearchEffect}、
 *         {@link com.glasstarnight.starwardhearth.flavor.effect.OnBreakEffect}），
 *         解析入口是 {@link com.glasstarnight.starwardhearth.flavor.effect.FlavorEffects}，
 *         数据包只能组合它们并调数值；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.FlavorLoader} +
 *         {@link com.glasstarnight.starwardhearth.flavor.FlavorRegistry}——扫描 / 重载与运行期索引；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.AppliedFlavors}——一台星核当前挂着的
 *         风味（ID → 等级）的 NBT 编解码；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.DomainRules}——「位置面」规则快照
 *         （领域三条 / 几何 / 玩家状态，多个领域重叠时合并）；
 *         {@link com.glasstarnight.starwardhearth.flavor.StarStats}——「星核面」属性快照
 *         （搜索倍率 / 视为露天 / 破坏产物，永不合并）；
 *         {@link com.glasstarnight.starwardhearth.flavor.FlavorLimits}——两者共用的上限常量。</li>
 * </ul>
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：<b>形参默认非空、返回值默认非空</b>。
 * 真正可能为空的位置用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.flavor;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
