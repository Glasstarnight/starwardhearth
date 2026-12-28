import com.glasstarnight.starwardhearth.domain.DomainGeometry;
import com.glasstarnight.starwardhearth.api.FlavorFace;
import com.glasstarnight.starwardhearth.network.GuideRulesPayload;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryPageMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeHistoryRequestMessage;
import com.glasstarnight.starwardhearth.network.NetFlavorSummary;
import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import com.glasstarnight.starwardhearth.network.SyncStarsMessage;
import com.glasstarnight.starwardhearth.api.SearchKind;
import com.glasstarnight.starwardhearth.star.DiscoveryEntry;
import com.glasstarnight.starwardhearth.star.StarEntry;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 网络层纯逻辑断言：净结果字段清单 + 三个包的 encode → decode 往返。
 *
 * <p>风险是「手工编解码顺序写错不会报错」：encode 与 decode 是两段独立的读写序列，
 * 错位后客户端只会拿到一堆看起来合理的数字（等级变半径、倍率变时长），
 * 编译期与其它断言都看不见。单机 dev 环境更糟——两端跑同一份代码，
 * 只有真正读写不对称时才会暴露，而那时已经上服务器了。</p>
 */
final class NetworkCheck {

    private NetworkCheck() {
    }

    static void run() {
        netSummaryFilledFields();
        legacyFlagsDecoded();
        structurePreviewRoundTrip();
        structurePreviewDecodeLimits();
        syncStarsRoundTrip();
        guideRulesRoundTrip();
        astrolabeHistoryRoundTrip();
    }

