package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.meteor.MeteorEntity;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 流星实体渲染器：**身前一颗软边彗核 + 身后一条渐隐的光带**，两层都是加色发光。
 *
 * <p><b>为什么本体不再自转</b>：原来那张八芒像素画靠 4°/tick 绕视线轴转，转起来
 * 只会让硬边像素画发抖（作者反馈的"亮白的闪烁"）。现在本体是**软边光斑**、叠在
 * 天空上，转不转都看不出差别，所以改成**两秒一个周期的明暗呼吸**——活着，但不发抖。</p>
 *
 * <p><b>本体为什么改成加色</b>：alpha 裁剪的硬边让亮部像一张贴纸；加色混合
 * （{@code GL_ONE, GL_ONE}）是把它当成"光"往天上加，边缘自然化开、没有阶梯。
 * 代价是加色不吃 alpha，所以衰减必须写在 RGB 里（贴图里 RGB = 颜色 × 衰减）。</p>
 *
 * <p><b>本体为什么朝飞行方向偏</b>：贴图里的彗核前沿朝 +X，渲染时把面片转到
 * **速度方向在屏幕上的投影角**——于是本体本身就带着"正在往前钻"的意思，
 * 和身后的光带一起把方向说清楚。</p>
 *
 * <p><b>光带为什么不是 billboard</b>：朝向摄像机的面片没法表达轨迹方向（这也是
 * 早前「在贴图里画拖尾」那条路的死路——billboard 里画的方向在斜飞时必然对不上）。
 * 光带改成**不朝相机**的四边形：长轴对齐速度方向，短轴取「同时垂直于速度与视线」
 * 的方向，于是无论玩家从哪个角度看，看到的都是一条指着运动方向的痕，而不是侧看
 * 就消失的一条线。</p>
 */
public class MeteorRenderer extends EntityRenderer<MeteorEntity> {

    /** 彗核贴图（64×64，软边光斑，见 drawing/draw_meteor.py）。 */
    private static final ResourceLocation TEXTURE = new ResourceLocation(
            StarwardHearth.MOD_ID, "textures/entity/meteor.png");

    /** 光带贴图（128×32，软边渐隐，见 drawing/draw_meteor.py）。 */
    private static final ResourceLocation TRAIL_TEXTURE = new ResourceLocation(
            StarwardHearth.MOD_ID, "textures/entity/meteor_trail.png");

