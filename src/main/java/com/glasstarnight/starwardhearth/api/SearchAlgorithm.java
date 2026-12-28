package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * 占星仪搜索算法（服务端）的扩展点。
 *
 * <p>附属模组通过 {@link SearchAlgorithmRegistry#register(SearchAlgorithm)} 注册自己的算法，
 * 由服主在配置里按目标类型（结构 / 群系）选择。算法只负责“怎么找”：收集候选、维护进度与
 * 当前最优命中；入口校验（开关、距离、占星仪、可见星引、冷却、目标、半径、收费）、任务
 * 生命周期、每 tick 调度、已发现记录写入、结果包与引路星链路全部留在主模组核心。</p>
 *
 * <p><b>线程与边界</b>：{@link #create(SearchContext)} 与 {@link SearchSession} 的所有方法都在
 * 服务端主线程调用；一次任务对应一个会话。算法不得加载区块、不得发网络包、不得直接写
 * 已发现记录或引路星，也不得绕过核心的校验与收费。核心每 tick 只按会话自己声明的
 * {@link SearchSession#callCapPerTick()} 调用 {@link SearchSession#advance(long)}；全局时间预算、
 * TPS 自适应、防饿死与单次调用的成本控制都由算法自己实现（单次 {@code advance} 无法被核心中断）。
 * 需要玩家上下文的算法可以读 {@link SearchContext#player()}（任务存续期间玩家在线，下线会取消任务）；
 * 不要把这个玩家对象长期缓存到会话之外。</p>
 *
 * <p>注册窗口与风味原语相同：mod 构造、{@code FMLCommonSetupEvent} 或
 * {@link StarwardHearthEvents.RegistriesFreezing} 事件；服务器第一次数据包重载后冻结。</p>
 */
public interface SearchAlgorithm {

    /**
     * 算法唯一 ID（必须带附属模组自己的命名空间，规范化的小写 {@code modid:path}）。
     *
     * @return 算法 ID
     */
    ResourceLocation id();

    /**
     * 该算法支持的目标类型。
     *
     * <p>返回空集合或不含某个 {@link SearchKind} 时，该算法不会出现在对应目标类型的可选项里，
     * 按 ID 选择它也会被核心视为无效并回退默认 / 内置算法。</p>
     *
     * @return 支持的目标类型集合（不可为空）
     */
    Set<SearchKind> supportedKinds();

    /**
     * 界面上展示的算法名（随占星仪打开包下发给客户端）。
     *
     * <p>默认直接显示算法 ID；附属可以覆盖成自定义文本或可翻译文本（翻译键由附属自己的
     * lang 文件提供）。服务端只负责把 {@link Component} 编码下发，客户端按自己的语言渲染。</p>
     *
     * @return 展示名
     */
    default Component displayName() {
        return Component.literal(id().toString());
    }

    /**
     * 为一个已通过入口前置校验的任务创建会话。
     *
     * <p>调用时机在收费校验之前（核心借此在扣费前拒绝过大的搜索），所以实现应当只做轻量的
     * 计划/状态初始化，把实际搜索推迟到 {@link SearchSession#advance(long)}。返回 {@code null}
     * 表示本任务在该算法下无法执行（核心按“目标半径过大”拒绝且不收费）；抛出运行时异常会被
     * 核心捕获、记录日志并按同样方式拒绝。</p>
     *
     * @param context 本次搜索的只读上下文
     * @return 搜索会话；不支持该请求时返回 {@code null}
     */
    @Nullable
    SearchSession create(SearchContext context);

    /**
     * {@link #create(SearchContext)} 返回 {@code null} 时，这次拒绝是否属于“搜索范围 / 规模过大”。
     *
     * <p>只用于给玩家更准确的拒绝提示：默认 {@code false}（按“算法无法开始这次搜索”处理）；
     * 返回 {@code true} 时核心提示“搜索半径过大”。只在 {@code create} 正常返回 {@code null}
     * 时调用；{@code create} 抛异常的拒绝一律按算法不可用处理，不会询问本方法。</p>
     *
     * @return 因搜索范围过大拒绝返回 {@code true}
     */
    default boolean createRejectedForRadius() {
        return false;
    }
}
