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
import java.util.Set;

/**
 * 外部占星仪搜索算法的注册表。
 *
 * <p>注册窗口：mod 构造、{@code FMLCommonSetupEvent}，或
 * {@link StarwardHearthEvents.RegistriesFreezing}（最后一个注册窗口）；服务器第一次数据包
 * 重载后冻结，之后注册会抛异常。内置算法由主模组启动时通过
 * {@link #installBuiltin(SearchAlgorithm)} 注入，附属请使用自己的命名空间调用
 * {@link #register(SearchAlgorithm)}。</p>
 */
public final class SearchAlgorithmRegistry {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 已注册算法：规范化 ID → 算法。 */
    private static final Map<String, SearchAlgorithm> ALGORITHMS = new LinkedHashMap<>();

    /** 是否已经冻结（第一次数据包重载后为真）。 */
    private static boolean frozen;

    /** 工具类，禁止实例化。 */
    private SearchAlgorithmRegistry() {
    }

    /**
     * 安装主模组内置算法（仅主模组启动时调用）。
     *
     * @param algorithm 内置算法
     * @throws IllegalArgumentException 算法为空、ID 为空或支持的类型集合不合法
     * @throws IllegalStateException    已冻结、重复 ID 或已与外部注册撞名
     */
    public static synchronized void installBuiltin(SearchAlgorithm algorithm) {
        if (algorithm == null) {
            throw new IllegalArgumentException("搜索算法不能为 null");
        }
        if (frozen) {
            throw new IllegalStateException("搜索算法注册表已冻结，无法安装内置算法");
        }
        registerInternal(algorithm, "内置");
    }

    /**
     * 注册外部搜索算法。
     *
     * @param algorithm 算法
     * @throws IllegalArgumentException 算法为空、ID 不合法或支持的目标类型集合为空 / 含 null
     * @throws IllegalStateException    重复注册或注册表已冻结
     */
    public static synchronized void register(SearchAlgorithm algorithm) {
        if (algorithm == null) {
            throw new IllegalArgumentException("搜索算法不能为 null");
        }
        if (frozen) {
            throw new IllegalStateException("搜索算法注册表已冻结（第一次数据包重载时冻结）。请在 mod 构造、"
                    + "FMLCommonSetupEvent 或 StarwardHearthEvents.RegistriesFreezing 事件中注册: "
                    + algorithm.id());
        }
        registerInternal(algorithm, "外部");
    }

    /**
     * 校验并写入一条算法：内置走主模组命名空间，外部走 {@link ApiIds} 的命名空间与规范化校验。
     *
     * @param algorithm 算法
     * @param source    来源标签（仅日志用）
     */
    private static void registerInternal(SearchAlgorithm algorithm, String source) {
        ResourceLocation rawId = algorithm.id();
        if (rawId == null) {
            throw new IllegalArgumentException("搜索算法缺少 ID");
        }
        ResourceLocation id;
        if ("内置".equals(source)) {
            id = rawId;
        } else {
            // 外部 ID 与风味注册表同一口径：必须带命名空间且不能占用主模组命名空间
            id = ApiIds.requireNamespaced(rawId.toString());
        }
        Set<SearchKind> kinds = algorithm.supportedKinds();
        if (kinds == null || kinds.isEmpty()) {
            throw new IllegalArgumentException("搜索算法没有声明支持的目标类型: " + id);
        }
        for (SearchKind kind : kinds) {
            if (kind == null) {
                throw new IllegalArgumentException("搜索算法支持的目标类型集合含 null: " + id);
            }
        }
        if (ALGORITHMS.containsKey(id.toString())) {
            throw new IllegalStateException("搜索算法 ID 已被注册: " + id);
        }
        ALGORITHMS.put(id.toString(), algorithm);
        LOGGER.info("[StarwardHearth] 已注册{}搜索算法 {}", source, id);
    }

    /**
     * 按 ID 查找算法。
     *
     * @param id 算法 ID（可空）
     * @return 算法；不存在或 id 为空时返回 {@code null}
     */
    @Nullable
    public static synchronized SearchAlgorithm get(@Nullable ResourceLocation id) {
        if (id == null) {
            return null;
        }
        return ALGORITHMS.get(id.toString());
    }

    /**
     * 全部已注册算法。
     *
     * @return 不可变列表（按注册顺序）
     */
    public static synchronized List<SearchAlgorithm> all() {
        return Collections.unmodifiableList(new ArrayList<>(ALGORITHMS.values()));
    }

    /**
     * 冻结注册表：之后不再接受新的算法注册。
     *
     * <p>主模组在第一次数据包重载前调用；重复调用无副作用。</p>
     */
    public static synchronized void freeze() {
        if (!frozen) {
            frozen = true;
            LOGGER.debug("[StarwardHearth] 搜索算法注册表已冻结（{} 条）", ALGORITHMS.size());
        }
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
