package com.glasstarnight.starwardhearth.client.book;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.client.ClientGuideRules;
import com.glasstarnight.starwardhearth.guide.GuideBookContent;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;

/**
 * 手记正文的渲染器：**占位替换 + 7 种块的排版**。
 *
 * <p>界面只负责布局与滚动，块怎么画全在这里。测量（{@link #measure}）与绘制
 * （{@link #draw}）走同一套行数计算，因此滚动位置与最终画面永远对得上。</p>
 *
 * <p><b>数值来源三级</b>（GuideBookDesign 第 5 章）：</p>
 * <ul>
 *     <li>A 级：客户端自己的 {@link Config}（预览轮换、星视域等纯视觉项）；</li>
 *     <li>A′ 级：{@link ClientGuideRules} 的规则快照（掉落率、半径、时长等服务器权威值）；</li>
 *     <li>B 级：{@code items} 块的 {@code recipe} 字段——读客户端配方表现算，读不到就显示"详见合成表"。</li>
 * </ul>
 *
 * <p>未识别的占位渲染为空串并打一条 {@code warn}（同一个拼写错误只报一次，不刷屏）——
 * 这样写错 {@code {duatMin}} 时书里会缺一块数字，日志里能立刻找到是谁写错了。</p>
 */
public final class GuideBookRenderer {

    /** 日志记录器。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 正文行高（原版字体标准行高）。 */
    public static final int LINE_HEIGHT = 9;

    /** 块与块之间的间距（GuideBookDesign 2.3：行高 9、段间距 4）。 */
    public static final int BLOCK_GAP = 4;

    /** 已经警告过的未知占位键（避免每帧刷日志）。 */
    private static final Set<String> WARNED_PLACEHOLDERS = new HashSet<>();

    /** 正文颜色（深棕近黑，配书页米黄底）。 */
    public static final int TEXT_COLOR = 0xFF3A2A16;

    /** 小标题颜色（暗金棕）。 */
    public static final int TITLE_COLOR = 0xFF6B4A1E;

    /** 参数标签列颜色（中棕）。 */
    public static final int LABEL_COLOR = 0xFF8A6E48;

    /** 提示框文字颜色（深金棕）。 */
    private static final int NOTE_TEXT_COLOR = 0xFF5A4318;

    /** 警告框文字颜色（深红）。 */
    private static final int WARN_TEXT_COLOR = 0xFF7A2A2A;

    /** 提示框金色边框 / 底色（底色带 alpha，叠在书页上）。 */
    private static final int NOTE_BORDER = 0xFFB8862F;
    private static final int NOTE_BACKGROUND = 0x33C8A24A;

    /** 警告框红色边框 / 底色。 */
    private static final int WARN_BORDER = 0xFFA04040;
    private static final int WARN_BACKGROUND = 0x33C05050;

    /** 提示框内边距（左右 / 上下）。 */
    private static final int BOX_PADDING_X = 7;
    private static final int BOX_PADDING_Y = 6;

    /** 工具类，禁止实例化。 */
    private GuideBookRenderer() {
    }

    /**
     * 替换正文里的全部占位符。
     *
     * <p>占位语法、替换与未知键兜底在 {@link GuideBookPlaceholders#replace}（纯逻辑，
     * {@code GuideBookPlaceholderCheck} 覆盖）；这里只提供取值与「每个未知键只 warn 一次」
     * 的去重日志。取值仍读 {@link ClientGuideRules} 快照与本机 {@link Config}。</p>
     *
     * @param text 原始文字（含 {@code {dustMin}} 这类占位）
     * @return 替换后的文字
     */
    public static String replacePlaceholders(String text) {
        return GuideBookPlaceholders.replace(text, GuideBookRenderer::placeholderValue, key -> {
            if (WARNED_PLACEHOLDERS.add(key)) {
                LOGGER.warn("[StarwardHearth] 手记里出现未知占位符 {{{}}}，已按空串渲染", key);
            }
        });
    }

