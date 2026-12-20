# AGENT.md — Legate 仓库协作指南

本文件为 AI 编程助手与维护者提供 **Legate** 的架构约束、构建验证命令、协议关键不变量及 CI/发布规范。

## 项目概述

- **定位**：参考 Ambassador 的 Velocity 插件，支持 **Minecraft Forge 1.13–1.20.1** 现代转发（Modern Forwarding）。
- **目标平台**：Velocity `3.3.0–3.5.0`、`Velocity-CTD`（已在 `velocity-proxy-4.4.2-SNAPSHOT` + Netty `4.2.22.Final` 实测）以及面向 `Velocity v4` 的前瞻探测骨架。
- **技术栈**：Java 17（`options.release = 17`）、Gradle 9.6.1（Kotlin DSL）、JUnit 5、Shadow 插件。
- **插件标识**：`@Plugin(id = "legate")`，包名 `dev.legate.*`。

## 模块结构与职责边界

```text
legate-common/       无代理内部依赖的协议编解码、零依赖 TOML 配置、会话状态机与 SPI
legate-adapter-v3/   Velocity 3.3–3.5 反射访问层与 Netty 管道桥接实现
legate-adapter-ctd/  Velocity-CTD 探测与差异适配层（复用 v3 核心）
legate-adapter-v4/   Velocity v4 前瞻探测与安全降级骨架
legate-plugin/       插件入口、事件监听、切换编排、软探测（Geyser/Floodgate/ViaVersion）与 /legate 命令
```

**边界原则**：
- 不要把 Velocity 内部类或 Netty pipeline 操作放进 `legate-common`。
- 新的协议编解码器必须放在 `legate-common/src/main/java/dev/legate/common/protocol/` 并附带 JUnit 5 测试。
- `legate-adapter-v3` 的反射查找必须容错（返回 `Optional` / `false`），严禁因不同 Velocity 分支签名差异导致启动崩溃。

## 构建、测试与产物

```powershell
# 运行单元测试、编译所有模块并生成 shadow JAR
gradle --no-daemon test build shadowJar

# 仅快速重编插件 shadow JAR
gradle --no-daemon :legate-plugin:shadowJar
```

- **唯一可部署产物**：`legate-plugin/build/libs/legate-<version>.jar`（Shadow JAR，已排除 `io.netty:*` 与 `org.slf4j:*`）。
- **切勿混淆**：`legate-plugin-<version>.jar`（非 shadow）与 `*-sources.jar` 不能直接放入 `plugins/`。

## 关键协议与 Netty 不变量（实机排障沉淀）

1. **`velocity-plugin.json` 保持纯 ASCII**
   - Windows 默认 GBK 环境下非 ASCII 字符（如 `–`）可能导致读取/解析问题。`@Plugin(description = ...)` 等字段必须使用纯 ASCII。
2. **Handshake 标记改写时机**
   - 客户端 `\0FML2\0`（1.13–1.17.1）/ `\0FML3\0`（1.18–1.20.1）必须在 `ConnectionManager.getServerChannelInitializer()` 阶段从原始 `ByteBuf` 捕获。
   - 发往后端的登录 Handshake 必须在 `getBackendChannelInitializer()` 的 `minecraft-encoder` **之前**（出站流向 `handler -> minecraft-encoder -> this -> frame-encoder`）改写补回标记。
3. **`fml:loginwrapper` 双向桥接与压缩重排**
   - `velocity:player_info`（现代转发）不得拦截，交由 Velocity 原生处理。
   - `fml:loginwrapper`（`0x04` 请求 / `0x02` 响应）由 `TransactionIdAllocator` 分配隔离区间 `0x4C47_0000–0x4C47_FFFF` 转发。
   - `compression-decoder` 动态插入后需要把桥接 handler 重排到其后：
     - 每连接独立实例的 handler 必须标记 `@ChannelHandler.Sharable`，否则 `remove()` + `addAfter()` 会抛 `ChannelPipelineException`；
     - 重排后必须把当前压缩帧送入 `compression-decoder` 的 `channelRead`，不能直接 `newCtx.fireChannelRead(msg)`（否则会跳过解压与自身，导致 `backendId=0/1` 等首包丢失）。
4. **`ServerLoginSuccessPacket` 暂存与预编码**
   - Velocity 进入 `InitialConnectSessionHandler` 时会提前给客户端发 `LoginSuccess (0x02)`，导致 1.20.1 客户端进入 `PLAY` 状态，后续收到 `LOGIN` 包 `0x04` 会直接断连。
   - `ClientLoginSuccessHoldHandler` 必须放在 `handler` 与 `minecraft-encoder` 之间（`addAfter("minecraft-encoder", ...)`），绕开压缩顺序问题。
   - 拦截到 `ServerLoginSuccessPacket` 时必须**立即在 `LOGIN` 阶段预编码成原始 `ByteBuf`**（释放时 `minecraft-encoder` 已进入 `PLAY` 阶段，无法再编码 `ServerLoginSuccessPacket` 对象）。
   - 期间到达的早期 `PLAY` 包（如 `AvailableCommandsPacket`）应暂存在 `heldPlayPackets`；待后端返回 `LoginSuccess` 或 `JoinGame` 到达时，先将预编码的 `LoginSuccess` 帧直接写入 `pe-encoder-packetevents -> compression-encoder -> cipher-encoder`，再按序冲刷 `heldPlayPackets` 与 `JoinGame`。
5. **后端超时提示**
   - 模组较多的 Forge 1.20.1 包在握手阶段可能超过默认 6 秒，需在 `velocity.toml` 中将 `[advanced].login-timeout` 调大（如 `25000`）。

## 调试与运维命令

权限节点：`legate.admin`

- `/legate status`：平台分支、能力位、活跃会话数与软兼容插件
- `/legate reload`：热重载 `plugins/legate/config.toml`
- `/legate debug [on|off]`：动态切换调试日志
- `/legate player <name>`：查看玩家 FML 版本、后端类型、事务映射与切换状态

## Git 与 CI/Release 规范

- Commit 使用 Conventional Commits（`feat:`、`fix:`、`docs:`、`test:`、`refactor:`、`ci:`）。
- CI 工作流：[`.github/workflows/build.yml`](.github/workflows/build.yml)。
- **Release 附件规则**：`softprops/action-gh-release@v2` 对 `files:` 中的 `!` 否定排除模式不可靠，必须先在 `Stage release JAR` 步骤将目标 shadow JAR 复制到 `dist/`，再统一上传 `dist/*.jar`。
- 推送 `v*` 标签即可自动构建、测试并发布 GitHub Release。
