package com.glasstarnight.starwardhearth.block;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的方块实体类型注册类。
 *
 * <p>方块实体类型的注册必须晚于对应方块，因此主类中要保证
 * {@link ModBlocks#register(IEventBus)} 先于本类的 register 调用。</p>
 */
public final class ModBlockEntities {

    /** 方块实体类型延迟注册器。 */
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, StarwardHearth.MOD_ID);

    /**
     * 星核方块实体类型，绑定到 {@link ModBlocks#STAR_CORE}。
     */
    public static final RegistryObject<BlockEntityType<StarCoreBlockEntity>> STAR_CORE =
            BLOCK_ENTITIES.register("star_core",
                    () -> BlockEntityType.Builder.of(StarCoreBlockEntity::new, ModBlocks.STAR_CORE.get()).build(null));

    /**
     * 锁定成员方块实体类型，绑定到 {@link ModBlocks#LOCKED_MEMBER}。
     */
    public static final RegistryObject<BlockEntityType<LockedMemberBlockEntity>> LOCKED_MEMBER =
            BLOCK_ENTITIES.register("locked_member",
                    () -> BlockEntityType.Builder.of(LockedMemberBlockEntity::new, ModBlocks.LOCKED_MEMBER.get()).build(null));

    /**
     * 星锚方块实体类型，绑定到 {@link ModBlocks#STAR_ANCHOR}。
     *
     * <p>它不存任何数据，只借 {@code onLoad} 在区块读档后按当前配置重新校准 ticket
     * （见 {@link StarAnchorBlockEntity}）。</p>
     */
    public static final RegistryObject<BlockEntityType<StarAnchorBlockEntity>> STAR_ANCHOR =
            BLOCK_ENTITIES.register("star_anchor",
                    () -> BlockEntityType.Builder.of(StarAnchorBlockEntity::new, ModBlocks.STAR_ANCHOR.get()).build(null));

    /** 工具类，禁止实例化。 */
    private ModBlockEntities() {
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
    }
}
