package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.compat.GnetumCompat;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 观星模式下的星星名字标签（HUD 层绘制）。
 *
 * <p>平时只给准星指向的那颗星（也就是长按左键会传送过去的那一颗）显示名字；
 * 按住星名修饰键（默认 Ctrl）时改为把当前星维度里所有可见星星的名字一次展开，
 * 便于在维度多、每维星星少时一眼认星。实现分两步：</p>
 * <ol>
 *     <li>{@link StarPickClient#hovered()} 给出“准星此刻指着哪颗星”（与长按选星共用同一判定）；</li>
 *     <li>本类在 HUD 阶段把名字画在星点右侧——用 {@link StarRenderer} 每帧写入的屏幕像素
 *         坐标，除以 GUI 缩放得到界面坐标，所以文字始终是原生清晰度，不随视角 / FOV 拉伸。</li>
 * </ol>
 *
 * <p>右侧放不下（星点太靠右）时自动改画到左侧，避免文字被屏幕边缘截断。
 * 每颗星的名字与文字宽度按 {@link StarKey} 缓存：快照 / 引路星版本号、语言或字体变化时
 * 整表作废；展开全部时跳过投影到屏幕外的星点，免得被夹到屏幕边缘白画。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarNameLabelRenderer {

    /** 星点与文字之间的水平间距（GUI 像素）。 */
    private static final int LABEL_GAP = 7;

    /** 文字背后的半透明底色，避免亮天空下白字看不清。 */
    private static final int BACKGROUND_COLOR = 0x66000000;

    /** 星名缓存：名字（已拼好忽略后缀）与文字宽度；快照 / 引路星 / 语言 / 字体变化时整表清空。 */
    private static final Map<StarKey, Label> LABEL_CACHE = new HashMap<>();

    /** 建缓存时的 ClientStarCache 版本号。 */
    private static int cachedStarRevision = -1;

    /** 建缓存时的 ClientGuidingStar 版本号。 */
    private static int cachedGuidingRevision = -1;

    /** 建缓存时的语言代码（换语言后文字的宽度会变）。 */
    private static String cachedLanguage = "";

    /** 建缓存时的字体对象（资源重载后字体会换，宽度要重算）。 */
    @Nullable
    private static Font cachedFont;

    /** 工具类，禁止实例化。 */
    private StarNameLabelRenderer() {
    }

    /**
     * 退出世界 / 断开连接：丢掉旧标签缓存。
     *
     * @param event 客户端断连事件
     */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearCache();
    }

    /** 清空星名缓存并把失效判据复位。 */
    private static void clearCache() {
        LABEL_CACHE.clear();
        cachedStarRevision = -1;
        cachedGuidingRevision = -1;
        cachedLanguage = "";
        cachedFont = null;
    }

    /**
     * HUD 绘制：给准星指着的星星（或按住星名修饰键时当前维度的全部星星）画名字。
     *
     * @param event HUD 渲染事件（Post 阶段，画在原版 HUD 之上）
     */
    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        // 本回调正处在 Gnetum 分派给本模组的 HUD 上下文中（如果装了 Gnetum）：此时请求它不再缓存
        // starwardhearth 的 HUD，否则星名会被分帧缓存压到约 20Hz。每帧调用是幂等的，且能覆盖
        // 玩家在游戏里重载 Gnetum 配置后缓存设置回到 AUTO 的情况。
        GnetumCompat.requestUncachedHud();
        Minecraft minecraft = Minecraft.getInstance();
        // 有界面打开时（如重命名界面）不画标签，避免文字压在界面上
        if (minecraft.player == null || minecraft.screen != null) {
            return;
        }
        if (!StargazingClient.isActive()) {
            return;
        }

        Window window = minecraft.getWindow();
        double scale = window.getGuiScale();
        if (scale <= 0.0D) {
            return;
        }
        Font font = minecraft.font;
        int guiWidth = window.getGuiScaledWidth();
        int guiHeight = window.getGuiScaledHeight();
        GuiGraphics graphics = event.getGuiGraphics();
        refreshCacheIfStale(minecraft, font);

        // 按住星名修饰键：只在星空稳定（无过渡动画）时展开当前星维度里所有可见星的名字；
        // 过渡期间星点在屏幕上飞，标签跟着乱跑，退回“只画准星那颗”的平时表现
        if (ModKeyMappings.STAR_NAMES.isDown() && StarFieldAnimation.isStable()) {
            List<StarPickClient.ScreenStar> stars = StarPickClient.screenStars();
            for (StarPickClient.ScreenStar star : stars) {
                int starX = Mth.floor(star.screenX() / scale);
                int starY = Mth.floor(star.screenY() / scale);
                // 屏幕外的星不画标签：否则会被 clamp 到屏幕边缘，白算宽度又误导玩家
                if (starX < 0 || starX > guiWidth || starY < 0 || starY > guiHeight) {
                    continue;
                }
                drawLabel(graphics, font, scale, guiWidth, guiHeight, star);
            }
            return;
        }

        StarPickClient.ScreenStar hovered = StarPickClient.hovered();
        if (hovered == null) {
            return;
        }
        drawLabel(graphics, font, scale, guiWidth, guiHeight, hovered);
    }

    /**
     * 快照 / 引路星 / 语言 / 字体变化时清空星名缓存。
     *
     * @param minecraft 客户端实例
     * @param font      当前字体
     */
    private static void refreshCacheIfStale(Minecraft minecraft, Font font) {
        int starRevision = ClientStarCache.revision();
        int guidingRevision = ClientGuidingStar.revision();
        String language = minecraft.getLanguageManager().getSelected();
        if (starRevision != cachedStarRevision || guidingRevision != cachedGuidingRevision
                || !language.equals(cachedLanguage) || font != cachedFont) {
            LABEL_CACHE.clear();
            cachedStarRevision = starRevision;
            cachedGuidingRevision = guidingRevision;
            cachedLanguage = language;
            cachedFont = font;
        }
    }

    /**
     * 取一颗星的显示名与宽度；没有名字时返回 {@code null}。
     *
     * @param font 当前字体
     * @param star 星星标识
     * @return 缓存的名字与宽度；查不到名字时为 {@code null}
     */
    @Nullable
    private static Label labelFor(Font font, StarKey star) {
        Label cached = LABEL_CACHE.get(star);
        if (cached != null) {
            return cached;
        }
        // 按“维度 + 坐标”查名字：主世界与下界可能有坐标相同的两台星引，只凭坐标会取错。
        // 引路星不在星引快照里，查不到时再问一次引路星缓存。
        Component name = ClientStarCache.displayName(star);
        if (name == null) {
            name = ClientGuidingStar.displayNameOf(star);
        }
        if (name == null) {
            return null;
        }
        // 灰显（个人忽略）的星在名字后面补一句，让“为什么长按不传送”一眼可见
        if (ClientStarCache.isIgnored(star)) {
            name = Component.translatable("hud.starwardhearth.star.ignored_suffix", name);
        }
        Label label = new Label(name, font.width(name));
        LABEL_CACHE.put(star, label);
        return label;
    }

    /**
     * 给一颗星在它的屏幕位置旁边画名字标签。
     *
     * <p>标签画在星点右侧；右侧放不下时改到左侧。GUI 尺寸 / 字体 / 缩放由调用方预先取好，
     * 避免每颗星都重读一次。</p>
     *
     * @param graphics  绘制上下文
     * @param font      当前字体
     * @param scale     GUI 缩放
     * @param guiWidth  GUI 宽度
     * @param guiHeight GUI 高度
     * @param star      要画名字的星（含屏幕像素坐标）
     */
    private static void drawLabel(GuiGraphics graphics, Font font, double scale,
                                  int guiWidth, int guiHeight, StarPickClient.ScreenStar star) {
        Label label = labelFor(font, star.star());
        if (label == null) {
            return;
        }
        // 名称颜色与星星颜色一致：普通星星按所属维度取色，引路星用自己的颜色（默认白）
        int textColor = ClientGuidingStar.isGuiding(star.star())
                ? Config.guidingColor
                : Config.starColor(star.star().dimension());
        int textWidth = label.width();

        // 物理像素 → GUI 坐标：先落到 GUI 像素格子上，文字才不会被半像素模糊
        int starX = Mth.floor(star.screenX() / scale);
        int starY = Mth.floor(star.screenY() / scale);

        // 默认画在星点右侧；右侧超出屏幕时改画到左侧
        int textX = starX + LABEL_GAP;
        if (textX + textWidth > guiWidth - 2) {
            textX = starX - LABEL_GAP - textWidth;
        }
        textX = Mth.clamp(textX, 2, Math.max(2, guiWidth - textWidth - 2));
        int textY = Mth.clamp(starY - font.lineHeight / 2, 2,
                Math.max(2, guiHeight - font.lineHeight - 2));

        graphics.fill(textX - 3, textY - 2, textX + textWidth + 3, textY + font.lineHeight - 1,
                BACKGROUND_COLOR);
        graphics.drawString(font, label.name(), textX, textY, textColor, true);
    }

    /** 一条缓存的星名：文字（已含忽略后缀）与当前字体下的 GUI 像素宽度。 */
    private record Label(Component name, int width) {
    }
}
