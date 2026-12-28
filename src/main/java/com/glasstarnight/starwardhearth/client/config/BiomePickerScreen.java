package com.glasstarnight.starwardhearth.client.config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 群系选择器（流星细化配置子屏的「选群系…」按钮打开）。
 *
 * <p>数据完全来自客户端已同步的注册表（{@code RegistryAccess} 里的 {@code Registries.BIOME}），
 * 不经过服务器、不加载任何区块：把全部群系 ID 摊成一个可翻页的按钮列表，顶部一个搜索框
 * 做即时前缀 / 子串过滤；点任意一条就通过 {@code onPick} 回调把 ID 交回父界面并返回。</p>
 *
 * <p>右上角的「当前群系」按钮直接取玩家脚下所在群系的 ID——想“让这片地方会掉流星”时
 * 连搜索都不用，站好点一下即可（这是原计划里“插入当前群系”的快捷入口）。</p>
 *
 * <p>搜索框的过滤不重建控件：列表按钮在 {@code init} 里固定创建 {@code VISIBLE_ROWS} 个，
 * 过滤 / 翻页只更新它们的文本与可见性，这样输入过程中焦点不会被重建打断。</p>
 */
public class BiomePickerScreen extends Screen {

    /** 行高：按钮高 + 间距。 */
    private static final int ROW_HEIGHT = 22;

    /** 按钮高度。 */
    private static final int BUTTON_HEIGHT = 20;

    /** 一页显示的群系数。 */
    private static final int VISIBLE_ROWS = 6;

    /** “当前群系”按钮宽度。 */
    private static final int CURRENT_WIDTH = 76;

    /** 翻页按钮宽度。 */
    private static final int PAGING_WIDTH = 20;

    /** 标题颜色（原版白）。 */
    private static final int TITLE_COLOR = 0xFFFFFF;

    /** 说明文字颜色（原版灰）。 */
    private static final int LABEL_COLOR = 0xA0A0A0;

    /** 打开本界面的父界面（选中 / 返回后回到那里）。 */
    private final Screen parent;

    /** 选中一个群系后的回调：父界面用它把 ID 追加到目标行。 */
    private final Consumer<ResourceLocation> onPick;

    /** 全部群系 ID（按字符串排序，保证列表稳定）。 */
    private final List<ResourceLocation> allBiomes;

    /** 当前搜索过滤后的结果。 */
    private List<ResourceLocation> filtered;

    /** 每页的群系按钮（数量固定，过滤 / 翻页只改文本与可见性）。 */
    private final List<Button> biomeButtons = new ArrayList<>();

    /** 搜索框。 */
    private EditBox search;

    /** 搜索框当前文本（rebuild 时用来恢复）。 */
    private String searchValue = "";

    /** 当前页（从 0 开始）。 */
    private int page = 0;

    /** 上一页 / 下一页按钮。 */
    private Button prevButton;
    private Button nextButton;

    /**
     * 构造群系选择器。
     *
     * @param parent 打开本界面的父界面
     * @param onPick 选中群系后的回调（非空）
     */
    public BiomePickerScreen(Screen parent, Consumer<ResourceLocation> onPick) {
        super(Component.translatable("screen.starwardhearth.meteor.biomes.title"));
        this.parent = parent;
        this.onPick = onPick;
        this.allBiomes = collectBiomes();
        this.filtered = this.allBiomes;
    }

    /*
     * ======================== 布局计算 ========================
     */

    /** 面板宽度：留边距，超大屏上不超过 360。 */
    private int panelWidth() {
        return Math.min(this.width - 40, 360);
    }

    /** 面板左边界。 */
    private int panelLeft() {
        return (this.width - this.panelWidth()) / 2;
    }

    /** 面板右边界。 */
    private int panelRight() {
        return this.panelLeft() + this.panelWidth();
    }

    /** 面板顶部：小窗口贴顶，大窗口居中偏上。 */
    private int panelTop() {
        return Math.max(16, this.height / 2 - 100);
    }

    /** 搜索框的 y。 */
    private int searchY() {
        return this.panelTop() + 16;
    }

    /** 列表首行的 y。 */
    private int listTop() {
        return this.searchY() + 26;
    }

    /** 列表结束后的 y。 */
    private int listBottom() {
        return this.listTop() + VISIBLE_ROWS * ROW_HEIGHT;
    }

