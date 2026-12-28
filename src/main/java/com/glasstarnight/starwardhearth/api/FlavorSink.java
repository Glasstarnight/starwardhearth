package com.glasstarnight.starwardhearth.api;

/**
 * 外部原语在合并阶段唯一能用的输出口：贡献一条外部资源的值。
 *
 * <p>为什么只开 {@code offer} 这一个方法：内置规则、倍率、每秒节拍等槽位属于主模组的
 * 执行语义与内部实现，公开它们会把三十多个内部细节变成长期承诺。附属原语需要让主模组
 * 执行自己的玩法时，应当订阅公开事件自己实现，或通过资源把值交给自己的消费代码。</p>
 */
public interface FlavorSink {

    /**
     * 贡献一条外部资源的合并值。
     *
     * <p>资源必须先用 {@link FlavorResourceRegistry#register} 注册，且传入的就是注册时的
     * 同一个对象（请保存 {@code register(...)} 的返回值，不要重新 new 一个同 ID 的对象）；
     * 资源归属面与当前面不一致、或资源未注册时这条贡献会被忽略，并按原因记录一次性
     * {@code WARN} 日志（不再完全静默）。</p>
     *
     * @param resource 资源定义
     * @param value    本次贡献的值（按等级算好）
     * @param <T>      值类型
     */
    <T> void offer(FlavorResource<T> resource, T value);
}
