package com.glasstarnight.starwardhearth.flavor;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 已加载风味的**运行期索引**（数据包重载后整体替换）。
 *
 * <p>服务端与客户端共用这一份索引：服务端拿它判定材料、合并效果；客户端拿它把风味 ID
 * 翻译成展示文本。客户端那份来自 {@code FlavorDefinitionsMessage} 的下发（见
 * {@code client/ClientFlavorDefinitions}），不直接读文件——联机服上客户端读不到服务器的
 * {@code data/} 目录。</p>
 *
 * <p><b>反向查询按“物品 → 命中风味”惰性缓存</b>：材料条件只看物品类型（具体物品 ID 或物品
 * 标签），同一物品在本次定义下的匹配结果不会变，所以按 {@link Item} 缓存；
 * {@code replaceAll} 时整体清空（数据包改材料 / 改标签后重算）。不做“物品 → 风味”的静态
 * 哈希表——标签是数据包动态内容，静态表反倒要额外处理重载边界。</p>
 */
public final class FlavorRegistry {

    /**
     * 风味 ID → 定义。
     *
     * <p>用 {@code volatile}：数据包重载在客户端 / 服务端线程各跑一次，而查询可能发生在
     * 另一个线程（单人游戏里 Render thread 与 Server thread 共享这一份静态索引）。
     * 不加的话极端情况下服务端可能一直读到空索引，表现为“材料怎么右键都没反应”。</p>
     */
    private static volatile Map<ResourceLocation, FlavorType> byId = Map.of();

    /** 全部风味（按 ID 排序，保证遍历顺序稳定）；同样需要跨线程可见。 */
    private static volatile List<FlavorType> ordered = List.of();

    /**
     * 服务端匹配缓存：物品 → 命中风味。
     *
     * <p><b>为什么需要它</b>：{@code FlavorTossHandler} 在玩家**每一次丢弃物品**时都会调
     * {@link #matching}（包括丢垃圾），整合包塞几十种风味时每次都要全量扫描；而材料条件只看
     * 物品类型（具体 ID 或物品标签），不读 NBT，所以按 {@link Item} 缓存是安全的。
     * {@link #replaceAll} 换索引时整体清空，不会留下旧定义的结果。</p>
     *
     * <p>匹配只在服务端主线程调用（丢弃事件 / 风味操作），但 {@code replaceAll} 按设计可能在
     * 另一线程发生（数据包重载），因此用 {@link ConcurrentHashMap}，并在缓存项里记下当时的
     * {@link #revision}：重载恰好发生在计算途中时，下一次查询会发现版本不符而重算，不会把
     * 旧定义的结果一直用下去。</p>
     */
    private static final Map<Item, Cached> MATCH_CACHE = new ConcurrentHashMap<>();

    /**
     * 一条匹配缓存：命中结果 + 计算它时的定义版本。
     *
     * @param revision 计算时的 {@link FlavorRegistry#revision()}
     * @param matches  命中的风味（不可变）
     */
    private record Cached(int revision, List<FlavorType> matches) {
    }

    /**
     * 风味定义版本：每次整份替换（数据包重载 / 下发）自增。
     *
     * <p><b>生命周期 = 一次服务端进程</b>：不落盘、不跨重启。它只是“净结果快照由哪一版定义
     * 算出来的”版本戳，不是存档状态。服务器重启后从 0 重新开始也没关系——同步出去的净结果
     * 与下发的定义包都来自同一次进程，数值仍然可比。</p>
     */
    private static volatile int revision;

    /** 工具类，禁止实例化。 */
    private FlavorRegistry() {
    }

    /**
     * 整体替换风味索引（加载器与网络下发共用）。
     *
     * @param flavors 新的一批风味；同 ID 后者覆盖前者
     */
    public static void replaceAll(List<FlavorType> flavors) {
        Map<ResourceLocation, FlavorType> index = new LinkedHashMap<>();
        for (FlavorType flavor : flavors) {
            index.put(flavor.id(), flavor);
        }
        List<FlavorType> sorted = new ArrayList<>(index.values());
        sorted.sort(Comparator.comparing(flavor -> flavor.id().toString()));
        byId = Collections.unmodifiableMap(new LinkedHashMap<>(index));
        ordered = List.copyOf(sorted);
        // 定义换了，按物品缓存的匹配结果全部作废（否则新风味要等重启才能被认出来）
        MATCH_CACHE.clear();
        // 定义换了，之前算出来的净结果快照就过期了；客户端据此判断“要不要相信旧数值”
        revision++;
    }

    /**
     * 当前风味定义版本。
     *
     * @return 自增版本号；服务端进程内有效
     */
    public static int revision() {
        return revision;
    }

    /**
     * 按 ID 取风味定义。
     *
     * @param id 风味 ID
     * @return 定义；未加载时返回 {@code null}
     */
    @Nullable
    public static FlavorType byId(@Nullable ResourceLocation id) {
        return id == null ? null : byId.get(id);
    }

    /**
     * 全部已加载风味（按 ID 排序）。
     *
     * @return 不可变列表
     */
    public static List<FlavorType> all() {
        return ordered;
    }

    /**
     * 找出所有接受这个物品的风味（一个物品可以命中多种，**全部返回**）。
     *
     * @param stack 玩家手上的物品
     * @return 命中的风味列表；没有命中时为空列表
     */
    public static List<FlavorType> matching(ItemStack stack) {
        if (stack.isEmpty() || ordered.isEmpty()) {
            return List.of();
        }
        // 按物品惰性缓存：材料条件不读 NBT，所以同一物品只需扫描一次；
        // 同时记下定义版本，/reload 恰好落在计算途中时下一次会重算（见 MATCH_CACHE 注释）
        int currentRevision = revision;
        Cached cached = MATCH_CACHE.get(stack.getItem());
        if (cached != null && cached.revision() == currentRevision) {
            return cached.matches();
        }
        ItemStack probe = new ItemStack(stack.getItem());
        List<FlavorType> matches = new ArrayList<>();
        for (FlavorType flavor : ordered) {
            if (flavor.matches(probe)) {
                matches.add(flavor);
            }
        }
        List<FlavorType> result = List.copyOf(matches);
        MATCH_CACHE.put(stack.getItem(), new Cached(currentRevision, result));
        return result;
    }

    /**
     * 当前是否一个风味都没有加载。
     *
     * @return 空返回 {@code true}
     */
    public static boolean isEmpty() {
        return ordered.isEmpty();
    }
}
