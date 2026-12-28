/**
 * 本模组的配方类型与配方序列化器注册所在的包。
 *
 * <p>这里只放「无法用原版配方 JSON 表达」的配方：需要读写输入物品 NBT 的那种
 * （例如观星镜回炉补充能）。普通的有序 / 无序合成仍走 {@code data/starwardhearth/recipes/}
 * 下的原版 JSON，不需要任何代码。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.recipe;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
