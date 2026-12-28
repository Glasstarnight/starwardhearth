package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 星核方块实体的 GameTest：真实世界上下文里验证「星星信息跟着物品走」。
 *
 * <p>为什么这条必须用 GameTest 而不是纯逻辑自测：它依赖方块实体在真实 {@code ServerLevel}
 * 里的生命周期（放置 → 读方块实体 → 写字段 → 走同步 / 搬运的 NBT 编解码）。
 * 纯逻辑自测连一个 {@code Level} 都没有，只能断言 record 的合并结果。</p>
 *
 * <p>覆盖的语义：自定义名 / 公有位 / 风味在「方块实体」与「物品携带的星星 NBT」之间
 * 往返一致——这正是精准采集搬家后风味不丢的实现前提。</p>
 */
@GameTestHolder("starwardhearth")
public final class StarCoreBlockEntityGameTest {

    /**
     * 放置星核 → 写入名字 / 公有 / 风味 → 走物品 NBT 往返 → 逐项读回。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void starInfoSurvivesItemRoundTrip(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.STAR_CORE.get());

        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(pos);
        helper.assertTrue(core != null, "放置星核后应当有方块实体");
        helper.assertTrue(!core.isActivated(), "新放置的星核不应处于激活状态");

        ResourceLocation flavor = ResourceLocation.tryParse("starwardhearth:exploration");
        helper.assertTrue(flavor != null, "演示用的风味 ID 应当能解析");
        core.setStarName("演示之星");
        core.setStarPublic(true);
        core.setFlavors(AppliedFlavors.of(Map.of(flavor, 3)));

        helper.assertTrue("演示之星".equals(core.getStarName()), "自定义名应当写进方块实体");
        helper.assertTrue(core.isStarPublic(), "公有位应当写进方块实体");
        helper.assertTrue(core.getFlavors().levelOf(flavor) == 3, "风味等级应当写进方块实体");

        // 模拟「精准采集把星核挖下来」：NBT 从方块实体转到物品，再读回来。
        CompoundTag carried = core.saveStarTag();
        helper.assertTrue(StarCoreBlockEntity.flavorsOf(carried).levelOf(flavor) == 3,
                "风味应当随物品携带的 NBT 往返");
        helper.assertTrue("演示之星".equals(StarCoreBlockEntity.starCustomNameOf(carried)),
                "自定义名应当随物品携带的 NBT 往返");

        helper.succeed();
    }

    /**
     * 多风味顺序 + 被改写过的 NBT，必须在真实方块实体的 NBT 路径上再验一次。
     *
     * <p>为什么不只靠纯逻辑自测：{@code AppliedFlavors} 的编解码边界已经在
     * {@code SelftestMain} 里钉过，但那段测试只碰内存里的 {@code CompoundTag}；
     * 这里要保证它<b>穿过 {@code saveStarTag()} 的包装</b>之后仍然成立——
     * 包装键名、条目顺序、非法条目的清理，任何一处写错，纯逻辑测试都看不见。</p>
     *
     * <p>「顺序」在这里是语义而不是洁癖：取下风味时取末尾那一条（最后附加的），
     * 顺序丢了就会剥错风味。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void flavorsKeepOrderAndDropCorruptEntries(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.STAR_CORE.get());
        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(pos);
        helper.assertTrue(core != null, "放置星核后应当有方块实体");

        ResourceLocation exploration = flavorId(helper, "starwardhearth:exploration");
        ResourceLocation abyss = flavorId(helper, "starwardhearth:abyss");
        ResourceLocation conflict = flavorId(helper, "starwardhearth:conflict");

        // 依次附加三种风味：这个顺序就是「最后附加的那种」的判据。
        core.setFlavors(AppliedFlavors.EMPTY
                .with(exploration, 1).with(abyss, 5).with(conflict, 2));

        CompoundTag carried = core.saveStarTag();
        List<ResourceLocation> order = new ArrayList<>(
                StarCoreBlockEntity.flavorsOf(carried).levels().keySet());
        helper.assertTrue(order.equals(List.of(exploration, abyss, conflict)),
                "风味顺序应当原样随物品 NBT 往返，实际：" + order);

        // 手工拼一段被写坏的 NBT（命令 / 其它模组 / 旧版本都可能产生）：
        // 非法 ID、0 级、超上限各一条，读回时应当只剩合法条目且等级被夹住。
        CompoundTag corrupted = new CompoundTag();
        ListTag raw = new ListTag();
        raw.add(flavorEntry("starwardhearth:exploration", 1));
        raw.add(flavorEntry("starwardhearth:abyss", 5));
        raw.add(flavorEntry("starwardhearth:conflict", 99));
        raw.add(flavorEntry("Not A Valid Id", 2));
        raw.add(flavorEntry("starwardhearth:exploration", 0));
        corrupted.put("flavors", raw);

        AppliedFlavors sanitized = StarCoreBlockEntity.flavorsOf(corrupted);
        helper.assertTrue(sanitized.levels().size() == 3,
                "非法 ID 与 0 级条目应被丢弃，只留三种合法风味，实际：" + sanitized.levels().size());
        helper.assertTrue(sanitized.levelOf(conflict) == 16,
                "超上限等级应被夹到 16，实际：" + sanitized.levelOf(conflict));

        helper.succeed();
    }

    /**
     * 解析一个演示用的风味 ID；解析不了就立刻判失败，不要带着 null 继续跑出 NPE。
     *
     * @param helper GameTest 脚手架
     * @param raw    资源 ID 字符串
     * @return 解析结果
     */
    private static ResourceLocation flavorId(GameTestHelper helper, String raw) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) {
            helper.fail("演示用的风味 ID 应当能解析：" + raw);
        }
        return id;
    }

    /**
     * 构造一条风味 NBT 条目，字段名与 {@code AppliedFlavors} 的私有常量保持一致。
     *
     * @param rawId 风味 ID
     * @param level 等级
     * @return 条目
     */
    private static CompoundTag flavorEntry(String rawId, int level) {
        CompoundTag entry = new CompoundTag();
        entry.putString("id", rawId);
        entry.putInt("level", level);
        return entry;
    }
}
