package com.glasstarnight.starwardhearth.network;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.client.ClientFlavorDefinitions;
import com.glasstarnight.starwardhearth.flavor.FlavorIngredient;
import com.glasstarnight.starwardhearth.flavor.FlavorRegistry;
import com.glasstarnight.starwardhearth.api.FlavorText;
import com.glasstarnight.starwardhearth.flavor.FlavorType;
import com.glasstarnight.starwardhearth.flavor.effect.DomainRuleEffect;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffect;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 服务端 → 客户端：**风味定义的展示数据**。
 *
 * <p><b>为什么必须下发</b>：风味 JSON 放在数据包（{@code data/}）里，联机服上客户端根本
 * 读不到服务器那份文件；而星核悬停框要显示风味效果名，名字还可能是中文 / 英文两种。
 * 因此服务端在登录 / 换维度 / {@code /reload} 后把“风味 ID → 名字 + 图标 + 效果行”
 * 整份发下来，客户端缓存后只读这份数据。</p>
 *
 * <p><b>为什么带语言对象而不是翻译键</b>：数据包新增一种风味时，不该强迫服主再去改模组
 * 自带的 lang 文件；把 {@code {"zh_cn": "...", "en_us": "..."}} 原样传过去，
 * 客户端按自己的语言挑一句就行。服务端只负责搬运，不参与“当前语言”的判断。</p>
 *
 * <p><b>不下发效果强度</b>：倍率 / 等级强度由等级决定，而等级是“这颗星核此刻的存档数据”，
 * 客户端从方块实体里就能读到；这里只传“怎么显示”，外加三条领域规则各自的**声明值**
 * （只用于让客户端判断“这一条是否被先附加的风味覆盖”，不参与执行），以及**等级上限**
 * （星引手记的「风味图鉴」章要印“最高 N 级”，而客户端读不到数据包里的 {@code max_level}）。</p>
 *
 * <p><b>额外带一个开关状态</b>：包尾是一个 {@code enabled}（服务端 {@code flavor.enabled}）。
 * 总开关关闭时，悬停框要在“该星核的额外风味效果”标题行右侧用红字标「风味玩法已停用」——
 * 联机服上客户端自己的 toml 与服务器无关，所以不能只读本地 {@code Config}。</p>
 */
public final class FlavorDefinitionsMessage {

    /** 语言代码的最大长度。 */
    private static final int MAX_LANGUAGE_LENGTH = 16;

    /** 单条文本的最大长度：风味描述是短句，超过这个长度一定是数据包写错了。 */
    private static final int MAX_TEXT_LENGTH = 256;

    /** 规则键的最大长度：目前最长的原语名远小于这个值，写错时截断而不是撑爆包。 */
    private static final int MAX_RULE_LENGTH = 32;

    /** 风味 ID → 展示数据。 */
    private final Map<ResourceLocation, Display> flavors;

    /**
     * 服务端此刻是否启用了风味玩法（{@code flavor.enabled}）。
     *
     * <p>悬停框要在“该星核的额外风味效果”标题行右侧用红字标「风味玩法已停用」，
     * 而客户端本地配置在联机服上跟服务器无关（客户端 toml 默认开），所以必须由服务端
     * 把权威值随这份定义一起带下来，不能只读本地 {@code Config}。</p>
     */
    private final boolean enabled;

    /**
     * 服务端风味定义版本（{@link FlavorRegistry#revision()}）。
     *
     * <p>只用于让客户端判断“手里这份净结果快照是不是用当前定义算的”。版本号是服务端进程内
     * 的自增值、不落盘；服务器重启后从 0 重新开始也不影响——同步的净结果与这份定义包都来自
     * 同一次进程，数值仍然可比。</p>
     */
    private final int definitionRevision;

    /**
     * 构造下发消息。
     *
     * @param flavors            风味 ID → 展示数据
     * @param enabled            服务端此刻是否启用风味玩法
     * @param definitionRevision 服务端风味定义版本
     */
    public FlavorDefinitionsMessage(Map<ResourceLocation, Display> flavors, boolean enabled,
                                    int definitionRevision) {
        // 保序：客户端 tooltip 的排列依赖下发顺序，Map.copyOf 会打乱迭代顺序
        this.flavors = Collections.unmodifiableMap(new LinkedHashMap<>(flavors));
        this.enabled = enabled;
        this.definitionRevision = definitionRevision;
    }

