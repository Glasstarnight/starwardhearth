/**
 * 风味效果原语所在的包：**一种效果一个文件**。
 *
 * <p>拆包的理由是“看得清”：早先 6 个 record 挤在一个 {@code FlavorEffect.java} 里，
 * 写数据包与改执行逻辑时都要在同一个文件里上下找。现在：</p>
 * <ul>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect}——接口（类型名 / 文本 / 极性 / 是否追加强度符号）；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.DomainRuleEffect}——领域的一条规则
 *         （{@code domain_fall_damage} / {@code domain_spawn} / {@code domain_explosion}），一条效果只表达一件事；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.DomainGeometryEffect}——领域半径 / 垂直半高倍率；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.PlayerStatusEffect}——领域内药水效果；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.TeleportEffect}——视为露天；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.SearchEffect}——占星仪搜索半径倍率；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.OnBreakEffect}——破坏时粉碎成星尘；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.flavor.effect.FlavorEffects}——JSON 解析入口
 *         （含旧复合写法 {@code domain_rules} 的兼容与数值夹取）。</li>
 * </ul>
 *
 * <p><b>执行不在这里</b>：领域走 {@code domain} 包，传送走 {@code TeleportRegularity}，
 * 搜索走 {@code AstrolabeSearchService}，破坏走 {@code StarCoreBlock#onRemove}。
 * 这里只有“效果是什么”与“怎么读”。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.flavor.effect;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
