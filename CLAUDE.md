# Villager Full Trades — 项目指令

Minecraft Java 多版本模组（完整功能：26.1–26.3、1.21.11、1.21.1、1.21；其余 26.4–26.4.1、1.21.3–1.21.10、1.16.5–1.20.6、1.18.2–1.19.4、1.7.10/1.8.8/1.8.9/1.12.2 为核心兼容；1.8.2 待完成），包名 `com.example.villagerfulltrades`。

## 必读规格
- 完整需求与实现约定：@villagerfulltrades-prompt.md
- 玩家向说明：@villagerfulltrades-mcmod-description.md

## 构建环境
- Gradle wrapper 9.7.1，JDK 25，无 mappings 的 `net.fabricmc.fabric-loom`
- 构建：`./gradlew clean build`
- 主产物：`build/libs/villagerfulltrades-1.9.0.jar`（Fabric 模块 1.9.0，Forge 模块 1.7.0），全版本产物在 `dist/`（`./build-all.sh`）
- jdk25: F:\soft\unzip\jdk25\jdk-25.0.5.1+2\bin

## 不可改变的玩家可见规则
- 批量交易无限直到售罄/支付物不足/背包满；不可堆叠产出禁止批量
- 交易经验只给村民/流浪商人；玩家等级只在解锁商品时扣除
- 所有可交易村民一律 FULL：村民 X 级商品需支付 5×X 级解锁；流浪商人免解锁（1.9.0 起不再区分新旧/LEGACY）
- 搜索不做拼音/模糊；握手在进入世界前完成
- 其余细则以 `villagerfulltrades-prompt.md` 为准

## 工作约定
- 修改后必须执行 `./gradlew clean build` 并汇报结果
- 不要修改 `villagerfulltrades-prompt.md` 中的已定稿规则，除非我明确要求
- 不要提交 API Key、Token 或 `.ccgui/`
- 开发及修改完成后自动 git add, commit, push
- 按照业界通用规则在修改时自动修改版本号
## 多版本模块
- `versions/<mc版本>/` 为独立 Gradle 工程；26.3 根工程保持完整功能。
- 1.21.11/1.21.1 完整功能：硬编码交易采样展开 + 同一套自定义界面/协议。
- 1.20.4/1.20.1/1.16.5（Fabric）与 1.12.2/1.8.9（Forge）为核心兼容档：仅全量交易展开，使用原版界面，详见 README。
- 1.8.2 模块待完成（ForgeGradle 1.2 旧下载地址失效）。
- 1.7.0 新增 26.4/26.4.1、1.21/1.21.3–1.21.10、1.18.2–1.20.6、1.7.10、1.8.8 模块；26.1.1/26.1.2 由 26.1 JAR 直接覆盖。
- 1.7.0：26.1/26.2/26.3 界面换用翡翠主题美术资源（`assets/.../textures/gui/vft_*.png`，生成脚本 `tools/gen_vft_art.py`），新增筛选图标、搜索清空、键盘导航与弹窗动画；26.4/26.4.1 仍为核心兼容档。
- 1.7.1：26.x 界面改为简约翡翠浅色主题，去除嵌套面板，重排支付/进度/提示/按钮分区，美术改为 1x 整数像素对齐（`tools/gen_vft_art.py`）。
- 1.8.0：26.x 交易支付支持在背包不足时从该玩家打开过的箱子/木桶/潜影盒（含大箱子两半）中按最近打开优先抽取；容器位置随玩家 NBT 持久化，仅访问已加载且存在的容器（`OpenedContainerTracker`、`ServerPlayerMixin`、`CompoundContainerMixin`、`PaymentHelper`）。
- 1.8.1：修复新生成无职业村民保存重载后就职（如成为牧师）被误判 LEGACY 导致免解锁；FULL 标记现在对无职业新村民也立即写入。
- 1.9.0：取消 LEGACY 区分，所有可交易村民/流浪商人一律 FULL；旧存档实体加载/打开时丢弃原版交易并重建全量交易池，LEGACY 标记自动升级；Fabric 全部模块同步。
