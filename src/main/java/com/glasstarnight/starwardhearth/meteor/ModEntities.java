package com.glasstarnight.starwardhearth.meteor;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的实体类型注册类。
 *
 * <p>与物品 / 方块注册一样，DeferredRegister 只在本类中出现，主类仅调用
 * {@link #register(IEventBus)}，遵循“模块化注册”规范。</p>
 */
public final class ModEntities {

    /** 实体类型延迟注册器，命名空间取自模组 ID。 */
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, StarwardHearth.MOD_ID);

    /**
     * 流星：从高空俯冲而下的发光投掷物。
     *
     * <p>属性说明：</p>
     * <ul>
     *     <li>碰撞箱 0.5 × 0.5（本体渲染成约半格大小的星芒面片）；</li>
     *     <li>{@code MISC}：非生物类目，不参与刷怪；</li>
     *     <li>{@code fireImmune}：流星本体免火（穿过岩浆湖上空时不会被“烧掉”的
     *         表现处理干扰——本实体不走伤害流程，这一条主要是语义保险）；</li>
     * <li>{@code clientTrackingRange(128)}：流星从落点上方约 64 格、水平约 36~60 格外
     *         斜掠而来，起点离玩家最远约 125 格，追踪范围必须足够大，否则远处的玩家
     *         要等流星飞近了才能看到；</li>
     * <li>{@code updateInterval(1)}：每刻同步位置——流星速度较快，位置同步
     *     欠采样会让尾迹看起来一顿一顿。</li>
     * </ul>
     */
    public static final RegistryObject<EntityType<MeteorEntity>> METEOR =
            ENTITIES.register("meteor", () -> EntityType.Builder
                    .<MeteorEntity>of(MeteorEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .fireImmune()
                    .clientTrackingRange(128)
                    .updateInterval(1)
                    .build("meteor"));

    /** 工具类，禁止实例化。 */
    private ModEntities() {
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        ENTITIES.register(modEventBus);
    }
}
