import com.glasstarnight.starwardhearth.star.StabilityMath;
import com.glasstarnight.starwardhearth.star.StabilityRepairRules;
import com.glasstarnight.starwardhearth.star.StabilitySettings;
import com.glasstarnight.starwardhearth.star.StabilityState;
import net.minecraft.nbt.CompoundTag;

import java.util.List;

/**
 * 星引稳定度纯逻辑断言：初始值 / 伤害扣减 / 自然演变与恶化 / 材料修复 / 关闭锁存 / 向上取整 / NBT 往返。
 *
 * <p>时序类断言集中在 {@link StabilityMath} 这一份纯函数上：服务端实际执行的每秒扫描、
 * 受伤事件与材料修复都调用它。真实世界的“玩家是否在领域内”“哪些生物算敌对”“右键是否
 * 被正确拦截”不在纯逻辑层，需作者在 runClient / gameTestServer 里验证。</p>
 */
final class StabilityCheck {

    private StabilityCheck() {
    }

    static void run() {
        initialAndSettings();
        damage();
        recovery();
        negativeSnowball();
        repair();
        reconcileAndReschedule();
        formatting();
        ceilingRules();
        nbtRoundTrip();
        repairRules();
    }

    private static StabilitySettings fixed() {
        return StabilitySettings.of(-200, 100, 10, 1.0D, false, 10, 10, 30, 10);
    }

    private static void initialAndSettings() {
        StabilitySettings settings = fixed();
        Check.eq("稳定度下限", settings.min(), -200.0D);
        Check.eq("稳定度上限", settings.max(), 100.0D);
        Check.eq("稳定度初始值", settings.initial(), 10.0D);
        Check.eq("首次等待刻（30 秒）", settings.firstTicks(), 600L);
        Check.eq("重复间隔刻（10 秒）", settings.repeatTicks(), 200L);

        StabilityState state = StabilityMath.initial(settings, 0L, true);
        Check.eq("初始值=10", state.value(), 10.0D);
        Check.eq("初始下次变化=600", state.nextChangeTick(), 600L);
        Check.isTrue("初始未关闭", !state.closed());

        StabilitySettings normalized = StabilitySettings.of(-300, 50, 999, 1.0D, false, 10, 10, 30, 10);
        Check.eq("初始值超上限时夹到上限", normalized.initial(), 50.0D);
        StabilitySettings clamped = StabilitySettings.of(-300, 50, -999, 1.0D, false, 10, 10, 30, 10);
        Check.eq("初始值超下限时夹到下限", clamped.initial(), -300.0D);

        StabilityState atMin = StabilityMath.initial(
                StabilitySettings.of(-200, 100, -250, 1.0D, false, 10, 10, 30, 10), 0L, true);
        Check.isTrue("初始值夹到下限并关闭", atMin.closed() && atMin.value() == -200.0D);
        StabilityState noSchedule = StabilityMath.initial(
                StabilitySettings.of(-200, 100, 10, 1.0D, false, 10, 10, 30, 10), 0L, false);
        Check.eq("不排程时下次变化=-1", noSchedule.nextChangeTick(), StabilityState.NO_SCHEDULE);
    }

