import com.glasstarnight.starwardhearth.api.SearchAlgorithm;
import com.glasstarnight.starwardhearth.api.SearchAlgorithmRegistry;
import com.glasstarnight.starwardhearth.api.SearchContext;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.api.SearchSession;
import com.glasstarnight.starwardhearth.api.SlowCallPolicy;
import com.glasstarnight.starwardhearth.search.SearchAlgorithmSelection;
import com.glasstarnight.starwardhearth.search.GridSearchAlgorithm;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 占星仪搜索算法接入的纯逻辑断言：可选列表整理（默认算法 / 可选列表 / 无效项过滤 / 去重 /
 * 默认排第一 / 空列表回退）、玩家请求与候选列表的匹配（命中 / 不在候选 / 空请求 / 空候选），
 * 以及公开注册表对重复 ID / 主模组命名空间 / 空支持类型 / 空 ID 的拒绝。
 *
 * <p>这些分支写错不会让主模组编译失败，只会让服主配置了不存在的算法时静默搜不出来、让
 * 客户端能选到服务端没下发的算法，或者让外部模组占用主模组命名空间；用纯函数与注册表断言锁住。</p>
 */
final class SearchAlgorithmCheck {

    private SearchAlgorithmCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        offered();
        select();
        pacing();
        registry();
    }

    private static void offered() {
        SearchAlgorithm builtin = stub("starwardhearth", "grid",
                Set.of(SearchKind.STRUCTURE, SearchKind.BIOME));
        SearchAlgorithm structures = stub("test", "structures", Set.of(SearchKind.STRUCTURE));
        SearchAlgorithm biomes = stub("test", "biomes", Set.of(SearchKind.BIOME));
        SearchAlgorithm spiral = stub("test", "spiral", Set.of(SearchKind.STRUCTURE));
        SearchAlgorithm noKinds = stub("test", "none", null);
        Function<ResourceLocation, SearchAlgorithm> lookup = lookup(structures, biomes, spiral, noKinds);
        List<SearchAlgorithm> registered = List.of(builtin, structures, biomes, spiral);

        Check.eq("列表留空时列出全部已注册且支持该目标的算法，默认排第一",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures", "",
                        builtin, lookup, registered)),
                List.of("test:structures", "starwardhearth:grid", "test:spiral"));
        Check.eq("列表留空且没有注册算法、默认也无效时退回内置算法",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "missing:algo", null,
                        builtin, lookup, List.of())),
                List.of("starwardhearth:grid"));
        Check.eq("列表里的合法项按配置顺序提供",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures",
                        "test:structures,test:spiral", builtin, lookup, registered)),
                List.of("test:structures", "test:spiral"));
        Check.eq("默认算法在列表里时排到第一位",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:spiral",
                        "test:structures,test:spiral", builtin, lookup, registered)),
                List.of("test:spiral", "test:structures"));
        Check.eq("默认算法不在列表里时列表顺序不变（客户端初始选第一项）",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures",
                        "test:spiral", builtin, lookup, registered)),
                List.of("test:spiral"));
        Check.eq("未注册 / 不支持该目标的 / 空白的项被过滤",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures",
                        "missing:algo,test:biomes,,not a valid id,test:structures", builtin, lookup, registered)),
                List.of("test:structures"));
        Check.eq("列表重复项只保留一份",
                ids(SearchAlgorithmSelection.offered(SearchKind.BIOME, "test:biomes",
                        "test:biomes,test:biomes", builtin, lookup, registered)),
                List.of("test:biomes"));
        Check.eq("列表全是无效项时退回默认算法",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures",
                        "missing:algo,test:biomes", builtin, lookup, registered)),
                List.of("test:structures"));
        Check.eq("默认算法不支持该目标时列表里只保留支持它的算法",
                ids(SearchAlgorithmSelection.offered(SearchKind.BIOME, "test:structures",
                        "test:structures,test:biomes", builtin, lookup, registered)),
                List.of("test:biomes"));
        Check.eq("列表留空时群系只列出支持群系的已注册算法（默认排第一）",
                ids(SearchAlgorithmSelection.offered(SearchKind.BIOME, "test:biomes", null,
                        builtin, lookup, registered)),
                List.of("test:biomes", "starwardhearth:grid"));
        Check.eq("列表留空时默认算法不在注册列表里也会补到第一位",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, "test:structures", "",
                        builtin, lookup, List.of(builtin))),
                List.of("test:structures", "starwardhearth:grid"));
        Check.eq("没有可用算法且无内置时返回空列表",
                ids(SearchAlgorithmSelection.offered(SearchKind.STRUCTURE, null, null, null, lookup, List.of())),
                List.of());
    }

    private static void select() {
        SearchAlgorithm first = stub("test", "first", Set.of(SearchKind.STRUCTURE));
        SearchAlgorithm second = stub("test", "second", Set.of(SearchKind.STRUCTURE));
        List<SearchAlgorithm> offered = List.of(first, second);

        Check.eq("玩家选择了候选里的算法就采用它",
                SearchAlgorithmSelection.select(offered, second.id()), second);
        Check.eq("玩家选择的算法不在候选里时回退第一项",
                SearchAlgorithmSelection.select(offered, new ResourceLocation("evil", "algo")), first);
        Check.eq("请求没带算法 ID 时采用第一项",
                SearchAlgorithmSelection.select(offered, null), first);
        Check.eq("候选为空时返回 null",
                SearchAlgorithmSelection.select(List.of(), second.id()), null);
    }

    private static void pacing() {
        Check.isTrue("普通算法默认不把 create 的 null 归类为半径过大",
                !new Stub(new ResourceLocation("test", "default"), Set.of(SearchKind.STRUCTURE))
                        .createRejectedForRadius());
        Check.isTrue("内置网格算法把 create 的 null 归类为半径过大",
                new GridSearchAlgorithm().createRejectedForRadius());

        SlowCallPolicy policy = new SlowCallPolicy(25, 10, 40);
        Check.eq("慢调用策略保留阈值", policy.slowCallMillis(), 25);
        Check.eq("慢调用策略换算单位", policy.cooldownPerSlowMillis(), 10);
        Check.eq("慢调用策略保留冷却上限", policy.maxCooldownTicks(), 40);

        boolean zeroThresholdRejected = false;
        try {
            new SlowCallPolicy(0, 10, 40);
        } catch (IllegalArgumentException expected) {
            zeroThresholdRejected = true;
        }
        Check.isTrue("慢调用阈值必须至少 1", zeroThresholdRejected);

        boolean zeroUnitRejected = false;
        try {
            new SlowCallPolicy(25, 0, 40);
        } catch (IllegalArgumentException expected) {
            zeroUnitRejected = true;
        }
        Check.isTrue("冷却换算单位必须至少 1", zeroUnitRejected);

        boolean negativeMaxRejected = false;
        try {
            new SlowCallPolicy(25, 10, -1);
        } catch (IllegalArgumentException expected) {
            negativeMaxRejected = true;
        }
        Check.isTrue("冷却上限不能为负", negativeMaxRejected);

        SlowCallPolicy disabled = new SlowCallPolicy(25, 10, 0);
        Check.eq("冷却上限 0 时 SearchBudget.cooldownTicks 返回 0",
                com.glasstarnight.starwardhearth.search.SearchBudget.cooldownTicks(1000, disabled.slowCallMillis(),
                        disabled.cooldownPerSlowMillis(), disabled.maxCooldownTicks()), 0);
    }

    private static void registry() {
        ResourceLocation id = new ResourceLocation("selftest", "alpha");
        SearchAlgorithm algorithm = stub("selftest", "alpha", Set.of(SearchKind.STRUCTURE));
        SearchAlgorithmRegistry.register(algorithm);
        Check.eq("注册后可按 ID 查到", SearchAlgorithmRegistry.get(id), algorithm);
        Check.isTrue("all() 包含注册的算法", SearchAlgorithmRegistry.all().contains(algorithm));

        boolean duplicateRejected = false;
        try {
            SearchAlgorithmRegistry.register(stub("selftest", "alpha", Set.of(SearchKind.STRUCTURE)));
        } catch (IllegalStateException expected) {
            duplicateRejected = true;
        }
        Check.isTrue("重复 ID 被拒绝", duplicateRejected);

        boolean mainNamespaceRejected = false;
        try {
            SearchAlgorithmRegistry.register(stub("starwardhearth", "hijack", Set.of(SearchKind.STRUCTURE)));
        } catch (IllegalArgumentException expected) {
            mainNamespaceRejected = true;
        }
        Check.isTrue("外部注册不能占用主模组命名空间", mainNamespaceRejected);

        boolean emptyKindsRejected = false;
        try {
            SearchAlgorithmRegistry.register(stub("selftest", "empty", Set.of()));
        } catch (IllegalArgumentException expected) {
            emptyKindsRejected = true;
        }
        Check.isTrue("支持类型为空被拒绝", emptyKindsRejected);

        boolean nullKindsRejected = false;
        try {
            SearchAlgorithmRegistry.register(stub("selftest", "nullkinds", null));
        } catch (IllegalArgumentException expected) {
            nullKindsRejected = true;
        }
        Check.isTrue("支持类型为 null 被拒绝", nullKindsRejected);

        boolean nullIdRejected = false;
        try {
            SearchAlgorithmRegistry.register(new SearchAlgorithm() {
                @Override
                public ResourceLocation id() {
                    return null;
                }

                @Override
                public Set<SearchKind> supportedKinds() {
                    return Set.of(SearchKind.STRUCTURE);
                }

                @Override
                public SearchSession create(SearchContext context) {
                    return null;
                }
            });
        } catch (IllegalArgumentException expected) {
            nullIdRejected = true;
        }
        Check.isTrue("空 ID 被拒绝", nullIdRejected);
    }

    private static SearchAlgorithm stub(String namespace, String path, Set<SearchKind> kinds) {
        return new Stub(new ResourceLocation(namespace, path), kinds);
    }

    private static Function<ResourceLocation, SearchAlgorithm> lookup(SearchAlgorithm... algorithms) {
        return id -> {
            for (SearchAlgorithm algorithm : algorithms) {
                if (algorithm.id().equals(id)) {
                    return algorithm;
                }
            }
            return null;
        };
    }

    private static List<String> ids(List<SearchAlgorithm> algorithms) {
        return algorithms.stream().map(algorithm -> algorithm.id().toString()).toList();
    }

    /**
     * 只提供选择 / 注册校验需要的身份与支持类型；create 永远返回 null（本组断言不会调它）。
     */
    private static final class Stub implements SearchAlgorithm {

        private final ResourceLocation id;
        private final Set<SearchKind> kinds;

        private Stub(ResourceLocation id, Set<SearchKind> kinds) {
            this.id = id;
            this.kinds = kinds;
        }

        @Override
        public ResourceLocation id() {
            return id;
        }

        @Override
        public Set<SearchKind> supportedKinds() {
            return kinds;
        }

        @Override
        public SearchSession create(SearchContext context) {
            return null;
        }
    }
}
