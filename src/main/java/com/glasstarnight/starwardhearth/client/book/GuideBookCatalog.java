package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import net.minecraft.client.Minecraft;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「物品图鉴」章：**由注册表自动生成**的速查卡，不写进 {@code book.json}。
 *
 * <p>动机（作者 2026-11-14 的需求）：教程正文的写法是"中英两份 book.json 手写节 + 人工对齐"，
 * 以后每加一个物品都要在大文件里插一节、两边各写一遍。物品的"名字 + 一句话介绍"本来就已经
 * 由 {@code ItemDescriptionHandler} 从 lang 自动拼（{@code item.starwardhearth.<注册名>.desc}），
 * 所以这里把"书里的物品介绍"也自动化：扫描本模组物品，每件生成一节——</p>
 * <ul>
 *     <li>节标题 = 物品本地化名（来自 lang，中英自动）；</li>
 *     <li>第一块 = 物品图标；</li>
 *     <li>第二块 = 一句话介绍（就是 tooltip 那条 desc，缺键时显示"暂无介绍"）；</li>
 *     <li>第三块 = 合成材料（客户端配方表里能查到该物品的合成配方时才加，配方被整合包删掉就不显示）。</li>
 * </ul>
 *
 * <p><b>以后新增物品：注册 + 中英各两条 lang，图鉴里自动出现，不用碰任何书的内容文件。</b></p>
 *
 * <p>想写多段式长介绍时不必改本类：在
 * {@code assets/starwardhearth/guide/items/<语言>/<注册名>.json} 放一份"节"结构的文件
 * （{@code title} 可省，{@code blocks} 与 book.json 同构），存在时整节替换自动速查卡。</p>
 *
 * <p>本章只覆盖**物品**（含 BlockItem）。方块机制、状态效果、结构规则这类不是物品的内容，
 * 仍写在教程正文里——图鉴只回答"这是什么东西、怎么来"。</p>
 */
public final class GuideBookCatalog {

    /** 描述键前缀（与 {@code event/ItemDescriptionHandler} 用的是同一套约定）。 */
    private static final String DESC_PREFIX = "item." + StarwardHearth.MOD_ID + ".";

    /** 描述键后缀。 */
    private static final String DESC_SUFFIX = ".desc";

    /** 图鉴章的稳定 id。 */
    private static final String CHAPTER_ID = "catalog";

    /** 图鉴章的图标（用本模组自己的书，一眼能认出是"速查"）。 */
    private static final String CHAPTER_ICON = "guide_book";

    /** 图鉴章标题的翻译键（界面文案走 book domain，符合 LangSpec）。 */
    private static final String TITLE_KEY = "book.starwardhearth.ui.catalog";

    /** 物品还没写 desc 时显示的占位文案。 */
    private static final String NO_DESC_KEY = "book.starwardhearth.ui.catalog.no_desc";

    /** 工具类，禁止实例化。 */
    private GuideBookCatalog() {
    }

    /**
     * 把自动图鉴章追加到书末。
     *
     * <p>每次都现算而不是缓存：物品与配方都是运行时注册表里的东西，整合包装 / 卸模组、
     * {@code /reload} 改配方之后，重新打开书就应该看到新结果。开销是一次注册表遍历 +
     * 一次配方遍历，打开书时只跑一次，可忽略。</p>
     *
     * @param book     已加载的教程内容（可为空书）
     * @param manager  客户端资源管理器（读物品长文覆盖文件用）
     * @param language 当前语言
     * @return 追加了图鉴章的新书；图鉴没有内容（注册表里没有本模组物品）时原样返回
     */
    public static GuideBookContent.Book withCatalog(GuideBookContent.Book book,
                                                    ResourceManager manager, String language) {
        GuideBookContent.Chapter catalog = build(manager, language);
        if (catalog.sections().isEmpty()) {
            return book;
        }
        List<GuideBookContent.Chapter> chapters = new ArrayList<>(book.chapters());
        chapters.add(catalog);
        return new GuideBookContent.Book(List.copyOf(chapters));
    }

