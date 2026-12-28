/**
 * 星核方块与其注册类所在的包。
 *
 * <p>包级空值注解与 Minecraft 自身的写法（例如 {@code net.minecraft.world.level.block}）
 * 保持一致：<b>形参默认非空、返回值默认非空</b>。这样重写原版方法时不必逐个形参标
 * {@code @Nonnull}，也不会再出现“未注解的形参重写 {@code @ParametersAreNonnullByDefault}
 * 形参”与“未注解的方法重写注解为 {@code @MethodsReturnNonnullByDefault} 的方法”这两类警告。</p>
 *
 * <p>真正可能为空的位置仍用 {@link javax.annotation.Nullable} 显式标注（例如
 * {@code StarCoreBlock#newBlockEntity} 的返回值），显式注解优先于包级默认。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.block;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
