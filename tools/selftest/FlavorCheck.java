import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorDescribeContext;
import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry;
import com.glasstarnight.starwardhearth.api.FlavorResource;
import com.glasstarnight.starwardhearth.api.FlavorResourceRegistry;
import com.glasstarnight.starwardhearth.api.FlavorResourceValues;
import com.glasstarnight.starwardhearth.api.FlavorSink;
import com.glasstarnight.starwardhearth.api.FlavorSummaryRow;
import com.glasstarnight.starwardhearth.api.FlavorTranslatable;
import com.glasstarnight.starwardhearth.api.PrimitiveEffect;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.flavor.DomainAttributes;
import com.glasstarnight.starwardhearth.flavor.DomainDamageWindow;
import com.glasstarnight.starwardhearth.flavor.DomainExtras;
import com.glasstarnight.starwardhearth.flavor.DomainGate;
import com.glasstarnight.starwardhearth.flavor.DomainPulse;
import com.glasstarnight.starwardhearth.flavor.DomainRates;
import com.glasstarnight.starwardhearth.flavor.DomainRules;
import com.glasstarnight.starwardhearth.flavor.FlavorColors;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.flavor.effect.DomainDamageEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffects;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.flavor.effect.FixedLevelEffect;
import com.glasstarnight.starwardhearth.flavor.effect.ItemSlotScope;
import com.glasstarnight.starwardhearth.flavor.effect.ParticleEffect;
import com.glasstarnight.starwardhearth.flavor.effect.ParticleSpec;
import com.glasstarnight.starwardhearth.flavor.effect.PresentationTrigger;
import com.glasstarnight.starwardhearth.flavor.effect.SoundEffect;
import com.glasstarnight.starwardhearth.flavor.effect.SoundSpec;
import com.glasstarnight.starwardhearth.flavor.effect.TeleportEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorMerger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 风味包的纯逻辑断言：限值夹取、三态语义、合并策略、NBT 编解码。
 *
 * <p>这一组全是「写错不会编译报错、只会静默失效」的错法：回血变流血、抵消被当成没有、
 * 存档丢风味。手感与渲染不在这里。</p>
 */
final class FlavorCheck {

    /** 测试用的外部资源实例（注册表按身份校验，必须与注册的是同一个对象）。 */
    private static final FlavorResource<Double> TEST_RATE = new TestRateResource();

    private FlavorCheck() {
    }

    static void run() {
        flavorLimits();
        flavorColors();
        presentationMarked();
        presentationRouted();
        fixedLevel();
        disabledFlavor();
        domainRates();
        domainAttributes();
        domainPulse();
        domainDamageWindow();
        domainGate();
        domainExtras();
        appliedFlavors();
        externalApi();
    }

