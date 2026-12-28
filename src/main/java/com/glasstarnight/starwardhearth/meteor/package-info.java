/**
 * 流星坠落系统所在的包：触发器、流星实体与实体注册。
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：<b>形参默认非空、返回值默认非空</b>，
 * 重写原版方法（{@link net.minecraft.world.entity.Entity} / {@code Projectile} 系列）时
 * 不必逐个形参标注；真正可能为空的位置仍用 {@link javax.annotation.Nullable} 显式标注。</p>
 *
 * <p>职责划分：</p>
 * <ul>
 *     <li>{@code MeteorSpawner}：服务端触发器（维度规则表 / 时间窗 / 概率 / 冷却 / 落点搜索）；</li>
 *     <li>{@code MeteorRule}：单个维度的规则（地点清单里一行解析后的结果，可覆盖全局节奏）；</li>
 *     <li>{@code MeteorEntity}：流星投掷物（移动、命中判定与落地产物）；</li>
 *     <li>{@code MeteorFlight}：飞行速度与按路径算出的兜底寿命（纯计算）；</li>
 *     <li>{@code ModEntities}：实体类型注册（主类只调用 {@code register}）。</li>
 * </ul>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.meteor;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
