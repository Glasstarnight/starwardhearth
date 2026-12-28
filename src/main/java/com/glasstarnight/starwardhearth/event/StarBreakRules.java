package com.glasstarnight.starwardhearth.event;

import javax.annotation.Nullable;

/**
 * 星核破坏权限的**纯判定**：从“谁在拆、拆的是不是本模组的方块”推到“放不放行”。
 *
 * <p><b>为什么单独抽出来</b>：这段规则原先是 {@link StructureBreakingHandler#canBreak}
 * 里的五条短路，混着 {@code Level} / {@code Player} 取值，纯逻辑自测碰不到。规则本身
 * 只认几个布尔事实，抽出来后五条分支都能进 {@code Selftest}；handler 只负责“从世界和
 * 玩家身上把事实取出来”，不再自己写规则。</p>
 *
 * <p><b>顺序即语义，不能调换</b>：先放行（配置关 / 创造），再看是不是本模组方块，
 * 再看有没有拥有者信息，最后才比拥有者。任何一条写反，都会把“服主清理摆错的星核”
 * 或“旧存档无主星核”锁死在外面。</p>
 *
 * <p><b>为什么“无主放行”</b>：发射器放置、极旧存档可能没有拥有者字段。宁可让这种
 * 星核能被任何人拆，也不能因为数据缺失把玩家锁在自己的方块外面（原逻辑的既定语义）。</p>
 */
public final class StarBreakRules {

    /** 工具类，禁止实例化。 */
    private StarBreakRules() {
    }

    /**
     * 前置豁免：这两种情况直接放行，**不需要查世界**（挖普通方块是高频事件）。
     *
     * @param ownerOnly 配置 {@code stargazing.breakOwnerOnly} 是否开启
     * @param creative  玩家是否创造模式
     * @return 直接放行返回 {@code true}
     */
    public static boolean isExempt(boolean ownerOnly, boolean creative) {
        return !ownerOnly || creative;
    }

    /**
     * 仅拥有者可破坏时的放行判定（前置豁免已经排除，这里只看三条）。
     *
     * @param modBlock 被拆的坐标是否属于本模组（星核本身或已激活结构的成员方块）
     * @param hasOwner 相关星核是否登记了拥有者信息
     * @param owner    玩家是否就是该星核的拥有者
     * @return 允许破坏返回 {@code true}
     */
    public static boolean canBreak(boolean modBlock, boolean hasOwner, boolean owner) {
        if (!modBlock) {
            // 本模组只管自己的方块：不能拦住玩家拆普通的钻石块
            return true;
        }
        if (!hasOwner) {
            // 无主星核（发射器放置 / 极旧存档）宁可放行，也不能把人锁在自己的方块外
            return true;
        }
        return owner;
    }

    /**
     * 星核是否登记了拥有者信息（UUID 或名字任一非空）。
     *
     * @param ownerUuid 拥有者 UUID 字符串，可为 {@code null}
     * @param ownerName 拥有者名字，可为 {@code null}
     * @return 有拥有者信息返回 {@code true}
     */
    public static boolean hasOwnerInfo(@Nullable String ownerUuid, @Nullable String ownerName) {
        return (ownerUuid != null && !ownerUuid.isEmpty())
                || (ownerName != null && !ownerName.isEmpty());
    }
}