    /**
     * 净结果的「有值字段清单」：它决定悬停框画哪些行。
     *
     * <p>关键语义是**三态与倍数分开判断**：{@code hasGeometry} 为 true 时即使倍率恰好 1.0
     * 也必须出现在清单里（互相抵消要显示出来），而 {@code feedFood >= 0} 把 0 当作有效设定。
     * 这两处写反都不会编译报错，只表现为「玩家看不见」。</p>
     */
    private static void netSummaryFilledFields() {
        Check.isTrue("EMPTY.filledFields() 为空", NetFlavorSummary.EMPTY.filledFields().isEmpty());

        NetFlavorSummary fall = new SummaryBuilder().fallDamage(true).build();
        Check.isTrue("三态 true 出现 fallDamage", fall.filledFields().contains("fallDamage"));
        Check.isTrue("三态 null 不出现 spawn", !fall.filledFields().contains("spawn"));

        NetFlavorSummary geometry = new SummaryBuilder().hasGeometry(true).radius(1.0).build();
        Check.isTrue("hasGeometry 且倍率 1.0 仍要显示", geometry.filledFields().contains("geometry"));
        NetFlavorSummary search = new SummaryBuilder().hasSearch(true).search(1.0).build();
        Check.isTrue("hasSearch 且倍率 1.0 仍要显示", search.filledFields().contains("search"));

        NetFlavorSummary rate = new SummaryBuilder()
                .rates(new NetFlavorSummary.Rates(1.0, null, null, null)).build();
        Check.isTrue("damageTaken=1.0 仍要显示", rate.filledFields().contains("damageTaken"));

        NetFlavorSummary fed = new SummaryBuilder().extras(netExtras(id("minecraft:haste"), 0, false)).build();
        Check.isTrue("feedFood=0 是有效设定", fed.filledFields().contains("feed"));
        NetFlavorSummary unfed = new SummaryBuilder().extras(netExtras(id("minecraft:haste"), -1, false)).build();
        Check.isTrue("feedFood=-1 不显示", !unfed.filledFields().contains("feed"));

        NetFlavorSummary toll = new SummaryBuilder().extras(new NetFlavorSummary.Extras(false, -1, -1.0F, -1,
                List.of(), List.of(), List.of(), 0, 0, Map.of(id("minecraft:stick"), 2), null, 0)).build();
        Check.isTrue("tollItems 非空出现", toll.filledFields().contains("tollItems"));
        Check.isTrue("tollHunger=0 不出现", !toll.filledFields().contains("tollHunger"));

        NetFlavorSummary gate = new SummaryBuilder()
                .gate(new NetFlavorSummary.Gate(0, 0, null, 0, id("minecraft:weakness"), 100, List.of(), 0))
                .build();
        Check.isTrue("entryEffect 非空出现", gate.filledFields().contains("entryEffect"));

        NetFlavorSummary pulse = new SummaryBuilder()
                .pulse(new NetFlavorSummary.Pulse(1, 0, 0, 0, 0, 0.0F)).build();
        Check.isTrue("pulse 非空出现", pulse.filledFields().contains("pulse"));

        // 外部资源展示行：save/load 往返 + filledFields 点名（写错 key 不会编译报错，只会静默丢失）
        CompoundTag extraTag = new CompoundTag();
        ListTag extraList = new ListTag();
        CompoundTag extraEntry = new CompoundTag();
        extraEntry.putString("id", "testmod:test_rate");
        extraEntry.putString("face", "DOMAIN");
        extraEntry.putBoolean("positive", true);
        CompoundTag extraText = new CompoundTag();
        extraText.putString("zh_cn", "测试");
        extraText.putString("en_us", "test");
        extraEntry.put("text", extraText);
        // 可翻译字段：客户端优先按玩家语言解析，服务端文本只作回退
        extraEntry.putString("translation_key", "item.minecraft.bread");
        ListTag extraArgs = new ListTag();
        extraArgs.add(StringTag.valueOf("测试参数"));
        extraEntry.put("translation_args", extraArgs);
        extraList.add(extraEntry);
        extraTag.put("extra_rows", extraList);
        NetFlavorSummary withExtra = NetFlavorSummary.load(extraTag);
        Check.isTrue("extraRows 出现于 filledFields", withExtra.filledFields().contains("extraRows"));
        Check.eq("extraRows 读回一条", withExtra.extraRows().size(), 1);
        if (withExtra.extraRows().size() == 1) {
            Check.eq("extraRows 文本保真", withExtra.extraRows().get(0).text().resolve("zh_cn"), "测试");
            Check.isTrue("extraRows 面保真", withExtra.extraRows().get(0).face() == FlavorFace.DOMAIN);
            Check.isTrue("extraRows 翻译键保真",
                    withExtra.extraRows().get(0).translatable() != null
                            && "item.minecraft.bread".equals(withExtra.extraRows().get(0).translatable().key()));
            Check.eq("extraRows 翻译参数保真", withExtra.extraRows().get(0).translatable().args().size(), 1);
        }
        CompoundTag savedExtra = new CompoundTag();
        withExtra.save(savedExtra);
        NetFlavorSummary reloadedExtra = NetFlavorSummary.load(savedExtra);
        Check.eq("extraRows save→load 往返条数", reloadedExtra.extraRows().size(), 1);
        if (reloadedExtra.extraRows().size() == 1) {
            Check.isTrue("extraRows 翻译键 save→load 往返",
                    reloadedExtra.extraRows().get(0).translatable() != null
                            && "item.minecraft.bread".equals(reloadedExtra.extraRows().get(0).translatable().key()));
        }
    }

