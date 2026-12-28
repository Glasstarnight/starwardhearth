package com.glasstarnight.starwardhearth.flavor;

/**
 * 风味合并结果的**「位置面·玩家属性加成」**：移动速度、附赠护甲、幸运。
 *
 * <p>这三条都是**原版属性**（{@code Attributes.MOVEMENT_SPEED} / {@code ARMOR} / {@code LUCK}），
 * 由 {@code DomainAttributeService} 用临时修饰符加在玩家身上、离开领域时收回——
 * 全程不碰 Mixin，也不会每 tick 扫描实体。</p>
 *
 * <p><b>为什么与 {@link DomainRates} 分开</b>：率是「事件里乘一次」，属性是「挂在实体上、
 * 离开要收回」。后者的生命周期更长（玩家退出、换维度、死亡重生都可能丢修饰符），
 * 必须由一份专门的授权状态管理，与瞬时的率不是一回事。</p>
 *
 * <p><b>移动速度是双面的</b>：{@code speed < 1} 是迟缓、{@code > 1} 是健步。合并在
 * 构造器里夹到 0.5~2.0——走路慢了还能忍，走不动就不叫风味了。</p>
 *
 * <p>护甲与幸运按**相加**合并：两个风味各给 +2 护甲就是 +4，而不是 1.2 倍；幸运同理。
 * 这与移动速度的乘法语义不同，所以三项写在同一份 record 里、各自夹取。</p>
 *
 * @param speed 移动速度倍率（1.0 = 不变）
 * @param armor 附赠护甲点数（0 = 不变，负值 = 破甲）
 * @param luck  幸运加成（0 = 不变，负值 = 厄运）
 */
public record DomainAttributes(double speed, int armor, int luck) {

    /** 没有任何属性加成时的空值。 */
    public static final DomainAttributes NONE = new DomainAttributes(1.0D, 0, 0);

    // ------------------------------------------------------------------
    // 命名构造：三条属性各走一个工厂。
    //
    // `new DomainAttributes(1.0D, armor, 0)` 这类只有位置意义的写法编译器拦不住错位
    // （把幸运写进护甲槽不会报错）。合并层（DomainRules.Accumulator）一律走这些工厂，
    // 加属性时只需改工厂一处。
    // ------------------------------------------------------------------

    /**
     * 「移动速度」这一项的命名构造。
     *
     * @param multiplier 速度倍率（1.0 = 不变）
     * @return 只有速度属性的加成
     */
    public static DomainAttributes ofSpeed(double multiplier) {
        return new DomainAttributes(multiplier, 0, 0);
    }

    /**
     * 「附赠护甲」这一项的命名构造。
     *
     * @param armor 护甲点数（负值 = 破甲）
     * @return 只有护甲属性的加成
     */
    public static DomainAttributes ofArmor(int armor) {
        return new DomainAttributes(1.0D, armor, 0);
    }

    /**
     * 「幸运」这一项的命名构造。
     *
     * @param luck 幸运点数（负值 = 厄运）
     * @return 只有幸运属性的加成
     */
    public static DomainAttributes ofLuck(int luck) {
        return new DomainAttributes(1.0D, 0, luck);
    }

    /**
     * 规范化构造：速度夹到体感区间，护甲 / 幸运夹到原版能解释的范围。
     *
     * @param speed 移动速度倍率
     * @param armor 附赠护甲
     * @param luck  幸运加成
     */
    public DomainAttributes {
        // 速度仍夹在体感区间：走得太快会穿墙 / 掉出世界，与生命值尺度无关。
        speed = Math.max(FlavorLimits.MIN_SPEED_MULTIPLIER,
                Math.min(FlavorLimits.MAX_SPEED_MULTIPLIER, speed));
        // 护甲 / 幸运**不设玩法上限**：原版护甲公式对超过 20 的部分收益递减，
        // 整合包改过公式时也该由它们自己决定尺度；这里只靠 int 本身防溢出。
    }

    /**
     * 判断是否设定了任何属性加成。
     *
     * @return 三项都是默认值时返回 {@code false}
     */
    public boolean hasAny() {
        return speed != 1.0D || armor != 0 || luck != 0;
    }

    /**
     * 合并两份属性加成（领域重叠时使用）：速度相乘、护甲与幸运相加。
     *
     * @param first  第一份
     * @param second 第二份
     * @return 合并结果（构造器已夹取）
     */
    public static DomainAttributes combine(DomainAttributes first, DomainAttributes second) {
        return new DomainAttributes(first.speed * second.speed,
                saturatedAdd(first.armor, second.armor),
                saturatedAdd(first.luck, second.luck));
    }

    /**
     * 饱和加法：两个极端值相加时夹到 int 边界，而不是溢出成相反符号。
     *
     * <p>护甲 / 幸运不再有玩法上限，`+1000000` 与 `+2000000` 相加时 int 会溢出成负数，
     * 表现为“明明加了护甲却变成破甲”。用 long 求和再夹。</p>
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
