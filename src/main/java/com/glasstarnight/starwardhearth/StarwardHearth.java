package com.glasstarnight.starwardhearth;

import com.glasstarnight.starwardhearth.block.ModBlockEntities;
import com.glasstarnight.starwardhearth.block.ModBlocks;
import com.glasstarnight.starwardhearth.bridge.ApiInstaller;
import com.glasstarnight.starwardhearth.client.LockedMemberBlockRenderer;
import com.glasstarnight.starwardhearth.client.LockedMemberBakedModel;
import com.glasstarnight.starwardhearth.block.LockedMemberBlock;
import com.glasstarnight.starwardhearth.client.MeteorRenderer;
import com.glasstarnight.starwardhearth.chunk.StarAnchorTickets;
import com.glasstarnight.starwardhearth.client.config.StarwardConfigHooks;
import com.glasstarnight.starwardhearth.compat.CarryOnCompat;
import com.glasstarnight.starwardhearth.creativetab.ModCreativeTabs;
import com.glasstarnight.starwardhearth.effect.ModEffects;
import com.glasstarnight.starwardhearth.flavor.FlavorLoader;
import com.glasstarnight.starwardhearth.item.ModItems;
import com.glasstarnight.starwardhearth.meteor.ModEntities;
import com.glasstarnight.starwardhearth.multiblock.StructureRecipeLoader;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.recipe.ModRecipes;
import com.glasstarnight.starwardhearth.stat.ModStats;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(StarwardHearth.MOD_ID)
public class StarwardHearth
{
    // Define mod id in a common place for everything to reference（在一个公共位置定义模组 ID，供所有内容引用
    public static final String MOD_ID = "starwardhearth";
    // Directly reference a slf4j logger（直接引用一个 slf4j 日志记录器
    private static final Logger LOGGER = LogUtils.getLogger();

    public StarwardHearth(FMLJavaModLoadingContext context)
    {
        IEventBus modEventBus = context.getModEventBus();

        // 对外 API 桥：内置原语来源与领域查询实现必须先于任何外部模组使用 API 就绪
        ApiInstaller.install();

        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // 软依赖兼容：若安装了 Carry On（搬运），在其处理阶段前把本模组受保护方块加入它的黑名单
        modEventBus.addListener(this::onInterModEnqueue);

        // 注册本模组的内容：定义都在各自的 ModXXX 类中，主类只负责调用（符合模块化注册规范）
        // 顺序要求：方块先于物品（BlockItem 依赖方块），方块实体类型与创造栏位最后
        ModBlocks.register(modEventBus);
        ModItems.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModEntities.register(modEventBus);
        ModEffects.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        // 配方序列化器：观星镜回炉这类要读写输入物品 NBT 的特殊配方（普通 JSON 配配方不需要注册）
        ModRecipes.register(modEventBus);
        // 原版统计项：自定义统计键注册到 custom 统计表，玩家行为计数走 player.awardStat
        ModStats.register(modEventBus);

        // 把主类本身注册到 Forge 事件总线（onServerStarting 等）
        MinecraftForge.EVENT_BUS.register(this);

        // 注册配置：Forge 据此生成 / 读取 config/starwardhearth-common.toml
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // 客户端专属：把本模组的配置界面挂到“模组列表 → 配置”按钮上。
        // 用 DistExecutor 包一层，保证专用服务器不会去加载客户端类（StarwardConfigHooks）
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> StarwardConfigHooks.registerConfigScreen(context));
    }

    private void commonSetup(final FMLCommonSetupEvent event)
    {
        LOGGER.info("[StarwardHearth] 公共初始化");

        // 注册网络消息（星空同步、传送请求、改名、传送特效），网络类封装在 network 包内，主类只负责调用
        // FMLCommonSetupEvent 可能并行执行，用 enqueueWork 回到主线程再注册通道
        // 星锚的强制加载校验回调也必须在主线程注册（Forge 文档要求），与网络初始化共用一次入队
        event.enqueueWork(() -> {
            ModNetwork.register();
            StarAnchorTickets.register();
        });
    }

    /**
     * 模组间通信入队阶段：向 Carry On 发送 IMC 消息，把星核 / 锁定成员方块加入它的搬运黑名单。
     *
     * <p>这里是 Forge IMC 的标准发送时机（{@code InterModEnqueueEvent}）；Carry On 会在
     * 后续的 {@code InterModProcessEvent} 统一处理并写入其 {@code FORBIDDEN_TILES} 集合。
     * 未安装 Carry On 时 {@code CarryOnCompat#registerBlacklist()} 是空操作。</p>
     *
     * @param event IMC 入队事件
     */
    private void onInterModEnqueue(final InterModEnqueueEvent event)
    {
        CarryOnCompat.registerBlacklist();
    }

    /**
     * 注册多方块结构配方加载器。
     *
     * <p>数据包（含玩家 {@code datapacks/}）重载时，加载器会扫描所有命名空间下
     * {@code multiblock/*.json} 并缓存成配方列表，供结构判定与解除使用。</p>
     *
     * @param event Forge 的重载监听器注册事件
     */
    @SubscribeEvent
    public void onAddReloadListener(AddReloadListenerEvent event)
    {
        event.addListener(StructureRecipeLoader.INSTANCE);
        // 风味星核：数据包 flavors/*.json 的加载器，与结构配方同样 /reload 生效
        event.addListener(FlavorLoader.INSTANCE);
    }

    // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
    @Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents
    {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event)
        {
            // 客户端初始化目前没有额外动作，保留监听器以便将来挂客户端初始化的钩子
        }

        /**
         * 注册方块实体渲染器：把锁定成员方块画成它「被锁定前」的原方块外观。
         *
         * @param event 渲染器注册事件（客户端专属）
         */
        @SubscribeEvent
        public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event)
        {
            event.registerBlockEntityRenderer(ModBlockEntities.LOCKED_MEMBER.get(), LockedMemberBlockRenderer::new);
            // 流星实体渲染器：全亮自发光、朝向摄像机的星芒面片（client/MeteorRenderer）
            event.registerEntityRenderer(ModEntities.METEOR.get(), MeteorRenderer::new);
        }

        /**
         * 动态模型探针：把锁定成员方块烘焙出来的模型换成按原方块委派的包装。
         *
         * <p>只在系统属性 {@code -Dstarwardhearth.dynamicModel=true} 时生效；不打开时
         * 这块代码不会碰任何模型，正式环境下与现状完全一致。</p>
         *
         * @param event 模型烘焙结果事件
         */
        @SubscribeEvent
        public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event)
        {
            if (!LockedMemberBlock.isDynamicModel())
            {
                return;
            }
            ResourceLocation key = new ModelResourceLocation(new ResourceLocation("starwardhearth:locked_member"), "");
            BakedModel original = event.getModels().get(key);
            if (original != null)
            {
                event.getModels().put(key, new LockedMemberBakedModel(original));
            }
        }
    }
}
