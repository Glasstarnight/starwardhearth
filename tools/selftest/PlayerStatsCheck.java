import com.glasstarnight.starwardhearth.stat.FlavorStatDelta;

/**
 * 原版统计的风味等级换算断言：附加 / 升级 / 剥离的口径边界。
 *
 * <p>写错不会编译报错，只会让统计数字变成另一种意思：例如把一次 0→3 级记成 3 次附加，
 * 或把升级算成附加。纯计算由 {@link FlavorStatDelta} 提供，不启动 Minecraft。</p>
 */
final class PlayerStatsCheck {

    private PlayerStatsCheck() {
    }

    /** 跑本组全部断言（由 SelftestMain 调用）。 */
    static void run() {
        Check.eq("新风味 0→1：附加 1、升级 0、剥离 0",
                FlavorStatDelta.of(0, 1), new FlavorStatDelta.Counts(1, 0, 0));
        Check.eq("新风味 0→3：附加 1、升级 2、剥离 0",
                FlavorStatDelta.of(0, 3), new FlavorStatDelta.Counts(1, 2, 0));
        Check.eq("已有风味 2→5：附加 0、升级 3、剥离 0",
                FlavorStatDelta.of(2, 5), new FlavorStatDelta.Counts(0, 3, 0));
        Check.eq("已有风味 4→1：附加 0、升级 0、剥离 3",
                FlavorStatDelta.of(4, 1), new FlavorStatDelta.Counts(0, 0, 3));
        Check.eq("风味 1→0：只算剥离 1 级",
                FlavorStatDelta.of(1, 0), new FlavorStatDelta.Counts(0, 0, 1));
        Check.eq("等级不变：三类都为 0",
                FlavorStatDelta.of(2, 2), new FlavorStatDelta.Counts(0, 0, 0));
        Check.eq("0→0：三类都为 0",
                FlavorStatDelta.of(0, 0), new FlavorStatDelta.Counts(0, 0, 0));
    }
}
