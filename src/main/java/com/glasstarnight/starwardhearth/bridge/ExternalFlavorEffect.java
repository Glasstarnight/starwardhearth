package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorResource;
import com.glasstarnight.starwardhearth.api.FlavorSink;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorMerger;

/**
 * 把公开 API 的效果对象适配成内部引擎认识的 {@link FlavorEffect}。
 *
 * <p>为什么需要适配器：内部效果既参与合并，也直接调用内置槽位；公开 API 只允许通过
 * {@link FlavorSink#offer} 贡献外部资源。适配器把内部合并器包成一个只暴露 offer 的
 * 输出口，防止外部效果绕过承诺去写内置规则槽位。</p>
 */
public final class ExternalFlavorEffect implements FlavorEffect {

    /** 附属模组自己解析并返回的效果对象。 */
    private final PrimitiveEffect delegate;

    /**
     * @param delegate 公开 API 的效果对象
     */
    public ExternalFlavorEffect(PrimitiveEffect delegate) {
        this.delegate = delegate;
    }

    /**
     * 取回原始效果对象，供查询接口返回给附属（可强转取自己的参数）。
     *
     * @return 原始效果对象
     */
    public PrimitiveEffect delegate() {
        return delegate;
    }

    /** @return 原语定义，直接由附属效果对象决定 */
    @Override
    public FlavorPrimitive kind() {
        return delegate.kind();
    }

    /** @return 展示文本 */
    @Override
    public FlavorText text() {
        return delegate.text();
    }

    /** @return 是否正面效果 */
    @Override
    public boolean positive() {
        return delegate.positive();
    }

    /** @return 是否随等级放大 */
    @Override
    public boolean scalesWithLevel() {
        return delegate.scalesWithLevel();
    }

    /** @return 是否纯表现 */
    @Override
    public boolean presentation() {
        return delegate.presentation();
    }

    /**
     * 内部合并器调用这里：把外部效果按等级贡献进合并流程。
     *
     * <p>输出的槽位只覆盖 offer，所以内部 {@link FlavorMerger} 的其它方法即使被调用也走
     * 默认空实现，不会写入任何内置规则。</p>
     *
     * @param level  所属风味的等级
     * @param merger 内部合并槽位
     */
    @Override
    public void merge(int level, FlavorMerger merger) {
        delegate.contribute(level, new FlavorSink() {
            /** 只把外部资源贡献转交出去；其它槽位不开放。 */
            @Override
            public <T> void offer(FlavorResource<T> resource, T value) {
                merger.offer(resource, value);
            }
        });
    }

    /**
     * 响应公开 API 的输出口调用（通常由查询方直接调用时会走这里）。
     *
     * @param level 等级
     * @param sink  外部资源输出口
     */
    @Override
    public void contribute(int level, FlavorSink sink) {
        delegate.contribute(level, sink);
    }
}
