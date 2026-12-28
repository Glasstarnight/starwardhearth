import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.search.SearchGate;
import com.glasstarnight.starwardhearth.search.SearchGate.Reason;
import com.glasstarnight.starwardhearth.search.SearchGate.Stage;
import com.glasstarnight.starwardhearth.api.SearchKind;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * 占星仪请求校验链（{@link SearchGate}）的纯逻辑断言：三条入口的阶段顺序、逐阶段失败原因、
 * 短路（失败后的阶段不再询问）、首个失败优先、按目标类型选路径与结果状态码映射。
 *
 * <p>这些顺序原先内联在 {@code AstrolabeSearchService}：开关与距离谁先判、冷却是否排在目标
 * 校验前、半径超限时会不会扣经验（RADIUS 排在 TOLL 前），都属于「写错不会编译报错、
 * 只会静默改变行为」的分支；拆到 {@link SearchGate} 后逐条锁死。</p>
 */
final class SearchGateCheck {

    private SearchGateCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        paths();
        entries();
        shortCircuit();
        reasons();
        failureArgs();
    }

    /**
     * 三条入口 + 两条搜索路径的固定顺序。
     */
    private static void paths() {
        Check.eq("打开界面路径固定（开关→距离→占星仪→可见星引）",
                SearchGate.OPEN_PATH,
                List.of(Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR));
        Check.eq("开始搜索（结构）路径固定（前置→冷却→结构目标→半径→算法→收费）",
                SearchGate.SEARCH_STRUCTURE_PATH,
                List.of(Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR,
                        Stage.COOLDOWN, Stage.STRUCTURE_TARGET, Stage.RADIUS, Stage.ALGORITHM, Stage.TOLL));
        Check.eq("开始搜索（群系）路径固定（前置→冷却→群系目标→半径→算法→收费）",
                SearchGate.SEARCH_BIOME_PATH,
                List.of(Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR,
                        Stage.COOLDOWN, Stage.BIOME_TARGET, Stage.RADIUS, Stage.ALGORITHM, Stage.TOLL));
        Check.eq("设为引路星路径固定（引路星开关→总开关→距离→占星仪→可见星引→记录）",
                SearchGate.GUIDING_PATH,
                List.of(Stage.GUIDING_ENABLED, Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE,
                        Stage.VISIBLE_STAR, Stage.RECORDED));
        Check.eq("searchPath 群系走群系路径", SearchGate.searchPath(SearchKind.BIOME), SearchGate.SEARCH_BIOME_PATH);
        Check.eq("searchPath 结构走结构路径",
                SearchGate.searchPath(SearchKind.STRUCTURE), SearchGate.SEARCH_STRUCTURE_PATH);
        Check.eq("searchPath null 按结构处理", SearchGate.searchPath(null), SearchGate.SEARCH_STRUCTURE_PATH);

        // 结构路径与群系路径只在目标阶段不同；公共前置 / 冷却 / 半径 / 收费必须逐个相同
        boolean sameSkeleton = SearchGate.SEARCH_STRUCTURE_PATH.size() == SearchGate.SEARCH_BIOME_PATH.size();
        for (int i = 0; sameSkeleton && i < SearchGate.SEARCH_STRUCTURE_PATH.size(); i++) {
            Stage structureStage = SearchGate.SEARCH_STRUCTURE_PATH.get(i);
            Stage biomeStage = SearchGate.SEARCH_BIOME_PATH.get(i);
            boolean targetSlot = structureStage == Stage.STRUCTURE_TARGET || biomeStage == Stage.BIOME_TARGET;
            if (targetSlot) {
                sameSkeleton = structureStage == Stage.STRUCTURE_TARGET && biomeStage == Stage.BIOME_TARGET;
            } else {
                sameSkeleton = structureStage == biomeStage;
            }
        }
        Check.isTrue("结构与群系搜索路径只在目标阶段不同", sameSkeleton);

        int tollAt = SearchGate.SEARCH_STRUCTURE_PATH.indexOf(Stage.TOLL);
        int radiusAt = SearchGate.SEARCH_STRUCTURE_PATH.indexOf(Stage.RADIUS);
        int algorithmAt = SearchGate.SEARCH_STRUCTURE_PATH.indexOf(Stage.ALGORITHM);
        Check.isTrue("半径判定排在收费判定之前（半径超限时不扣经验）",
                radiusAt >= 0 && tollAt > radiusAt);
        Check.isTrue("算法判定排在收费判定之前（建会话失败不扣经验）",
                algorithmAt >= 0 && tollAt > algorithmAt);
        Check.isTrue("冷却排在目标校验之前",
                SearchGate.SEARCH_STRUCTURE_PATH.indexOf(Stage.COOLDOWN)
                        < SearchGate.SEARCH_STRUCTURE_PATH.indexOf(Stage.STRUCTURE_TARGET));
    }

    /**
     * 每条入口逐阶段注入失败：原因取自阶段映射、且只询问到失败阶段。
     */
    private static void entries() {
        entryPass("打开界面", SearchGate.OPEN_PATH);
        for (Stage stage : SearchGate.OPEN_PATH) {
            entryFailAt("打开界面", SearchGate.OPEN_PATH, stage);
        }
        entryPass("开始搜索（结构）", SearchGate.SEARCH_STRUCTURE_PATH);
        for (Stage stage : SearchGate.SEARCH_STRUCTURE_PATH) {
            entryFailAt("开始搜索（结构）", SearchGate.SEARCH_STRUCTURE_PATH, stage);
        }
        entryPass("开始搜索（群系）", SearchGate.SEARCH_BIOME_PATH);
        for (Stage stage : SearchGate.SEARCH_BIOME_PATH) {
            entryFailAt("开始搜索（群系）", SearchGate.SEARCH_BIOME_PATH, stage);
        }
        entryPass("设为引路星", SearchGate.GUIDING_PATH);
        for (Stage stage : SearchGate.GUIDING_PATH) {
            entryFailAt("设为引路星", SearchGate.GUIDING_PATH, stage);
        }
    }

    /**
     * 多个阶段同时不通过时的优先级与入口差异（同一条校验在不同入口里的位置不同）。
     */
    private static void shortCircuit() {
        List<Stage> asked = new ArrayList<>();
        Reason result = SearchGate.firstFailure(SearchGate.SEARCH_STRUCTURE_PATH, stage -> {
            asked.add(stage);
            return stage == Stage.RANGE || stage == Stage.COOLDOWN || stage == Stage.TOLL;
        });
        Check.eq("多个阶段不通过时取路径中靠前的 TOO_FAR", result, Reason.TOO_FAR);
        Check.eq("多个阶段不通过时只询问到 RANGE 为止",
                asked, List.of(Stage.SEARCH_ENABLED, Stage.RANGE));

        Reason guiding = SearchGate.firstFailure(SearchGate.GUIDING_PATH,
                stage -> stage == Stage.GUIDING_ENABLED || stage == Stage.SEARCH_ENABLED);
        Check.eq("引路星路径：引路星总开关先于搜索总开关", guiding, Reason.GUIDING_DISABLED);
        Reason open = SearchGate.firstFailure(SearchGate.OPEN_PATH,
                stage -> stage == Stage.GUIDING_ENABLED || stage == Stage.SEARCH_ENABLED);
        Check.eq("打开界面路径不含引路星总开关，总开关关闭时回 DISABLED", open, Reason.DISABLED);

        List<Stage> targetAsked = new ArrayList<>();
        Reason invalid = SearchGate.firstFailure(SearchGate.SEARCH_BIOME_PATH, stage -> {
            targetAsked.add(stage);
            return stage == Stage.BIOME_TARGET;
        });
        Check.eq("群系路径目标缺失 → INVALID_TARGET", invalid, Reason.INVALID_TARGET);
        Check.eq("群系路径目标校验前只走完公共前置与冷却",
                targetAsked,
                List.of(Stage.SEARCH_ENABLED, Stage.RANGE, Stage.ASTROLABE, Stage.VISIBLE_STAR,
                        Stage.COOLDOWN, Stage.BIOME_TARGET));

        Reason invalidSet = SearchGate.firstFailure(SearchGate.SEARCH_STRUCTURE_PATH,
                stage -> stage == Stage.STRUCTURE_TARGET);
        Check.eq("结构路径目标缺失 → INVALID_SET", invalidSet, Reason.INVALID_SET);
    }

    /**
     * 阶段 → 原因、原因 → 状态码 / 翻译键的对应关系。
     */
    private static void reasons() {
        Check.eq("阶段 GUIDING_ENABLED → GUIDING_DISABLED", Stage.GUIDING_ENABLED.failure(), Reason.GUIDING_DISABLED);
        Check.eq("阶段 SEARCH_ENABLED → DISABLED", Stage.SEARCH_ENABLED.failure(), Reason.DISABLED);
        Check.eq("阶段 RANGE → TOO_FAR", Stage.RANGE.failure(), Reason.TOO_FAR);
        Check.eq("阶段 ASTROLABE → UNAVAILABLE", Stage.ASTROLABE.failure(), Reason.UNAVAILABLE);
        Check.eq("阶段 VISIBLE_STAR → NO_STAR", Stage.VISIBLE_STAR.failure(), Reason.NO_STAR);
        Check.eq("阶段 COOLDOWN → COOLDOWN", Stage.COOLDOWN.failure(), Reason.COOLDOWN);
        Check.eq("阶段 BIOME_TARGET → INVALID_TARGET", Stage.BIOME_TARGET.failure(), Reason.INVALID_TARGET);
        Check.eq("阶段 STRUCTURE_TARGET → INVALID_SET", Stage.STRUCTURE_TARGET.failure(), Reason.INVALID_SET);
        Check.eq("阶段 TOLL → NO_EXPERIENCE", Stage.TOLL.failure(), Reason.NO_EXPERIENCE);
        Check.eq("阶段 RADIUS → RADIUS_TOO_LARGE", Stage.RADIUS.failure(), Reason.RADIUS_TOO_LARGE);
        Check.eq("阶段 ALGORITHM → ALGORITHM_UNAVAILABLE", Stage.ALGORITHM.failure(),
                Reason.ALGORITHM_UNAVAILABLE);
        Check.eq("阶段 RECORDED → NOT_RECORDED", Stage.RECORDED.failure(), Reason.NOT_RECORDED);

        Check.eq("DISABLED 状态码 = STATUS_DISABLED",
                Reason.DISABLED.status(), AstrolabeSearchResultMessage.STATUS_DISABLED);
        Check.eq("TOO_FAR 状态码 = STATUS_TOO_FAR",
                Reason.TOO_FAR.status(), AstrolabeSearchResultMessage.STATUS_TOO_FAR);
        Check.eq("UNAVAILABLE 状态码 = STATUS_UNAVAILABLE",
                Reason.UNAVAILABLE.status(), AstrolabeSearchResultMessage.STATUS_UNAVAILABLE);
        Check.eq("NO_STAR 状态码 = STATUS_NO_STAR",
                Reason.NO_STAR.status(), AstrolabeSearchResultMessage.STATUS_NO_STAR);
        Check.eq("COOLDOWN 状态码 = STATUS_COOLDOWN",
                Reason.COOLDOWN.status(), AstrolabeSearchResultMessage.STATUS_COOLDOWN);
        Check.eq("INVALID_TARGET 状态码 = STATUS_INVALID_SET",
                Reason.INVALID_TARGET.status(), AstrolabeSearchResultMessage.STATUS_INVALID_SET);
        Check.eq("INVALID_SET 状态码 = STATUS_INVALID_SET",
                Reason.INVALID_SET.status(), AstrolabeSearchResultMessage.STATUS_INVALID_SET);
        Check.eq("NO_EXPERIENCE 状态码 = STATUS_NO_EXPERIENCE",
                Reason.NO_EXPERIENCE.status(), AstrolabeSearchResultMessage.STATUS_NO_EXPERIENCE);
        Check.eq("RADIUS_TOO_LARGE 状态码 = STATUS_RADIUS_TOO_LARGE",
                Reason.RADIUS_TOO_LARGE.status(), AstrolabeSearchResultMessage.STATUS_RADIUS_TOO_LARGE);
        Check.eq("ALGORITHM_UNAVAILABLE 状态码 = STATUS_ERROR",
                Reason.ALGORITHM_UNAVAILABLE.status(), AstrolabeSearchResultMessage.STATUS_ERROR);
        Check.eq("GUIDING_DISABLED 不回结果包", Reason.GUIDING_DISABLED.status(), SearchGate.NO_STATUS);
        Check.eq("NOT_RECORDED 不回结果包", Reason.NOT_RECORDED.status(), SearchGate.NO_STATUS);

        boolean allKeyed = true;
        for (Reason reason : Reason.values()) {
            if (reason.messageKey() == null || !reason.messageKey().startsWith("message.starwardhearth.astrolabe.")) {
                allKeyed = false;
            }
        }
        Check.isTrue("所有原因都带占星仪翻译键前缀", allKeyed);
    }

    /**
     * 拒绝提示的翻译参数：冷却带剩余秒数、经验不足带所需等级；其余原因无参数，
     * 而且只有用得到参数的原因才去读对应事实（保持校验链的惰性短路）。
     */
    private static void failureArgs() {
        int[] reads = new int[2];
        IntSupplier cooldown = () -> {
            reads[0]++;
            return 7;
        };
        IntSupplier toll = () -> {
            reads[1]++;
            return 3;
        };

        Object[] cooldownArgs = SearchGate.failureArgs(Reason.COOLDOWN, cooldown, toll);
        Check.eq("COOLDOWN 提示参数数量 = 1", cooldownArgs.length, 1);
        Check.eq("COOLDOWN 提示参数 = 剩余秒数", cooldownArgs[0], 7);
        Check.eq("COOLDOWN 只读取冷却事实（冷却/收费）", reads[0] + "/" + reads[1], "1/0");

        reads[0] = 0;
        reads[1] = 0;
        Object[] tollArgs = SearchGate.failureArgs(Reason.NO_EXPERIENCE, cooldown, toll);
        Check.eq("NO_EXPERIENCE 提示参数数量 = 1", tollArgs.length, 1);
        Check.eq("NO_EXPERIENCE 提示参数 = 所需等级", tollArgs[0], 3);
        Check.eq("NO_EXPERIENCE 只读取收费事实（冷却/收费）", reads[0] + "/" + reads[1], "0/1");

        reads[0] = 0;
        reads[1] = 0;
        Object[] noneArgs = SearchGate.failureArgs(Reason.DISABLED, cooldown, toll);
        Check.eq("DISABLED 提示参数为空", noneArgs.length, 0);
        Check.eq("DISABLED 不读取任何事实（冷却/收费）", reads[0] + "/" + reads[1], "0/0");

        boolean onlyTwo = true;
        for (Reason reason : Reason.values()) {
            Object[] args = SearchGate.failureArgs(reason, () -> 1, () -> 2);
            boolean shouldHaveArgs = reason == Reason.COOLDOWN || reason == Reason.NO_EXPERIENCE;
            if ((args.length > 0) != shouldHaveArgs) {
                onlyTwo = false;
            }
        }
        Check.isTrue("只有 COOLDOWN / NO_EXPERIENCE 带提示参数", onlyTwo);
    }

    /**
     * 全部阶段通过：返回 null，且每个阶段恰好询问一次、顺序与路径一致。
     */
    private static void entryPass(String label, List<Stage> path) {
        List<Stage> asked = new ArrayList<>();
        Reason result = SearchGate.firstFailure(path, stage -> {
            asked.add(stage);
            return false;
        });
        Check.eq(label + "：全部通过返回 null", result, null);
        Check.eq(label + "：全部通过时每个阶段恰好询问一次", asked, path);
    }

    /**
     * 指定阶段失败：返回该阶段的原因，询问序列停在失败阶段。
     */
    private static void entryFailAt(String label, List<Stage> path, Stage failAt) {
        List<Stage> asked = new ArrayList<>();
        Reason result = SearchGate.firstFailure(path, stage -> {
            asked.add(stage);
            return stage == failAt;
        });
        Check.eq(label + "：" + failAt + " 不通过 → " + failAt.failure(), result, failAt.failure());
        Check.eq(label + "：" + failAt + " 不通过时只询问到该阶段", asked,
                path.subList(0, path.indexOf(failAt) + 1));
    }
}