    /**
     * 附属模组的扩展 API：外部原语注册/解析、外部资源合并、DomainRules 合并与展示行。
     *
     * <p>这些断言钉住「注册之后能用」与「资源按注册者给的策略合并」；最后再验证冻结后拒绝注册。
     * 冻结是进程级状态，所以放在最后，避免影响上面的内置原语断言。</p>
     */
    private static void externalApi() {
        FlavorResourceRegistry.register(TEST_RATE);
        TestPrimitive primitive = new TestPrimitive("testmod:test_primitive");
        FlavorPrimitiveRegistry.register(primitive);

        // 非法 ID / 重复注册必须当场报错：静默接受会让数据包解析永远查不到它
        try {
            FlavorPrimitiveRegistry.register(new TestPrimitive("naked_id"));
            Check.isTrue("外部原语裸名 ID 被拒绝", false);
        } catch (IllegalArgumentException expected) {
            Check.isTrue("外部原语裸名 ID 被拒绝", true);
        }
        try {
            FlavorPrimitiveRegistry.register(new TestPrimitive(primitive.id()));
            Check.isTrue("重复注册外部原语被拒绝", false);
        } catch (IllegalStateException expected) {
            Check.isTrue("重复注册外部原语被拒绝", true);
        }

        Check.isTrue("按 type 查到已注册的外部原语",
                FlavorPrimitiveRegistry.byId(primitive.id()) == primitive);
        JsonObject json = new JsonObject();
        json.addProperty("type", primitive.id());
        json.addProperty("text", "测试外部效果");
        List<FlavorEffect> effects = FlavorEffects.fromJson(id("testmod:test_flavor"), json);
        Check.eq("外部原语 JSON 被解析为 1 条效果", effects.size(), 1);
        if (effects.size() == 1) {
            Check.isTrue("外部效果的 kind 就是注册的那个原语", effects.get(0).kind() == primitive);
            Check.isTrue("apiView 取回附属自己的效果对象",
                    FlavorEffects.apiView(effects.get(0)) instanceof TestEffect);
            FlavorResourceValues.Accumulator viaMerger = new FlavorResourceValues.Accumulator();
            effects.get(0).merge(1, new FlavorMerger() {
                @Override
                public <T> void offer(FlavorResource<T> resource, T value) {
                    viaMerger.offer(resource, value);
                }
            });
            Check.eq("外部原语经内部适配器贡献值",
                    viaMerger.build().get(TEST_RATE).doubleValue(), 2.0D);
        }

        // 资源合并：第一次收到 2.0、第二次收到 3.0，按资源自己的规则相乘
        FlavorResourceValues.Accumulator accumulator = new FlavorResourceValues.Accumulator();
        accumulator.offer(TEST_RATE, 2.0D);
        accumulator.offer(TEST_RATE, 3.0D);
        FlavorResourceValues values = accumulator.build();
        Check.eq("外部资源按 merge 策略合并", values.get(TEST_RATE).doubleValue(), 6.0D);
        Check.isTrue("有贡献的资源进入快照", values.contains(TEST_RATE));
        Check.eq("资源默认值在没有贡献时返回",
                new FlavorResourceValues(Map.of()).get(TEST_RATE).doubleValue(), 1.0D);
        List<FlavorSummaryRow> rows = values.describe();
        Check.eq("资源 describe 产出 1 条展示行", rows.size(), 1);
        if (rows.size() == 1) {
            Check.eq("展示行文本", rows.get(0).text().resolve("zh_cn"), "测试倍率 6.0");
            Check.isTrue("展示行保留正面极性", rows.get(0).positive());
            Check.isTrue("展示行可携带翻译键", rows.get(0).translatable() != null
                    && "item.minecraft.bread".equals(rows.get(0).translatable().key()));
        }
        List<FlavorSummaryRow> ctxRows = values.describe(
                FlavorDescribeContext.of(null, new BlockPos(1, 2, 3), null, null));
        Check.eq("describe 上下文传达到展示函数",
                ctxRows.get(0).text().resolve("zh_cn"), "测试倍率 6.0 @1,2,3");

        // DomainRules.combine 必须把两边的外部资源按资源策略合并，不能只留一边
        FlavorResourceValues.Accumulator other = new FlavorResourceValues.Accumulator();
        other.offer(TEST_RATE, 4.0D);
        DomainRules first = withResources(values);
        DomainRules second = withResources(other.build());
        Check.eq("DomainRules.combine 合并外部资源",
                DomainRules.combine(first, second).resources().get(TEST_RATE).doubleValue(), 24.0D);
        Check.eq("DomainRules.combine 单边为空保留原值",
                DomainRules.combine(first, DomainRules.EMPTY).resources().get(TEST_RATE).doubleValue(), 6.0D);

        // 冻结后必须拒绝注册，保证 reload 前后解析结果一致
        FlavorPrimitiveRegistry.freeze();
        FlavorResourceRegistry.freeze();
        try {
            FlavorPrimitiveRegistry.register(new TestPrimitive("testmod:late_primitive"));
            Check.isTrue("冻结后拒绝新原语", false);
        } catch (IllegalStateException expected) {
            Check.isTrue("冻结后拒绝新原语", true);
        }
        try {
            FlavorResourceRegistry.register(TEST_RATE);
            Check.isTrue("冻结后拒绝新资源", false);
        } catch (IllegalStateException expected) {
            Check.isTrue("冻结后拒绝新资源", true);
        }
    }

    /** 构造一份只带外部资源的位置面规则，验证合并路径。 */
    private static DomainRules withResources(FlavorResourceValues values) {
        return new DomainRules(null, null, null, null, List.of(), DomainRates.NONE, DomainExtras.EMPTY,
                DomainPulse.NONE, DomainDamageWindow.NONE, DomainAttributes.NONE, DomainGate.EMPTY, values);
    }

    /** 测试资源：位置面倍率，按相乘合并，并产出一条展示行。 */
    private static final class TestRateResource implements FlavorResource<Double> {

        private static final ResourceLocation ID = new ResourceLocation("testmod:test_rate");

        @Override
        public ResourceLocation id() {
            return ID;
        }

        @Override
        public FlavorFace face() {
            return FlavorFace.DOMAIN;
        }

        @Override
        public Double defaultValue() {
            return 1.0D;
        }

        @Override
        public Double merge(Double first, Double second) {
            return first * second;
        }

        @Override
        public List<FlavorSummaryRow> describe(Double value) {
            return describe(value, FlavorDescribeContext.EMPTY);
        }

        @Override
        public List<FlavorSummaryRow> describe(Double value, FlavorDescribeContext context) {
            String suffix = context.pos() == null ? ""
                    : " @" + context.pos().getX() + "," + context.pos().getY() + "," + context.pos().getZ();
            return List.of(new FlavorSummaryRow(ID, face(),
                    new FlavorText(Map.of("zh_cn", "测试倍率 " + value + suffix,
                            "en_us", "Test rate " + value + suffix)),
                    true, FlavorTranslatable.of("item.minecraft.bread")));
        }
    }

    /** 测试原语：解析 JSON 得到一条把等级放大后写进外部资源的测试效果。 */
    private static final class TestPrimitive implements FlavorPrimitive {

        private final String id;

        TestPrimitive(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public FlavorFace face() {
            return FlavorFace.DOMAIN;
        }

        @Override
        public String description() {
            return "测试原语";
        }

        @Override
        public List<PrimitiveEffect> parse(ResourceLocation flavorId, JsonObject json, FlavorText text) {
            return List.of(new TestEffect(this, text));
        }
    }

    /** 测试效果：kind 返回注册的原语，合并时向测试资源写入 2^等级。 */
    private record TestEffect(FlavorPrimitive kind, FlavorText text) implements PrimitiveEffect {

        @Override
        public boolean positive() {
            return true;
        }

        @Override
        public boolean scalesWithLevel() {
            return true;
        }

        @Override
        public void contribute(int level, FlavorSink sink) {
            sink.offer(TEST_RATE, Math.pow(2.0D, level));
        }
    }

