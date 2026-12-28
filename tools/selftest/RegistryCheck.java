import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 星引注册表**存档往返**的纯逻辑断言：手写一份存档 NBT → {@code load} → 断言字段 →
 * {@code save} 再 {@code load} → 断言两次读出来完全一致。
 *
 * <p>为什么能测：{@link StarRegistryData#load(CompoundTag)} / {@code save} 只碰 NBT，
 * 不需要 {@code Level}，也不写测试世界数据。{@code add} / {@code remove} 要 {@code ServerLevel}，
 * 不在本类范围内（由 GameTest / 实机覆盖）。</p>
 *
 * <p>守的是「编译不报错、重启后数据悄悄变样」：身份 / 坐标 / 等级 / 风味 / 公有位 / 个人视图
 * （灰显、隐藏、已记录）与 {@code domainDisabled} 任一字段在写盘或读盘时漏掉，都不会有编译错误，
 * 只会在存档重载后表现为「星核看不见了 / 领域自己开了 / 灰显失效」。</p>
 */
final class RegistryCheck {

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation NETHER = new ResourceLocation("minecraft", "the_nether");

    private static final UUID STAR_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID STAR_ID_B = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID STAR_ID_C = UUID.fromString("22222222-3333-4444-5555-666666666666");
    private static final UUID STAR_ID_D = UUID.fromString("33333333-4444-5555-6666-777777777777");
    private static final UUID STAR_ID_E = UUID.fromString("44444444-5555-6666-7777-888888888888");
    private static final UUID STAR_ID_F = UUID.fromString("55555555-6666-7777-8888-999999999999");
    private static final UUID STAR_ID_G = UUID.fromString("77777777-8888-9999-aaaa-bbbbbbbbbbbb");
    private static final UUID PLAYER_A = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final UUID OTHER_OWNER = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");

    private static final BlockPos POS = new BlockPos(100, 70, -200);

    private RegistryCheck() {
    }

    static void run() {
        entryRoundTrip();
        viewTablesRoundTrip();
        legacyPositionsAreReadable();
        teleportableStarCount();
    }

    /** 星核档案本身：身份 / 坐标 / 等级 / 风味 / 公有位。 */
    private static void entryRoundTrip() {
        Map<ResourceLocation, Integer> flavors = new LinkedHashMap<>();
        flavors.put(new ResourceLocation("starwardhearth", "exploration"), 3);
        flavors.put(new ResourceLocation("starwardhearth", "abyss"), 1);

        StarRegistryData loaded = StarRegistryData.load(
                rootWithOneStar(STAR_ID, POS, "Alice", PLAYER_A, "星光之家", 3, true, flavors));

        StarEntry entry = loaded.byId(STAR_ID);
        Check.isTrue("load 按 id 取到档案", entry != null);
        if (entry == null) {
            return;
        }
        Check.eq("往返身份", entry.id(), STAR_ID);
        Check.eq("往返坐标", entry.pos(), POS);
        Check.eq("往返拥有者", entry.owner(), "Alice");
        Check.eq("往返自定义名", entry.customName(), "星光之家");
        Check.eq("往返等级", entry.level(), 3);
        Check.eq("往返公有位", entry.publicFlag(), true);
        Check.eq("往返风味", entry.flavors(), flavors);
        Check.eq("按坐标也能取到同一份", loaded.star(OVERWORLD, POS), entry);

        StarRegistryData round = StarRegistryData.load(saveOf(loaded));
        Check.eq("再存再读档案一致", round.byId(STAR_ID), entry);
        Check.eq("再存再读快照一致", round.snapshot(), loaded.snapshot());
    }

    /** 个人视图与领域开关：已记录 / 灰显 / 隐藏 / domainDisabled。 */
    private static void viewTablesRoundTrip() {
        CompoundTag root = new CompoundTag();
        ListTag dimensions = new ListTag();
        CompoundTag overworld = new CompoundTag();
        overworld.putString("dimension", OVERWORLD.toString());
        ListTag stars = new ListTag();
        stars.add(starTag(STAR_ID, POS, "Alice", PLAYER_A, "", 1, false, Map.of()));
        stars.add(starTag(STAR_ID_B, POS.offset(10, 0, 10), "Bob", PLAYER_A, "", 2, false, Map.of()));
        overworld.put("stars", stars);
        dimensions.add(overworld);
        root.put("dimensions", dimensions);

        ListTag discovered = new ListTag();
        discovered.add(playerIds(PLAYER_A, STAR_ID));
        root.put("discovered", discovered);
        ListTag ignored = new ListTag();
        ignored.add(playerIds(PLAYER_A, STAR_ID));
        root.put("ignored", ignored);
        ListTag hidden = new ListTag();
        hidden.add(playerIds(PLAYER_A, STAR_ID_B));
        root.put("hidden", hidden);
        ListTag domainDisabled = new ListTag();
        domainDisabled.add(StringTag.valueOf(STAR_ID_B.toString()));
        root.put("domainDisabled", domainDisabled);

        StarRegistryData data = StarRegistryData.load(root);
        Check.isTrue("已记录清单读回", data.hasDiscovered(PLAYER_A, STAR_ID));
        Check.isTrue("灰显清单读回", data.isIgnored(PLAYER_A, STAR_ID));
        Check.isTrue("隐藏清单读回", data.isHidden(PLAYER_A, STAR_ID_B));
        Check.eq("灰显集合排除隐藏项", data.ignoredIds(PLAYER_A), Set.of(STAR_ID));
        Check.isTrue("domainDisabled 读回", data.isDomainDisabled(STAR_ID_B));

        StarRegistryData round = StarRegistryData.load(saveOf(data));
        Check.isTrue("再存再读仍已记录", round.hasDiscovered(PLAYER_A, STAR_ID));
        Check.isTrue("再存再读仍灰显", round.isIgnored(PLAYER_A, STAR_ID));
        Check.isTrue("再存再读仍隐藏", round.isHidden(PLAYER_A, STAR_ID_B));
        Check.isTrue("再存再读仍关领域", round.isDomainDisabled(STAR_ID_B));
    }

    /** 最早期「只有坐标」的存档仍要读得出来，且再次保存时升级成新格式。 */
    private static void legacyPositionsAreReadable() {
        BlockPos legacyPos = new BlockPos(-32, 64, 48);
        CompoundTag root = new CompoundTag();
        ListTag dimensions = new ListTag();
        CompoundTag nether = new CompoundTag();
        nether.putString("dimension", NETHER.toString());
        nether.putLongArray("positions", new long[]{legacyPos.asLong()});
        dimensions.add(nether);
        root.put("dimensions", dimensions);

        StarRegistryData data = StarRegistryData.load(root);
        StarEntry entry = data.star(NETHER, legacyPos);
        Check.isTrue("旧格式坐标被读回", entry != null);
        if (entry != null) {
            Check.eq("旧格式补成 1 级", entry.level(), 1);
            Check.eq("旧格式拥有者为空", entry.owner(), "");
        }

        CompoundTag saved = saveOf(data);
        ListTag savedDimensions = saved.getList("dimensions", Tag.TAG_COMPOUND);
        boolean stillWritesPositions = savedDimensions.size() > 0
                && savedDimensions.getCompound(0).getLongArray("positions").length > 0;
        Check.isTrue("再存时不再写旧 positions", !stillWritesPositions);
        Check.isTrue("再存后仍能读回", StarRegistryData.load(saved).star(NETHER, legacyPos) != null);
    }

    /** 可传送星数的口径：可见 / 未灰显 / 未隐藏 / 脚下排除 / 跨维度开关。 */
    private static void teleportableStarCount() {
        CompoundTag root = new CompoundTag();
        ListTag dimensions = new ListTag();
        CompoundTag overworld = new CompoundTag();
        overworld.putString("dimension", OVERWORLD.toString());
        ListTag overStars = new ListTag();
        // 玩家自己的私有星：可见、可传送
        overStars.add(starTag(STAR_ID, POS, "Alice", PLAYER_A, "", 1, false, Map.of()));
        // 别人的私有星、已被玩家记录：可见、可传送
        overStars.add(starTag(STAR_ID_B, POS.offset(10, 0, 10), "Bob", OTHER_OWNER, "", 1, false, Map.of()));
        // 别人的私有星、未记录：不可见
        overStars.add(starTag(STAR_ID_C, POS.offset(20, 0, 20), "Bob", OTHER_OWNER, "", 1, false, Map.of()));
        // 公开星：可见、可传送
        overStars.add(starTag(STAR_ID_D, POS.offset(30, 0, 30), "Bob", OTHER_OWNER, "", 1, true, Map.of()));
        // 公开但被玩家灰显：仍可见，但不能传送
        overStars.add(starTag(STAR_ID_E, POS.offset(40, 0, 40), "Bob", OTHER_OWNER, "", 1, true, Map.of()));
        // 公开但被玩家隐藏：不出现
        overStars.add(starTag(STAR_ID_F, POS.offset(50, 0, 50), "Bob", OTHER_OWNER, "", 1, true, Map.of()));
        overworld.put("stars", overStars);
        dimensions.add(overworld);
        // 另一个维度的公开星：跨维度传送关闭时传不了，不计入
        CompoundTag nether = new CompoundTag();
        nether.putString("dimension", NETHER.toString());
        ListTag netherStars = new ListTag();
        netherStars.add(starTag(STAR_ID_G, POS, "Bob", OTHER_OWNER, "", 1, true, Map.of()));
        nether.put("stars", netherStars);
        dimensions.add(nether);
        root.put("dimensions", dimensions);
        ListTag discovered = new ListTag();
        discovered.add(playerIds(PLAYER_A, STAR_ID_B));
        root.put("discovered", discovered);
        ListTag ignored = new ListTag();
        ignored.add(playerIds(PLAYER_A, STAR_ID_E));
        root.put("ignored", ignored);
        ListTag hidden = new ListTag();
        hidden.add(playerIds(PLAYER_A, STAR_ID_F));
        root.put("hidden", hidden);

        StarRegistryData data = StarRegistryData.load(root);
        Check.eq("可传送星数：跨维度开启、不排除脚下",
                data.teleportableStarCount(PLAYER_A, "Alice", OVERWORLD, true, null), 4L);
        Check.eq("可传送星数：跨维度关闭只算当前维度",
                data.teleportableStarCount(PLAYER_A, "Alice", OVERWORLD, false, null), 3L);
        Check.eq("可传送星数：脚下星核只在当前维度排除",
                data.teleportableStarCount(PLAYER_A, "Alice", OVERWORLD, true, POS), 3L);
        Check.eq("可传送星数：同一坐标在别维度仍算",
                data.teleportableStarCount(PLAYER_A, "Alice", NETHER, true, POS), 3L);
    }

    /** 保存到一份新 NBT 标签并返回。 */
    private static CompoundTag saveOf(StarRegistryData data) {
        CompoundTag tag = new CompoundTag();
        data.save(tag);
        return tag;
    }

    /** 造一份「单维度单星核」的存档 NBT（模拟存档文件内容，不是走 {@code add} 写入）。 */
    private static CompoundTag rootWithOneStar(UUID id, BlockPos pos, String owner, UUID ownerUuid,
                                               String customName, int level, boolean publicFlag,
                                               Map<ResourceLocation, Integer> flavors) {
        CompoundTag root = new CompoundTag();
        ListTag dimensions = new ListTag();
        CompoundTag overworld = new CompoundTag();
        overworld.putString("dimension", OVERWORLD.toString());
        ListTag stars = new ListTag();
        stars.add(starTag(id, pos, owner, ownerUuid, customName, level, publicFlag, flavors));
        overworld.put("stars", stars);
        dimensions.add(overworld);
        root.put("dimensions", dimensions);
        return root;
    }

    /** 单条星核记录的 NBT（键名与 {@code StarRegistryData} 的存档格式一致）。 */
    private static CompoundTag starTag(UUID id, BlockPos pos, String owner, UUID ownerUuid,
                                       String customName, int level, boolean publicFlag,
                                       Map<ResourceLocation, Integer> flavors) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id.toString());
        tag.putLong("pos", pos.asLong());
        tag.putString("owner", owner);
        tag.putString("ownerUuid", ownerUuid.toString());
        tag.putString("name", customName);
        tag.putInt("level", level);
        tag.putBoolean("public", publicFlag);
        // 风味编码复用生产实现：这里验证的是「注册表把风味带进带出」，编解码本身另有断言
        AppliedFlavors.of(flavors).save(tag, "flavors");
        return tag;
    }

    /** 单个玩家的「星核身份集合」NBT 条目。 */
    private static CompoundTag playerIds(UUID player, UUID... ids) {
        CompoundTag tag = new CompoundTag();
        tag.putString("uuid", player.toString());
        ListTag list = new ListTag();
        for (UUID id : ids) {
            list.add(StringTag.valueOf(id.toString()));
        }
        tag.put("ids", list);
        return tag;
    }
}