    /**
     * 协议 40 的旧同步包：净结果还没有「每字段一个 key」，规则压在两字节位标志里。
     *
     * <p><b>为什么这条必须单独测</b>：旧格式**只读不写**，新代码永远走不到它——只有老存档 /
     * 老端发来的净结果会命中。所以它是全项目最容易被当成死代码顺手删掉的一段，
     * 而位含义写错既不报错也不崩：玩家只会看到一片「干净但失效」的领地
     * （规则读成 null、悬停框一行不画）。</p>
     *
     * <p>三态是成对位：存在位 = 0 时必须读出 {@code null}（没设定），而不是 {@code false}
     * （设定成关闭）——这两者在悬停框上一个是「不画」一个是「画成关闭」，混淆等于骗玩家。</p>
     */
    private static void legacyFlagsDecoded() {
        // flags1：bit0 hasDomain、bit1/2 fallDamage、bit3/4 spawn、bit5/6 explosion、bit7 露天
        // flags2：bit0 hasGeometry、bit1 hasSearch、bit2 shatter、bit3/4 sleep

        // 全位 1：三态全 true
        CompoundTag allSet = new CompoundTag();
        allSet.putByte("flags1", (byte) 0xFF);
        allSet.putByte("flags2", (byte) 0x1F);
        NetFlavorSummary legacy = NetFlavorSummary.load(allSet);
        Check.isTrue("旧包 hasDomain", legacy.hasDomain());
        Check.isTrue("旧包 fallDamage=true", Boolean.TRUE.equals(legacy.fallDamage()));
        Check.isTrue("旧包 spawn=true", Boolean.TRUE.equals(legacy.spawn()));
        Check.isTrue("旧包 explosion=true", Boolean.TRUE.equals(legacy.explosion()));
        Check.isTrue("旧包 sleep=true", Boolean.TRUE.equals(legacy.sleep()));
        Check.isTrue("旧包 hasGeometry", legacy.hasGeometry());
        Check.isTrue("旧包 hasSearch", legacy.hasSearch());
        Check.isTrue("旧包 treatAsOutdoors", legacy.treatAsOutdoors());
        Check.isTrue("旧包 shatter", legacy.shatter());

        // 只给存在位（值位为 0）：三态必须是 false，不能读成 null
        CompoundTag allFalse = new CompoundTag();
        allFalse.putByte("flags1", (byte) (0x01 | 0x02 | 0x08 | 0x20));
        allFalse.putByte("flags2", (byte) 0x08);
        NetFlavorSummary off = NetFlavorSummary.load(allFalse);
        Check.isTrue("旧包 fallDamage=false", Boolean.FALSE.equals(off.fallDamage()));
        Check.isTrue("旧包 spawn=false", Boolean.FALSE.equals(off.spawn()));
        Check.isTrue("旧包 explosion=false", Boolean.FALSE.equals(off.explosion()));
        Check.isTrue("旧包 sleep=false", Boolean.FALSE.equals(off.sleep()));

        // 存在位为 0：三态必须是 null（没设定）
        CompoundTag unset = new CompoundTag();
        unset.putByte("flags1", (byte) 0x01);
        unset.putByte("flags2", (byte) 0x00);
        NetFlavorSummary none = NetFlavorSummary.load(unset);
        Check.isTrue("旧包 fallDamage 未设定为 null", none.fallDamage() == null);
        Check.isTrue("旧包 spawn 未设定为 null", none.spawn() == null);
        Check.isTrue("旧包 explosion 未设定为 null", none.explosion() == null);
        Check.isTrue("旧包 sleep 未设定为 null", none.sleep() == null);

        // 有 has_domain 必须走新格式：否则新包里残留的 flags1 会被误读成规则
        CompoundTag mixed = new CompoundTag();
        mixed.putByte("flags1", (byte) 0xFF);
        mixed.putBoolean("has_domain", true);
        NetFlavorSummary fresh = NetFlavorSummary.load(mixed);
        Check.isTrue("有 has_domain 时不读旧位（fallDamage 为 null）", fresh.fallDamage() == null);
        Check.isTrue("有 has_domain 时 hasDomain 取新值", fresh.hasDomain());

        // 空 tag 直接落到 EMPTY 单例，不是新对象
        Check.isTrue("空 tag 读成 EMPTY", NetFlavorSummary.load(new CompoundTag()) == NetFlavorSummary.EMPTY);
    }

