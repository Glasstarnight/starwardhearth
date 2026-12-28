package com.glasstarnight.starwardhearth.api;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 外部风味原语的注册表。
 *
 * <p>本包只承诺外部原语。主模组的内置原语（内部枚举）不在本包的签名里；主模组在启动时
 * 通过 {@link #installBuiltins(BuiltinSource)} 把它们注入成一个 {@link BuiltinSource}，
 * 于是按 type 查表仍然保持“内置优先、外部随后”的旧语义，而公开方法不引用内部类型。</p>
 *
 * <p><b>注册窗口（明确时序）</b>：主模组在自身的 mod 构造器里安装 API（{@code ApiInstaller}），
 * 之后依次经过其他 mod 的构造、{@code FMLCommonSetupEvent} 等阶段，最后服务器第一次加载
 * 数据包时 {@code FlavorLoader} 开始解析。解析前会先发出
 * {@link StarwardHearthEvents.RegistriesFreezing}（最后一个注册窗口），随后冻结原语与资源
 * 两张注册表，再发出 {@link StarwardHearthEvents.RegistriesFrozen}（只读通知）。冻结后
 * 再注册会抛异常——这是为了避免同一份 JSON 在不同插入时机解析出不同结果。因此附属可在
 * mod 构造、{@code FMLCommonSetupEvent} 或 {@code RegistriesFreezing} 中注册；不要等到
 * 数据包加载之后。</p>
 */
public final class FlavorPrimitiveRegistry {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 外部原语：规范化 type 名 → 定义。 */
    private static final Map<String, FlavorPrimitive> EXTERNAL = new LinkedHashMap<>();

    /** 主模组内置原语来源；未安装时为 null（只影响独立测试或主模组尚未启动的早期阶段）。 */
    @Nullable
    private static BuiltinSource builtins;

    /** 是否已经冻结（第一次数据包重载后为真）。 */
    private static boolean frozen;

    /** 工具类，禁止实例化。 */
    private FlavorPrimitiveRegistry() {
    }

    /**
     * 主模组内置原语的只读来源（由主模组在启动时注入）。
     *
     * <p>把它做成接口而不是直接暴露内部枚举，是为了让本包的公开签名不依赖内部包；
     * 附属模组不应调用 {@link #installBuiltins(BuiltinSource)}。</p>
     */
    public interface BuiltinSource {

        /**
         * 按数据包 type 查内置原语。
         *
         * @param id 数据包 type（大小写不敏感）
         * @return 内置原语；未知时返回 {@code null}
         */
        @Nullable
        FlavorPrimitive byId(String id);

        /**
         * 全部内置原语。
         *
         * @return 不可变列表；不得为 {@code null}
         */
        List<FlavorPrimitive> all();
    }

    /**
     * 安装主模组内置原语来源（仅主模组启动时调用）。
     *
     * <p>放在主模组构造函数里、在任何外部模组注册之前执行。如果调用时已经有外部原语
     * 与内置撞名，会直接抛异常，避免「晚安装的内置悄悄盖住外部」。</p>
     *
     * @param source 内置原语来源
     * @throws IllegalArgumentException 原语列表含 {@code null}
     * @throws IllegalStateException    已经安装过、已经冻结，或与已注册外部原语撞名
     */
    public static synchronized void installBuiltins(BuiltinSource source) {
        if (source == null) {
            throw new IllegalArgumentException("内置原语来源不能为 null");
        }
        if (frozen) {
            throw new IllegalStateException("原语注册表已冻结，无法安装内置原语来源");
        }
        if (builtins != null) {
            throw new IllegalStateException("内置原语来源已经安装");
        }
        List<FlavorPrimitive> provided = source.all();
        if (provided == null) {
            throw new IllegalArgumentException("内置原语来源的 all() 不能为 null");
        }
        for (FlavorPrimitive primitive : provided) {
            if (primitive == null) {
                throw new IllegalArgumentException("内置原语列表不能含 null");
            }
            if (EXTERNAL.containsKey(primitive.id())) {
                throw new IllegalStateException("原语 ID 与已注册的外部原语冲突: " + primitive.id());
            }
        }
        builtins = source;
        LOGGER.debug("[StarwardHearth] 已安装内置原语来源（{} 条）", provided.size());
    }

    /**
     * 注册一条外部原语。
     *
     * @param primitive 原语定义
     * @throws IllegalArgumentException 原语为空、type 不合法或占用了主模组命名空间
     * @throws IllegalStateException    重复注册、与内置原语撞名或注册表已冻结
     */
    public static synchronized void register(FlavorPrimitive primitive) {
        if (primitive == null) {
            throw new IllegalArgumentException("原语不能为 null");
        }
        if (frozen) {
            throw new IllegalStateException("原语注册表已冻结（第一次数据包重载时冻结）。请在 mod 构造、"
                    + "FMLCommonSetupEvent 或 StarwardHearthEvents.RegistriesFreezing 事件中注册: "
                    + primitive.id());
        }
        String rawId = primitive.id();
        ResourceLocation id = ApiIds.requireNamespaced(rawId);
        if (primitive.face() == null) {
            throw new IllegalArgumentException("原语缺少归属面: " + id);
        }
        if (builtins != null && builtins.byId(id.toString()) != null) {
            throw new IllegalStateException("原语 ID 与主模组内置原语冲突: " + id);
        }
        if (EXTERNAL.containsKey(id.toString())) {
            throw new IllegalStateException("原语 ID 已被注册: " + id);
        }
        EXTERNAL.put(id.toString(), primitive);
        LOGGER.info("[StarwardHearth] 已注册外部风味原语 {}", id);
    }

    /**
     * 冻结注册表：之后不再接受新的外部原语。
     *
     * <p>主模组在第一次资源重载（数据包开始解析）前调用；重复调用无副作用。</p>
     */
    public static synchronized void freeze() {
        if (!frozen) {
            frozen = true;
            LOGGER.debug("[StarwardHearth] 外部原语注册表已冻结（{} 条）", EXTERNAL.size());
        }
    }

    /**
     * 按数据包 type 查原语：先查主模组内置来源，再查外部注册表。
     *
     * @param id type 字符串（可空）
     * @return 对应原语；未知时返回 {@code null}
     */
    @Nullable
    public static synchronized FlavorPrimitive byId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        if (builtins != null) {
            FlavorPrimitive builtin = builtins.byId(id);
            if (builtin != null) {
                return builtin;
            }
        }
        // 外部 type 规范化为小写；数据包作者大小写写错时也尽量能查到（与内置一致）
        return EXTERNAL.get(id.toLowerCase(Locale.ROOT));
    }

    /**
     * 全部已登记原语：主模组内置来源 + 已注册的外部原语。
     *
     * @return 不可变列表
     */
    public static synchronized List<FlavorPrimitive> all() {
        List<FlavorPrimitive> all = new ArrayList<>();
        if (builtins != null) {
            all.addAll(builtins.all());
        }
        all.addAll(EXTERNAL.values());
        return Collections.unmodifiableList(all);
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
