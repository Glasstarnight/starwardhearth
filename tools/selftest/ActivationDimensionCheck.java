import com.glasstarnight.starwardhearth.config.ActivationDimensionRule;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 星引激活维度限制的纯逻辑断言：白名单 / 黑名单优先级、空名单语义与解析容错。
 */
final class ActivationDimensionCheck {
    private ActivationDimensionCheck() {
    }

    /**
     * 跑一遍星引激活维度限制的断言。
     */
    static void run() {
        ResourceLocation overworld = new ResourceLocation("minecraft", "overworld");
        ResourceLocation nether = new ResourceLocation("minecraft", "the_nether");
        ResourceLocation twilight = new ResourceLocation("twilightforest", "twilight_forest");

        // 两个名单都空 = 不限制（功能默认必须与未加此功能前一致）
        Check.isTrue("激活名单：两名单都空 = 允许",
                ActivationDimensionRule.allows(overworld, Set.of(), Set.of()));

        // 白名单为空时只有黑名单生效
        Check.isTrue("激活名单：黑名单命中 = 拒绝",
                !ActivationDimensionRule.allows(overworld, Set.of(), Set.of(overworld)));
        Check.isTrue("激活名单：黑名单未命中 = 允许",
                ActivationDimensionRule.allows(nether, Set.of(), Set.of(overworld)));

        // 白名单非空：只放行名单里的维度
        Check.isTrue("激活名单：白名单内 = 允许",
                ActivationDimensionRule.allows(overworld, Set.of(overworld), Set.of()));
        Check.isTrue("激活名单：白名单外 = 拒绝",
                !ActivationDimensionRule.allows(nether, Set.of(overworld), Set.of()));

        // 同时命中两份名单：黑名单优先（作者确认的语义）
        Check.isTrue("激活名单：黑名单优先于白名单",
                !ActivationDimensionRule.allows(overworld, Set.of(overworld), Set.of(overworld)));

        // 解析：去空白、去重、非法条目跳过、null 跳过（宽松解析不让整份配置失效）
        List<String> entries = new ArrayList<>();
        entries.add(" minecraft:overworld ");
        entries.add("minecraft:overworld");
        entries.add("twilightforest:twilight_forest");
        entries.add("not a valid dimension!");
        entries.add(null);
        Set<ResourceLocation> parsed = ActivationDimensionRule.parse(entries, "白名单");
        Check.eq("激活名单：解析后有效维度数", parsed.size(), 2);
        Check.isTrue("激活名单：解析保留主世界", parsed.contains(overworld));
        Check.isTrue("激活名单：解析保留模组维度", parsed.contains(twilight));
        Check.isTrue("激活名单：空列表解析为空",
                ActivationDimensionRule.parse(List.of(), "黑名单").isEmpty());
    }
}
