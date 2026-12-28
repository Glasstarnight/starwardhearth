/**
 * 给附属模组用的**公开扩展 API**。
 *
 * <p>这个包里的类型是主模组对外承诺的入口；{@code flavor.effect} 等内部包里的类虽然
 * 可以被公开类型引用，但不承诺跨版本稳定。附属模组应只依赖这里的接口来完成：</p>
 * <ul>
 *     <li>注册一条新的风味原语（{@link com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry}）；</li>
 *     <li>注册一条可合并的外部资源及其展示行（{@link com.glasstarnight.starwardhearth.api.FlavorResourceRegistry}）；</li>
 *     <li>实现效果合并契约（{@link com.glasstarnight.starwardhearth.api.PrimitiveEffect} /
 *     {@link com.glasstarnight.starwardhearth.api.FlavorSink}）；</li>
 *     <li>用带上下文的展示函数与可翻译文本生成净结果行
 *     （{@link com.glasstarnight.starwardhearth.api.FlavorDescribeContext} /
 *     {@link com.glasstarnight.starwardhearth.api.FlavorTranslatable}）；</li>
 *     <li>查询玩家/位置所处的领域与原语实例（{@link com.glasstarnight.starwardhearth.api.StarwardHearthApi}）；</li>
 *     <li>订阅主模组内部时机与动作前置事件（{@link com.glasstarnight.starwardhearth.api.StarwardHearthEvents}，
 *     含注册表冻结前后的 {@code RegistriesFreezing} / {@code RegistriesFrozen} 与可取消的
 *     {@code DomainAction}）；</li>
 *     <li>注册一套占星仪搜索算法（{@link com.glasstarnight.starwardhearth.api.SearchAlgorithm} /
 *     {@link com.glasstarnight.starwardhearth.api.SearchAlgorithmRegistry}），只替换“怎么找”，
 *     结果仍由核心写入已发现记录并自动承接引路星传送。</li>
 * </ul>
 *
 * <p><b>注册时序</b>：主模组在自身构造器里安装 API；其他模组的构造与
 * {@code FMLCommonSetupEvent} 早于服务器第一次数据包重载。第一次重载时
 * {@code FlavorLoader} 先发出 {@code RegistriesFreezing}（最后一个注册窗口），再冻结原语、
 * 资源与搜索算法注册表，最后发出 {@code RegistriesFrozen}；冻结后再注册会抛异常。</p>
 *
 * <p><b>边界承诺</b>：本包内的公开签名只依赖本包类型、MC / Forge 类型与标准库；
 * 不允许 import 主模组其它包。内部实现细节可以随时重构而不改变这里的契约。</p>
 */
package com.glasstarnight.starwardhearth.api;
