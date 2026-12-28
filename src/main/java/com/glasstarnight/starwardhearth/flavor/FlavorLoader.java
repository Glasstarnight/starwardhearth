package com.glasstarnight.starwardhearth.flavor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry;
import com.glasstarnight.starwardhearth.api.FlavorResourceRegistry;
import com.glasstarnight.starwardhearth.api.SearchAlgorithmRegistry;
import com.glasstarnight.starwardhearth.api.StarwardHearthEvents;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.common.MinecraftForge;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 风味定义的加载器：扫描**所有命名空间**的 {@code flavors/*.json}，`/reload` 生效。
 *
 * <p>与 {@code multiblock/StructureRecipeLoader} 完全同一套范式：数据包（含玩家
 * {@code datapacks/}）重载时重建索引，单个文件坏掉只记警告、不打断其余风味。
 * 这样服主新增一种风味只需往数据包里丢一个 JSON，不必改代码、不必改 lang。</p>
 */
public final class FlavorLoader implements ResourceManagerReloadListener {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** JSON 解析器。 */
    private static final Gson GSON = new GsonBuilder().create();

    /** 资源路径前缀。 */
    private static final String FOLDER = "flavors";

    /** 文件后缀。 */
    private static final String SUFFIX = ".json";

    /** 单例：主类在 {@code AddReloadListenerEvent} 里注册它。 */
    public static final FlavorLoader INSTANCE = new FlavorLoader();

    /** 工具类，禁止实例化。 */
    private FlavorLoader() {
    }

    /**
     * 数据包重载时扫描并重建风味索引。
     *
     * @param manager 资源管理器，负责枚举 {@code flavors/*.json}
     */
    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        // 数据包从这里开始按 type 解析：先冻结注册表，保证同一份数据不会因注册时机不同而解析出不同结果。
        // 放在第一次重载而不是模组构造期，是为了让其他模组有时间在 FMLCommonSetupEvent 里注册。
        // 首次冻结前后发公开通知：附属可以在 RegistriesFreezing 里完成最后注册，冻结后不能再注册。
        if (!FlavorPrimitiveRegistry.isFrozen() || !FlavorResourceRegistry.isFrozen()
                || !SearchAlgorithmRegistry.isFrozen()) {
            MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.RegistriesFreezing());
            FlavorPrimitiveRegistry.freeze();
            FlavorResourceRegistry.freeze();
            SearchAlgorithmRegistry.freeze();
            MinecraftForge.EVENT_BUS.post(new StarwardHearthEvents.RegistriesFrozen());
        }
        List<FlavorType> flavors = new ArrayList<>();
        Map<ResourceLocation, Resource> files = manager.listResources(
                FOLDER, location -> location.getPath().endsWith(SUFFIX));
        for (Map.Entry<ResourceLocation, Resource> entry : files.entrySet()) {
            ResourceLocation file = entry.getKey();
            String path = file.getPath();
            String idPath = path.substring(FOLDER.length() + 1, path.length() - SUFFIX.length());
            // 1.20.1 只能用双参构造：fromNamespaceAndPath 是 1.21 才引入的
            ResourceLocation id = new ResourceLocation(file.getNamespace(), idPath);
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                FlavorType flavor = json == null ? null : FlavorType.fromJson(id, json);
                if (flavor != null) {
                    flavors.add(flavor);
                } else {
                    // 具体原因已由 FlavorType 逐项 warning（缺材料 / 图标推导不出 / 效果全解析失败），
                    // 这里不再重复一条笼统的「缺少材料 / 效果 / 图标」——那个提示会指错方向
                    LOGGER.debug("[StarwardHearth] 风味 {} 解析失败，已跳过（原因见上方警告）", id);
                }
            } catch (Exception e) {
                // 单个文件读取 / 解析失败只记警告，继续加载其余风味
                LOGGER.warn("[StarwardHearth] 加载风味 {} 失败：{}", id, e.getMessage());
            }
        }
        FlavorRegistry.replaceAll(flavors);
        LOGGER.info("[StarwardHearth] 已加载 {} 种风味", flavors.size());
    }
}
