package com.glasstarnight.starwardhearth.multiblock;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 多方块结构配方的加载器。
 *
 * <p>实现 {@link ResourceManagerReloadListener}，在数据包（含玩家 {@code datapacks/}）
 * 重载时扫描<b>所有命名空间</b>下 {@code multiblock/*.json} 文件，解析成
 * {@link StructureRecipe} 列表并缓存。判定（{@link MultiblockValidator}）与解除
 * （{@link MultiblockStructure}）都读取这份缓存。</p>
 *
 * <p>加载失败（JSON 损坏、字段缺失等）只记警告，不打断游戏；玩家放一份新的
 * {@code *.json} 到数据包后执行 {@code /reload} 即可被识别。</p>
 */
public final class StructureRecipeLoader implements ResourceManagerReloadListener {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Gson 实例，供解析配方 JSON 使用。 */
    private static final Gson GSON = new GsonBuilder().create();

    /** {@code multiblock/} 资源路径前缀。 */
    private static final String FOLDER = "multiblock";

    /** {@code .json} 后缀。 */
    private static final String SUFFIX = ".json";

    /** 已加载的配方缓存，重载时整体重建。 */
    private static final List<StructureRecipe> RECIPES = new ArrayList<>();

    /**
     * 数据包代际：每次重载自增。
     *
     * <p>{@link StructureRecipe.Part} 的候选方块缓存按它失效——标签内容只在数据包重载时
     * 变化，重载后缓存自然重算。放在加载器上而不是让每个 Part 自己监听重载事件，
     * 是为了让「谁负责重载」只有一个事实来源。</p>
     */
    private static volatile int revision;

    /** 单例：主类在 {@code AddReloadListenerEvent} 里注册它，实例本身无状态。 */
    public static final StructureRecipeLoader INSTANCE = new StructureRecipeLoader();

    private StructureRecipeLoader() {
    }

    /**
     * 数据包重载时扫描并重建配方缓存。
     *
     * @param manager 资源管理器，负责枚举 {@code multiblock/*.json}
     */
    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        RECIPES.clear();

        // 枚举所有命名空间（本模组 + 原版 + 其它模组 + 玩家数据包）下的 multiblock/*.json
        Map<ResourceLocation, Resource> files = manager.listResources(
                FOLDER, location -> location.getPath().endsWith(SUFFIX));

        for (Map.Entry<ResourceLocation, Resource> entry : files.entrySet()) {
            ResourceLocation file = entry.getKey();
            // 去掉 "multiblock/" 前缀与 ".json" 后缀，得到配方 ID（如 starwardhearth:star_altar）
            String path = file.getPath();
            String idPath = path.substring(FOLDER.length() + 1, path.length() - SUFFIX.length());
            // 保留 new ResourceLocation(ns, path)：1.20.1 里虽被标过时（仅警告），
            // 但 fromNamespaceAndPath 是 1.21 才引入，换成它反而编译失败（见 ModNetwork 同类注释）
            ResourceLocation id = new ResourceLocation(file.getNamespace(), idPath);

            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                StructureRecipe recipe = StructureRecipe.fromJson(id, json);
                if (recipe != null) {
                    RECIPES.add(recipe);
                }
            } catch (Exception e) {
                // 单个文件读取 / 解析失败只记警告，继续加载其余配方
                LOGGER.warn("加载多方块结构配方 {} 失败：{}", id, e.getMessage());
            }
        }

        LOGGER.info("[StarwardHearth] 已加载 {} 个多方块结构配方", RECIPES.size());
        // 放在日志之后再自增：保证这一代的配方已经全部就位，缓存失效后读到的是新标签
        revision++;
    }

    /**
     * 返回当前已加载的全部结构配方。
     *
     * @return 不可变配方列表
     */
    public static List<StructureRecipe> recipes() {
        return List.copyOf(RECIPES);
    }

    /**
     * 当前数据包代际（供 {@link StructureRecipe.Part} 的候选缓存判定是否失效）。
     *
     * @return 代际号，每次重载 +1
     */
    public static int revision() {
        return revision;
    }
}
