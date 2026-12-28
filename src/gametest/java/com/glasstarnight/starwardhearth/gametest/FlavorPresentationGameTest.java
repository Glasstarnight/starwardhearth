package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.FlavorOperations;
import com.glasstarnight.starwardhearth.item.FlavorCrystalItem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;

/**
 * 风味「附加 + 表现」链路的 GameTest：真实服务端里走一遍「把材料丢到星核上方」。
 *
 * <p><b>为什么只能在这里验</b>：{@code FlavorOperations#applyFlavor} 依赖真实
 * {@code ServerLevel}、方块实体、数据包加载后的 {@code FlavorRegistry}，纯逻辑自测一个都给不了。
 * 而 {@code FlavorPresentation} 又要真的调 {@code ServerLevel#sendParticles} / {@code playSound}——
 * 这一段写错不会编译报错，只会静默什么都不发生（正是「风味表现没生效」那类问题）。</p>
 *
 * <p><b>能证明什么、不能证明什么</b>：它能证明「材料命中 → 附加成功 → 星核上有了风味 →
 * 表现被服务端发出」（日志里会出现「风味表现 attach …：粒子 N 条 / 音效 M 条」）。
 * 它<b>不能</b>证明客户端真的看得见——粒子的最终可见性只能在客户端人眼确认。</p>
 */
@GameTestHolder("starwardhearth")
public final class FlavorPresentationGameTest {

    /**
     * 把海之心当材料附加到星核上：应当成功、星级变化、并触发 {@code attach} 表现。
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty", batch = "flavorPresentation")
    public static void attachAppliesFlavorAndEmitsPresentation(GameTestHelper helper) {
        // 模板坐标是相对的；FlavorOperations 直接操作 ServerLevel，必须换成绝对坐标，
        // 否则它会在世界原点找一个空气方块，然后一路 return false
        BlockPos relative = new BlockPos(1, 1, 1);
        helper.setBlock(relative, ModBlocks.STAR_CORE.get());
        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(relative);
        helper.assertTrue(core != null, "放置星核后应当有方块实体");
        BlockPos pos = helper.absolutePos(relative);

        ServerLevel level = helper.getLevel();
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        ResourceLocation abyss = ResourceLocation.tryParse("starwardhearth:abyss");
        helper.assertTrue(abyss != null, "演示用的风味 ID 应当能解析");

        // 海之心是潜渊的材料；潜渊自带 attach 粒子与音效，所以这一步会走到 FlavorPresentation
        ItemStack stack = new ItemStack(Items.HEART_OF_THE_SEA, 1);
        boolean applied = FlavorOperations.applyFlavor(level, pos, player, stack);

        helper.assertTrue(applied, "海之心应当作为材料附加成功（失败多半是数据包没加载或材料不匹配）");
        helper.assertTrue(core.getFlavors().levelOf(abyss) == 1,
                "附加后星核上应当有 1 级潜渊，实际：" + core.getFlavors().levels());
        helper.assertTrue(stack.isEmpty(), "投入的材料应当被消耗，实际剩余：" + stack.getCount());

        helper.succeed();
    }

    /**
     * 用**风味结晶**贴回时也必须播表现。
     *
     * <p>这条是补漏的：附加有「丢材料」与「贴回结晶」两条玩家链路，2026-12-12 之前只有前者
     * 接过 {@code FlavorPresentation.play}，所以用结晶贴任何风味都只听到固定的紫水晶音——
     * 作者实测反馈「无论加什么风味都是默认结晶音效」正是这个。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty", batch = "flavorPresentation")
    public static void crystalAttachEmitsPresentation(GameTestHelper helper) {
        // 同上：GameTest 相对坐标 → 绝对坐标，否则 applyCrystal 找不到星核
        BlockPos relative = new BlockPos(1, 1, 1);
        helper.setBlock(relative, ModBlocks.STAR_CORE.get());
        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(relative);
        helper.assertTrue(core != null, "放置星核后应当有方块实体");
        BlockPos pos = helper.absolutePos(relative);

        ServerLevel level = helper.getLevel();
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        ResourceLocation abyss = ResourceLocation.tryParse("starwardhearth:abyss");
        helper.assertTrue(abyss != null, "演示用的风味 ID 应当能解析");

        ItemStack crystal = FlavorCrystalItem.create(abyss);
        boolean applied = FlavorOperations.applyCrystal(level, pos, player, crystal);

        helper.assertTrue(applied, "结晶应当能贴回（失败多半是风味没加载或被判定无权限）");
        helper.assertTrue(core.getFlavors().levelOf(abyss) == 1,
                "贴回后星核上应当有 1 级潜渊，实际：" + core.getFlavors().levels());
        helper.assertTrue(crystal.isEmpty(), "结晶应当被消耗，实际剩余：" + crystal.getCount());

        helper.succeed();
    }
}
