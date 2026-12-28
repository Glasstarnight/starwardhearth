package com.glasstarnight.starwardhearth.guide;

import com.glasstarnight.starwardhearth.StarwardHearth;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 星引手记的内容模型与加载器。
 *
 * <p><b>整本书按语言一份 json</b>：{@code assets/starwardhearth/guide/<语言>/book.json}。
 * 正文不进 lang（理由见 GuideBookDesign 4.1：lang 是短文本映射、成段长文会让译者看不到章节
 * 上下文、行业惯例也是按语言放内容文件）。缺某个语言目录时回退 {@code en_us}。</p>
 *
 * <p><b>两种写法并存（渐进拆分，见 GuideBookDesign 第 12 章）</b>：</p>
 * <ul>
 *     <li><b>内联</b>：章直接写 {@code sections} 数组（现状，零迁移）；</li>
 *     <li><b>外置</b>：章只写 {@code "file": "faq"}，正文放
 *         {@code assets/starwardhearth/guide/chapters/faq.json}。外置文件是<b>语言无关</b>的一份，
 *         标题 / 正文都写成语言对象，从根本上避免"中英两份手工对齐"：</li>
 * </ul>
 * <pre>
 * { "id": "faq", "icon": "star_key",
 *   "title": { "zh_cn": "常见问题", "en_us": "FAQ" },
 *   "sections": [ { "id": "book_lost",
 *       "title": { "zh_cn": "手记不见", "en_us": "Book lost" },
 *       "blocks": [ { "type": "text",
 *           "text": { "zh_cn": "两路：…", "en_us": "Two ways: …" } } ] } ] }
 * </pre>
 * <p>文本字段（{@code text} / {@code title} / {@code label} / {@code value} / 步骤文字）既接受
 * 普通字符串（旧写法），也接受语言对象；解析时<b>就按当前语言取好</b>，因此渲染层完全不用知道
 * 双语这回事。语言对象里缺当前语言时回退 {@code en_us}，再缺则取第一个可用值。</p>
 *
 * <p><b>物品图鉴的长文覆盖</b>：{@code assets/starwardhearth/guide/items/<语言>/<注册名>.json}，
 * 结构与一节相同（{@code title} 可选、{@code blocks} 必填）。文件不存在是<b>常态</b>（走自动速查卡），
 * 因此缺失不记日志；存在但解析失败才 {@code warn}。</p>
 *
 * <p><b>只认 7 种块</b>（见 GuideBookDesign 4.3）：{@code text} / {@code title} /
 * {@code items} / {@code kv} / {@code steps} / {@code note} / {@code warn}。
 * 其中 {@code items} 额外带一个可选的 {@code recipe} 字段——写成配方 ID 时由界面从
 * 客户端配方表现查材料，渲染成"N × [物品]"，避免书里把材料数量写死、整合包改配方后就变成假话。</p>
 *
 * <p><b>章级 {@code disabledBy}</b>：写 {@code "meteor"} / {@code "flavor"} / {@code "domain"}
 * 时，对应功能被服务器关掉后整章替换为一页提示（不含该字段表示永不替换）。本类只记这个条件键，
 * 开没开由界面查 {@code ClientGuideRules} 快照——内容层不认识服务器配置。</p>
 *
 * <p><b>本类不属于客户端</b>：它只依赖 {@link ResourceManager}（通用侧），客户端把
 * {@code Minecraft#getResourceManager()} 传进来即可；专用服务器即使意外加载本类也不会碰 GUI。</p>
 */
public final class GuideBookContent {

    /** 日志记录器：书本解析失败、未知块类型等情况用 {@code warn} 报一次，不刷屏。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 当前支持的格式版本；不匹配时仍尝试解析，只在日志里提醒。 */
    private static final int FORMAT_VERSION = 1;

    /** 内容文件的根目录（相对 {@code assets/starwardhearth/}）。 */
    private static final String ROOT = "guide/";

    /** 外置章文件的目录（语言无关的一份，内部用语言对象区分文本）。 */
    private static final String CHAPTER_ROOT = "guide/chapters/";

    /** 物品条目覆盖文件的目录（再按语言分目录）。 */
    private static final String ITEM_ROOT = "guide/items/";

    /** 回退语言。 */
    private static final String FALLBACK_LANGUAGE = "en_us";

    /** 工具类，禁止实例化。 */
    private GuideBookContent() {
    }

    /**
     * 加载指定语言的整本书；缺文件或解析失败时回退英文，再失败则返回空书。
     *
     * @param manager  客户端资源管理器
     * @param language 当前语言代码（如 {@code zh_cn}）
     * @return 书本内容（不会为 {@code null}；最坏情况是空书）
     */
    public static Book load(ResourceManager manager, String language) {
        Book book = tryLoad(manager, language);
        if (book == null && !FALLBACK_LANGUAGE.equals(language)) {
            // 没有这个语言的翻译目录：回退英文（书里不会出现空白页）
            book = tryLoad(manager, FALLBACK_LANGUAGE);
        }
        if (book == null) {
            LOGGER.warn("[StarwardHearth] 星引手记内容加载失败：guide/{}/book.json 与回退语言都不存在", language);
            return new Book(List.of());
        }
        return book;
    }

    /**
     * 尝试加载一种语言的书。
     *
     * @param manager  资源管理器
     * @param language 语言代码
     * @return 解析成功返回书；文件不存在 / 解析异常返回 {@code null}
     */
    @Nullable
    private static Book tryLoad(ResourceManager manager, String language) {
        ResourceLocation location = new ResourceLocation(StarwardHearth.MOD_ID, ROOT + language + "/book.json");
        Optional<Resource> resource = manager.getResource(location);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream stream = resource.get().open();
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                LOGGER.warn("[StarwardHearth] 手记内容不是 JSON 对象：{}", location);
                return null;
            }
            return parseBook(root.getAsJsonObject(), location, manager, language);
        } catch (IOException | RuntimeException exception) {
            // 数据包 / 资源包可能把文件写坏：整本书退回空书，不让一个语法错误拖垮界面
            LOGGER.warn("[StarwardHearth] 手记内容解析失败（{}）：{}", location, exception.getMessage());
            return null;
        }
    }

    /**
     * 加载一个物品的长文覆盖条目（没有就返回 {@code null}，由调用方走自动速查卡）。
     *
     * @param manager  资源管理器
     * @param language 当前语言
     * @param itemPath 物品注册名（如 {@code star_dust}）
     * @return 解析好的节；文件不存在 / 解析失败返回 {@code null}
     */
    @Nullable
    public static Section loadItemEntry(ResourceManager manager, String language, String itemPath) {
        Section section = tryLoadItemEntry(manager, language, itemPath);
        if (section == null && !FALLBACK_LANGUAGE.equals(language)) {
            // 中文没写长文就用英文的那份；两边都没有就是常态，不记日志
            section = tryLoadItemEntry(manager, FALLBACK_LANGUAGE, itemPath);
        }
        return section;
    }

    /**
     * 尝试读某一语言的物品覆盖条目。
     *
     * @param manager  资源管理器
     * @param language 语言代码
     * @param itemPath 物品注册名
     * @return 节；文件缺失返回 {@code null}（常态、不记日志），解析失败记 {@code warn}
     */
    @Nullable
    private static Section tryLoadItemEntry(ResourceManager manager, String language, String itemPath) {
        ResourceLocation location = new ResourceLocation(StarwardHearth.MOD_ID,
                ITEM_ROOT + language + "/" + itemPath + ".json");
        Optional<Resource> resource = manager.getResource(location);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream stream = resource.get().open();
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                LOGGER.warn("[StarwardHearth] 物品条目不是 JSON 对象：{}", location);
                return null;
            }
            return parseItemEntry(root.getAsJsonObject(), language);
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 物品条目解析失败（{}）：{}", location, exception.getMessage());
            return null;
        }
    }

    /**
     * 解析整本书的骨架与正文。
     *
     * @param root     根 JSON 对象
     * @param location 文件位置（日志用）
     * @param manager  资源管理器（外置章文件要用）
     * @param language 当前语言
     * @return 书本内容
     */
    private static Book parseBook(JsonObject root, ResourceLocation location,
                                  ResourceManager manager, String language) {
        int format = root.has("format") ? root.get("format").getAsInt() : FORMAT_VERSION;
        if (format != FORMAT_VERSION) {
            // 向后兼容：格式号只用于将来加字段时判断，不匹配也照常读能读的部分
            LOGGER.warn("[StarwardHearth] 手记格式版本为 {}，当前程序按 {} 解析：{}", format, FORMAT_VERSION, location);
        }
        List<Chapter> chapters = new ArrayList<>();
        for (JsonElement element : array(root, "chapters")) {
            if (!element.isJsonObject()) {
                continue;
            }
            Chapter chapter = parseChapter(element.getAsJsonObject(), location, manager, language);
            if (chapter != null) {
                chapters.add(chapter);
            }
        }
        return new Book(List.copyOf(chapters));
    }

    /**
     * 解析一章：支持内联 {@code sections}（旧写法）或 {@code "file"} 指向外置文件（新写法）。
     *
     * <p>{@code file} 存在时优先读外置文件；外置文件缺失或解析失败则回退到本书内联的
     * {@code sections}（这样把文件误删了也只是丢一章，不会让整本书打不开）。</p>
     *
     * @param chapterJson 章 JSON（来自 book.json 的章节数组）
     * @param location    book.json 位置（日志用）
     * @param manager     资源管理器
     * @param language    当前语言
     * @return 章；缺 id 或没有节的章返回 {@code null}
     */
    @Nullable
    private static Chapter parseChapter(JsonObject chapterJson, ResourceLocation location,
                                        ResourceManager manager, String language) {
        String chapterId = string(chapterJson, "id", "");
        String file = string(chapterJson, "file", "");
        JsonObject source = chapterJson;
        if (!file.isEmpty()) {
            JsonObject external = loadChapterFile(manager, file, chapterJson, location);
            if (external != null) {
                source = external;
            }
        }
        String sourceId = string(source, "id", "");
        if (!sourceId.isEmpty()) {
            chapterId = sourceId;
        }
        if (chapterId.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 手记章节被跳过（缺 id）：{}", chapterJson);
            return null;
        }
        List<Section> sections = new ArrayList<>();
        for (JsonElement sectionElement : array(source, "sections")) {
            if (!sectionElement.isJsonObject()) {
                continue;
            }
            Section section = parseSection(sectionElement.getAsJsonObject(), language);
            if (section != null) {
                sections.add(section);
            }
        }
        if (sections.isEmpty()) {
            // 没有 id 或没有节的章在目录里只会是一行死标题：跳过并记一条 warn
            LOGGER.warn("[StarwardHearth] 手记章节被跳过（没有节）：{}", chapterJson);
            return null;
        }
        return new Chapter(
                chapterId,
                string(source, "icon", ""),
                localized(source, "title", chapterId, language),
                List.copyOf(sections),
                // 只记条件键，不在这里判开关：书的内容层不认识客户端缓存与服务器配置
                string(source, "disabledBy", ""));
    }

    /**
     * 读一份外置章文件（语言无关，正文/标题用语言对象）。
     *
     * @param manager     资源管理器
     * @param name        文件名（不含 {@code .json}）
     * @param chapterJson book.json 里的章对象（用于在日志里指明是谁引用的）
     * @param location    book.json 位置
     * @return 解析出的 JSON 对象；文件缺失 / 非法 / 解析失败返回 {@code null}
     */
    @Nullable
    private static JsonObject loadChapterFile(ResourceManager manager, String name,
                                              JsonObject chapterJson, ResourceLocation location) {
        // 文件名只允许常规字符，杜绝 "../" 这类路径穿越
        if (!name.matches("[a-z0-9_.-]+")) {
            LOGGER.warn("[StarwardHearth] 手记外置章文件名非法：\"{}\"（{}）", name, location);
            return null;
        }
        ResourceLocation fileLocation = new ResourceLocation(StarwardHearth.MOD_ID, CHAPTER_ROOT + name + ".json");
        Optional<Resource> resource = manager.getResource(fileLocation);
        if (resource.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 手记外置章不存在：{}（被 {} 引用），已回退内联内容",
                    fileLocation, location);
            return null;
        }
        try (InputStream stream = resource.get().open();
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                LOGGER.warn("[StarwardHearth] 手记外置章不是 JSON 对象：{}", fileLocation);
                return null;
            }
            return root.getAsJsonObject();
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("[StarwardHearth] 手记外置章解析失败（{}）：{}", fileLocation, exception.getMessage());
            return null;
        }
    }

    /**
     * 解析一节（标题 + 块列表）。
     *
     * @param json     节 JSON
     * @param language 当前语言
     * @return 节；缺 id 时返回 {@code null}
     */
    @Nullable
    private static Section parseSection(JsonObject json, String language) {
        String id = string(json, "id", "");
        if (id.isEmpty()) {
            LOGGER.warn("[StarwardHearth] 手记节被跳过（缺 id）：{}", json);
            return null;
        }
        return new Section(id, localized(json, "title", id, language), parseBlocks(json, language));
    }

    /**
     * 解析一份"物品条目"覆盖文件：结构同节，但 {@code id} 不参与目录（由图鉴生成器命名），
     * {@code title} 可省略（省略时用物品本地化名）。
     *
     * @param json     条目 JSON
     * @param language 当前语言
     * @return 节（id 固定为占位值，title 可能为空串）
     */
    private static Section parseItemEntry(JsonObject json, String language) {
        return new Section("item_entry", localized(json, "title", "", language), parseBlocks(json, language));
    }

    /**
     * 解析一节的块列表（坏块跳过，不影响其它块）。
     *
     * @param json     节 JSON
     * @param language 当前语言
     * @return 块列表
     */
    private static List<Block> parseBlocks(JsonObject json, String language) {
        List<Block> blocks = new ArrayList<>();
        for (JsonElement element : array(json, "blocks")) {
            if (!element.isJsonObject()) {
                continue;
            }
            Block block = parseBlock(element.getAsJsonObject(), language);
            if (block != null) {
                blocks.add(block);
            }
        }
        return List.copyOf(blocks);
    }

    /**
     * 解析一个内容块；未知类型只记 warn 并跳过（不静默吞掉，便于发现拼写错误）。
     *
     * @param json     块 JSON
     * @param language 当前语言
     * @return 块；无法识别时返回 {@code null}
     */
    @Nullable
    private static Block parseBlock(JsonObject json, String language) {
        String type = string(json, "type", "");
        switch (type) {
            case "text", "title", "note", "warn" -> {
                return new Block(type, localized(json, "text", "", language),
                        List.of(), List.of(), false, List.of(), List.of(), "");
            }
            case "items" -> {
                List<String> items = new ArrayList<>();
                for (JsonElement element : array(json, "items")) {
                    if (element.isJsonPrimitive()) {
                        items.add(element.getAsString());
                    }
                }
                List<Integer> counts = new ArrayList<>();
                for (JsonElement element : array(json, "counts")) {
                    if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                        counts.add(element.getAsInt());
                    }
                }
                return new Block(type, "", List.copyOf(items), List.copyOf(counts),
                        bool(json, "labels", false), List.of(), List.of(), string(json, "recipe", ""));
            }
            case "kv" -> {
                List<Row> rows = new ArrayList<>();
                for (JsonElement element : array(json, "rows")) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject row = element.getAsJsonObject();
                    rows.add(new Row(localized(row, "label", "", language),
                            localized(row, "value", "", language)));
                }
                return new Block(type, "", List.of(), List.of(), false, List.copyOf(rows), List.of(), "");
            }
            case "steps" -> {
                List<Step> steps = new ArrayList<>();
                for (JsonElement element : array(json, "steps")) {
                    if (element.isJsonPrimitive()) {
                        // 允许直接写一行字符串，省掉 { "text": ... } 的壳
                        steps.add(new Step(element.getAsString(), ""));
                    } else if (element.isJsonObject()) {
                        JsonObject step = element.getAsJsonObject();
                        steps.add(new Step(localized(step, "text", "", language),
                                string(step, "icon", "")));
                    }
                }
                return new Block(type, "", List.of(), List.of(), false, List.of(), List.copyOf(steps), "");
            }
            default -> {
                LOGGER.warn("[StarwardHearth] 手记里有未知块类型 \"{}\"，已跳过", type);
                return null;
            }
        }
    }

    /**
     * 取一个 JSON 数组（缺失或不是数组时返回空数组）。
     *
     * @param json 对象
     * @param key  键
     * @return 数组元素列表
     */
    private static Iterable<JsonElement> array(JsonObject json, String key) {
        if (!json.has(key) || !json.get(key).isJsonArray()) {
            return List.of();
        }
        JsonArray array = json.getAsJsonArray(key);
        return array;
    }

    /**
     * 取一个字符串字段（缺失或类型不对时返回默认值）。
     *
     * @param json         对象
     * @param key          键
     * @param defaultValue 默认值
     * @return 字段值
     */
    private static String string(JsonObject json, String key, String defaultValue) {
        if (!json.has(key) || !json.get(key).isJsonPrimitive()) {
            return defaultValue;
        }
        return json.get(key).getAsString();
    }

    /**
     * 取一个文本字段：既接受普通字符串（旧写法），也接受语言对象（新写法）。
     *
     * <p>语言对象的取值顺序：当前语言 → 回退语言 {@code en_us} → 第一个可用值。
     * 这样一份文件里可以只写中文，英文用户看到的是中文（而不是缺字），
     * 也可以两种语言都写、永远对得上。</p>
     *
     * @param json         对象
     * @param key          键
     * @param defaultValue 默认值
     * @param language     当前语言代码
     * @return 按当前语言解析好的文本
     */
    private static String localized(JsonObject json, String key, String defaultValue, String language) {
        if (!json.has(key)) {
            return defaultValue;
        }
        JsonElement element = json.get(key);
        if (element.isJsonPrimitive()) {
            return element.getAsString();
        }
        if (!element.isJsonObject()) {
            return defaultValue;
        }
        JsonObject translations = element.getAsJsonObject();
        // 当前语言与回退语言可能相同：用 LinkedHashSet 去重，避免同一个值被查两次
        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(language);
        candidates.add(FALLBACK_LANGUAGE);
        for (String candidate : candidates) {
            if (translations.has(candidate) && translations.get(candidate).isJsonPrimitive()) {
                return translations.get(candidate).getAsString();
            }
        }
        // 当前语言与英文都没写：取第一个可用的翻译，至少不显示空白
        for (Map.Entry<String, JsonElement> entry : translations.entrySet()) {
            if (entry.getValue().isJsonPrimitive()) {
                return entry.getValue().getAsString();
            }
        }
        return defaultValue;
    }

    /**
     * 取一个布尔字段（缺失或类型不对时返回默认值）。
     *
     * @param json         对象
     * @param key          键
     * @param defaultValue 默认值
     * @return 字段值
     */
    private static boolean bool(JsonObject json, String key, boolean defaultValue) {
        if (!json.has(key) || !json.get(key).isJsonPrimitive()) {
            return defaultValue;
        }
        try {
            return json.get(key).getAsBoolean();
        } catch (RuntimeException exception) {
            return defaultValue;
        }
    }

    /**
     * 整本书。
     *
     * @param chapters 章列表（顺序即目录顺序）
     */
    public record Book(List<Chapter> chapters) {

        /**
         * 全书节数（页脚的"第 N / M 节"用它）。
         *
         * @return 节总数
         */
        public int sectionCount() {
            int count = 0;
            for (Chapter chapter : this.chapters) {
                count += chapter.sections().size();
            }
            return count;
        }
    }

    /**
     * 一章。
     *
     * @param id         章 ID（book.json / 外置章文件内的稳定标识）
     * @param icon       章图标物品 ID（可空串）
     * @param title      章标题（已按当前语言解析）
     * @param sections   节列表
     * @param disabledBy 整章替换为提示页的条件键（{@code "meteor"} / {@code "flavor"} / {@code "domain"}）；
     *                   空串表示永不替换。具体开哪个关由界面按 {@code ClientGuideRules} 现查
     */
    public record Chapter(String id, String icon, String title, List<Section> sections,
                          String disabledBy) {

        /**
         * 判断本章是否带"功能关闭就整章变提示"的条件。
         *
         * @return 带条件返回 {@code true}
         */
        public boolean hasDisableCondition() {
            return !this.disabledBy.isEmpty();
        }
    }

    /**
     * 一节。
     *
     * @param id     节 ID
     * @param title  节标题（已按当前语言解析）
     * @param blocks 正文块（顺序即渲染顺序）
     */
    public record Section(String id, String title, List<Block> blocks) {
    }

    /**
     * 一个内容块（7 种类型共用，未用到的字段为空）。
     *
     * @param type   块类型
     * @param text   正文（text / title / note / warn）
     * @param items  物品 ID 列表（items）
     * @param counts 数量列表（items，可与 items 不等长）
     * @param labels 是否在图标下方写物品名（items）
     * @param rows   两列参数行（kv）
     * @param steps  步骤行（steps）
     * @param recipe 配方 ID（items 的可选字段；非空时改为按客户端配方表渲染材料）
     */
    public record Block(String type, String text, List<String> items, List<Integer> counts,
                        boolean labels, List<Row> rows, List<Step> steps, String recipe) {
    }

    /**
     * 两列参数表的一行。
     *
     * @param label 左列（说明）
     * @param value 右列（数值）
     */
    public record Row(String label, String value) {
    }

    /**
     * 步骤列表的一步。
     *
     * @param text 步骤文字
     * @param icon 可选图标物品 ID（空串表示不画图标）
     */
    public record Step(String text, String icon) {
    }
}
