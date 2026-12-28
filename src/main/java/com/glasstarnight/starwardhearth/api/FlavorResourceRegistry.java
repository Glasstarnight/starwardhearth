package com.glasstarnight.starwardhearth.api;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 外部风味资源的注册表。
 *
 * <p>资源 ID 全局唯一，取值与合并策略由注册者决定。注册时机与冻结规则同
 * {@link FlavorPrimitiveRegistry}：在第一次数据包重载前完成注册——即第一次
 * {@code FlavorLoader} 重载时冻结。可在模组构造、{@code FMLCommonSetupEvent}
 * 或公开事件 {@link StarwardHearthEvents.RegistriesFreezing} 中注册；冻结完成后会发出
 * {@link StarwardHearthEvents.RegistriesFrozen}，之后注册抛异常。完整时序见
 * {@link FlavorPrimitiveRegistry} 的类文档。</p>
 */
public final class FlavorResourceRegistry {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 已注册资源：ID → 定义。 */
    private static final Map<ResourceLocation, FlavorResource<?>> RESOURCES = new LinkedHashMap<>();

    /** 是否已经冻结。 */
    private static boolean frozen;

    /** 工具类，禁止实例化。 */
    private FlavorResourceRegistry() {
    }

    /**
     * 注册一条资源并返回它，便于写成静态字段初始化表达式。
     *
     * @param resource 资源定义
     * @param <T>      值类型
     * @return 原样返回传入的资源
     * @throws IllegalArgumentException 资源为空、ID 不合法或默认值为空
     * @throws IllegalStateException    重复注册或注册表已冻结
     */
    public static synchronized <T> FlavorResource<T> register(FlavorResource<T> resource) {
        if (resource == null) {
            throw new IllegalArgumentException("资源不能为 null");
        }
        if (frozen) {
            throw new IllegalStateException("资源注册表已冻结（第一次数据包重载时冻结）。请在 mod 构造、"
                    + "FMLCommonSetupEvent 或 StarwardHearthEvents.RegistriesFreezing 事件中注册: "
                    + resource.id());
        }
        if (resource.id() == null) {
            throw new IllegalArgumentException("资源缺少 ID");
        }
        ResourceLocation id = ApiIds.requireNamespaced(resource.id().toString());
        if (resource.face() == null) {
            throw new IllegalArgumentException("资源缺少归属面: " + id);
        }
        if (resource.defaultValue() == null) {
            throw new IllegalArgumentException("资源默认值不能为 null: " + id);
        }
        if (RESOURCES.containsKey(id)) {
            throw new IllegalStateException("资源 ID 已被注册: " + id);
        }
        RESOURCES.put(id, resource);
        LOGGER.info("[StarwardHearth] 已注册外部风味资源 {}", id);
        return resource;
    }

    /**
     * 冻结注册表：之后不再接受新资源。
     *
     * <p>只应由主模组在第一次数据包重载前调用；调用方需要通知时请监听
     * {@link StarwardHearthEvents.RegistriesFreezing} / {@link StarwardHearthEvents.RegistriesFrozen}。</p>
     */
    public static synchronized void freeze() {
        if (!frozen) {
            frozen = true;
            LOGGER.debug("[StarwardHearth] 外部资源注册表已冻结（{} 条）", RESOURCES.size());
        }
    }

    /**
     * 按 ID 查资源。
     *
     * @param id 资源 ID
     * @return 对应资源；未注册或 id 为 {@code null} 时返回 {@code null}
     */
    @Nullable
    public static FlavorResource<?> byId(@Nullable ResourceLocation id) {
        return id == null ? null : RESOURCES.get(id);
    }

    /**
     * 全部已注册资源。
     *
     * @return 不可变列表
     */
    public static List<FlavorResource<?>> all() {
        return Collections.unmodifiableList(new ArrayList<>(RESOURCES.values()));
    }

    /**
     * 是否已经冻结。
     *
     * @return 冻结后返回 {@code true}
     */
    public static synchronized boolean isFrozen() {
        return frozen;
    }
}
