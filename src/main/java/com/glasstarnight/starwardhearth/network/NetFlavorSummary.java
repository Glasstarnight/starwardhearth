package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.api.FlavorSummaryRow;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.api.FlavorTranslatable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一台星核身上**所有风味叠加之后**的净结果（悬停框下半段的数据源）。
 *
 * <p>逐条列表回答“挂了哪些风味”，净结果回答“合起来到底怎样”——倍率相乘后可能刚好
 * 抵消、布尔规则按“先到先得”只认第一条。这些都在服务端算好再下发，原因是客户端
 * 只拿到风味 ID → 等级，没有数值也读不到服务端配置，自己算不出净结果。</p>
 *
 * <p><b>三态保留</b>：三条领域规则用可空布尔，{@code null} = 没有任何风味设定它
 * （不等于“关闭”，只是“不显示这一条”）。客户端据此决定是否把某行画出来。</p>
 *
 * <p><b>{@code hasGeometry} / {@code hasSearch}</b>：有风味给了这类效果、但净倍率恰好是 1.0
 * 时也要能显示（这正是“互相抵消”的可见化），所以不能只看倍率是否等于 1。</p>
 *
 * <p><b>为什么同时下发“倍率”和“格数”</b>：倍率回答“堆了多少”，格数回答“到底多大”。
 * 格数由服务端按该星核的等级与配置算好（与 {@code DomainIndex} / {@code AstrolabeSearchService}
 * 使用同一套公式与兜底），客户端不用自己去乘配置值。**星引未激活时格数一律为 0**——
 * 这时等级与领域都还没有可信值，只显示倍率，不拿“假设激活”的数字骗人。</p>
 *
 * <p><b>为什么额外项单独收进 {@link Extras}</b>：飞行 / 不饿 / 不耗氧 / 清除效果 / 不生成生物
 * 是随原语数量增长而追加的一类“领域附加项”，传送费用是星核面的附加项。把它们打包成一个
 * 子 record，主 record 的组件数量不随原语增长而失控，NBT 读写也集中在一处。</p>
 *
 * @param hasDomain          该星核此刻是否真的有领域（激活 + 等级达标 + 该等级半径 > 0）
 * @param fallDamage         领域免摔：{@code null} = 无风味设定
 * @param spawn              领域抑制刷怪：{@code null} = 无风味设定
 * @param explosion          领域防爆：{@code null} = 无风味设定
 * @param sleep              领域内随时可睡：{@code null} = 无风味设定
 * @param hasGeometry        是否有风味给了领域几何效果
 * @param radiusMultiplier   合并后的水平半径倍率
 * @param verticalMultiplier 合并后的垂直半高倍率
 * @param hasSearch          是否有风味给了搜索倍率效果
 * @param searchMultiplier   合并后的搜索半径倍率
 * @param treatAsOutdoors    合并后的“视为露天”
 * @param shatter            合并后的“破坏后粉碎”
 * @param shatterDust        粉碎掉落星尘数量
 * @param domainRadiusBlocks     领域水平半径实际格数；{@code 0} = 不适用（未激活 / 无领域）
 * @param verticalHalfBlocks     领域垂直半高实际格数；{@code 0} = 不适用
 * @param searchRadiusBlocks     占星仪搜索半径实际格数；{@code 0} = 不适用（未激活）
 * @param definitionRevision     算这份净结果时的风味定义版本；{@code -1} = 未知
 * @param playerEffects      合并后的领域内药水效果
 * @param rates              合并后的玩家数值倍率（受伤 / 击退 / 挖掘 / 经验）
 * @param extras             飞行 / 不饿 / 不耗氧 / 清除效果 / 不生成生物 / 传送费用等附加项
 * @param extraRows          附属原语资源算出的净结果展示行（服务端生成，客户端直接画）
 */
