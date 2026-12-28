package com.glasstarnight.starwardhearth.search;

import com.glasstarnight.starwardhearth.network.AstrolabeHistoryPageMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeProgressMessage;
import com.glasstarnight.starwardhearth.network.AstrolabeSearchResultMessage;
import com.glasstarnight.starwardhearth.network.ModNetwork;
import com.glasstarnight.starwardhearth.network.OpenAstrolabeMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * 占星仪搜索的对外应答出口：动作栏提示与网络包。
 *
 * <p><b>为什么要有这层</b>：{@link AstrolabeSearchService} 的校验逻辑已经由
 * {@link SearchGate} 的纯逻辑断言覆盖，但「拒绝时到底回了哪条消息、结果包状态码与目标对不对、
 * 进度包有没有发」只有真正跑服务端才能看到；GameTest 里的假玩家连接走 Forge 通道，读不回
 * 自己发出的包。把发送收进这个接口后，生产入口用 {@link #LIVE}，GameTest 注入记录型实现
 * 逐项断言，搜索流程本身不改。</p>
 *
 * <p>只在服务端线程调用；{@link #LIVE} 不持有状态。</p>
 */
public interface SearchReplies {

    /**
     * 给玩家一条动作栏提示。
     *
     * @param player 目标玩家
     * @param key    完整翻译键
     * @param args   翻译参数
     */
    void message(ServerPlayer player, String key, Object... args);

    /**
     * 下发打开占星仪界面的整份数据。
     *
     * @param player  目标玩家
     * @param message 打开包
     */
    void open(ServerPlayer player, OpenAstrolabeMessage message);

    /**
     * 下发一次搜索进度。
     *
     * @param player  目标玩家
     * @param message 进度包
     */
    void progress(ServerPlayer player, AstrolabeProgressMessage message);

    /**
     * 下发一次搜索的最终结果（含拒绝状态）。
     *
     * @param player  目标玩家
     * @param message 结果包
     */
    void result(ServerPlayer player, AstrolabeSearchResultMessage message);

    /**
     * 下发一段按目标过滤的历史记录（“加载更早记录”用）。
     *
     * @param player  目标玩家
     * @param message 历史分页包
     */
    void history(ServerPlayer player, AstrolabeHistoryPageMessage message);

    /**
     * 把玩家当前的引路星整份同步给他（设定引路星之后调用）。
     *
     * @param player 目标玩家
     */
    void guidingStar(ServerPlayer player);

    /** 生产实现：动作栏消息 + 模组通道发包；行为与拆分前完全一致。 */
    SearchReplies LIVE = new SearchReplies() {
        @Override
        public void message(ServerPlayer player, String key, Object... args) {
            player.displayClientMessage(Component.translatable(key, args), true);
        }

        @Override
        public void open(ServerPlayer player, OpenAstrolabeMessage message) {
            ModNetwork.sendToPlayer(player, message);
        }

        @Override
        public void progress(ServerPlayer player, AstrolabeProgressMessage message) {
            ModNetwork.sendToPlayer(player, message);
        }

        @Override
        public void result(ServerPlayer player, AstrolabeSearchResultMessage message) {
            ModNetwork.sendToPlayer(player, message);
        }

        @Override
        public void history(ServerPlayer player, AstrolabeHistoryPageMessage message) {
            ModNetwork.sendToPlayer(player, message);
        }

        @Override
        public void guidingStar(ServerPlayer player) {
            ModNetwork.sendGuidingStar(player);
        }
    };
}