    /**
     * 加色混合的渲染状态（{@code GL_ONE, GL_ONE}）。
     *
     * <p>为什么不用 {@code entityTranslucent}：alpha 混合是把颜色和背景「搅在一起」
     * ——夜空上的半透明金会被背景压成灰黄，看着发脏。光是叠加的，加色才立得住。</p>
     */
    private static final RenderStateShard.TransparencyStateShard ADDITIVE_BLEND =
            new RenderStateShard.TransparencyStateShard("starwardhearth_additive",
                    () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE,
                                GlStateManager.DestFactor.ONE);
                    },
                    () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    });

    /**
     * 流星本体的渲染类型：**加色混合**（{@code GL_ONE, GL_ONE}）+ 软边光斑。
     *
     * <p>顶点格式必须与着色器的属性顺序对上（{@code position_tex_color} 声明的是
     * Position / UV0 / Color），所以用 {@code POSITION_TEX_COLOR}；用 NEW_ENTITY 会让
     * 着色器把颜色当 UV 读，采样全乱——整条光带会直接看不见，而且不报错。</p>
     */
    private static final RenderType HEAD_RENDER_TYPE = RenderType.create("starwardhearth_meteor_head",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 256, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(TEXTURE, false, false))
                    .setTransparencyState(ADDITIVE_BLEND)
                    .setCullState(new RenderStateShard.CullStateShard(false))
                    .setLightmapState(new RenderStateShard.LightmapStateShard(true))
                    .setOverlayState(new RenderStateShard.OverlayStateShard(false))
                    .setWriteMaskState(new RenderStateShard.WriteMaskStateShard(true, true))
                    .createCompositeState(false));

    /** 光带的渲染类型：同样加色混合（光是叠加的，不是和背景搅在一起的）。 */
    private static final RenderType TRAIL_RENDER_TYPE = RenderType.create("starwardhearth_meteor_trail",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 256, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(TRAIL_TEXTURE, false, false))
                    .setTransparencyState(ADDITIVE_BLEND)
                    .setCullState(new RenderStateShard.CullStateShard(false))
                    .setLightmapState(new RenderStateShard.LightmapStateShard(true))
                    .setOverlayState(new RenderStateShard.OverlayStateShard(false))
                    .setWriteMaskState(new RenderStateShard.WriteMaskStateShard(true, true))
                    .createCompositeState(false));

    /** 彗核面片边长（格）：软光斑要比原来的硬边星芒大一点才够醒目。 */
    private static final float SCALE = 0.9F;

    /** 呼吸周期（tick）：两秒一个来回。 */
    private static final float PULSE_PERIOD_TICKS = 40.0F;

    /** 呼吸的最低亮度：再暗就像要灭掉了。 */
    private static final float PULSE_MIN = 0.78F;

    /** 光带长度（格）：拖在流星身后的一段痕。 */
    private static final float TRAIL_LENGTH = 8.0F;

    /**
     * 光带半宽（格）：最宽处（靠头部）的半径。
     *
     * <p>刻意比彗核本体窄一点——光带是**从彗核后面甩出来的痕**，比核还宽就变成
     * 一块横板了。</p>
     */
    private static final float TRAIL_HALF_WIDTH = 0.20F;

    /** 光带头端相对实体位置的前伸量（格）：探进彗核的轮廓里，两层才接得上。 */
    private static final float TRAIL_ROOT_OFFSET = 0.15F;

    /** 光带整体往摄像机后方退的距离（格）：让彗核压住光带根部（软片共面会互相闪烁）。 */
    private static final float TRAIL_DEPTH_OFFSET = 0.03F;

    /**
     * 构造渲染器（原版以 {@code Context} 调用）。
     *
     * @param context 原版提供的渲染上下文
     */
    public MeteorRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    /**
     * 返回彗核贴图（实体渲染器接口要求；本渲染器只采样这一张）。
     *
     * @param entity 流星实体
     * @return 彗核贴图
     */
    @Override
    public ResourceLocation getTextureLocation(MeteorEntity entity) {
        return TEXTURE;
    }

    /**
     * 每帧渲染：先画身后的光带（世界空间），再画身前的彗核（billboard + 朝向飞行方向）。
     *
     * @param entity        流星实体
     * @param entityYaw     实体偏航角（本渲染不使用，彗核没有朝向语义）
     * @param partialTick   部分 tick
     * @param poseStack     姿态栈（已平移到实体渲染原点）
     * @param buffer        顶点缓冲源
     * @param packedLight   环境光照（两层都是加色发光，不使用）
     */
    @Override
    public void render(MeteorEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        Vec3 motion = entity.getDeltaMovement();
        double speed = motion.length();
        // 速度被外部清零时没有方向可言（光带与朝向都无从谈起）
        Vec3 dir = speed > 1.0E-4D ? motion.scale(1.0D / speed) : null;
        Vec3 toCamera = cameraDirection(entity);

        // 光带先画：它是世界空间的四边形，不能吃彗核那次 billboard 旋转
        this.renderTrail(entity, dir, toCamera, poseStack, buffer);

        if (dir != null) {
            // 彗核：正对摄像机，再转到速度方向在屏幕上的投影角
            poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
            poseStack.mulPose(Axis.ZP.rotationDegrees(headingAngle(dir, toCamera)));
            poseStack.scale(SCALE, SCALE, SCALE);
            this.renderHead(entity, partialTick, poseStack, buffer);
        }

        poseStack.popPose();
    }

    /**
     * 画彗核本体：一枚朝向摄像机的软边光斑，亮度按两秒一个周期呼吸。
     *
     * @param entity      流星实体
     * @param partialTick 部分 tick
     * @param poseStack   姿态栈（已转到朝向摄像机并缩放）
     * @param buffer      顶点缓冲源
     */
    private void renderHead(MeteorEntity entity, float partialTick,
                             PoseStack poseStack, MultiBufferSource buffer) {
        // 软光斑要线性过滤：默认最近邻会把渐变拉成台阶
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(TEXTURE);
        if (texture != null) {
            texture.setFilter(true, false);
        }
        VertexConsumer consumer = buffer.getBuffer(HEAD_RENDER_TYPE);
        Matrix4f matrix = poseStack.last().pose();
        // 呼吸：亮度在 [PULSE_MIN, 1] 之间来回。顶点色在加色下就是「往天上加多少」
        float pulse = PULSE_MIN + (1.0F - PULSE_MIN)
                * (0.5F + 0.5F * Mth.cos((entity.tickCount + partialTick)
                * (float) (Math.PI * 2.0D / PULSE_PERIOD_TICKS)));
        int level = Math.round(pulse * 255.0F);

        headVertex(consumer, matrix, -0.5F, 0.5F, 0.0F, 0.0F, level);
        headVertex(consumer, matrix, 0.5F, 0.5F, 1.0F, 0.0F, level);
        headVertex(consumer, matrix, 0.5F, -0.5F, 1.0F, 1.0F, level);
        headVertex(consumer, matrix, -0.5F, -0.5F, 0.0F, 1.0F, level);
    }

    /**
     * 画流星身后的光带。
     *
     * <p>长轴对齐速度方向（流星是匀速直线实体，方向从头到尾不变），短轴取
     * 「同时垂直于速度与视线」的方向——这样无论从哪个角度看，光带都是正对观众的，
     * 而不是侧面看就缩成一条线。</p>
     *
     * @param entity    流星实体
     * @param dir       速度方向（已归一化；为 null 表示速度为零，不画）
     * @param toCamera  「实体 → 相机」的方向
     * @param poseStack 姿态栈（已平移到实体渲染原点）
     * @param buffer    顶点缓冲源
     */
    private void renderTrail(MeteorEntity entity, Vec3 dir, Vec3 toCamera,
                             PoseStack poseStack, MultiBufferSource buffer) {
        if (!Config.meteorTrailRibbonEnabled || dir == null) {
            return;
        }
        Vec3 side = dir.cross(toCamera);
        if (side.lengthSqr() < 1.0E-6D) {
            // 视线与飞行方向几乎重合（流星正朝你飞来或正飞走）：随便取一个垂直方向兜底
            side = dir.cross(new Vec3(0.0D, 1.0D, 0.0D));
            if (side.lengthSqr() < 1.0E-6D) {
                side = dir.cross(new Vec3(1.0D, 0.0D, 0.0D));
            }
        }
        side = side.normalize();

        // 整条光带往摄像机后方退一点点：两层都是软片，共面会互相闪烁
        Vec3 back = toCamera.normalize().scale(-TRAIL_DEPTH_OFFSET);
        Vec3 head = dir.scale(TRAIL_ROOT_OFFSET).add(back);
        Vec3 tail = dir.scale(-TRAIL_LENGTH).add(back);
        Vec3 half = side.scale(TRAIL_HALF_WIDTH);

        // 光带必须线性过滤：默认的最近邻会把渐变拉成台阶，而光带本来就是柔的东西
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(TRAIL_TEXTURE);
        if (texture != null) {
            texture.setFilter(true, false);
        }

        VertexConsumer consumer = buffer.getBuffer(TRAIL_RENDER_TYPE);
        Matrix4f matrix = poseStack.last().pose();

        // 四个角：u = 0 尾端 / 1 头端（贴图的长轴就是飞行方向），v 横跨光带
        trailVertex(consumer, matrix, tail.add(half), 0.0F, 0.0F);
        trailVertex(consumer, matrix, head.add(half), 1.0F, 0.0F);
        trailVertex(consumer, matrix, head.subtract(half), 1.0F, 1.0F);
        trailVertex(consumer, matrix, tail.subtract(half), 0.0F, 1.0F);
    }

    /**
     * 「实体 → 相机」的方向。
     *
     * <p>1.20.1 的 {@code Camera} 不给看方向（没有 getLookDirection / getRotation），
     * 所以用相机位置减实体位置；它与视线共线，对「光带朝哪边展开」「彗核转到哪」这两
     * 件事是等价的。</p>
     *
     * @param entity 流星实体
     * @return 指向相机的单位向量
     */
    private static Vec3 cameraDirection(MeteorEntity entity) {
        Vec3 toCamera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                .subtract(entity.position());
        if (toCamera.lengthSqr() < 1.0E-8D) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }
        return toCamera.normalize();
    }

    /**
     * 速度方向在屏幕上的角度（度）：用来把彗核转到「正在往前钻」的方向。
     *
     * <p>做法：把速度方向投影到屏幕平面（去掉沿视线的那一份），再量它相对
     * 相机右方向偏了多少度。billboard 之后面片的局部 +X 就是相机右、+Y 是相机上，
     * 所以绕 Z 转这个角度即可。速度正对视线时投影退化，随便转。</p>
     *
     * @param dir      速度方向（已归一化）
     * @param toCamera 「实体 → 相机」的方向
     * @return 角度（度，绕面片局部 Z 轴，正方向为屏幕上的逆时针）
     */
    private static float headingAngle(Vec3 dir, Vec3 toCamera) {
        Vec3 look = toCamera.scale(-1.0D);              // 相机看出去的方向
        Vec3 right = look.cross(new Vec3(0.0D, 1.0D, 0.0D));
        if (right.lengthSqr() < 1.0E-6D) {
            right = look.cross(new Vec3(1.0D, 0.0D, 0.0D));
        }
        right = right.normalize();
        Vec3 up = right.cross(look).normalize();
        Vec3 flat = dir.subtract(look.scale(dir.dot(look)));   // 速度在屏幕平面上的投影
        if (flat.lengthSqr() < 1.0E-8D) {
            return 0.0F;
        }
        flat = flat.normalize();
        return (float) Math.toDegrees(Math.atan2(flat.dot(up), flat.dot(right)));
    }

    /**
     * 提交光带的一个顶点。
     *
     * <p>只推位置 / UV / 颜色三项——光带用的顶点格式是 {@code POSITION_TEX_COLOR}
     * （Position / TEX / COLOR），没有光照与法线元素，多推就会把顶点数据写歪。
     * 推的顺序也必须与格式里的元素顺序一致。</p>
     *
     * @param consumer 顶点缓冲
     * @param matrix   当前姿态矩阵
     * @param pos      顶点位置（相对实体渲染原点）
     * @param u        贴图 U（0 = 尾端，1 = 头端）
     * @param v        贴图 V（横跨光带）
     */
    private static void trailVertex(VertexConsumer consumer, Matrix4f matrix,
                                    Vec3 pos, float u, float v) {
        consumer.vertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z)
                .uv(u, v)
                .color(255, 255, 255, 255)
                .endVertex();
    }

    /**
     * 提交彗核的一个顶点。
     *
     * <p>同样是「位置 → UV → 颜色」三项；颜色通道在加色下就是亮度（呼吸靠它）。</p>
     *
     * @param consumer 顶点缓冲
     * @param matrix   当前姿态矩阵
     * @param x        局部 X（-0.5 ~ 0.5）
     * @param y        局部 Y（-0.5 ~ 0.5，向上为正）
     * @param u        贴图 U
     * @param v        贴图 V
     * @param level    亮度等级（0~255）
     */
    private static void headVertex(VertexConsumer consumer, Matrix4f matrix,
                                   float x, float y, float u, float v, int level) {
        consumer.vertex(matrix, x, y, 0.0F)
                .uv(u, v)
                .color(level, level, level, 255)
                .endVertex();
    }
}
