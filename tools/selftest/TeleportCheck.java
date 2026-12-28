import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.GuidingStarEntry;
import com.glasstarnight.starwardhearth.teleport.LandingBounds;
import com.glasstarnight.starwardhearth.teleport.LandingMode;
import com.glasstarnight.starwardhearth.teleport.TeleportFailure;
import com.glasstarnight.starwardhearth.teleport.TeleportGate;
import com.glasstarnight.starwardhearth.teleport.TeleportRouting;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * 观星传送**分流判定**、三种入口共用的前置判定（{@link TeleportGate}）与封闭顶层维度触地高度的
 * 纯逻辑断言：请求指向的是本人引路星还是普通星核、总开关 / 跨维度 / 站桩 / 自身星核这四个共用条件，
 * 以及声明了天花板的维度里触地搜索会从哪一格脚部高度起步。
 *
 * <p>为什么能测：{@link TeleportRouting#selectGuidingStar} 只比较「本人记录」与「请求身份」，
 * 不碰 {@code Level} / {@code Player}，构造两个 UUID 与一条引路星记录即可覆盖全部分支。
 * 这三条分支正是「写错不会编译报错、只会让玩家被错误拒绝或错误传送」的地方。</p>
 *
 * <p>不在这里的：真实传送、落点搜索中的方块交互、代价结算——那些依赖 {@code ServerPlayer}
 * 与世界状态，仍由实机清单覆盖。</p>
 */
final class TeleportCheck {

    private TeleportCheck() {
    }

    static void run() {
        guidingStarRouting();
        roofedFeetTop();
        gateChecks();
        failureArguments();
    }

    /**
     * 共用前置判定：只有“条件不满足”才返回失败，条件满足时必须返回 null（放行）。
     *
     * <p>这些分支写错不会编译报错，只会让玩家被错误拒绝或被错误放行；每条分支都用入口传入的失败
     * 常量做身份断言，顺带锁住“返回的是调用方给的那条提示”这一约定。</p>
     */
    private static void gateChecks() {
        Check.isTrue("传送总开关：开启时放行",
                TeleportGate.checkEnabled(true, TeleportFailure.STARGAZING_DISABLED) == null);
        Check.isTrue("传送总开关：关闭时返回入口自己的失败",
                TeleportGate.checkEnabled(false, TeleportFailure.GUIDING_DISABLED)
                        == TeleportFailure.GUIDING_DISABLED);
        Check.isTrue("跨维度：同维度不受开关影响",
                TeleportGate.checkCrossDimension(false, false, TeleportFailure.CROSS_DIMENSION_DENIED) == null);
        Check.isTrue("跨维度：开启时放行",
                TeleportGate.checkCrossDimension(true, true, TeleportFailure.CROSS_DIMENSION_DENIED) == null);
        Check.isTrue("跨维度：关闭时返回调用方传入的失败",
                TeleportGate.checkCrossDimension(true, false, TeleportFailure.MIRROR_CROSS_DIMENSION_DENIED)
                        == TeleportFailure.MIRROR_CROSS_DIMENSION_DENIED);
        Check.isTrue("站桩：不要求时没站着也放行",
                TeleportGate.checkStandingCore(false, false, TeleportFailure.NEED_STANDING_CORE) == null);
        Check.isTrue("站桩：要求且站着时放行",
                TeleportGate.checkStandingCore(true, true, TeleportFailure.NEED_STANDING_CORE) == null);
        Check.isTrue("站桩：要求但没站着时返回失败",
                TeleportGate.checkStandingCore(true, false, TeleportFailure.NEED_STANDING_CORE)
                        == TeleportFailure.NEED_STANDING_CORE);
        Check.isTrue("自身星核：目标不是脚下时放行",
                TeleportGate.checkSameCore(false, TeleportFailure.SAME_CORE) == null);
        Check.isTrue("自身星核：目标是脚下时返回失败",
                TeleportGate.checkSameCore(true, TeleportFailure.MIRROR_SAME_CORE)
                        == TeleportFailure.MIRROR_SAME_CORE);
    }

    /**
     * 带参数的失败原因：翻译键与参数必须一一对应，否则动作栏会显示成缺参数的句子。
     */
    private static void failureArguments() {
        TeleportFailure empty = TeleportFailure.mirrorEmpty(7);
        Check.eq("失败原因：观星镜充能不足的翻译键", empty.messageKey(),
                "message.starwardhearth.mirror.empty");
        Check.eq("失败原因：观星镜充能不足带最大层数参数", empty.args(), List.of(7));
    }

    private static void roofedFeetTop() {
        // 下界：0 + 128 - 1 = 127 是逻辑封顶，脚部最高 126（头还要占一格）
        Check.eq("封闭顶层：类下界维度的最高脚部高度",
                LandingBounds.roofedFeetTop(0, 256, 128), 126);
        // 主世界式配置（-64 / 320 / 384）：逻辑高度与建筑高度一致时仍被世界顶夹住
        Check.eq("封闭顶层：逻辑高度等于建筑高度时以世界顶为准",
                LandingBounds.roofedFeetTop(-64, 320, 384), 318);
        // 末地式配置（0 / 256 / 256）：边界同样退一格给头部
        Check.eq("封闭顶层：末地式高度配置",
                LandingBounds.roofedFeetTop(0, 256, 256), 254);
        // 数据包把 logicalHeight 写得比世界还高时，仍不能超过可建筑上限
        Check.eq("封闭顶层：逻辑高度超出建筑高度时仍被夹住",
                LandingBounds.roofedFeetTop(0, 256, 512), 254);
    }

    private static void guidingStarRouting() {
        UUID self = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID other = UUID.fromString("22222222-2222-2222-2222-222222222222");
        GuidingStarEntry own = entry(self, 12, 64, -3);

        // 命中：返回的必须是本人那条记录本身（== 而非 equals），否则调用方拿到的可能是另一份副本
        Check.isTrue("引路星：命中返回本人记录", TeleportRouting.selectGuidingStar(own, self) == own);
        // 没有引路星：不会误判成引路星，应落回普通星核校验
        Check.isTrue("没有引路星 -> 普通星核", TeleportRouting.selectGuidingStar(null, self) == null);
        // 身份不匹配：伪造别人的引路星 id 不能命中（包括自己顶替后失效的旧 id）
        Check.isTrue("身份不匹配 -> 普通星核", TeleportRouting.selectGuidingStar(own, other) == null);
    }

    /**
     * 造一条最小可用的引路星记录。
     *
     * <p>坐标 / 目标 / 落点方式都只为通过 record 的规范化构造，不参与分流判定。</p>
     */
    private static GuidingStarEntry entry(UUID id, int x, int y, int z) {
        return new GuidingStarEntry(id, new ResourceLocation("minecraft", "overworld"), new BlockPos(x, y, z),
                SearchKind.STRUCTURE, new ResourceLocation("minecraft", "village"),
                LandingMode.GROUND, "Tester", 0L);
    }
}
