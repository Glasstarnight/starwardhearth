import com.glasstarnight.starwardhearth.meteor.MeteorShower;

/**
 * 流星雨天象层的纯逻辑断言：时间窗位置、跨午夜归属、每夜掷骰与雨窗裁剪。
 *
 * <p>为什么能测：{@link MeteorShower} 只吃 {@code dayTime} 与几个数字，不碰 {@code Level} /
 * 玩家 / 配置——写错不会编译报错，只会表现成「雨窗一过零点就断」「雨窗跑到时间窗外」
 * 或「每次调用结果都不一样」，这些在游戏里极难靠肉眼复现。</p>
 *
 * <p>不在这里的：成批生成、玩家簇、辐射点实际渲染——那需要真实世界，靠
 * {@code /meteor shower} 手测。</p>
 */
final class MeteorShowerCheck {

    private MeteorShowerCheck() {
    }

    static void run() {
        nightClocks();
        showerRolls();
        fivePercentStatistics();
    }

    /** 时间窗位置：普通窗、跨午夜窗与全天窗。 */
    private static void nightClocks() {
        MeteorShower.NightClock normal = MeteorShower.nightClock(24000L + 14000L, 13000, 23000);
        Check.eq("普通窗：夜序号", normal.nightIndex(), 1);
        Check.eq("普通窗：已进入刻数", normal.offsetTicks(), 1000);
        Check.eq("普通窗：窗长", normal.windowLengthTicks(), 10000);
        Check.isTrue("普通窗：起点前不在窗内", MeteorShower.nightClock(24000L + 12999L, 13000, 23000) == null);
        Check.isTrue("普通窗：终点不在窗内（不含）", MeteorShower.nightClock(24000L + 23000L, 13000, 23000) == null);

        MeteorShower.NightClock beforeMidnight = MeteorShower.nightClock(24000L + 23000L, 22000, 1300);
        Check.eq("跨午夜窗：午夜前夜序号", beforeMidnight.nightIndex(), 1);
        Check.eq("跨午夜窗：午夜前偏移", beforeMidnight.offsetTicks(), 1000);
        Check.eq("跨午夜窗：窗长", beforeMidnight.windowLengthTicks(), 3300);

        // 次日 1:00（dayTime = 2×24000 + 1000）：仍应归到前一晚
        MeteorShower.NightClock afterMidnight = MeteorShower.nightClock(2L * 24000L + 1000L, 22000, 1300);
        Check.eq("跨午夜窗：过零点仍属同一夜", afterMidnight.nightIndex(), 1);
        Check.eq("跨午夜窗：过零点偏移", afterMidnight.offsetTicks(), 3000);
        Check.isTrue("跨午夜窗：白天不在窗内", MeteorShower.nightClock(2L * 24000L + 5000L, 22000, 1300) == null);

        MeteorShower.NightClock always = MeteorShower.nightClock(2L * 24000L + 2000L, 0, 24000);
        Check.eq("全天窗：夜序号", always.nightIndex(), 2);
        Check.eq("全天窗：偏移", always.offsetTicks(), 2000);
        Check.eq("全天窗：窗长", always.windowLengthTicks(), 24000);
    }

    /** 每夜掷骰、雨窗位置与裁剪。 */
    private static void showerRolls() {
        Check.isTrue("概率 0 永无雨", MeteorShower.showerFor(5L, 10000, 2400, 0.0D) == null);
        Check.isTrue("窗长为 0 无雨", MeteorShower.showerFor(5L, 0, 2400, 100.0D) == null);
        Check.isTrue("时长为 0 无雨", MeteorShower.showerFor(5L, 10000, 0, 100.0D) == null);

        MeteorShower.Shower first = MeteorShower.showerFor(7L, 10000, 2400, 100.0D);
        MeteorShower.Shower second = MeteorShower.showerFor(7L, 10000, 2400, 100.0D);
        Check.isTrue("概率 100 必有雨", first != null);
        Check.eq("同一夜重复调用结果一致", first, second);
        Check.eq("雨窗时长", first.durationTicks(), 2400);
        Check.isTrue("雨窗起点落在时间窗内", first.startOffsetTicks() >= 0 && first.startOffsetTicks() <= 7600);
        Check.isTrue("雨窗起点生效", first.isActiveAt(first.startOffsetTicks()));
        Check.isTrue("雨窗终点不含", !first.isActiveAt(first.startOffsetTicks() + first.durationTicks()));
        Check.isTrue("辐射点方位角在 0~2π",
                first.radiantAzimuthRad() >= 0.0D && first.radiantAzimuthRad() < Math.PI * 2.0D);

        MeteorShower.Shower clipped = MeteorShower.showerFor(9L, 1000, 2400, 100.0D);
        Check.eq("雨窗比时间窗长时裁成窗长", clipped.durationTicks(), 1000);
        Check.eq("裁成窗长后只能从 0 开始", clipped.startOffsetTicks(), 0);

        // 概率小于 100 时不是每夜都有：至少能碰到一个有雨、一个无雨的夜
        boolean sawShower = false;
        boolean sawClear = false;
        for (long night = 0; night < 200 && !(sawShower && sawClear); night++) {
            MeteorShower.Shower shower = MeteorShower.showerFor(night, 10000, 2400, 50.0D);
            if (shower == null) {
                sawClear = true;
            } else {
                sawShower = true;
            }
        }
        Check.isTrue("概率 50 既有无雨夜也有有雨夜", sawShower && sawClear);
    }

    /**
     * 5% 的真实分布：固定种子下连续一万夜的命中数应接近 500（容差 450~550，约 ±4.5σ）。
     *
     * <p>为什么断言这个：作者问「5% 不好统计」——天象层是纯函数，直接扫夜序号就行，
     * 不需要在游戏里等 1 万个夜晚（那是 140 天现实时间）。因为种子固定，结果不会 flake。</p>
     */
    private static void fivePercentStatistics() {
        int nights = 10000;
        int rainy = 0;
        for (long night = 0; night < nights; night++) {
            if (MeteorShower.showerFor(night, 10000, 2400, 5.0D) != null) {
                rainy++;
            }
        }
        Check.isTrue("5% 概率在 10000 夜里命中 " + rainy + " 次（容差 450~550）",
                rainy >= 450 && rainy <= 550);
    }
}
