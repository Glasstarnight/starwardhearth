package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.StarwardHearthApi;
import com.glasstarnight.starwardhearth.api.SearchAlgorithmRegistry;
import com.glasstarnight.starwardhearth.search.GridSearchAlgorithm;

/**
 * 对外 API 的启动安装入口。
 *
 * <p>主模组构造函数调用一次：先把内部原语枚举注入公开注册表（查询按内置优先），
 * 再注入领域查询实现，最后注册内置占星仪搜索算法。这些都在任何数据包重载与外部模组
 * 使用 API 之前完成。</p>
 */
public final class ApiInstaller {

    /** 工具类，禁止实例化。 */
    private ApiInstaller() {
    }

    /**
     * 安装内置原语来源、领域查询实现与内置搜索算法。
     */
    public static void install() {
        FlavorBuiltins.install();
        StarwardHearthApi.install(new ApiLookupImpl());
        SearchAlgorithmRegistry.installBuiltin(new GridSearchAlgorithm());
    }
}
