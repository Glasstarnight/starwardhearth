package com.glasstarnight.starwardhearth.search;

import com.glasstarnight.starwardhearth.api.SearchAlgorithm;
import com.glasstarnight.starwardhearth.api.SearchKind;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 占星仪搜索算法的服务端选择逻辑：把配置里的默认算法与可选列表整理成下发给客户端的候选，
 * 并在搜索请求里校验玩家选择只落在候选中。
 *
 * <p>规则：可选列表留空 = 列出全部已注册且支持该目标类型的算法（默认算法排第一）；
 * 可选列表非空时按列表顺序提供，未注册 / 不支持该目标类型的项会被忽略，列表没有任何合法项时
 * 退回默认算法，默认算法也不可用时退回内置算法。默认算法在结果里时排到第一位，客户端第一项
 * 即服务端默认。抽成纯函数是为了让配置写错、列表脏数据、客户端伪造算法 ID 这些分支能脱离
 * 服务端直接断言。</p>
 */
public final class SearchAlgorithmSelection {

    /** 配置里的多个算法 ID 用逗号分隔。 */
    private static final String CHOICE_SEPARATOR = ",";

    /** 工具类，禁止实例化。 */
    private SearchAlgorithmSelection() {
    }

    /**
     * 整理某个目标类型允许下发 / 允许使用的算法候选。
     *
     * @param kind              目标类型
     * @param configuredDefault 配置里的默认算法 ID（可空 / 可为无效字符串）
     * @param configuredChoices 配置里的可选算法列表（逗号分隔，可空）
     * @param builtin           内置算法；没有可用算法时为 {@code null}
     * @param lookup            按 ID 查已注册算法
     * @param registered        全部已注册算法（可选列表留空时列出其中支持该目标类型的全部项）
     * @return 去重且保序的不可变候选列表
     */
    public static List<SearchAlgorithm> offered(SearchKind kind, @Nullable String configuredDefault,
                                                @Nullable String configuredChoices,
                                                @Nullable SearchAlgorithm builtin,
                                                Function<ResourceLocation, SearchAlgorithm> lookup,
                                                List<SearchAlgorithm> registered) {
        SearchKind mode = SearchKind.orDefault(kind);
        List<SearchAlgorithm> offered = new ArrayList<>();
        boolean listAll = configuredChoices == null || configuredChoices.isBlank();
        if (listAll) {
            for (SearchAlgorithm candidate : registered) {
                if (candidate != null && supports(candidate, mode) && candidate.id() != null
                        && !containsId(offered, candidate.id())) {
                    offered.add(candidate);
                }
            }
        } else {
            for (String token : configuredChoices.split(CHOICE_SEPARATOR)) {
                SearchAlgorithm candidate = resolve(mode, token, lookup);
                if (candidate != null && !containsId(offered, candidate.id())) {
                    offered.add(candidate);
                }
            }
        }
        SearchAlgorithm defaultAlgorithm = resolve(mode, configuredDefault, lookup);
        if (offered.isEmpty()) {
            // 列表留空或列表里全是无效项：退回默认算法；默认也不可用时退回内置算法，保证始终有选项
            if (defaultAlgorithm != null) {
                offered.add(defaultAlgorithm);
            } else if (builtin != null && supports(builtin, mode)) {
                offered.add(builtin);
            }
        } else if (defaultAlgorithm != null) {
            // 客户端第一项就是初始选择：默认算法在允许列表里时把它排到最前
            if (!containsId(offered, defaultAlgorithm.id())) {
                // 可选列表留空 = 全部已注册时应始终包含默认算法（默认算法理论上已注册）；
                // 显式列表不含默认算法时尊重列表顺序，客户端初始选列表第一项
                if (listAll) {
                    offered.add(0, defaultAlgorithm);
                }
            } else {
                for (int i = 1; i < offered.size(); i++) {
                    if (offered.get(i).id().equals(defaultAlgorithm.id())) {
                        offered.remove(i);
                        offered.add(0, defaultAlgorithm);
                        break;
                    }
                }
            }
        }
        return List.copyOf(offered);
    }

    /**
     * 从候选里按玩家选择取算法；请求的 ID 不在候选里（未下发 / 被改包）或没带时使用第一项。
     *
     * @param offered     服务端整理出的候选
     * @param requestedId 客户端请求里的算法 ID（可空）
     * @return 选中的算法；候选为空时返回 {@code null}
     */
    @Nullable
    public static SearchAlgorithm select(List<SearchAlgorithm> offered,
                                         @Nullable ResourceLocation requestedId) {
        if (offered.isEmpty()) {
            return null;
        }
        if (requestedId != null) {
            for (SearchAlgorithm algorithm : offered) {
                if (algorithm.id().equals(requestedId)) {
                    return algorithm;
                }
            }
        }
        return offered.get(0);
    }

    /**
     * 按 ID 字符串查算法并校验它支持该目标类型。
     *
     * @param kind   目标类型
     * @param rawId  配置里的 ID 字符串
     * @param lookup 按 ID 查已注册算法
     * @return 合法的算法；空白 / 非法 / 未注册 / 不支持该目标时返回 {@code null}
     */
    @Nullable
    private static SearchAlgorithm resolve(SearchKind kind, @Nullable String rawId,
                                           Function<ResourceLocation, SearchAlgorithm> lookup) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(rawId.trim());
        if (id == null) {
            return null;
        }
        SearchAlgorithm algorithm = lookup.apply(id);
        return algorithm != null && supports(algorithm, kind) ? algorithm : null;
    }

    /**
     * 算法是否声明支持该目标类型。
     *
     * @param algorithm 算法
     * @param kind      目标类型
     * @return 支持返回 {@code true}
     */
    private static boolean supports(SearchAlgorithm algorithm, SearchKind kind) {
        Set<SearchKind> kinds = algorithm.supportedKinds();
        return kinds != null && kinds.contains(kind);
    }

    /**
     * 候选里是否已经有该 ID（列表去重）。
     *
     * @param algorithms 候选列表
     * @param id         算法 ID
     * @return 已存在返回 {@code true}
     */
    private static boolean containsId(List<SearchAlgorithm> algorithms, ResourceLocation id) {
        for (SearchAlgorithm algorithm : algorithms) {
            if (algorithm.id().equals(id)) {
                return true;
            }
        }
        return false;
    }
}
