package com.glasstarnight.starwardhearth.star;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 星引稳定度的修复材料表（容器为“可修复材料 + 单次修复量”）。
 *
 * <p>只有一个存放配置的结构，解析在配置加载时整份替换；运行期匹配是只读扫描，右键修复
 * 是低频操作，不需要热路径优化。物品 / 标签都支持：标签写法以 {@code #} 开头。</p>
 *
 * <p><b>为什么规则表是静态字段</b>：服务端执行直接读本端配置解析出的表；静态表在配置
 * reload 时整体替换，不会留下旧的匹配项。客户端的修复预测不保证与本端配置一致（联机服
 * 以服务器为准），所以另用 {@link #matchAmount(ItemStack, List)} 匹配星核方块实体同步
 * 下来的服务端表，只有旧服务端没有同步表时才退回本端静态表。</p>
 */
public final class StabilityRepairRules {

    /** 警告日志（配置里的非法条目需要留痕，但只影响这一行）。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 解析后的修复规则（按配置顺序，第一条匹配即采用）；配置加载时整份替换。 */
    private static List<Rule> rules = List.of();

    /**
     * 规则表修订号：每次 {@link #replace(List)} 自增。
     *
     * <p>服务端用来判断“本次配置改完后的规则有没有校验过”，只在修订号变化时打一次
     * 未注册物品 / 空标签警告，避免每秒扫描都刷日志。</p>
     */
    private static long rulesRevision;

    /** 工具类，禁止实例化。 */
    private StabilityRepairRules() {
    }

    /**
     * 一条修复规则。
     *
     * @param tag    是否为实体物品标签（{@code #} 开头）
     * @param id     物品或标签 ID
     * @param amount 单次右键的稳定值修复量
     */
    public record Rule(boolean tag, ResourceLocation id, double amount) {
    }

    /**
     * 用配置条目整份替换修复表。
     *
     * @param entries 每条形如 {@code 物品ID=修复量} 或 {@code #标签ID=修复量}
     */
    public static void replace(List<? extends String> entries) {
        rules = parseAll(entries, true);
        rulesRevision++;
    }

    /**
     * 解析整份配置条目并记录非法行（配置加载入口用）。
     *
     * @param entries 配置条目
     * @return 按原顺序的不可变规则表；非法行跳过
     */
    public static List<Rule> parseAll(List<? extends String> entries) {
        return parseAll(entries, true);
    }

    /**
     * 解析整份配置条目。
     *
     * <p>客户端解析服务端随星核同步下来的表时传 {@code logInvalid = false}：非法条目
     * 在服务端加载配置时已经记过警告，客户端每次收到方块更新再记一遍只会刷屏。</p>
     *
     * @param entries    配置条目
     * @param logInvalid 非法行是否记日志
     * @return 按原顺序的不可变规则表；非法行跳过
     */
    public static List<Rule> parseAll(List<? extends String> entries, boolean logInvalid) {
        List<Rule> parsed = new ArrayList<>();
        if (entries != null) {
            for (String entry : entries) {
                Rule rule = parse(entry, logInvalid);
                if (rule != null) {
                    parsed.add(rule);
                }
            }
        }
        return List.copyOf(parsed);
    }

    /**
     * 当前规则表的修订号。
     *
     * @return 每次整份替换自增的修订号
     */
    public static long revision() {
        return rulesRevision;
    }

    /**
     * 解析一条修复配置。
     *
     * <p>宽松解析：格式错误只跳过这一行并记日志，不让整份配置失效。没写 {@code =} 时默认
     * 修复量为 1，方便只写物品 ID。</p>
     *
     * @param entry 原始条目
     * @return 解析后的规则；非法时返回 {@code null}
     */
    @Nullable
    public static Rule parse(@Nullable String entry) {
        return parse(entry, true);
    }

    /**
     * 解析一条配置，并允许调用方关闭非法行的日志。
     *
     * @param entry      原始条目
     * @param logInvalid 非法行是否记警告
     * @return 解析后的规则；非法时返回 {@code null}
     */
    @Nullable
    private static Rule parse(@Nullable String entry, boolean logInvalid) {
        if (entry == null) {
            return null;
        }
        String text = entry.trim();
        if (text.isEmpty()) {
            return null;
        }
        String idText = text;
        String amountText = null;
        int equal = text.lastIndexOf('=');
        if (equal >= 0) {
            idText = text.substring(0, equal).trim();
            amountText = text.substring(equal + 1).trim();
        }
        boolean tag = idText.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(tag ? idText.substring(1).trim() : idText);
        double amount = 1.0D;
        if (amountText != null) {
            try {
                amount = Double.parseDouble(amountText);
            } catch (NumberFormatException exception) {
                if (logInvalid) {
                    LOGGER.warn("[StarwardHearth] 星引稳定度修复材料「{}」的修复量不是数字，已忽略", entry);
                }
                return null;
            }
        }
        // NaN 与 Infinity 都不是可用的修复量：前者比较恒为 false，后者会让材料一次补到上限，
        // 都应该当作坏配置跳过，而不是悄悄生效。
        if (id == null || !(amount > 0.0D) || !Double.isFinite(amount)) {
            if (logInvalid) {
                LOGGER.warn("[StarwardHearth] 星引稳定度修复材料「{}」格式非法，已忽略", entry);
            }
            return null;
        }
        return new Rule(tag, id, amount);
    }

    /**
     * 查询一件物品命中哪条修复规则（按配置顺序取第一条匹配）。
     *
     * @param stack 玩家主手物品
     * @return 单次修复量；不匹配 / 物品为空时返回 0
     */
    public static double matchAmount(ItemStack stack) {
        return matchAmount(stack, rules);
    }

    /**
     * 按给定规则表匹配一件物品。
     *
     * <p>客户端预测使用服务端随星核方块实体同步下来的表调用这里，这样联机服上两端
     * 本地配置不一致时也不会做出与服务端不同的交互判断。</p>
     *
     * @param stack    玩家主手物品
     * @param ruleList 解析后的规则表（按顺序第一条命中）
     * @return 单次修复量；不匹配 / 物品为空时返回 0
     */
    public static double matchAmount(ItemStack stack, List<Rule> ruleList) {
        if (stack.isEmpty()) {
            return 0.0D;
        }
        if (ruleList == null) {
            return 0.0D;
        }
        for (Rule rule : ruleList) {
            if (rule.tag()) {
                if (stack.is(TagKey.create(Registries.ITEM, rule.id()))) {
                    return rule.amount();
                }
            } else {
                Item item = ForgeRegistries.ITEMS.getValue(rule.id());
                if (item != null && stack.is(item)) {
                    return rule.amount();
                }
            }
        }
        return 0.0D;
    }

    /**
     * 校验当前规则表引用的物品 / 标签是否真的存在，并记警告。
     *
     * <p>配置解析是宽松的：写错的 ID 不会在解析时报错，运行时只是永远匹配不上。校验放在服务器首次扫描 / 配置变化后
     * 执行，此时物品与物品标签已随数据包加载完毕，能把“永远不会命中的条目”一次性告诉服主，
     * 而不是让玩家拿着材料右键却毫无反应。</p>
     */
    public static void validate() {
        for (Rule rule : rules) {
            if (rule.tag()) {
                var tagManager = ForgeRegistries.ITEMS.tags();
                if (tagManager == null) {
                    return;
                }
                var tag = tagManager.getTag(TagKey.create(Registries.ITEM, rule.id()));
                boolean empty = tag == null;
                if (!empty) {
                    empty = true;
                    for (Item ignored : tag) {
                        empty = false;
                        break;
                    }
                }
                if (empty) {
                    LOGGER.warn("[StarwardHearth] 星引稳定度修复材料标签 #{} 当前为空或不存在，该条不会命中",
                            rule.id());
                }
            } else if (ForgeRegistries.ITEMS.getValue(rule.id()) == null) {
                LOGGER.warn("[StarwardHearth] 星引稳定度修复材料物品 {} 未注册，该条不会命中", rule.id());
            }
        }
    }
}
