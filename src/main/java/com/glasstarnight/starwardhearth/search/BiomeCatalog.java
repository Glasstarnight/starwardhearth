package com.glasstarnight.starwardhearth.search;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 当前维度可搜索群系的目录（群系模式的“左栏清单”）。
 *
 * <p><b>为什么从 {@code BiomeSource#possibleBiomes()} 取</b>：它返回该维度真正能出现的群系
 * （主世界不会列出下界群系，下界也不会列出主世界的），其它模组通过数据包加入的群系会自动出现，
 * 不需要硬编码；而且它只是一份注册表集合，**不加载任何区块**。</p>
 *
 * <p>它是原版 {@code /locate biome} 补全同源的数据源，因此“界面里能选的”与“实际能搜到的”
 * 天然一致——不会出现选了却永远找不到的目标。</p>
 *
 * <p>目录很轻（几十个 {@link ResourceLocation}），每次打开界面 / 发起搜索时现取即可，不做缓存：
 * 数据包 {@code /reload} 后群系会变，缓存反而要处理失效。</p>
 */
public final class BiomeCatalog {

    /** 工具类，禁止实例化。 */
    private BiomeCatalog() {
    }

    /**
     * 列出当前维度全部可搜索群系（按 ID 排序，保证两端顺序一致）。
     *
     * @param level 服务端维度
     * @return 群系 ID 列表（去重、已排序）
     */
    public static List<ResourceLocation> entries(ServerLevel level) {
        List<ResourceLocation> result = new ArrayList<>();
        for (Holder<Biome> holder : biomeSource(level).possibleBiomes()) {
            // 没有注册键的群系无法在网络里标识，直接跳过
            ResourceLocation id = holder.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null || result.contains(id)) {
                continue;
            }
            result.add(id);
        }
        // 与结构目录同一约定：按完整 ID 排序，服务端与客户端顺序一致
        result.sort(Comparator.comparing(ResourceLocation::toString));
        return List.copyOf(result);
    }

    /**
     * 按 ID 在当前维度的群系目录里找目标。
     *
     * <p>只在 {@code possibleBiomes()} 里找，而不是直接查全局注册表：这样“拿一个该维度不会生成的
     * 群系来搜”会被拒绝，不会让玩家把占星仪当成跨维度群系探测器。</p>
     *
     * @param level 服务端维度
     * @param id    群系 ID
     * @return 找到返回持有者；该维度没有这个群系时返回 {@code null}
     */
    @Nullable
    public static Holder<Biome> find(ServerLevel level, ResourceLocation id) {
        for (Holder<Biome> holder : biomeSource(level).possibleBiomes()) {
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
     * 取该维度的群系源（单次采样的入口也在它身上）。
     *
     * @param level 服务端维度
     * @return 群系源
     */
    private static BiomeSource biomeSource(ServerLevel level) {
        return level.getChunkSource().getGenerator().getBiomeSource();
    }
}
