package com.glasstarnight.starwardhearth.gametest;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.block.StarCoreBlock;
import com.glasstarnight.starwardhearth.block.StarCoreBlockEntity;
import com.glasstarnight.starwardhearth.flavor.AppliedFlavors;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.multiblock.MultiblockStructure;
import com.glasstarnight.starwardhearth.multiblock.MultiblockValidator;
import com.glasstarnight.starwardhearth.multiblock.StructurePreviewService;
import com.glasstarnight.starwardhearth.multiblock.StructureRecipe;
import com.glasstarnight.starwardhearth.star.StarEntry;
import com.glasstarnight.starwardhearth.star.StarRegistryData;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 多方块结构的 GameTest：把「必须站在真实世界方块状态上」才能验证的两件事钉死。
 *
 * <p><b>为什么这两件事只能在 GameTest 里验</b>：{@code StructureRecipe.TRANSFORMS} 的
 * 纯数学（8 个变换两两互异、旋转 4 次回到原位）已在 {@code SelftestMain} 里断言过，
 * 但 {@code matchesUnder} / {@code findPreview} 的判据是 {@code Level#getBlockState}
 * ——没有 {@code Level} 就没有方块状态，纯逻辑自测连一个方块都摆不出来。此处用真实
 * {@code ServerLevel} 摆结构，覆盖三条会「静默出错」的语义：</p>
 * <ol>
 *     <li>全有或全无：少一件就必须整体判不成立（放宽成子集匹配会让「缺件也能激活」）；</li>
 *     <li>朝向：非对称配方只在它自己的旋转下成立，判定与预览必须选中同一个朝向；</li>
 *     <li>排序：还差件数 → 已就位件数 → level（小者先）→ priority 的择优次序，写反了预览会推错蓝图。</li>
 * </ol>
 *
 * <p>结构模板 {@code multiblockgametest.empty.nbt} 是 9×5×9 的空板（内置配方只有一层，
 * 3×3×3 的 {@code starcoreblockentitygametest.empty.nbt} 已经放得下；这里留出四向 4 格，
 * 后续加高 / 加深的配方也不会越界）；锚点取 {@code (4,2,4)}，{@code y±2} 的部件都在板内。</p>
 *
 * <p><b>另外三条覆盖解析期</b>（{@code StructureRecipe.fromJson}）：坏配方必须拒载而不是
 * 退化成「只剩 core、任何星核都能匹配」；单个部件坏掉只跳过该部件；同坐标重复 / 未知字段
 * 这类「加载成功但永远配不上」的写法只警告、不拒载。这些分支原本只有日志，没有断言。</p>
 */
@GameTestHolder("starwardhearth")
public final class MultiblockGameTest {

    /**
     * 模板内的锚点（星核位置）。
     *
 * <p>选 {@code y=2} 而不是 {@code y=0}：模板在锚点上下各留 2 层，配方即使往 {@code y-1}
 * 放方块（例如数据包作者自建的深一层结构）也不会掉出结构板；内置 i1/i2/i3 只占
 * {@code y=0} 这一层。
 * 世界坐标由 {@code helper.absolutePos} 换算，测试内部一律用相对坐标。</p>
     */
    private static final BlockPos CORE = new BlockPos(4, 2, 4);

    /**
     * 祭坛四角的方块：内置 i1/i2 的四角是 {@code forge:stone} 标签，取原版石头当具体值；
     * i3 把四角换成了 {@code minecraft:beacon_base_blocks}（测试里用铁块代表）。
     */
    private static final Block CORNER = Blocks.STONE;

    /**
     * 祭坛十字位（{@code (±1,0,0)} / {@code (0,0,±1)}）的方块：内置 i2/i3 用
     * {@code forge:storage_blocks/amethyst} 标签，取原版紫水晶块当具体值。
     */
    private static final Block AMETHYST = Blocks.AMETHYST_BLOCK;

    /**
     * 解析期测试用的配方 ID。
     *
     * <p>用独立的 {@code gametest_parse} 前缀：这些配方只存在于内存，绝不进
     * {@link com.glasstarnight.starwardhearth.multiblock.StructureRecipeLoader} 的缓存，
     * 也不会与数据包里的真实配方混淆（{@code findMatch} 读的是缓存，不是这里）。</p>
     */
    private static final ResourceLocation PARSE_TEST_ID =
            new ResourceLocation("starwardhearth:gametest_parse");

    /** 工具类。 */
    private MultiblockGameTest() {
    }

    /**
     * 内置祭坛：完整时匹配，缺一件即不成立，多份配方同时成立时按 priority 择优。
     *
     * <p>这条测试的对象是数据包里的真实配方（{@code starwardhearth:star_altar_level_i1/i2/i3}），
     * 不是自造配方——它验证的正是「玩家搭出来的祭坛会不会被正确识别」。三份配方是
     * 子集关系：i1 = core + 四角 {@code forge:stone}；i2 在 i1 之上加四个十字位紫水晶块；
     * i3 把四角换成 {@code minecraft:beacon_base_blocks}、保留十字位紫水晶块。完整摆出 i2 时
     * i1 也成立，选谁完全由 {@code outranks} 决定；i3 与 i1/i2 互斥（四角方块不同），
     * 但拆一块十字位紫水晶后只剩 i1 成立——这是「子集配方能降级命中」的判据。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void builtinAltarRequiresEveryPartAndPrefersHigherPriority(GameTestHelper helper) {
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
        placeAltarCorners(helper, CORNER);

        MultiblockValidator.StructureMatch match = MultiblockValidator.findMatch(level(helper), abs(helper));
        helper.assertTrue(match != null, "完整的一级祭坛应当匹配到配方");
        helper.assertTrue(match != null && match.recipe().id()
                        .equals(new ResourceLocation("starwardhearth:star_altar_level_i1")),
                "完整祭坛应匹配 starwardhearth:star_altar_level_i1，实际："
                        + (match == null ? "null" : match.recipe().id()));

        // 全有或全无：拆掉一根角柱就必须整体判为不成立。若这里还能匹配，说明判定退化成
        // 「子集也能激活」，玩家少摆一件就能白嫖一级祭坛。
        helper.setBlock(CORE.offset(1, 0, 1), Blocks.AIR);
        helper.assertTrue(MultiblockValidator.findMatch(level(helper), abs(helper)) == null,
                "少一根祭坛角柱时结构必须判为不成立（全有或全无）");

        // 补回角柱并在十字位放紫水晶块：i1（priority 5）与 i2（priority 6）同时成立，
        // 应当选 i2——这正是「子集配方不会盖过更完整的配方」的判据。
        helper.setBlock(CORE.offset(1, 0, 1), CORNER);
        placeAmethystCross(helper);
        helper.assertTrue(recipeIs(MultiblockValidator.findMatch(level(helper), abs(helper)),
                        "starwardhearth:star_altar_level_i2"),
                "同时匹配 i1 与 i2 时应选 priority 更高的 i2");

        // 四角石头换成铁块（beacon_base_blocks 标签）：i1/i2 的 forge:stone 不再成立，
        // i3（priority 7）胜出。
        placeAltarCorners(helper, Blocks.IRON_BLOCK);
        helper.assertTrue(recipeIs(MultiblockValidator.findMatch(level(helper), abs(helper)),
                        "starwardhearth:star_altar_level_i3"),
                "铁块四角 + 紫水晶十字应匹配 priority 最高的 i3");

        // 四角换回石头并拆掉一块紫水晶：i2/i3 不再成立，只剩 i1（子集）可匹配。
        placeAltarCorners(helper, CORNER);
        helper.setBlock(CORE.offset(0, 0, 1), Blocks.AIR);
        helper.assertTrue(recipeIs(MultiblockValidator.findMatch(level(helper), abs(helper)),
                        "starwardhearth:star_altar_level_i1"),
                "紫水晶十字缺一块时应降级到子集配方 i1");

        helper.succeed();
    }

    /**
     * 解除已激活结构：方块状态、方块实体与活跃索引必须同时回到「未激活」。
     *
     * <p>真实激活流程需要玩家（{@code StarCoreBlock#registerStar}），GameTest 里没有玩家，
     * 所以这里手动构造「已激活 + 有成员 + 已登记」的前置状态，只验证
     * {@link MultiblockStructure#deactivate} 的三件收尾：方块状态、成员清单、注册表注销。
     * 成员方块还原（{@code LockedMemberBlockEntity#restore}）依赖锁定阶段写入的原方块快照，
     * 由该方块实体自己的测试覆盖。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void deactivateClearsActivationMembersAndRegistry(GameTestHelper helper) {
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
        BlockPos coreAbs = abs(helper);
        ServerLevel serverLevel = (ServerLevel) level(helper);

        // 构造「已激活」：方块状态负责外观，方块实体负责持久化，两者都要置位。
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                .setValue(StarCoreBlock.ACTIVATED, true));
        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
        helper.assertTrue(core != null, "激活后的星核应当有方块实体");
        core.setActivated(true);
        core.setMembers(List.of(coreAbs.offset(1, 0, 0)));

        // 登记进活跃索引：解除后这里必须查不到它。
        StarEntry entry = new StarEntry(UUID.randomUUID(), coreAbs, "gametest", "gametest", "",
                1, false, Map.of());
        StarRegistryData registry = StarRegistryData.get(serverLevel);
        try {
            helper.assertTrue(registry.add(serverLevel, entry), "测试前置：星核应当能登记进活跃索引");

            MultiblockStructure.deactivate(level(helper), coreAbs, null);

            StarCoreBlockEntity after = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
            helper.assertTrue(after != null, "解除后星核方块实体应当还在");
            helper.assertTrue(!after.isActivated(), "解除后方块实体应回到未激活");
            helper.assertTrue(!helper.getBlockState(CORE).getValue(StarCoreBlock.ACTIVATED),
                    "解除后方块状态应回到未激活");
            helper.assertTrue(after.getMembers().isEmpty(), "解除后成员清单应清空");
            helper.assertTrue(!registry.contains(serverLevel.dimension().location(), coreAbs),
                    "解除后活跃索引应当注销该星核");

            helper.succeed();
        } finally {
            // 失败路径兜底：解除本身会注销，这里只防止中途断言失败留下幽灵星引
            registry.remove(serverLevel, coreAbs);
        }
    }

    /**
     * 非对称配方：判定只在它自己的旋转下成立，预览也必须选中同一个朝向。
     *
     * <p>内置三份祭坛配方都是 4 重旋转对称的，摆成任何朝向都能匹配，测不出「朝向」。
     * 所以这里用 {@link StructureRecipe#fromJson} 现造一份两件不同的非对称配方
     * （石头在东、玻璃在南）：把它按 90° 变换摆出来，只有 1 号变换应当命中。</p>
     *
     * <p>预览这一段验证的是另一件事：{@code previewOf} 要在这份配方的 8 个朝向里挑
     * 「已就位最多」的那个。挑错朝向时 {@code transformIndex} 会停在 0，客户端就会
     * 把还差的部件画在错误的一侧——判定通过但预览错位，是最难从日志里发现的一类问题。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void asymmetricRecipeOnlyMatchesItsOwnRotation(GameTestHelper helper) {
        StructureRecipe recipe = StructureRecipe.fromJson(
                new ResourceLocation("starwardhearth:gametest_asymmetric"),
                JsonParser.parseString("""
                        {
                          "priority": 0,
                          "level": 1,
                          "parts": [
                            { "pos": [0, 0, 0], "core": true },
                            { "pos": [1, 0, 0], "block": "minecraft:stone" },
                            { "pos": [0, 0, 1], "block": "minecraft:glass" }
                          ]
                        }
                        """).getAsJsonObject());
        helper.assertTrue(recipe != null, "测试用的非对称配方应当能解析");

        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
        // 原样摆放：石头在东、玻璃在南，对应 0 号变换。
        helper.setBlock(CORE.offset(1, 0, 0), Blocks.STONE);
        helper.setBlock(CORE.offset(0, 0, 1), Blocks.GLASS);
        helper.assertTrue(recipe.findMatch(level(helper), abs(helper)) == 0,
                "原样摆放应命中 0 号变换，实际：" + recipe.findMatch(level(helper), abs(helper)));

        // 按 90° 变换重摆：石头 → 南、玻璃 → 西。位置用 TRANSFORMS 现算，
        // 不手抄坐标——手抄等于把变换公式复制一遍，公式改了测试不会跟着变。
        helper.setBlock(CORE.offset(1, 0, 0), Blocks.AIR);
        helper.setBlock(CORE.offset(0, 0, 1), Blocks.AIR);
        BlockPos stoneAt = StructureRecipe.TRANSFORMS.get(1).apply(new BlockPos(1, 0, 0));
        BlockPos glassAt = StructureRecipe.TRANSFORMS.get(1).apply(new BlockPos(0, 0, 1));
        helper.setBlock(CORE.offset(stoneAt), Blocks.STONE);
        helper.setBlock(CORE.offset(glassAt), Blocks.GLASS);

        int matchedRotation = recipe.findMatch(level(helper), abs(helper));
        helper.assertTrue(matchedRotation == 1,
                "按 90° 变换摆放后应当命中 1 号变换，实际：" + matchedRotation);

        MultiblockValidator.PreviewMatch preview =
                MultiblockValidator.previewOf(recipe, level(helper), abs(helper));
        helper.assertTrue(preview.transformIndex() == 1,
                "预览应选已就位最多的 1 号朝向，实际：" + preview.transformIndex());
        helper.assertTrue(preview.matched() == 3 && preview.missing().isEmpty(),
                "摆齐的配方应显示 3/3 已就位且无缺失，实际：" + preview.matched() + "/" + preview.total()
                        + "，缺失 " + preview.missing().size());

        helper.succeed();
    }

    /**
     * 预览排序：还差件数少者先 → 已就位件数多者先 → level（小者先）→ priority，逐级都不能写反。
     *
     * <p>分两段中间态验证：只摆十字位紫水晶块时，i2/i3 都是缺 4 件（5/9），i1 也是缺 4 件
     * （1/5），先靠「已就位多者先」把 i2/i3 排到 i1 前，再靠「等级小者先」把 i2 排到 i3 前；
     * 再清掉紫水晶、只摆四角石头时，i1 缺 0 件（5/5）而 i2 缺 4 件（5/9），靠「还差件数
     * 少者先」先显示已完成的 1 级。刚放下星核的初态（三份分别缺 4 / 8 / 8 件）同理推出 1 级，
     * 不会再被 9 件的 2 级压过。</p>
     *
     * <p>断言用「相对次序」而不是固定下标：预览候选里还可能有玩家数据包的配方，
     * 总数不该被测试写死；但三份内置配方之间的先后是契约，必须钉住。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void previewRankPrefersFewestMissingThenMatched(GameTestHelper helper) {
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
        // 中间态 A：只摆十字位紫水晶块，四角空着。
        placeAmethystCross(helper);
        List<MultiblockValidator.PreviewMatch> previews =
                MultiblockValidator.findPreviews(level(helper), abs(helper));
        helper.assertTrue(previews.size() >= 3,
                "至少应有三份内置祭坛配方的预览，实际：" + previews.size());

        int level3 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i3");
        int level2 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i2");
        int level1 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i1");
        helper.assertTrue(level3 >= 0 && level2 >= 0 && level1 >= 0,
                "三份内置祭坛配方都应出现在预览候选里，实际下标："
                        + level3 + "/" + level2 + "/" + level1);

        helper.assertTrue(level2 < level3,
                "缺件数与已就位数都相同时，低等级的 i2 应排在 i3 之前");
        helper.assertTrue(level2 < level1,
                "已就位 5 件的 i2（5/9）应排在只就位 1 件的 i1（1/5）之前");

        // 中间态 B：清掉十字位紫水晶、四角摆石头——i1 完整 5/5，i2 只在四角 + core 就位 5/9。
        clearAmethystCross(helper);
        placeAltarCorners(helper, CORNER);
        previews = MultiblockValidator.findPreviews(level(helper), abs(helper));
        level3 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i3");
        level2 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i2");
        level1 = indexOfRecipe(previews, "starwardhearth:star_altar_level_i1");
        helper.assertTrue(level1 < level2,
                "i1 缺 0 件（5/5）应排在缺 4 件的 i2（5/9）之前");
        helper.assertTrue(level1 < level3,
                "i1 已就位 5 件，应排在只就位 1 件的 i3 之前，实际下标：" + level1 + "/" + level3);

        // 首项的已就位数必须是全部候选里的最大值：排序第一级写反（升序）时这条立刻红。
        int maxMatched = previews.stream().mapToInt(MultiblockValidator.PreviewMatch::matched)
                .max().orElse(-1);
        helper.assertTrue(previews.get(0).matched() == maxMatched,
                "排序首项的已就位数应是最大值，实际首项 " + previews.get(0).matched()
                        + "，最大值 " + maxMatched);

        // 缺失列表要带原标签：材料 HUD 靠 tag 显示「任意紫水晶块」，只剩候选方块时只能写死成某一种。
        // 中间态 B 里 i2 是 5/9，缺的正是四个十字位紫水晶块。
        MultiblockValidator.PreviewMatch top = previews.get(level2);
        helper.assertTrue(top.matched() == 5 && top.total() == 9,
                "i2 应当是 5/9 已就位，实际：" + top.matched() + "/" + top.total());
        helper.assertTrue(top.missing().size() == 4,
                "i2 还差 4 个十字位紫水晶块，实际缺失：" + top.missing().size());
        long taggedMissing = top.missing().stream().filter(part -> part.tag() != null).count();
        helper.assertTrue(taggedMissing == 4,
                "缺的 4 个紫水晶块应带原标签（材料 HUD 显示「任意紫水晶块」依赖它），实际带标签：" + taggedMissing);

        helper.succeed();
    }

    /**
     * 结构配方「整份无效」的每一种写法都必须返回 {@code null}。
     *
     * <p>这些分支原本只打一条 {@code warn}，没有断言——所以「配方写错 → 静默退回成
     * 只有 core 的配方 → 任何星核都能匹配」这种人祸在测试里看不见。其中最危险的是
     * 误用合成表字段（{@code item} / {@code type}）：如果选择「跳过该部件」而不是整份
     * 拒载，一个 9 部件的祭坛会退化成「只认 core」，玩家放个星核就算激活。</p>
     *
     * <p>不摆任何方块：这条测的是解析，不是世界判定，{@code fromJson} 的分支在这里
     * 就能跑全。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void unloadableRecipeIsRejectedInsteadOfMatchingAnything(GameTestHelper helper) {
        helper.assertTrue(parseRecipe("{}") == null, "缺少 parts 数组必须整份放弃");
        helper.assertTrue(parseRecipe("{\"parts\":[]}") == null, "parts 为空必须整份放弃");

        // 没有 core 就没有锚点，激活时无从展开成员清单。
        helper.assertTrue(parseRecipe("{\"parts\":[{\"pos\":[0,0,0],\"block\":\"minecraft:stone\"}]}") == null,
                "缺少 core 必须整份放弃");
        helper.assertTrue(parseRecipe(
                        "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"pos\":[0,1,0],\"core\":true}]}") == null,
                "出现两个 core 必须整份放弃");

        // core 不在原点：展开出的星核坐标会与真实星核错位，激活 / 判定全部失真。
        helper.assertTrue(parseRecipe("{\"parts\":[{\"pos\":[0,1,0],\"core\":true}]}") == null,
                "core 的 pos 不是 [0,0,0] 必须整份放弃");

        // 误用合成表字段：整份拒载，绝不退化成「只剩 core」。
        helper.assertTrue(parseRecipe(
                        "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"pos\":[1,0,0],\"item\":\"minecraft:stone\"}]}") == null,
                "部件误用合成表字段 item 必须整份放弃");
        helper.assertTrue(parseRecipe(
                        "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},"
                                + "{\"pos\":[1,0,0],\"block\":\"minecraft:stone\",\"type\":\"top\"}]}") == null,
                "用 type 限定方块状态必须整份放弃（当前版本不支持状态匹配）");

        helper.succeed();
    }

    /**
     * 单个部件坏掉只跳过该部件，不要拖垮整份配方。
     *
     * <p>与上一条的区别是「错误范围」：上一条是配方级错误（缺 core、误用字段），必须整份
     * 拒载；这一条是部件级错误（引用了不存在的方块、标签 ID 格式非法、pos 缺失或不是三元组、
     * 根本没有方块描述），跳过该部件即可——否则少写一个方块 ID 就让整座祭坛失效，
     * 排查成本远高于一条警告。</p>
     *
     * <p>每条用例都带一个合法的 core：这样「配方仍能解析」与「坏部件确实被丢掉」两个
     * 结论可以同时断言，不会因为 {@code parts} 为空而误判。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void brokenSinglePartIsSkippedButRecipeSurvives(GameTestHelper helper) {
        StructureRecipe unknownBlock = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},"
                        + "{\"pos\":[1,0,0],\"block\":\"starwardhearth:not_a_real_block\"}]}");
        helper.assertTrue(unknownBlock != null && unknownBlock.parts().size() == 1,
                "未知方块只应跳过该部件，core 仍应保留");

        StructureRecipe badTag = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},"
                        + "{\"pos\":[1,0,0],\"tag\":\"Not A Valid Id\"}]}");
        helper.assertTrue(badTag != null && badTag.parts().size() == 1,
                "非法标签 ID 只应跳过该部件，不能让整份配方抛异常");

        StructureRecipe noPos = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"block\":\"minecraft:stone\"}]}");
        helper.assertTrue(noPos != null && noPos.parts().size() == 1, "缺少 pos 的部件应被跳过");

        StructureRecipe shortPos = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"pos\":[1,0],\"block\":\"minecraft:stone\"}]}");
        helper.assertTrue(shortPos != null && shortPos.parts().size() == 1, "pos 不是三元组应被跳过");

        StructureRecipe noDescription = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"pos\":[1,0,0]}]}");
        helper.assertTrue(noDescription != null && noDescription.parts().size() == 1,
                "既没有 core 也没有 tag / block 的部件应被跳过");

        helper.succeed();
    }

    /**
     * 「加载成功、但永远配不上」的写法只警告、不拒载，且部件不能被悄悄合并。
     *
     * <p>这一条的判据不是「有没有报错」，而是「加载后还剩几个部件」：</p>
     * <ul>
     *     <li>同坐标写两个部件：部件之间是「与」关系，两个不同方块永远不可能同时成立——
     *         这是配置错误，但配方本身结构合法，只警告；两个部件都要保留，作者才能在
     *         日志里看到自己在哪个坐标冲突了。</li>
     *     <li>未知字段：只警告（例如想限定台阶上下半砖的 {@code state}），配方照常加载。</li>
     *     <li>同一部件写了 core 与 block：按 core &gt; tag &gt; block 只取第一个，
     *         <b>不能</b>变成两个部件——多出来的那个会把「与」关系写死成永不成立。</li>
     * </ul>
     *
     * <p>顺带钉住 {@code priority} / {@code level} 的缺省值（0 / 1）：预览排序与激活择优
     * 都读这两个数，默认值一改，排序结果就跟着漂。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void toleratedFlawsLoadWithoutMergingParts(GameTestHelper helper) {
        StructureRecipe duplicated = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true},{\"pos\":[0,0,0],\"block\":\"minecraft:stone\"}]}");
        helper.assertTrue(duplicated != null && duplicated.parts().size() == 2,
                "同坐标重复部件应只警告、不拒载，两个部件都保留");

        StructureRecipe unknownField = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true,\"state\":\"top\"}]}");
        helper.assertTrue(unknownField != null && unknownField.parts().size() == 1,
                "未知字段应只警告、不拒载");

        StructureRecipe coreWins = parseRecipe(
                "{\"parts\":[{\"pos\":[0,0,0],\"core\":true,\"block\":\"minecraft:stone\"}]}");
        helper.assertTrue(coreWins != null && coreWins.parts().size() == 1
                        && coreWins.parts().get(0).core(),
                "同一部件写多个描述时应按 core 优先，且只产生一个部件");

        StructureRecipe defaults = parseRecipe("{\"parts\":[{\"pos\":[0,0,0],\"core\":true}]}");
        helper.assertTrue(defaults != null && defaults.priority() == 0 && defaults.level() == 1,
                "缺省 priority / level 应为 0 / 1");

        StructureRecipe explicit = parseRecipe(
                "{\"priority\":7,\"level\":3,\"parts\":[{\"pos\":[0,0,0],\"core\":true}]}");
        helper.assertTrue(explicit != null && explicit.priority() == 7 && explicit.level() == 3,
                "显式 priority / level 应原样读出");

        helper.succeed();
    }

    /**
     * {@code mirror: false} 的配方只接受 4 种旋转，拒绝镜像朝向；缺省 {@code true} 的对照配方仍接受。
     *
     * <p>用一份手性非对称配方（东向 2 格 + 南侧 1 格、三种不同方块）摆出镜像形态：
     * 如果只按旋转判断，镜像摆法会被误判成某个旋转朝向而激活，玩家会搭出「镜中祭坛」
     * 也能点亮；预览同理不能推荐镜像朝向。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void mirrorDisabledRejectsMirroredLayoutButKeepsRotations(GameTestHelper helper) {
        StructureRecipe noMirror = parseChiralRecipe("gametest_mirror_off", false);
        StructureRecipe withMirror = parseChiralRecipe("gametest_mirror_on", true);
        helper.assertTrue(noMirror != null && withMirror != null, "测试用的手性配方应当能解析");
        helper.assertTrue(!noMirror.mirrors() && noMirror.transformCount() == 4,
                "mirror=false 时只能有 4 种旋转朝向，实际 " + noMirror.transformCount());
        helper.assertTrue(withMirror.mirrors() && withMirror.transformCount() == 8,
                "mirror 缺省 / true 时应有 8 种朝向，实际 " + withMirror.transformCount());

        // 旋转摆法（90°）两种配方都应接受：mirror=false 只是禁用镜像，不会禁用旋转。
        placeRecipeAtTransform(helper, noMirror, 1);
        int rotationMatch = noMirror.findMatch(level(helper), abs(helper));
        helper.assertTrue(rotationMatch == 1, "mirror=false 仍应接受 90° 旋转，实际：" + rotationMatch);

        // 第 5 个变换 = 镜像 + 90°：只有带镜像的配方能匹配，禁用镜像的必须整体拒绝。
        placeRecipeAtTransform(helper, noMirror, 5);
        int mirroredDisabled = noMirror.findMatch(level(helper), abs(helper));
        helper.assertTrue(mirroredDisabled == -1,
                "mirror=false 必须拒绝镜像朝向，实际匹配：" + mirroredDisabled);
        int mirroredEnabled = withMirror.findMatch(level(helper), abs(helper));
        helper.assertTrue(mirroredEnabled == 5,
                "mirror=true 时镜像摆法应匹配 5 号变换，实际：" + mirroredEnabled);

        MultiblockValidator.PreviewMatch preview =
                MultiblockValidator.previewOf(noMirror, level(helper), abs(helper));
        helper.assertTrue(preview.transformIndex() >= 0 && preview.transformIndex() < 4,
                "mirror=false 的预览不得选到镜像朝向，实际：" + preview.transformIndex());
        helper.assertTrue(preview.matched() < preview.total(),
                "镜像摆法在 mirror=false 下不应被判定为完成，实际 "
                        + preview.matched() + "/" + preview.total());
        helper.succeed();
    }

    /**
     * 预览朝向打平时优先玩家面朝方向；偏好只在合法变换范围内生效，且绝不能盖过更优的已就位数。
     *
     * <p>只放星核时所有朝向都只有 core 一件就位，是天然平局；此时客户端传给服务端的
     * 玩家朝向偏好决定预览朝向。{@code mirror=false} 的配方只有 0~3 号变换，传镜像偏好
     * （5）必须回落到默认顺序，不能把禁用镜像的蓝图转成镜像。最后摆上一件方块制造
     * 「1 号朝向更优」，偏好 0 不能再把它抢走。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void previewTiePrefersRequestedOrientation(GameTestHelper helper) {
        StructureRecipe withMirror = parseChiralRecipe("gametest_preference_on", true);
        StructureRecipe noMirror = parseChiralRecipe("gametest_preference_off", false);
        helper.assertTrue(withMirror != null && noMirror != null, "测试用的手性配方应当能解析");
        clearRecipeParts(helper, withMirror);
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());

        for (int preferred = 0; preferred < 4; preferred++) {
            int selected = MultiblockValidator.previewOf(noMirror, level(helper), abs(helper), preferred)
                    .transformIndex();
            helper.assertTrue(selected == preferred,
                    "已就位数打平时应优先玩家朝向 " + preferred + "，实际：" + selected);
        }
        helper.assertTrue(MultiblockValidator.previewOf(withMirror, level(helper), abs(helper), 5)
                        .transformIndex() == 5,
                "mirror=true 时镜像偏好 5 应生效");
        helper.assertTrue(MultiblockValidator.previewOf(noMirror, level(helper), abs(helper), 5)
                        .transformIndex() == 0,
                "mirror=false 时越界的镜像偏好 5 必须被忽略并回落到 0 号变换");

        // 摆出 1 号变换下的石头：该朝向有 2 件就位（core + 石头），比其它朝向更优。
        BlockPos stoneUnderTransform1 = StructureRecipe.TRANSFORMS.get(1).apply(new BlockPos(1, 0, 0));
        helper.setBlock(CORE.offset(stoneUnderTransform1), Blocks.STONE);
        helper.assertTrue(MultiblockValidator.previewOf(withMirror, level(helper), abs(helper), 0)
                        .transformIndex() == 1,
                "有更优朝向（已就位 2 件）时，玩家朝向偏好 0 不得覆盖它");
        helper.succeed();
    }

    /**
     * 锁定成员被外力（命令 / 其他模组）移除后，星核应自愈地解除而不是继续亮着。
     *
     * <p>构造「激活星核 + 两个锁定成员 + 活跃索引」的状态：把其中一个成员直接设成空气
     * （绕过正常的挖掘拦截）。{@link com.glasstarnight.starwardhearth.block.LockedMemberBlock#onRemove}
     * 应先把该格从成员清单摘掉再走统一解除：星核状态与方块实体回到未激活、另一个成员
     * 还原成原方块、成员清单清空、活跃索引注销。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void externallyRemovedMemberSelfHealsActivation(GameTestHelper helper) {
        ServerLevel serverLevel = (ServerLevel) level(helper);
        BlockPos coreAbs = abs(helper);
        BlockPos removedAbs = coreAbs.offset(1, 0, 0);
        BlockPos keptAbs = coreAbs.offset(-1, 0, 0);
        StarRegistryData registry = StarRegistryData.get(serverLevel);

        helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                .setValue(StarCoreBlock.ACTIVATED, true));
        StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
        helper.assertTrue(core != null, "激活后的星核应当有方块实体");
        core.setActivated(true);

        // 两个真实方块先交给 lockMember 物化（记录原方块状态与归属星核），再写入成员清单。
        helper.setBlock(CORE.offset(1, 0, 0), Blocks.STONE);
        helper.setBlock(CORE.offset(-1, 0, 0), Blocks.STONE);
        MultiblockStructure.lockMember(serverLevel, coreAbs, removedAbs, null);
        MultiblockStructure.lockMember(serverLevel, coreAbs, keptAbs, null);
        core.setMembers(List.of(coreAbs, removedAbs, keptAbs));

        StarEntry entry = new StarEntry(UUID.randomUUID(), coreAbs, "gametest", "gametest", "",
                1, false, Map.of());
        try {
            helper.assertTrue(registry.add(serverLevel, entry), "测试前置：星核应当能登记进活跃索引");

            // 外力直接移除：不是玩家挖掘，不经过 StructureBreakingHandler。
            serverLevel.setBlock(removedAbs, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

            StarCoreBlockEntity after = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
            helper.assertTrue(after != null, "自愈解除后星核方块实体应当还在");
            helper.assertTrue(!after.isActivated()
                            && !helper.getBlockState(CORE).getValue(StarCoreBlock.ACTIVATED),
                    "成员被外力移除后星核必须回到未激活");
            helper.assertTrue(after.getMembers().isEmpty(),
                    "自愈解除后成员清单应清空，实际：" + after.getMembers().size());
            helper.assertTrue(serverLevel.getBlockState(keptAbs).is(Blocks.STONE),
                    "另一个锁定的成员应被还原成原方块（石头）");
            helper.assertTrue(!registry.contains(serverLevel.dimension().location(), coreAbs),
                    "自愈解除后活跃索引应注销该星核");
            helper.succeed();
        } finally {
            // 失败路径兜底：防止断言失败留下幽灵星引或残留方块
            registry.remove(serverLevel, coreAbs);
            helper.setBlock(CORE.offset(1, 0, 0), Blocks.AIR);
            helper.setBlock(CORE.offset(-1, 0, 0), Blocks.AIR);
        }
    }

    /**
     * 站在已激活星核上手持星引之钥右键：必须解除结构，而不是被观星分支抢走；
     * 解除后星核方块与星星信息（身份 / 名字 / 公有私有 / 等级 / 风味）保留。
     *
     * <p>玩家被摆成「站在星核上」（{@link StarCoreBlock#isStandingOn} 为真）且主手是钥匙，
     * 走的是不蹲下的方块 {@code use} 路径。服务端在观星分支之前判钥匙让路，随后进入
     * 已激活分支调用 {@code deactivateByKey}。解除只停摆星核，不改写星星档案。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void starKeyRightClickDeactivatesAndKeepsStarInfo(GameTestHelper helper) {
        ServerLevel serverLevel = (ServerLevel) level(helper);
        BlockPos coreAbs = abs(helper);
        StarRegistryData registry = StarRegistryData.get(serverLevel);
        ServerPlayer player = null;
        try {
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            StarCoreBlockEntity core = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
            helper.assertTrue(core != null, "激活后的星核应当有方块实体");
            core.setActivated(true);
            UUID starId = core.getOrCreateStarId();
            core.claimBy("gametest-owner", "gametest-owner-uuid");
            core.setStarName("测试之星");
            core.setStarPublic(true);
            core.setStarLevel(2);
            AppliedFlavors flavors = AppliedFlavors.of(
                    Map.of(new ResourceLocation("starwardhearth", "exploration"), 1));
            core.setFlavors(flavors);
            helper.assertTrue(registry.add(serverLevel, new StarEntry(starId, coreAbs,
                            core.getStarOwner(), core.getStarOwnerUuid(), core.getStarName(),
                            core.getStarLevel(), core.isStarPublic(), core.getFlavors().levels())),
                    "测试前置：星核应当能登记进活跃索引");

            player = joinMockServerPlayer(serverLevel);
            player.setShiftKeyDown(false);
            player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);
            helper.assertTrue(StarCoreBlock.isStandingOn(player, coreAbs),
                    "测试前置：假玩家必须站在星核上（否则走不到观星让路分支）");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.STAR_KEY.get()));
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(coreAbs), Direction.UP, coreAbs, false);

            InteractionResult result = ModBlocks.STAR_CORE.get().use(
                    serverLevel.getBlockState(coreAbs), serverLevel, coreAbs, player,
                    InteractionHand.MAIN_HAND, hit);
            helper.assertTrue(result == InteractionResult.SUCCESS,
                    "持钥匙右键已激活星核应被成功消费，实际：" + result);

            StarCoreBlockEntity after = (StarCoreBlockEntity) helper.getBlockEntity(CORE);
            helper.assertTrue(after != null, "解除后星核方块实体与方块都应保留");
            helper.assertTrue(serverLevel.getBlockState(coreAbs).is(ModBlocks.STAR_CORE.get()),
                    "解除后星核方块本身仍应是星核（不是空气 / 掉落）");
            helper.assertTrue(!after.isActivated()
                            && !serverLevel.getBlockState(coreAbs).getValue(StarCoreBlock.ACTIVATED),
                    "站在星核上持钥匙右键应走解除而不是观星：星核必须回到未激活");
            helper.assertTrue(after.getMembers().isEmpty(), "解除后成员清单应清空");
            helper.assertTrue(!registry.contains(serverLevel.dimension().location(), coreAbs),
                    "解除后活跃索引应注销该星核");
            helper.assertTrue(starId.equals(after.getStarId()),
                    "解除后星星身份应保留，期望 " + starId + "，实际 " + after.getStarId());
            helper.assertTrue("gametest-owner".equals(after.getStarOwner()),
                    "解除后拥有者名字应保留");
            helper.assertTrue("gametest-owner-uuid".equals(after.getStarOwnerUuid()),
                    "解除后拥有者 UUID 应保留");
            helper.assertTrue("测试之星".equals(after.getStarName()), "解除后自定义名字应保留");
            helper.assertTrue(after.isStarPublic(), "解除后公有标志应保留");
            helper.assertTrue(after.getStarLevel() == 2, "解除后等级应保留");
            helper.assertTrue(after.getFlavors().levels().equals(flavors.levels()),
                    "解除后风味应保留，期望 " + flavors.levels() + "，实际 " + after.getFlavors().levels());
            helper.succeed();
        } finally {
            if (player != null) {
                serverLevel.getServer().getPlayerList().remove(player);
            }
            registry.remove(serverLevel, coreAbs);
            helper.setBlock(CORE, Blocks.AIR);
        }
    }

    /**
     * 预览入口校验的逐条断言与 show / cycle 接线：非法目标不建会话、合法目标建会话、
     * 已有会话遇到失效目标（玩家走远）必须被 cycle 撤掉。
     *
     * <p>坐标来自客户端的滚轮包不能信任：非星核、已激活、超过 32 格、跨维度四条都要拒。
     * {@code show} 走 {@code isValidTarget} 拒绝时不建会话；{@code cycle} 拒绝时还会先删掉
     * 旧会话（否则客户端会继续画上一份线框）。</p>
     *
     * @param helper GameTest 脚手架（由框架注入）
     */
    @GameTest(template = "empty")
    public static void previewEntryValidationRejectsInvalidTargets(GameTestHelper helper) {
        ServerLevel serverLevel = (ServerLevel) level(helper);
        BlockPos coreAbs = abs(helper);
        ServerPlayer player = null;
        try {
            player = joinMockServerPlayer(serverLevel);
            player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);

            helper.setBlock(CORE, Blocks.STONE);
            helper.assertTrue(!StructurePreviewService.isValidTarget(player, serverLevel, coreAbs),
                    "非星核方块不能打开预览");
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get().defaultBlockState()
                    .setValue(StarCoreBlock.ACTIVATED, true));
            helper.assertTrue(!StructurePreviewService.isValidTarget(player, serverLevel, coreAbs),
                    "已激活星核不能打开建造预览");
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
            helper.assertTrue(StructurePreviewService.isValidTarget(player, serverLevel, coreAbs),
                    "32 格内的未激活星核应通过入口校验");

            player.setPos(coreAbs.getX() + 33.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);
            helper.assertTrue(!StructurePreviewService.isValidTarget(player, serverLevel, coreAbs),
                    "超过 32 格的目标必须拒绝");
            player.setPos(coreAbs.getX() + 0.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);

            ServerLevel nether = serverLevel.getServer().getLevel(Level.NETHER);
            if (nether != null) {
                helper.assertTrue(!StructurePreviewService.isValidTarget(player, nether, coreAbs),
                        "玩家不在请求方声称的维度时必须拒绝");
            }

            // show：非法目标不建会话；合法目标建会话。
            helper.setBlock(CORE, Blocks.STONE);
            StructurePreviewService.show(player, serverLevel, coreAbs);
            helper.assertTrue(!StructurePreviewService.hasSession(player.getUUID()),
                    "非法目标的 show 不得建立预览会话");
            helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
            StructurePreviewService.show(player, serverLevel, coreAbs);
            helper.assertTrue(StructurePreviewService.hasSession(player.getUUID()),
                    "合法目标的 show 应建立预览会话");

            // cycle：玩家走远后旧会话必须撤掉（不发新包也要清，客户端才不会继续画线框）。
            player.setPos(coreAbs.getX() + 33.5D, coreAbs.getY() + 1.0D, coreAbs.getZ() + 0.5D);
            StructurePreviewService.cycle(player, serverLevel, coreAbs, 1);
            helper.assertTrue(!StructurePreviewService.hasSession(player.getUUID()),
                    "cycle 遇到非法目标（玩家已走远）必须撤掉旧会话");
            helper.succeed();
        } finally {
            if (player != null) {
                StructurePreviewService.forgetPlayer(player.getUUID());
                serverLevel.getServer().getPlayerList().remove(player);
            }
            helper.setBlock(CORE, Blocks.AIR);
        }
    }

    /**
     * 解析一份手性非对称配方，用来验证 {@code mirror} 开关与预览朝向偏好。
     *
     * <p>形状取「星核 + 东侧两格（石头 / 玻璃）+ 南侧一格紫水晶」：三种不同方块组成
     * 一个有手性的 L 形，镜像后无法被任何旋转覆盖，才能把「旋转」与「镜像」分开测。
     * 只存在于内存，不进配方加载器缓存。</p>
     *
     * @param path   配方 ID 的后缀（测试内部区分用）
     * @param mirror 是否允许镜像
     * @return 解析结果；测试配方合法时非空
     */
    private static StructureRecipe parseChiralRecipe(String path, boolean mirror) {
        String json = """
                {
                  "priority": 0,
                  "level": 1,
                  "mirror": %s,
                  "parts": [
                    { "pos": [0, 0, 0], "core": true },
                    { "pos": [1, 0, 0], "block": "minecraft:stone" },
                    { "pos": [2, 0, 0], "block": "minecraft:glass" },
                    { "pos": [1, 0, 1], "block": "minecraft:amethyst_block" }
                  ]
                }
                """.formatted(mirror);
        return StructureRecipe.fromJson(
                new ResourceLocation("starwardhearth:gametest_" + path),
                JsonParser.parseString(json).getAsJsonObject());
    }

    /**
     * 清掉测试配方所有部件在 8 种朝向下可能占用的位置（保留星核不动）。
     *
     * <p>同一测试里要反复切换摆放形态；上一种形态留下的方块会被当成已就位，
     * 所以每次摆放前按 {@link StructureRecipe#TRANSFORMS} 的并集清场。跳过 core
     * 部件，因为它在 8 种变换下都落在原点、会被星核本身占用。</p>
     *
     * @param helper GameTest 脚手架
     * @param recipe 测试配方
     */
    private static void clearRecipeParts(GameTestHelper helper, StructureRecipe recipe) {
        for (int transform = 0; transform < StructureRecipe.TRANSFORMS.size(); transform++) {
            for (StructureRecipe.Part part : recipe.parts()) {
                if (part.core()) {
                    continue;
                }
                BlockPos offset = StructureRecipe.TRANSFORMS.get(transform).apply(part.offset());
                helper.setBlock(CORE.offset(offset), Blocks.AIR);
            }
        }
    }

    /**
     * 清场后放上星核与指定朝向变换下的全部部件方块。
     *
     * @param helper         GameTest 脚手架
     * @param recipe         测试配方
     * @param transformIndex {@link StructureRecipe#TRANSFORMS} 的索引
     */
    private static void placeRecipeAtTransform(GameTestHelper helper, StructureRecipe recipe,
                                               int transformIndex) {
        clearRecipeParts(helper, recipe);
        helper.setBlock(CORE, ModBlocks.STAR_CORE.get());
        for (StructureRecipe.Part part : recipe.parts()) {
            if (part.block() == null) {
                continue;
            }
            BlockPos offset = StructureRecipe.TRANSFORMS.get(transformIndex).apply(part.offset());
            helper.setBlock(CORE.offset(offset), part.block());
        }
    }

    /**
     * 造一个真正登记进 {@code level.players()} 的假玩家（与 {@code AstrolabeSearchGameTest}
     * / {@code MeteorShowerGameTest} 同一做法）。
     *
     * <p>1.20.1 的 {@code GameTestHelper#makeMockServerPlayerInLevel()} 传入的
     * {@code Connection} 没有 Netty channel，Forge 登录补丁会 NPE；先用
     * {@code EmbeddedChannel} 把连接接上，再走同一条 {@code PlayerList#placeNewPlayer}
     * 登录路径。清理走 {@code PlayerList#remove}。</p>
     *
     * @param level 目标服务端世界
     * @return 已登录的假玩家
     */
    private static ServerPlayer joinMockServerPlayer(ServerLevel level) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "agent-multiblock-test");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // EmbeddedChannel 触发 channelActive，Connection 的 channel 字段由此被填上
        @SuppressWarnings("unused")
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        return player;
    }

    /**
     * 在锚点同层的四个角（{@code (±1,0,±1)}）摆上指定方块。
     *
     * <p>四角是 i1/i2 的 {@code forge:stone} 部件、i3 的 {@code beacon_base_blocks} 部件，
     * 调用方传具体方块来决定摆的是哪一级的四角。</p>
     *
     * @param helper GameTest 脚手架
     * @param block  要摆在四角的方块
     */
    private static void placeAltarCorners(GameTestHelper helper, Block block) {
        for (BlockPos offset : List.of(
                new BlockPos(1, 0, 1), new BlockPos(1, 0, -1),
                new BlockPos(-1, 0, 1), new BlockPos(-1, 0, -1))) {
            helper.setBlock(CORE.offset(offset), block);
        }
    }

    /**
     * 在锚点同层的四个十字位（{@code (±1,0,0)} / {@code (0,0,±1)}）摆上紫水晶块。
     *
     * <p>十字位是 i2/i3 的 {@code forge:storage_blocks/amethyst} 部件；i1 没有这四个部件。</p>
     *
     * @param helper GameTest 脚手架
     */
    private static void placeAmethystCross(GameTestHelper helper) {
        for (BlockPos offset : List.of(
                new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0),
                new BlockPos(0, 0, 1), new BlockPos(0, 0, -1))) {
            helper.setBlock(CORE.offset(offset), AMETHYST);
        }
    }

    /**
     * 清掉四个十字位的紫水晶块，回到只有四角 / core 的中间态。
     *
     * <p>与 {@link #placeAmethystCross} 成对：预览排序要在「有十字」与「无十字」两种中间态
     * 之间切换，才能分别验证「缺件数相同时已就位多者优先」与「缺件数不同时少者优先」，
     * 不用另造一套更小的配方。</p>
     *
     * @param helper GameTest 脚手架
     */
    private static void clearAmethystCross(GameTestHelper helper) {
        for (BlockPos offset : List.of(
                new BlockPos(1, 0, 0), new BlockPos(-1, 0, 0),
                new BlockPos(0, 0, 1), new BlockPos(0, 0, -1))) {
            helper.setBlock(CORE.offset(offset), Blocks.AIR);
        }
    }

    /**
     * 取测试世界的服务端 {@link Level}。
     *
     * <p>单独包一层是为了让「测试用哪个世界」只有一处：GameTest 跑在
     * {@code ServerLevel} 上，配方的标签判定与 {@code getBlockState} 都依赖它。</p>
     *
     * @param helper GameTest 脚手架
     * @return 测试所在的服务端世界
     */
    private static Level level(GameTestHelper helper) {
        return helper.getLevel();
    }

    /**
     * 把模板内相对坐标换算成世界坐标。
     *
     * <p>{@code MultiblockValidator} 接收的是世界坐标；模板会被框架搬到测试区的任意
     * 偏移处，直接用相对坐标去查方块会查到空气。</p>
     *
     * @param helper GameTest 脚手架
     * @return 锚点在世界中的绝对坐标
     */
    private static BlockPos abs(GameTestHelper helper) {
        return helper.absolutePos(CORE);
    }

    /**
     * 解析一份测试用的结构配方 JSON。
     *
     * <p>不读文件、不碰数据包：直接把 JSON 文本交给 {@code fromJson}，这样每条失败分支
     * 都能独立构造，不必为每一种写错方式准备一个资源文件。</p>
     *
     * <p>为什么这条只能放在 GameTest：{@code fromJson} 解析 {@code block} 字段要查
     * {@code ForgeRegistries.BLOCKS}，纯逻辑自测是不初始化注册表的裸 JVM，一调就崩。</p>
     *
     * @param json 配方 JSON 文本
     * @return 解析结果；配方被判定无效时为 {@code null}
     */
    private static StructureRecipe parseRecipe(String json) {
        return StructureRecipe.fromJson(PARSE_TEST_ID, JsonParser.parseString(json).getAsJsonObject());
    }

    /**
     * 判断匹配结果的配方 ID 是否为期望值（匹配失败时为 {@code false}）。
     *
     * @param match 匹配结果，可为 {@code null}
     * @param id    期望的完整配方 ID
     * @return 命中返回 {@code true}
     */
    private static boolean recipeIs(MultiblockValidator.StructureMatch match, String id) {
        return match != null && match.recipe().id().equals(new ResourceLocation(id));
    }

    /**
     * 在预览候选里按「命名空间 + 路径」定位一份配方。
     *
     * <p>不能只比路径：{@code multiblock/} 由所有命名空间共同贡献，任何数据包或模组都可能
     * 放一份同名路径的配方（例如本地临时测试包里的 {@code star_blessing:star_altar_level_1}），
     * 只按 path 找会命错命名空间。</p>
     *
     * @param previews 排好序的候选
     * @param id       完整配方 ID
     * @return 下标；找不到返回 {@code -1}
     */
    private static int indexOfRecipe(List<MultiblockValidator.PreviewMatch> previews, String id) {
        ResourceLocation target = new ResourceLocation(id);
        for (int i = 0; i < previews.size(); i++) {
            if (previews.get(i).recipe().id().equals(target)) {
                return i;
            }
        }
        return -1;
    }
}
