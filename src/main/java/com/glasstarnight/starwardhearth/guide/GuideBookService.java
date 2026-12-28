package com.glasstarnight.starwardhearth.guide;

import com.glasstarnight.starwardhearth.Config;
import com.glasstarnight.starwardhearth.StarwardHearth;
import com.glasstarnight.starwardhearth.item.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 星引手记的服务端入口：自动补发与"发书"动作。
 *
 * <p><b>两路兜底</b>（见 GuideBookDesign 第 1.2 节）：</p>
 * <ol>
 *     <li>自动补发：玩家**首次登录**时背包里没有手记，就静默塞一本（{@code guide.autoGiveBook} 可关）；</li>
 *     <li>合成：1 本书 + 1 落星尘，无序（数据包配方）。</li>
 * </ol>
 *
 * <p><b>为什么需要一个永久标记</b>：如果只看"背包里有没有书"，玩家把书放进箱子、扔给朋友、
 * 或者恰好正在用副手拿着别的东西时，下一次登录都会被判定成"没有书"而再发一本。
 * 标记写在 {@code player.getPersistentData()} 里（跟着玩家存档走），只发一次。
 * 它**不能**跟 {@code StarSyncHandler} 里那批"每会话重置"的清理标记混在一起——那批是
 * 建造预览提示用的，每次退出都会清。</p>
 *
 * <p>发书本身不弹聊天消息：这是补基础设施，不是公告。想确认有没有书看物品栏即可。</p>
 *
 * <p><b>没有补发命令</b>（作者 2026-11-25 裁定删掉 {@code /starwardhearth guide}）：
 * 丢书靠合成重做，材料（书 + 落星尘）永远拿得到，不会死锁。</p>
 */
@Mod.EventBusSubscriber(modid = StarwardHearth.MOD_ID)
public final class GuideBookService {

    /**
     * "已经发过手记"的永久标记键。
     *
     * <p>带命名空间前缀，避免与其它模组 / 将来的自定义数据撞名；值为 {@code true}。</p>
     */
    private static final String GIVEN_TAG = "starwardhearth:guide_book_given";

    /** 工具类，禁止实例化。 */
    private GuideBookService() {
    }

    /**
     * 玩家登录：首次登录且背包里没有手记时静默补发一本。
     *
     * <p>已有的书也会把标记补上——从此以后丢书、放箱子都不再自动补发，
     * 需要时走合成或命令（这正是"永久"的含义）。</p>
     *
     * @param event 玩家登录事件（两端都会触发，只处理服务端玩家）
     */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        // 已经发过：不再复查背包，避免"每次进游戏都塞一本"
        if (data.getBoolean(GIVEN_TAG)) {
            return;
        }
        // 第一次进这个世界的玩家：无论要不要发书，都先把标记落下
        data.putBoolean(GIVEN_TAG, true);
        if (!Config.guideAutoGiveBook || hasBook(player)) {
            return;
        }
        giveBook(player);
    }

    /**
     * 给玩家一本星引手记（背包放不下时自动落在脚边）。
     *
     * @param player 目标玩家
     * @return 恒为 {@code true}（表示已尝试发放；是否真的进背包取决于空间）
     */
    public static boolean giveBook(ServerPlayer player) {
        player.getInventory().placeItemBackInInventory(new ItemStack(ModItems.GUIDE_BOOK.get()));
        return true;
    }

    /**
     * 玩家身上（背包 + 副手 + 护甲槽）是否已经有手记。
     *
     * <p>逐个槽位按物品类型判断，而不是按整叠 NBT 相等：玩家在铁砧里给书改过名之后
     * NBT 就不再为空，按「同物品同 NBT」查会误判成"没有书"。遍历用的是
     * {@code Container} 的槽位接口，覆盖主背包（含快捷栏）/ 副手 / 护甲槽，
     * 正好是"背包 / 副手 / 身上"三种携带位置。</p>
     *
     * @param player 玩家
     * @return 已经有书返回 {@code true}
     */
    public static boolean hasBook(Player player) {
        Inventory inventory = player.getInventory();
        // 走 Container 的稳定接口（getContainerSize / getItem）而不是直接读 items / armor / offhand
        // 字段：背包的索引映射由原版负责，槽位数与顺序变了也不用改这里
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(ModItems.GUIDE_BOOK.get())) {
                return true;
            }
        }
        return false;
    }
}
