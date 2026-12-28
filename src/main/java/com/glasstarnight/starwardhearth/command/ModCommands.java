package com.glasstarnight.starwardhearth.command;

import com.glasstarnight.starwardhearth.StarwardHearth;
import net.minecraft.commands.Commands;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /starwardhearth} 根命令的**唯一注册点**。
 *
 * <p>为什么必须收口：Brigadier 的 {@code register(literal(ROOT).then(...))} 对同名根节点是
 * “覆盖”而不是“合并”——两个类各注册一次，后注册的那个会把先注册的整棵子树替换掉，
 * 表现为“另一个子命令忽然没了”。所以根只在这里注册一次，各子命令类各自提供一个
 * {@code node()} 片段挂上去；以后加子命令只改本类。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class ModCommands {

    /** 命令根字面量：{@code /starwardhearth}。 */
    private static final String ROOT = "starwardhearth";

    /** 工具类，禁止实例化。 */
    private ModCommands() {
    }

    /**
     * 注册 {@code /starwardhearth} 命令树（风味管理）。
     *
     * @param event Forge 的命令注册事件（game bus）
     */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ROOT)
                .then(FlavorCommand.node())
                .then(PruneCommand.node())
                .then(IgnoreCommand.node()));
    }
}