    /**
     * 建造预览包：条目列表 + 可选标签 + 头部六个字段。
     *
     * <p>{@code Entry} 的标签是「有 / 无」两种形态，{@code Header} 有 6 个字段，
     * 这两处最容易在加字段时忘了同步另一侧。清除包是特例（只写一个布尔），
     * 多写一个字节客户端就会把后面的数据当成条目数。</p>
     */
    private static void structurePreviewRoundTrip() {
        ResourceLocation pillar = new ResourceLocation("starwardhearth:altar_pillar");
        ResourceLocation slab = new ResourceLocation("minecraft:oak_slab");
        ResourceLocation stone = new ResourceLocation("minecraft:stone");
        BlockPos core = new BlockPos(12, 64, -7);
        BlockPos firstOffset = new BlockPos(-3, 1, 0);
        BlockPos secondOffset = new BlockPos(0, -1, 0);
        List<StructurePreviewMessage.Entry> entries = List.of(
                new StructurePreviewMessage.Entry(firstOffset, List.of(slab, stone), pillar),
                new StructurePreviewMessage.Entry(secondOffset, List.of(stone), null));

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        new StructurePreviewMessage(core, entries, 240,
                new StructurePreviewMessage.Header(2, 5, 3, 7, 9, true)).encode(buffer);
        StructurePreviewMessage decoded = new StructurePreviewMessage(buffer);

        Check.isTrue("预览包不是清除包", !decoded.isClear());
        Check.eq("预览包锚点", decoded.corePos(), core);
        Check.eq("预览包条目数", decoded.entries().size(), entries.size());
        Check.eq("预览包首件偏移（三个 short）", decoded.entries().get(0).offset(), firstOffset);
        Check.eq("预览包首件候选列表", decoded.entries().get(0).blockIds(), List.of(slab, stone));
        Check.eq("预览包首件标签", decoded.entries().get(0).tag(), pillar);
        Check.eq("预览包次件无标签", decoded.entries().get(1).tag(), null);
        Check.eq("预览包时长", decoded.durationTicks(), 240);
        Check.eq("预览包头部 index", decoded.header().index(), 2);
        Check.eq("预览包头部 total", decoded.header().total(), 5);
        Check.eq("预览包头部 level", decoded.header().level(), 3);
        Check.eq("预览包头部 matched", decoded.header().matched(), 7);
        Check.eq("预览包头部 parts", decoded.header().parts(), 9);
        Check.isTrue("预览包头部 truncated", decoded.header().truncated());

        // 清除包只写一个布尔：长度必须是 1，多写的字段会让客户端把后续字节当条目数。
        FriendlyByteBuf clearBuffer = new FriendlyByteBuf(Unpooled.buffer());
        new StructurePreviewMessage().encode(clearBuffer);
        Check.eq("清除包编码长度（只有 1 个布尔）", clearBuffer.readableBytes(), 1);
        StructurePreviewMessage cleared = new StructurePreviewMessage(clearBuffer);
        Check.isTrue("清除包 isClear", cleared.isClear());
        Check.eq("清除包锚点为零", cleared.corePos(), BlockPos.ZERO);
        Check.eq("清除包无条目", cleared.entries().size(), 0);
        Check.eq("清除包时长为零", cleared.durationTicks(), 0);
    }

