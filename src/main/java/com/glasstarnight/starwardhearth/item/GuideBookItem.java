package com.glasstarnight.starwardhearth.item;

import com.glasstarnight.starwardhearth.client.book.GuideBookScreen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 星引手记：教程书的物品形态。
 *
 * <p>物品本身几乎不做任何事——右键时通知客户端打开界面，服务端只回一个
 * {@code success} 让挥手与使用动画正常。书本内容完全由客户端读取
 * {@code assets/starwardhearth/guide/<语言>/book.json} 渲染（见
 * {@link GuideBookScreen}），因此服务端不需要知道书里写了什么。</p>
 *
 * <p><b>为什么用 {@code DistExecutor}</b>：本类在通用侧（两端都会加载），
 * {@link GuideBookScreen} 是客户端类。用 {@code unsafeRunWhenOn(Dist.CLIENT, ...)}
 * 把引用藏在 lambda 里，专用服务器不会去链接客户端 GUI 类。</p>
 *
 * <p><b>为什么返回 {@code sidedSuccess}</b>：右键成功但没有改动物品（没有消耗、没有换手），
 * 客户端显示挥手、服务端不额外做什么；两端返回不同的结果，避免客户端预测成"使用失败"。</p>
 */
public class GuideBookItem extends Item {

    /**
     * @param properties 物品属性（本次注册为最大堆叠 1）
     */
    public GuideBookItem(Properties properties) {
        super(properties);
    }

    /**
     * 右键打开星引手记。
     *
     * @param level  所在世界
     * @param player 右键的玩家
     * @param hand   使用的手
     * @return 恒为 {@code sidedSuccess}（两端各自一致即可）
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            // 客户端才需要界面；lambda 保证专用服务器不会加载 GuideBookScreen
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> GuideBookScreen.open());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
