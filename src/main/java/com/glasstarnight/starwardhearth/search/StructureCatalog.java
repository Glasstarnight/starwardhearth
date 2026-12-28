package com.glasstarnight.starwardhearth.search;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 当前维度可搜索结构的目录。
 *
 * <p><b>为什么从 {@code possibleStructureSets()} 取</b>：它返回该维度真正参与生成的结构集合
 * （主世界不会列出下界要塞，下界也不会列出要塞），比遍历全局 {@code Registries.STRUCTURE_SET}
 * 再猜维度要准确。其它模组通过数据包加入的结构集合会自动出现，不需要硬编码。</p>
 *
 * <p><b>为什么按结构列而不是按结构集合列</b>：集合是原版生成时的放置单位，里面的多个结构
 * 共用同一套放置规则、按权重二选一（下界要塞与堡垒遗迹同属一个集合）；玩家要搜的是具体结构，
 * 所以把集合展开成结构、按结构 ID 去重后列出。同一结构可能同时属于多个集合（模组 / 数据包常见），
 * 它的全部所属集合会一起记下，但只作为成本估算用（见 {@link #tightestSet}），
 * 真正的定位交给原版按结构处理。</p>
 *
 * <p>没有集合归属的结构原版 {@code /locate} 也找不到，这里同样不列，避免给出一个永远搜不到的目标。</p>
 *
 * <p>目录本身很轻（几十个结构 ID），每次打开界面 / 发起搜索时现取即可，
 * 不做缓存——数据包 {@code /reload} 后结构会变，缓存反而要处理失效。</p>
 */
public final class StructureCatalog {

    /** 工具类，禁止实例化。 */
    private StructureCatalog() {
    }

    /**
     * 目录项：结构注册 ID、持有者，以及当前维度里包含该结构的结构集合。
     *
     * @param id            结构注册 ID
     * @param holder        结构持有者
     * @param structureSets 包含该结构的结构集合持有者（同一集合不重复，按首次遇到顺序）
     */
    public record Entry(ResourceLocation id, Holder<Structure> holder,
                        List<Holder<StructureSet>> structureSets) {

        /**
         * 规范化构造：列表不可变。
         */
        public Entry {
            structureSets = List.copyOf(structureSets);
        }
    }

    /**
     * 列出当前维度全部可搜索的结构（按结构 ID 排序，保证两端顺序一致）。
     *
     * @param level 服务端维度
     * @return 目录项列表
     */
    public static List<Entry> entries(ServerLevel level) {
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        Map<ResourceLocation, Holder<Structure>> holders = new LinkedHashMap<>();
        Map<ResourceLocation, List<Holder<StructureSet>>> setsByStructure = new LinkedHashMap<>();
        for (Holder<StructureSet> setHolder : state.possibleStructureSets()) {
            // 没有成员的结构集合不会产生命中，跳过
            if (setHolder.value().structures().isEmpty()) {
                continue;
            }
            for (StructureSet.StructureSelectionEntry selection : setHolder.value().structures()) {
                Holder<Structure> structure = selection.structure();
                // 没有注册键的结构无法在网络里标识，直接跳过
                ResourceLocation structureId = structure.unwrapKey()
                        .map(ResourceKey::location).orElse(null);
                if (structureId == null) {
                    continue;
                }
                holders.putIfAbsent(structureId, structure);
                List<Holder<StructureSet>> sets = setsByStructure.computeIfAbsent(
                        structureId, id -> new ArrayList<>());
                // 同一结构可能被多个集合引用：按集合 ID 去重，避免重复计入成本
                if (!containsSet(sets, setHolder)) {
                    sets.add(setHolder);
                }
            }
        }
        List<ResourceLocation> ids = new ArrayList<>(holders.keySet());
        ids.sort(Comparator.comparing(ResourceLocation::toString));
        List<Entry> result = new ArrayList<>(ids.size());
        for (ResourceLocation id : ids) {
            result.add(new Entry(id, holders.get(id), setsByStructure.get(id)));
        }
        return List.copyOf(result);
    }

    /**
     * 判断集合列表里是否已经包含某个结构集合（按持有者引用或注册 ID 判等）。
     *
     * @param sets      已记录的集合持有者
     * @param candidate 待检查的集合持有者
     * @return 已包含返回 {@code true}
     */
    private static boolean containsSet(List<Holder<StructureSet>> sets, Holder<StructureSet> candidate) {
        ResourceLocation candidateId = candidate.unwrapKey()
                .map(ResourceKey::location).orElse(null);
        for (Holder<StructureSet> existing : sets) {
            if (existing == candidate) {
                return true;
            }
            ResourceLocation existingId = existing.unwrapKey()
                    .map(ResourceKey::location).orElse(null);
            if (candidateId != null && candidateId.equals(existingId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按 ID 在当前维度的目录里找结构。
     *
     * @param level 服务端维度
     * @param id    结构注册 ID
     * @return 找到返回目录项；该维度没有这个结构（不属于任何可搜索集合）时返回 {@code null}
     */
    @Nullable
    public static Entry find(ServerLevel level, ResourceLocation id) {
        for (Entry entry : entries(level)) {
            if (entry.id().equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /**
     * 取用于成本估算的“代表集合”：同一结构属于多个集合时取间距最小的那个。
     *
     * <p><b>为什么取间距最小的</b>：间距越小，原版一次定位要检查的候选区块越多、每 tick 能做的
     * 圆心数越少（{@link SearchBudget#densityCallsForSpacing}）；多集合时按最贵的情况估预算，
     * 宁可少排几个圆心也不让一次 tick 超时。这个集合只影响网格步长与每 tick 上限，
     * 不会限制搜索范围——原版定位收到的是目标结构本身，会自己遍历它所属的全部集合。</p>
     *
     * @param entry 结构目录项
     * @return 代表集合；没有任何集合归属时返回 {@code null}
     */
    @Nullable
    public static Holder<StructureSet> tightestSet(Entry entry) {
        Holder<StructureSet> tightest = null;
        int smallestSpacing = Integer.MAX_VALUE;
        for (Holder<StructureSet> set : entry.structureSets()) {
            int spacing = spacingOf(set);
            if (spacing < smallestSpacing) {
                smallestSpacing = spacing;
                tightest = set;
            }
        }
        return tightest;
    }

    /**
     * 结构集合的间距（区块）：随机散布取它的 spacing，其它放置方式按 16 区块兜底。
     *
     * @param holder 结构集合持有者
     * @return 间距（区块，至少 1）
     */
    private static int spacingOf(Holder<StructureSet> holder) {
        StructurePlacement placement = holder.value().placement();
        return placement instanceof RandomSpreadStructurePlacement spread
                ? Math.max(1, spread.spacing()) : 16;
    }

    /**
     * 结构显示名的翻译键（约定：{@code structure.<命名空间>.<路径>}）。
     *
     * <p>原版为每个结构都提供了这个键（例如下界要塞是 {@code structure.minecraft.fortress}）；
     * 数据包 / 模组结构没有翻译时由界面退回美化路径。</p>
     *
     * @param id 结构注册 ID
     * @return 翻译键
     */
    public static String displayNameKey(ResourceLocation id) {
        return "structure." + id.getNamespace() + "." + id.getPath();
    }
}
