package com.glasstarnight.starwardhearth.recipe;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 本模组的**配方序列化器**注册类。
 *
 * <p>与物品 / 方块注册同样的规矩：定义留在这里，主类只调用 {@link #register(IEventBus)}。
 * 普通合成配方（原版 JSON 能表达的）不需要注册任何东西，只有
 * {@link MirrorRechargeRecipe} 这种要读写输入物品 NBT 的特殊配方才需要有序列化器。</p>
 */
public final class ModRecipes {

    /** 配方序列化器延迟注册器。 */
    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, StarwardHearth.MOD_ID);

    /**
     * 观星镜回炉：一面镜子 + 一叠星尘 → 同一面镜子（充能补上去，绑定不丢）。
     *
     * <p>复用原版 {@link SimpleCraftingRecipeSerializer}，因此 JSON 里只需要写
     * {@code {"type": "starwardhearth:mirror_recharge", "category": "misc"}}，
     * 匹配与产出全部在 {@link MirrorRechargeRecipe} 里。</p>
     */
    public static final RegistryObject<RecipeSerializer<?>> MIRROR_RECHARGE =
            SERIALIZERS.register("mirror_recharge",
                    () -> new SimpleCraftingRecipeSerializer<>(MirrorRechargeRecipe::new));

    /** 工具类，禁止实例化。 */
    private ModRecipes() {
    }

    /**
     * 将本类的延迟注册器挂到模组事件总线上。
     *
     * @param modEventBus 模组事件总线（由主类在构造时传入）
     */
    public static void register(IEventBus modEventBus) {
        SERIALIZERS.register(modEventBus);
    }
}
