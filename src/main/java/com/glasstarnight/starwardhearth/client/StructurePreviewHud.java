package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.network.StructurePreviewMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端「星引建造预览」的材料 HUD（HUD 层，非三渲染）。
 *
 * <p><b>它和线框分工</b>：线框回答「还差哪些位置」，这里回答「还差多少、该带什么」。
 * 标签件（默认祭坛的 {@code forge:stone} 有四十多个成员、预览只采样 8 个候选且每秒
 * 轮换一种）光看线框记不住总量，这是线框本身就表达不了的信息。</p>
 *
 * <p><b>站立 = 结论，蹲下 = 明细</b>：默认只画两行头部 + 一条进度条（建造预览 3/5 /
 * 1 级星引 · 还差 8 格），<b>蹲下</b>才展开材料清单。这是星核悬停框早就定下的交互语言
 * （站立看净结果、蹲下看逐条明细），好处是材料再多、面板也不会变成一长条糊住屏幕——
 * 玩家要采购时蹲一下就有了。</p>
 *
 * <p><b>清单按「要几个」降序</b>：量最大的先看到；超过 6 种时折叠成
 * 「…还有 N 种（M 格）」，把剩余总量也交代清楚。面板宽度上限与超宽行截断在
 * {@link StructurePreviewHudRender}，标签名 {@code #minecraft:…} 可能很长，不能撑破面板。</p>
 *
 * <p><b>标签件写标签，不写死方块</b>：服务端把配方原本的标签 ID 随包下发，这一行就显示
 * 「任意 #forge:stone ×4」。标签有翻译键（{@code tag.block.<命名空间>.<路径>}，
 * 数据包 / 资源包作者可以自己加）时用翻译名，没有就原样显示 ID。</p>
 *
 * <p><b>数字是精确的</b>：序号 / 等级 / 已就位件数 / 配方总件数都由服务端算好随包下发
 * （{@link StructurePreviewMessage.Header}），进度条与「还差 N 格」不再受 128 条条目
 * 截断影响。计划删除的只是「背包里有多少」——那既不准（手上另一种同类方块也合法）
 * 也不是线框该管的事。</p>
 *
 * <p><b>纯客户端渲染</b>：数据只来自 {@link ClientStructurePreview}，不做任何判定。</p>
 *
 * <p><b>职责边界</b>：HUD 只做触碰条件、缓存与面板数据聚合；绘制调度（几何 / 颜色 / 进度条 /
 * 截断提示）拆在 {@link StructurePreviewHudRender}，由薄绘制接口 + 记录型断言覆盖。</p>
 *
 * <p><b>为什么放右侧垂直居中</b>：左上 / 右上常被小地图之类常驻 HUD 占着，这里是屏幕
 * 右缘到准星之间的一块空带。与星核悬停框（也在准星右侧垂直居中）撞位时悬停框优先——
 * 那是玩家主动对准星核才出现的东西，材料 HUD 让一帧。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StructurePreviewHud {

    /** 面板重算间隔（tick）。 */
    private static final long REFRESH_TICKS = 5L;

    /** 缓存的面板（按「预览内容版本 + 5 tick 档 + 语言」失效）。 */
    private static StructurePreviewHudRender.Panel cachedPanel;

    /** 缓存对应的预览内容版本。 */
    private static int cachedRevision = -1;

    /** 缓存对应的刷新档位。 */
    private static long cachedBucket = Long.MIN_VALUE;

    /** 缓存对应的语言。 */
    private static String cachedLanguage = "";

    /** 标题行图标（懒加载：HUD 首帧时物品注册已经完成，这里只是不重复 new）。 */
    private static ItemStack titleIcon;

    /** 工具类，禁止实例化。 */
    private StructurePreviewHud() {
    }

    /**
     * HUD 绘制：预览会话开着时在屏幕右侧画面板。
     *
     * <p>与其它 HUD 保持一致的静默条件：没有玩家 / 打开界面 / F1 隐藏 / F3 调试屏 / 观星中
     * 都不画（观星时准星指向天空，预览本来就该让位）。星核悬停框正在画时也让位一帧，
     * 免得两个框在准星右侧叠成一团。</p>
     *
     * @param event HUD 渲染事件（Post 阶段，画在原版 HUD 之上）
     */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!Config.previewHudEnabled) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.screen != null) {
            return;
        }
        if (minecraft.options.hideGui || minecraft.options.renderDebug) {
            return;
        }
        if (StargazingClient.isActive()) {
            return;
        }
        if (StarCoreHoverHud.isDrawing()) {
            return;
        }
        // 用 isActive() 而不是 isValid()：滚到一份已完成的配方时线框是空的，但会话还开着
        // （滚轮仍能翻），面板要留着告诉玩家「这一份搭好了」。
        if (!ClientStructurePreview.isActive()) {
            return;
        }
        // 蹲下 = 展开材料明细；站立只看结论（材料再多也不会把面板撑成一长条）。
        // 配置里可以改成「站立也展开」。
        boolean expanded = Config.previewHudDetailDefault || minecraft.player.isShiftKeyDown();
        draw(minecraft, event.getGuiGraphics(), cachedPanel(minecraft), expanded);
    }

    /**
     * 取要画的面板（带缓存）。
     *
     * <p>聚合格子只在收到新预览时才会变，用 {@link ClientStructurePreview#revision()} 判断；
     * 背包对账已经删了，所以这里不需要按 tick 重算——只是留一档节流以防将来加回动态内容。
     * 游戏暂停时 {@code gameTime} 不动，正好也不需要重算。</p>
     *
     * @param minecraft 客户端实例
     * @return 面板
     */
    private static StructurePreviewHudRender.Panel cachedPanel(Minecraft minecraft) {
        long bucket = minecraft.level == null ? 0L : minecraft.level.getGameTime() / REFRESH_TICKS;
        String language = minecraft.getLanguageManager().getSelected();
        int revision = ClientStructurePreview.revision();
        if (cachedPanel != null && cachedRevision == revision && cachedBucket == bucket
                && language.equals(cachedLanguage)) {
            return cachedPanel;
        }
        StructurePreviewHudRender.Panel built = buildPanel();
        cachedPanel = built;
        cachedRevision = revision;
        cachedBucket = bucket;
        cachedLanguage = language;
        return built;
    }

    /**
     * 把预览缓存聚合成「材料清单」。
     *
     * <p><b>分组键是配方原本的判据</b>：有标签就按标签分组（显示「任意 #…」），没有标签才
     * 按候选集合分组。绝不能只按候选首项分组——那会把四个台阶格算成四种不同的台阶，
     * 也把「任意」写死成一个具体方块。</p>
     *
     * @param minecraft 客户端实例（用来判断哪些格已经被摆上）
     * @return 面板
     */
    private static StructurePreviewHudRender.Panel buildPanel() {
        StructurePreviewMessage.Header header = ClientStructurePreview.header();
        int received = ClientStructurePreview.receivedEntries();
        List<ClientStructurePreview.PreviewEntry> entries = ClientStructurePreview.entries();
        // 「认不出」= 服务端确实下发了条目，但客户端一个候选方块都还原不出来（accept 里整格被跳过）。
        // **不能**用「没有可显示的行」来判断——所有缺失格都被别的方块挡住 / 摆满时也没有行，
        // 那是「还差着但看不见」，不是「认不出」。
        boolean unresolved = entries.isEmpty() && received > 0;
        // 缺多少格只用服务端的精确值；客户端不做本地加减——摆的方块是否满足配方判据
        // 只有服务端知道，本地按「非空气」猜会把「放错方块」当成「已摆好」
        int missing = header.parts() > 0
                ? Math.max(0, header.parts() - header.matched())
                : entries.size();
        if (entries.isEmpty()) {
            return new StructurePreviewHudRender.Panel(List.of(), 0, 0, received, missing,
                    header.truncated(), unresolved, header);
        }
        Map<GroupKey, Integer> cellCounts = new LinkedHashMap<>();
        Map<GroupKey, Block> primaryOf = new HashMap<>();
        for (ClientStructurePreview.PreviewEntry entry : entries) {
            List<Block> blocks = new ArrayList<>(entry.states().size());
            for (BlockState state : entry.states()) {
                blocks.add(state.getBlock());
            }
            if (blocks.isEmpty()) {
                continue;
            }
            GroupKey key;
            if (entry.tag() != null) {
                // 标签件：候选集合是采样出来的，不参与分组，组内只看标签
                key = new GroupKey(entry.tag(), List.of());
            } else {
                List<Block> sorted = new ArrayList<>(blocks);
                sorted.sort(Comparator.comparing(StructurePreviewHud::blockId));
                key = new GroupKey(null, List.copyOf(sorted));
            }
            cellCounts.merge(key, 1, Integer::sum);
            primaryOf.putIfAbsent(key, blocks.get(0));
        }

        // 按「要几个」降序：量最大的先看；超过配置行数的折叠掉
        List<Map.Entry<GroupKey, Integer>> ordered = new ArrayList<>(cellCounts.entrySet());
        ordered.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        int maxRows = Math.max(2, Math.min(16, Config.previewHudMaxRows));

        List<StructurePreviewHudRender.MaterialRow> rows = new ArrayList<>(Math.min(ordered.size(), maxRows));
        int hidden = 0;
        int hiddenCells = 0;
        for (Map.Entry<GroupKey, Integer> entry : ordered) {
            int count = entry.getValue();
            GroupKey group = entry.getKey();
            Block primary = primaryOf.get(group);
            if (rows.size() >= maxRows || primary == null) {
                // 折叠掉的分组只计数，不再生成行
                hidden++;
                hiddenCells += count;
                continue;
            }
            rows.add(new StructurePreviewHudRender.MaterialRow(iconOf(primary), labelOf(group, primary, count), count));
        }
        return new StructurePreviewHudRender.Panel(List.copyOf(rows), hidden, hiddenCells, received, missing,
                header.truncated(), unresolved, header);
    }

    /**
     * 生成一行的标签。
     *
     * <p>标签件写「任意 X ×N」，方块件写「方块名 ×N」，多候选补「等 N 种」。</p>
     *
     * @param group   分组（标签或候选集合）
     * @param primary 代表方块（该组首项，用作图标）
     * @param count   该组还差几格
     * @return 行标签
     */
    private static Component labelOf(GroupKey group, Block primary, int count) {
        if (group.tag() != null) {
            return Component.translatable("hud.starwardhearth.preview.tag", tagName(group.tag()), count);
        }
        if (group.blocks().size() <= 1) {
            return Component.translatable("hud.starwardhearth.preview.row", primary.getName(), count);
        }
        return Component.translatable("hud.starwardhearth.preview.row_variants",
                primary.getName(), group.blocks().size(), count);
    }

    /**
     * 取标签的显示名。
     *
     * <p>优先查 {@code tag.block.<命名空间>.<路径>} 的翻译（数据包 / 资源包作者可以补），
     * 没有翻译就用 {@code #命名空间:路径} 原样显示——宁可露出技术名，也不假装它是一个方块。</p>
     *
     * @param tag 标签 ID
     * @return 显示名
     */
    private static Component tagName(ResourceLocation tag) {
        String key = "tag.block." + tag.getNamespace() + "." + tag.getPath();
        Component translated = Component.translatable(key);
        // 没有翻译时 getString() 返回键本身，这是原版 TranslatableContents 的兜底行为
        if (!translated.getString().equals(key)) {
            return translated;
        }
        return Component.literal("#" + tag);
    }

    /**
     * 取方块对应的物品图标；没有对应物品的方块（火、耕地之类）返回空栈，绘制时跳过图标。
     *
     * @param block 方块
     * @return 物品栈（可能为空）
     */
    @Nullable
    private static ItemStack iconOf(Block block) {
        return block.asItem() == Items.AIR ? null : new ItemStack(block.asItem());
    }

    /**
     * 取方块注册 ID 的字符串形式（分组排序用）。
     *
     * @param block 方块
     * @return 注册 ID；未注册时为空串
     */
    private static String blockId(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        return id == null ? "" : id.toString();
    }

    /**
     * 把面板画成原版 tooltip 风格的小方框（屏幕右侧垂直居中）。
     *
     * @param minecraft 客户端实例
     * @param graphics  绘制上下文
     * @param panel     面板数据
     * @param expanded  是否展开材料明细（玩家蹲下）
     */
    private static void draw(Minecraft minecraft, GuiGraphics graphics,
                             StructurePreviewHudRender.Panel panel, boolean expanded) {
        StructurePreviewHudRender.Surface surface = StructurePreviewHudRender.ofGui(graphics, minecraft.font,
                StructurePreviewHud::titleIcon);
        StructurePreviewHudRender.draw(surface, panel, graphics.guiWidth(), graphics.guiHeight(), expanded);
    }

    /**
     * 取标题行的星核图标（懒加载后复用）。
     *
     * @return 图标
     */
    private static ItemStack titleIcon() {
        if (titleIcon == null) {
            titleIcon = new ItemStack(ModItems.STAR_CORE_ITEM.get());
        }
        return titleIcon;
    }

    /**
     * 材料行 / 分组的键。
     *
     * <p>标签件用 {@code tag} 分组（{@code blocks} 留空，不参与比较）；方块件用排好序的
     * 候选集合分组。同一个 record 兼两种键，省一套 Map 泛型。</p>
     *
     * @param tag    配方按标签匹配时的标签（方块件为 {@code null}）
     * @param blocks 候选集合（标签件为空列表）
     */
    private record GroupKey(@Nullable ResourceLocation tag, List<Block> blocks) {
    }

}