public record NetFlavorSummary(
        boolean hasDomain,
        @Nullable Boolean fallDamage,
        @Nullable Boolean spawn,
        @Nullable Boolean explosion,
        @Nullable Boolean sleep,
        boolean hasGeometry,
        double radiusMultiplier,
        double verticalMultiplier,
        boolean hasSearch,
        double searchMultiplier,
        boolean treatAsOutdoors,
        boolean shatter,
        int shatterDust,
        int domainRadiusBlocks,
        int verticalHalfBlocks,
        int searchRadiusBlocks,
        int definitionRevision,
        List<PlayerEffect> playerEffects,
        Rates rates,
        Extras extras,
        int searchTollExperience,
        Pulse pulse,
        Window window,
        Attributes attributes,
        Gate gate,
        List<FlavorSummaryRow> extraRows) {

    /** 没有任何风味 / 风味玩法关闭时的空净结果。 */
    public static final NetFlavorSummary EMPTY = new NetFlavorSummary(false,
            null, null, null, null, false, 1.0D, 1.0D, false, 1.0D,
            false, false, 0, 0, 0, 0, -1, List.of(), Rates.NONE, Extras.EMPTY,
            0, Pulse.NONE, Window.NONE, Attributes.NONE, Gate.EMPTY, List.of());

    /**
     * 规范化构造：玩家状态列表不可变，各组件缺失时用空值兜底。
     *
     * @param hasDomain           是否有领域
     * @param fallDamage          免摔规则
     * @param spawn               刷怪规则
     * @param explosion           防爆规则
     * @param sleep               随时可睡规则
     * @param hasGeometry         是否有几何效果
     * @param radiusMultiplier    水平倍率
     * @param verticalMultiplier  垂直倍率
     * @param hasSearch           是否有搜索效果
     * @param searchMultiplier    搜索倍率
     * @param treatAsOutdoors     视为露天
     * @param shatter             破坏粉碎
     * @param shatterDust         粉碎星尘数量
     * @param domainRadiusBlocks  领域水平半径格数（0 = 不适用）
     * @param verticalHalfBlocks  领域垂直半高格数（0 = 不适用）
     * @param searchRadiusBlocks  搜索半径格数（0 = 不适用）
     * @param definitionRevision  风味定义版本
     * @param playerEffects       领域内药水效果
     * @param rates               玩家数值倍率
     * @param extras              附加项
     * @param searchTollExperience 搜索的经验费用（0 = 无）
     * @param pulse               每秒节拍
     * @param window              伤害窗口
     * @param attributes          属性加成
     * @param gate                进出代价
     */
    public NetFlavorSummary {
        playerEffects = List.copyOf(playerEffects);
        rates = rates == null ? Rates.NONE : rates;
        extras = extras == null ? Extras.EMPTY : extras;
        searchTollExperience = Math.max(0, searchTollExperience);
        pulse = pulse == null ? Pulse.NONE : pulse;
        window = window == null ? Window.NONE : window;
        attributes = attributes == null ? Attributes.NONE : attributes;
        gate = gate == null ? Gate.EMPTY : gate;
        extraRows = extraRows == null ? List.of() : List.copyOf(extraRows);
    }

    /**
     * 兼容旧调用点：没有外部原语展示行时按空列表构造。
     *
     * <p>原语净结果字段每加一项都要同时改 {@link #filledFields()} 与客户端的展示表；
     * 新增的外部展示行统一收在 {@link #extraRows()} 里，避免再给主 record 加组件。</p>
     */
    public NetFlavorSummary(boolean hasDomain, @Nullable Boolean fallDamage, @Nullable Boolean spawn,
                            @Nullable Boolean explosion, @Nullable Boolean sleep, boolean hasGeometry,
                            double radiusMultiplier, double verticalMultiplier, boolean hasSearch,
                            double searchMultiplier, boolean treatAsOutdoors, boolean shatter, int shatterDust,
                            int domainRadiusBlocks, int verticalHalfBlocks, int searchRadiusBlocks,
                            int definitionRevision, List<PlayerEffect> playerEffects, Rates rates, Extras extras,
                            int searchTollExperience, Pulse pulse, Window window, Attributes attributes,
                            Gate gate) {
        this(hasDomain, fallDamage, spawn, explosion, sleep, hasGeometry, radiusMultiplier,
                verticalMultiplier, hasSearch, searchMultiplier, treatAsOutdoors, shatter, shatterDust,
                domainRadiusBlocks, verticalHalfBlocks, searchRadiusBlocks, definitionRevision,
                playerEffects, rates, extras, searchTollExperience, pulse, window, attributes, gate,
                List.of());
    }

    /**
     * 列出「这一份净结果里实际有内容」的字段名。
     *
     * <p>给客户端的悬停框做**漏画自检**用：客户端把净结果翻成展示行时会登记自己画过哪些
     * 字段（{@code StarCoreHoverNet} 里的 {@code NET_ENTRIES}），拿这份清单减掉登记过的，
     * 剩下的就是「服务端下发了、但界面上没人画」的字段——加了原语却忘了补展示行的典型症状。
     * 这类问题不会编译报错，只表现为“玩家看不见”。</p>
     *
     * <p><b>名字与 {@code NET_ENTRIES} 的 {@code field} 一一对应，两边要一起改</b>：
     * 本方法加一项而表里没加，自检就会点名；只加表项不加这里则什么都不会发生（漏检，
     * 但不会误报）。粒度按“一段”算（{@code pulse} / {@code window} 各算一项，不再细分）。</p>
     *
     * @return 有值的字段名集合（保持声明顺序）
     */
    public Set<String> filledFields() {
        Set<String> fields = new LinkedHashSet<>();
        if (fallDamage != null) {
            fields.add("fallDamage");
        }
        if (spawn != null) {
            fields.add("spawn");
        }
        if (explosion != null) {
            fields.add("explosion");
        }
        if (sleep != null) {
            fields.add("sleep");
        }
        if (hasGeometry) {
            fields.add("geometry");
        }
        if (hasSearch) {
            fields.add("search");
        }
        if (treatAsOutdoors) {
            fields.add("treatAsOutdoors");
        }
        if (shatter) {
            fields.add("shatter");
        }
        if (!playerEffects.isEmpty()) {
            fields.add("playerEffects");
        }
        if (rates.damageTaken() != null) {
            fields.add("damageTaken");
        }
        if (rates.knockback() != null) {
            fields.add("knockback");
        }
        if (rates.mineSpeed() != null) {
            fields.add("mineSpeed");
        }
        if (rates.expGain() != null) {
            fields.add("expGain");
        }
        if (!extras.clearedEffects().isEmpty()) {
            fields.add("clearedEffects");
        }
        if (extras.feedFood() >= 0) {
            fields.add("feed");
        }
        if (extras.breathAir() >= 0) {
            fields.add("breath");
        }
        if (!extras.blockedMobs().isEmpty() || !extras.blockedCategories().isEmpty()) {
            fields.add("blocked");
        }
        if (extras.allowFlight()) {
            fields.add("allowFlight");
        }
        if (searchTollExperience > 0) {
            fields.add("searchToll");
        }
        if (!pulse.isEmpty()) {
            fields.add("pulse");
        }
        if (!window.isEmpty()) {
            fields.add("window");
        }
        if (!attributes.isEmpty()) {
            fields.add("attributes");
        }
        if (!gate.isEmpty()) {
            fields.add("gate");
        }
        if (gate.entryEffect() != null) {
            fields.add("entryEffect");
        }
        if (extras.tollEffect() != null) {
            fields.add("tollEffect");
        }
        if (extras.tollHunger() > 0) {
            fields.add("tollHunger");
        }
        if (extras.tollExperience() > 0) {
            fields.add("tollExperience");
        }
        if (!extras.tollItems().isEmpty()) {
            fields.add("tollItems");
        }
        if (!extraRows.isEmpty()) {
            fields.add("extraRows");
        }
        return fields;
    }

    /**
     * 写入方块实体同步 NBT（客户端显示用）。
     *
     * <p>净结果随 {@code getUpdateTag()} 走原版方块实体同步通道（状态包已删除）。
     * **这份数据是派生值，不写进存档**：只出现在同步包里，读档时由服务端现算。</p>
     *
     * <p><b>每个字段一个独立 key，不再手工维护位标志</b>（2026-12-01 改）：旧实现把
     * 「有没有这一项」压进 {@code flags1} / {@code flags2} 两组 byte，加一个三态规则就要
     * 找空位、改两处位运算，而位运算写错编译器完全不报错（表现为「明明设了却不显示」）。
     * 现在 8 个位标志位已经用满，继续压下去迟早撞墙；改成 key 存在性之后，
     * 加字段只是加一行 {@code put}，读的时候「缺 key = 没有这一项」。</p>
     *
     * @param tag 目标 NBT
     */
    public void save(CompoundTag tag) {
        // 总是写的默认值项
        tag.putBoolean("has_domain", hasDomain);
        tag.putBoolean("has_geometry", hasGeometry);
        tag.putBoolean("has_search", hasSearch);
        tag.putBoolean("treat_as_outdoors", treatAsOutdoors);
        tag.putBoolean("shatter", shatter);
        tag.putDouble("radius", radiusMultiplier);
        tag.putDouble("vertical", verticalMultiplier);
        tag.putDouble("search", searchMultiplier);
        tag.putInt("dust", shatterDust);
        tag.putInt("radius_blocks", domainRadiusBlocks);
        tag.putInt("vertical_blocks", verticalHalfBlocks);
        tag.putInt("search_blocks", searchRadiusBlocks);
        // 算这份快照时的定义版本：客户端据此判断它在 /reload 之后是否已过期
        tag.putInt("def_rev", definitionRevision);
        // 三态规则：只在「有风味设定」时才写 key，缺 key 读回来就是 null（= 没人设定）
        putTriState(tag, "fall_damage", fallDamage);
        putTriState(tag, "spawn", spawn);
        putTriState(tag, "explosion", explosion);
        putTriState(tag, "sleep", sleep);
        ListTag effects = new ListTag();
        for (PlayerEffect effect : playerEffects) {
            CompoundTag entry = new CompoundTag();
            entry.putString("id", effect.effect().toString());
            entry.putInt("amplifier", effect.amplifier());
            entry.putInt("duration", effect.durationTicks());
            effects.add(entry);
        }
        tag.put("effects", effects);
        // 玩家数值倍率单独一段：旧同步包没有这一段时读成 NONE，向后兼容
        rates.save(tag);
        extras.save(tag);
        // 新增的四个组件各占一段：旧同步包没有这些段时读成空值，不报错
        tag.putInt("search_toll", searchTollExperience);
        pulse.save(tag);
        window.save(tag);
        attributes.save(tag);
        gate.save(tag);
        if (!extraRows.isEmpty()) {
            ListTag rows = new ListTag();
            for (FlavorSummaryRow row : extraRows) {
                CompoundTag entry = new CompoundTag();
                entry.putString("id", row.id().toString());
                entry.putString("face", row.face().name());
                entry.putBoolean("positive", row.positive());
                CompoundTag text = new CompoundTag();
                row.text().values().forEach(text::putString);
                entry.put("text", text);
                // 可本地化文本：可选字段，旧端忽略、新端读旧包时按缺失处理（协议号不变）
                if (row.translatable() != null) {
                    entry.putString("translation_key", row.translatable().key());
                    ListTag args = new ListTag();
                    for (String arg : row.translatable().args()) {
                        args.add(StringTag.valueOf(arg));
                    }
                    if (!args.isEmpty()) {
                        entry.put("translation_args", args);
                    }
                }
                rows.add(entry);
            }
            tag.put("extra_rows", rows);
        }
    }

    /**
     * 写一个三态布尔：非 {@code null} 才落 key。
     *
     * @param tag   目标 NBT
     * @param key   字段名
     * @param value 三态值；{@code null} = 没有风味设定这一条
     */
    private static void putTriState(CompoundTag tag, String key, @Nullable Boolean value) {
        if (value != null) {
            tag.putBoolean(key, value);
        }
    }

    /**
     * 读一个三态布尔：缺 key = {@code null}（没有风味设定这一条）。
     *
     * @param tag 来源 NBT
     * @param key 字段名
     * @return 三态值
     */
    @Nullable
    private static Boolean getTriState(CompoundTag tag, String key) {
        return tag.contains(key) ? tag.getBoolean(key) : null;
    }

    /**
     * 从方块实体同步 NBT 读回净结果。
     *
     * <p><b>新旧格式都认</b>：新格式按 key 存在性读；若看到旧包的 {@code flags1}
     * 而看不到 {@code has_domain}，就说明这是 2026-12-01 之前的同步包，走一次
     * {@link #decodeLegacyFlags} 的位运算解码。联机两端本来就必须同版本，
     * 这条兼容分支只为了让「客户端缓存里还躺着旧包」这种情形不至于显示成空。</p>
     *
     * @param tag 同步 NBT 里的净结果段；可为 {@code null}
     * @return 净结果；缺失时返回 {@link #EMPTY}
     */
    public static NetFlavorSummary load(@Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return EMPTY;
        }
        boolean hasDomain;
        Boolean fallDamage;
        Boolean spawn;
        Boolean explosion;
        Boolean sleep;
        boolean hasGeometry;
        boolean hasSearch;
        boolean treatAsOutdoors;
        boolean shatter;
        if (!tag.contains("has_domain") && tag.contains("flags1")) {
            // 旧格式：三态规则与几个开关都压在 flags1 / flags2 两组 byte 里
            LegacyFlags legacy = decodeLegacyFlags(tag);
            hasDomain = legacy.hasDomain();
            fallDamage = legacy.fallDamage();
            spawn = legacy.spawn();
            explosion = legacy.explosion();
            sleep = legacy.sleep();
            hasGeometry = legacy.hasGeometry();
            hasSearch = legacy.hasSearch();
            treatAsOutdoors = legacy.treatAsOutdoors();
            shatter = legacy.shatter();
        } else {
            // 新格式：字段在不在由 key 决定
            hasDomain = tag.getBoolean("has_domain");
            fallDamage = getTriState(tag, "fall_damage");
            spawn = getTriState(tag, "spawn");
            explosion = getTriState(tag, "explosion");
            sleep = getTriState(tag, "sleep");
            hasGeometry = tag.getBoolean("has_geometry");
            hasSearch = tag.getBoolean("has_search");
            treatAsOutdoors = tag.getBoolean("treat_as_outdoors");
            shatter = tag.getBoolean("shatter");
        }
        List<PlayerEffect> effects = new ArrayList<>();
        ListTag list = tag.getList("effects", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            ResourceLocation id = nonEmptyId(entry.getString("id"));
            if (id == null) {
                // 数据包删掉了这个效果 / NBT 被改写：跳过而不是整段失败
                continue;
            }
            effects.add(new PlayerEffect(id, entry.getInt("amplifier"), entry.getInt("duration")));
        }
        List<FlavorSummaryRow> extraRows = new ArrayList<>();
        ListTag extraList = tag.getList("extra_rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < extraList.size(); i++) {
            CompoundTag entry = extraList.getCompound(i);
            ResourceLocation id = nonEmptyId(entry.getString("id"));
            if (id == null) {
                continue;
            }
            FlavorFace face;
            try {
                face = FlavorFace.valueOf(entry.getString("face"));
            } catch (IllegalArgumentException e) {
                // 旧端 / 损坏数据：缺 face 时按星核面处理，至少不让整行消失
                face = FlavorFace.STAR;
            }
            Map<String, String> textValues = new LinkedHashMap<>();
            CompoundTag textTag = entry.getCompound("text");
            for (String key : textTag.getAllKeys()) {
                textValues.put(key, textTag.getString(key));
            }
            FlavorTranslatable translatable = null;
            if (entry.contains("translation_key", Tag.TAG_STRING)) {
                List<String> args = new ArrayList<>();
                ListTag argsTag = entry.getList("translation_args", Tag.TAG_STRING);
                for (int j = 0; j < argsTag.size(); j++) {
                    args.add(argsTag.getString(j));
                }
                translatable = new FlavorTranslatable(entry.getString("translation_key"), args);
            }
            extraRows.add(new FlavorSummaryRow(id, face, new FlavorText(textValues),
                    entry.getBoolean("positive"), translatable));
        }
        return new NetFlavorSummary(hasDomain, fallDamage, spawn, explosion, sleep,
                hasGeometry, tag.getDouble("radius"), tag.getDouble("vertical"),
                hasSearch, tag.getDouble("search"),
                treatAsOutdoors, shatter, tag.getInt("dust"),
                tag.getInt("radius_blocks"), tag.getInt("vertical_blocks"),
                tag.getInt("search_blocks"),
                // 旧存档 / 旧同步包没有这个字段：读作 -1（未知，不参与“是否过期”的判定）
                tag.contains("def_rev") ? tag.getInt("def_rev") : -1,
                effects,
                Rates.load(tag),
                // 旧同步包没有附加项段：读成空附加项即可，不报错
                Extras.load(tag),
                // 旧同步包没有下面这几段：一并读成空值（0 / NONE / EMPTY）
                tag.getInt("search_toll"),
                Pulse.load(tag),
                Window.load(tag),
                Attributes.load(tag),
                Gate.load(tag),
                extraRows);
    }

    /**
     * 旧同步包（2026-12-01 之前）的位标志解码结果。
     *
     * @param hasDomain       该星核此刻是否真的有领域
     * @param fallDamage      领域免摔
     * @param spawn           领域抑制刷怪
     * @param explosion       领域防爆
     * @param sleep           领域内随时可睡
     * @param hasGeometry     是否有几何效果
     * @param hasSearch       是否有搜索倍率效果
     * @param treatAsOutdoors 视为露天
     * @param shatter         破坏后粉碎
     */
    private record LegacyFlags(boolean hasDomain, @Nullable Boolean fallDamage,
                               @Nullable Boolean spawn, @Nullable Boolean explosion,
                               @Nullable Boolean sleep, boolean hasGeometry, boolean hasSearch,
                               boolean treatAsOutdoors, boolean shatter) {
    }

    /**
     * 按旧格式的 {@code flags1} / {@code flags2} 位标志解码。
     *
     * <p><b>只读不写</b>：新代码不再产生位标志，这个函数只为读得懂旧同步包。
     * 位含义照抄旧实现（bit0 hasDomain、bit1 存在 / bit2 值 的成对编码等），
     * 改这里之前先确认没有更老的端还在发这种包。</p>
     *
     * <p><b>别当死代码删掉</b>：新代码永远走不到这里，只有老存档 / 老端发来的净结果会命中，
     * 所以它不会在任何手动自测里暴露。兜底在 `tools/selftest/NetworkCheck#legacyFlagsDecoded`：
     * 手写两字节位标志断言三态的 true / false / null 三种读法，位错位会当场报红。</p>
     *
     * @param tag 旧格式的净结果段
     * @return 解码结果
     */
    private static LegacyFlags decodeLegacyFlags(CompoundTag tag) {
        int flags1 = tag.getByte("flags1") & 0xFF;
        int flags2 = tag.getByte("flags2") & 0xFF;
        Boolean fallDamage = (flags1 & 2) != 0 ? (flags1 & 4) != 0 : null;
        Boolean spawn = (flags1 & 8) != 0 ? (flags1 & 16) != 0 : null;
        Boolean explosion = (flags1 & 32) != 0 ? (flags1 & 64) != 0 : null;
        Boolean sleep = (flags2 & 8) != 0 ? (flags2 & 16) != 0 : null;
        return new LegacyFlags((flags1 & 1) != 0, fallDamage, spawn, explosion, sleep,
                (flags2 & 1) != 0, (flags2 & 2) != 0,
                (flags1 & 128) != 0, (flags2 & 4) != 0);
    }

    /**
     * 解析一个资源 ID；空字符串视为“没有”。
     *
     * <p>{@link ResourceLocation#tryParse(String)} 对空字符串**不返回 null**——
     * 它会被解析成 {@code minecraft:}（命名空间取默认值、路径为空）。用空字符串编码
     * “没有”时直接调它，就会在客户端造出一个假效果（悬停框里会出现「minecraft:」）。
     * 所有从同步 NBT 读资源 ID 的地方都走这里。</p>
     *
     * @param raw 原始字符串
     * @return 资源 ID；空或非法时为 {@code null}
     */
    @Nullable
    private static ResourceLocation nonEmptyId(String raw) {
        return raw.isEmpty() ? null : ResourceLocation.tryParse(raw);
    }

    /**
     * 一条领域内玩家状态。
     *
     * @param effect        药水效果 ID
     * @param amplifier     效果强度（0 = I 级）
     * @param durationTicks 刷新时长
     */
    public record PlayerEffect(ResourceLocation effect, int amplifier, int durationTicks) {
    }

    /**
     * 净结果的**玩家数值倍率**：受伤 / 被击退 / 挖掘速度 / 获得经验。
     *
     * <p>与 {@code flavor/DomainExtras}（服务端合并结果）的关系：字段一一对应，但这个 record 只负责
     * 走同步 NBT、给客户端画悬停框，不做执行；服务端真正的合并结果在
     * {@code flavor/DomainRates}。可空的意义与三态规则一致：{@code null} = 没有风味设定，
     * 客户端据此不画这一行；{@code 1.0} 是“设定过但互相抵消”，仍然画。</p>
     *
     * <p>倍率本身不做夹取：服务端在 {@code DomainRates} 构造器里已经夹过，这里只搬运。</p>
     *
     * @param damageTaken 受伤倍率（{@code null} = 不设定）
     * @param knockback   被击退倍率（{@code null} = 不设定）
     * @param mineSpeed   挖掘速度倍率（{@code null} = 不设定）
     * @param expGain     获得经验倍率（{@code null} = 不设定）
     */
    public record Rates(@Nullable Double damageTaken, @Nullable Double knockback,
                        @Nullable Double mineSpeed, @Nullable Double expGain) {

        /** 没有任何倍率。 */
        public static final Rates NONE = new Rates(null, null, null, null);

        /**
         * 判断是否一条倍率都没有设定。
         *
         * @return 四项全为 {@code null} 时返回 {@code true}
         */
        public boolean isEmpty() {
            return damageTaken == null && knockback == null && mineSpeed == null && expGain == null;
        }

        /**
         * 写入同步 NBT：可空倍率**有值才写 key**，「缺 key = 没有风味设定」。
         *
         * <p>不再用 {@code flags4} 位标志（2026-12-01 改）：那一层只是把「key 在不在」
         * 再编码一遍，读的时候还要位运算还原，加一项就得改两处且错了不报错。</p>
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            if (damageTaken != null) {
                tag.putDouble("rate_damage", damageTaken);
            }
            if (knockback != null) {
                tag.putDouble("rate_knockback", knockback);
            }
            if (mineSpeed != null) {
                tag.putDouble("rate_mine", mineSpeed);
            }
            if (expGain != null) {
                tag.putDouble("rate_exp", expGain);
            }
        }

        /**
         * 从同步 NBT 读回倍率（旧包没有这一段时返回 {@link #NONE}）。
         *
         * <p>旧包用 {@code flags4} 标存在性、同时写了同名 key，所以按 key 存在性读与旧包完全等价。</p>
         *
         * @param tag 同步 NBT 里的净结果段；可为 {@code null}
         * @return 倍率；缺失的项读成 {@code null}
         */
        public static Rates load(@Nullable CompoundTag tag) {
            if (tag == null || tag.isEmpty()) {
                return NONE;
            }
            return new Rates(
                    tag.contains("rate_damage") ? tag.getDouble("rate_damage") : null,
                    tag.contains("rate_knockback") ? tag.getDouble("rate_knockback") : null,
                    tag.contains("rate_mine") ? tag.getDouble("rate_mine") : null,
                    tag.contains("rate_exp") ? tag.getDouble("rate_exp") : null);
        }
    }

    /**
     * 净结果的**附加项**：随原语增长的一批“领域附加项”与星核面的传送费用。
     *
     * <p>三态约定与主记录一致：{@code feedFood} / {@code breathAir} 用 {@code -1} 表示
     * “没有任何风味设定”（不是“设为 0”）；列表为空表示不显示对应行。</p>
     *
     * @param allowFlight       领域内允许飞行
     * @param feedFood          领域内每秒设置的饥饿值；{@code -1} = 不干预
     * @param feedSaturation    领域内每秒设置的饱和度；{@code -1} = 不干预
     * @param breathAir         领域内每秒设置的氧气值；{@code -1} = 不干预
     * @param clearedEffects    领域内要清除的药水效果
     * @param blockedMobs       领域内不生成的实体类型
     * @param blockedCategories 领域内不生成的生物类别（原版 {@code MobCategory#getName()}）
     * @param tollHunger        传送消耗的饥饿点数
     * @param tollExperience    传送消耗的经验等级
     * @param tollItems         传送额外消耗的物品（物品 ID → 数量）
     * @param tollEffect        传送后施加的药水效果；{@code null} = 没有
     * @param tollEffectTicks   传送效果时长（tick）
     */
    public record Extras(
            boolean allowFlight,
            int feedFood,
            float feedSaturation,
            int breathAir,
            List<ResourceLocation> clearedEffects,
            List<ResourceLocation> blockedMobs,
            List<String> blockedCategories,
            int tollHunger,
            int tollExperience,
            Map<ResourceLocation, Integer> tollItems,
            @Nullable ResourceLocation tollEffect,
            int tollEffectTicks) {

        /** 没有任何附加项。 */
        public static final Extras EMPTY = new Extras(false, -1, -1.0F, -1,
                List.of(), List.of(), List.of(), 0, 0, Map.of(), null, 0);

        /**
         * 规范化构造：列表 / 映射不可变；物品费用用 {@link LinkedHashMap} 保住插入顺序，
         * 悬停框里多物品时的排列才稳定。
         *
         * @param allowFlight       领域内允许飞行
         * @param feedFood          饥饿值；{@code -1} = 不干预
         * @param feedSaturation    饱和度；{@code -1} = 不干预
         * @param breathAir         氧气值；{@code -1} = 不干预
         * @param clearedEffects    要清除的药水效果
         * @param blockedMobs       不生成的实体类型
         * @param blockedCategories 不生成的生物类别
         * @param tollHunger        消耗饥饿
         * @param tollExperience    消耗经验等级
         * @param tollItems         额外消耗的物品
         */
        public Extras {
            clearedEffects = List.copyOf(clearedEffects);
            blockedMobs = List.copyOf(blockedMobs);
            blockedCategories = List.copyOf(blockedCategories);
            tollItems = Collections.unmodifiableMap(new LinkedHashMap<>(tollItems));
        }

        /**
         * 判断是否一条附加项都没有。
         *
         * @return 全为默认值时返回 {@code true}
         */
        public boolean isEmpty() {
            return !allowFlight && feedFood < 0 && breathAir < 0
                    && clearedEffects.isEmpty() && blockedMobs.isEmpty() && blockedCategories.isEmpty()
                    && tollHunger <= 0 && tollExperience <= 0 && tollItems.isEmpty() && tollEffect == null;
        }

        /**
         * 写入同步 NBT：每项**有值才写 key**，「缺 key = 没有这一项」。
         *
         * <p>不再用 {@code flags3} 位标志（2026-12-01 改）：那组位与各 key 的写入条件
         * 本来就是一回事，重复编码只会让加字段时多一处要同步修改。</p>
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            tag.putBoolean("flight", allowFlight);
            if (feedFood >= 0) {
                tag.putInt("feed_food", feedFood);
                tag.putFloat("feed_sat", feedSaturation);
            }
            if (breathAir >= 0) {
                tag.putInt("air", breathAir);
            }
            if (!clearedEffects.isEmpty()) {
                tag.put("cleared", idList(clearedEffects));
            }
            if (!blockedMobs.isEmpty()) {
                tag.put("blocked_mobs", idList(blockedMobs));
            }
            if (!blockedCategories.isEmpty()) {
                ListTag categories = new ListTag();
                for (String category : blockedCategories) {
                    categories.add(StringTag.valueOf(category));
                }
                tag.put("blocked_cats", categories);
            }
            if (tollHunger > 0 || tollExperience > 0 || !tollItems.isEmpty()) {
                tag.putInt("toll_hunger", tollHunger);
                tag.putInt("toll_exp", tollExperience);
                ListTag items = new ListTag();
                for (Map.Entry<ResourceLocation, Integer> entry : tollItems.entrySet()) {
                    CompoundTag item = new CompoundTag();
                    item.putString("id", entry.getKey().toString());
                    item.putInt("count", entry.getValue());
                    items.add(item);
                }
                tag.put("toll_items", items);
            }
            // 传送效果代价：有值才写（与三态约定一致：缺 key = 没有）
            if (tollEffect != null) {
                tag.putString("toll_effect", tollEffect.toString());
                tag.putInt("toll_effect_ticks", tollEffectTicks);
            }
        }

        /**
         * 从同步 NBT 读回附加项（旧包没有这一段时返回 {@link #EMPTY}）。
         *
         * <p><b>「允许飞行」有一处旧格式兜底</b>：旧包把它只编码在 {@code flags3} 的 bit0 里、
         * 没有独立 key，所以缺 {@code flight} 时回退读一次旧位。其余各项旧包都写了同名 key，
         * 按 key 存在性读与旧包等价。</p>
         *
         * @param tag 同步 NBT 里的净结果段；可为 {@code null}
         * @return 附加项；缺失或损坏的部分按空值处理
         */
        public static Extras load(@Nullable CompoundTag tag) {
            if (tag == null || tag.isEmpty()) {
                return EMPTY;
            }
            boolean allowFlight = tag.contains("flight")
                    ? tag.getBoolean("flight")
                    : (tag.getByte("flags3") & 1) != 0;
            int feedFood = tag.contains("feed_food") ? tag.getInt("feed_food") : -1;
            float feedSaturation = tag.contains("feed_food") ? tag.getFloat("feed_sat") : -1.0F;
            int breathAir = tag.contains("air") ? tag.getInt("air") : -1;
            List<ResourceLocation> cleared = readIds(tag, "cleared");
            List<ResourceLocation> blockedMobs = readIds(tag, "blocked_mobs");
            List<String> blockedCategories = readStrings(tag, "blocked_cats");
            int tollHunger = tag.getInt("toll_hunger");
            int tollExperience = tag.getInt("toll_exp");
            Map<ResourceLocation, Integer> tollItems = readTollItems(tag);
            ResourceLocation tollEffect = nonEmptyId(tag.getString("toll_effect"));
            int tollEffectTicks = tollEffect == null ? 0 : tag.getInt("toll_effect_ticks");
            return new Extras(allowFlight, feedFood, feedSaturation, breathAir,
                    cleared, blockedMobs, blockedCategories, tollHunger, tollExperience, tollItems,
                    tollEffect, tollEffectTicks);
        }

        /**
         * 把一组资源 ID 写成字符串列表。
         *
         * @param ids 资源 ID
         * @return NBT 列表
         */
        private static ListTag idList(List<ResourceLocation> ids) {
            ListTag list = new ListTag();
            for (ResourceLocation id : ids) {
                list.add(StringTag.valueOf(id.toString()));
            }
            return list;
        }

        /**
         * 读一组资源 ID。
         *
         * @param tag 同步 NBT
         * @param key 字段名
         * @return 解析成功的 ID；非法项跳过
         */
        private static List<ResourceLocation> readIds(CompoundTag tag, String key) {
            ListTag list = tag.getList(key, Tag.TAG_STRING);
            List<ResourceLocation> ids = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                ResourceLocation id = nonEmptyId(list.getString(i));
                if (id != null) {
                    ids.add(id);
                }
            }
            return ids;
        }

        /**
         * 读一组普通字符串。
         *
         * @param tag 同步 NBT
         * @param key 字段名
         * @return 字符串列表
         */
        private static List<String> readStrings(CompoundTag tag, String key) {
            ListTag list = tag.getList(key, Tag.TAG_STRING);
            List<String> values = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                values.add(list.getString(i));
            }
            return values;
        }

        /**
         * 读传送费用里的物品清单。
         *
         * @param tag 同步 NBT
         * @return 物品 ID → 数量（保持写入顺序）
         */
        private static Map<ResourceLocation, Integer> readTollItems(CompoundTag tag) {
            ListTag list = tag.getList("toll_items", Tag.TAG_COMPOUND);
            Map<ResourceLocation, Integer> items = new LinkedHashMap<>();
            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                ResourceLocation id = nonEmptyId(entry.getString("id"));
                if (id == null) {
                    continue;
                }
                items.merge(id, Math.max(1, entry.getInt("count")), Integer::sum);
            }
            return items;
        }
    }

    /**
     * 净结果的**每秒节拍**：回血 / 流血 / 修复 / 磨损 / 扣经验 / 饥饿消耗度。
     *
     * <p>六个值都是「每轮（20 tick）的点数」，0 表示没有这一项——与 {@link Extras} 用
     * {@code -1} 表示“不干预”不同，这里 0 就是自然的“没有”，不必额外约定。</p>
     *
     * @param heal            每轮回血点
     * @param bleed           每轮掉血点
     * @param repair          每轮修复耐久点
     * @param armorWear       每轮磨损护甲点
     * @param drainExperience 每轮扣经验点
     * @param starve          每轮饥饿消耗度
     */
    public record Pulse(int heal, int bleed, int repair, int armorWear,
                        int drainExperience, float starve) {

        /** 没有任何节拍。 */
        public static final Pulse NONE = new Pulse(0, 0, 0, 0, 0, 0.0F);

        /**
         * 判断是否一项都没有。
         *
         * @return 全为 0 时返回 {@code true}
         */
        public boolean isEmpty() {
            return heal <= 0 && bleed <= 0 && repair <= 0 && armorWear <= 0
                    && drainExperience <= 0 && starve <= 0.0F;
        }

        /**
         * 写入同步 NBT。
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            tag.putInt("pulse_heal", heal);
            tag.putInt("pulse_bleed", bleed);
            tag.putInt("pulse_repair", repair);
            tag.putInt("pulse_wear", armorWear);
            tag.putInt("pulse_xp", drainExperience);
            tag.putFloat("pulse_starve", starve);
        }

        /**
         * 从同步 NBT 读回。
         *
         * @param tag 同步 NBT
         * @return 节拍；旧包没有这些字段时返回 {@link #NONE}
         */
        public static Pulse load(CompoundTag tag) {
            return new Pulse(tag.getInt("pulse_heal"), tag.getInt("pulse_bleed"),
                    tag.getInt("pulse_repair"), tag.getInt("pulse_wear"),
                    tag.getInt("pulse_xp"), tag.getFloat("pulse_starve"));
        }
    }

    /**
     * 净结果的**单次伤害窗口**：上限与下限（0 = 不设）。
     *
     * @param cap   单次伤害上限
     * @param floor 单次伤害下限
     */
    public record Window(int cap, int floor) {

        /** 没有任何窗口。 */
        public static final Window NONE = new Window(0, 0);

        /**
         * 判断是否两头都没设。
         *
         * @return 都为 0 时返回 {@code true}
         */
        public boolean isEmpty() {
            return cap <= 0 && floor <= 0;
        }

        /**
         * 写入同步 NBT。
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            tag.putInt("window_cap", cap);
            tag.putInt("window_floor", floor);
        }

        /**
         * 从同步 NBT 读回。
         *
         * @param tag 同步 NBT
         * @return 窗口；缺失时返回 {@link #NONE}
         */
        public static Window load(CompoundTag tag) {
            return new Window(tag.getInt("window_cap"), tag.getInt("window_floor"));
        }
    }

    /**
     * 净结果的**玩家属性加成**：移动速度 / 附赠护甲 / 幸运。
     *
     * @param speed 移动速度倍率（1.0 = 不变）
     * @param armor 附赠护甲（0 = 不变）
     * @param luck  幸运加成（0 = 不变）
     */
    public record Attributes(double speed, int armor, int luck) {

        /** 没有任何属性加成。 */
        public static final Attributes NONE = new Attributes(1.0D, 0, 0);

        /**
         * 判断是否三项都没设。
         *
         * @return 都是默认值时返回 {@code true}
         */
        public boolean isEmpty() {
            return speed == 1.0D && armor == 0 && luck == 0;
        }

        /**
         * 写入同步 NBT。
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            tag.putDouble("attr_speed", speed);
            tag.putInt("attr_armor", armor);
            tag.putInt("attr_luck", luck);
        }

        /**
         * 从同步 NBT 读回。
         *
         * @param tag 同步 NBT
         * @return 属性；缺失时返回 {@link #NONE}
         */
        public static Attributes load(CompoundTag tag) {
            double speed = tag.contains("attr_speed") ? tag.getDouble("attr_speed") : 1.0D;
            return new Attributes(speed, tag.getInt("attr_armor"), tag.getInt("attr_luck"));
        }
    }

    /**
     * 净结果的**进出领域代价**。
     *
     * <p>进入收费的三项分别显示；离开惩罚是**列表**（领域重叠时多条都生效），每条显示
     * 效果名与时长。物品 ID 用字符串存，旧包没有这些字段时自然读成 0 / 空。</p>
     *
     * @param entryHunger      进入消耗饥饿点
     * @param entryExperience  进入消耗经验等级
     * @param entryItem        进入消耗物品；{@code null} = 无
     * @param entryCount       进入消耗物品数量
     * @param entryEffect      进入施加的效果；{@code null} = 无
     * @param entryEffectTicks 进入效果时长（tick）
     * @param leaveEffects     离开施加的效果（同效果已合并成最长时长）
     * @param leaveExperience  离开扣经验等级
     */
    public record Gate(int entryHunger, int entryExperience,
                       @Nullable ResourceLocation entryItem, int entryCount,
                       @Nullable ResourceLocation entryEffect, int entryEffectTicks,
                       List<LeaveEffect> leaveEffects, int leaveExperience) {

        /**
         * 一条离开惩罚（与服务端 {@code DomainGate.LeaveEffect} 同形，这里只负责显示）。
         *
         * @param effect        药水效果 ID
         * @param durationTicks 时长（tick）
         */
        public record LeaveEffect(ResourceLocation effect, int durationTicks) {
        }

        /** 没有任何进出代价。 */
        public static final Gate EMPTY = new Gate(0, 0, null, 0, null, 0, List.of(), 0);

        /**
         * 规范化构造：列表不可变。
         *
         * @param entryHunger     进入消耗饥饿点
         * @param entryExperience 进入消耗经验等级
         * @param entryItem       进入消耗物品
         * @param entryCount      进入消耗物品数量
         * @param entryEffect     进入施加的效果
         * @param entryEffectTicks 进入效果时长
         * @param leaveEffects    离开施加的效果
         * @param leaveExperience 离开扣经验等级
         */
        public Gate {
            leaveEffects = leaveEffects == null ? List.of() : List.copyOf(leaveEffects);
        }

        /**
         * 判断是否一项都没有。
         *
         * @return 都是默认值时返回 {@code true}
         */
        public boolean isEmpty() {
            return entryHunger <= 0 && entryExperience <= 0 && entryItem == null
                    && entryEffect == null
                    && leaveEffects.isEmpty() && leaveExperience <= 0;
        }

        /**
         * 写入同步 NBT。
         *
         * <p>**列表是主格式**；同时写一份旧的单值字段（取列表首项），让只认旧字段的
         * 读取方至少还能显示一条，不会整段消失。</p>
         *
         * @param tag 目标 NBT
         */
        public void save(CompoundTag tag) {
            tag.putInt("gate_entry_hunger", entryHunger);
            tag.putInt("gate_entry_xp", entryExperience);
            tag.putString("gate_entry_item", entryItem == null ? "" : entryItem.toString());
            tag.putInt("gate_entry_count", entryCount);
            tag.putString("gate_entry_effect", entryEffect == null ? "" : entryEffect.toString());
            tag.putInt("gate_entry_effect_ticks", entryEffect == null ? 0 : entryEffectTicks);
            ListTag effects = new ListTag();
            for (LeaveEffect effect : leaveEffects) {
                CompoundTag entry = new CompoundTag();
                entry.putString("id", effect.effect().toString());
                entry.putInt("ticks", effect.durationTicks());
                effects.add(entry);
            }
            tag.put("gate_leave_effects", effects);
            LeaveEffect first = leaveEffects.isEmpty() ? null : leaveEffects.get(0);
            tag.putString("gate_leave_effect", first == null ? "" : first.effect().toString());
            tag.putInt("gate_leave_ticks", first == null ? 0 : first.durationTicks());
            tag.putInt("gate_leave_xp", leaveExperience);
        }

        /**
         * 从同步 NBT 读回。
         *
         * @param tag 同步 NBT
         * @return 代价；缺失时返回 {@link #EMPTY}
         */
        public static Gate load(CompoundTag tag) {
            ResourceLocation item = nonEmptyId(tag.getString("gate_entry_item"));
            List<LeaveEffect> effects = new ArrayList<>();
            if (tag.contains("gate_leave_effects")) {
                // 新格式：列表就是真相——空列表表示“没有离开效果”，不能再回退到旧字段
                ListTag list = tag.getList("gate_leave_effects", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag entry = list.getCompound(i);
                    ResourceLocation id = nonEmptyId(entry.getString("id"));
                    if (id == null) {
                        continue;
                    }
                    effects.add(new LeaveEffect(id, entry.getInt("ticks")));
                }
            } else {
                // 旧同步包没有列表字段：回退到单值字段（空字符串 = 没有效果）
                ResourceLocation legacy = nonEmptyId(tag.getString("gate_leave_effect"));
                if (legacy != null) {
                    effects.add(new LeaveEffect(legacy, tag.getInt("gate_leave_ticks")));
                }
            }
            return new Gate(tag.getInt("gate_entry_hunger"), tag.getInt("gate_entry_xp"),
                    item, tag.getInt("gate_entry_count"),
                    nonEmptyId(tag.getString("gate_entry_effect")),
                    tag.getInt("gate_entry_effect_ticks"),
                    effects, tag.getInt("gate_leave_xp"));
        }
    }
}
