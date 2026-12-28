package com.glasstarnight.starwardhearth.client.config;

import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/**
 * 把配置界面挂到原版“模组列表”的「配置」按钮上（仅客户端）。
 *
 * <p>用的是 Forge 自带的扩展点 {@code ConfigScreenHandler.ConfigScreenFactory}，不需要
 * Cloth Config / Configured 之类的第三方库：注册之后，玩家在标题界面或暂停菜单点
 * 「模组 → 星引遥乡 → 配置」就能打开 {@link StarwardConfigScreen}。</p>
 *
 * <p>调用时机在主类构造函数里，并且外面套了 {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)}，
 * 保证专用服务器不会加载本类（本类引用了客户端专用的 {@code ConfigScreenHandler}）。</p>
 *
 * <p><b>若某个 Forge 小版本里 {@code ConfigScreenFactory} 不存在</b>：删掉本文件与主类里的那行
 * 调用即可，界面仍可通过键位（默认 K）打开，其余代码不受影响——入口与实现是刻意分开的。</p>
 */
public final class StarwardConfigHooks
{
    /** 工具类，禁止实例化。 */
    private StarwardConfigHooks()
    {
    }

    /**
     * 注册“模组列表 → 配置”入口。
     *
     * @param context 模组加载上下文（主类构造函数注入的那个，用于注册扩展点）
     */
    public static void registerConfigScreen(FMLJavaModLoadingContext context)
    {
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (minecraft, parent) -> new StarwardConfigScreen(parent)));
    }
}
