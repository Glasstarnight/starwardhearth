package com.glasstarnight.starwardhearth.flavor;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 风味合并结果的**「位置面·进出领域的代价」**：跨过领域边界那一刻要付的账。
 *
 * <p><b>为什么要和 {@code teleport_toll} 分开</b>：传送费用挂在**星核**上（星核面，与坐标无关），
 * 这里的进出代价挂在**领域边界**上（位置面，随领域重叠合并）。一个是「用这台星核传送要钱」，
 * 一个是「走进这片领地要钱」，语义不同。</p>
 *
 * <p><b>进入</b>：扣饥饿 / 经验等级 / 物品。<b>付不起不拒绝进入</b>——拒绝进入需要把玩家
 * 传回门外，会在边界上反复触发（走一步进、被推出去、再走一步进）；这里的做法是**逐项扣**
 * （够的项按声明扣，不够的项扣光，物品不够就不动）并给 3 秒失明（
 * {@code DomainEdgeService#BROKE_BLINDNESS_TICKS}），让玩家自己决定要不要继续深入。</p>
 *
 * <p><b>离开</b>：施加若干药水效果并扣经验。**效果是列表不是单值**——两片领域重叠、各给一种
 * 惩罚时，两条都要生效；只有「同一个效果被给两次」才是取最长时长。换维度 / 死亡会清掉边沿检测的
 * 缓存，不会误报离开。</p>
 *
 * @param entryHunger      进入消耗的饥饿点
 * @param entryExperience  进入消耗的经验等级
 * @param entryItem        进入额外消耗的物品；{@code null} = 无物品费用
 * @param entryCount       进入消耗的物品数量
 * @param entryEffect      进入后施加的药水效果；{@code null} = 没有效果代价
 * @param entryEffectTicks 进入效果的时长（tick）
 * @param leaveEffects     离开时施加的药水效果（同效果已去重取最长）
 * @param leaveExperience  离开时扣的经验等级
 */
public record DomainGate(int entryHunger, int entryExperience,
                         @Nullable ResourceLocation entryItem, int entryCount,
                         @Nullable ResourceLocation entryEffect, int entryEffectTicks,
                         List<LeaveEffect> leaveEffects, int leaveExperience) {

    /**
     * 一条离开惩罚：施加的药水效果与时长。
     *
     * @param effect        药水效果 ID
     * @param durationTicks 时长（tick）
     */
    public record LeaveEffect(ResourceLocation effect, int durationTicks) {
    }

    /** 没有任何进出代价时的空值。 */
    public static final DomainGate EMPTY = new DomainGate(0, 0, null, 0, null, 0, List.of(), 0);

    // ------------------------------------------------------------------
    // 命名构造：两笔账各走一个工厂，不写位置参数。
    //
    // 本 record 有 6 个组件且在 int / ResourceLocation / List 之间交错，
    // `new DomainGate(0, 0, null, 0, single, experienceLost)` 这类写法编译器
    // 拦不住错位（把「离开惩罚」填进「进入费用」不会报错，只会让玩家进门就被扣）。
    // 合并层（DomainRules.Accumulator）一律走这两个工厂。
    // ------------------------------------------------------------------

    /**
     * 「进入领域」这一笔代价的命名构造。
     *
     * @param hunger     饥饿点数
     * @param experience 经验等级
     * @param item       额外消耗的物品；{@code null} = 没有物品费用
     * @param count      物品数量
     * @return 只有进入费用的代价
     */
    public static DomainGate ofEntry(int hunger, int experience,
                                     @Nullable ResourceLocation item, int count,
                                     @Nullable ResourceLocation effect, int durationTicks) {
        return new DomainGate(hunger, experience, item, count, effect, durationTicks, List.of(), 0);
    }

    /**
     * 「离开领域」这一笔代价的命名构造。
     *
     * @param effects        离开时施加的效果（同效果已去重取最长）
     * @param experienceLost 离开时扣的经验等级
     * @return 只有离开惩罚的代价
     */
    public static DomainGate ofLeave(List<LeaveEffect> effects, int experienceLost) {
        return new DomainGate(0, 0, null, 0, null, 0, effects, experienceLost);
    }

    /**
     * 规范化构造：数值夹到能解释的范围，离开效果按「同效果取最长」去重。
     *
     * @param entryHunger      进入消耗饥饿
     * @param entryExperience  进入消耗经验等级
     * @param entryItem        进入消耗物品
     * @param entryCount       物品数量
     * @param entryEffect      进入后施加的药水效果
     * @param entryEffectTicks 进入效果的时长
     * @param leaveEffects     离开施加的效果
     * @param leaveExperience  离开扣经验等级
     */
    public DomainGate {
        // 饥饿值原版上限 20，这里保留（扣超过 20 没有意义）；
        // 经验等级与效果时长**不设玩法上限**——整合包的经验尺度与惩罚时长都不同。
        entryHunger = Math.max(0, Math.min(20, entryHunger));
        entryExperience = Math.max(0, entryExperience);
        entryCount = Math.max(0, Math.min(64, entryCount));
        leaveExperience = Math.max(0, leaveExperience);
        if (entryItem == null) {
            entryCount = 0;
        }
        // 进入效果：没效果就没有时长，有时长就夹到一次性效果的合法区间
        entryEffectTicks = entryEffect == null ? 0 : FlavorLimits.clampOneShotTicks(entryEffectTicks);
        // 时长与解析器共用同一对常量；0 时长的条目没有意义（解析层已保证 ≥ 20）
        Map<ResourceLocation, Integer> unique = new LinkedHashMap<>();
        for (LeaveEffect effect : leaveEffects) {
            if (effect == null || effect.effect() == null) {
                continue;
            }
            int ticks = Math.max(0, Math.min(FlavorLimits.MAX_LEAVE_EFFECT_TICKS,
                    effect.durationTicks()));
            if (ticks <= 0) {
                continue;
            }
            unique.merge(effect.effect(), ticks, Math::max);
        }
        List<LeaveEffect> normalized = new ArrayList<>(unique.size());
        for (Map.Entry<ResourceLocation, Integer> entry : unique.entrySet()) {
            normalized.add(new LeaveEffect(entry.getKey(), entry.getValue()));
        }
        leaveEffects = List.copyOf(normalized);
    }

    /**
     * 判断是否设定了任何进出代价。
     *
     * @return 全为默认值时返回 {@code false}
     */
    public boolean hasAny() {
        return entryHunger > 0 || entryExperience > 0 || entryItem != null || entryEffect != null
                || !leaveEffects.isEmpty() || leaveExperience > 0;
    }

    /**
     * 判断进入是否要收任何费用（含效果代价）。
     *
     * @return 需要收费返回 {@code true}
     */
    public boolean hasEntryToll() {
        return entryHunger > 0 || entryExperience > 0 || (entryItem != null && entryCount > 0)
                || entryEffect != null;
    }

    /**
     * 判断离开是否有惩罚。
     *
     * @return 要施加效果或扣经验返回 {@code true}
     */
    public boolean hasLeavePenalty() {
        return !leaveEffects.isEmpty() || leaveExperience > 0;
    }

    /**
     * 合并两份进出代价（领域重叠时使用）。
     *
     * <p>费用累加（多片领地各收各的）；进入物品费用**先到先得**——两个风味点了
     * 不同的物品，保留先附加的那一个，避免「进一次要交两种东西」这种谁也看不懂的结果。</p>
     *
     * <p><b>进入效果也是先到先得</b>（与进入物品同一口径）：不同效果不叠加，同一效果出现
     * 两次才取最长时长——一次进入挂三个 debuff 不是任何单一风味的本意。</p>
     *
     * <p><b>离开效果不是先到先得，而是按效果 ID 合并</b>：不同效果各自保留（每条都会施加），
     * 同一效果出现两次才取最长时长。旧实现只有一个槽位、且跨效果取最大值，
     * 结果是「领域 A 的虚弱」拿到「领域 B 的缓慢」的时长——两个都错。</p>
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果
     */
    public static DomainGate combine(DomainGate first, DomainGate second) {
        ResourceLocation item = first.entryItem != null ? first.entryItem : second.entryItem;
        int count = first.entryItem != null ? first.entryCount : second.entryCount;
        // 进入效果：已有不同效果时不覆盖；同一效果才取最长
        ResourceLocation entryEffect = first.entryEffect != null ? first.entryEffect : second.entryEffect;
        int entryEffectTicks;
        if (first.entryEffect == null) {
            entryEffectTicks = second.entryEffectTicks;
        } else if (second.entryEffect == null || !first.entryEffect.equals(second.entryEffect)) {
            entryEffectTicks = first.entryEffectTicks;
        } else {
            entryEffectTicks = Math.max(first.entryEffectTicks, second.entryEffectTicks);
        }
        Map<ResourceLocation, Integer> effects = new LinkedHashMap<>();
        for (LeaveEffect effect : first.leaveEffects) {
            effects.merge(effect.effect(), effect.durationTicks(), Math::max);
        }
        for (LeaveEffect effect : second.leaveEffects) {
            effects.merge(effect.effect(), effect.durationTicks(), Math::max);
        }
        List<LeaveEffect> merged = new ArrayList<>(effects.size());
        for (Map.Entry<ResourceLocation, Integer> entry : effects.entrySet()) {
            merged.add(new LeaveEffect(entry.getKey(), entry.getValue()));
        }
        return new DomainGate(
                (int) Math.min(20L, (long) first.entryHunger + second.entryHunger),
                saturatedAdd(first.entryExperience, second.entryExperience),
                item, count, entryEffect, entryEffectTicks, merged,
                saturatedAdd(first.leaveExperience, second.leaveExperience));
    }

    /**
     * 饱和加法：费用累加时夹到 int 边界，而不是溢出成负数。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 饱和后的和
     */
    private static int saturatedAdd(int first, int second) {
        long sum = (long) first + second;
        if (sum > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (sum < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) sum;
    }
}
