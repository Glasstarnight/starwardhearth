/**
 * 观星入口所在的包。
 *
 * <p>观星模式本身是**纯客户端视觉状态**（见 {@code client/StargazingClient}），本包只放
 * 「两端共用的判定」——客户端要用它决定这一记右键该不该进入观星，服务端要用它校验
 * 客户端发来的「首次观星」进度请求。判定必须放在 common 侧，服务端绝不能引用客户端类。</p>
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：<b>形参默认非空、返回值默认非空</b>。
 * 真正可能为空的位置用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.stargazing;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