    /**
     * 「纯表现不进物品 tooltip」的语义标记。
     *
     * <p>`FlavorDefinitionsMessage` 靠 {@code FlavorEffect#presentation()} 跳过粒子 / 音效。
     * 这个标记一旦被谁顺手删掉，tooltip 会重新冒出一行「附加时迸出火星」，
     * 玩家就会把它当成一条效果去权衡——而它没有任何数值。所以钉住三件事：
     * 粒子与音效必须标为表现，普通效果必须不标。</p>
     */
    private static void presentationMarked() {
        FlavorText text = new FlavorText(Map.of("zh_cn", "测试", "en_us", "test"));
        ResourceLocation flame = new ResourceLocation("minecraft:flame");
        ResourceLocation chime = new ResourceLocation("minecraft:block.amethyst_cluster.place");
        Check.isTrue("粒子是纯表现",
                new ParticleEffect(text, true, flame, 8, 1.5D, 1.0D, 0.01D,
                        PresentationTrigger.ATTACH).presentation());
        Check.isTrue("音效是纯表现",
                new SoundEffect(text, true, chime, 1.0F, 1.0F,
                        PresentationTrigger.ATTACH).presentation());
        Check.isTrue("普通效果不是纯表现", !new TeleportEffect(text, true, true).presentation());
    }

    /**
     * 「效果 → 合并槽位」这一段：粒子 / 音效必须真的写进容器，且触发点原样带过去。
     *
     * <p>这条是表现不生效时最先要排除的一环：解析成功、但 {@code merge} 里调错槽位、
     * 把触发点丢了（一律变成 {@code activate}）、或者数量忘了按等级放大，都不会报错。
     * 用记录型 {@link FlavorMerger} 直接看它收到了什么。</p>
     */
    private static void presentationRouted() {
        FlavorText text = new FlavorText(Map.of("zh_cn", "测试", "en_us", "test"));
        RecordingMerger merger = new RecordingMerger();
        new ParticleEffect(text, true, new ResourceLocation("minecraft:flame"), 8, 1.5D, 1.0D, 0.01D,
                PresentationTrigger.ATTACH).merge(3, merger);
        Check.eq("粒子写进容器", merger.particles.size(), 1);
        if (merger.particles.size() == 1) {
            ParticleSpec spec = merger.particles.get(0);
            Check.eq("粒子数量按等级放大（8 × 3）", spec.count(), 24);
            Check.isTrue("粒子触发点原样保留", spec.trigger() == PresentationTrigger.ATTACH);
        }
        new SoundEffect(text, true, new ResourceLocation("minecraft:block.amethyst_cluster.place"),
                1.0F, 1.0F, PresentationTrigger.ATTACH).merge(3, merger);
        Check.eq("音效写进容器", merger.sounds.size(), 1);
        if (merger.sounds.size() == 1) {
            Check.isTrue("音效触发点原样保留", merger.sounds.get(0).trigger() == PresentationTrigger.ATTACH);
        }
    }

    /** 只记录表现槽位的合并器：用来验证「效果有没有把东西真的交出来」。 */
    private static final class RecordingMerger implements FlavorMerger {

        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<SoundSpec> sounds = new ArrayList<>();

        @Override
        public void addParticle(ParticleSpec spec) {
            this.particles.add(spec);
        }

        @Override
        public void addSound(SoundSpec spec) {
            this.sounds.add(spec);
        }
    }

    /**
     * {@code per_level: false} 的包装器：等级必须被压成 1，但其余一切照原样委托。
     *
     * <p>这条钉的是「写错不会编译报错」的那类错：包装器要是只改了
     * {@link FixedLevelEffect#scalesWithLevel()} 而忘了改 {@code merge}，
     * 效果看上去挂上了开关、实际照样随等级放大；kind 漏了委托则会让类型名与归属面
     * 在无声中偏到别的台账条目。两者都不会在编译期被拦住。</p>
     */
    private static void fixedLevel() {
        FlavorText text = new FlavorText(Map.of("zh_cn", "测试", "en_us", "test"));
        DomainDamageEffect raw = new DomainDamageEffect(text, false, 2.0D);
        FixedLevelEffect fixed = new FixedLevelEffect(raw);

        DamageRateMerger rawMerger = new DamageRateMerger();
        raw.merge(5, rawMerger);
        Check.eq("未包装时按 5 级乘方（2^5）", rawMerger.rate, 32.0D);

        DamageRateMerger fixedMerger = new DamageRateMerger();
        fixed.merge(5, fixedMerger);
        Check.eq("包装后固定按 1 级（2^1）", fixedMerger.rate, 2.0D);

        Check.isTrue("包装后不显示等级符号", !fixed.scalesWithLevel());
        Check.isTrue("原语本身仍随等级放大", raw.scalesWithLevel());
        Check.isTrue("kind 委托不变", fixed.kind() == raw.kind());
        Check.isTrue("表现标记委托不变", !fixed.presentation());
    }

    /** 只记录受伤倍率槽位的合并器：用来验证包装器把等级压成了 1。 */
    private static final class DamageRateMerger implements FlavorMerger {

        /** 最近一次收到的倍率；没收到就是 NaN，断言会直接报出来。 */
        private double rate = Double.NaN;

        @Override
        public void multiplyDamageTaken(double multiplier) {
            this.rate = multiplier;
        }
    }

