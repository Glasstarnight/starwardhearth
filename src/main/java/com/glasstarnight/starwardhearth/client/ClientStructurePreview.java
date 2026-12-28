package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * 客户端「星引建造预览」缓存。
 *
 * <p>服务端算好“还差哪些部件、分别可以放什么”，客户端只做三件事：把方块 ID 还原成
 * {@link BlockState} 候选列表，在到期 / 换维度 / 走远时丢掉这份缓存，并在准星对准某一格时
 * 轮换显示其中一个（见 {@link StructurePreviewGhostRenderer}）。判定与配方一刻也不在
 * 客户端出现，所以整合包怎么改结构，这里都只是被动显示。</p>
 *
 * <p><b>“会话开着”和“有东西可画”是两件事</b>：滚到一份已经搭好的配方时，服务端下发的是
 * 空条目包——线框没有了，但预览会话还在（滚轮要继续翻别的候选）。所以对外的判断分成
 * {@link #isActive()}（会话有效，滚轮切换看这个）与 {@link #isValid()}（有内容可画，
 * 渲染看这个），两者不能混用。</p>
 *
 * <p><b>为什么只画缺失的位置</b>：已经摆好的部件是真实方块，玩家本来就看得见；把线框
 * 叠在它们身上反而挡视线。于是“什么都没摆”时预览就是完整结构，“摆对一件就少一格”，
 * 这正好是一份自解释的施工图。</p>
 */
public final class ClientStructurePreview {

    /** 玩家离星核超过这个距离就把预览丢掉（格）。 */
    private static final double MAX_DISTANCE = 32.0D;

    /**
     * 预览里的一格：已换算成世界坐标 + 这一格可以放的方块候选（默认状态）+ 原标签。
     *
     * <p>候选首项用于画线框形状（与旧版一致）；整份列表供准星对准这一格时每秒轮换
     * 显示半透明 ghost 方块。{@code tag} 是配方原本的判据（按标签匹配时才有），材料 HUD
     * 靠它把这一格标成「任意台阶」——候选只是等距采样后的一小撮，反推不出原标签。</p>
     *
     * @param pos    世界坐标
     * @param states 候选方块的默认状态（至少一个）
     * @param tag    原标签 ID（方块 / 星核部件为 {@code null}）
     */
    public record PreviewEntry(BlockPos pos, List<BlockState> states,
                               @Nullable ResourceLocation tag) {

        /**
         * 构造一格预览条目（候选列表拷贝成不可变）。
         *
         * @param pos    世界坐标
         * @param states 候选方块的默认状态（调用方保证非空）
         * @param tag    原标签 ID（可为空）
         */
        public PreviewEntry {
            states = List.copyOf(states);
        }

        /**
         * 线框形状用的代表状态（候选首项）。
         *
         * @return 首个候选的默认状态
         */
        public BlockState primary() {
            return states.get(0);
        }
    }

    /** 当前预览的锚点（星核坐标）。 */
    private static BlockPos corePos = BlockPos.ZERO;

    /** 当前预览的缺失部件（世界坐标）。 */
    private static List<PreviewEntry> entries = List.of();

    /** 过期时刻（世界时间 tick）。 */
    private static long expireTick;

    /** 预览所属维度；换维度后整份作废，避免把旧世界的线框画到新世界。 */
    private static ResourceLocation dimension;

    /**
     * 内容版本号：每次 {@link #accept} / {@link #clear} 自增。
     *
     * <p>建造预览的材料 HUD（{@link StructurePreviewHud}）按它判断「要不要重新聚合」——
     * 候选分组只在收到新预览时才会变，背包持有量则另外按 tick 节流刷新。</p>
     */
    private static int revision;

    /**
     * 最近一次收到的**原始**条目数（客户端不认识方块 / 标签为空时会被跳过，所以可能大于
     * {@link #entries()} 的条数）。
     *
     * <p>给材料 HUD 区分两种「没有可画的东西」：0 = 服务端说这一份已经搭好了；
     * 大于 0 = 有缺失格，但客户端一个候选都还原不出来（整合包客户端缺方块）。</p>
     */
    private static int receivedEntries;

    /** 这一份候选的身份 / 进度摘要（序号、候选总数、等级、已就位件数、配方总件数）。 */
    private static StructurePreviewMessage.Header header = StructurePreviewMessage.Header.EMPTY;

    /** 工具类，禁止实例化。 */
    private ClientStructurePreview() {
    }

    /**
     * 接收一份新预览（顶替旧的）。
     *
     * <p><b>空条目也算“会话打开”</b>：服务端在“这一份配方已经搭好了”时下发的是
     * <i>锚点 + 空条目 + 时长</i>（不是清除包），意思是“这份没东西可画了，但预览还开着，
     * 滚轮仍可以翻到别的候选”。所以这里即使 {@code rawEntries} 为空也要记住锚点 / 到期时间，
     * 只有 {@link #clear()} 才真正关闭会话——否则玩家一滚到已完成的配方，会话就被当成没了，
     * 滚轮接着去切物品栏，再也翻不动。</p>
     *
     * @param core          锚点（星核坐标）
     * @param rawEntries    缺失部件（相对偏移 + 候选方块 ID 列表；可为空列表）
     * @param durationTicks 持续时长（tick）
     * @param header        身份 / 进度摘要（序号、候选总数、等级、已就位件数、配方总件数）
     */
    public static void accept(BlockPos core, List<StructurePreviewMessage.Entry> rawEntries, int durationTicks,
                              StructurePreviewMessage.Header header) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            clear();
            return;
        }
        List<PreviewEntry> converted = new ArrayList<>(rawEntries.size());
        for (StructurePreviewMessage.Entry entry : rawEntries) {
            List<BlockState> states = new ArrayList<>(entry.blockIds().size());
            for (ResourceLocation blockId : entry.blockIds()) {
                Block block = ForgeRegistries.BLOCKS.getValue(blockId);
                // 客户端没装对应方块（服务端独有模组）时只跳过这一个候选，而不是画一个错误形状
                if (block == null || block == Blocks.AIR) {
                    continue;
                }
                states.add(block.defaultBlockState());
            }
            if (states.isEmpty()) {
                // 整格的候选客户端一个都不认识：这一格没有可画的形状，直接跳过
                continue;
            }
            converted.add(new PreviewEntry(core.offset(entry.offset()), states, entry.tag()));
        }
        corePos = core;
        entries = List.copyOf(converted);
        receivedEntries = rawEntries.size();
        ClientStructurePreview.header = header;
        expireTick = minecraft.level.getGameTime() + durationTicks;
        dimension = minecraft.level.dimension().location();
        revision++;
    }

    /**
     * 丢弃当前预览（激活成功、离开范围、换维度时调用）。
     */
    public static void clear() {
        corePos = BlockPos.ZERO;
        entries = List.of();
        receivedEntries = 0;
        header = StructurePreviewMessage.Header.EMPTY;
        expireTick = 0L;
        dimension = null;
        revision++;
    }

    /**
     * 判断“预览会话是否还开着”（滚轮切换用）——<b>不要求有可画的条目</b>。
     *
     * <p>滚到一份已经搭好的配方时，服务端下发的是空条目，但会话仍然有效；这里必须返回
     * {@code true}，否则客户端会放行滚轮、变成切物品栏，玩家就再也翻不到别的候选了。</p>
     *
     * @return 会话未关闭、未过期、同维度、星核还在、玩家没走远时返回 {@code true}
     */
    public static boolean isActive() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return false;
        }
        if (dimension == null || !minecraft.level.dimension().location().equals(dimension)) {
            return false;
        }
        // 星核被砸 / 被拆后线框立刻消失，不用等服务端清包或 60 秒过期
        if (!minecraft.level.getBlockState(corePos).is(ModBlocks.STAR_CORE.get())) {
            clear();
            return false;
        }
        if (minecraft.level.getGameTime() > expireTick) {
            return false;
        }
        return minecraft.player.distanceToSqr(Vec3.atCenterOf(corePos)) <= MAX_DISTANCE * MAX_DISTANCE;
    }

    /**
     * 判断当前预览是否有东西可画（渲染器每帧调用）。
     *
     * <p>= {@link #isActive()} 且缺失部件非空。会话开着但这一份已完成（空条目）时返回
     * {@code false}——不画线框，但滚轮仍然能切（那条路径看的是 {@link #isActive()}）。</p>
     *
     * @return 有内容、未过期、同维度、玩家没走远时返回 {@code true}
     */
    public static boolean isValid() {
        return !entries.isEmpty() && isActive();
    }

    /**
     * 取当前预览的锚点（星核坐标）。
     *
     * <p>滚轮切换用：预览打开后玩家往往已经开始摆方块、视线落在缺失线框上，不再压着星核，
     * 这时切换请求需要一个“这台结构在哪”的坐标——报告单里的锚点就是它。调用方应先用
     * {@link #isActive()} 确认会话仍然有效，否则拿到的是上一份已过期预览的旧坐标。</p>
     *
     * @return 预览锚点（可能已失效，见上）
     */
    public static BlockPos corePos() {
        return corePos;
    }

    /**
     * 取当前预览的缺失部件（世界坐标）。
     *
     * @return 不可变列表
     */
    public static List<PreviewEntry> entries() {
        return entries;
    }

    /**
     * 取内容版本号（每次收到新预览 / 清空时自增）。
     *
     * @return 版本号
     */
    public static int revision() {
        return revision;
    }

    /**
     * 取最近一次收到的原始条目数（含客户端还原不出来的）。
     *
     * @return 原始条目数；没有预览时为 0
     */
    public static int receivedEntries() {
        return receivedEntries;
    }

    /**
     * 取这一份候选的身份 / 进度摘要。
     *
     * <p>序号、候选总数、等级、已就位件数、配方总件数都由服务端算好（后两个是精确值，
     * 不受条目截断影响），客户端只负责显示。</p>
     *
     * @return 摘要；没有预览时为 {@link StructurePreviewMessage.Header#EMPTY}
     */
    public static StructurePreviewMessage.Header header() {
        return header;
    }
}
