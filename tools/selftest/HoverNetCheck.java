import com.glasstarnight.starwardhearth.client.StarCoreHoverContent;
import com.glasstarnight.starwardhearth.client.StarCoreHoverNet;
import com.glasstarnight.starwardhearth.network.NetFlavorSummary;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.List;

/**
 * 悬停框净结果展示表的纯逻辑断言：段落过滤、字段顺序、颜色、倍率中性标记。
 *
 * <p>{@code StarCoreHoverNet.netRows} 只吃 {@link NetFlavorSummary}，不依赖世界与方块实体；
 * 需要注册表查名字的字段（药水效果 / 物品 / 生物）不在这里造数据，避免触发注册表初始化。
 * 这些断言锁的是「加了字段要加表项」「没有领域时领域段不画」与展示口径，防止静默漏画。</p>
 */
final class HoverNetCheck {

    private static final int POSITIVE = 0xFF55FF55;
    private static final int NEGATIVE = 0xFFFF5555;
    private static final int MUTED = 0xFFAAAAAA;

    private HoverNetCheck() {
    }

    static void run() {
        emptyAndSectionFilter();
        ruleAndMultiplierRows();
        rateAndPulseAndDomainExtras();
    }

    private static void emptyAndSectionFilter() {
        Check.eq("EMPTY 净结果不产生任何行", StarCoreHoverNet.netRows(NetFlavorSummary.EMPTY).size(), 0);

        // 没有领域时领域段整段跳过，但星核面照常画
        NetFlavorSummary noDomain = summary(false, true, false, 1.0D, 1.0D,
                true, 2.0D, false, false, 0,
                NetFlavorSummary.Rates.NONE, NetFlavorSummary.Extras.EMPTY, 0,
                NetFlavorSummary.Pulse.NONE, NetFlavorSummary.Window.NONE,
                NetFlavorSummary.Attributes.NONE, NetFlavorSummary.Gate.EMPTY);
        List<StarCoreHoverContent.Row> rows = StarCoreHoverNet.netRows(noDomain);
        Check.eq("无领域时只画星核面", rows.size(), 1);
        if (rows.size() == 1) {
            Check.eq("星核面搜索行 key", key(rows.get(0).text()), "hud.starwardhearth.net.search.absolute");
            Check.eq("星核面搜索行颜色", rows.get(0).color(), POSITIVE);
        }
    }

    private static void ruleAndMultiplierRows() {
        NetFlavorSummary fallOn = summary(true, true, false, 1.0D, 1.0D,
                false, 1.0D, false, false, 0,
                NetFlavorSummary.Rates.NONE, NetFlavorSummary.Extras.EMPTY, 0,
                NetFlavorSummary.Pulse.NONE, NetFlavorSummary.Window.NONE,
                NetFlavorSummary.Attributes.NONE, NetFlavorSummary.Gate.EMPTY);
        List<StarCoreHoverContent.Row> on = StarCoreHoverNet.netRows(fallOn);
        Check.eq("三态 true 画一行", on.size(), 1);
        if (on.size() == 1) {
            Check.eq("三态 true 的 key", key(on.get(0).text()), "hud.starwardhearth.net.fall.on");
            Check.eq("三态 true 绿色", on.get(0).color(), POSITIVE);
        }

        NetFlavorSummary fallOff = summary(true, false, false, 1.0D, 1.0D,
                false, 1.0D, false, false, 0,
                NetFlavorSummary.Rates.NONE, NetFlavorSummary.Extras.EMPTY, 0,
                NetFlavorSummary.Pulse.NONE, NetFlavorSummary.Window.NONE,
                NetFlavorSummary.Attributes.NONE, NetFlavorSummary.Gate.EMPTY);
        List<StarCoreHoverContent.Row> off = StarCoreHoverNet.netRows(fallOff);
        Check.eq("三态 false 画一行", off.size(), 1);
        if (off.size() == 1) {
            Check.eq("三态 false 的 key", key(off.get(0).text()), "hud.starwardhearth.net.fall.off");
            Check.eq("三态 false 红色", off.get(0).color(), NEGATIVE);
        }

        // 几何倍率恰为 1.0 也要画，并追加「互相抵消」兄弟片段、用灰字
        NetFlavorSummary neutral = summary(true, null, true, 1.0D, 1.0D,
                false, 1.0D, false, false, 0,
                NetFlavorSummary.Rates.NONE, NetFlavorSummary.Extras.EMPTY, 0,
                NetFlavorSummary.Pulse.NONE, NetFlavorSummary.Window.NONE,
                NetFlavorSummary.Attributes.NONE, NetFlavorSummary.Gate.EMPTY);
        List<StarCoreHoverContent.Row> geo = StarCoreHoverNet.netRows(neutral);
        Check.eq("几何两行（水平 + 垂直）", geo.size(), 2);
        if (geo.size() == 2) {
            Check.eq("几何水平 key", key(geo.get(0).text()), "hud.starwardhearth.net.radius.absolute");
            Check.eq("几何水平中性灰", geo.get(0).color(), MUTED);
            Check.eq("几何水平追加互相抵消",
                    key(geo.get(0).text().getSiblings().get(0)),
                    "hud.starwardhearth.net.neutral");
            Check.eq("几何垂直 key", key(geo.get(1).text()), "hud.starwardhearth.net.vertical.absolute");
            Check.eq("几何垂直中性灰", geo.get(1).color(), MUTED);
        }
    }

