/**
 * 多方块结构（星引祭坛）的判定与解除逻辑所在包。
 *
 * <p>结构配方由数据包 {@code multiblock/*.json} 定义，运行时经
 * {@code StructureRecipeLoader} 加载成 {@code StructureRecipe}，判定与解除共用同一份配方。
 * 包级空值注解与 Minecraft 自身的写法一致：<b>形参默认非空、返回值默认非空</b>，
 * 真正可能为空的位置仍用 {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.multiblock;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