    private static void damage() {
        StabilitySettings settings = fixed();
        StabilityState state = StabilityMath.initial(settings, 0L, true);
        StabilityState hurt = StabilityMath.damage(state, 3.0D, 100L, settings);
        Check.eq("受到 3 点原始伤害", hurt.value(), 7.0D);
        Check.eq("受伤重置无损失计时（100+600）", hurt.nextChangeTick(), 700L);
        Check.isTrue("未到下限不关闭", !hurt.closed());

        StabilityState deep = StabilityMath.damage(state, 30.0D, 0L, settings);
        Check.eq("掉进负区间", deep.value(), -20.0D);
        Check.isTrue("负区间但未到下限仍不关闭", !deep.closed());

        StabilityState bottom = StabilityMath.damage(state, 250.0D, 0L, settings);
        Check.eq("跌至下限时夹到 -200", bottom.value(), -200.0D);
        Check.isTrue("跌至下限关闭", bottom.closed());
        Check.eq("关闭后停止排程", bottom.nextChangeTick(), StabilityState.NO_SCHEDULE);
        StabilityState afterClose = StabilityMath.damage(bottom, 50.0D, 1000L, settings);
        Check.isTrue("关闭状态受伤不再改动", afterClose.equals(bottom));

        StabilityState zero = StabilityMath.damage(state, 10.0D, 0L, settings);
        Check.eq("恰好扣到 0", zero.value(), 0.0D);
        Check.isTrue("0 不关闭（下限不是 0）", !zero.closed());
        Check.eq("0 不排定自然变化", zero.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilitySettings zeroMultiplier = StabilitySettings.of(-200, 100, 10, 0.0D, false, 10, 10, 30, 10);
        StabilityState notHurt = StabilityMath.damage(state, 500.0D, 100L, zeroMultiplier);
        Check.isTrue("倍率 0 时不扣稳定值也不重置计时", notHurt.equals(state));
    }

    private static void recovery() {
        StabilitySettings settings = fixed();
        StabilityState state = StabilityMath.initial(settings, 0L, true);
        StabilityState first = StabilityMath.advance(state, 599L, settings);
        Check.isTrue("未到等待时间不恢复", first.equals(state));
        StabilityState atWait = StabilityMath.advance(state, 600L, settings);
        Check.eq("30 秒后第一次恢复 +10", atWait.value(), 20.0D);
        Check.eq("下次变化=800", atWait.nextChangeTick(), 800L);
        StabilityState two = StabilityMath.advance(atWait, 1000L, settings);
        Check.eq("补齐两个间隔（800 / 1000）", two.value(), 40.0D);
        Check.eq("下次变化=1200", two.nextChangeTick(), 1200L);

        StabilityState full = new StabilityState(95.0D, 600L, false);
        StabilityState capped = StabilityMath.advance(full, 600L, settings);
        Check.eq("恢复不超上限", capped.value(), 100.0D);
        Check.eq("满值停止排程", capped.nextChangeTick(), StabilityState.NO_SCHEDULE);
        Check.isTrue("满值不关闭", !capped.closed());
    }

    private static void negativeSnowball() {
        StabilitySettings settings = fixed();
        StabilityState state = new StabilityState(-20.0D, 600L, false);
        StabilityState first = StabilityMath.advance(state, 600L, settings);
        Check.eq("负区间每个间隔 -10", first.value(), -30.0D);
        Check.isTrue("负区间未到下限不关闭", !first.closed());
        StabilityState later = StabilityMath.advance(state, 6000L, settings);
        Check.eq("负区间雪崩到下限", later.value(), -200.0D);
        Check.isTrue("雪崩到下限后关闭", later.closed());
        Check.eq("关闭后停止排程", later.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilitySettings percent = StabilitySettings.of(-200, 100, 10, 1.0D, true, 10, 10, 30, 10);
        StabilityState percentState = new StabilityState(-100.0D, 600L, false);
        StabilityState percentFirst = StabilityMath.advance(percentState, 600L, percent);
        Check.isTrue("百分比负区间按绝对值继续恶化", Math.abs(percentFirst.value() - (-110.0D)) < 1e-9D);

        StabilityState percentPositive = new StabilityState(90.0D, 600L, false);
        StabilityState percentUp = StabilityMath.advance(percentPositive, 600L, percent);
        Check.isTrue("百分比正区间按当前值恢复", Math.abs(percentUp.value() - 99.0D) < 1e-9D);
        StabilityState percentFull = StabilityMath.advance(
                new StabilityState(95.0D, 600L, false), 600L, percent);
        Check.eq("百分比恢复不超上限", percentFull.value(), 100.0D);
        Check.eq("百分比正区间满值后停止排程", percentFull.nextChangeTick(),
                StabilityState.NO_SCHEDULE);

        StabilityState balanced = new StabilityState(0.0D, 600L, false);
        StabilityState still = StabilityMath.advance(balanced, 5000L, settings);
        Check.isTrue("0 保持平衡且不排程",
                still.value() == 0.0D && still.nextChangeTick() == StabilityState.NO_SCHEDULE);
    }

    private static void repair() {
        StabilitySettings settings = fixed();
        StabilityState closed = new StabilityState(-50.0D, StabilityState.NO_SCHEDULE, true);
        StabilityState repaired = StabilityMath.repair(closed, 10.0D, 100L, settings);
        Check.eq("关闭中修 -50 → -40", repaired.value(), -40.0D);
        Check.isTrue("仍≤0时保持关闭", repaired.closed());
        Check.eq("修复重置无损失计时（100+600）", repaired.nextChangeTick(), 700L);

        StabilityState crossed = StabilityMath.repair(
                new StabilityState(-5.0D, StabilityState.NO_SCHEDULE, true), 10.0D, 100L, settings);
        Check.eq("-5 + 10 = 5", crossed.value(), 5.0D);
        Check.isTrue("修到 0 以上解除关闭", !crossed.closed());

        StabilityState toZero = StabilityMath.repair(
                new StabilityState(-10.0D, StabilityState.NO_SCHEDULE, true), 10.0D, 100L, settings);
        Check.eq("-10 + 10 = 0", toZero.value(), 0.0D);
        Check.isTrue("恰好修到 0 仍关闭", toZero.closed());
        Check.eq("修到 0 无自然变化", toZero.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilityState full = StabilityMath.repair(
                new StabilityState(95.0D, 700L, false), 10.0D, 100L, settings);
        Check.eq("修复不超上限", full.value(), 100.0D);
        Check.eq("修到满值停止排程", full.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilityState active = new StabilityState(50.0D, 9999L, false);
        StabilityState reset = StabilityMath.repair(active, 10.0D, 100L, settings);
        Check.eq("修复重置已有计时", reset.nextChangeTick(), 700L);
    }

    private static void reconcileAndReschedule() {
        StabilitySettings settings = fixed();
        StabilityState tooLow = new StabilityState(-250.0D, 12345L, false);
        StabilityState clamped = StabilityMath.reconcile(tooLow, settings);
        Check.eq("上下限变化时夹到下限", clamped.value(), -200.0D);
        Check.isTrue("夹到下限后关闭", clamped.closed());
        Check.eq("关闭后取消排程", clamped.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilityState high = new StabilityState(150.0D, 12345L, false);
        StabilityState highClamped = StabilityMath.reconcile(high, settings);
        Check.eq("上下限变化时夹到上限", highClamped.value(), 100.0D);
        Check.eq("夹到上限后取消排程", highClamped.nextChangeTick(), StabilityState.NO_SCHEDULE);

        StabilityState inconsistent = new StabilityState(5.0D, 12345L, true);
        StabilityState fixedClosed = StabilityMath.reconcile(inconsistent, settings);
        Check.isTrue("大于 0 时清除异常关闭锁存", !fixedClosed.closed());

        StabilityState negative = new StabilityState(-50.0D, 500L, false);
        Check.isTrue("负区间未到下限不改关闭位", StabilityMath.reconcile(negative, settings)
                .equals(negative));

        // 损坏的 NBT / 外部输入可能带到 NaN：对齐时必须回到配置初始值并清掉旧排程，
        // 否则显示、演变和修复全部会被 NaN 污染。
        StabilityState corrupted = new StabilityState(Double.NaN, 12345L, false);
        StabilityState recovered = StabilityMath.reconcile(corrupted, settings);
        Check.eq("NaN 稳定值回退到初始值", recovered.value(), settings.initial());
        Check.isTrue("损坏状态清掉旧排程",
                recovered.nextChangeTick() == StabilityState.NO_SCHEDULE);

        StabilityState positive = new StabilityState(50.0D, 500L, false);
        StabilityState rescheduled = StabilityMath.reschedule(positive, settings, 100L);
        Check.eq("重新开启时计时从今开始", rescheduled.nextChangeTick(), 700L);
        StabilityState stale = new StabilityState(20.0D, 0L, false);
        StabilityState resumed = StabilityMath.reschedule(stale, settings, 1000L);
        Check.eq("解除期间冻结：重新激活不补算旧计时",
                resumed.nextChangeTick(), 1600L);
        StabilityState closedRescheduled = StabilityMath.reschedule(
                new StabilityState(-30.0D, 99999L, true), settings, 100L);
        Check.eq("关闭中修到下限之上仍会继续恶化", closedRescheduled.nextChangeTick(), 700L);
        Check.isTrue("重排不改关闭锁存", closedRescheduled.closed());
    }

    private static void formatting() {
        Check.eq("格式化整数", StabilityMath.formatValue(10.0D), "10");
        Check.eq("格式化一位小数", StabilityMath.formatValue(9.7D), "9.7");
        Check.eq("格式化两位小数", StabilityMath.formatValue(1.234D), "1.23");
        Check.eq("格式化负零", StabilityMath.formatValue(-0.001D), "0");
        Check.eq("格式化负数", StabilityMath.formatValue(-190.0D), "-190");
    }

    private static void ceilingRules() {
        StabilitySettings fractionalDamage = StabilitySettings.of(-200, 100, 10, 0.25D,
                false, 10, 10, 30, 10);
        StabilityState hurt = StabilityMath.damage(
                StabilityMath.initial(fractionalDamage, 0L, true), 1.0D, 100L, fractionalDamage);
        Check.eq("小数伤害量向上取整（0.25 → 扣 1）", hurt.value(), 9.0D);

        StabilitySettings fractionalRepair = StabilitySettings.of(-200, 100, 10, 1.0D,
                false, 10, 10, 30, 10);
        StabilityState repaired = StabilityMath.repair(
                new StabilityState(-50.0D, StabilityState.NO_SCHEDULE, true), 0.25D, 100L,
                fractionalRepair);
        Check.eq("小数修复量向上取整（0.25 → 加 1）", repaired.value(), -49.0D);

        StabilitySettings fractionalFixed = StabilitySettings.of(-200, 100, 10, 1.0D,
                false, 1.1D, 10, 30, 10);
        StabilityState fixed = StabilityMath.advance(
                new StabilityState(10.0D, 600L, false), 600L, fractionalFixed);
        Check.eq("小数固定演变量向上取整（1.1 → 2）", fixed.value(), 12.0D);

        StabilitySettings fractionalPercent = StabilitySettings.of(-200, 100, 10, 1.0D,
                true, 10, 5, 30, 10);
        StabilityState percent = StabilityMath.advance(
                new StabilityState(10.0D, 600L, false), 600L, fractionalPercent);
        Check.eq("小数百分比演变量向上取整（10 的 5% = 0.5 → 1）", percent.value(), 11.0D);
        StabilityState percentNegative = StabilityMath.advance(
                new StabilityState(-10.0D, 600L, false), 600L, fractionalPercent);
        Check.eq("负数百分比演变量按绝对值向上取整（0.5 → 1）",
                percentNegative.value(), -11.0D);

        StabilitySettings tinyPercent = StabilitySettings.of(-200, 100, 10, 1.0D,
                true, 10, 1, 30, 10);
        StabilityState tiny = StabilityMath.advance(
                new StabilityState(1.0D, 600L, false), 600L, tinyPercent);
        Check.eq("百分比演变量至少 1（1 的 1% → 1）", tiny.value(), 2.0D);
    }

    private static void nbtRoundTrip() {
        StabilityState state = new StabilityState(42.5D, 123456L, true);
        CompoundTag tag = new CompoundTag();
        state.writeTo(tag);
        StabilityState loaded = StabilityState.readFrom(tag);
        Check.eq("稳定度 NBT 往返", loaded, state);
        StabilityState missing = StabilityState.readFrom(new CompoundTag());
        Check.isTrue("缺字段时读作未初始化", missing == null);
        Check.isTrue("空标签返回 null", StabilityState.readFrom(null) == null);

        CompoundTag nanTag = new CompoundTag();
        nanTag.putDouble("value", Double.NaN);
        nanTag.putLong("nextChangeTick", 0L);
        nanTag.putBoolean("closed", false);
        Check.isTrue("NaN 稳定值读作未初始化", StabilityState.readFrom(nanTag) == null);
    }

    private static void repairRules() {
        StabilityRepairRules.Rule item = StabilityRepairRules.parse("starwardhearth:star_dust=10");
        Check.isTrue("解析物品修复规则", item != null && !item.tag()
                && item.id().toString().equals("starwardhearth:star_dust")
                && item.amount() == 10.0D);
        StabilityRepairRules.Rule tagged = StabilityRepairRules.parse("#minecraft:logs=5");
        Check.isTrue("解析标签修复规则", tagged != null && tagged.tag()
                && tagged.id().toString().equals("minecraft:logs") && tagged.amount() == 5.0D);
        StabilityRepairRules.Rule defaultAmount = StabilityRepairRules.parse("minecraft:stick");
        Check.isTrue("省略修复量默认 1", defaultAmount != null && defaultAmount.amount() == 1.0D);

        Check.isTrue("Infinity 修复量被忽略",
                StabilityRepairRules.parse("minecraft:stick=Infinity") == null);
        Check.isTrue("NaN 修复量被忽略",
                StabilityRepairRules.parse("minecraft:stick=NaN") == null);
        Check.isTrue("溢出为 Infinity 的修复量被忽略",
                StabilityRepairRules.parse("minecraft:stick=1e309") == null);
        Check.eq("整表解析跳过非法行", StabilityRepairRules.parseAll(
                List.of("minecraft:stick=2", "bad=0", "#minecraft:logs=3"), false).size(), 2);
    }
}
