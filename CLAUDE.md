# Villager Full Trades — 项目指令

Minecraft Java 26.3 Fabric 双端模组，包名 `com.example.villagerfulltrades`。

## 必读规格
- 完整需求与实现约定：@villagerfulltrades-prompt.md
- 玩家向说明：@villagerfulltrades-mcmod-description.md

## 构建环境
- Gradle wrapper 9.7.1，JDK 25，无 mappings 的 `net.fabricmc.fabric-loom`
- 构建：`./gradlew clean build`
- 主产物：`build/libs/villagerfulltrades-1.0.0.jar`
- jdk25: F:\soft\unzip\jdk25\jdk-25.0.5.1+2\bin

## 不可改变的玩家可见规则
- 批量交易无限直到售罄/支付物不足/背包满；不可堆叠产出禁止批量
- 交易经验只给村民/流浪商人；玩家等级只在解锁商品时扣除
- 新生成 FULL 村民 X 级商品需支付 5×X 级解锁；流浪商人与 LEGACY 旧村民免解锁
- 搜索不做拼音/模糊；握手在进入世界前完成
- 其余细则以 `villagerfulltrades-prompt.md` 为准

## 工作约定
- 修改后必须执行 `./gradlew clean build` 并汇报结果
- 不要修改 `villagerfulltrades-prompt.md` 中的已定稿规则，除非我明确要求
- 不要提交 API Key、Token 或 `.ccgui/`
- 开发及修改完成后自动 git add, commit, push
- 按照业界通用规则在修改时自动修改版本号