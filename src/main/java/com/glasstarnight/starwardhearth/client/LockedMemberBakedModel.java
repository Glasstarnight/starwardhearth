package com.glasstarnight.starwardhearth.client;

import com.glasstarnight.starwardhearth.block.LockedMemberBlock;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.data.ModelData;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 动态模型探针：让锁定成员方块走「区块网格 + 按原方块委派」的渲染路径。
 *
 * <p>与 {@link LockedMemberBlockRenderer}（BER）相比，这条路径的方块几何进入 section VBO，
 * 因此渲染距离、遮挡剔除、区块批处理都与普通方块一致。它只在系统属性
 * {@code -Dstarwardhearth.dynamicModel=true} 时被注册进模型烘焙结果。</p>
 *
 * <p><b>降级</b>：读不到 model data（烘焙早于数据包 / 渲染器不传）时委派给原始模型
 * （锁定方块自己的星核激活贴图），所以最差情况是「统一外观」，不会隐形。</p>
 */
public class LockedMemberBakedModel implements BakedModel {

    /** 日志。 */
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 只打一次「是否拿到 model data」的探针日志，避免每帧刷屏。 */
    private static final AtomicBoolean LOGGED = new AtomicBoolean();

    /** 包装前的原始模型（锁定方块自己的外观），用于降级。 */
    private final BakedModel fallback;

    /**
     * 构造。
     *
     * @param fallback 包装前的原始模型
     */
    public LockedMemberBakedModel(BakedModel fallback) {
        this.fallback = fallback;
    }

    /**
     * 原版三参重载：烘焙阶段可能走到这里，直接委派原始模型。
     *
     * @param state 方块状态
     * @param side  面
     * @param rand  随机源
     * @return 原始模型的 quad
     */
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return fallback.getQuads(state, side, rand);
    }

    /**
     * Forge 重载：区块网格烘焙时读 model data 并委派原方块模型。
     *
     * @param state      锁定方块自己的状态
     * @param side       面
     * @param rand       随机源
     * @param data       渲染器传进来的 model data
     * @param renderType 渲染层
     * @return 原方块模型的 quad；没有 model data 时返回原始模型
     */
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        BlockState original = data.get(LockedMemberBlock.ORIGINAL_STATE);
        if (original == null) {
            logProbeResult(false);
            return fallback.getQuads(state, side, rand, ModelData.EMPTY, renderType);
        }
        logProbeResult(true);
        BakedModel target = Minecraft.getInstance().getBlockRenderer().getBlockModel(original);
        return target.getQuads(original, side, rand, ModelData.EMPTY, renderType);
    }

    /**
     * 按原方块决定渲染层：玻璃 / 冰是 translucent、树叶是 cutout，硬编码 solid 会画错。
     *
     * @param state 锁定方块状态
     * @param rand  随机源
     * @param data  模型数据
     * @return 该方块应进入的 chunk 渲染层
     */
    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        BlockState original = data.get(LockedMemberBlock.ORIGINAL_STATE);
        if (original == null) {
            return ChunkRenderTypeSet.of(RenderType.solid());
        }
        return ChunkRenderTypeSet.of(ItemBlockRenderTypes.getChunkRenderType(original));
    }

    /**
     * 粒子贴图跟随原方块，否则破坏时的碎屑是锁定方块自己的贴图。
     *
     * @param data 模型数据
     * @return 原方块的粒子贴图
     */
    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        BlockState original = data.get(LockedMemberBlock.ORIGINAL_STATE);
        if (original == null) {
            return fallback.getParticleIcon();
        }
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(original).getParticleIcon();
    }

    /**
     * 边界观察日志：只打一次，回答「渲染器到底有没有把 model data 传进来」。
     *
     * <p>走 debug 级（项目日志约定）：正常运行时不需要它刷日志，排查渲染异常时
     * 打开 debug 就能一眼看出是「没传数据」还是「传了但模型不对」。</p>
     *
     * @param received 是否收到原方块状态
     */
    private static void logProbeResult(boolean received) {
        if (LOGGED.compareAndSet(false, true)) {
            LOGGER.debug("[StarwardHearth] 动态模型探针：getQuads {} model data",
                    received ? "收到" : "未收到");
        }
    }

    @Override
    public boolean useAmbientOcclusion() {
        return true;
    }

    @Override
    public boolean isGui3d() {
        return fallback.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return fallback.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return fallback.getParticleIcon();
    }

    @Override
    public ItemOverrides getOverrides() {
        return fallback.getOverrides();
    }

    @Override
    public ItemTransforms getTransforms() {
        return fallback.getTransforms();
    }
}
