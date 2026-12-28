# 第三方组件与来源声明

本文件说明 StarwardHearth 中包含的第三方内容及其许可。
本项目源码与数据包 JSON 采用 LGPL-3.0-only（见 `LICENSE` 与 `COPYING`），
美术资源采用 CC BY 4.0（见 `LICENSE-assets`）。许可文本随 jar 分发在
`META-INF/` 下（由 `build.gradle` 的 `processResources` 打包）。

## 构建脚手架

- 来源：Minecraft Forge MDK（https://github.com/MinecraftForge/MinecraftForge）
- MDK 附带许可：LGPL-2.1
- 涉及文件：`build.gradle`、`settings.gradle`、`gradlew`、`gradlew.bat`、
  `gradle/wrapper/**`、`src/main/resources/META-INF/mods.toml` 的模板结构。
- 说明：这些是构建配置与脚手架，不包含 Forge 的运行时代码。
  **派生自 MDK 的构建脚本仍受 LGPL-2.1 约束**，不因本项目整体采用
  LGPL-3.0-only 而改变；LGPL-2.1 允许改按 GPLv2-or-later 使用，
  因此与 LGPL-3.0-only 兼容。分发修改版时请保留其版权声明。

## Gradle Wrapper

- `gradle/wrapper/gradle-wrapper.jar` 版权归 Gradle Inc.，采用 Apache License 2.0。
- 这是 Gradle 官方推荐的仓库内提交方式。

## 映射与 Minecraft EULA

- 本项目使用 Mojang 官方映射（`gradle.properties` 的 `mapping_channel=official`）。
  官方映射受 Mojang 的 mappings 许可与 Minecraft EULA 约束，
  **不得再分发映射文件本身**；本项目不包含任何反编译的 Minecraft / Forge 源码。
- `build.gradle` 仍引入了 Parchment 的 ForgeGradle 插件，但当前
  `mapping_channel` 不是 `parchment`，该插件未实际生效。若日后切换到
  Parchment 映射，需按其项目要求补充声明。

## 运行时依赖（由 Minecraft / Forge 提供，不随本项目分发）

- `org.joml`（JOML）
- `org.lwjgl`（LWJGL）
- `org.slf4j`（SLF4J）

以上均由 Minecraft / Forge 运行时提供，本项目不复制或分发其源码。

## 开发期手动测试依赖（不随本项目分发）

- Carry On（`libs/`，未入库、未参与构建、不随 release 分发）

兼容通过 `ModList` / `InterModComms` 实现，未复制任何第三方代码。

## 美术资源

- `src/main/resources/assets/**` 下全部贴图由作者使用 `drawing/` 目录下的生成脚本
  自绘生成，许可见 `LICENSE-assets`（CC BY 4.0，注明来源即可使用）。
- 生成脚本中用于取色的原版贴图参考文件（`_ref_*`、`_pg*`、`_pj*`）仅为本地工作文件，
  未包含在本仓库中。

## 数据包资源

- `src/main/resources/data/**`（多方块结构、风味定义、配方、进度、战利品表、标签）
  属于源码的一部分，按 LGPL-3.0-only 授权，不在 `LICENSE-assets` 的
  CC BY 4.0 范围内；整合包与数据包作者可以直接引用或修改，
  修改后再分发需按 LGPL-3.0-only 开源。

## 音效

- 本项目仅通过资源 ID 引用 Minecraft 原版音效（如 `BEACON_ACTIVATE`、
  `block.portal.travel`、`AMETHYST_CLUSTER_BREAK` 等），
  不包含、不复制任何原版音频文件。原版音频版权归 Mojang Studios 所有。

## 设计参考（非代码）

以下项目仅作为玩法与交互设计的参考，未复制其代码：

- Waystones：路径点权限模型（拥有者 / 公有私有 / 已发现）的参考
- 车万女仆：结构标签写法的参考

## 商标声明

Minecraft 是 Mojang Studios 的商标，本项目与其无隶属关系。