    /**
     * 建造预览包的解码上限：条目数与单格候选数越界必须直接抛 {@link IllegalArgumentException}，
     * 不在客户端上尝试按伪计数分配内存。
     *
     * <p>解码在客户端主线程执行；{@code new ArrayList<>(count)} 会按报头里的 count 直接分配，
     * 一个被篡改 / 协议错位的巨大计数就是一次 OOM。因此越界要拒绝，
     * 而恰好等于上限必须能正常解码（上限本身不是拒绝条件）。</p>
     */
    private static void structurePreviewDecodeLimits() {
        int maxEntries = StructurePreviewMessage.MAX_ENTRIES;
        int maxCandidates = StructurePreviewMessage.MAX_CANDIDATES;

        FriendlyByteBuf tooManyEntries = previewHeaderBuffer();
        tooManyEntries.writeVarInt(maxEntries + 1);
        Check.isTrue("预览包条目数超上限应被拒绝", decodeRejected(tooManyEntries));

        FriendlyByteBuf negativeEntries = previewHeaderBuffer();
        negativeEntries.writeVarInt(-1);
        Check.isTrue("预览包条目数为负应被拒绝", decodeRejected(negativeEntries));

        FriendlyByteBuf tooManyCandidates = previewHeaderBuffer();
        tooManyCandidates.writeVarInt(1);
        tooManyCandidates.writeShort(0);
        tooManyCandidates.writeShort(0);
        tooManyCandidates.writeShort(0);
        tooManyCandidates.writeVarInt(maxCandidates + 1);
        Check.isTrue("预览包候选数超上限应被拒绝", decodeRejected(tooManyCandidates));

        FriendlyByteBuf negativeCandidates = previewHeaderBuffer();
        negativeCandidates.writeVarInt(1);
        negativeCandidates.writeShort(0);
        negativeCandidates.writeShort(0);
        negativeCandidates.writeShort(0);
        negativeCandidates.writeVarInt(-1);
        Check.isTrue("预览包候选数为负应被拒绝", decodeRejected(negativeCandidates));

        // 恰好等于上限：条目数 = MAX_ENTRIES、每格 0 候选（解码层允许，服务端不会发 0 候选）
        FriendlyByteBuf boundaryEntries = previewHeaderBuffer();
        boundaryEntries.writeVarInt(maxEntries);
        for (int i = 0; i < maxEntries; i++) {
            boundaryEntries.writeShort(i);
            boundaryEntries.writeShort(0);
            boundaryEntries.writeShort(0);
            boundaryEntries.writeVarInt(0);
            boundaryEntries.writeBoolean(false);
        }
        boundaryEntries.writeVarInt(20);
        StructurePreviewMessage decodedBoundary = new StructurePreviewMessage(boundaryEntries);
        Check.eq("条目数 = 上限时解码成功", decodedBoundary.entries().size(), maxEntries);

        // 恰好等于上限：单格候选数 = MAX_CANDIDATES
        FriendlyByteBuf boundaryCandidates = previewHeaderBuffer();
        boundaryCandidates.writeVarInt(1);
        boundaryCandidates.writeShort(0);
        boundaryCandidates.writeShort(0);
        boundaryCandidates.writeShort(0);
        boundaryCandidates.writeVarInt(maxCandidates);
        ResourceLocation stone = new ResourceLocation("minecraft:stone");
        for (int i = 0; i < maxCandidates; i++) {
            boundaryCandidates.writeResourceLocation(stone);
        }
        boundaryCandidates.writeBoolean(false);
        boundaryCandidates.writeVarInt(20);
        StructurePreviewMessage decodedCandidates = new StructurePreviewMessage(boundaryCandidates);
        Check.eq("候选数 = 上限时解码成功",
                decodedCandidates.entries().get(0).blockIds().size(), maxCandidates);
    }

