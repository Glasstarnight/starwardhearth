import com.glasstarnight.starwardhearth.event.StarBreakRules;

/**
 * 星核破坏权限的纯逻辑断言：配置豁免、创造豁免、无关方块 / 无主放行、拥有者判定。
 *
 * <p>为什么能测：{@link StarBreakRules} 只认布尔事实，不碰 {@code Level} / {@code Player}。
 * 这五条规则任何一条写反，都不会编译报错，只会表现为「服主清不掉摆错的星核」或
 * 「玩家被挡在别人的星引外面 / 能拆别人的星引」，纯靠实机很难覆盖全部分支。</p>
 *
 * <p>不在这里的：规则接进 {@code BreakEvent} 之后的副作用（首次挖掘取消、结构解除、
 * 方块移除后的注册表注销 / 成员还原 / 掉落）——那需要真实世界，见 GameTest 待办。</p>
 */
final class BreakCheck {

    private BreakCheck() {
    }

    static void run() {
        exemptions();
        ownerOnlyRules();
        ownerInfo();
    }

    /** 前置豁免：配置关闭或创造模式时直接放行，不查世界。 */
    private static void exemptions() {
        Check.isTrue("配置关闭 -> 放行", StarBreakRules.isExempt(false, false));
        Check.isTrue("配置关闭 + 创造 -> 放行", StarBreakRules.isExempt(false, true));
        Check.isTrue("配置开启 + 创造 -> 放行", StarBreakRules.isExempt(true, true));
        Check.isTrue("配置开启 + 生存 -> 不豁免", !StarBreakRules.isExempt(true, false));
    }

    /** 仅拥有者可破坏时的三条规则：无关方块、无主、拥有者。 */
    private static void ownerOnlyRules() {
        Check.isTrue("无关方块 -> 放行", StarBreakRules.canBreak(false, false, false));
        Check.isTrue("无关方块（即便有主） -> 放行", StarBreakRules.canBreak(false, true, false));
        Check.isTrue("本模组方块 + 无主 -> 放行", StarBreakRules.canBreak(true, false, false));
        Check.isTrue("本模组方块 + 有主 + 本人 -> 放行", StarBreakRules.canBreak(true, true, true));
        // 唯一拒绝分支：本模组方块、有主、但不是本人
        Check.isTrue("本模组方块 + 有主 + 非本人 -> 拒绝", !StarBreakRules.canBreak(true, true, false));
    }

    /** 拥有者信息判定：UUID 优先，名字兜底，空串 / null 都不算。 */
    private static void ownerInfo() {
        Check.isTrue("UUID 与名字都空 -> 无主", !StarBreakRules.hasOwnerInfo("", ""));
        Check.isTrue("两者都是 null -> 无主", !StarBreakRules.hasOwnerInfo(null, null));
        Check.isTrue("只有 UUID -> 有主", StarBreakRules.hasOwnerInfo("uuid", ""));
        Check.isTrue("只有名字（旧存档） -> 有主", StarBreakRules.hasOwnerInfo("", "Alice"));
        Check.isTrue("UUID 与名字都有 -> 有主", StarBreakRules.hasOwnerInfo("uuid", "Alice"));
    }
}
