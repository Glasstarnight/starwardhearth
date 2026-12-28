/**
 * 本模组的物品与其注册类所在的包。
 *
 * <p>包级空值注解与 Minecraft 自身的写法（例如 {@code net.minecraft.world.item}）保持一致：
 * <b>形参默认非空、返回值默认非空</b>。这样重写 {@code Item#appendHoverText}、
 * {@code Item#getName} 等原版方法时不必逐个形参标 {@code @Nonnull}，也不会再出现
 * “未注解的形参重写 {@code @ParametersAreNonnullByDefault} 形参”这类警告。</p>
 *
 * <p>真正可能为空的位置仍用 {@link javax.annotation.Nullable} 显式标注（例如
 * {@code StarCoreItem#appendHoverText} 的 {@code level} 形参），显式注解优先于包级默认。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.item;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
