package com.glasstarnight.starwardhearth.api;

import net.minecraft.resources.ResourceLocation;

/**
 * 外部注册 ID 的校验：必须是已规范化的 {@code modid:path}，且不能占用主模组命名空间。
 *
 * <p>内置原语用的是不带命名空间的裸名（如 {@code domain_feed}），外部原语必须带命名空间，
 * 这样两边不会撞名，脚本校验也能把内置与外部区分开。</p>
 */
final class ApiIds {

    /** 工具类，禁止实例化。 */
    private ApiIds() {
    }

    /**
     * 校验并返回已规范化的资源位置。
     *
     * @param raw 调用方给出的字符串 ID
     * @return 规范化后的资源位置
     * @throws IllegalArgumentException 不是合法命名空间 ID 或占用了主模组命名空间
     */
    static ResourceLocation requireNamespaced(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("注册 ID 不能为空，必须是 modid:path 形式");
        }
        ResourceLocation location = ResourceLocation.tryParse(raw);
        if (location == null || location.getPath().isEmpty() || !raw.equals(location.toString())) {
            throw new IllegalArgumentException("注册 ID 必须是已规范化的小写 modid:path 形式: " + raw);
        }
        // 这里是 api 包，不能 import 主模组根包类；字面量与主类 MOD_ID 保持一致由自检守卫
        if ("starwardhearth".equals(location.getNamespace())) {
            throw new IllegalArgumentException("命名空间 starwardhearth"
                    + " 保留给主模组内置内容: " + raw);
        }
        return location;
    }
}
