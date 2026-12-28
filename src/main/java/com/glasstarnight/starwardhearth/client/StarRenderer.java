package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.star.StarKey;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

/**
 * 观星模式的星空渲染器（只负责“画”）。
 *
 * <p>布局（方位 / 分层 / 去重叠）已经由 {@link StarFieldLayout} 一次算好并缓存；
 * 入场 / 退出 / 切换星维度的“东升西落”由 {@link StarFieldAnimation} 管理。
 * 本类每帧只做三件事：</p>
 * <ol>
 *     <li>取本帧要画的图层（0~2 套：切换维度时会同时有旧星空与新星空）；</li>
 *     <li>把每颗星的基准方向绕北天极旋转（静止时相位为 0，直接跳过旋转），
 *         剔除落到地平线以下的星、在入场 / 退场时按仰角淡入淡出；</li>
 *     <li>投影到屏幕（供长按选星与名字标签）并绘制 billboard。</li>
 * </ol>
 *
 * <p><b>观测原点</b>：始终是脚下这台星引的方块中心。别的世界的星星按同一坐标平面投射，
 * “方位 + 对数距离”的数值关系仍然成立（只是跨了一个世界），因此切星维度时星点位置稳定、不跳动。</p>
 *
 * <p><b>引路星</b>：它不是星核、不在 {@link ClientStarCache} 里，而是由 {@link ClientGuidingStar}
 * 单独缓存；布局构建时被追加成“又一顆星”，用配置里的专用颜色（默认白）、略大的尺寸与更快的闪烁。</p>
 *
 * <p><b>为什么静止时也不重算布局</b>：观星期间星空完全静止（相位 0、透明度 1），
 * 每帧只剩“矩阵乘 + 写顶点”，比改造前每帧重算排序 / 中位数 / 去重叠轻得多；
 * 布局只在进入、切维度、星星数据变化时重建。</p>
 *
 * <p><b>星点长什么样</b>：两层 billboard（外层光晕 + 内层核心）共用一张精灵贴图
 * {@code textures/gui/star_point.png}——径向衰减的白色光斑。形状与衰减由贴图负责，
 * <b>颜色由顶点色负责</b>（按维度配色 / 引路星白 / 灰显 / 闪烁都走顶点色，
 * 一张图覆盖全部颜色，不需要色变体）。混合模式是<b>普通 alpha</b>：贴图 alpha 给形状与
 * 衰减，顶点色给颜色与亮度。<b>不能用加色</b>——加色把星色直接叠到背景上，亮天空 / 雨雾天
 * 背景本身已有 0.6 左右亮度，叠上 0.4 就整片溢出成纯白，屏幕上就是一个白色方块
 * （作者反馈过；方块版走 alpha 混合，所以只有精灵版发白）。生成脚本
 * {@code drawing/draw_star_point.py}。</p>
 *
 * <p><b>画星点期间雾是失效的</b>：这两个着色器都会按顶点距离把颜色混向雾色，雾会把整张 quad
 * （包括贴图全透明的四角）染向雾色，所以必须在绘制前把雾推开、画完还原。理由与还原顺序见
 * {@link #onRenderLevel}。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StarRenderer {

    /** 星核光晕相对核心的放大倍数。 */
    private static final float HALO_SCALE = 2.6F;

    /**
     * 星点精灵贴图：一张径向衰减的白色光斑（生成脚本 {@code drawing/draw_star_point.py}）。
     *
     * <p>贴图只负责「形状与衰减」，颜色全部走顶点色——MC 的 position_tex_color
     * 着色器输出 = 顶点色 x 贴图色，所以**一张图就能画出任意颜色的星星**，
     * 不需要为每个维度各画一张色变体。</p>
     */
    private static final ResourceLocation STAR_POINT_TEXTURE =
            new ResourceLocation(StarwardHearth.MOD_ID, "textures/gui/star_point.png");

    /** 引路星相对普通星星的尺寸倍数（更醒目，但不至于盖住别的星）。 */
    private static final float GUIDING_STAR_SCALE = 1.35F;

    /** 日志记录器，渲染链路排查用。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 本次游戏只打印一次渲染日志，避免刷屏。 */
    private static boolean renderLogged;

    /** 工具类，禁止实例化。 */
    private StarRenderer() {
    }

    /**
     * 长按选星时的“视角缩小”（FOV 收缩）。
     *
     * <p>用 FOV 事件而不是改 options.fov，好处是不写存档、松开左键立即恢复，
     * 而且收缩幅度随长按进度平滑变化。幅度为 0 时完全不干预。</p>
     *
     * <p>这里同时要把「收缩把星点屏幕偏移放大了多少倍」交给 {@link StarPickClient}：
     * 星点偏移与 {@code 1 / tan(FOV / 2)} 成正比，画面拉近会让同一颗星在屏幕上离准星
     * 更远，而拾取判定用的是绝对像素半径。两者不同步时，停在半径边缘的星星会在长按
     * 推进过程中被自己触发的缩放挤出半径 → 进度清零 → FOV 回弹 → 又落回半径 → 重新
     * 计时，形成自激振荡（表现为“视角一直在缩，却始终传不过去”）。补偿系数 1.0 表示
     * 不需要补偿，三种提前返回的分支都必须把它归位，避免上一次长按的倍数残留。</p>
     *
     * @param event FOV 计算事件
     */
    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!StargazingClient.isActive()) {
            StarPickClient.acceptAimScale(1.0F);
            return;
        }
        // 两路视角收缩相互叠加：长按选星随进度收缩 + 单星维度按住右键放大（固定幅度）
        float progress = StarPickClient.holdProgress();
        double shrink = Config.teleportFovShrinkDegrees * progress;
        if (StargazingClient.isZoomHeld()) {
            shrink += Config.zoomFovShrinkDegrees;
        }
        if (shrink <= 0.0D) {
            StarPickClient.acceptAimScale(1.0F);
            return;
        }
        double baseFov = event.getFOV();
        // 最低留 10°，避免配置过大时画面缩成针孔；shrink 已经包含长按进度与右键放大量，不要再乘 progress
        double shrunkFov = Math.max(10.0D, baseFov - shrink);
        if (shrunkFov >= baseFov) {
            // 基础 FOV 本来就不足 10°（配置异常 / 其它模组干预）：没有真的收缩，不补偿
            StarPickClient.acceptAimScale(1.0F);
            return;
        }
        event.setFOV(shrunkFov);
        StarPickClient.acceptAimScale(zoomScale(baseFov, shrunkFov));
    }

    /**
     * 求 FOV 收缩对星点屏幕偏移的放大倍数。
     *
     * <p>推导：屏幕偏移 ∝ {@code tan(视线夹角) / tan(FOV / 2)}，同一颗星（视线夹角固定）
     * 的像素偏移只随 {@code 1 / tan(FOV / 2)} 变化，因此倍数为
     * {@code tan(基础FOV / 2) / tan(收缩后FOV / 2)}，恒 ≥ 1。</p>
     *
     * @param baseFov   收缩前（含疾跑、速度效果等原版修正）的 FOV
     * @param shrunkFov 收缩后的 FOV
     * @return 放大倍数；参数异常时返回 1.0
     */
    private static float zoomScale(double baseFov, double shrunkFov) {
        double shrunkHalf = Math.tan(Math.toRadians(shrunkFov) * 0.5D);
        if (shrunkHalf <= 1.0E-6D) {
            return 1.0F;
        }
        double baseHalf = Math.tan(Math.toRadians(baseFov) * 0.5D);
        return (float) (baseHalf / shrunkHalf);
    }

    /**
     * 在天气渲染之后绘制星星（所有过渡动画也在这里画）。
     *
     * <p>{@code AFTER_WEATHER} 仍在关卡渲染流程内：此时投影矩阵与相机姿态都有效，
     * 且云和雨已经画完，星星不会被它们盖住。</p>
     *
     * @param event 关卡渲染阶段事件
     */
    @SubscribeEvent
    // Level 实现了 AutoCloseable（1.20.1），但渲染只借它取维度与游戏时间，不会也不需要 close
    @SuppressWarnings("resource")
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        // 同步逻辑状态、推进动画，取本帧要画的图层。
        // 已经退出观星但动画还在收尾时，这里仍会返回图层（所以不能像以前那样一上来就判 isActive）。
        float partialTick = event.getPartialTick();
        List<StarFieldAnimation.Layer> layers = StarFieldAnimation.prepareForRender(
                StargazingClient.isActive(), StargazingClient.corePos(),
                StargazingClient.displayDimension(),
                player.level().dimension().location(), partialTick);
        if (layers.isEmpty()) {
            // 没有可显示的图层：顺手清空拾取缓存，避免选中上一帧残留的位置
            StarPickClient.clearFrame();
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        if (!renderLogged) {
            renderLogged = true;
            LOGGER.debug("[StarwardHearth] 观星渲染：本次共 {} 个星空图层，相机 ({}, {}, {})",
                    layers.size(), cameraPos.x, cameraPos.y, cameraPos.z);
        }

        // 相机左/上方向（1.20.1 的 Camera 返回 Vector3f），右方向取左方向的反向
        Vector3f cameraLeft = camera.getLeftVector();
        Vector3f cameraUp = camera.getUpVector();
        float rightX = -cameraLeft.x;
        float rightY = -cameraLeft.y;
        float rightZ = -cameraLeft.z;
        // poseStack 已包含相机旋转（世界 → 视图），顶点用“世界坐标 - 相机位置”即可；
        // 拷贝一份矩阵，避免后续模型视图栈操作影响到这里
        PoseStack poseStack = event.getPoseStack();
        Matrix4f viewMatrix = new Matrix4f(poseStack.last().pose());

        // 世界 → 裁剪空间矩阵：把每颗星投影到屏幕像素，供“准星指向星星”的拾取使用
        Matrix4f mvp = new Matrix4f(event.getProjectionMatrix()).mul(viewMatrix);
        int windowWidth = Minecraft.getInstance().getWindow().getWidth();
        int windowHeight = Minecraft.getInstance().getWindow().getHeight();

        // 长按选星状态：选中目标按进度变暗、收缩；FOV 收缩由 onComputeFov 处理
        StarKey holdTarget = StarPickClient.holdTarget();
        float holdProgress = StarPickClient.holdProgress();

        // 用游戏时间驱动闪烁，加 partialTick 让闪烁在帧间也平滑
        float ticks = player.level().getGameTime() + partialTick;
        float radius = (float) Config.starfieldRadius;
        float coreSizeBase = (float) Config.starfieldCoreSize;
        boolean stargazing = StargazingClient.isActive();

        // 使用事件给出的世界投影矩阵，并临时把模型视图矩阵置为单位矩阵，
        // 确保顶点只经过 viewMatrix 和投影矩阵，不受上一阶段遗留状态影响
        Matrix4f previousProjection = RenderSystem.getProjectionMatrix();
        VertexSorting previousSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), previousSorting);
        PoseStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.pushPose();
        modelViewStack.setIdentity();
        RenderSystem.applyModelViewMatrix();

        // 雾必须对星点失效：MC 的 position_tex_color / position_color 着色器会按顶点距离
        // 把颜色混向雾色，而星点 quad 位于视空间约 starfieldRadius（默认 80）格处——当前
        // pass 留下的雾只要比这更近（雨天的雨雾尤其如此），贴图里全透明的四角也会被混进
        // 「雾色 × 雾量」，整张方片被染向雾色：星色被盖住。
        // 把雾起点推到无穷远（着色器在 vertexDistance <= fogStart 时直接返回原色）并把雾色
        // alpha 清零，画完还原，免得影响后面的 pass。取到的雾色数组可能是 RenderSystem
        // 内部那份，必须先复制再改，否则还原时会把改过的值写回去。
        float previousFogStart = RenderSystem.getShaderFogStart();
        float previousFogEnd = RenderSystem.getShaderFogEnd();
        float[] previousFogColor = RenderSystem.getShaderFogColor().clone();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        RenderSystem.setShaderFogColor(previousFogColor[0], previousFogColor[1], previousFogColor[2], 0.0F);

        // 两种星点版式，玩家可在配置界面切换：
        //  · 方块星星（上一版）：纯色硬边方片，普通 alpha 混合；
        //  · 精灵星星：一张径向衰减的柔和光斑，同样走普通 alpha 混合——贴图 alpha 管形状与
        //    衰减，颜色与亮度走顶点色（一张图覆盖全部颜色）。
        // 精灵版**不能用加色混合**：加色把星色直接叠到背景上，亮天空 / 雨雾天背景本身已有
        // 0.6 左右亮度，叠上 0.4 就整片溢出成纯白，屏幕上就是一个白色方块（作者反馈过）。
        boolean spriteStyle = Config.starfieldSprite;
        if (spriteStyle) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, STAR_POINT_TEXTURE);
            // 这张精灵单独开线性过滤：星点放大后 16x16 的图会被拉到数倍，
            // 默认的最近邻过滤会让衰减软边出现明显台阶。星点是辉光，本来就不该有硬边。
            AbstractTexture starTexture = Minecraft.getInstance().getTextureManager().getTexture(STAR_POINT_TEXTURE);
            if (starTexture != null) {
                starTexture.setFilter(true, false);
            }
            RenderSystem.enableBlend();
            // 与方块版同一种混合：星点按自身颜色覆盖背景，亮天空下不会溢出成白块。
            RenderSystem.defaultBlendFunc();
        } else {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, spriteStyle
                ? DefaultVertexFormat.POSITION_TEX_COLOR
                : DefaultVertexFormat.POSITION_COLOR);

        // 本帧星点屏幕坐标直接写进 StarPickClient 的复用缓冲（不再每帧新建列表与对象）
        StarPickClient.beginFrame();
        Vector4f clip = new Vector4f();
        for (StarFieldAnimation.Layer layer : layers) {
            // 拾取只认“当前层”：正在落出的旧星空不能再被选中（它已经不是这个维度的天空了）
            boolean collectPick = stargazing && layer.isCurrent();
            renderLayer(layer, buffer, viewMatrix, mvp, rightX, rightY, rightZ, cameraUp,
                    clip, windowWidth, windowHeight, ticks, radius, coreSizeBase,
                    holdTarget, holdProgress, collectPick, spriteStyle);
        }

        tesselator.end();

        // 恢复被我们改动的渲染状态。
        // 混合模式也要还原：绘制前改过混合状态，漏给后续 pass 会让 HUD 之类的界面跟着变色。
        RenderSystem.defaultBlendFunc();
        // 雾范围与雾色同样要还原，否则后面的 pass 会跟着吃到「没有雾」。
        RenderSystem.setShaderFogStart(previousFogStart);
        RenderSystem.setShaderFogEnd(previousFogEnd);
        RenderSystem.setShaderFogColor(previousFogColor[0], previousFogColor[1],
                previousFogColor[2], previousFogColor[3]);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        modelViewStack.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
    }

    /**
     * 绘制一个星空图层。
     *
     * <p>星星的基准方向已经算好；这里只做“绕北天极旋转 → 地平线裁剪 / 淡入 → 投影 → 画 billboard”。
     * 相位为 0（观星静止时）会跳过旋转，避免每帧几十次多余矩阵运算。</p>
     *
     * @param layer             星空图层
     * @param buffer            顶点缓冲
     * @param viewMatrix        世界 → 视图矩阵
     * @param mvp               世界 → 裁剪空间矩阵（供屏幕坐标拾取）
     * @param rightX            相机右方向 X 分量
     * @param rightY            相机右方向 Y 分量
     * @param rightZ            相机右方向 Z 分量
     * @param up                相机上方向
     * @param clip              复用的裁剪空间向量
     * @param windowWidth       物理像素宽
     * @param windowHeight      物理像素高
     * @param ticks             游戏时间（含 partialTick），驱动闪烁
     * @param radius            虚拟天穹半径
     * @param coreSizeBase      星点核心基准大小
     * @param holdTarget        长按选中的星星（可为空）
     * @param holdProgress      长按进度
     * @param collectPick       是否把本层星点写进屏幕坐标列表
     */
    private static void renderLayer(StarFieldAnimation.Layer layer, BufferBuilder buffer,
                                    Matrix4f viewMatrix, Matrix4f mvp,
                                    float rightX, float rightY, float rightZ, Vector3f up,
                                    Vector4f clip, int windowWidth, int windowHeight,
                                    float ticks, float radius, float coreSizeBase,
                                    @Nullable StarKey holdTarget, float holdProgress,
                                    boolean collectPick, boolean spriteStyle) {
        StarFieldLayout layout = layer.layout();
        if (layout.points().isEmpty()) {
            return;
        }
        // 引路星有自己的一色（默认白），与维度配色分开——它是“我要去的地方”；
        // 普通星星的颜色在循环里按每颗星自己的维度取（单星维度会混着多个维度）
        int guidingRgb = Config.guidingColor;

        // 北天极方向（世界空间）：正北（-Z）方向、仰角 poleTiltDeg。
        // 相位随时间递减 = 星空向西转：东边的星升起、西边的星落下。
        float poleSin = (float) Math.sin(Math.toRadians(Config.starfieldPoleTiltDeg));
        float poleCos = (float) Math.cos(Math.toRadians(Config.starfieldPoleTiltDeg));
        float theta = layer.theta();
        float cosTheta = (float) Math.cos(theta);
        float sinTheta = (float) Math.sin(theta);
        boolean rotated = theta != 0.0F;
        float oneMinusCos = 1.0F - cosTheta;

        // 只有动画期间才用地平线淡入带：静止观星时不削弱布局底部的星星
        float horizonFadeSin = layer.isAnimating()
                ? (float) Math.sin(Math.toRadians(Math.max(0.5D, Config.starfieldHorizonFadeDeg)))
                : 0.0F;
        float layerAlpha = layer.alpha();
        // 演出式升落：每颗星沿“东方地平线 → 基准位置 / 基准位置 → 西方地平线”的大圆弧飞入 / 落出，
        // 而不是真实天球的整片旋转（两种模式都保留，由客户端配置切换）
        boolean ceremonial = Config.starfieldTransitionCeremonial;
        Vector3f scratch = new Vector3f();

        for (StarFieldLayout.Point point : layout.points()) {
            Vector3f base = point.baseDirection();
            float dx;
            float dy;
            float dz;
            if (ceremonial) {
                ceremonialDirection(layer, point, scratch);
                dx = scratch.x;
                dy = scratch.y;
                dz = scratch.z;
            } else if (rotated) {
                float bx = base.x;
                float by = base.y;
                float bz = base.z;
                // Rodrigues 旋转：d = B·cosθ + (P×B)·sinθ + P·(P·B)·(1-cosθ)
                float dot = poleSin * by - poleCos * bz;
                float crossX = poleSin * bz + poleCos * by;
                float crossY = -poleCos * bx;
                float crossZ = -poleSin * bx;
                dx = bx * cosTheta + crossX * sinTheta;
                dy = by * cosTheta + crossY * sinTheta + poleSin * dot * oneMinusCos;
                dz = bz * cosTheta + crossZ * sinTheta - poleCos * dot * oneMinusCos;
            } else {
                dx = base.x;
                dy = base.y;
                dz = base.z;
            }

            // 落到地平线以下的星不画、不可选：旋转把星空扫到视平线以下时它们就“落山”了
            if (dy < 0.0F) {
                continue;
            }
            float horizonAlpha = 1.0F;
            if (horizonFadeSin > 0.0F) {
                horizonAlpha = Mth.clamp(dy / horizonFadeSin, 0.0F, 1.0F);
            }
            float alpha = layerAlpha * horizonAlpha;
            if (alpha <= 0.001F) {
                continue;
            }

            float localX = dx * radius;
            float localY = dy * radius;
            float localZ = dz * radius;

            // 投影到屏幕：w > 0 表示在相机前方，才可能是“看得见、指得着”的星星
            clip.set(localX, localY, localZ, 1.0F);
            mvp.transform(clip);
            if (clip.w <= 1.0E-4F) {
                // 相机背后的星星不画也不参与拾取（以前只拦了拾取，绘制会把它投到错误位置）
                continue;
            }
            if (collectPick) {
                float screenX = ((clip.x / clip.w) * 0.5F + 0.5F) * windowWidth;
                float screenY = (0.5F - (clip.y / clip.w) * 0.5F) * windowHeight;
                StarPickClient.addFrameStar(point.star(), screenX, screenY);
            }

            // 被长按选中的星星：按进度逐渐暗淡、略微收缩，拉满时几乎消失
            boolean selected = holdTarget != null && holdTarget.equals(point.star());
            float brightness = selected
                    ? Mth.lerp(holdProgress, 1.0F, (float) Config.teleportStarMinBrightness)
                    : 1.0F;
            float selectedScale = selected ? 1.0F - 0.35F * holdProgress : 1.0F;

            // 个人忽略（灰显）的星：画暗，长按不再传送（由 StarPickClient 处理为“移除确认”）。
            // 只影响这名玩家自己的画面，星核与别人的星空照常
            if (ClientStarCache.isIgnored(point.star())) {
                brightness *= 0.35F;
            }

            // 用布局里缓存好的相位（由星核坐标散列得到），闪烁节奏稳定且每颗不同
            float phase = point.phase();
            float twinkle = 0.72F + 0.28F * Mth.sin(ticks * (point.guiding() ? 0.16F : 0.09F) + phase);
            float coreSize = coreSizeBase * (0.9F + 0.15F * Mth.sin(ticks * 0.05F + phase * 1.7F));
            if (point.guiding()) {
                coreSize *= GUIDING_STAR_SCALE;
            }
            // 颜色跟着每颗星自己的维度走（表里没有该维度就用兜底色）
            int starRgb = point.guiding()
                    ? guidingRgb
                    : Config.starColor(point.star().dimension());
            float red = ((starRgb >> 16) & 0xFF) / 255.0F;
            float green = ((starRgb >> 8) & 0xFF) / 255.0F;
            float blue = (starRgb & 0xFF) / 255.0F;

            // 外层光晕 + 内层星核，两层叠加得到星点。
            // 两种版式都走普通 alpha 混合，亮度系数（闪烁 × 亮度 × 淡入淡出）统一写进 alpha。
            float coreLight = twinkle * brightness * alpha;
            drawStarLayer(buffer, viewMatrix, rightX, rightY, rightZ, up,
                    localX, localY, localZ, coreSize * selectedScale * HALO_SCALE,
                    red, green, blue, coreLight * 0.10F, spriteStyle);
            drawStarLayer(buffer, viewMatrix, rightX, rightY, rightZ, up,
                    localX, localY, localZ, coreSize * selectedScale,
                    red, green, blue, coreLight, spriteStyle);
        }
    }

    /**
     * 演出式升落：求某颗星在当前弧线参数下的方向。
     *
     * <p>演出式固定以“观察者正北—正南视线”为天穹轴（南北水平轴，等价于赤道观测者：
     * 天极在地平线、天赤道经过正东—天顶—正西）。每颗星沿自己的纬线圈运动：入场从
     * “自己纬线与东方地平线的交点”沿纬线转到基准位置，完整退出 / 切换时的旧星空从
     * 基准位置沿同一条纬线继续向西转到地平线。不同“纬度”的星各有自己的升起方位，
     * 不会从一个点射出。</p>
     *
     * @param layer 星空图层（弧线参数 -1 = 东地平线、0 = 基准位置、1 = 西地平线）
     * @param point 星星点
     * @param out   输出方向
     */
    private static void ceremonialDirection(StarFieldAnimation.Layer layer,
                                            StarFieldLayout.Point point, Vector3f out) {
        Vector3f base = point.baseDirection();
        float arc = layer.arc();
        if (arc < 0.0F) {
            // 东升：arc 从 -1（东地平线）回到 0（基准位置），相对基准转过 riseAngle * arc
            rotateAroundNorthSouthAxis(base, point.riseAngle() * arc, out);
        } else if (arc > 0.0F) {
            // 西落：arc 从 0（基准位置）走到 1（西地平线）
            rotateAroundNorthSouthAxis(base, point.setAngle() * arc, out);
        } else {
            out.set(base);
        }
    }

    /**
     * 绕“南北水平轴”（世界 Z 轴）旋转。
     *
     * <p>绕 +Z 正向旋转会把正东（+X）转向天顶（+Y）再转向正西（−X），正是东升西落的方向；
     * 视角的南北轴就是世界 Z 轴（北 = −Z、南 = +Z），所以这里只需绕 Z 轴转即可。</p>
     *
     * @param vector 待旋转的方向
     * @param angle  旋转角（弧度，正值 = 东 → 天顶 → 西）
     * @param out    输出方向
     */
    private static void rotateAroundNorthSouthAxis(Vector3f vector, float angle, Vector3f out) {
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        out.set(vector.x * cos - vector.y * sin,
                vector.x * sin + vector.y * cos,
                vector.z);
    }

    /**
     * 画一层星点（外层光晕或内层核心）。
     *
     * <p>两种版式的颜色语义一致：都走普通 alpha 混合，RGB 保持星星本色、亮度就是 alpha
     * （精灵版的形状与衰减由贴图 alpha 给）。</p>
     *
     * @param colorR       星星颜色（红）
     * @param colorG       星星颜色（绿）
     * @param colorB       星星颜色（蓝）
     * @param light        亮度系数（闪烁 × 亮度 × 淡入淡出）
     * @param spriteStyle  是否精灵版式
     */
    private static void drawStarLayer(BufferBuilder buffer, Matrix4f view,
                                      float rightX, float rightY, float rightZ, Vector3f up,
                                      float centerX, float centerY, float centerZ,
                                      float halfSize, float colorR, float colorG, float colorB,
                                      float light, boolean spriteStyle) {
        // 亮度只写进 alpha：精灵版改走普通 alpha 混合后再乘进 RGB，会让星点在亮天空下
        // 双重变暗，颜色也不再是星星本色。
        pushQuad(buffer, view, rightX, rightY, rightZ, up,
                centerX, centerY, centerZ, halfSize, colorR, colorG, colorB, light, spriteStyle);
    }

    /**
     * 推一个面向相机的正方形（billboard）。
     *
     * <p>精灵版式带 UV（顶点格式 POSITION_TEX_COLOR），方块版式不带（顶点格式
     * POSITION_COLOR）——顶点元素顺序必须与顶点格式一致，多写一个 uv 会让整个
     * 顶点缓冲错位，所以这里按版式分开推。</p>
     *
     * @param spriteStyle 是否精灵版式（决定推不推 UV）
     */
    private static void pushQuad(BufferBuilder buffer, Matrix4f view,
                                  float rightX, float rightY, float rightZ, Vector3f up,
                                  float centerX, float centerY, float centerZ,
                                  float halfSize, float red, float green, float blue, float alpha,
                                  boolean spriteStyle) {
        float offsetRightX = rightX * halfSize;
        float offsetRightY = rightY * halfSize;
        float offsetRightZ = rightZ * halfSize;
        float offsetUpX = up.x * halfSize;
        float offsetUpY = up.y * halfSize;
        float offsetUpZ = up.z * halfSize;

        // 四个角；顶点顺序不影响可见性（已关闭背面剔除）。
        // UV 与四角一一对应。精灵是中心对称的，所以贴图正反 / 上下翻转都看不出来，
        // 这里按「左下 (0,0)、右下 (1,0)、右上 (1,1)、左上 (0,1)」配即可。
        pushVertex(buffer, view,
                centerX - offsetRightX + offsetUpX, centerY - offsetRightY + offsetUpY,
                centerZ - offsetRightZ + offsetUpZ, 0.0F, 0.0F, red, green, blue, alpha, spriteStyle);
        pushVertex(buffer, view,
                centerX + offsetRightX + offsetUpX, centerY + offsetRightY + offsetUpY,
                centerZ + offsetRightZ + offsetUpZ, 1.0F, 0.0F, red, green, blue, alpha, spriteStyle);
        pushVertex(buffer, view,
                centerX + offsetRightX - offsetUpX, centerY + offsetRightY - offsetUpY,
                centerZ + offsetRightZ - offsetUpZ, 1.0F, 1.0F, red, green, blue, alpha, spriteStyle);
        pushVertex(buffer, view,
                centerX - offsetRightX - offsetUpX, centerY - offsetRightY - offsetUpY,
                centerZ - offsetRightZ - offsetUpZ, 0.0F, 1.0F, red, green, blue, alpha, spriteStyle);
    }

    /**
     * 推一个顶点。精灵版式补 UV，方块版式不补（它的顶点格式里没有 TEX 元素）。
     */
    private static void pushVertex(BufferBuilder buffer, Matrix4f view,
                                   float x, float y, float z, float u, float v,
                                   float red, float green, float blue, float alpha,
                                   boolean spriteStyle) {
        VertexConsumer consumer = buffer.vertex(view, x, y, z);
        if (spriteStyle) {
            consumer.uv(u, v);
        }
        consumer.color(red, green, blue, alpha).endVertex();
    }
}
