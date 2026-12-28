/**
 * 星引领域所在的包。
 *
 * <p>三个类的职责严格分开：</p>
 * <ul>
 *     <li>{@link com.glasstarnight.starwardhearth.domain.Domain}——纯数据（中心 / 半径 / 垂直半高 / 等级）；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.domain.DomainIndex}——从活跃星核派生索引，回答“在不在领域里”；</li>
 *     <li>{@link com.glasstarnight.starwardhearth.domain.DomainHandler}——唯一订阅事件的地方，执行三条规则。</li>
 * </ul>
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：<b>形参默认非空、返回值默认非空</b>。
 * 真正可能为空的位置用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.domain;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
