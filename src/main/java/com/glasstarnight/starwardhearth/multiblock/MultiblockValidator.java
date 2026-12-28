package com.glasstarnight.starwardhearth.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 多方块结构校验工具类。
 *
 * <p>结构布局全部来自数据包加载的 {@link StructureRecipe} 配方，本类只保留对外统一入口：
 * 遍历全部配方，任一配方匹配即认为结构有效；多份配方同时匹配时按
 * 「优先级 → 等级 → 配方 ID 字典序」择优（见 {@link #findMatch}）。新增 / 修改结构只需增改
 * {@code multiblock/*.json}，无需改动这里的判定逻辑。</p>
 *
 * <p>{@link #findMatch} 返回「匹配到哪个配方 + 哪个朝向」，供激活时展开成成员坐标清单
 * 锁定进星核方块实体；此后破坏 / 活塞推动都按这张清单查表判定，不再遍历配方。</p>
 *
 * <p>{@link #findPreview} 是“还没搭好”时的另一条路：它不要求全部部件匹配，而是猜
 * <b>玩家正在搭哪一份配方</b>，并列出还差的部件。它只服务建造预览，不参与激活判定。</p>
 */
public final class MultiblockValidator {

    /** 工具类，禁止实例化。 */
    private MultiblockValidator() {
    }

    /**
     * 一次结构匹配结果：匹配到的配方 + 该配方下的朝向变换索引。
     *
     * @param recipe         匹配到的结构配方
     * @param transformIndex {@link StructureRecipe#TRANSFORMS} 中的索引（0~7）
     */
    public record StructureMatch(StructureRecipe recipe, int transformIndex) {
    }

    /**
     * 预览里一个“还差”的部件。
     *
     * <p>{@code tag} 是**配方原本的判据**（按标签匹配时的那个标签），一路带到客户端：
     * 材料 HUD 要据此显示「任意台阶」而不是写死成候选首项那个方块。候选是等距采样后的
     * 一小撮，光看它反推不出原标签。</p>
     *
     * @param offset     经朝向变换后的相对偏移（相对星核）
     * @param candidates 这里可以放的方块候选（首项用于取形状画线框，其余供客户端每秒轮换显示）
     * @param tag        按标签匹配时的标签；方块 / 星核部件为 {@code null}
     */
    public record PreviewPart(BlockPos offset, List<Block> candidates, @Nullable TagKey<Block> tag) {
    }

    /**
     * 一次建造预览的结果。
     *
     * @param recipe         推测玩家正在搭的配方
     * @param transformIndex 该配方下已匹配部件最多的朝向
     * @param missing        还差的部件（标签为空等无法确定代表方块的部件会被跳过）
     * @param matched        该朝向下已就位的部件数
     * @param total          该配方的部件总数
     */
    public record PreviewMatch(StructureRecipe recipe, int transformIndex,
                               List<PreviewPart> missing, int matched, int total) {
    }

    /**
     * 找出以 {@code controllerPos} 为锚点的结构匹配到的「配方 + 朝向变换」。
     *
     * <p>遍历全部配方、每个配方的全部朝向变换（配方可用 {@code mirror=false} 只留 4 种
     * 旋转）；当多份配方同时匹配时，按「{@code priority}（值大者优先）→ {@code level}
     * （值大者优先）→ 配方 ID 字典序小者优先」的次序决定用哪一份（见 {@link #outranks}），
     * 避免「完整祭坛」与「子集配方」同时匹配时随机选中后者。激活结构时应调用本方法
     * 拿到结果，把匹配到的配方 + 朝向展开成成员坐标清单后锁定进星核方块实体。</p>
     *
     * @param level         方块所在的世界（客户端、服务端世界均可）
     * @param controllerPos 控制器方块（星核）坐标
     * @return 匹配结果；无效时返回 {@code null}
     */
    @Nullable
    public static StructureMatch findMatch(Level level, BlockPos controllerPos) {
        // 防御性判空：调用方传入空值时直接视为无效，避免空指针异常
        if (level == null || controllerPos == null) {
            return null;
        }

        // 记录「当前最优」的匹配；多配方同时命中时按「优先级 → 等级 → 配方 ID」择优
        StructureMatch best = null;
        for (StructureRecipe recipe : StructureRecipeLoader.recipes()) {
            int index = recipe.findMatch(level, controllerPos);
            if (index >= 0 && (best == null || outranks(recipe, best.recipe()))) {
                best = new StructureMatch(recipe, index);
            }
        }
        return best;
    }

    /**
     * 判断候选配方是否比当前已选中的配方「严格更优」。
     *
     * <p>比较次序固定为：</p>
     * <ol>
     *     <li>{@code priority}：值大者优先；</li>
     *     <li>{@code level}：优先级相同时，值大者优先；</li>
     *     <li>仍然相同：按配方 ID 字典序小者优先——与 {@link #comparePreview} 的平局兜底
     *         同一套确定性规则，不再依赖资源枚举 / 加载顺序。</li>
     * </ol>
     *
     * @param candidate 候选配方（本轮遍历到的）
     * @param current   当前已选中的配方
     * @return 候选配方应取代当前配方返回 {@code true}
     */
    private static boolean outranks(StructureRecipe candidate, StructureRecipe current) {
        if (candidate.priority() != current.priority()) {
            return candidate.priority() > current.priority();
        }
        if (candidate.level() != current.level()) {
            return candidate.level() > current.level();
        }
        return candidate.id().toString().compareTo(current.id().toString()) < 0;
    }

    /**
     * 推测玩家正在搭哪一份配方，并列出还差的部件。
     *
     * <p><b>与 {@link #findMatch} 的区别</b>：{@code findMatch} 是全有或全无——只有全部部件
     * 都匹配才返回结果，因此“搭到一半”时它什么都不知道。本方法放宽成“最像的那一份”：
     * 对每份配方的全部朝向各算一次已就位部件数，取该配方下已就位最多的朝向，再在配方之间
     * 挑一份最像的。它<b>只服务建造预览</b>，不参与激活判定，也不改变 {@code findMatch} 的语义。</p>
     *
     * <p><b>「最像」的判定顺序</b>（每一级都对应一个具体的坑）：</p>
     * <ol>
     *     <li><b>还差件数（{@code total - matched}）少者优先</b>——主判据：最接近搭完的那份。
     *         刚放下星核时三份内置祭坛分别缺 4 / 8 / 8 件，先看到的是 1 级（5 件配方），
     *         不会再被 9 件的 2 级压过；</li>
     *     <li><b>已就位部件数多者优先</b>——缺件数相同时，已经摆得更多的那份更可信，
     *         也避免“刚放一块就换了蓝图”的摇摆；</li>
     *     <li><b>{@code level} 小者优先</b>——缺件数与已就位数都相同时默认给较低等级
     *         （预览是“猜在建哪份”，入口从可负担的低等级开始，而不是复刻激活的
     *         「强者优先」）；</li>
     *     <li><b>{@code priority} 大者优先</b>——同等级内沿用数据包作者给的优先级；</li>
     *     <li><b>配方 ID 字典序小者优先</b>——平局兜底，保证结果与资源枚举顺序无关。</li>
     * </ol>
     *
     * @param level         方块所在的世界（服务端世界，配方只在服务端有）
     * @param controllerPos 控制器方块（星核）坐标
     * @return 预览结果；没有任何配方时返回 {@code null}
     */
    @Nullable
    public static PreviewMatch findPreview(Level level, BlockPos controllerPos) {
        List<PreviewMatch> all = findPreviews(level, controllerPos);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * 按「最像玩家正在搭的那份」排好序的全部候选。
     *
     * <p>给建造预览的“切换蓝图”用：调用方按这个顺序展示第 0、1、2……份，就是默认最像的一份
     * 加后面依次的可选项。排序规则见 {@link #findPreview} 的说明。</p>
     *
     * @param level         方块所在的世界
     * @param controllerPos 控制器方块（星核）坐标
     * @return 排好序的候选；世界为空或没有任何配方时返回空列表
     */
    public static List<PreviewMatch> findPreviews(Level level, BlockPos controllerPos) {
        if (level == null || controllerPos == null) {
            return List.of();
        }
        List<PreviewMatch> result = new ArrayList<>(StructureRecipeLoader.recipes().size());
        for (StructureRecipe recipe : StructureRecipeLoader.recipes()) {
            result.add(previewOf(recipe, level, controllerPos));
        }
        result.sort(MultiblockValidator::comparePreview);
        return result;
    }

    /**
     * 计算单份配方在当前世界下的预览（选它自己全部朝向里已就位最多的那个）。
     *
     * <p>“切换”时每次都重新调用它，而不是复用上一次的缺失列表——玩家可能刚摆上一件方块，
     * 预览必须跟着当前世界状态走。</p>
     *
     * @param recipe        要预览的配方
     * @param level         方块所在的世界
     * @param controllerPos 控制器方块（星核）坐标
     * @return 该配方的预览结果
     */
    public static PreviewMatch previewOf(StructureRecipe recipe, Level level, BlockPos controllerPos) {
        return previewOf(recipe, level, controllerPos, -1);
    }

    /**
     * 计算单份配方在当前世界下的预览，并在「已就位件数」打平时优先指定朝向。
     *
     * <p>{@code preferredTransform} 是给服务端渲染用的：把预览默认转向玩家面朝的方向。
     * 它只在平局时起作用，不影响任何配方的匹配结果与配方之间的排序。</p>
     *
     * @param recipe             要预览的配方
     * @param level              方块所在的世界
     * @param controllerPos      控制器方块（星核）坐标
     * @param preferredTransform 平局时优先的变换索引（0~7）；无偏好传负数
     * @return 该配方的预览结果
     */
    public static PreviewMatch previewOf(StructureRecipe recipe, Level level, BlockPos controllerPos,
                                         int preferredTransform) {
        // 先在这份配方的全部朝向里挑“已就位最多”的那个
        int bestTransform = -1;
        int bestMatched = -1;
        List<PreviewPart> bestMissing = List.of();
        for (int i : transformOrder(recipe, preferredTransform)) {
            int matched = 0;
            for (StructureRecipe.Part part : recipe.parts()) {
                BlockPos offset = StructureRecipe.TRANSFORMS.get(i).apply(part.offset());
                if (part.matcher().test(level.getBlockState(controllerPos.offset(offset)))) {
                    matched++;
                }
            }
            // 只有“更优”的朝向才去构建缺失列表：构建候选会查方块标签并排序，
            // 不该为最终用不上的朝向白花一次
            if (matched > bestMatched) {
                bestMatched = matched;
                bestTransform = i;
                bestMissing = buildMissing(recipe, level, controllerPos, i);
            }
        }
        return new PreviewMatch(recipe, bestTransform,
                List.copyOf(bestMissing), bestMatched, recipe.parts().size());
    }

    /**
     * 计算这份配方的朝向遍历顺序：偏好朝向放在最前，其余按 {@link StructureRecipe#TRANSFORMS}
     * 的原顺序，且只遍历配方允许的数量（{@code mirror=false} 时不含镜像）。
     *
     * <p>{@link #previewOf} 用“只有更优才替换”选朝向，平局自然保留先遍历者；把偏好放最前，
     * 平局就会选它。不另造一套平局判断。</p>
     *
     * @param recipe             配方
     * @param preferredTransform 偏好索引（越界 / 负数表示不偏好）
     * @return 遍历顺序（长度等于配方实际允许的变换数）
     */
    private static int[] transformOrder(StructureRecipe recipe, int preferredTransform) {
        int count = recipe.transformCount();
        int[] order = new int[count];
        int write = 0;
        if (preferredTransform >= 0 && preferredTransform < count) {
            order[write++] = preferredTransform;
        }
        for (int i = 0; i < count; i++) {
            if (i != preferredTransform) {
                order[write++] = i;
            }
        }
        return order;
    }

    /**
     * 列出某个朝向变换下还差的部件（附每格可以放的方块候选）。
     *
     * @param recipe        配方
     * @param level         世界
     * @param controllerPos 锚点（星核）坐标
     * @param transformIndex 朝向变换索引
     * @return 缺失部件（标签为空 / 候选为空的部件会被跳过）
     */
    private static List<PreviewPart> buildMissing(StructureRecipe recipe, Level level, BlockPos controllerPos,
                                                  int transformIndex) {
        List<PreviewPart> missing = new ArrayList<>();
        for (StructureRecipe.Part part : recipe.parts()) {
            BlockPos offset = StructureRecipe.TRANSFORMS.get(transformIndex).apply(part.offset());
            BlockState state = level.getBlockState(controllerPos.offset(offset));
            if (part.matcher().test(state)) {
                continue;
            }
            // 缺失位置是空气，只能按“该放什么”的候选列表取形状；标签为空时跳过该部件
            List<Block> candidates = part.candidates();
            if (!candidates.isEmpty()) {
                missing.add(new PreviewPart(offset, candidates, part.tag()));
            }
        }
        return missing;
    }

    /**
     * 候选之间的排序（越小越靠前）。
     *
     * @param a 候选 A
     * @param b 候选 B
     * @return 比较结果
     */
    private static int comparePreview(PreviewMatch a, PreviewMatch b) {
        int missingA = a.total() - a.matched();
        int missingB = b.total() - b.matched();
        if (missingA != missingB) {
            return Integer.compare(missingA, missingB);
        }
        if (a.matched() != b.matched()) {
            return Integer.compare(b.matched(), a.matched());
        }
        if (a.recipe().level() != b.recipe().level()) {
            return Integer.compare(a.recipe().level(), b.recipe().level());
        }
        if (a.recipe().priority() != b.recipe().priority()) {
            return Integer.compare(b.recipe().priority(), a.recipe().priority());
        }
        // 平局兜底：按配方 ID 字典序，保证结果与资源枚举顺序无关
        return a.recipe().id().toString().compareTo(b.recipe().id().toString());
    }
}