    /**
     * 数据包「删除风味」的开关：写 {@code "disabled": true} 的定义必须被跳过。
     *
     * <p>资源栈只能覆盖不能移除，整合包作者「删掉一个内置风味」唯一的办法就是放一份同名文件
     * 写这个字段。它一旦失效，作者会以为删掉了、实际还在跑——所以钉住这一条。</p>
     */
    private static void disabledFlavor() {
        JsonObject json = new JsonObject();
        json.addProperty("disabled", true);
        Check.isTrue("disabled 的风味被跳过",
                FlavorType.fromJson(new ResourceLocation("starwardhearth:test_disabled"), json) == null);
    }

    /**
     * 领地颜色混合：多风味时按等级加权 + gamma 校正。
     *
     * <p>看起来只是颜色，但写错同样不报错：只表现为领地偏灰、只贴一种风味却变了色、
     * 或者升级之后颜色不动。这里钉住五条——空输入、单色短路、跳过没颜色的、按等级加权方向、
     * gamma 必须比朴素平均更亮（否则「做 gamma 校正」等于没做）。</p>
     */
    private static void flavorColors() {
        int blue = 0x2E6F9E;
        int red = 0xC0392B;

        Check.eq("没有任何带颜色的风味返回 -1", FlavorColors.blend(List.of(), List.of()), -1);
        // 单色必须原样返回：走一遍 gamma 往返会让「只贴一种风味」的颜色微妙偏移
        Check.eq("单色原样返回（不做 gamma 往返）", FlavorColors.blend(List.of(blue), List.of(3)), blue);
        Check.eq("没写 color 的跳过", FlavorColors.blend(List.of(-1, red), List.of(1, 2)), red);
        // 权重 0 等于「这一项不参与」：只剩它一个时就是没有颜色，而不是退回它自己的颜色
        Check.eq("权重为 0 的整项被跳过", FlavorColors.blend(List.of(blue), List.of(0)), -1);

        int even = FlavorColors.blend(List.of(blue, red), List.of(1, 1));
        // 朴素平均（sRGB 直接算）得 #775464：红 119、蓝 100
        int naiveRed = (0x2E + 0xC0) / 2;
        int naiveBlue = (0x9E + 0x2B) / 2;
        Check.isTrue("gamma 混合红通道比朴素平均更亮", ((even >> 16) & 0xFF) > naiveRed);
        Check.isTrue("gamma 混合蓝通道比朴素平均更亮", (even & 0xFF) > naiveBlue);
        Check.isTrue("红通道落在两色之间", ((even >> 16) & 0xFF) > 0x2E && ((even >> 16) & 0xFF) < 0xC0);
        Check.isTrue("混合结果不等于任何一侧", even != blue && even != red);

        // 蓝 3 级 + 红 1 级：结果必须比等权更偏蓝（红通道更低）
        int weighted = FlavorColors.blend(List.of(blue, red), List.of(3, 1));
        Check.isTrue("高等级风味占更大比重", ((weighted >> 16) & 0xFF) < ((even >> 16) & 0xFF));
    }

    private static void flavorLimits() {
        // 数量型原语「放大后压回 int」：直接 (int) 强转会在超界时截成低 32 位，
        // 表现为回血变流血、修复变磨损，这里逐条钉住边界。
        Check.eq("saturatedInt(-1)", FlavorLimits.saturatedInt(-1), 0);
        Check.eq("saturatedInt(0)", FlavorLimits.saturatedInt(0), 0);
        Check.eq("saturatedInt(0.4)", FlavorLimits.saturatedInt(0.4), 0);
        Check.eq("saturatedInt(0.5)", FlavorLimits.saturatedInt(0.5), 1);
        Check.eq("saturatedInt(3.7)", FlavorLimits.saturatedInt(3.7), 4);
        Check.eq("saturatedInt(1e18)", FlavorLimits.saturatedInt(1e18), Integer.MAX_VALUE);
        Check.eq("saturatedInt(MAX 本身)", FlavorLimits.saturatedInt(Integer.MAX_VALUE), Integer.MAX_VALUE);
        Check.eq("saturatedIntSigned(-1e18)", FlavorLimits.saturatedIntSigned(-1e18), Integer.MIN_VALUE);
        Check.eq("saturatedIntSigned(1e18)", FlavorLimits.saturatedIntSigned(1e18), Integer.MAX_VALUE);
        Check.eq("saturatedIntSigned(-3.7)", FlavorLimits.saturatedIntSigned(-3.7), -4);
        Check.eq("saturatedIntSigned(3.2)", FlavorLimits.saturatedIntSigned(3.2), 3);
        Check.eq("saturatedIntSigned(0)", FlavorLimits.saturatedIntSigned(0), 0);

        // 一次性效果时长：解析层与容器必须共用这一对常量。历史事故是两边各写一份，
        // 容器放宽到 72000 而解析器仍写死 600，数据包写 7200 会被静默截断。
        Check.eq("clampOneShotTicks(0)", FlavorLimits.clampOneShotTicks(0), 20);
        Check.eq("clampOneShotTicks(-5)", FlavorLimits.clampOneShotTicks(-5), 20);
        Check.eq("clampOneShotTicks(600)", FlavorLimits.clampOneShotTicks(600), 600);
        Check.eq("clampOneShotTicks(72000)", FlavorLimits.clampOneShotTicks(72000), 72000);
        Check.eq("clampOneShotTicks(1e9)", FlavorLimits.clampOneShotTicks(1000000000), 72000);
        Check.isTrue("MIN_LEAVE_EFFECT_TICKS 与一次性下限同源",
                FlavorLimits.MIN_LEAVE_EFFECT_TICKS == FlavorLimits.MIN_ONE_SHOT_EFFECT_TICKS);
        Check.isTrue("MAX_LEAVE_EFFECT_TICKS 与一次性上限同源",
                FlavorLimits.MAX_LEAVE_EFFECT_TICKS == FlavorLimits.MAX_ONE_SHOT_EFFECT_TICKS);

        // 几何 / 搜索倍率（0.25~4）与玩家数值倍率（0.1~10）是两套区间，不能混用。
        Check.eq("clampMultiplier(0)", FlavorLimits.clampMultiplier(0.0), 0.25);
        Check.eq("clampMultiplier(2)", FlavorLimits.clampMultiplier(2.0), 2.0);
        Check.eq("clampMultiplier(1e9)", FlavorLimits.clampMultiplier(1e9), 4.0);
        Check.eq("clampRateMultiplier(0)", FlavorLimits.clampRateMultiplier(0.0), 0.1);
        Check.eq("clampRateMultiplier(1)", FlavorLimits.clampRateMultiplier(1.0), 1.0);
        Check.eq("clampRateMultiplier(1e9)", FlavorLimits.clampRateMultiplier(1e9), 10.0);
    }