    /**
     * 取一个占位符的显示值。
     *
     * @param key 占位键（不含花括号）
     * @return 显示值；未知键返回 {@code null}
     */
    private static String placeholderValue(String key) {
        return switch (key) {
            // ---- 流星产物 ----
            case "dustMin", "clusterDustMin" -> Integer.toString(ClientGuideRules.clusterDustMin());
            case "dustMax", "clusterDustMax" -> Integer.toString(ClientGuideRules.clusterDustMax());
            case "clusterChance" -> GuideBookPlaceholders.number(ClientGuideRules.clusterChance());
            case "keyFromClusterChance" -> GuideBookPlaceholders.number(ClientGuideRules.keyFromClusterChance());
            case "keyFromImpactChance" -> GuideBookPlaceholders.number(ClientGuideRules.keyFromImpactChance());
            case "meteorEnabled" -> enabled(ClientGuideRules.meteorEnabled());
            case "windowStart" -> GuideBookPlaceholders.clock(ClientGuideRules.windowStartTicks());
            case "windowEnd" -> GuideBookPlaceholders.clock(ClientGuideRules.windowEndTicks());
            case "cooldown" -> Integer.toString(ClientGuideRules.cooldownSeconds());
            // ---- 传送与观星 ----
            case "holdSeconds" -> GuideBookPlaceholders.number(ClientGuideRules.holdSeconds());
            case "maxElevationDeg" -> GuideBookPlaceholders.number(Config.starfieldMaxElevationDeg);
            case "starfieldLayers" -> Integer.toString(Config.starfieldLayers);
            case "dissonanceEnabled" -> enabled(ClientGuideRules.dissonanceEnabled());
            case "gravitySeconds" -> Integer.toString(ClientGuideRules.gravitySeconds());
            case "healthCostPercent" -> GuideBookPlaceholders.number(ClientGuideRules.healthCostPercent());
            case "weaknessSeconds" -> Integer.toString(ClientGuideRules.weaknessSeconds());
            // ---- 建造预览（纯客户端视觉项）----
            case "ghostCycleSeconds" -> GuideBookPlaceholders.number(Config.previewGhostCycleSeconds);
            // ---- 占星仪 ----
            case "searchEnabled" -> enabled(ClientGuideRules.searchEnabled());
            case "astrolabeRange" -> Integer.toString(ClientGuideRules.astrolabeRange());
            case "r1", "radius1" -> Integer.toString(ClientGuideRules.radius1());
            case "r2", "radius2" -> Integer.toString(ClientGuideRules.radius2());
            case "r3", "radius3" -> Integer.toString(ClientGuideRules.radius3());
            case "biomeSamplingInterval" -> Integer.toString(ClientGuideRules.biomeSamplingInterval());
            case "sharedDiscoveries" -> shared(ClientGuideRules.sharedDiscoveries());
            // ---- 引路星 ----
            case "guidingEnabled" -> enabled(ClientGuideRules.guidingEnabled());
            case "skyHeight" -> Integer.toString(ClientGuideRules.skyHeight());
            case "horizontalSpread" -> Integer.toString(ClientGuideRules.horizontalSpread());
            case "glideFallSpeed" -> GuideBookPlaceholders.number(ClientGuideRules.glideFallSpeed());
            case "glideSeconds" -> Integer.toString(ClientGuideRules.glideSeconds());
            // ---- 星引领域（服务端规则项，走快照）----
            case "domainEnabled" -> enabled(ClientGuideRules.domainEnabled());
            case "domainMinLevel" -> Integer.toString(ClientGuideRules.domainMinLevel());
            case "domainRadius2" -> Integer.toString(ClientGuideRules.domainRadius2());
            case "domainRadius3" -> Integer.toString(ClientGuideRules.domainRadius3());
            case "domainVerticalRadius" -> Integer.toString(ClientGuideRules.domainVerticalRadius());
            case "domainFallDamage" -> enabled(ClientGuideRules.domainFallDamage());
            case "domainSpawn" -> enabled(ClientGuideRules.domainSpawn());
            case "domainExplosion" -> enabled(ClientGuideRules.domainExplosion());
            // 边界星尘提示是纯客户端视觉项，读本机配置即可
            case "domainHintEnabled" -> enabled(Config.domainHintEnabled);
            // ---- 风味星核（服务端规则项，走快照）----
            case "flavorEnabled" -> enabled(ClientGuideRules.flavorEnabled());
            case "flavorMaxKinds" -> ClientGuideRules.flavorMaxKinds() <= 0
                    // 0 = 无上限：印成"无上限"比印成"0 种"清楚得多
                    ? Component.translatable("book.starwardhearth.ui.unlimited").getString()
                    : Integer.toString(ClientGuideRules.flavorMaxKinds());
            case "flavorOwnerOnly" -> enabled(ClientGuideRules.flavorOwnerOnly());
            // 星核悬停框是纯客户端视觉项，读本机配置即可
            case "flavorHudEnabled" -> enabled(Config.flavorHudEnabled);
            default -> null;
        };
    }

