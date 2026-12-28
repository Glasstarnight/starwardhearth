package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Objects;

/**
 * 净结果里的一条“外部原语展示行”（由服务端算好并随方块实体同步到客户端）。
 *
 * @param id       产生这条展示行的资源 ID（调试 / 客户端自定义渲染定位用）
 * @param face     归属面：位置面的行只在星核真有领域时才显示
 * @param text     按语言分开的展示文本（服务端下发，客户端不需要安装附属）
 * @param positive     是否正面（决定悬停框里画绿色还是红色）
 * @param translatable 可选的可本地化文本；非空时客户端优先按玩家语言解析它，
 *                     解析失败再回退到 {@link #text()}（可为 {@code null}）
 */
public record FlavorSummaryRow(ResourceLocation id, FlavorFace face, FlavorText text, boolean positive,
                               @Nullable FlavorTranslatable translatable) {

    /**
     * 规范化构造：ID 与文本不能为空，面缺失时按星核面处理。
     */
    public FlavorSummaryRow {
        id = Objects.requireNonNull(id, "id");
        face = face == null ? FlavorFace.STAR : face;
        text = Objects.requireNonNull(text, "text");
    }

    /**
     * 兼容旧调用方的构造：没有可本地化文本。
     *
     * @param id       产生这条展示行的资源 ID
     * @param face     归属面
     * @param text     按语言分开的展示文本
     * @param positive 是否正面
     */
    public FlavorSummaryRow(ResourceLocation id, FlavorFace face, FlavorText text, boolean positive) {
        this(id, face, text, positive, null);
    }
}