    private static void domainRates() {
        // 三态语义：null = 没有风味设定这一条；1.0 = 设定了但恰好抵消。悬停框靠它决定画不画。
        Check.isTrue("DomainRates.NONE.hasAny() == false", !DomainRates.NONE.hasAny());
        Check.isTrue("rates(1.0).hasAny() == true（抵消也要显示）",
                new DomainRates(1.0, null, null, null).hasAny());

        DomainRates a = new DomainRates(1.5, null, 2.0, null);
        DomainRates b = new DomainRates(2.0, 1.5, null, null);
        DomainRates c = DomainRates.combine(a, b);
        Check.eq("combine.damageTaken 两边都有则相乘", d(c.damageTaken()), 3.0);
        Check.eq("combine.knockback 单边有值则取该边", d(c.knockback()), 1.5);
        Check.eq("combine.mineSpeed 单边有值则取该边", d(c.mineSpeed()), 2.0);
        Check.isTrue("combine.expGain 两边都空仍为空", c.expGain() == null);

        // 解析层夹一次、构造器再夹一次（双重兜底），超界与近零都要落在 0.1~10。
        Check.eq("rates(0.01) 夹到下限", d(new DomainRates(0.01, null, null, null).damageTaken()), 0.1);
        Check.eq("rates(20) 夹到上限", d(new DomainRates(20.0, null, null, null).damageTaken()), 10.0);
        DomainRates big = DomainRates.combine(new DomainRates(5.0, null, null, null),
                new DomainRates(5.0, null, null, null));
        Check.eq("combine 结果同样夹到上限", d(big.damageTaken()), 10.0);
    }

    private static void domainAttributes() {
        Check.isTrue("DomainAttributes.NONE.hasAny() == false", !DomainAttributes.NONE.hasAny());
        Check.isTrue("ofSpeed(1.0).hasAny() == false（1.0 不算加成）",
                !DomainAttributes.ofSpeed(1.0).hasAny());
        Check.isTrue("ofArmor(1).hasAny() == true", DomainAttributes.ofArmor(1).hasAny());

        // 速度相乘、护甲幸运相加：两种合并策略写在同一份 record 里，混了不会报错。
        DomainAttributes speed = DomainAttributes.combine(DomainAttributes.ofSpeed(1.2),
                DomainAttributes.ofSpeed(1.2));
        Check.eq("combine.speed 1.2*1.2", speed.speed(), 1.44);
        DomainAttributes fast = DomainAttributes.combine(DomainAttributes.ofSpeed(1.5),
                DomainAttributes.ofSpeed(1.5));
        Check.eq("combine.speed 1.5*1.5 夹到 2.0", fast.speed(), 2.0);
        DomainAttributes armor = DomainAttributes.combine(DomainAttributes.ofArmor(2),
                DomainAttributes.ofArmor(3));
        Check.eq("combine.armor 2+3", armor.armor(), 5);
        DomainAttributes luck = DomainAttributes.combine(DomainAttributes.ofLuck(-3),
                DomainAttributes.ofLuck(1));
        Check.eq("combine.luck -3+1", luck.luck(), -2);

        // 护甲 / 幸运不设玩法上限，只用饱和加法防溢出：溢出成负数会变成「加甲反而破甲」。
        DomainAttributes overflow = DomainAttributes.combine(DomainAttributes.ofArmor(Integer.MAX_VALUE),
                DomainAttributes.ofArmor(1));
        Check.eq("combine.armor 饱和到 MAX", overflow.armor(), Integer.MAX_VALUE);
        Check.eq("构造器 speed 下限", new DomainAttributes(0.1, 0, 0).speed(), 0.5);
        Check.eq("构造器 speed 上限", new DomainAttributes(5.0, 0, 0).speed(), 2.0);
    }