    /**
     * 生成图鉴章。
     *
     * @param manager  客户端资源管理器
     * @param language 当前语言
     * @return 图鉴章（没有物品时 sections 为空）
     */
    private static GuideBookContent.Chapter build(ResourceManager manager, String language) {
        // 注册表的键集合顺序不保证稳定：先排序，保证两次打开书的目录顺序一致
        List<ResourceLocation> itemIds = new ArrayList<>();
        for (ResourceLocation id : ForgeRegistries.ITEMS.getKeys()) {
            if (StarwardHearth.MOD_ID.equals(id.getNamespace())) {
                itemIds.add(id);
            }
        }
        itemIds.sort(Comparator.comparing(ResourceLocation::toString));
        // 配方产物 → 材料清单：一次遍历建表，避免每个物品都把配方表扫一遍
        Map<Item, List<Material>> materials = collectCraftingMaterials();
        List<GuideBookContent.Section> sections = new ArrayList<>();
        for (ResourceLocation id : itemIds) {
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null) {
                continue;
            }
            sections.add(buildSection(item, id.getPath(), manager, language, materials.get(item)));
        }
        return new GuideBookContent.Chapter(CHAPTER_ID, CHAPTER_ICON,
                Component.translatable(TITLE_KEY).getString(), List.copyOf(sections), "");
    }

    /**
     * 生成一件物品的速查卡：优先用手写覆盖文件，否则用自动内容。
     *
     * @param item      物品
     * @param path      注册名（不含命名空间）
     * @param manager   资源管理器
     * @param language  当前语言
     * @param materials 该物品的合成材料（可为 {@code null}：没有合成配方 / 客户端没有世界）
     * @return 物品节
     */
    private static GuideBookContent.Section buildSection(Item item, String path,
                                                         ResourceManager manager, String language,
                                                         @Nullable List<Material> materials) {
        String sectionId = "item_" + path;
        String itemName = new ItemStack(item).getHoverName().getString();
        GuideBookContent.Section override = GuideBookContent.loadItemEntry(manager, language, path);
        if (override != null) {
            // 手写条目：标题留空时仍用物品名，保证目录里不是一行空白
            String title = override.title().isEmpty() ? itemName : override.title();
            return new GuideBookContent.Section(sectionId, title, override.blocks());
        }
        List<GuideBookContent.Block> blocks = new ArrayList<>();
        // 图标：写完整 ID，避免依赖渲染器的"省略命名空间补本模组"规则
        blocks.add(new GuideBookContent.Block("items", "", List.of(idOf(item)),
                List.of(), false, List.of(), List.of(), ""));
        // 一句话介绍：就是 tooltip 的 desc；还没写（键缺失 / 空值）时显示占位文案
        blocks.add(new GuideBookContent.Block("text", descriptionOf(path),
                List.of(), List.of(), false, List.of(), List.of(), ""));
        if (materials != null && !materials.isEmpty()) {
            // 合成材料：图标 + 数量角标 + 图标下方的小字名字（labels=true），
            // 与上面"物品本体图标"区分开，读者不会把两排图标看混；
            // 不走 items.recipe——1.20.1 的 Recipe 接口没有稳定的配方 ID 可拿
            List<String> itemIds = new ArrayList<>();
            List<Integer> counts = new ArrayList<>();
            for (Material material : materials) {
                itemIds.add(material.itemId());
                counts.add(material.count());
            }
            blocks.add(new GuideBookContent.Block("items", "",
                    List.copyOf(itemIds), List.copyOf(counts), true, List.of(), List.of(), ""));
        }
        return new GuideBookContent.Section(sectionId, itemName, List.copyOf(blocks));
    }

    /**
     * 取物品的完整资源 ID（用于图标块）。
     *
     * @param item 物品
     * @return 资源 ID 字符串；理论上不会为空，兜底返回空串交给渲染器跳过
     */
    private static String idOf(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        return id == null ? "" : id.toString();
    }

    /**
     * 取物品的一句话介绍（lang 的 {@code item.starwardhearth.<注册名>.desc}）。
     *
     * <p>判定与 {@code ItemDescriptionHandler} 完全一致：键缺失时
     * {@code Component.translatable} 会把键原样返回，与空串一样视为"还没写"。</p>
     *
     * @param path 注册名
     * @return 介绍文字；没写时返回"暂无介绍"占位文案
     */
    private static String descriptionOf(String path) {
        String key = DESC_PREFIX + path + DESC_SUFFIX;
        String text = Component.translatable(key).getString();
        if (text.isBlank() || text.equals(key)) {
            return Component.translatable(NO_DESC_KEY).getString();
        }
        return text;
    }

    /**
     * 收集"合成产物 → 材料清单"表（只认工作台合成，其它配方类型不画材料）。
     *
     * <p>材料的取法与 {@code GuideBookRenderer#resolveRecipe} 一致：标签材料取第一个候选物品、
     * 同类材料合并计数。**不依赖配方 ID**——1.20.1 的 {@code Recipe} 接口没有稳定的
     * {@code getId()}，配方 ID 只存在 {@code RecipeManager} 的私有映射里。</p>
     *
     * @return 产物物品到材料清单的映射；客户端没有世界（例如从主菜单打开）时为空表
     */
    private static Map<Item, List<Material>> collectCraftingMaterials() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return Map.of();
        }
        RegistryAccess registryAccess = minecraft.level.registryAccess();
        Map<Item, List<Material>> materials = new HashMap<>();
        for (CraftingRecipe recipe : minecraft.level.getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack result = recipe.getResultItem(registryAccess);
            if (result.isEmpty() || result.getCount() != 1) {
                // 只看"一件材料 → 一件产物"的合成；多产出 / 拆解配方（如本模组的
                // star_key_dissolve：1 把钥匙 → 4 星尘）不当成"合成材料"显示，
                // 否则玩家会把拆解来源误读成合成表。
                continue;
            }
            List<Material> materialList = materialsOf(recipe);
            if (!materialList.isEmpty()) {
                // 同一产物有多份配方时取先遇到的那份（配方表按加载顺序迭代，稳定）
                materials.putIfAbsent(result.getItem(), materialList);
            }
        }
        return materials;
    }

    /**
     * 算一份合成配方的材料清单（同类材料合并计数，保持配方里的出现顺序）。
     *
     * @param recipe 工作台合成配方
     * @return 材料清单；有标签解析不出具体物品时返回空表（整份不显示，避免画出错误配方）
     */
    private static List<Material> materialsOf(CraftingRecipe recipe) {
        Map<String, Material> merged = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) {
            ItemStack[] options = ingredient.getItems();
            if (options.length == 0) {
                // 标签没有解析出具体物品（空标签 / 注册表还没同步）：整份材料不显示
                return List.of();
            }
            ItemStack stack = options[0];
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id == null) {
                return List.of();
            }
            String key = id + "#" + stack.getTag();
            Material existing = merged.get(key);
            if (existing == null) {
                merged.put(key, new Material(id.toString(), 1));
            } else {
                merged.put(key, new Material(existing.itemId(), existing.count() + 1));
            }
        }
        return List.copyOf(merged.values());
    }

    /**
     * 一份合成材料：物品 ID + 数量。
     *
     * @param itemId 物品资源 ID（完整字符串，渲染器直接解析）
     * @param count  配方里需要的数量
     */
    private record Material(String itemId, int count) {
    }
}
