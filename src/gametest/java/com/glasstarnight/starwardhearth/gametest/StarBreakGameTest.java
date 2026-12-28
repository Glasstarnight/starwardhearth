package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.block.LockedMemberBlockEntity;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.event.StructureBreakingHandler;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 星核破坏链的 GameTest：把「首次挖掘取消 + 解除」与「方块真正移除后的收尾」接在真实世界状态上。
 *
 * <p><b>为什么只能在 GameTest 里验</b>：{@code canBreak} 的判定已经抽成纯函数（{@code BreakCheck}），
 * 但「判定有没有被正确接进事件、解除之后方块 / 成员 / 注册表是否同时回到未激活」依赖
 * {@code BreakEvent} 与真实方块状态。这里直接构造 {@code BreakEvent} 并调用
 * {@link StructureBreakingHandler#onBlockBreak}——不需要驱动真实挖掘或 {@code ServerPlayerGameMode}，
 * 因此也不会碰 FakePlayer 的连接 / 游戏模式那些脆的地方。</p>
 *
 * <p><b>为什么用 FakePlayer</b>：1.20.1 的 {@code FakePlayerFactory} / {@code FakePlayer} 仍在，
 * 它只是 {@code ServerPlayer} 的子类；取消事件与解除结构都不需要它真的「挖」。</p>
 *
 * <p><b>不覆盖什么</b>：粉碎风味的星尘掉落、创造模式的精准采集补发——前者依赖数据包风味加载时机，
 * 后者要构造带精准采集的工具与创造模式，都更适合实机清单；这里的核心是「事件链装配 + 收尾」。</p>
 */
@GameTestHolder("starwardhearth")
public final class StarBreakGameTest {

    /** 星核相对坐标（与 MultiblockGameTest 同一块模板）。 */
    private static final BlockPos CORE = new BlockPos(2, 2, 2);

    /** 成员方块相对坐标（星核东侧一格）。 */
    private static final BlockPos MEMBER = CORE.offset(1, 0, 0);

    private StarBreakGameTest() {
    }

    /**
     * 首次挖掘：取消破坏、解除结构、注销注册表、成员还原——方块必须还在。
     * 第二次真正移除方块：注册表不残留、方块消失。
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty")
    public static void firstBreakDeactivatesAndSecondBreakRemovesBlock(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos coreAbs = helper.absolutePos(CORE);
        BlockPos memberAbs = helper.absolutePos(MEMBER);
        StarRegistryData registry = StarRegistryData.get(level);
        try {
            // 构造「已激活 + 成员已物化 + 已登记」的前置状态
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            StarCoreBlockEntity core = core(helper, CORE);
            core.setActivated(true);
            core.setMembers(List.of(memberAbs));

            // 成员方块：锁定方块 + 原方块快照（解除时由 restore 换回铁块）
            helper.setBlock(MEMBER, ModBlocks.LOCKED_MEMBER.get());
            LockedMemberBlockEntity member = member(helper);
            member.setLocked(Blocks.IRON_BLOCK.defaultBlockState(), coreAbs, null);

            helper.assertTrue(registry.add(level, entry(coreAbs)), "测试前置：星核应当能登记进活跃索引");

            FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "gametest"));
            BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(
                    level, coreAbs, level.getBlockState(coreAbs), player);

            StructureBreakingHandler.onBlockBreak(event);

            // 首次挖掘 = 只解除、不破坏
            helper.assertTrue(event.isCanceled(), "首次挖掘应当取消本次破坏");
            helper.assertTrue(helper.getBlockState(CORE).is(ModBlocks.STAR_CORE.get()),
                    "解除后星核方块必须还在");
            helper.assertTrue(!helper.getBlockState(CORE).getValue(StarCoreBlock.ACTIVATED),
                    "解除后星核方块状态应回到未激活");
            helper.assertTrue(!core.isActivated(), "解除后方块实体应回到未激活");
            helper.assertTrue(!registry.contains(level.dimension().location(), coreAbs),
                    "解除后活跃索引应当注销");
            helper.assertTrue(helper.getBlockState(MEMBER).is(Blocks.IRON_BLOCK),
                    "解除后锁定成员应还原成原方块");

            // 第二次：方块真正被移除（这里直接让世界移除，等价于第二次挖掘完成）
            helper.assertTrue(level.destroyBlock(coreAbs, false), "第二次应当真正移除星核方块");
            helper.assertTrue(helper.getBlockState(CORE).isAir(), "移除后星核方块应当消失");
            helper.assertTrue(!registry.contains(level.dimension().location(), coreAbs),
                    "移除后活跃索引不应残留");
            helper.succeed();
        } finally {
            // 失败路径兜底：测试登记过的星星不能留在测试世界里
            registry.remove(level, coreAbs);
        }
    }

    /**
     * 锁定成员方块但归属缺失（旧存档 / 方块实体没写 corePos）时，仍要能兜底定位到星核。
     *
     * <p>这条钉住 {@code findActivatedCore} 的「情况三」：它现在只对 {@code LOCKED_MEMBER}
     * 方块放行兜底。若以后有人把类型过滤删掉或改成「任意方块」，本测试会立刻红——普通方块
     * 的性能回归与这里共用同一个入口。</p>
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty")
    public static void lockedMemberWithoutCorePosFallsBackToRegistryScan(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos coreAbs = helper.absolutePos(CORE);
        BlockPos memberAbs = helper.absolutePos(MEMBER);
        StarRegistryData registry = StarRegistryData.get(level);
        try {
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            StarCoreBlockEntity core = core(helper, CORE);
            core.setActivated(true);
            core.setMembers(List.of(memberAbs));

            // 只放锁定成员方块、不写归属：getCorePos() == null，情况二失效
            helper.setBlock(MEMBER, ModBlocks.LOCKED_MEMBER.get());
            helper.assertTrue(registry.add(level, entry(coreAbs)), "测试前置：星核应当能登记");

            BlockPos found = MultiblockStructure.findActivatedCore(level, memberAbs);
            helper.assertTrue(found != null && found.equals(coreAbs),
                    "锁定成员归属缺失时应靠注册表兜底找到星核，实际：" + found);
            helper.succeed();
        } finally {
            registry.remove(level, coreAbs);
        }
    }

    /**
     * 普通方块（石头）即使出现在旧的成员清单里，也不再被兜底扫描命中。
     *
     * <p>这是有意的语义收窄：成员物化后一定是 {@code LOCKED_MEMBER}，普通方块不可能真的
     * 是结构成员；保留对普通方块的兜底会让玩家每挖一块方块都遍历全维度注册表。
     * 旧存档里未物化的成员不再受保护，那种存档的成员清单通常也是空的。</p>
     *
     * @param helper GameTest 脚手架
     */
    @GameTest(template = "empty")
    public static void plainBlockIsNotScannedAsStructureMember(GameTestHelper helper) {
        ServerLevel level = (ServerLevel) helper.getLevel();
        BlockPos coreAbs = helper.absolutePos(CORE);
        BlockPos memberAbs = helper.absolutePos(MEMBER);
        StarRegistryData registry = StarRegistryData.get(level);
        try {
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            StarCoreBlockEntity core = core(helper, CORE);
            core.setActivated(true);
            core.setMembers(List.of(memberAbs));
            helper.setBlock(MEMBER, Blocks.STONE);

            helper.assertTrue(registry.add(level, entry(coreAbs)), "测试前置：星核应当能登记");

            helper.assertTrue(MultiblockStructure.findActivatedCore(level, memberAbs) == null,
                    "普通方块不应再被兜底扫描当作结构成员");
            helper.succeed();
        } finally {
            registry.remove(level, coreAbs);
        }
    }

    /** 取星核方块实体（先判类型，避免强转 NPE）。 */
    private static StarCoreBlockEntity core(GameTestHelper helper, BlockPos pos) {
        helper.assertTrue(helper.getBlockEntity(pos) instanceof StarCoreBlockEntity, "星核应当有方块实体");
        return (StarCoreBlockEntity) helper.getBlockEntity(pos);
    }

    /** 取锁定成员方块实体（先判类型，避免强转 NPE）。 */
    private static LockedMemberBlockEntity member(GameTestHelper helper) {
        helper.assertTrue(helper.getBlockEntity(MEMBER) instanceof LockedMemberBlockEntity,
                "锁定成员应当有方块实体");
        return (LockedMemberBlockEntity) helper.getBlockEntity(MEMBER);
    }

    /** 测试用的最小星星档案。 */
    private static StarEntry entry(BlockPos coreAbs) {
        return new StarEntry(UUID.randomUUID(), coreAbs, "gametest", "gametest", "", 1, false, Map.of());
    }
}