    private static void domainPulse() {
        Check.isTrue("DomainPulse.NONE.hasAny() == false", !DomainPulse.NONE.hasAny());

        DomainPulse heal = DomainPulse.combine(DomainPulse.ofHeal(2, false), DomainPulse.ofHeal(3, true));
        Check.eq("combine.heal 取大", heal.heal(), 3);
        Check.isTrue("combine.healLiving 取或", heal.healLiving());

        // bleedLethal 取或：取与会让显式写 true 的那份永远无效（默认值是 false）。
        DomainPulse lethal = DomainPulse.combine(DomainPulse.ofBleed(3, false, false, null),
                DomainPulse.ofBleed(1, false, true, null));
        Check.eq("combine.bleed 取大", lethal.bleed(), 3);
        Check.isTrue("combine.bleedLethal 取或", lethal.bleedLethal());

        // 空作用域不是「什么都不修」：工厂要兜底成主手 / 四件护甲，与数据包不写 slots 一致。
        Check.eq("ofRepair 空 slots 默认主手", DomainPulse.ofRepair(1, Set.of()).repairSlots(),
                Set.of(ItemSlotScope.MAINHAND));
        Check.eq("ofArmorWear 空 slots 默认护甲", DomainPulse.ofArmorWear(1, Set.of()).armorWearSlots(),
                Set.of(ItemSlotScope.ARMOR));

        DomainPulse repair = DomainPulse.combine(
                DomainPulse.ofRepair(1, Set.of(ItemSlotScope.MAINHAND)),
                DomainPulse.ofRepair(2, Set.of(ItemSlotScope.OFFHAND)));
        Check.eq("combine.repair 取大", repair.repair(), 2);
        Check.eq("combine.repairSlots 取并集", repair.repairSlots(),
                Set.of(ItemSlotScope.MAINHAND, ItemSlotScope.OFFHAND));

        DomainPulse negative = new DomainPulse(-5, false, -3, false, false, null,
                -1, Set.of(), -1, Set.of(), -1, -2.0F);
        Check.eq("负值归零 heal", negative.heal(), 0);
        Check.eq("负值归零 bleed", negative.bleed(), 0);
        Check.eq("负值归零 repair", negative.repair(), 0);
        Check.eq("负值归零 armorWear", negative.armorWear(), 0);
        Check.eq("负值归零 drainExperience", negative.drainExperience(), 0);
        Check.eq("负值归零 starve", negative.starve(), 0.0);
    }

    private static void domainDamageWindow() {
        Check.isTrue("DomainDamageWindow.NONE.hasAny() == false", !DomainDamageWindow.NONE.hasAny());

        DomainDamageWindow caps = DomainDamageWindow.combine(DomainDamageWindow.ofCap(5),
                DomainDamageWindow.ofCap(3));
        Check.eq("combine.cap 取小", caps.cap(), 3);
        // 0 表示「没有这一头」，不能进 Math.min：否则上限永远被 0 吃掉。
        Check.eq("combine.cap 0 不参与", DomainDamageWindow.combine(DomainDamageWindow.ofCap(5),
                DomainDamageWindow.NONE).cap(), 5);
        Check.eq("combine.floor 取大", DomainDamageWindow.combine(DomainDamageWindow.ofFloor(2),
                DomainDamageWindow.ofFloor(4)).floor(), 4);
        Check.eq("cap 负数归零", DomainDamageWindow.ofCap(-5).cap(), 0);
        // 数量型不再夹 0~100：万血整合包里「单次最多掉 1000 点」必须原样生效。
        Check.eq("cap 不夹 100", DomainDamageWindow.ofCap(1000).cap(), 1000);
        Check.eq("combine 交换律", DomainDamageWindow.combine(DomainDamageWindow.ofCap(3),
                        DomainDamageWindow.ofFloor(2)),
                DomainDamageWindow.combine(DomainDamageWindow.ofFloor(2), DomainDamageWindow.ofCap(3)));
    }

