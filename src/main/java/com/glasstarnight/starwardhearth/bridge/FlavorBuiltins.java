package com.glasstarnight.starwardhearth.bridge;

import com.glasstarnight.starwardhearth.api.FlavorPrimitive;
import com.glasstarnight.starwardhearth.api.FlavorPrimitiveRegistry;
import com.glasstarnight.starwardhearth.flavor.effect.FlavorEffectKind;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 把内部原语枚举接进公开注册表的桥。
 *
 * <p>为什么要有这个桥：公开的 {@code api} 包不能再 import 内部 {@code FlavorEffectKind}，
 * 但按 type 查表仍要维持「先查内置、再查外部」的旧语义。主模组在构造阶段调用
 * {@link #install()} 注入这份来源；内置清单只在这里读取一次。</p>
 */
public final class FlavorBuiltins {

    /** 工具类，禁止实例化。 */
    private FlavorBuiltins() {
    }

    /**
     * 安装内置原语来源。
     *
     * <p>只应在主模组启动阶段调用一次（独立自测在跑风味断言前也要调用，模拟主模组已启动）。
     * 重复安装会由注册表抛出异常，避免同一 JVM 里出现两套内置来源。</p>
     */
    public static void install() {
        FlavorPrimitiveRegistry.installBuiltins(new FlavorPrimitiveRegistry.BuiltinSource() {
            /** 按数据包 type 查内置原语；内部枚举自己负责大小写不敏感查询。 */
            @Override
            @Nullable
            public FlavorPrimitive byId(String id) {
                return FlavorEffectKind.byId(id);
            }

            /** 返回全部内置原语；显式复制成 List&lt;FlavorPrimitive&gt;，避免数组泛型协变的误用。 */
            @Override
            public List<FlavorPrimitive> all() {
                List<FlavorPrimitive> all = new ArrayList<>();
                Collections.addAll(all, FlavorEffectKind.values());
                return Collections.unmodifiableList(all);
            }
        });
    }
}