    /**
     * 从网络缓冲区解码。
     *
     * @param buffer 网络缓冲区
     */
    public FlavorDefinitionsMessage(FriendlyByteBuf buffer) {
        this.enabled = buffer.readBoolean();
        this.definitionRevision = buffer.readVarInt();
        int count = buffer.readVarInt();
        Map<ResourceLocation, Display> decoded = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            ResourceLocation id = buffer.readResourceLocation();
            FlavorText name = readText(buffer);
            ResourceLocation icon = buffer.readResourceLocation();
            int lineCount = buffer.readVarInt();
            List<Line> lines = new ArrayList<>(lineCount);
            for (int j = 0; j < lineCount; j++) {
                FlavorText text = readText(buffer);
                boolean positive = buffer.readBoolean();
                boolean scales = buffer.readBoolean();
                // 覆盖判定所需的两个字段：规则键与声明值（非三条领域规则时为 null）
                String rule = buffer.readBoolean() ? buffer.readUtf(MAX_RULE_LENGTH) : null;
                Boolean value = buffer.readBoolean() ? buffer.readBoolean() : null;
                lines.add(new Line(text, positive, scales, rule, value));
            }
            int ingredientCount = buffer.readVarInt();
            List<FlavorIngredient> ingredients = new ArrayList<>(ingredientCount);
            for (int j = 0; j < ingredientCount; j++) {
                boolean isItem = buffer.readBoolean();
                ResourceLocation material = buffer.readResourceLocation();
                ingredients.add(new FlavorIngredient(isItem ? material : null,
                        isItem ? null : material));
            }
            // 等级上限：星引手记的风味图鉴要印“最高 N 级”，客户端读不到数据包里的 max_level
            int maxLevel = buffer.readVarInt();
            decoded.put(id, new Display(name, icon, lines, ingredients, maxLevel));
        }
        this.flavors = Collections.unmodifiableMap(new LinkedHashMap<>(decoded));
    }

    /**
     * 编码到网络缓冲区。
     *
     * @param buffer 网络缓冲区
     */
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(enabled);
        buffer.writeVarInt(definitionRevision);
        buffer.writeVarInt(flavors.size());
        flavors.forEach((id, display) -> {
            buffer.writeResourceLocation(id);
            writeText(buffer, display.name());
            buffer.writeResourceLocation(display.icon());
            buffer.writeVarInt(display.lines().size());
            for (Line line : display.lines()) {
                writeText(buffer, line.text());
                buffer.writeBoolean(line.positive());
                buffer.writeBoolean(line.scales());
                // 规则键 + 声明值（非三条领域规则时两个都是 null）
                buffer.writeBoolean(line.rule() != null);
                if (line.rule() != null) {
                    buffer.writeUtf(line.rule(), MAX_RULE_LENGTH);
                }
                buffer.writeBoolean(line.value() != null);
                if (line.value() != null) {
                    buffer.writeBoolean(line.value());
                }
            }
            // 材料条件：客户端要用它做“这件物品能当哪些风味的材料”的反向查询（tooltip 提示）
            buffer.writeVarInt(display.ingredients().size());
            for (FlavorIngredient ingredient : display.ingredients()) {
                ResourceLocation item = ingredient.itemId();
                buffer.writeBoolean(item != null);
                buffer.writeResourceLocation(item != null ? item : ingredient.tagId());
            }
            // 等级上限：手记的风味图鉴要用；顺序与解码构造一致（材料之后）
            buffer.writeVarInt(display.maxLevel());
        });
    }

    /**
     * 按服务端当前已加载的风味构造消息。
     *
     * <p>只在服务端调用：客户端收到后不会再用它反向写索引。</p>
     *
     * @return 风味定义快照
     */
    public static FlavorDefinitionsMessage fromServer() {
        Map<ResourceLocation, Display> display = new LinkedHashMap<>();
        for (FlavorType flavor : FlavorRegistry.all()) {
            List<Line> lines = new ArrayList<>();
            for (FlavorEffect effect : flavor.effects()) {
                // 纯表现（粒子 / 音效）不进物品 tooltip：它只有观感、没有数值，
                // 混在“+ 正面 / - 代价”的清单里会让玩家以为它也参与权衡
                if (effect.presentation()) {
                    continue;
                }
                // 三条领域规则带规则键与声明值，客户端据此判断“这一条是否被先到的覆盖”；
                // 其它原语没有覆盖语义，两个字段留 null
                String rule = null;
                Boolean value = null;
                if (effect instanceof DomainRuleEffect ruleEffect) {
                    rule = ruleEffect.rule().typeId();
                    value = ruleEffect.value();
                }
                lines.add(new Line(effect.text(), effect.positive(), effect.scalesWithLevel(), rule, value));
            }
            display.put(flavor.id(), new Display(flavor.name(), flavor.icon(), lines,
                    flavor.ingredients(), flavor.maxLevel()));
        }
        return new FlavorDefinitionsMessage(display, Config.flavorEnabled, FlavorRegistry.revision());
    }

    /**
     * 客户端主线程处理：写入本机缓存。
     *
     * @param message 风味定义
     */
    public static void handle(FlavorDefinitionsMessage message) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientFlavorDefinitions.replaceAll(message.flavors, message.enabled,
                        message.definitionRevision));
    }

    /**
     * 写入一条“语言 → 文本”映射。
     *
     * @param buffer 网络缓冲区
     * @param text   文本
     */
    private static void writeText(FriendlyByteBuf buffer, FlavorText text) {
        Map<String, String> values = text.values();
        buffer.writeVarInt(values.size());
        values.forEach((language, value) -> {
            buffer.writeUtf(language, MAX_LANGUAGE_LENGTH);
            buffer.writeUtf(value, MAX_TEXT_LENGTH);
        });
    }

    /**
     * 读回一条“语言 → 文本”映射。
     *
     * @param buffer 网络缓冲区
     * @return 文本
     */
    private static FlavorText readText(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            values.put(buffer.readUtf(MAX_LANGUAGE_LENGTH), buffer.readUtf(MAX_TEXT_LENGTH));
        }
        return new FlavorText(values);
    }

    /**
     * 一种风味的展示数据。
     *
     * @param name        风味名
     * @param icon        图标物品
     * @param lines       效果行（顺序与 JSON 一致）
     * @param ingredients 材料条件（客户端做反向查询：这件物品能当哪些风味的材料）
     * @param maxLevel    单种风味的等级上限（星引手记的风味图鉴要印“最高 N 级”）
     */
    public record Display(FlavorText name, ResourceLocation icon, List<Line> lines,
                          List<FlavorIngredient> ingredients, int maxLevel) {

        /**
         * 规范化构造：效果行与材料条件都不可变，等级上限夹到至少 1。
         *
         * @param name        风味名
         * @param icon        图标
         * @param lines       效果行
         * @param ingredients 材料条件
         * @param maxLevel    等级上限
         */
        public Display {
            lines = List.copyOf(lines);
            ingredients = List.copyOf(ingredients);
            maxLevel = Math.max(1, maxLevel);
        }

        /**
         * 兼容旧调用点：未提供等级上限时按 1 级处理。
         *
         * @param name        风味名
         * @param icon        图标
         * @param lines       效果行
         * @param ingredients 材料条件
         */
        public Display(FlavorText name, ResourceLocation icon, List<Line> lines,
                       List<FlavorIngredient> ingredients) {
            this(name, icon, lines, ingredients, 1);
        }
    }

    /**
     * 一条效果行的展示数据。
     *
     * <p><b>为什么带 {@code rule} 与 {@code value}</b>：悬停框要标出“这一条被先附加的风味
     * 覆盖了”。客户端不需要复现「先到先得」的顺序逻辑——它拿这条行自己声明的值，和
     * {@code NetFlavorSummary} 里服务端算好的最终值比一下即可：不相等就是被覆盖。
     * 其它原语（几何 / 玩家状态 / 搜索 / 传送 / 破坏）没有覆盖语义，两个字段都是 {@code null}。</p>
     *
     * @param text     效果文本
     * @param positive 是否正面（绿色 / 红色）
     * @param scales   是否追加等级符号
     * @param rule     对应的领域规则键（{@code domain_fall_damage} 等）；不参与覆盖判定时为 {@code null}
     * @param value    这一行声明的布尔值；不参与覆盖判定时为 {@code null}
     */
    public record Line(FlavorText text, boolean positive, boolean scales,
                       @Nullable String rule, @Nullable Boolean value) {

        /**
         * 兼容旧调用点：不参与覆盖判定的行（几何 / 玩家状态 / 搜索 / 传送 / 破坏）。
         *
         * @param text     效果文本
         * @param positive 是否正面
         * @param scales   是否追加等级符号
         */
        public Line(FlavorText text, boolean positive, boolean scales) {
            this(text, positive, scales, null, null);
        }
    }
}
