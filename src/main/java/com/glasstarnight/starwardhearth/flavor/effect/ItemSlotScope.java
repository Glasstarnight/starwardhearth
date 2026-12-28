package com.glasstarnight.starwardhearth.flavor.effect;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * 「作用在哪些物品上」的作用域，给 {@code domain_repair} / {@code domain_armor_wear} 用。
 *
 * <p><b>为什么不用原版的 {@code EquipmentSlot}</b>：那是六个具体槽位（头 / 胸 / 腿 / 脚 /
 * 主手 / 副手），而原语想要的是「主手」「副手」「整套护甲」「整个背包」这种**分组**。
 * 用 EquipmentSlot 表达「整套护甲」得写四遍，写错一个就漏一件；这里直接用分组名，
 * 解析层一次校验、消费点一次遍历。</p>
 *
 * <p>属于位置面：多个风味各要修不同槽位时，<b>作用域取并集</b>、数量取较大值
 * （见 {@code DomainPulse#combine}）。</p>
 */
public enum ItemSlotScope {

    /** 主手。 */
    MAINHAND("mainhand"),

    /** 副手。 */
    OFFHAND("offhand"),

    /** 四件护甲（头 / 胸 / 腿 / 脚）。 */
    ARMOR("armor"),

    /**
     * 主背包与快捷栏（36 格，不含护甲与副手）。
     *
     * <p>想表达「全部」就写 {@code ["mainhand", "offhand", "armor", "inventory"]}；
     * 不提供 {@code all} 这个别名——多一个别名就多一条要维护的等价关系。</p>
     */
    INVENTORY("inventory");

    /** 数据包里的写法。 */
    private final String id;

    /**
     * @param id 数据包里的写法
     */
    ItemSlotScope(String id) {
        this.id = id;
    }

    /**
     * 数据包里的写法。
     *
     * @return 作用域名
     */
    public String id() {
        return id;
    }

    /**
     * 按数据包里的写法查作用域。
     *
     * @param id 作用域写法（大小写不敏感）
     * @return 对应作用域；无法识别时返回 {@code null}（由调用方警告并回退默认值）
     */
    @Nullable
    public static ItemSlotScope byId(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String key = id.toLowerCase(Locale.ROOT);
        for (ItemSlotScope scope : values()) {
            if (scope.id.equals(key)) {
                return scope;
            }
        }
        return null;
    }
}
