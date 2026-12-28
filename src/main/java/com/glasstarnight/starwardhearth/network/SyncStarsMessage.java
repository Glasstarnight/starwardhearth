package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.client.ClientStarCache;
import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.star.StarEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 服务端 → 客户端：**整份**星空数据（每个维度的星星档案列表 + 每颗星的领域几何）。
 *
 * <p>只同步坐标与名字、不同步方块，因此无论星引所在区块是否加载，
 * 客户端都能得到完整的星空数据；星引增删、改名时服务端会重发全量快照。</p>
 *
 * <p><b>为什么要带维度</b>：跨维度传送要求客户端知道“这颗星在哪个世界”，
 * 否则两颗坐标相同、维度不同的星无法区分。此前每个包只带一个维度的列表，
 * 客户端缓存也就只有一份；现在改成“维度 → 列表”的映射整份下发，客户端收到即
 * 全量替换，服务端与客户端不会因为漏发而长期不一致（星引增删是低频操作，
 * 一次激活一条包，代价可以忽略）。</p>
 *
 * <p><b>为什么每颗星还要带两个领域格数</b>：客户端要做“快接近星引领域边界”的
 * 纯视觉提示，就必须知道每颗星核**实际**的水平半径与垂直半高。这两个数不能由客户端
 * 自己从等级 × 本地配置推——风味会把几何按倍率放大 / 缩小，而风味的倍率数值只在
 * 数据包与服务端配置里，客户端只拿到展示文本。让服务端把算好的格数捎过来，
 * 客户端就只剩几何判断与渲染，既不会随“整合包改了风味”而漂移，也不需要按区块
 * 加载去读方块实体（远处的领域同样有效）。{@code 0} 表示这颗星此刻没有领域。</p>
 *
 * <p><b>为什么还要带一个挖掘速度倍率</b>：1.20.1 的方块破坏进度由客户端自己的
 * {@code getDestroyProgress} 计算，客户端不参与的话服务端改 {@code BreakSpeed} 玩家看不到；
 * 而客户端读不到风味数值。服务端把每颗星的 `domain_mine_speed` 合并结果（已按等级乘方、
 * 各风味相乘）捎过来，客户端只按“玩家在不在领域里”相乘，不必复现合并逻辑。</p>
 *
 * <p>名字按“创建者 + 自定义名”两段下发，默认名字的文案由客户端按本地语言拼装。</p>
 */
public class SyncStarsMessage {

    /** 网络包中星核身份 UUID 的最大字符数（UUID 字符串固定 36，留足余量）。 */
    private static final int MAX_ID_LENGTH = 64;

    /** 网络包中创建者名字的最大字符数（原版玩家名上限 16，这里留足余量）。 */
    private static final int MAX_OWNER_LENGTH = 64;

    /** 网络包中创建者 UUID 的最大字符数（UUID 字符串固定 36 字符，这里留足余量）。 */
    private static final int MAX_OWNER_UUID_LENGTH = 64;

    /** 网络包中自定义名字的最大字符数。 */
    private static final int MAX_CUSTOM_NAME_LENGTH = 64;

    /** 维度 ID → 该维度内全部星星档案（每颗星对应一个星核）。 */
    private final Map<ResourceLocation, List<StarEntry>> starsByDimension;

    /** 星核身份 → 该星核的领域几何（只在真的有领域时出现）。 */
    private final Map<UUID, DomainGeometry> domainBounds;

    /**
     * 星核身份 → 该星核的**领域挖掘速度倍率**（只记录真设定了 `domain_mine_speed` 的星，其余缺省 1.0）。
     *
     * <p>客户端要参与挖掘速度的计算（1.20.1 的破坏进度由客户端算），但客户端读不到风味数值；
     * 让服务端把这一个数捎在快照里，客户端就不需要理解风味定义或复现合并逻辑。</p>
     */
    private final Map<UUID, Double> mineRates;

    /**
     * 星核身份 → 它的领域边界提示颜色（0xRRGGBB）。
     *
     * <p>风味可以带一个 {@code color} 字段；客户端用它给边界星尘上色，让「这片领地是什么性格」
     * 在几百格外就看得见。没有风味给颜色的星核不出现，渲染端用默认暖金。</p>
     */
    private final Map<UUID, Integer> domainColors;

    /**
     * 该玩家**灰显（忽略）**的星核身份集合。
     *
     * <p>这些星照常下发（仍然出现在星空里、仍然能看名字），但客户端会画成暗色、
     * 长按不传送；按 {@code I} 可取消忽略，长按两次可从自己的星空移除。
     * 个人隐藏的星不下发，所以不会出现在这里。</p>
     */
    private final Set<UUID> ignoredIds;