    /**
     * 把布尔占位渲染成"开启 / 关闭"。
     *
     * @param value 布尔值
     * @return 本地化文字
     */
    private static String enabled(boolean value) {
        return Component.translatable(value
                ? "book.starwardhearth.ui.enabled"
                : "book.starwardhearth.ui.disabled").getString();
    }

    /**
     * 把"是否全服共享"渲染成可读短语。
     *
     * @param shared 是否共享
     * @return 本地化文字
     */
    private static String shared(boolean shared) {
        return Component.translatable(shared
                ? "book.starwardhearth.ui.shared"
                : "book.starwardhearth.ui.per_player").getString();
    }

    /**
     * 测量一个块占用的高度（含块后间距）。
     *
     * @param font  字体
     * @param block 内容块
     * @param width 可用宽度
     * @return 高度（像素）
     */
    public static int measure(Font font, GuideBookContent.Block block, int width) {
        int height = switch (block.type()) {
            case "text" -> splitLines(font, replacePlaceholders(block.text()), width).size() * LINE_HEIGHT;
            case "title" -> splitLines(font, replacePlaceholders(block.text()), width).size() * LINE_HEIGHT + 2;
            case "note", "warn" -> splitLines(font,
                    replacePlaceholders(block.text()), width - BOX_PADDING_X * 2).size() * LINE_HEIGHT
                    + BOX_PADDING_Y * 2;
            case "items" -> measureItems(font, block, width);
            case "kv" -> block.rows().size() * GuideBookBlocks.KV_ROW_HEIGHT;
            case "steps" -> measureSteps(font, block, width);
            default -> 0;
        };
        return height + BLOCK_GAP;
    }

    /**
     * 绘制一个块。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param block    内容块
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     * @return 实际使用的高度（含块后间距，与 {@link #measure} 一致）
     */
    public static int draw(GuiGraphics graphics, Font font, GuideBookContent.Block block,
                           int x, int y, int width) {
        switch (block.type()) {
            case "text" -> {
                int lineY = y;
                for (FormattedCharSequence line : splitLines(font, replacePlaceholders(block.text()), width)) {
                    graphics.drawString(font, line, x, lineY, TEXT_COLOR, false);
                    lineY += LINE_HEIGHT;
                }
            }
            case "title" -> {
                int lineY = y;
                for (FormattedCharSequence line : splitLines(font, replacePlaceholders(block.text()), width)) {
                    graphics.drawString(font, line, x, lineY, TITLE_COLOR, false);
                    lineY += LINE_HEIGHT;
                }
                // 小标题下方留一点空隙，和正文拉开层次（浅棕细线，压在书页上不抢眼）
                graphics.fill(x, lineY + 1, x + width, lineY + 2, 0x40B8862F);
            }
            case "note" -> drawBox(graphics, font, block.text(), x, y, width,
                    NOTE_BORDER, NOTE_BACKGROUND, NOTE_TEXT_COLOR);
            case "warn" -> drawBox(graphics, font, block.text(), x, y, width,
                    WARN_BORDER, WARN_BACKGROUND, WARN_TEXT_COLOR);
            case "items" -> drawItems(graphics, font, block, x, y, width);
            case "kv" -> drawRows(graphics, font, block, x, y, width);
            case "steps" -> drawSteps(graphics, font, block, x, y, width);
            default -> {
                // 未知类型在加载期已被拦掉；这里兜底成空块，测量与绘制保持一致
            }
        }
        return measure(font, block, width);
    }

