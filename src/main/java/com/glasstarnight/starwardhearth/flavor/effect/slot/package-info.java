/**
 * 合并槽位按**资源**分文件存放：一份资源一个接口。
 *
 * <p><b>为什么从 {@code FlavorMerger} 拆出来</b>：原来那一个接口有 40 个方法声明，且其中 22 个是
 * 抽象方法——三个累加器（{@code DomainRules} / {@code StarStats} / {@code DomainGeometryRules}）
 * 都必须为**不属于自己面**的资源写空实现，合计 82 个方法体。拆开并全部改成 {@code default}
 * 空实现后，每个累加器只实现自己关心的资源（32 / 7 / 1 个），漏写也是「不生效」而不是「编译不过」。</p>
 *
 * <p><b>为什么不改 {@code FlavorEffect#merge(int, FlavorMerger)}</b>：效果类要能照旧调用
 * {@code merger.multiplyDamageTaken(...)}。{@code FlavorMerger} 保留为组合接口
 * （{@code extends} 下面这九个），签名与调用点不变，36 个 effect 类与数据包格式都一行不动。</p>
 *
 * <p><b>加新槽位加在哪</b>：按资源进对应的接口，写成 {@code default} 空实现；
 * 只有「现有九个都不是」时才新建一个接口并让 {@code FlavorMerger} 多 extends 一个。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.flavor.effect.slot;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
