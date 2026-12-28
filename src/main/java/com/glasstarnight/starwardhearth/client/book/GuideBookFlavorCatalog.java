package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.client.ClientFlavorDefinitions;
import com.glasstarnight.starwardhearth.client.ClientGuideRules;
import com.glasstarnight.starwardhearth.flavor.FlavorIngredient;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import com.glasstarnight.starwardhearth.network.FlavorDefinitionsMessage;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 「风味图鉴」章：**由服务端下发的风味定义自动生成**，不写进任何内容文件。
 *
 * <p><b>为什么必须自动生成</b>：风味是数据包（{@code data/<命名空间>/flavors/*.json}）定义的，
 * 整合包可以随时加一种 / 删一种 / 改倍率。手写一份"本服有哪几种风味"的清单，
 * 一定会变成假话——这与项目既有的约定一致（结构不写死格数、以金色线框为准）。
 * 所以这里只把**服务端此刻真正加载的风味**原样列出来：名字、图标、最高等级、材料、效果行，
 * 全部来自 {@link ClientFlavorDefinitions}（登录 / {@code /reload} 后下发）。</p>
 *
 * <p><b>与「物品图鉴」的分工</b>：那一章扫注册表回答"这是什么东西、怎么来"；
 * 这一章扫风味定义回答"这服有什么可贴、贴了会怎样"。两者都不写正文文件，
 * 机制讲解仍留在教程正文的「风味星核」一章里。</p>
 *
 * <p><b>空态</b>：服务端没加载任何风味、或风味玩法总开关关着时，本类**不追加章**
 * （书里不会多出一个只有空提示的章节）；章节本身的存在与否由内容文件决定不了，
 * 因为它取决于服务器此刻的数据包。</p>
 */
public final class GuideBookFlavorCatalog {

    /** 图鉴章的稳定 id。 */
    private static final String CHAPTER_ID = "flavor_catalog";

    /** 图鉴章的图标：风味结晶，一眼能认出"这是风味相关"。 */
    private static final String CHAPTER_ICON = "flavor_crystal";

    /** 章标题的翻译键（界面文案走 book domain，符合 LangSpec）。 */
    private static final String TITLE_KEY = "book.starwardhearth.ui.flavor_catalog";

    /** 概览节：这一章是什么、怎么用。 */
    private static final String INTRO_KEY = "book.starwardhearth.ui.flavor_catalog_intro";

    /** 概览节：单颗星核的风味种类上限（带一个整数参数）。 */
    private static final String KINDS_KEY = "book.starwardhearth.ui.flavor_kinds_limit";

    /** 概览节：风味操作仅限拥有者时的说明。 */
    private static final String OWNER_KEY = "book.starwardhearth.ui.flavor_owner_only";

    /** 参数表左列：最高等级。 */
    private static final String LEVEL_LABEL_KEY = "book.starwardhearth.ui.flavor_level_label";

    /** 参数表右列：最高 N 级（带一个整数参数）。 */
    private static final String LEVEL_VALUE_KEY = "book.starwardhearth.ui.flavor_level_value";

    /** 参数表左列：材料。 */
    private static final String MATERIALS_KEY = "book.starwardhearth.ui.flavor_materials";

    /** 效果段的小标题。 */
    private static final String EFFECTS_KEY = "book.starwardhearth.ui.flavor_effects";

    /** 效果行末尾的「不随等级」标注（与物品 tooltip 同一句话，但按 LangSpec 走 book domain）。 */
    private static final String FIXED_LEVEL_KEY = "book.starwardhearth.ui.flavor_fixed_level";

    /** 风味带标签材料时的说明。 */
    private static final String TAG_NOTE_KEY = "book.starwardhearth.ui.flavor_tag_note";

    /** 工具类，禁止实例化。 */
    private GuideBookFlavorCatalog() {
    }

    /**
     * 把自动风味图鉴章追加到书末。
     *
     * <p>每次都现算而不是缓存：风味定义随数据包变化，{@code /reload} 之后重新打开书
     * 就应该看到新结果。开销是一次风味列表遍历，打开书时只跑一次，可忽略。</p>
     *
     * @param book     已加载的教程内容（可为空书）
     * @param language 当前语言
     * @return 追加了风味图鉴章的新书；没有可用风味时原样返回
     */
    public static GuideBookContent.Book withFlavorCatalog(GuideBookContent.Book book, String language) {
        Map<ResourceLocation, FlavorDefinitionsMessage.Display> flavors = ClientFlavorDefinitions.all();
        // 没收到定义 / 服务端没加载风味 / 风味玩法被关掉：不追加，避免"空章"
        if (flavors.isEmpty() || !ClientFlavorDefinitions.serverEnabled()
                || !ClientGuideRules.flavorEnabled()) {
            return book;
        }
        List<GuideBookContent.Chapter> chapters = new ArrayList<>(book.chapters());
        chapters.add(build(flavors, language));
        return new GuideBookContent.Book(List.copyOf(chapters));
    }

    /**
     * 生成整章：概览节 + 每种风味一节。
     *
     * @param flavors  服务端下发（保序）的风味定义（ID → 展示数据）
     * @param language 当前语言
     * @return 风味图鉴章
     */
    private static GuideBookContent.Chapter build(
            Map<ResourceLocation, FlavorDefinitionsMessage.Display> flavors, String language) {
        List<GuideBookContent.Section> sections = new ArrayList<>();
        sections.add(buildOverview());
        for (Map.Entry<ResourceLocation, FlavorDefinitionsMessage.Display> entry : flavors.entrySet()) {
            sections.add(buildFlavor(entry.getKey(), entry.getValue(), language));
        }
        return new GuideBookContent.Chapter(CHAPTER_ID, CHAPTER_ICON,
                Component.translatable(TITLE_KEY).getString(), List.copyOf(sections), "");
    }

    /**
     * 概览节：一句"这张表是现算的" + 怎么用 + 本服的两条相关配置。
     *
     * @return 概览节
     */
    private static GuideBookContent.Section buildOverview() {
        List<GuideBookContent.Block> blocks = new ArrayList<>();
        blocks.add(textBlock(localized(INTRO_KEY)));
        int maxKinds = ClientGuideRules.flavorMaxKinds();
        if (maxKinds > 0) {
            // 只有服主真的设了上限才印这一行：0 = 无上限，印出来会让玩家以为"只能贴 0 种"
            blocks.add(textBlock(localized(KINDS_KEY, maxKinds)));
        }
        if (ClientGuideRules.flavorOwnerOnly()) {
            blocks.add(textBlock(localized(OWNER_KEY)));
        }
        return new GuideBookContent.Section("flavor_catalog_overview",
                localized(TITLE_KEY), List.copyOf(blocks));
    }

    /**
     * 一种风味一节：图标 + 最高等级 + 材料 + 效果行（正负面用 {@code +} / {@code -} 区分）。
     *
     * @param id       风味 ID（节的稳定标识）
     * @param display  该风味的展示数据
     * @param language 当前语言
     * @return 风味节
     */
    private static GuideBookContent.Section buildFlavor(ResourceLocation id,
                                                        FlavorDefinitionsMessage.Display display,
                                                        String language) {
        String name = display.name().resolve(language);
        if (name.isEmpty()) {
            name = display.icon().getPath();
        }
        List<GuideBookContent.Block> blocks = new ArrayList<>();
        // 图标：写完整 ID，避免依赖渲染器的"省略命名空间补本模组"规则
        blocks.add(itemsBlock(List.of(display.icon().toString()), false));
        blocks.add(rowsBlock(List.of(
                new GuideBookContent.Row(localized(LEVEL_LABEL_KEY),
                        localized(LEVEL_VALUE_KEY, display.maxLevel())))));
        // 材料：图标 + 名称；标签材料画它的一个代表物品，并单独加一句说明
        List<String> materialIcons = new ArrayList<>();
        Set<String> materialNames = new LinkedHashSet<>();
        boolean hasTag = false;
        for (FlavorIngredient ingredient : display.ingredients()) {
            if (ingredient.itemId() != null) {
                materialIcons.add(ingredient.itemId().toString());
                materialNames.add(itemName(ingredient.itemId()));
            } else if (ingredient.tagId() != null) {
                hasTag = true;
                materialNames.add("#" + ingredient.tagId());
                String representative = representativeOf(ingredient.tagId());
                if (representative != null) {
                    materialIcons.add(representative);
                }
            }
        }
        if (!materialIcons.isEmpty()) {
            blocks.add(itemsBlock(materialIcons, true));
        }
        if (!materialNames.isEmpty()) {
            blocks.add(rowsBlock(List.of(new GuideBookContent.Row(localized(MATERIALS_KEY),
                    String.join(" / ", materialNames)))));
        }
        // 效果行：一行一条，正负面用 + / - 前缀（与物品 tooltip、星核悬停框同一套语义）
        StringBuilder effects = new StringBuilder(localized(EFFECTS_KEY));
        for (FlavorDefinitionsMessage.Line line : display.lines()) {
            String text = line.text().resolve(language);
            if (text.isEmpty()) {
                continue;
            }
            effects.append('\n').append(line.positive() ? "+ " : "- ").append(text);
            // 能升级、但这一条不跟着涨：标出来，否则读者会以为数值会随等级变
            if (display.maxLevel() > 1 && !line.scales()) {
                effects.append(localized(FIXED_LEVEL_KEY));
            }
        }
        blocks.add(textBlock(effects.toString()));
        if (hasTag) {
            blocks.add(noteBlock(localized(TAG_NOTE_KEY)));
        }
        return new GuideBookContent.Section("flavor_" + id.getPath(),
                name, List.copyOf(blocks));
    }

    /**
     * 取一个物品 ID 的本地化名（图标块下方的小字、材料行共用）。
     *
     * @param id 物品 ID
     * @return 本地化名；物品未注册时退回 ID 字符串
     */
    private static String itemName(ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null) {
            return id.toString();
        }
        return new ItemStack(item).getHoverName().getString();
    }

    /**
     * 找一个物品标签的代表物品（书里只画图标，标签本身画不出来）。
     *
     * <p>标签在客户端可能还没同步（数据包标签要等同步完成），解析不到就返回 {@code null}——
     * 此时只显示 {@code #标签名} 的文字，不画一个可能错的图标。</p>
     *
     * @param tagId 物品标签 ID
     * @return 一个满足该标签的物品 ID；解析不到返回 {@code null}
     */
    private static String representativeOf(ResourceLocation tagId) {
        TagKey<Item> tag = TagKey.create(Registries.ITEM, tagId);
        ItemStack[] candidates = Ingredient.of(tag).getItems();
        if (candidates.length == 0 || candidates[0].isEmpty()) {
            return null;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(candidates[0].getItem());
        return id == null ? null : id.toString();
    }

    /**
     * 取一条界面翻译（不带参数）。
     *
     * @param key 翻译键
     * @return 本地化文字
     */
    private static String localized(String key) {
        return Component.translatable(key).getString();
    }

    /**
     * 取一条带整数参数的界面翻译。
     *
     * @param key 翻译键
     * @param arg 参数
     * @return 本地化文字
     */
    private static String localized(String key, int arg) {
        return Component.translatable(key, arg).getString();
    }

    /**
     * 普通段落块。
     *
     * @param text 正文
     * @return 内容块
     */
    private static GuideBookContent.Block textBlock(String text) {
        return new GuideBookContent.Block("text", text, List.of(), List.of(), false,
                List.of(), List.of(), "");
    }

    /**
     * 物品图标块。
     *
     * @param items  物品 ID 列表（完整 ID）
     * @param labels 是否在图标下方写物品名
     * @return 内容块
     */
    private static GuideBookContent.Block itemsBlock(List<String> items, boolean labels) {
        return new GuideBookContent.Block("items", "", List.copyOf(items), List.of(), labels,
                List.of(), List.of(), "");
    }

    /**
     * 两列参数表块。
     *
     * @param rows 参数行
     * @return 内容块
     */
    private static GuideBookContent.Block rowsBlock(List<GuideBookContent.Row> rows) {
        return new GuideBookContent.Block("kv", "", List.of(), List.of(), false,
                List.copyOf(rows), List.of(), "");
    }

    /**
     * 金色提示框块。
     *
     * @param text 正文
     * @return 内容块
     */
    private static GuideBookContent.Block noteBlock(String text) {
        return new GuideBookContent.Block("note", text, List.of(), List.of(), false,
                List.of(), List.of(), "");
    }
}
