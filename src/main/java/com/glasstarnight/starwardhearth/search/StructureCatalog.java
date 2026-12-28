package com.glasstarnight.starwardhearth.search;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 当前维度可搜索结构的目录。
 *
 * <p><b>为什么从 {@code possibleStructureSets()} 取</b>：它返回该维度真正参与生成的结构集合
 * （主世界不会列出下界要塞，下界也不会列出要塞），比遍历全局 {@code Registries.STRUCTURE_SET}
 * 再猜维度要准确。其它模组通过数据包加入的结构集合会自动出现，不需要硬编码。</p>
 *
 * <p>只列出“结构列表非空”的集合；没有集合归属的结构，原版 {@code /locate} 也找不到，
 * 这里同样不列，避免给出一个永远搜不到的目标。</p>
 *
 * <p>目录本身很轻（几十个 {@code ResourceLocation}），每次打开界面 / 发起搜索时现取即可，
 * 不做缓存——数据包 {@code /reload} 后结构会变，缓存反而要处理失效。</p>
 */
public final class StructureCatalog {

    /** 工具类，禁止实例化。 */
    private StructureCatalog() {
    }

    /**
     * 目录项：结构集合的注册 ID、持有者，以及集合内各结构的注册 ID。
     *
     * <p>{@code structureIds} 是给客户端拼显示名用的：原版只提供结构名翻译
     * （{@code structure.minecraft.ancient_city}），不提供结构集合名翻译
     * （{@code structure_set.minecraft.ancient_cities}），缺了它界面就只能显示英文美化 ID。</p>
     *
     * @param id           结构集合 ID
     * @param holder       结构集合持有者
     * @param structureIds 集合内结构的注册 ID（按集合定义顺序，去重）
     */
    public record Entry(ResourceLocation id, Holder<StructureSet> holder,
                        List<ResourceLocation> structureIds) {

        /**
         * 取结构集合本体。
         *
         * @return 结构集合
         */
        public StructureSet set() {
            return holder.value();
        }
    }

    /**
     * 列出当前维度全部可搜索的结构集合（按 ID 排序，保证两端顺序一致）。
     *
     * @param level 服务端维度
     * @return 目录项列表
     */
    public static List<Entry> entries(ServerLevel level) {
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        List<Entry> result = new ArrayList<>();
        for (Holder<StructureSet> holder : state.possibleStructureSets()) {
            // 没有注册键的集合无法在网络里标识，直接跳过
            ResourceLocation id = holder.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null || holder.value().structures().isEmpty()) {
                continue;
            }
            List<ResourceLocation> structureIds = new ArrayList<>();
            for (StructureSet.StructureSelectionEntry selection : holder.value().structures()) {
                selection.structure().unwrapKey()
                        .map(ResourceKey::location)
                        .filter(structureId -> !structureIds.contains(structureId))
                        .ifPresent(structureIds::add);
            }
            result.add(new Entry(id, holder, List.copyOf(structureIds)));
        }
        result.sort(Comparator.comparing(entry -> entry.id().toString()));
        return result;
    }

    /**
     * 按 ID 在当前维度的目录里找结构集合。
     *
     * @param level 服务端维度
     * @param id    结构集合 ID
     * @return 找到返回持有者；该维度没有这个集合时返回 {@code null}
     */
    @Nullable
    public static Holder<StructureSet> find(ServerLevel level, ResourceLocation id) {
        for (Holder<StructureSet> holder : level.getChunkSource().getGeneratorState().possibleStructureSets()) {
            boolean matches = holder.unwrapKey()
                    .map(key -> key.location().equals(id))
                    .orElse(false);
            if (matches) {
                return holder;
            }
        }
        return null;
    }

    /**
     * 把结构集合展开成原版定位 API 需要的 {@link HolderSet}。
     *
     * <p>1.20.1 的 {@code StructureSet#structures()} 是「结构 + 权重」列表，
     * 这里只取结构本身；权重只影响生成时的选择概率，不影响定位。</p>
     *
     * @param set 结构集合
     * @return 结构持有者集合
     */
    public static HolderSet<Structure> structuresOf(StructureSet set) {
        List<Holder<Structure>> holders = new ArrayList<>();
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            holders.add(entry.structure());
        }
        return HolderSet.direct(holders);
    }

    /**
     * 结构集合显示名的翻译键（约定：{@code structure_set.<命名空间>.<路径>}）。
     *
     * @param id 结构集合 ID
     * @return 翻译键
     */
    public static String displayNameKey(ResourceLocation id) {
        return "structure_set." + id.getNamespace() + "." + id.getPath();
    }
}
