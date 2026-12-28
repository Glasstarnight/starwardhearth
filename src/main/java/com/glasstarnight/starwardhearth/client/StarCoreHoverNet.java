package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.api.FlavorSummaryRow;
import com.glasstarnight.starwardhearth.client.StarCoreHoverContent.Row;
import com.glasstarnight.starwardhearth.flavor.FlavorLimits;
import com.glasstarnight.starwardhearth.network.NetFlavorSummary;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 星核悬停框的净结果展示行（从 {@link StarCoreHoverContent} 拆出）。
 *
 * <p>这里只负责「净结果有哪些字段、每个字段怎么翻成展示行」，逐条明细、图标行与
 * 行类型仍在 {@link StarCoreHoverContent}；拆开后净结果表的增删与明细文案的改动互不干扰，
 * 自检脚本也能把「字段有值却没表项认领」定位到这一个文件。</p>
 */
public final class StarCoreHoverNet {

    /** 列表型净结果（清除效果 / 不生成生物）最多列出几个名字，其余折算成“等 N 种”。 */
    private static final int NAME_LIMIT = 6;

    /** 日志：净结果漏画自检用（见 {@link #warnUnrenderedFields}）。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 工具类，禁止实例化。 */
    private StarCoreHoverNet() {
    }

    /**
     * 净结果 → 展示行的**唯一清单**：一个字段一行，表顺序就是展示顺序。
     *
     * <p><b>为什么要这张表</b>：这段逻辑原来是一条 160 行的 {@code if} 链，服务端
     * （{@code StarCoreBlockEntity#computeSummary}）与客户端各自维护一份「净结果有哪些字段」
     * 的心智模型——加了字段却忘了在这里补一行，编译通过、玩家却看不见，只能靠人肉对账。
     * 现在「有哪些字段」显式写在 {@link NetEntry#field()} 里，并与
     * {@link NetFlavorSummary#filledFields()} 比对：有值却没被任何表项认领的字段会在
     * debug 日志里点名（见 {@link #warnUnrenderedFields}）。</p>
     *
     * <p><b>加净结果字段时的规矩</b>：在 {@code NetFlavorSummary} 里加字段、在
     * {@code computeSummary} 里填值、<b>再来这里加一行</b>——三处缺一处就会被自检点名。</p>
     */
    private static final List<NetEntry> NET_ENTRIES = List.of(
            // —— 领域段：只在真有领域时出现（1 级星引没有领域，画出来是误导）——
            new NetEntry("fallDamage", Section.DOMAIN,
                    s -> ruleRows(s.fallDamage(), "hud.starwardhearth.net.fall.on",
                            "hud.starwardhearth.net.fall.off")),
            new NetEntry("spawn", Section.DOMAIN,
                    s -> ruleRows(s.spawn(), "hud.starwardhearth.net.spawn.on",
                            "hud.starwardhearth.net.spawn.off")),
            new NetEntry("explosion", Section.DOMAIN,
                    s -> ruleRows(s.explosion(), "hud.starwardhearth.net.explosion.on",
                            "hud.starwardhearth.net.explosion.off")),
            new NetEntry("sleep", Section.DOMAIN,
                    s -> ruleRows(s.sleep(), "hud.starwardhearth.net.sleep.on",
                            "hud.starwardhearth.net.sleep.off")),
            new NetEntry("geometry", Section.DOMAIN, s -> s.hasGeometry()
                    ? List.of(multiplierRow("hud.starwardhearth.net.radius",
                            s.radiusMultiplier(), s.domainRadiusBlocks()),
                            multiplierRow("hud.starwardhearth.net.vertical",
                                    s.verticalMultiplier(), s.verticalHalfBlocks()))
                    : List.of()),
            new NetEntry("playerEffects", Section.DOMAIN, StarCoreHoverNet::statusRows),
            new NetEntry("clearedEffects", Section.DOMAIN, s -> s.extras().clearedEffects().isEmpty()
                    ? List.of()
                    : List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.cleared",
                            joinEffects(s.extras().clearedEffects())), StarCoreHoverContent.POSITIVE_COLOR))),
            new NetEntry("feed", Section.DOMAIN, s -> s.extras().feedFood() < 0
                    ? List.of()
                    : List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.feed",
                            s.extras().feedFood(),
                            formatSaturation(s.extras().feedSaturation())), StarCoreHoverContent.POSITIVE_COLOR))),
            new NetEntry("breath", Section.DOMAIN, s -> s.extras().breathAir() < 0
                    ? List.of()
                    : List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.breath",
                            s.extras().breathAir()), StarCoreHoverContent.POSITIVE_COLOR))),
            new NetEntry("blocked", Section.DOMAIN,
                    s -> s.extras().blockedMobs().isEmpty()
                            && s.extras().blockedCategories().isEmpty()
                            ? List.of()
                            : List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.blocked",
                                    joinBlocked(s.extras())), StarCoreHoverContent.POSITIVE_COLOR))),
            new NetEntry("allowFlight", Section.DOMAIN, s -> s.extras().allowFlight()
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.flight"),
                            StarCoreHoverContent.POSITIVE_COLOR))
                    : List.of()),
            new NetEntry("damageTaken", Section.DOMAIN,
                    s -> rateRows(s.rates().damageTaken(), "hud.starwardhearth.net.damage", false)),
            new NetEntry("knockback", Section.DOMAIN,
                    s -> rateRows(s.rates().knockback(), "hud.starwardhearth.net.knockback", false)),
            new NetEntry("mineSpeed", Section.DOMAIN,
                    s -> rateRows(s.rates().mineSpeed(), "hud.starwardhearth.net.mine_speed", true)),
            new NetEntry("expGain", Section.DOMAIN,
                    s -> rateRows(s.rates().expGain(), "hud.starwardhearth.net.exp", true)),
            new NetEntry("pulse", Section.DOMAIN, s -> pulseRows(s.pulse())),
            new NetEntry("window", Section.DOMAIN, s -> windowRows(s.window())),
            new NetEntry("attributes", Section.DOMAIN, s -> attributeRows(s.attributes())),
            new NetEntry("gate", Section.DOMAIN, s -> gateRows(s.gate())),
            new NetEntry("entryEffect", Section.DOMAIN, s -> gateEntryEffectRows(s.gate())),
            // —— 星核面：与“站在哪个坐标”无关，无条件画 ——
            new NetEntry("search", Section.CORE, s -> s.hasSearch()
                    ? List.of(multiplierRow("hud.starwardhearth.net.search",
                            s.searchMultiplier(), s.searchRadiusBlocks()))
                    : List.of()),
            new NetEntry("searchToll", Section.CORE, s -> s.searchTollExperience() > 0
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.search_toll",
                            s.searchTollExperience()), StarCoreHoverContent.NEGATIVE_COLOR))
                    : List.of()),
            new NetEntry("treatAsOutdoors", Section.CORE, s -> s.treatAsOutdoors()
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.outdoors"),
                            StarCoreHoverContent.POSITIVE_COLOR))
                    : List.of()),
            new NetEntry("shatter", Section.CORE, s -> s.shatter()
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.shatter",
                            s.shatterDust()), StarCoreHoverContent.NEGATIVE_COLOR))
                    : List.of()),
            new NetEntry("tollHunger", Section.CORE, s -> s.extras().tollHunger() > 0
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.toll_hunger",
                            s.extras().tollHunger()), StarCoreHoverContent.NEGATIVE_COLOR))
                    : List.of()),
            new NetEntry("tollExperience", Section.CORE, s -> s.extras().tollExperience() > 0
                    ? List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.toll_experience",
                            s.extras().tollExperience()), StarCoreHoverContent.NEGATIVE_COLOR))
                    : List.of()),
            new NetEntry("tollItems", Section.CORE, StarCoreHoverNet::tollItemRows),
            new NetEntry("tollEffect", Section.CORE, StarCoreHoverNet::tollEffectRows),
            // 附属原语资源算出的展示行：服务端已经算好最终值与文本，客户端只按面/极性画
            new NetEntry("extraRows", Section.CORE, StarCoreHoverNet::extraRows));

    /**
     * 一张净结果展示行：读哪个字段、属于哪一段、怎么画。
     *
     * @param field   对应的净结果字段名（与 {@link NetFlavorSummary#filledFields()} 对齐）
     * @param section 所属段（领域段只在真有领域时画）
     * @param render  怎么画（一条可以返回多行；返回空列表 = 这一条不画）
     */
    private record NetEntry(String field, Section section,
                            Function<NetFlavorSummary, List<Row>> render) {
    }

    /**
     * 净结果行的段落。
     *
     * <p>{@code DOMAIN} 只在真有领域时画（1 级星引没有领域，画出来是误导）；
     * {@code CORE} 是星核自己的属性，与“站在哪个坐标”无关，无条件画。</p>
     */
    private enum Section {
        /** 领域段。 */
        DOMAIN,
        /** 星核面。 */
        CORE
    }

    /** 已经点过名的漏画字段（同一字段只报一次，避免每帧刷屏）。 */
    private static final Set<String> WARNED_UNRENDERED = new HashSet<>();

    /**
     * 把净结果翻成展示行。
     *
     * <p>只画“有话可说”的项：三态规则为 {@code null} 时不画（那是“没有任何风味设定它”，
     * 不是“关闭”）；倍率类即使净值为 1.0 也画，并标注“互相抵消”——这正是玩家最想知道的结论。
     * 领域相关的项只在 {@code hasDomain} 为真时出现（1 级星引没有领域，画出来是误导）。</p>
     *
     * @param summary 服务端算好的净结果
     * @return 净结果行；一条都没有时返回空列表（调用方据此退回逐条）
     */
    public static List<Row> netRows(NetFlavorSummary summary) {
        List<Row> rows = new ArrayList<>();
        Set<String> drawn = new HashSet<>();
        for (NetEntry entry : NET_ENTRIES) {
            // 先登记「表里有这个字段」，再决定这一帧画不画：领域段在没领域时整体跳过是
            // 刻意的（1 级星引没有领域），不能算成“漏画”，否则自检会天天误报。
            drawn.add(entry.field());
            if (entry.section() == Section.DOMAIN && !summary.hasDomain()) {
                continue;
            }
            rows.addAll(entry.render().apply(summary));
        }
        warnUnrenderedFields(drawn, summary);
        return rows;
    }

    /**
     * 自检：净结果里有值、但没有任何表项认领的字段，debug 点一次名。
     *
     * <p>抓的是「服务端加了字段、客户端忘了画」这一类**不报编译错**的问题：表现只是
     * 玩家看不到那一行。同一字段只报一次（{@link #WARNED_UNRENDERED}），不会刷屏。</p>
     *
     * @param drawn   本次画过的字段名
     * @param summary 净结果
     */
    private static void warnUnrenderedFields(Set<String> drawn, NetFlavorSummary summary) {
        for (String field : summary.filledFields()) {
            if (drawn.contains(field) || !WARNED_UNRENDERED.add(field)) {
                continue;
            }
            LOGGER.debug("[StarwardHearth] 净结果字段「{}」有值但悬停框没有对应的展示行——"
                    + "加原语后忘了在 StarCoreHoverNet.NET_ENTRIES 补一行？", field);
        }
    }

    /**
     * 外部资源展示行：位置面的行只在星核真有领域时画（与领域段同一口径）。
     *
     * @param summary 净结果
     * @return 行列表
     */
    private static List<Row> extraRows(NetFlavorSummary summary) {
        if (summary.extraRows().isEmpty()) {
            return List.of();
        }
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        List<Row> rows = new ArrayList<>();
        for (FlavorSummaryRow row : summary.extraRows()) {
            if (row.face() == FlavorFace.DOMAIN && !summary.hasDomain()) {
                continue;
            }
            Component text;
            if (row.translatable() != null) {
                // 优先用玩家当前语言解析翻译键，失败时回退到服务端下发的多语言文本
                String fallback = row.text().resolve(language);
                text = Component.translatableWithFallback(row.translatable().key(),
                        fallback.isEmpty() ? row.translatable().key() : fallback,
                        row.translatable().args().toArray());
            } else {
                String resolved = row.text().resolve(language);
                if (resolved.isEmpty()) {
                    continue;
                }
                text = Component.literal(resolved);
            }
            rows.add(Row.ofText(text, row.positive()
                    ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 把一组药水效果 ID 拼成可读的一行（未知 ID 退化成原始 ID）。
     *
     * @param ids 效果 ID 列表
     * @return 拼接结果；超过 {@link #NAME_LIMIT} 个时截断并标“等 N 种”
     */
    private static Component joinEffects(List<ResourceLocation> ids) {
        List<Component> names = new ArrayList<>(ids.size());
        for (ResourceLocation id : ids) {
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
            names.add(effect == null ? Component.literal(id.toString()) : effect.getDisplayName());
        }
        return joinNames(names);
    }

    /**
     * 把“领域内不生成”的类别与实体拼成可读的一行。
     *
     * <p>类别排在实体前面，各自按名字排序——服务端下发用的集合是无序的，不排序会让
     * 同一台星核每次悬停的排列都不一样。类别名走本模组 lang（原版没有 MobCategory 的翻译键）。</p>
     *
     * @param extras 净结果附加项
     * @return 拼接结果
     */
    private static Component joinBlocked(NetFlavorSummary.Extras extras) {
        List<Component> names = new ArrayList<>();
        List<String> categories = new ArrayList<>(extras.blockedCategories());
        Collections.sort(categories);
        for (String category : categories) {
            names.add(Component.translatable("hud.starwardhearth.mob_category." + category));
        }
        List<ResourceLocation> mobs = new ArrayList<>(extras.blockedMobs());
        mobs.sort(Comparator.comparing(ResourceLocation::toString));
        for (ResourceLocation id : mobs) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            names.add(type == null ? Component.literal(id.toString()) : type.getDescription());
        }
        return joinNames(names);
    }

    /**
     * 用逗号拼接若干个名字，超过上限时截断并追加“等 N 种”。
     *
     * @param names 名字列表
     * @return 拼接结果
     */
    private static Component joinNames(List<Component> names) {
        MutableComponent result = Component.empty();
        int shown = Math.min(names.size(), NAME_LIMIT);
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                result.append(Component.literal(", "));
            }
            result.append(names.get(i));
        }
        if (names.size() > shown) {
            result.append(Component.literal(" ")).append(
                    Component.translatable("hud.starwardhearth.net.more", names.size() - shown));
        }
        return result;
    }

    /**
     * 把物品 ID 翻成显示名（未知物品退化成原始 ID）。
     *
     * @param id 物品 ID
     * @return 显示名组件
     */
    private static Component itemName(ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null ? Component.literal(id.toString()) : new ItemStack(item).getHoverName();
    }

    /**
     * 把药水效果 ID 翻成显示名（未知 ID 退化成原始 ID）。
     *
     * @param id 效果 ID
     * @return 显示名组件
     */
    private static Component effectName(ResourceLocation id) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
        return effect == null ? Component.literal(id.toString()) : effect.getDisplayName();
    }

    /**
     * 把点数量格式化成带符号的字符串（{@code +2} / {@code -3}）。
     *
     * @param value 数值
     * @return 带符号的字符串
     */
    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    /**
     * 把倍率格式化成两位小数（与 {@code multiplierRow} 的展示口径一致）。
     *
     * @param value 倍率
     * @return 字符串
     */
    private static String formatDecimal(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    /**
     * 把 tick 格式化成秒（一位小数）。
     *
     * @param ticks 时长（tick）
     * @return 秒数字符串
     */
    private static String formatSeconds(int ticks) {
        return String.format(Locale.ROOT, "%.1f", ticks / 20.0D);
    }

    /**
     * 格式化饱和度：整数不带小数点，非整数保留一位。
     *
     * @param saturation 饱和度
     * @return 展示用字符串
     */
    private static String formatSaturation(float saturation) {
        return Math.abs(saturation - Math.round(saturation)) < 1.0E-3
                ? String.valueOf(Math.round(saturation))
                : String.format(Locale.ROOT, "%.1f", saturation);
    }

    /**
     * 三态领域规则的行（{@code null} 表示没人设定，返回空列表）。
     *
     * @param value  规则值；{@code null} = 没有风味设定
     * @param onKey  开启时的翻译键
     * @param offKey 关闭时的翻译键
     * @return 一行或空列表
     */
    private static List<Row> ruleRows(@Nullable Boolean value, String onKey, String offKey) {
        if (value == null) {
            return List.of();
        }
        return List.of(Row.ofText(Component.translatable(value ? onKey : offKey),
                value ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
    }

    /**
     * 领域内药水状态的行（一台星核可能给了多种）。
     *
     * @param summary 净结果
     * @return 行列表
     */
    private static List<Row> statusRows(NetFlavorSummary summary) {
        List<Row> rows = new ArrayList<>(summary.playerEffects().size());
        for (NetFlavorSummary.PlayerEffect effect : summary.playerEffects()) {
            rows.add(statusRow(effect));
        }
        return rows;
    }

    /**
     * 每秒节拍的行：正面在前（回血 / 修复）、负面在后（流血 / 磨损 / 扣经验 / 饥饿消耗度），
     * 与逐条列表的分组口径一致。
     *
     * @param pulse 合并后的每秒节拍
     * @return 行列表
     */
    private static List<Row> pulseRows(NetFlavorSummary.Pulse pulse) {
        List<Row> rows = new ArrayList<>();
        if (pulse.isEmpty()) {
            return rows;
        }
        if (pulse.heal() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_heal",
                    pulse.heal()), StarCoreHoverContent.POSITIVE_COLOR));
        }
        if (pulse.repair() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_repair",
                    pulse.repair()), StarCoreHoverContent.POSITIVE_COLOR));
        }
        if (pulse.bleed() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_bleed",
                    pulse.bleed()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (pulse.armorWear() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_wear",
                    pulse.armorWear()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (pulse.drainExperience() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_xp",
                    pulse.drainExperience()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (pulse.starve() > 0.0F) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.pulse_starve",
                    formatDecimal(pulse.starve())), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 单次伤害窗口的行（「单次最多 / 至少掉多少点」）。
     *
     * @param window 合并后的伤害窗口
     * @return 行列表
     */
    private static List<Row> windowRows(NetFlavorSummary.Window window) {
        List<Row> rows = new ArrayList<>();
        if (window.cap() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.damage_cap",
                    window.cap()), StarCoreHoverContent.POSITIVE_COLOR));
        }
        if (window.floor() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.damage_floor",
                    window.floor()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 玩家属性加成的行：速度是倍率，护甲 / 幸运是带符号的点数。
     *
     * @param attributes 合并后的属性加成
     * @return 行列表
     */
    private static List<Row> attributeRows(NetFlavorSummary.Attributes attributes) {
        List<Row> rows = new ArrayList<>();
        if (attributes.speed() != 1.0D) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.speed",
                    formatDecimal(attributes.speed())),
                    attributes.speed() > 1.0D
                            ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (attributes.armor() != 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.armor",
                    signed(attributes.armor())),
                    attributes.armor() > 0
                            ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (attributes.luck() != 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.luck",
                    signed(attributes.luck())),
                    attributes.luck() > 0
                            ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 进出领域代价的行：进门收费、出门惩罚（离开惩罚可能有多条）。
     *
     * @param gate 合并后的进出代价
     * @return 行列表
     */
    private static List<Row> gateRows(NetFlavorSummary.Gate gate) {
        List<Row> rows = new ArrayList<>();
        if (gate.entryHunger() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.entry_hunger",
                    gate.entryHunger()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (gate.entryExperience() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.entry_experience",
                    gate.entryExperience()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (gate.entryItem() != null && gate.entryCount() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.entry_item",
                    gate.entryCount(), itemName(gate.entryItem())), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        // 离开惩罚可能有多条（领域重叠时两条都生效，同效果已合并），逐条画
        for (NetFlavorSummary.Gate.LeaveEffect leave : gate.leaveEffects()) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.leave_effect",
                    effectName(leave.effect()), formatSeconds(leave.durationTicks())),
                    StarCoreHoverContent.NEGATIVE_COLOR));
        }
        if (gate.leaveExperience() > 0) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.leave_experience",
                    gate.leaveExperience()), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 传送费用里「额外消耗的物品」的行（一件物品一行）。
     *
     * @param summary 净结果
     * @return 行列表
     */
    private static List<Row> tollItemRows(NetFlavorSummary summary) {
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Integer> entry : summary.extras().tollItems().entrySet()) {
            rows.add(Row.ofText(Component.translatable("hud.starwardhearth.net.toll_item",
                    entry.getValue(), itemName(entry.getKey())), StarCoreHoverContent.NEGATIVE_COLOR));
        }
        return rows;
    }

    /**
     * 传送代价里的药水效果（如「传送代价：虚弱（10.0 秒）」）。
     *
     * @param summary 净结果
     * @return 一行或空列表
     */
    private static List<Row> tollEffectRows(NetFlavorSummary summary) {
        ResourceLocation effect = summary.extras().tollEffect();
        if (effect == null) {
            return List.of();
        }
        return List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.toll_effect",
                effectName(effect), formatSeconds(summary.extras().tollEffectTicks())),
                StarCoreHoverContent.NEGATIVE_COLOR));
    }

    /**
     * 进入领域代价里的药水效果（如「进入领域代价：虚弱（10.0 秒）」）。
     *
     * @param gate 合并后的进出代价
     * @return 一行或空列表
     */
    private static List<Row> gateEntryEffectRows(NetFlavorSummary.Gate gate) {
        if (gate.entryEffect() == null) {
            return List.of();
        }
        return List.of(Row.ofText(Component.translatable("hud.starwardhearth.net.entry_effect",
                effectName(gate.entryEffect()), formatSeconds(gate.entryEffectTicks())),
                StarCoreHoverContent.NEGATIVE_COLOR));
    }

    /**
     * 一条倍率行（如「领域半径 111 格（×1.73）」）。
     *
     * <p>{@code blocks > 0} 时用带实际格数的翻译键（服务端按当前等级与倍率算好，
     * 避免玩家自己去乘配置值）；{@code 0} 表示这台星核此刻给不出可信的格数
     * （未激活 / 没有领域），只显示倍率。倍率本身仍然保留——它是“堆叠了多少”的量。</p>
     *
     * <p>倍率恰为 1.0 时用灰色并追加「（互相抵消）」；已顶到合并层上限 / 下限时追加
     * 「（Max）」/「（Min）」——玩家一眼就能看出“再把扩域往上堆也不会更大了”，
     * 不用去猜数值为什么停在 4.00。</p>
     *
     * @param key        翻译键（含一个 {@code %s} 数值占位）
     * @param multiplier 净倍率
     * @param blocks     实际格数；{@code 0} = 不显示格数
     * @return 行
     */
    private static Row multiplierRow(String key, double multiplier, int blocks) {
        String value = String.format(Locale.ROOT, "%.2f", multiplier);
        Component text = blocks > 0
                ? Component.translatable(key + ".absolute", blocks, value)
                : Component.translatable(key, value);
        if (Math.abs(multiplier - 1.0D) < 1.0E-6) {
            return Row.ofText(text.copy().append(Component.translatable(
                    "hud.starwardhearth.net.neutral")), StarCoreHoverContent.MUTED_COLOR);
        }
        if (multiplier >= FlavorLimits.MAX_MULTIPLIER - 1.0E-9) {
            text = text.copy().append(Component.translatable("hud.starwardhearth.net.at.max"));
        } else if (multiplier <= FlavorLimits.MIN_MULTIPLIER + 1.0E-9) {
            text = text.copy().append(Component.translatable("hud.starwardhearth.net.at.min"));
        }
        return Row.ofText(text, multiplier > 1.0D
                ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR);
    }

    /**
     * 一条玩家数值倍率行（如「领域内受到的伤害 ×1.50」）。
     *
     * <p>颜色按“数值变大对玩家是好是坏”决定，不能像领域半径那样统一 {@code >1 绿}：
     * 受伤 / 被击退是 {@code <1} 才是好事，挖掘 / 经验是 {@code >1} 才是好事。</p>
     *
     * <p>恰为 1.0 时用灰色并标「互相抵消」，与其它倍率行一致；顶到 0.1 / 10 时追加
     * 「（Max）」/「（Min）」——玩家能看出“再堆也不会更极端”，不用去猜为什么停在 10.00。</p>
     *
     * @param multiplier     净倍率；{@code null} = 没有风味设定，返回空列表
     * @param key            翻译键（含一个 {@code %s} 数值占位）
     * @param higherIsBetter 数值变大是否对玩家有利
     * @return 一行或空列表
     */
    private static List<Row> rateRows(@Nullable Double multiplier,
                                      String key, boolean higherIsBetter) {
        if (multiplier == null) {
            return List.of();
        }
        String value = String.format(Locale.ROOT, "%.2f", multiplier);
        Component text = Component.translatable(key, value);
        if (Math.abs(multiplier - 1.0D) < 1.0E-6) {
            return List.of(Row.ofText(text.copy().append(Component.translatable(
                    "hud.starwardhearth.net.neutral")), StarCoreHoverContent.MUTED_COLOR));
        }
        if (multiplier >= FlavorLimits.MAX_RATE_MULTIPLIER - 1.0E-9) {
            text = text.copy().append(Component.translatable("hud.starwardhearth.net.at.max"));
        } else if (multiplier <= FlavorLimits.MIN_RATE_MULTIPLIER + 1.0E-9) {
            text = text.copy().append(Component.translatable("hud.starwardhearth.net.at.min"));
        }
        boolean positive = higherIsBetter ? multiplier > 1.0D : multiplier < 1.0D;
        return List.of(Row.ofText(text, positive
                ? StarCoreHoverContent.POSITIVE_COLOR : StarCoreHoverContent.NEGATIVE_COLOR));
    }

    /**
     * 一条领域内药水状态行（如「领域内：生命恢复 II」）。
     *
     * @param effect 合并后的状态
     * @return 行
     */
    private static Row statusRow(NetFlavorSummary.PlayerEffect effect) {
        MobEffect mobEffect = ForgeRegistries.MOB_EFFECTS.getValue(effect.effect());
        if (mobEffect == null) {
            // 数据包删掉了这个效果：退化成显示 ID，不让整段空掉
            return Row.ofText(Component.translatable("hud.starwardhearth.net.status",
                    effect.effect().toString()), StarCoreHoverContent.MUTED_COLOR);
        }
        Component level = Component.translatable("enchantment.level." + (effect.amplifier() + 1));
        Component text = Component.translatable("hud.starwardhearth.net.status",
                Component.empty().append(mobEffect.getDisplayName()).append(" ").append(level));
        return Row.ofText(text, StarCoreHoverContent.POSITIVE_COLOR);
    }
}
