package com.glasstarnight.starwardhearth.multiblock;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * 一条多方块结构配方。
 *
 * <p>结构配方由数据包 {@code multiblock/*.json} 定义，本类用 Gson 把一份 JSON
 * 解析成「部件列表」（相对锚点即星核的偏移 + 方块判定谓词）。判定时按
 * {@link #TRANSFORMS} 里的 8 种朝向变换（4 旋转 × 2 镜像）逐一展开，对世界坐标
 * 做匹配；激活结构时把匹配到的朝向下的部件展开成「成员方块绝对坐标清单」锁定进
 * 星核方块实体，此后破坏 / 活塞推动都按这张清单查表判定，不再反推。</p>
 *
 * <p>配方顶层可选 {@code mirror}（默认 {@code true}）：为 {@code false} 时只用 4 种旋转、
 * 不接受镜像朝向，供有正反方向要求的非对称结构使用。</p>
 *
 * <p>部件三选一描述方块（每个部件只写一种）：</p>
 * <ul>
 *     <li>{@code core}：必须是星核本体；</li>
 *     <li>{@code tag}：按方块标签宽松匹配（玩家可换同标签方块）；</li>
 *     <li>{@code block}：钉死为指定方块。</li>
 * </ul>
 */
public final class StructureRecipe {

    /** 日志记录器，解析失败时只记警告，不打断游戏。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * 合成表（crafting recipe）专用字段集合。
     *
     * <p>这些字段只出现在合成表 JSON（如 {@code data/.../recipes/*.json}）里，
     * 出现在多方块结构配方的部件对象里必然是玩家写顺手了——最常见的是把
     * {@code "block": "minecraft:xxx"} 误写成合成表的 {@code "item": "minecraft:xxx"}。
     * 一旦命中，整份结构配方直接判为无效并给出针对性警告，而不是静默跳过该部件，
     * 避免「部件被跳过、配方只剩 core 也能匹配任何星核」的危险兜底。</p>
     */
    private static final Set<String> CRAFTING_FIELDS = Set.of(
            "item", "count", "ingredient", "result", "pattern", "key", "type");

    /**
     * 部件对象<b>允许</b>出现的字段白名单。
     *
     * <p>与 {@link #CRAFTING_FIELDS} 互补：那张表用来识别“误写成合成表”，这张表用来识别
     * “写了但配方根本不支持”。当前部件只认坐标 {@code pos} 与三种方块描述
     * {@code core} / {@code tag} / {@code block}，<b>没有任何按方块状态限定的字段</b>
     * （例如台阶的上下半砖要靠 {@code type} 属性区分，而现在的判定只到方块类型一级）。</p>
     *
     * <p>这些字段如果静默忽略，数据包作者会以为“上半砖限定”已经生效，实际上整块任意状态都能
     * 通过——这是比报错更难查的坑，所以 {@link #fromJson} 会把它们收集起来统一警告一次。</p>
     */
    private static final Set<String> PART_FIELDS = Set.of("pos", "core", "tag", "block");

    /**
     * 建造预览里<b>每格最多下发多少个候选方块</b>。
     *
     * <p>标签件（例如默认祭坛的 {@code forge:stone}）可能有四十多个成员，全发会让预览包膨胀、
     * 也让“每秒轮换”转一圈要四十多秒。这里按注册 ID 排序后<b>等距采样</b>到这个数量：
     * 既能看见标签整体的多样性，又保持包在 1~2 KB 量级、轮换一圈约 8 秒。</p>
     */
    public static final int MAX_PREVIEW_CANDIDATES = 8;

    /**
     * 结构的一个部件。
     *
     * <p><b>为什么要另存 {@code tag} / {@code block} / {@code core}</b>：结构判定只需要
     * {@code matcher}，但“还没搭好”时的预览需要知道<b>这个位置该放什么方块</b>——缺失位置是
     * 空气，拿不到方块状态就没有形状可画。{@link #candidates()} 就是为预览服务的：
     * 它把一个部件还原成“这一格可以放的方块”列表，{@link #representative()} 取首项画线框。</p>
     */
    public static final class Part {

        /** 相对锚点（星核）的坐标。 */
        private final BlockPos offset;

        /** 该位置允许的方块判定。 */
        private final Predicate<BlockState> matcher;

        /** 按标签匹配时的标签（{@code null} 表示不是标签部件）。 */
        @Nullable
        private final TagKey<Block> tag;

        /** 钉死方块时的方块（{@code null} 表示不是方块部件）。 */
        @Nullable
        private final Block block;

        /** 是否为星核本体部件。 */
        private final boolean core;

        /** 候选缓存对应的数据包代际；-1 表示还没算过。 */
        private volatile int cachedRevision = -1;

        /** 上一次算出的候选列表（标签内容只在数据包重载时变，按代际缓存即可）。 */
        private volatile List<Block> cachedCandidates = List.of();

        /**
         * 构造一个部件。
         *
         * @param offset  相对锚点的坐标
         * @param matcher 方块判定
         * @param tag     标签（可为空）
         * @param block   方块（可为空）
         * @param core    是否星核本体
         */
        private Part(BlockPos offset, Predicate<BlockState> matcher,
                     @Nullable TagKey<Block> tag, @Nullable Block block, boolean core) {
            this.offset = offset;
            this.matcher = matcher;
            this.tag = tag;
            this.block = block;
            this.core = core;
        }

        /**
         * @return 相对锚点的坐标
         */
        public BlockPos offset() {
            return offset;
        }

        /**
         * @return 该位置的方块判定
         */
        public Predicate<BlockState> matcher() {
            return matcher;
        }

        /**
         * @return 按标签匹配时的标签；方块 / 星核部件为 {@code null}
         */
        @Nullable
        public TagKey<Block> tag() {
            return tag;
        }

        /**
         * @return 钉死方块时的方块；标签 / 星核部件为 {@code null}
         */
        @Nullable
        public Block block() {
            return block;
        }

        /**
         * @return 是否为星核本体部件
         */
        public boolean core() {
            return core;
        }

        /**
         * 返回这个部件“可以放哪些方块”的候选列表，供建造预览的“轮换显示”用。
         *
         * <ul>
         *     <li>{@code core}：只有星核一个；</li>
         *     <li>{@code block}：只有那个钉死的方块；</li>
         *     <li>{@code tag}：标签里的全部成员，过滤空气、按注册 ID 排序后
         *         {@link StructureRecipe#MAX_PREVIEW_CANDIDATES 等距采样}。</li>
         * </ul>
         *
         * <p>注意这里<b>运行时</b>才查标签内容：配方在数据包重载时解析，那一刻标签绑定未必
         * 已完成，加载时查会拿到空标签，所以延迟到预览时再查。</p>
         *
         * @return 候选方块（可能为空，表示标签为空 / 配方错误，调用方应跳过这一格）
         */
        public List<Block> candidates() {
            // 标签成员只在数据包重载时变化：按加载器代际缓存，避免预览每秒重算时
            // 反复查标签、去重、排序。volatile 写；最坏情况是并发各算一次，结果一致。
            int revision = StructureRecipeLoader.revision();
            List<Block> cached = cachedCandidates;
            if (cachedRevision == revision) {
                return cached;
            }
            List<Block> computed = computeCandidates();
            cachedCandidates = computed;
            cachedRevision = revision;
            return computed;
        }

        /**
         * 真正计算候选列表（不查缓存）。
         *
         * @return 候选方块（可能为空）
         */
        private List<Block> computeCandidates() {
            if (core) {
                return List.of(ModBlocks.STAR_CORE.get());
            }
            if (block != null) {
                return List.of(block);
            }
            if (tag == null) {
                return List.of();
            }
            // 标签可能同时引用多个子标签，用 LinkedHashSet 去重并保持稳定顺序
            Set<Block> unique = new LinkedHashSet<>();
            for (Block candidate : ForgeRegistries.BLOCKS.tags().getTag(tag)) {
                if (candidate != null && candidate != Blocks.AIR) {
                    unique.add(candidate);
                }
            }
            if (unique.isEmpty()) {
                return List.of();
            }
            // 按注册 ID 排序：标签成员顺序由数据包决定，排序后预览每次打开都稳定
            List<Block> sorted = new ArrayList<>(unique);
            sorted.sort(Comparator.comparing(StructureRecipe::blockId));
            if (sorted.size() <= MAX_PREVIEW_CANDIDATES) {
                return List.copyOf(sorted);
            }
            // 等距采样：取第 0、size/n、2*size/n…… 个，覆盖整个标签而不是只看字母序前几个
            List<Block> sampled = new ArrayList<>(MAX_PREVIEW_CANDIDATES);
            int size = sorted.size();
            for (int i = 0; i < MAX_PREVIEW_CANDIDATES; i++) {
                sampled.add(sorted.get(i * size / MAX_PREVIEW_CANDIDATES));
            }
            return List.copyOf(sampled);
        }

        /**
         * 返回这个部件“应该放什么”的代表方块，供预览画线框用。
         *
         * <p>取 {@link #candidates()} 的首项：预览只需要一个能给出形状的样本（台阶给半格、
         * 完整方块给整格），不需要精确到某一个方块；候选为空时返回 {@code null}，
         * 调用方应跳过这个部件（说明配方引用了空标签，多半是配置错误）。</p>
         *
         * @return 代表方块；无法确定时为 {@code null}
         */
        @Nullable
        public Block representative() {
            List<Block> candidates = candidates();
            return candidates.isEmpty() ? null : candidates.get(0);
        }
    }

    /**
     * 取方块注册 ID 的字符串形式，供候选排序使用（未注册方块排最前，理论上不会出现）。
     *
     * @param block 方块
     * @return 注册 ID 字符串
     */
    private static String blockId(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        return id == null ? "" : id.toString();
    }

    /**
     * 把一个部件还原成日志用的短描述（{@code core} / {@code block:xxx} / {@code tag:#xxx}）。
     *
     * <p>只用于「同一个坐标被写了多个部件」的警告，让作者一眼看出是哪两种描述在冲突。</p>
     *
     * @param part 部件
     * @return 短描述
     */
    private static String describe(Part part) {
        if (part.core()) {
            return "core";
        }
        if (part.block() != null) {
            return "block:" + blockId(part.block());
        }
        if (part.tag() != null) {
            return "tag:#" + part.tag().location();
        }
        return "?";
    }

    /**
     * 8 种结构朝向变换（4 旋转 × 2 镜像），Y 轴不变。
     *
     * <p>顺序为「绕 Y 轴旋转 0° / 90° / 180° / 270°」，再各做一次 X 镜像；
     * 合起来正好是正方形的二面体群 D4 的全部 8 个元素，两两互异。</p>
     */
    public static final List<UnaryOperator<BlockPos>> TRANSFORMS = List.of(
            // 旋转 0°：(x, z)
            p -> p,
            // 旋转 90°（俯视逆时针）：(x, z) -> (-z, x)
            p -> new BlockPos(-p.getZ(), p.getY(), p.getX()),
            // 旋转 180°：(x, z) -> (-x, -z)
            p -> new BlockPos(-p.getX(), p.getY(), -p.getZ()),
            // 旋转 270°：(x, z) -> (z, -x)
            p -> new BlockPos(p.getZ(), p.getY(), -p.getX()),
            // 镜像 + 旋转 0°：(x, z) -> (-x, z)
            p -> new BlockPos(-p.getX(), p.getY(), p.getZ()),
            // 镜像 + 旋转 90°：(x, z) -> (z, x)
            p -> new BlockPos(p.getZ(), p.getY(), p.getX()),
            // 镜像 + 旋转 180°：(x, z) -> (x, -z)
            p -> new BlockPos(p.getX(), p.getY(), -p.getZ()),
            // 镜像 + 旋转 270°：(x, z) -> (-z, -x)
            p -> new BlockPos(-p.getZ(), p.getY(), -p.getX())
    );

    /** 配方的部件列表，构造时复制成不可变列表。 */
    private final List<Part> parts;

    /** 配方 ID（来自资源路径，如 {@code starwardhearth:star_altar_level_i1}）；预览平局时用作确定性兜底。 */
    private final ResourceLocation id;

    /** 匹配优先级：多份配方同时匹配时，值大者优先被判定（默认 0）。 */
    private final int priority;

    /**
     * 星引等级：只与星引结构有关（由本 json 定义），为日后建造不同等级星引做准备（默认 1）。
     * 在多配方同时匹配时充当**第二判定关键字**：优先级相同时，等级高者优先（见
     * {@code MultiblockValidator#outranks}）。
     */
    private final int level;

    /**
     * 是否接受镜像朝向（默认 {@code true}）。
     *
     * <p>为 {@code false} 时只用 {@link #TRANSFORMS} 的前 4 个旋转，不把结构左右翻转。
     * 用于有正反方向的非对称结构：默认祭坛是中心对称的，镜像对它没有意义。</p>
     */
    private final boolean mirror;

    private StructureRecipe(ResourceLocation id, List<Part> parts, int priority, int level, boolean mirror) {
        this.id = id;
        this.parts = List.copyOf(parts);
        this.priority = priority;
        this.level = level;
        this.mirror = mirror;
    }

    /**
     * 返回配方 ID。
     *
     * @return 配方 ID（命名空间 + 路径）
     */
    public ResourceLocation id() {
        return id;
    }

    /**
     * 返回匹配优先级。
     *
     * @return 优先级（值大者优先）
     */
    public int priority() {
        return priority;
    }

    /**
     * 返回星引等级。
     *
     * @return 等级
     */
    public int level() {
        return level;
    }

    /**
     * 是否接受镜像朝向。
     *
     * @return 接受镜像返回 {@code true}
     */
    public boolean mirrors() {
        return mirror;
    }

    /**
     * 本配方实际参与判定的朝向变换数量：接受镜像时 8 个，否则只有 4 种旋转。
     *
     * <p>调用方遍历 {@link #TRANSFORMS} 时用这个数当上界，而不是固定 8。</p>
     *
     * @return 朝向变换数量（4 或 8）
     */
    public int transformCount() {
        return mirror ? TRANSFORMS.size() : 4;
    }

    /**
     * 从一份 JSON 对象解析结构配方。
     *
     * <p>解析失败（缺 parts、部件无 pos、引用未知方块等）返回 {@code null} 并记警告，
     * 单个部件格式错误时跳过该部件，不影响同配方其余部件。</p>
     *
     * @param id   配方 ID（来自资源路径）
     * @param json 配方的 JSON 对象
     * @return 解析出的配方；整体无效时返回 {@code null}
     */
    @Nullable
    public static StructureRecipe fromJson(ResourceLocation id, JsonObject json) {
        if (!json.has("parts") || !json.get("parts").isJsonArray()) {
            LOGGER.warn("多方块结构配方 {} 缺少 parts 数组，已跳过", id);
            return null;
        }
        JsonArray partsJson = json.getAsJsonArray("parts");
        if (partsJson.size() == 0) {
            LOGGER.warn("多方块结构配方 {} 的 parts 为空，已跳过", id);
            return null;
        }

        List<Part> parts = new ArrayList<>(partsJson.size());
        int coreCount = 0;
        // 本份配方里出现过的无法识别字段：跨部件去重，最后统一点一条警告——
        // 一个 50 部件的配方若每个部件都写错同一个字段，逐部件警告会刷 50 条
        Set<String> unknownFields = new LinkedHashSet<>();
        // 同一坐标出现的部件描述：部件之间是「与」关系，两个不同方块永远不可能同时成立，
        // 这类配方会「加载成功、但永远配不上」，比直接报错更难查——收集起来统一警告一次
        Map<BlockPos, List<String>> positionParts = new LinkedHashMap<>();
        // 是否有部件同时写了多个方块描述（core / tag / block）
        boolean multipleDescriptions = false;
        for (JsonElement element : partsJson) {
            if (!element.isJsonObject()) {
                LOGGER.warn("多方块结构配方 {} 存在非对象部件，已跳过该部件", id);
                continue;
            }
            JsonObject partJson = element.getAsJsonObject();
            // 初步合法性检查：部件里若出现 item / count / ingredient 等合成表专用字段，
            // 说明玩家照着合成表写顺手了，整份配方直接判为无效（不静默跳过该部件继续加载）。
            if (hasCraftingField(id, partJson)) {
                return null;
            }
            // 收集本部件里配方不认识的字段（JsonObject 保序，LinkedHashSet 跟着保序，日志稳定好复现）
            for (String field : partJson.keySet()) {
                if (!PART_FIELDS.contains(field)) {
                    unknownFields.add(field);
                }
            }
            // core 部件校验：结构只能有一个控制器（星核），且它的偏移必须是 [0,0,0]（锚点即星核自身）。
            boolean hasCore = partJson.has("core") && partJson.get("core").getAsBoolean();
            if (hasCore) {
                coreCount++;
                if (!isCoreAtOrigin(partJson)) {
                    LOGGER.warn("多方块结构配方 {} 的 core 部件 pos 必须是 [0,0,0]（锚点即星核自身），已放弃加载整份配方", id);
                    return null;
                }
            }
            // 同一个部件只能描述一种方块：同时写 core / tag / block 时按 core > tag > block 取第一个，
            // 其余静默丢弃——这同样是「写了但不生效」，点名警告一次
            if ((hasCore ? 1 : 0) + (partJson.has("tag") ? 1 : 0) + (partJson.has("block") ? 1 : 0) > 1) {
                multipleDescriptions = true;
            }
            Part part;
            try {
                part = parsePart(id, partJson);
            } catch (Exception e) {
                // 单个部件解析失败（例如方块 / 标签 ID 格式非法）只跳过该部件，不拖垮整个配方
                LOGGER.warn("多方块结构配方 {} 解析部件失败：{}", id, e.getMessage());
                continue;
            }
            if (part != null) {
                parts.add(part);
                // 记录这个坐标上出现了什么描述，返回前统一检查重复坐标
                positionParts.computeIfAbsent(part.offset(), key -> new ArrayList<>())
                        .add(describe(part));
            }
        }

        if (parts.isEmpty()) {
            LOGGER.warn("多方块结构配方 {} 没有任何有效部件，已跳过", id);
            return null;
        }
        // 结构必须且只能有一个控制器（core）；没有 core 就无法锚定星核，多个 core 语义矛盾。
        if (coreCount != 1) {
            LOGGER.warn("多方块结构配方 {} 必须且只能有一个 core 部件（当前 {} 个），已放弃加载整份配方", id, coreCount);
            return null;
        }
        // 可选字段：priority 是多配方同时匹配时的第一判定关键字（值大者优先，默认 0）；
        // level 是星引等级（只与结构有关，被 json 定义，默认 1），优先级相同时等级高者优先
        int priority = json.has("priority") ? json.get("priority").getAsInt() : 0;
        int level = json.has("level") ? json.get("level").getAsInt() : 1;
        // 可选：镜像朝向。默认 true 保持历史行为，旧配方不需要改。
        boolean mirror = !json.has("mirror") || json.get("mirror").getAsBoolean();
        // 同一坐标写了多个部件：部件之间是「与」关系，两个不同方块 / 不同标签几乎必然永远配不上。
        // 这种配方「加载成功、实际永远无法激活」，比直接报错更难查——点名警告并说明正确写法。
        List<String> duplicatedPositions = new ArrayList<>();
        for (Map.Entry<BlockPos, List<String>> entry : positionParts.entrySet()) {
            if (entry.getValue().size() > 1) {
                duplicatedPositions.add(entry.getKey() + " → " + entry.getValue());
            }
        }
        if (!duplicatedPositions.isEmpty()) {
            LOGGER.warn("多方块结构配方 {} 在同一个坐标写了多个部件 {}——部件是「与」关系，"
                    + "只有所有条件同时满足结构才成立；两个不同方块 / 不同标签的部件几乎必然永远配不上。"
                    + "想表达「这一格可以是 A 或 B」，请改用物品标签，或拆成多份配方", id, duplicatedPositions);
        }
        if (multipleDescriptions) {
            LOGGER.warn("多方块结构配方 {} 有部件同时写了多个方块描述（core / tag / block），"
                    + "按 core > tag > block 只取第一个，其余被忽略", id);
        }
        // 未知字段的警告放在最后（配方已通过全部校验、即将真正载入）：配方本身无效时
        // 前面已经有一条更根本的报错，再叠一条只会干扰排查。整份配方只警告一次。
        if (!unknownFields.isEmpty()) {
            LOGGER.warn("多方块结构配方 {} 的部件里有无法识别的字段 {}，已忽略——部件只认 pos / core / tag / block；"
                    + "当前版本不支持按方块状态限定（例如台阶上下半砖的 type），写在这里不会生效", id, unknownFields);
        }
        return new StructureRecipe(id, parts, priority, level, mirror);
    }

    /**
     * 初步检查部件对象是否误用了「合成表专用字段」。
     *
     * <p>多方块结构配方的部件只允许 {@code core} / {@code tag} / {@code block} 三种描述
     * （外加坐标 {@code pos}）；一旦出现 {@code item} / {@code count} / {@code ingredient} /
     * {@code result} 等合成表字段，说明玩家照着合成表的写法写顺手了。本方法用于在解析前
     * 拦住这类错误，让整份配方直接判为无效并给出针对性警告。</p>
     *
     * @param id       配方 ID（用于日志）
     * @param partJson 部件 JSON 对象
     * @return 命中合成表字段返回 {@code true}（该部件、乃至整份配方都应判为无效）
     */
    private static boolean hasCraftingField(ResourceLocation id, JsonObject partJson) {
        for (String field : CRAFTING_FIELDS) {
            if (partJson.has(field)) {
                if ("type".equals(field)) {
                    // "type" 在合成表里指配方类型，但部件里写它多半是想限定方块状态
                    // （例如台阶的 type=top）。当前版本没有状态匹配，说清楚比让人继续猜“改成 block 就好”
                    LOGGER.warn("多方块结构配方 {} 的部件写了 \"type\"——它不能用来限定方块状态"
                            + "（台阶上下半砖这类当前版本不支持），部件只认 pos / core / tag / block。已放弃加载整份配方", id);
                } else {
                    LOGGER.warn("多方块结构配方 {} 的部件误用了合成表字段 \"{}\"——结构配方只认 core / tag / block，"
                            + "请把 \"item\" 改成 \"block\"（或按需改用 tag）。已放弃加载整份配方", id, field);
                }
                return true;
            }
        }
        return false;
    }

    /**
     * 判断 core 部件的偏移是否为 [0,0,0]（锚点即星核自身）。
     *
     * <p>结构配方以「星核坐标」为锚点展开成员清单，core 部件必须落在原点，否则
     * {@code transformedOffsets} 展开出的星核坐标会与真实星核错位，激活 / 判定全部失真。</p>
     *
     * @param partJson 部件 JSON 对象（已确认含 {@code core} 且为 true）
     * @return pos 为 [0,0,0] 返回 {@code true}；缺失 / 格式错 / 非原点返回 {@code false}
     */
    private static boolean isCoreAtOrigin(JsonObject partJson) {
        if (!partJson.has("pos") || !partJson.get("pos").isJsonArray()) {
            return false;
        }
        JsonArray posArr = partJson.getAsJsonArray("pos");
        if (posArr.size() != 3) {
            return false;
        }
        return posArr.get(0).getAsInt() == 0
                && posArr.get(1).getAsInt() == 0
                && posArr.get(2).getAsInt() == 0;
    }

    /**
     * 解析单个部件对象。
     *
     * @param id      配方 ID（用于日志）
     * @param partJson 部件 JSON 对象
     * @return 部件；无效时返回 {@code null}
     */
    @Nullable
    private static Part parsePart(ResourceLocation id, JsonObject partJson) {
        if (!partJson.has("pos") || !partJson.get("pos").isJsonArray()) {
            LOGGER.warn("多方块结构配方 {} 的部件缺少 pos，已跳过该部件", id);
            return null;
        }
        JsonArray posArr = partJson.getAsJsonArray("pos");
        if (posArr.size() != 3) {
            LOGGER.warn("多方块结构配方 {} 的 pos 必须是 [x,y,z] 三元组，已跳过该部件", id);
            return null;
        }
        BlockPos offset = new BlockPos(
                posArr.get(0).getAsInt(),
                posArr.get(1).getAsInt(),
                posArr.get(2).getAsInt());

        // 优先级：core（星核本体）> tag（标签宽松匹配）> block（钉死指定方块）
        if (partJson.has("core") && partJson.get("core").getAsBoolean()) {
            return new Part(offset, state -> state.is(ModBlocks.STAR_CORE.get()), null, null, true);
        }
        if (partJson.has("tag")) {
            // 保留 new ResourceLocation(String)：1.20.1 里虽被标过时（仅警告），
            // 但 parse 是 1.21 才引入，换成它反而编译失败
            TagKey<Block> tag = BlockTags.create(new ResourceLocation(partJson.get("tag").getAsString()));
            return new Part(offset, state -> state.is(tag), tag, null, false);
        }
        if (partJson.has("block")) {
            String blockId = partJson.get("block").getAsString();
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(blockId));
            if (block == null || block == Blocks.AIR) {
                LOGGER.warn("多方块结构配方 {} 引用了未知方块 {}，已跳过该部件", id, blockId);
                return null;
            }
            return new Part(offset, state -> state.is(block), null, block, false);
        }

        LOGGER.warn("多方块结构配方 {} 的部件 {} 既没有 core，也没有 tag / block，已跳过该部件", id, offset);
        return null;
    }

    /**
     * 找出匹配到 {@code corePos} 的朝向变换索引。
     *
     * <p>按 {@link #TRANSFORMS} 的前 {@link #transformCount()} 项顺序枚举（{@code mirror}
     * 为 {@code false} 时只含旋转），返回<b>第一个</b>匹配的变换索引；没有任何变换匹配时
     * 返回 {@code -1}。激活结构时用它拿到「用了哪个朝向」，进而把部件展开成成员坐标清单
     * 锁定进星核方块实体。</p>
     *
     * @param level   所在世界
     * @param corePos 锚点（星核）坐标
     * @return 匹配的变换索引；不匹配返回 {@code -1}
     */
    public int findMatch(Level level, BlockPos corePos) {
        for (int i = 0; i < transformCount(); i++) {
            if (matchesUnder(TRANSFORMS.get(i), level, corePos)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 判断指定朝向变换下，以 {@code corePos} 为锚点的结构是否匹配。
     *
     * @param transform 朝向变换
     * @param level     所在世界
     * @param corePos   锚点（星核）坐标
     * @return 该变换下全部部件匹配返回 {@code true}
     */
    private boolean matchesUnder(UnaryOperator<BlockPos> transform, Level level, BlockPos corePos) {
        for (Part part : parts) {
            BlockState state = level.getBlockState(corePos.offset(transform.apply(part.offset())));
            if (!part.matcher().test(state)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 返回指定朝向变换下，所有部件经变换后的偏移列表（不含锚点）。
     *
     * <p>供激活时展开成员清单使用：把偏移列表逐项加上星核坐标，即得到该朝向下的
     * 成员方块绝对坐标清单，锁定进星核方块实体。</p>
     *
     * @param transform 朝向变换
     * @return 该变换下所有部件的偏移列表
     */
    public List<BlockPos> transformedOffsets(UnaryOperator<BlockPos> transform) {
        List<BlockPos> result = new ArrayList<>(parts.size());
        for (Part part : parts) {
            result.add(transform.apply(part.offset()));
        }
        return result;
    }

    /**
     * 返回全部部件（只读）。
     *
     * <p>供“建造预览”使用：它需要对每个部件同时判定“是否已就位”并知道“该放什么”，
     * 因此需要拿到 {@link Part} 本身，而不是只拿偏移。</p>
     *
     * @return 不可变部件列表
     */
    public List<Part> parts() {
        return parts;
    }
}
