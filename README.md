# Legate

[![Build & Release](https://github.com/0x4E6F6374/Legate/actions/workflows/build.yml/badge.svg)](https://github.com/0x4E6F6374/Legate/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/0x4E6F6374/Legate?include_prereleases)](https://github.com/0x4E6F6374/Legate/releases)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-blue.svg)](https://adoptium.net/)

面向 **Minecraft Forge 1.13–1.20.1** 的 Velocity 现代转发（Modern Forwarding）桥接插件，参考 **Ambassador** 的核心设计思路，通过运行时探测与隔离适配层同时支持 **Velocity（3.3.0–3.5.0）**、**Velocity-CTD** 及面向 **Velocity v4** 的前瞻适配骨架。

---

## 核心特性

- **FML2 / FML3 握手标记捕获与保留**：
  - 在 Netty `ServerChannelInitializer` 入站阶段捕获客户端 `\0FML2\0`（1.13–1.17.1）/ `\0FML3\0`（1.18–1.20.1）标记；
  - 在 `BackendChannelInitializer` 出站阶段于 `minecraft-encoder` 之后改写发往 Forge 后端的登录 Handshake 包，保留对应标记。
- **LOGIN 阶段 `fml:loginwrapper` 双向桥接**：
  - 自动隔离 `velocity:player_info`（现代转发）与 `fml:loginwrapper` 事务 ID（`0x4C47_0000–0x4C47_FFFF`），互不冲突；
  - 自动感知 `compression-decoder` 插入顺序，确保始终处理解压后的帧。
- **`LoginSuccess` 暂存与顺序保证**：
  - 在 Forge 初始登录完成前于 `LOGIN` 阶段预编码并暂存 Velocity 发往客户端的 `ServerLoginSuccessPacket`（同时暂存 `AvailableCommandsPacket` 等早期 `PLAY` 包），待后端返回 `LoginSuccess` 后按严格顺序释放，兼容 PacketEvents 等管道插件。
- **多端运行时探测与隔离适配层**：
  - `legate-adapter-v3`：Velocity 3.3.0–3.5.0（基于缓存反射句柄与显式能力位上报）；
  - `legate-adapter-ctd`：Velocity-CTD 独立识别与适配层；
  - `legate-adapter-v4`：Velocity v4 前瞻探测与安全降级骨架。
- **低侵入配置与运维命令**：
  - 零外部 TOML 依赖，自动生成 `plugins/legate/config.toml`；
  - 支持 `/legate status`、`/legate reload`、`/legate debug [on|off]`、`/legate player <name>`；
  - 软探测 Geyser / Floodgate / ViaVersion（无强依赖）。

---

## 模块结构

```text
Legate/
├── legate-common/       # 协议编解码（FML 标记 / Handshake / LoginPlugin / LoginWrapper）、配置、会话与 SPI
├── legate-adapter-v3/   # Velocity 3.3–3.5 适配器与 Netty 管道桥接实现
├── legate-adapter-ctd/  # Velocity-CTD 探测与适配扩展
├── legate-adapter-v4/   # Velocity v4 前瞻探测与安全降级骨架
└── legate-plugin/       # @Plugin(id="legate") 入口、事件监听、切换编排、命令与 Shadow 打包
```

---

## 安装与配置

1. 从 [Releases](https://github.com/0x4E6F6374/Legate/releases) 下载 `legate-<version>.jar`（**注意**：不要使用 `-sources.jar` 或非 shadow 的 `legate-plugin-*.jar`）。
2. 将 JAR 放入 Velocity / Velocity-CTD 的 `plugins/` 目录并启动代理。
3. 后端 Forge 服务器需配置现代转发支持模组（如 ProxyCompatibleForge、Arclight、Mohist 等）并启用 `modern` 转发。
4. 若后端安装了大量模组（握手数据较大），建议在 `velocity.toml` 中适当调大登录超时：
   ```toml
   [advanced]
   login-timeout = 25000
   ```
5. 首次启动会自动生成 `plugins/legate/config.toml`：
   ```toml
   # Enable verbose debug logging
   debug = false

   # Timeout (ms) for initial/switched Forge FML2/FML3 handshakes
   handshake-timeout-ms = 10000

   # Timeout (ms) for Forge client reset flow during server switches
   reset-timeout-ms = 8000

   # Maximum allowed payload size (bytes) for a single fml:loginwrapper packet
   max-login-wrapper-bytes = 2097152

   # Server names (supports * and ? wildcards) forced to use Forge handling
   force-forge-servers = []

   # Server names (supports * and ? wildcards) excluded from Forge handling
   excluded-servers = []

   [messages]
   reset-failed = "<red>切换服务器时 Forge 状态重置失败，请重试。"
   timeout = "<red>Forge 握手超时，请稍后重新连接。"
   reloaded = "<green>Legate 配置已重载。"
   ```

---

## 命令与权限

所有子命令需要权限节点 `legate.admin`：

| 命令 | 说明 |
| --- | --- |
| `/legate status` | 查看识别的平台分支、能力位、活跃会话数与共存插件探测结果 |
| `/legate reload` | 热重载 `plugins/legate/config.toml` |
| `/legate debug [on\|off]` | 运行时开关调试日志 |
| `/legate player <name>` | 查看指定玩家的 FML 版本、后端类型、事务映射与切换状态 |

---

## 从源码构建

环境要求：**JDK 17+**、**Gradle 9.6.1+**。

```bash
gradle --no-daemon test build shadowJar
```

构建产物位于：
`legate-plugin/build/libs/legate-<version>.jar`

---

## 参与贡献

欢迎提交 Issue 与 Pull Request！开始前请阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。