    /**
     * 构造同步消息。
     *
     * @param starsByDimension 维度 ID → 该维度的星星档案列表（编码时会复制一份不可变列表）
     * @param domainBounds     星核身份 → 领域几何；没有领域的星核不出现
     * @param mineRates        星核身份 → 领域挖掘速度倍率；没设定倍率的星核不出现（缺省 1.0）
     * @param domainColors     星核身份 → 领域边界颜色（0xRRGGBB）；没有颜色时不出现
     * @param ignoredIds       该玩家灰显（忽略）的星核身份集合
     */
    public SyncStarsMessage(Map<ResourceLocation, List<StarEntry>> starsByDimension,
                            Map<UUID, DomainGeometry> domainBounds,
                            Map<UUID, Double> mineRates,
                            Map<UUID, Integer> domainColors,
                            Set<UUID> ignoredIds) {
        Map<ResourceLocation, List<StarEntry>> copy = new LinkedHashMap<>();
        starsByDimension.forEach((dimension, stars) -> copy.put(dimension, List.copyOf(stars)));
        this.starsByDimension = Collections.unmodifiableMap(copy);
        this.domainBounds = Collections.unmodifiableMap(new LinkedHashMap<>(domainBounds));
        this.mineRates = Collections.unmodifiableMap(new LinkedHashMap<>(mineRates));
        this.domainColors = Collections.unmodifiableMap(new LinkedHashMap<>(domainColors));
        this.ignoredIds = Set.copyOf(ignoredIds);
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public SyncStarsMessage(FriendlyByteBuf buffer) {
        int dimensionCount = buffer.readVarInt();
        Map<ResourceLocation, List<StarEntry>> decoded = new LinkedHashMap<>();
        Map<UUID, DomainGeometry> bounds = new LinkedHashMap<>();
        Map<UUID, Double> rates = new LinkedHashMap<>();
        Map<UUID, Integer> colors = new LinkedHashMap<>();
        Set<UUID> ignored = new LinkedHashSet<>();
        for (int i = 0; i < dimensionCount; i++) {
            ResourceLocation dimension = buffer.readResourceLocation();
            List<WireEntry> entries = buffer.readList(SyncStarsMessage::readEntry);
            List<StarEntry> stars = new ArrayList<>(entries.size());
            for (WireEntry wire : entries) {
                stars.add(wire.entry());
                bounds.put(wire.entry().id(), wire.bounds());
                if (wire.mineRate() != 1.0D) {
                    rates.put(wire.entry().id(), wire.mineRate());
                }
                if (wire.color() >= 0) {
                    colors.put(wire.entry().id(), wire.color());
                }
                if (wire.ignored()) {
                    ignored.add(wire.entry().id());
                }
            }
            decoded.put(dimension, List.copyOf(stars));
        }
        this.starsByDimension = Collections.unmodifiableMap(decoded);
        this.domainBounds = Collections.unmodifiableMap(bounds);
        this.mineRates = Collections.unmodifiableMap(rates);
        this.domainColors = Collections.unmodifiableMap(colors);
        this.ignoredIds = Set.copyOf(ignored);
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(starsByDimension.size());
        starsByDimension.forEach((dimension, stars) -> {
            buffer.writeResourceLocation(dimension);
            buffer.writeCollection(stars, (buf, entry) -> writeEntry(buf, entry,
                    domainBounds.getOrDefault(entry.id(), DomainGeometry.NONE),
                    mineRates.getOrDefault(entry.id(), 1.0D),
                    domainColors.getOrDefault(entry.id(), -1),
                    ignoredIds.contains(entry.id())));
        });
    }

    /**
     * 写入一颗星星的档案。
     *
     * @param buffer  网络缓冲区
     * @param entry   星星档案
     * @param bounds  这颗星的领域几何（没有领域时传 {@link DomainGeometry#NONE}）
     * @param mineRate 这颗星的领域挖掘速度倍率（没设定时传 1.0）
     * @param color   领域边界颜色（-1 = 默认色）
     * @param ignored 这颗星是否被该玩家灰显（忽略）
     */
    private static void writeEntry(FriendlyByteBuf buffer, StarEntry entry, DomainGeometry bounds,
                                   double mineRate, int color, boolean ignored) {
        buffer.writeUtf(entry.id().toString(), MAX_ID_LENGTH);
        buffer.writeBlockPos(entry.pos());
        buffer.writeUtf(entry.owner(), MAX_OWNER_LENGTH);
        buffer.writeUtf(entry.ownerUuid(), MAX_OWNER_UUID_LENGTH);
        buffer.writeUtf(entry.customName(), MAX_CUSTOM_NAME_LENGTH);
        buffer.writeVarInt(entry.level());
        buffer.writeBoolean(entry.publicFlag());
        // 风味：星核悬停框要显示效果列表，客户端读不到服务器数据包里的风味定义，
        // 但风味等级可以直接跟着星空快照走（附加 / 升级后服务端会重发）
        buffer.writeVarInt(entry.flavors().size());
        entry.flavors().forEach((flavorId, flavorLevel) -> {
            buffer.writeResourceLocation(flavorId);
            buffer.writeVarInt(flavorLevel);
        });
        // 领域几何（服务端按等级 + 风味算好的实际格数）：客户端的边界提示用。
        // 0 = 没有领域，客户端据此跳过这颗星，也不会把 1 级星引误当成有领域
        buffer.writeVarInt(bounds.radius());
        buffer.writeVarInt(bounds.verticalHalf());
        // 领域挖掘速度倍率：客户端破坏进度要用；没设定时这里是 1.0
        buffer.writeDouble(mineRate);
        // 领域边界颜色：-1 = 默认暖金
        buffer.writeInt(color);
        // 该玩家是否灰显了这颗星：客户端据此画暗色、长按不传送
        buffer.writeBoolean(ignored);
    }

    /**
     * 读取一颗星星的档案与它的领域几何。
     *
     * @param buffer 网络缓冲区
     * @return 档案 + 几何
     */
    private static WireEntry readEntry(FriendlyByteBuf buffer) {
        UUID id = UUID.fromString(buffer.readUtf(MAX_ID_LENGTH));
        BlockPos pos = buffer.readBlockPos();
        String owner = buffer.readUtf(MAX_OWNER_LENGTH);
        String ownerUuid = buffer.readUtf(MAX_OWNER_UUID_LENGTH);
        String customName = buffer.readUtf(MAX_CUSTOM_NAME_LENGTH);
        int level = buffer.readVarInt();
        boolean publicFlag = buffer.readBoolean();
        int flavorCount = buffer.readVarInt();
        Map<ResourceLocation, Integer> flavors = new LinkedHashMap<>();
        for (int i = 0; i < flavorCount; i++) {
            flavors.put(buffer.readResourceLocation(), buffer.readVarInt());
        }
        DomainGeometry bounds = new DomainGeometry(buffer.readVarInt(), buffer.readVarInt());
        double mineRate = buffer.readDouble();
        int color = buffer.readInt();
        boolean ignored = buffer.readBoolean();
        return new WireEntry(new StarEntry(id, pos, owner, ownerUuid, customName, level, publicFlag, flavors),
                bounds, mineRate, color, ignored);
    }

    /**
     * 在客户端主线程处理：整份替换本地星空缓存。
     *
     * <p>用 {@link DistExecutor} 隔离客户端类，专用服务器上不会加载
     * {@code ClientStarCache}。</p>
     *
     * @param message 同步消息
     */
    public static void handle(SyncStarsMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientStarCache.replaceAll(message.starsByDimension(), message.domainBounds(),
                        message.mineRates(), message.domainColors(), message.ignoredIds()));
    }