    /**
     * 画提示框 / 警告框（金色或红色左边框 + 淡色底）。
     *
     * @param graphics   绘制入口
     * @param font       字体
     * @param text       正文
     * @param x          左边界
     * @param y          上边界
     * @param width      可用宽度
     * @param border     边框颜色
     * @param background 底色
     * @param textColor  文字颜色
     */
    private static void drawBox(GuiGraphics graphics, Font font, String text, int x, int y,
                                int width, int border, int background, int textColor) {
        List<FormattedCharSequence> lines = splitLines(font, replacePlaceholders(text),
                width - BOX_PADDING_X * 2);
        int height = lines.size() * LINE_HEIGHT + BOX_PADDING_Y * 2;
        graphics.fill(x, y, x + width, y + height, background);
        // 左侧 2px 强调竖线：不画整圈边框，避免长文被框住显得闷
        graphics.fill(x, y, x + 2, y + height, border);
        int lineY = y + BOX_PADDING_Y;
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, line, x + BOX_PADDING_X, lineY, textColor, false);
            lineY += LINE_HEIGHT;
        }
    }

    /**
     * 测量物品块的高度（图标行 + 可选名称行 + 可选配方行）。
     *
     * @param font  字体
     * @param block 块
     * @param width 可用宽度
     * @return 高度
     */
    private static int measureItems(Font font, GuideBookContent.Block block, int width) {
        if (!block.recipe().isEmpty()) {
            List<RecipeMaterial> materials = resolveRecipe(block.recipe());
            if (materials.isEmpty()) {
                return LINE_HEIGHT;
            }
            return GuideBookBlocks.recipeHeight(materials.size(), width);
        }
        if (block.items().isEmpty()) {
            return 0;
        }
        return GuideBookBlocks.itemsHeight(block.items().size(), block.labels(), width);
    }

    /**
     * 绘制物品块；有 {@code recipe} 字段时按客户端配方表画材料（B 级动态内容）。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param block    块
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     */
    private static void drawItems(GuiGraphics graphics, Font font, GuideBookContent.Block block,
                                  int x, int y, int width) {
        if (!block.recipe().isEmpty()) {
            drawRecipe(graphics, font, block.recipe(), x, y, width);
            return;
        }
        drawItemIcons(graphics, font, block.items(), block.counts(), block.labels(), x, y, width);
    }

    /**
     * 画一排（或多排）物品图标，可选在图标下方写名字与数量角标。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param items    物品 ID 列表
     * @param counts   数量列表（可短于 items）
     * @param labels   是否写物品名
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     */
    private static void drawItemIcons(GuiGraphics graphics, Font font, List<String> items,
                                      List<Integer> counts, boolean labels,
                                      int x, int y, int width) {
        int cell = GuideBookBlocks.itemCellWidth(labels);
        int rowHeight = GuideBookBlocks.ICON_SIZE + (labels ? GuideBookBlocks.LABEL_ROW_EXTRA : 0);
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = stackOf(items.get(i));
            if (stack.isEmpty()) {
                continue;
            }
            // 格位与折行由 GuideBookBlocks 算（与 measureItems 用同一套公式，绘制与测量不会错位）
            GuideBookBlocks.Cell position = GuideBookBlocks.cellAt(i, width, cell, rowHeight);
            int cellX = x + position.x();
            int cellY = y + position.y();
            graphics.renderItem(stack, cellX, cellY);
            if (i < counts.size() && counts.get(i) > 1) {
                // 数量角标：原版风格（右下角小数字）
                graphics.renderItemDecorations(font, stack, cellX, cellY,
                        Integer.toString(counts.get(i)));
            }
            if (labels) {
                String name = stack.getHoverName().getString();
                graphics.pose().pushPose();
                graphics.pose().translate(cellX, cellY + GuideBookBlocks.ICON_SIZE + 1, 0.0F);
                graphics.pose().scale(0.7F, 0.7F, 1.0F);
                graphics.drawString(font, ellipsize(font, name, Math.round(cell / 0.7F)),
                        0, 0, LABEL_COLOR, false);
                graphics.pose().popPose();
            }
        }
    }

    /**
     * 画配方的材料列表：每个材料「图标 + ×数量」。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param recipeId 配方 ID
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     */
    private static void drawRecipe(GuiGraphics graphics, Font font, String recipeId,
                                   int x, int y, int width) {
        List<RecipeMaterial> materials = resolveRecipe(recipeId);
        if (materials.isEmpty()) {
            // 配方被整合包删掉 / 类型不认识：退化成一句"详见合成表"
            graphics.drawString(font, Component.translatable(
                    "book.starwardhearth.ui.recipe_missing"), x, y, LABEL_COLOR, false);
            return;
        }
        for (int i = 0; i < materials.size(); i++) {
            RecipeMaterial material = materials.get(i);
            GuideBookBlocks.Cell position = GuideBookBlocks.cellAt(i, width,
                    GuideBookBlocks.INGREDIENT_CELL_WIDTH, GuideBookBlocks.ICON_SIZE);
            int cellX = x + position.x();
            int cellY = y + position.y();
            graphics.renderItem(material.stack(), cellX, cellY);
            graphics.drawString(font, "×" + material.count(),
                    cellX + GuideBookBlocks.ICON_SIZE + 1, cellY + 5, TEXT_COLOR, false);
        }
    }

    /**
     * 测量步骤列表的高度（每步可换行，含步间距）。
     *
     * @param font  字体
     * @param block 块
     * @param width 可用宽度
     * @return 高度
     */
    private static int measureSteps(Font font, GuideBookContent.Block block, int width) {
        int height = 0;
        for (int i = 0; i < block.steps().size(); i++) {
            GuideBookContent.Step step = block.steps().get(i);
            int indent = GuideBookBlocks.stepIndent(!step.icon().isEmpty());
            int lines = splitLines(font, replacePlaceholders(step.text()), width - indent).size();
            height += GuideBookBlocks.stepAdvance(lines, LINE_HEIGHT);
        }
        return height;
    }

    /**
     * 画步骤列表：金色序号 + 悬挂缩进。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param block    块
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     */
    private static void drawSteps(GuiGraphics graphics, Font font, GuideBookContent.Block block,
                                  int x, int y, int width) {
        int lineY = y;
        for (int i = 0; i < block.steps().size(); i++) {
            GuideBookContent.Step step = block.steps().get(i);
            int indent = GuideBookBlocks.stepIndent(!step.icon().isEmpty());
            if (!step.icon().isEmpty()) {
                ItemStack icon = stackOf(step.icon());
                if (!icon.isEmpty()) {
                    // 图标放在序号与文字之间，三者不重叠
                    graphics.renderItem(icon, x + indent - GuideBookBlocks.ICON_SIZE, lineY + 1);
                }
            }
            // 序号一直画在最左侧，文字统一缩进，换行后也对齐
            graphics.drawString(font, (i + 1) + ".", x + 2, lineY, TITLE_COLOR, false);
            List<FormattedCharSequence> lines = splitLines(font,
                    replacePlaceholders(step.text()), width - indent);
            int textY = lineY;
            for (FormattedCharSequence line : lines) {
                graphics.drawString(font, line, x + indent, textY, TEXT_COLOR, false);
                textY += LINE_HEIGHT;
            }
            lineY += GuideBookBlocks.stepAdvance(lines.size(), LINE_HEIGHT);
        }
    }

    /**
     * 画两列参数表（kv）：左列灰字，右列右对齐的数值。
     *
     * @param graphics 绘制入口
     * @param font     字体
     * @param block    块
     * @param x        左边界
     * @param y        上边界
     * @param width    可用宽度
     */
    private static void drawRows(GuiGraphics graphics, Font font, GuideBookContent.Block block,
                                 int x, int y, int width) {
        int lineY = y;
        for (GuideBookContent.Row row : block.rows()) {
            // 左列最多占一半，右列拿到剩下的宽度；两列都按像素截断，
            // 否则长数值右对齐时会从左边画出去、压到左栏目录上
            String label = ellipsize(font, replacePlaceholders(row.label()),
                    GuideBookBlocks.kvLabelWidth(width));
            int labelWidth = font.width(label);
            String value = ellipsize(font, replacePlaceholders(row.value()),
                    GuideBookBlocks.kvValueWidth(width, labelWidth));
            graphics.drawString(font, label, x, lineY, LABEL_COLOR, false);
            // 右对齐：数值贴右边界，扫一眼就能对上；宽度不够时贴着标签右侧画
            int valueX = GuideBookBlocks.kvValueX(x, width, labelWidth, font.width(value));
            graphics.drawString(font, value, valueX, lineY, TEXT_COLOR, false);
            lineY += GuideBookBlocks.KV_ROW_HEIGHT;
        }
    }

    /**
     * 解析配方材料（同类材料合并计数，保持首次出现顺序）。
     *
     * @param recipeId 配方 ID（可省略命名空间）
     * @return 材料列表；配方不存在 / 不是合成配方 / 读不到客户端世界时为空
     */
    private static List<RecipeMaterial> resolveRecipe(String recipeId) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return List.of();
        }
        ResourceLocation id = parseId(recipeId);
        if (id == null) {
            return List.of();
        }
        Recipe<?> recipe = minecraft.level.getRecipeManager().byKey(id).orElse(null);
        if (!(recipe instanceof CraftingRecipe crafting)) {
            return List.of();
        }
        // 用“物品 + 名称”归并：同一材料在配方里出现多次时合成一项（如 8 个星尘）
        Map<String, RecipeMaterial> merged = new LinkedHashMap<>();
        for (Ingredient ingredient : crafting.getIngredients()) {
            ItemStack[] options = ingredient.getItems();
            if (options.length == 0) {
                // 标签材料没有解析出具体物品（空标签 / 注册表还没同步）：整块退化成"详见合成表"
                return List.of();
            }
            ItemStack stack = options[0];
            String key = ForgeRegistries.ITEMS.getKey(stack.getItem()) + "#" + stack.getTag();
            RecipeMaterial existing = merged.get(key);
            if (existing == null) {
                merged.put(key, new RecipeMaterial(stack, 1));
            } else {
                merged.put(key, new RecipeMaterial(existing.stack(), existing.count() + 1));
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 把物品 ID 解析成图标栈（支持省略命名空间，默认本模组）。
     *
     * <p>包内共用：书里的 {@code items} 块与首页章节按钮的章图标都走这里。</p>
     *
     * @param id 物品 ID
     * @return 图标栈；解析不到时为空栈
     */
    static ItemStack stackOf(String id) {
        ResourceLocation location = parseId(id);
        if (location == null) {
            return ItemStack.EMPTY;
        }
        Item item = ForgeRegistries.ITEMS.getValue(location);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /**
     * 解析资源 ID；不含冒号时补上本模组的命名空间。
     *
     * @param id 原始 ID
     * @return 资源 ID；语法非法时返回 {@code null}
     */
    private static ResourceLocation parseId(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        String full = id.indexOf(':') >= 0 ? id : StarwardHearth.MOD_ID + ":" + id;
        return ResourceLocation.tryParse(full);
    }

    /**
     * 按宽度切行。
     *
     * <p>为什么不用原版 {@link Font#split}：原版把连续汉字当作一个按空格分词的
     * 「长单词」，手记里「2 级及以上…」这类数字 / 英文加空格再跟一大串汉字的写法
     * 会把空格前那点内容挤成单独一行。排布交给 {@link GuideBookWrap}（汉字逐字可断、
     * 西文按词），测量与绘制都走这里，滚动高度与实际行数始终一致。</p>
     *
     * @param font  字体
     * @param text  文字
     * @param width 宽度
     * @return 行序列
     */
    public static List<FormattedCharSequence> splitLines(Font font, String text, int width) {
        List<String> wrapped = GuideBookWrap.wrap(text, Math.max(8, width), font::width);
        List<FormattedCharSequence> lines = new ArrayList<>(wrapped.size());
        for (String line : wrapped) {
            lines.add(FormattedCharSequence.forward(line, Style.EMPTY));
        }
        return lines;
    }

    /**
     * 按宽度截断文字（超宽加省略号）。
     *
     * @param font  字体
     * @param text  文字
     * @param width 允许宽度
     * @return 截断后的文字
     */
    private static String ellipsize(Font font, String text, int width) {
        if (width <= 0 || font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    /**
     * 一份配方材料：显示用的图标栈 + 数量。
     *
     * @param stack 图标栈（取材料的第一个候选物品）
     * @param count 配方里的数量
     */
    private record RecipeMaterial(ItemStack stack, int count) {
    }
}