    private static void rateAndPulseAndDomainExtras() {
        // 受伤是 <1 才好、挖掘是 >1 才好：同为 0.5 颜色必须相反
        NetFlavorSummary rates = summary(true, null, false, 1.0D, 1.0D,
                false, 1.0D, false, false, 0,
                new NetFlavorSummary.Rates(0.5D, null, 0.5D, null),
                NetFlavorSummary.Extras.EMPTY, 0,
                NetFlavorSummary.Pulse.NONE, NetFlavorSummary.Window.NONE,
                NetFlavorSummary.Attributes.NONE, NetFlavorSummary.Gate.EMPTY);
        List<StarCoreHoverContent.Row> rateRows = StarCoreHoverNet.netRows(rates);
        Check.eq("两条倍率各一行", rateRows.size(), 2);
        if (rateRows.size() == 2) {
            Check.eq("受伤 0.5 变绿", rateRows.get(0).color(), POSITIVE);
            Check.eq("挖掘 0.5 变红", rateRows.get(1).color(), NEGATIVE);
            Check.eq("挖掘 key", key(rateRows.get(1).text()), "hud.starwardhearth.net.mine_speed");
        }

        NetFlavorSummary.Extras extras = new NetFlavorSummary.Extras(false, 6, 2.5F, 100,
                List.of(), List.of(), List.of(), 3, 7, java.util.Map.of(), null, 0);
        NetFlavorSummary combined = summary(true, null, false, 1.0D, 1.0D,
                false, 1.0D, false, false, 0,
                NetFlavorSummary.Rates.NONE, extras, 7,
                new NetFlavorSummary.Pulse(1, 2, 0, 0, 0, 0.5F),
                new NetFlavorSummary.Window(10, 2),
                new NetFlavorSummary.Attributes(1.25D, 2, -1),
                new NetFlavorSummary.Gate(1, 2, null, 0, null, 0, List.of(), 3));
        List<StarCoreHoverContent.Row> rows = StarCoreHoverNet.netRows(combined);
        List<String> expectedKeys = List.of(
                "hud.starwardhearth.net.feed",
                "hud.starwardhearth.net.breath",
                "hud.starwardhearth.net.pulse_heal",
                "hud.starwardhearth.net.pulse_bleed",
                "hud.starwardhearth.net.pulse_starve",
                "hud.starwardhearth.net.damage_cap",
                "hud.starwardhearth.net.damage_floor",
                "hud.starwardhearth.net.speed",
                "hud.starwardhearth.net.armor",
                "hud.starwardhearth.net.luck",
                "hud.starwardhearth.net.entry_hunger",
                "hud.starwardhearth.net.entry_experience",
                "hud.starwardhearth.net.leave_experience",
                "hud.starwardhearth.net.search_toll",
                "hud.starwardhearth.net.toll_hunger",
                "hud.starwardhearth.net.toll_experience");
        Check.eq("组合净结果行数", rows.size(), expectedKeys.size());
        boolean sameOrder = rows.size() == expectedKeys.size();
        for (int i = 0; sameOrder && i < rows.size(); i++) {
            if (!expectedKeys.get(i).equals(key(rows.get(i).text()))) {
                sameOrder = false;
            }
        }
        Check.isTrue("组合净结果按 NET_ENTRIES 表顺序输出", sameOrder);
        if (!rows.isEmpty()) {
            Check.eq("feed 颜色", rows.get(0).color(), POSITIVE);
            Check.eq("search_toll 颜色", rows.get(13).color(), NEGATIVE);
            Check.eq("search_toll key 与上表一致", key(rows.get(13).text()),
                    "hud.starwardhearth.net.search_toll");
        }
    }

    /** 构造一份最小净结果；未传的字段取空值。 */
    private static NetFlavorSummary summary(boolean hasDomain, Boolean fallDamage, boolean hasGeometry,
                                            double radius, double vertical, boolean hasSearch,
                                            double search, boolean treatAsOutdoors, boolean shatter,
                                            int shatterDust, NetFlavorSummary.Rates rates,
                                            NetFlavorSummary.Extras extras, int searchToll,
                                            NetFlavorSummary.Pulse pulse, NetFlavorSummary.Window window,
                                            NetFlavorSummary.Attributes attributes,
                                            NetFlavorSummary.Gate gate) {
        return new NetFlavorSummary(hasDomain, fallDamage, null, null, null,
                hasGeometry, radius, vertical, hasSearch, search,
                treatAsOutdoors, shatter, shatterDust, 111, 24, 500, 1,
                List.of(), rates, extras, searchToll, pulse, window, attributes, gate, List.of());
    }

    /** 取顶层翻译组件的 key；断言里的行都是可翻译行。 */
    private static String key(Component component) {
        return ((TranslatableContents) component.getContents()).getKey();
    }
}
