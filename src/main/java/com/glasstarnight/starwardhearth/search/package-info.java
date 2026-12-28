/**
 * 占星仪的搜索包：算法无关的搜索核心 + 内置网格算法实现。
 *
 * <ul>
 *     <li>{@code AstrolabeSearchService}：算法无关核心（校验、任务生命周期、每 tick 调度、记录与结果下发）；</li>
 *     <li>{@code SearchGate}：打开界面 / 开始搜索 / 设为引路星三条入口的校验链（阶段顺序、拒绝原因、短路）；</li>
 *     <li>{@code SearchReplies}：搜索对外应答出口（动作栏提示 + 打开 / 进度 / 结果包 + 引路星同步），生产走 {@code LIVE}；</li>
 *     <li>{@code GridSearchAlgorithm}：内置小圆网格算法（结构 / 群系的定位调用、剪枝、成本上限与 ETA）；</li>
 *     <li>{@code SearchAlgorithmSelection}：整理服务端允许下发的算法候选并按玩家请求校验，无效 / 未下发回退第一项；</li>
 *     <li>{@code SearchGrid} / {@code SearchBudget}：内置算法与核心共用的纯计算；</li>
 *     <li>{@code StructureCatalog} / {@code BiomeCatalog}：当前维度可搜索目标目录；</li>
 *     <li>{@code BiomeSearch}：群系的单次采样（原版 {@code /locate biome} 同源）；</li>
 *     <li>公开算法接口与注册表在 {@code api} 包（{@code SearchAlgorithm} 等）；目标类型 {@code SearchKind} / 采样档位 {@code SearchDepth} 也在 {@code api} 包。</li>
 * </ul>
 *
 * <p>包级空值注解与 Minecraft 自身的写法保持一致：形参默认非空、返回值默认非空；
 * 真正可能为空的位置（如“附近没有可见星引”“这个圆内没有目标群系”）用
 * {@link javax.annotation.Nullable} 显式标注。</p>
 */
@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
package com.glasstarnight.starwardhearth.search;

import net.minecraft.MethodsReturnNonnullByDefault;

import javax.annotation.ParametersAreNonnullByDefault;