    private static void domainGate() {
        ResourceLocation weakness = id("minecraft:weakness");
        ResourceLocation slowness = id("minecraft:slowness");
        ResourceLocation stick = id("minecraft:stick");

        Check.isTrue("DomainGate.EMPTY.hasAny() == false", !DomainGate.EMPTY.hasAny());

        // 进入费用累加：饥饿值按原版上限夹到 20，经验不设玩法上限、只防溢出。
        Check.eq("combine.entryHunger 累加", DomainGate.combine(
                DomainGate.ofEntry(5, 0, null, 0, null, 0),
                DomainGate.ofEntry(5, 0, null, 0, null, 0)).entryHunger(), 10);
        Check.eq("combine.entryHunger 夹到 20", DomainGate.combine(
                DomainGate.ofEntry(15, 0, null, 0, null, 0),
                DomainGate.ofEntry(15, 0, null, 0, null, 0)).entryHunger(), 20);
        Check.eq("combine.entryExperience 饱和", DomainGate.combine(
                DomainGate.ofEntry(0, Integer.MAX_VALUE, null, 0, null, 0),
                DomainGate.ofEntry(0, 1, null, 0, null, 0)).entryExperience(), Integer.MAX_VALUE);

        // 进入物品先到先得：两个风味点不同物品时保留先附加的，避免「进一次要交两种东西」。
        DomainGate item = DomainGate.combine(
                DomainGate.ofEntry(0, 0, stick, 3, null, 0),
                DomainGate.ofEntry(0, 0, slowness, 5, null, 0));
        Check.eq("combine.entryItem 先到先得", item.entryItem(), stick);
        Check.eq("combine.entryCount 跟随先到的那一份", item.entryCount(), 3);
        Check.eq("entryItem 为空时 count 归零",
                new DomainGate(0, 0, null, 9, null, 0, List.of(), 0).entryCount(), 0);

        // 离开效果按 ID 合并：不同效果各自保留，同效果取最长（旧实现跨效果取最大值，两个都错）。
        DomainGate diff = DomainGate.combine(
                DomainGate.ofLeave(List.of(new DomainGate.LeaveEffect(weakness, 100)), 0),
                DomainGate.ofLeave(List.of(new DomainGate.LeaveEffect(slowness, 200)), 0));
        Check.eq("combine.leaveEffects 不同 ID 各自保留", diff.leaveEffects().size(), 2);
        DomainGate same = DomainGate.combine(
                DomainGate.ofLeave(List.of(new DomainGate.LeaveEffect(weakness, 100)), 0),
                DomainGate.ofLeave(List.of(new DomainGate.LeaveEffect(weakness, 200)), 0));
        Check.eq("combine.leaveEffects 同 ID 只留一条", same.leaveEffects().size(), 1);
        Check.eq("combine.leaveEffects 同 ID 取最长", same.leaveEffects().get(0).durationTicks(), 200);

        // 0 时长条目没有意义，构造器直接丢弃。
        Check.eq("leaveEffects 丢弃 0 时长",
                DomainGate.ofLeave(List.of(new DomainGate.LeaveEffect(weakness, 0)), 0)
                        .leaveEffects().size(), 0);
    }

    private static void domainExtras() {
        ResourceLocation haste = id("minecraft:haste");
        ResourceLocation speed = id("minecraft:speed");

        Check.isTrue("DomainExtras.EMPTY.hasAny() == false", !DomainExtras.EMPTY.hasAny());

        // 清除效果是去重并集，不是列表拼接：同一效果出现两次只算一条。
        DomainExtras merged = DomainExtras.combine(extras(haste, 5, false), extras(haste, 3, false));
        Check.eq("combine.clearedEffects 去重", merged.clearedEffects().size(), 1);
        Check.eq("combine.feedFood 取大", merged.feedFood(), 5);
        Check.isTrue("combine.allowFlight 取或",
                DomainExtras.combine(extras(haste, -1, false), extras(haste, -1, true)).allowFlight());

        // 白名单取并集：取交集会让两个风味叠成「什么都不刷」。
        DomainExtras onlyA = new DomainExtras(List.of(), -1, -1.0F, -1,
                Set.of(), Set.of(), Set.of(haste), Set.of(), false);
        DomainExtras onlyB = new DomainExtras(List.of(), -1, -1.0F, -1,
                Set.of(), Set.of(), Set.of(speed), Set.of(), false);
        Check.eq("combine.onlyMobs 取并集", DomainExtras.combine(onlyA, onlyB).onlyMobs().size(), 2);

        // 清除效果上限 16：超出部分静默丢弃，不能无限增长到包撑爆。
        Set<ResourceLocation> many = new LinkedHashSet<>();
        for (int i = 0; i < 16; i++) {
            many.add(id("minecraft:effect_" + i));
        }
        DomainExtras full = new DomainExtras(List.copyOf(many), -1, -1.0F, -1,
                Set.of(), Set.of(), Set.of(), Set.of(), false);
        Check.eq("clearedEffects 上限 16", DomainExtras.combine(full, extras(haste, -1, false))
                .clearedEffects().size(), 16);
    }

