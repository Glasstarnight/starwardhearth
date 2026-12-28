package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.flavor.FlavorIngredient;
import com.glasstarnight.starwardhearth.network.FlavorDefinitionsMessage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端缓存的服务端风味定义（供星核悬停框显示效果名与极性）。
 *
 * <p>收到 {@link FlavorDefinitionsMessage} 即整份替换。缓存里只有“怎么显示”，没有数值：
 * 层级、倍率之类的强度由星核方块实体上的等级现场决定。</p>
 *
 * <p><b>随定义一起下发的还有两样东西</b>：材料条件（物品 tooltip 反向查询「这件物品能当
 * 哪些风味的材料」用，见 {@link #matching}）与服务端 {@code flavor.enabled} 的权威值
 * （联机服上客户端本地 toml 代表不了服务器，悬停框据此标「风味玩法已停用」，见
 * {@link #serverEnabled}）。缓存用 {@code LinkedHashMap} 保序，tooltip 里的排列才稳定；
 * 每次整份替换 / 清空 {@link #revision()} 自增——{@code /reload} 只重发定义、方块实体数据
 * 不变，悬停框的缓存必须靠它才会失效。</p>
 */
public final class ClientFlavorDefinitions {

    /** 风味 ID → 展示数据（保留服务端下发顺序：tooltip 里的排列才稳定）。 */
    private static Map<ResourceLocation, FlavorDefinitionsMessage.Display> byId = Map.of();

    /**
     * 物品 → 命中风味（惰性缓存）。
     *
     * <p><b>为什么需要它</b>：{@code ItemTooltipEvent} 在 {@code ItemStack#getTooltipLines}
     * 里触发，而容器界面悬停物品时**每帧**都会重新拼 tooltip。风味是数据包可扩展的，
     * 整合包塞几十种风味时，线性扫描会把每帧的 tooltip 渲染变成几十次材料匹配。
     * 按物品惰性缓存后，每种物品只算一次。</p>
     *
     * <p>只在客户端主线程读写（tooltip 与网络包处理都在主线程），所以用普通 {@link HashMap}；
     * {@link #replaceAll} 与 {@link #clear} 会整体清空它。</p>
     */
    private static final Map<Item, List<FlavorDefinitionsMessage.Display>> byItem = new HashMap<>();

    /**
     * 服务端此刻是否启用风味玩法（随定义一起下发）。
     *
     * <p>默认 {@code true}：还没收到下发（登录瞬间 / 旧协议）时不要误报“已停用”。
     * 服务端关闭总开关时，悬停框据此在风味标题行右侧标红字。</p>
     */
    private static volatile boolean serverEnabled = true;

    /**
     * 服务端风味定义版本（随定义包下发）。
     *
     * <p>用来和星核方块实体同步过来的净结果版本比对：对不上说明净结果是 `/reload` 之前
     * 算的旧快照，此时宁可**不标删除线**、并提示刷新，也不要按旧规则标出错误的覆盖关系。
     * 未收到定义包时为 {@code -1}（视为“未知”，不参与判旧）。</p>
     */
    private static volatile int serverRevision = -1;

    /** 工具类，禁止实例化。 */
    private ClientFlavorDefinitions() {
    }

    /**
     * 定义版本：每次整份替换 / 清空都自增。
     *
     * <p>悬停框按方块实体数据缓存行列表，但风味名与效果文本来自这里——`/reload` 只重发
     * 风味定义、方块实体数据不变，缓存必须有这个版本号才能跟着失效。</p>
     */
    private static int revision;

    /**
     * 接收服务端下发的整份风味定义（由网络包在客户端主线程调用）。
     *
     * @param definitions        风味 ID → 展示数据
     * @param enabled            服务端此刻是否启用风味玩法
     * @param definitionRevision 服务端风味定义版本
     */
    public static void replaceAll(Map<ResourceLocation, FlavorDefinitionsMessage.Display> definitions,
                                  boolean enabled, int definitionRevision) {
        // 用 LinkedHashMap 保序：服务端按风味 ID 排过序，tooltip 里才有一致的排列
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(definitions));
        // 定义换了，按物品缓存的命中结果全部作废
        byItem.clear();
        serverEnabled = enabled;
        serverRevision = definitionRevision;
        revision++;
    }

    /**
     * 查一件物品能当哪些风味的材料（物品 tooltip 用）。
     *
     * <p>反向匹配需要每个风味的材料条件，所以这套数据随风味定义一起下发；
     * 标签在客户端同样可用（{@code stack.is(TagKey)}），不需要额外查服务端。</p>
     *
     * @param stack 待查询的物品
     * @return 命中的风味展示数据（顺序与下发一致）；一个都不命中时返回空列表
     */
    public static List<FlavorDefinitionsMessage.Display> matching(ItemStack stack) {
        if (stack.isEmpty() || byId.isEmpty()) {
            return List.of();
        }
        // 按物品惰性缓存：同一种物品只做一次全量匹配（tooltip 每帧都会问一次）
        return byItem.computeIfAbsent(stack.getItem(), item -> {
            List<FlavorDefinitionsMessage.Display> hits = new ArrayList<>();
            // 材料条件只看物品类型（具体 ID 或物品标签），不读 NBT，所以按 Item 缓存是安全的
            ItemStack probe = new ItemStack(item);
            for (FlavorDefinitionsMessage.Display display : byId.values()) {
                for (FlavorIngredient ingredient : display.ingredients()) {
                    if (ingredient.matches(probe)) {
                        hits.add(display);
                        break;
                    }
                }
            }
            return List.copyOf(hits);
        });
    }

    /**
     * 清空缓存（退出世界时调用，避免下一个世界沿用上一份定义）。
     *
     * <p>开关状态一起复位成 {@code true}：下一个世界还没收到下发前不该显示“已停用”。</p>
     */
    public static void clear() {
        byId = Map.of();
        byItem.clear();
        serverEnabled = true;
        // 复位成“未知”：下一个世界还没收到定义包前不算过期
        serverRevision = -1;
        revision++;
    }

    /**
     * 定义版本（每次替换 / 清空都变）。
     *
     * @return 版本号
     */
    public static int revision() {
        return revision;
    }

    /**
     * 服务端是否启用风味玩法。
     *
     * @return 服务端下发过 {@code false} 时返回 {@code false}；未收到过下发时返回 {@code true}
     */
    public static boolean serverEnabled() {
        return serverEnabled;
    }

    /**
     * 服务端风味定义版本（随定义包下发）。
     *
     * @return 版本号；还没收到定义包时返回 {@code -1}
     */
    public static int serverRevision() {
        return serverRevision;
    }

    /**
     * 按 ID 取风味的展示数据。
     *
     * @param id 风味 ID
     * @return 展示数据；服务端没有这种风味时返回 {@code null}
     */
    @Nullable
    public static FlavorDefinitionsMessage.Display byId(@Nullable ResourceLocation id) {
        return id == null ? null : byId.get(id);
    }

    /**
     * 全部风味：**风味 ID → 展示数据**（保序，顺序与下发一致，服务端按 ID 排过序）。
     *
     * <p>星引手记的「风味图鉴」章靠它自动生成每一节——整合包往数据包里加一种风味、
     * 客户端收到新定义后重新打开书就会多一节，不必改任何内容文件。返回 {@link Map}
     * 而不是单列展示数据，是因为书里的节 id 需要稳定的风味 ID（图标可能重复）。</p>
     *
     * @return 风味 ID 到展示数据的不可变映射；还没收到下发时为空表
     */
    public static Map<ResourceLocation, FlavorDefinitionsMessage.Display> all() {
        return byId;
    }
}
