package com.glasstarnight.starwardhearth.effect;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的状态效果注册类（DeferredRegister，主类只调用 {@link #register(IEventBus)}）。
 *
 * <p>目前三个：</p>
 * <ul>
 *     <li><b>星云滑行</b>（{@code nebula_glide}）——引路星「高空」落点方式的产物，
 *         玩家以流星形态竖直缓降，按下蹲键可以主动解除并免疫那一次坠落伤害；</li>
 *     <li><b>重力絮乱</b>（{@code gravity_disorder}）——引星失谐（不规范传送）的惩罚，
 *         效果本体留空，只有存在标记 / 图标 / 计时；扣血与虚弱是可选的旧惩罚，
 *         默认都不给；</li>
 *     <li><b>失谐余温</b>（{@code dissonance_afterglow}）——引星失谐后累积的状态，
 *         等级（amplifier）越高下次失谐按基础比例扣得越多，自然到期后逐级退去。</li>
 * </ul>
 */
public final class ModEffects {

    /** 状态效果延迟注册器，命名空间取自模组 ID。 */
    private static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, StarwardHearth.MOD_ID);

    /**
     * 星云滑行：引路星高空投放后获得的“流星形态”标记。
     *
     * <p>效果本身只负责“存在、显示图标、计时”，真正的下坠限速、落地结算与坠落免疫都在
     * {@code event/MeteorFormHandler} 里做——原因见 {@link NebulaGlideEffect} 的类注释。</p>
     */
    public static final RegistryObject<MobEffect> NEBULA_GLIDE =
            EFFECTS.register("nebula_glide", NebulaGlideEffect::new);

    /**
     * 重力絮乱：引星失谐（不规范传送）给玩家的负面状态。
     *
     * <p>时长由 {@code stargazing.teleport.gravityDisorderSeconds} 决定（默认 0 = 关闭），
     * 幅度由 {@code stargazing.teleport.gravityDisorderRandomPercent} 决定（默认 ±50%）。
     * 效果本身仍只负责标记、图标与计时；随机倍率、同步、本地补速度分别在
     * {@code event/GravityDisorderHandler} 与 {@code client/GravityDisorderClient}。</p>
     */
    public static final RegistryObject<MobEffect> GRAVITY_DISORDER =
            EFFECTS.register("gravity_disorder", GravityDisorderEffect::new);

    /**
     * 失谐余温：引星失谐后获得的累积状态（默认开启，时长由配置决定）。
     *
     * <p>等级由 {@code amplifier} 表示（0 = I 级，不封顶）；效果本体只负责标记、图标与
     * 计时。扣血与升级在 {@code StarTeleportHandler#applyDissonance}，到期降级在
     * {@code event/DissonanceAfterglowHandler}。</p>
     */
    public static final RegistryObject<MobEffect> DISSONANCE_AFTERGLOW =
            EFFECTS.register("dissonance_afterglow", DissonanceAfterglowEffect::new);

    /** 工具类，禁止实例化。 */
    private ModEffects() {
    }

    /**
     * 把状态效果延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        EFFECTS.register(modEventBus);
    }
}
