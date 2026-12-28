/**
 * 引导系统：把"从第一颗落星尘到第一次引路星"的完整路线做成原版进度树 + 一次性动作栏提示。
 *
 * <ul>
 *     <li>{@code GuideStep}：步骤清单，一步对应一份 {@code advancements/guide/*.json}；</li>
 *     <li>{@code GuideService}：服务端唯一入口——授予进度、监听首次授予并发提示，</li>
 * </ul>
 *
 * <p>进度存在玩家存档（advancement），不另建 SavedData；关闭 {@code guide.enabled}
 * 后既不授予也不提示，已得到的进度保持不变。</p>
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：形参默认非空、返回值默认非空；
 * 真正可能为空的位置（如"数据包缺失这条 advancement"）用
 * {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.guide;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