    /**
     * 风味集合的 NBT 编解码。
     *
     * <p>这组断言的取舍标准是「写错不会编译报错，只会让存档静默丢风味」：
     * NBT 键名、条目顺序、非法条目过滤、等级夹取，全部属于这种错法。
     * 真实方块实体上的往返另有一条 GameTest（{@code StarCoreBlockEntityGameTest}），
     * 这里只钉纯数据结构那一层。</p>
     */
    private static void appliedFlavors() {
        final String key = "flavors";
        ResourceLocation exploration = id("starwardhearth:exploration");
        ResourceLocation abyss = id("starwardhearth:abyss");
        ResourceLocation conflict = id("starwardhearth:conflict");

        // 空集合往返：没有风味也要写出一段空 list，读回仍是空，而不是 null 或崩。
        CompoundTag emptyTag = new CompoundTag();
        AppliedFlavors.EMPTY.save(emptyTag, key);
        Check.isTrue("空集合 save→load 仍为空", AppliedFlavors.load(emptyTag, key).isEmpty());
        Check.eq("空集合 save 写出的是空 list",
                emptyTag.getList(key, Tag.TAG_COMPOUND).size(), 0);

        // 单条往返：等级读写错位不会抛异常，只会让风味等级莫名其妙地变。
        AppliedFlavors one = AppliedFlavors.EMPTY.with(exploration, 3);
        CompoundTag oneTag = new CompoundTag();
        one.save(oneTag, key);
        AppliedFlavors oneBack = AppliedFlavors.load(oneTag, key);
        Check.eq("单条风味等级往返不变", oneBack.levelOf(exploration), 3);
        Check.eq("单条风味条目数为 1", oneBack.levels().size(), 1);

        // 顺序：LinkedHashMap 的插入顺序就是「最后附加的那种」的判据（取下时取末尾），
        // 所以这里连顺序一起钉住，而不是只比集合内容。
        AppliedFlavors three = AppliedFlavors.EMPTY
                .with(exploration, 1).with(abyss, 5).with(conflict, 2);
        CompoundTag threeTag = new CompoundTag();
        three.save(threeTag, key);
        AppliedFlavors threeBack = AppliedFlavors.load(threeTag, key);
        Check.eq("三条风味的顺序与附加顺序一致",
                new ArrayList<>(threeBack.levels().keySet()),
                List.of(exploration, abyss, conflict));

        // 重复附加 = 升一级，且原地改值不挪位置（否则「最后附加」会指向错的条目）。
        AppliedFlavors upgraded = three.with(exploration, 4);
        Check.eq("重复附加只改等级", upgraded.levelOf(exploration), 4);
        Check.eq("重复附加不改变顺序",
                new ArrayList<>(upgraded.levels().keySet()),
                List.of(exploration, abyss, conflict));

        // with(0) 必须等价于移除：褪星露把风味剥到最后一级时走这条路径。
        Check.eq("with(0) 后该风味等级为 0", three.with(conflict, 0).levelOf(conflict), 0);
        Check.eq("with(0) 后条目数减一", three.with(conflict, 0).levels().size(), 2);
        Check.eq("without 不存在的风味是空操作",
                three.without(id("starwardhearth:not_present")).levels().size(), 3);

        // of() 的入参来自注册表回写，0 级与超上限都可能出现：前者丢弃、后者夹取。
        Map<ResourceLocation, Integer> raw = new LinkedHashMap<>();
        raw.put(exploration, 0);
        raw.put(abyss, 99);
        raw.put(conflict, 2);
        AppliedFlavors fromRaw = AppliedFlavors.of(raw);
        Check.eq("of() 丢弃 0 级条目", fromRaw.levelOf(exploration), 0);
        Check.eq("of() 把超上限夹到 MAX_LEVEL", fromRaw.levelOf(abyss), FlavorLimits.MAX_LEVEL);
        Check.eq("of() 保留合法条目", fromRaw.levelOf(conflict), 2);
        Check.isTrue("of(null) 是空集合", AppliedFlavors.of(null).isEmpty());
        Check.eq("with 超上限同样夹取",
                AppliedFlavors.EMPTY.with(abyss, 99).levelOf(abyss), FlavorLimits.MAX_LEVEL);

        // 手工改写过的存档 / 其它模组写入的 NBT：非法 ID 跳过、0 级丢弃、超上限夹取，
        // 任何一条都不该让整个风味段崩掉。
        CompoundTag broken = new CompoundTag();
        ListTag brokenList = new ListTag();
        brokenList.add(flavorEntry("Not A Valid Id", 2));
        brokenList.add(flavorEntry("starwardhearth:abyss", 0));
        brokenList.add(flavorEntry("starwardhearth:conflict", 99));
        broken.put(key, brokenList);
        AppliedFlavors sanitized = AppliedFlavors.load(broken, key);
        Check.eq("load 跳过非法 ID 且丢弃 0 级", sanitized.levels().size(), 1);
        Check.eq("load 夹取超上限等级",
                sanitized.levelOf(conflict), FlavorLimits.MAX_LEVEL);

        // 整段不是 list（旧版本 / 手改）时当作没有风味，而不是抛异常打断方块实体加载。
        CompoundTag wrongType = new CompoundTag();
        wrongType.putString(key, "not a list");
        Check.isTrue("load 遇到错误 Tag 类型返回空",
                AppliedFlavors.load(wrongType, key).isEmpty());
        Check.isTrue("load 缺键返回空",
                AppliedFlavors.load(new CompoundTag(), key).isEmpty());

        // 条目内部键名是存档格式的一部分：改名会让老存档静默丢掉全部风味。
        CompoundTag shape = new CompoundTag();
        one.save(shape, key);
        CompoundTag first = shape.getList(key, Tag.TAG_COMPOUND).getCompound(0);
        Check.isTrue("条目键名必须是 id", first.contains("id", Tag.TAG_STRING));
        Check.isTrue("条目键名必须是 level", first.contains("level", Tag.TAG_INT));
    }

    /** 可空倍率的断言辅助：null 显式转成 NaN，避免拆箱 NPE 掩盖「这里不该为空」。 */
    private static double d(Double value) {
        return value == null ? Double.NaN : value;
    }

    /** 解析一个确定的资源 ID；解析失败直接让测试崩掉，而不是带着 null 继续跑。 */
    private static ResourceLocation id(String raw) {
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) {
            throw new IllegalStateException("测试用例里的资源 ID 不合法：" + raw);
        }
        return parsed;
    }

    /** 构造只带清除效果 / 饥饿值 / 飞行三项的附加项，给合并断言用。 */
    private static DomainExtras extras(ResourceLocation cleared, int food, boolean flight) {
        return new DomainExtras(List.of(cleared), food, -1.0F, -1,
                Set.of(), Set.of(), Set.of(), Set.of(), flight);
    }

    /** 构造一条风味 NBT 条目，字段名与 {@code AppliedFlavors} 的私有常量保持一致。 */
    private static CompoundTag flavorEntry(String rawId, int level) {
        CompoundTag entry = new CompoundTag();
        entry.putString("id", rawId);
        entry.putInt("level", level);
        return entry;
    }
}