    /** 翻页行 / 页码的 y。 */
    private int pagingY() {
        return this.listBottom() + 4;
    }

    /**
     * 收集全部群系 ID：用当前世界（客户端已同步）的 {@code Registries.BIOME} 动态注册表。
     *
     * <p>选择器只在世界内打开（主菜单不显示入口），所以 {@code level} 一定可用；
     * 万一拿不到注册表就返回空列表，界面显示“没有匹配的群系”，不崩。</p>
     *
     * @return 按字符串排序的群系 ID 列表
     */
    private static List<ResourceLocation> collectBiomes() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return List.of();
        }
        RegistryAccess access = minecraft.level.registryAccess();
        Optional<Registry<Biome>> registry = access.registry(Registries.BIOME);
        return registry.map(BiomePickerScreen::collectIds).orElse(List.of());
    }

    /**
     * 把一个群系注册表里的全部 ID 排序并复制成列表。
     *
     * <p>按“值 → {@code getKey}”收集，不依赖 {@code Registry#keySet()} 在当前映射下
     * 返回的是 ID 还是 {@code ResourceKey}。</p>
     *
     * @param registry 群系注册表
     * @return 排序后的群系 ID 列表
     */
    private static List<ResourceLocation> collectIds(Registry<Biome> registry) {
        List<ResourceLocation> result = new ArrayList<>();
        for (Biome biome : registry) {
            ResourceLocation id = registry.getKey(biome);
            if (id != null) {
                result.add(id);
            }
        }
        result.sort(Comparator.comparing(ResourceLocation::toString));
        return result;
    }

    /**
     * 构建控件：搜索框、当前群系按钮、列表按钮、翻页按钮。
     */
    @Override
    protected void init() {
        int width = this.panelWidth();
        int left = this.panelLeft();

        this.search = new EditBox(this.font, left, this.searchY(), width - CURRENT_WIDTH - 6, BUTTON_HEIGHT,
                Component.translatable("screen.starwardhearth.meteor.biomes.search"));
        this.search.setMaxLength(64);
        this.search.setValue(this.searchValue);
        this.search.setResponder(this::onSearchChanged);
        this.addRenderableWidget(this.search);
        // 打开 / 窗口缩放后默认聚焦搜索框，玩家可以直接打字过滤
        this.setFocused(this.search);
        this.search.setCursorPosition(this.searchValue.length());

        // 右上角：插入玩家当前所在群系（不需要搜索）
        Button currentButton = Button.builder(Component.translatable("screen.starwardhearth.meteor.biomes.current"),
                        button -> {
                            ResourceLocation current = this.currentBiome();
                            if (current != null) {
                                this.pick(current);
                            }
                        })
                .bounds(this.panelRight() - CURRENT_WIDTH, this.searchY(), CURRENT_WIDTH, BUTTON_HEIGHT)
                .build();
        // 世界内才有“当前群系”可插；万一没有玩家就禁用
        currentButton.active = Minecraft.getInstance().player != null;
        this.addRenderableWidget(currentButton);

        // 列表：固定创建 VISIBLE_ROWS 个按钮，过滤 / 翻页只改文本与可见性
        this.biomeButtons.clear();
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            final int row = i;
            Button button = Button.builder(Component.empty(), b -> this.pickRow(row))
                    .bounds(left, this.listTop() + i * ROW_HEIGHT, width, BUTTON_HEIGHT)
                    .build();
            this.addRenderableWidget(button);
            this.biomeButtons.add(button);
        }

        // 翻页按钮（页码画在中间）
        int center = this.width / 2;
        this.prevButton = Button.builder(Component.literal("<"), b -> this.changePage(-1))
                .bounds(center - 56, this.pagingY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.prevButton);
        this.nextButton = Button.builder(Component.literal(">"), b -> this.changePage(1))
                .bounds(center + 36, this.pagingY(), PAGING_WIDTH, BUTTON_HEIGHT).build();
        this.addRenderableWidget(this.nextButton);

        this.updateList();
    }

    /**
     * 搜索框内容变化：更新过滤结果并重置到第一页（不重建控件，焦点不丢）。
     *
     * @param value 新文本
     */
    private void onSearchChanged(String value) {
        this.searchValue = value;
        this.page = 0;
        String query = value.trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            this.filtered = this.allBiomes;
        } else {
            this.filtered = this.allBiomes.stream()
                    .filter(id -> this.matchesBiome(id, query))
                    .toList();
        }
        this.updateList();
    }

    /**
     * 判断群系 ID 是否包含搜索词（大小写不敏感）。
     *
     * <p>刻意抽成命名方法而不是留在 lambda 里：通用拼音搜索（JECh）按「方法签名」重写
     * {@code String.contains}，lambda 会编译成名字不稳定的合成方法，兼容声明容易对不上。
     * 这里固定成 {@code matchesBiome(ResourceLocation, String)}，JECh 的
     * {@code META-INF/jecharacters.json} 声明直接指向它。</p>
     *
     * @param id    群系 ID
     * @param query 已转小写的搜索词
     * @return 命中返回 {@code true}
     */
    private boolean matchesBiome(ResourceLocation id, String query) {
        return id.toString().toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * 按当前页刷新列表按钮的文本与可见性，并更新翻页按钮的可用状态。
     */
    private void updateList() {
        int start = this.page * VISIBLE_ROWS;
        for (int i = 0; i < this.biomeButtons.size(); i++) {
            int index = start + i;
            Button button = this.biomeButtons.get(i);
            boolean visible = index < this.filtered.size();
            button.visible = visible;
            if (visible) {
                button.setMessage(Component.literal(this.filtered.get(index).toString()));
            }
        }
        if (this.prevButton != null) {
            this.prevButton.active = this.page > 0;
        }
        if (this.nextButton != null) {
            this.nextButton.active = this.page < this.totalPages() - 1;
        }
    }

    /** 总页数（至少 1）。 */
    private int totalPages() {
        return Math.max(1, (this.filtered.size() + VISIBLE_ROWS - 1) / VISIBLE_ROWS);
    }

    /**
     * 翻页：越界自动夹取。
     *
     * @param delta -1 上一页 / +1 下一页
     */
    private void changePage(int delta) {
        int before = this.page;
        this.page = Math.max(0, Math.min(this.page + delta, this.totalPages() - 1));
        if (this.page != before) {
            this.updateList();
        }
    }

    /**
     * 点击当前页的第 {@code row} 个按钮：换算成过滤结果里的索引并选中。
     *
     * @param row 当前页内的行号（0 起）
     */
    private void pickRow(int row) {
        int index = this.page * VISIBLE_ROWS + row;
        if (index >= 0 && index < this.filtered.size()) {
            this.pick(this.filtered.get(index));
        }
    }

    /**
     * 选中一个群系：交给父界面追加，然后返回父界面。
     *
     * @param biome 群系 ID
     */
    private void pick(ResourceLocation biome) {
        this.onPick.accept(biome);
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 取玩家脚下所在群系的 ID（“当前群系”按钮用）。
     *
     * @return 群系 ID；玩家 / 世界不可用时返回 {@code null}
     */
    @Nullable
    private ResourceLocation currentBiome() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return null;
        }
        return minecraft.player.level().getBiome(minecraft.player.blockPosition())
                .unwrapKey().map(key -> key.location()).orElse(null);
    }

    /**
     * 返回父界面。
     */
    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }

    /**
     * 滚轮翻页：总页数大于 1 时滚动列表。
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (this.totalPages() > 1) {
            int before = this.page;
            this.page = Math.max(0, Math.min(this.page + (delta > 0 ? -1 : 1), this.totalPages() - 1));
            if (this.page != before) {
                this.updateList();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /**
     * 绘制：标题、空结果提示、页码与操作提示（搜索框 / 列表按钮由控件自己画）。
     */
    @Override
    public void render(@Nonnull GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.panelTop(), TITLE_COLOR);

        if (this.filtered.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.starwardhearth.meteor.biomes.empty"),
                    this.width / 2, this.listTop() + 40, LABEL_COLOR);
        }

        Component pageText = Component.translatable("screen.starwardhearth.meteor.biomes.page",
                this.page + 1, this.totalPages());
        graphics.drawCenteredString(this.font, pageText, this.width / 2, this.pagingY() + 6, LABEL_COLOR);

        graphics.drawCenteredString(this.font,
                Component.translatable("screen.starwardhearth.meteor.biomes.hint"),
                this.width / 2, this.pagingY() + 24, LABEL_COLOR);
    }
}