    /**
     * 获取“维度 → 星星档案列表”的映射（测试或调试用）。
     *
     * @return 不可变映射
     */
    public Map<ResourceLocation, List<StarEntry>> starsByDimension() {
        return starsByDimension;
    }

    /**
     * 获取“星核身份 → 领域几何”的映射（测试或调试用）。
     *
     * @return 不可变映射
     */
    public Map<UUID, DomainGeometry> domainBounds() {
        return domainBounds;
    }

    /**
     * 获取“星核身份 → 领域挖掘速度倍率”的映射（测试或调试用）。
     *
     * @return 不可变映射；没设定倍率的星核不出现
     */
    public Map<UUID, Double> mineRates() {
        return mineRates;
    }

    /**
     * 获取“星核身份 → 领域边界颜色”的映射（测试或调试用）。
     *
     * @return 不可变映射；没有风味给颜色的星核不出现
     */
    public Map<UUID, Integer> domainColors() {
        return domainColors;
    }

    /**
     * 获取该玩家灰显（忽略）的星核身份集合（测试或调试用）。
     *
     * @return 不可变集合；没有灰显星时为空集合
     */
    public Set<UUID> ignoredIds() {
        return ignoredIds;
    }

    /**
     * 本次同步涉及的星星总数（日志用）。
     *
     * @return 所有维度的星星数量之和
     */
    public int totalStars() {
        return starsByDimension.values().stream().mapToInt(List::size).sum();
    }

    /**
     * 解码时的临时载体：一颗星 + 它的领域几何 + 是否灰显。
     *
     * @param entry    星星档案
     * @param bounds   领域几何
     * @param mineRate 领域挖掘速度倍率（缺省 1.0）
     * @param ignored  该玩家是否灰显了这颗星
     */
    private record WireEntry(StarEntry entry, DomainGeometry bounds, double mineRate,
                             int color, boolean ignored) {
    }
}