    /**
     * 写一份非清除预览包到「条目数」之前的固定前缀，供上限用例接着写非法 / 边界计数。
     *
     * @return 前缀已写好的缓冲区
     */
    private static FriendlyByteBuf previewHeaderBuffer() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        buffer.writeBoolean(false);
        buffer.writeBlockPos(BlockPos.ZERO);
        buffer.writeVarInt(1);
        buffer.writeVarInt(1);
        buffer.writeVarInt(1);
        buffer.writeVarInt(0);
        buffer.writeVarInt(1);
        buffer.writeBoolean(false);
        return buffer;
    }

    /**
     * 解码一份预览包并判断是否被 {@link IllegalArgumentException} 拒绝。
     *
     * @param buffer 待解码缓冲区
     * @return 抛出 IllegalArgumentException 返回 {@code true}
     */
    private static boolean decodeRejected(FriendlyByteBuf buffer) {
        try {
            new StructurePreviewMessage(buffer);
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    /**
     * 星空快照包：按维度分组的星表 + 三张按星核 ID 索引的附加表 + 忽略集合。
     *
     * <p>这个包有一个「编码时合并、解码时拆回」的往返：星档案的领域几何 / 挖掘倍率 /
     * 边界颜色 / 忽略位并不在 {@link StarEntry} 里，而是编码时并进同一条记录、解码时
     * 再按条件放回各自 map（倍率 1.0、颜色 -1、未忽略都不入表）。一旦条件写反，
     * 客户端会拿到「有领域但没颜色」或「没忽略却被灰显」的星，而服务端毫无察觉。</p>
     */
    private static void syncStarsRoundTrip() {
        UUID starId = UUID.fromString("6f1c8a52-3b1e-4d0a-9a7c-2f5b0d8e4c11");
        StarEntry star = new StarEntry(starId, new BlockPos(100, 70, -200),
                "Alice", "uuid-alice", "家乡之星", 2, true,
                Map.of(new ResourceLocation("starwardhearth:exploration"), 3));
        Map<ResourceLocation, List<StarEntry>> byDimension = new LinkedHashMap<>();
        byDimension.put(new ResourceLocation("minecraft:overworld"), List.of(star));
        byDimension.put(new ResourceLocation("minecraft:the_nether"), List.of());

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        new SyncStarsMessage(byDimension,
                Map.of(starId, new DomainGeometry(48, 12)),
                Map.of(starId, 1.5D),
                Map.of(starId, 0x123456),
                Set.of(starId)).encode(buffer);
        SyncStarsMessage decoded = new SyncStarsMessage(buffer);

        Check.eq("星表维度数", decoded.starsByDimension().size(), 2);
        List<StarEntry> overworld = decoded.starsByDimension()
                .get(new ResourceLocation("minecraft:overworld"));
        Check.isTrue("主世界维度仍在", overworld != null);
        Check.eq("主世界星数", overworld == null ? -1 : overworld.size(), 1);
        Check.eq("星星档案整体一致", overworld == null ? null : overworld.get(0), star);
        Check.isTrue("空维度也保留",
                decoded.starsByDimension().containsKey(new ResourceLocation("minecraft:the_nether")));
        Check.eq("领域几何", decoded.domainBounds().get(starId), new DomainGeometry(48, 12));
        // 显式拆箱：Double / Integer 同时匹配 eq(double,double) 与 eq(Object,Object)，会编译歧义
        Double mineRate = decoded.mineRates().get(starId);
        Check.eq("挖掘倍率", mineRate == null ? -1.0D : mineRate.doubleValue(), 1.5D);
        Integer color = decoded.domainColors().get(starId);
        Check.eq("领域颜色", color == null ? -1L : color.longValue(), 0x123456L);
        Check.eq("忽略集合", decoded.ignoredIds(), Set.of(starId));
        Check.eq("总星数", decoded.totalStars(), 1);
    }

    /**
     * 规则快照包：38 个标量字段，顺序必须与编码严格一致。
     *
     * <p>这是全项目最容易写错的一处——38 个字段里有 4 组相邻的 double / int / boolean，
     * 加字段时插到中间就会让后面全部错位。所有字段都取非默认值：漏编码的项解码后
     * 会是 0 / false，与构造值不等，因此每条断言都是一道独立的守卫。</p>
     */
    private static void guideRulesRoundTrip() {
        GuideRulesPayload source = new GuideRulesPayload(
                1.5D, true, 30, 0.25D, 12,
                3, 9, 0.6D, 0.15D, 0.05D,
                true, 12000, 18000, 600,
                true, 2000, 5000, 10000, 64, true, 32,
                true, 256, 48, 0.6D, 8,
                true, 2, 64, 96, 24,
                true, false, true, false,
                true, 4, false, true);

        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        source.encode(buffer);
        GuideRulesPayload decoded = new GuideRulesPayload(buffer);

        Check.eq("规则包 holdSeconds", decoded.holdSeconds(), 1.5D);
        Check.isTrue("规则包 dissonanceEnabled", decoded.dissonanceEnabled());
        Check.eq("规则包 gravitySeconds", decoded.gravitySeconds(), 30);
        Check.eq("规则包 healthCostPercent", decoded.healthCostPercent(), 0.25D);
        Check.eq("规则包 weaknessSeconds", decoded.weaknessSeconds(), 12);
        Check.eq("规则包 clusterDustMin", decoded.clusterDustMin(), 3);
        Check.eq("规则包 clusterDustMax", decoded.clusterDustMax(), 9);
        Check.eq("规则包 clusterChance", decoded.clusterChance(), 0.6D);
        Check.eq("规则包 keyFromClusterChance", decoded.keyFromClusterChance(), 0.15D);
        Check.eq("规则包 keyFromImpactChance", decoded.keyFromImpactChance(), 0.05D);
        Check.isTrue("规则包 meteorEnabled", decoded.meteorEnabled());
        Check.eq("规则包 windowStartTicks", decoded.windowStartTicks(), 12000);
        Check.eq("规则包 windowEndTicks", decoded.windowEndTicks(), 18000);
        Check.eq("规则包 cooldownSeconds", decoded.cooldownSeconds(), 600);
        Check.isTrue("规则包 searchEnabled", decoded.searchEnabled());
        Check.eq("规则包 radius1", decoded.radius1(), 2000);
        Check.eq("规则包 radius2", decoded.radius2(), 5000);
        Check.eq("规则包 radius3", decoded.radius3(), 10000);
        Check.eq("规则包 astrolabeRange", decoded.astrolabeRange(), 64);
        Check.isTrue("规则包 sharedDiscoveries", decoded.sharedDiscoveries());
        Check.eq("规则包 biomeSamplingInterval", decoded.biomeSamplingInterval(), 32);
        Check.isTrue("规则包 guidingEnabled", decoded.guidingEnabled());
        Check.eq("规则包 skyHeight", decoded.skyHeight(), 256);
        Check.eq("规则包 horizontalSpread", decoded.horizontalSpread(), 48);
        Check.eq("规则包 glideFallSpeed", decoded.glideFallSpeed(), 0.6D);
        Check.eq("规则包 glideSeconds", decoded.glideSeconds(), 8);
        Check.isTrue("规则包 domainEnabled", decoded.domainEnabled());
        Check.eq("规则包 domainMinLevel", decoded.domainMinLevel(), 2);
        Check.eq("规则包 domainRadius2", decoded.domainRadius2(), 64);
        Check.eq("规则包 domainRadius3", decoded.domainRadius3(), 96);
        Check.eq("规则包 domainVerticalRadius", decoded.domainVerticalRadius(), 24);
        Check.isTrue("规则包 domainFallDamage", decoded.domainFallDamage());
        Check.isTrue("规则包 domainSpawn 为假", !decoded.domainSpawn());
        Check.isTrue("规则包 domainExplosion", decoded.domainExplosion());
        Check.isTrue("规则包 mineAirPenalty 为假", !decoded.mineAirPenalty());
        Check.isTrue("规则包 flavorEnabled", decoded.flavorEnabled());
        Check.eq("规则包 flavorMaxKinds", decoded.flavorMaxKinds(), 4);
        Check.isTrue("规则包 flavorOwnerOnly 为假", !decoded.flavorOwnerOnly());
        Check.isTrue("规则包 crossDimensionEnabled", decoded.crossDimensionEnabled());
    }

    /**
     * 占星仪历史分页的两个包：请求包（坐标 / 类型 / 目标 / 偏移）与应答包（记录列表 + hasMore）。
     *
     * <p>应答包复用 {@code OpenAstrolabeMessage} 的条目编解码；字段顺序写错时客户端会把
     * 名字读成坐标，这里逐字段比对整条记录往返前后一致。</p>
     */
    private static void astrolabeHistoryRoundTrip() {
        BlockPos astrolabe = new BlockPos(12, 64, -7);
        ResourceLocation village = id("minecraft:village");
        FriendlyByteBuf requestBuffer = new FriendlyByteBuf(Unpooled.buffer());
        new AstrolabeHistoryRequestMessage(astrolabe, SearchKind.STRUCTURE, village, 200).encode(requestBuffer);
        AstrolabeHistoryRequestMessage request = new AstrolabeHistoryRequestMessage(requestBuffer);
        Check.eq("历史请求包坐标", request.astrolabePos(), astrolabe);
        Check.isTrue("历史请求包类型", request.kind() == SearchKind.STRUCTURE);
        Check.eq("历史请求包目标", request.targetId(), village);
        Check.eq("历史请求包已加载条数", request.offset(), 200);
        Check.eq("历史请求包负偏移按 0", new AstrolabeHistoryRequestMessage(astrolabe, SearchKind.BIOME, village, -5).offset(), 0);

        UUID player = UUID.fromString("11111111-2222-3333-4444-555555555555");
        DiscoveryEntry first = new DiscoveryEntry(player, "Alice", id("minecraft:overworld"),
                village, village, new BlockPos(100, 70, 200), 1234L, SearchKind.STRUCTURE);
        DiscoveryEntry second = new DiscoveryEntry(player, "Bob", id("minecraft:the_nether"),
                village, village, new BlockPos(-5, 33, 9), 99L, SearchKind.STRUCTURE);
        FriendlyByteBuf pageBuffer = new FriendlyByteBuf(Unpooled.buffer());
        new AstrolabeHistoryPageMessage(SearchKind.STRUCTURE, village, List.of(first, second), true).encode(pageBuffer);
        AstrolabeHistoryPageMessage page = new AstrolabeHistoryPageMessage(pageBuffer);
        Check.isTrue("历史应答包类型", page.kind() == SearchKind.STRUCTURE);
        Check.eq("历史应答包目标", page.targetId(), village);
        Check.eq("历史应答包条数", page.entries().size(), 2);
        Check.eq("历史应答包首条完整往返", page.entries().get(0), first);
        Check.eq("历史应答包次条完整往返", page.entries().get(1), second);
        Check.isTrue("历史应答包 hasMore", page.hasMore());
    }

    /** 解析一个确定的资源 ID；解析失败直接让测试崩掉，而不是带着 null 继续跑。 */
    private static ResourceLocation id(String raw) {
        ResourceLocation parsed = ResourceLocation.tryParse(raw);
        if (parsed == null) {
            throw new IllegalStateException("测试用例里的资源 ID 不合法：" + raw);
        }
        return parsed;
    }

    /**
     * 同上的**下发版**附加项：{@link NetFlavorSummary.Extras} 与服务端 {@code DomainExtras}
     * 字段刻意相近但类型不同（一个走网络一个走执行），断言里不能混用。
     */
    private static NetFlavorSummary.Extras netExtras(ResourceLocation cleared, int food, boolean flight) {
        return new NetFlavorSummary.Extras(flight, food, -1.0F, -1,
                List.of(cleared), List.of(), List.of(), 0, 0, Map.of(), null, 0);
    }

    /**
     * 净结果的可变壳子：{@link NetFlavorSummary} 有 25 个组件，而每条断言只改其中一两项，
     * 直接 new 会让测试不可读。这里只暴露本组断言用到的字段，其余取 EMPTY 的默认值。
     */
    private static final class SummaryBuilder {
        private Boolean fallDamage;
        private boolean hasGeometry;
        private double radius = 1.0D;
        private boolean hasSearch;
        private double search = 1.0D;
        private NetFlavorSummary.Rates rates = NetFlavorSummary.Rates.NONE;
        private NetFlavorSummary.Extras extras = NetFlavorSummary.Extras.EMPTY;
        private NetFlavorSummary.Pulse pulse = NetFlavorSummary.Pulse.NONE;
        private NetFlavorSummary.Gate gate = NetFlavorSummary.Gate.EMPTY;

        private SummaryBuilder fallDamage(Boolean value) {
            this.fallDamage = value;
            return this;
        }

        private SummaryBuilder hasGeometry(boolean value) {
            this.hasGeometry = value;
            return this;
        }

        private SummaryBuilder radius(double value) {
            this.radius = value;
            return this;
        }

        private SummaryBuilder hasSearch(boolean value) {
            this.hasSearch = value;
            return this;
        }

        private SummaryBuilder search(double value) {
            this.search = value;
            return this;
        }

        private SummaryBuilder rates(NetFlavorSummary.Rates value) {
            this.rates = value;
            return this;
        }

        private SummaryBuilder extras(NetFlavorSummary.Extras value) {
            this.extras = value;
            return this;
        }

        private SummaryBuilder pulse(NetFlavorSummary.Pulse value) {
            this.pulse = value;
            return this;
        }

        private SummaryBuilder gate(NetFlavorSummary.Gate value) {
            this.gate = value;
            return this;
        }

        private NetFlavorSummary build() {
            return new NetFlavorSummary(false, fallDamage, null, null, null,
                    hasGeometry, radius, 1.0D, hasSearch, search,
                    false, false, 0, 0, 0, 0, -1, List.of(),
                    rates, extras, 0, pulse, NetFlavorSummary.Window.NONE,
                    NetFlavorSummary.Attributes.NONE, gate);
        }
    }
}
