# 贡献指南

感谢你考虑为 **Legate** 做出贡献！为了保持多模块架构清晰、跨版本兼容可靠，请在提交 Issue 或 Pull Request 前阅读以下说明。

## 开发环境

- **JDK**: 17（编译目标 `release = 17`，兼容 Java 17 / 21 运行时）
- **构建工具**: Gradle 9.6.1（Kotlin DSL）
- **测试框架**: JUnit 5

## 本地构建与测试

```bash
# 运行所有单元测试并构建各模块 + shadow JAR
gradle --no-daemon test build shadowJar

# 仅快速构建插件 shadow JAR
gradle --no-daemon :legate-plugin:shadowJar
```

最终可部署产物为：`legate-plugin/build/libs/legate-<version>.jar`。

## 模块职责边界

- `legate-common`：仅放置无代理内部依赖的协议编解码、配置解析、会话状态与 SPI 接口；所有新编解码器都应配套 JUnit 5 单元测试。
- `legate-adapter-v3`：Velocity 3.3–3.5 的反射访问与 Netty 管道桥接实现。新增内部调用必须具备空值/反射异常保护，不得因小版本签名变化导致代理启动崩溃。
- `legate-adapter-ctd`：Velocity-CTD 特有探测与差异覆盖。
- `legate-adapter-v4`：Velocity v4 探测与安全降级适配骨架。
- `legate-plugin`：Velocity 插件入口、事件监听、切换编排、软兼容探测与管理命令。

## 分支与提交规范

- 建议从 `main` 创建功能/修复分支：`feat/<short-name>` 或 `fix/<short-name>`。
- Commit 信息遵循 [Conventional Commits](https://www.conventionalcommits.org/)：
  - `feat:` 新功能
  - `fix:` Bug 修复
  - `docs:` 文档改动
  - `test:` 测试补充
  - `refactor:` 重构（不改变行为）
  - `ci:` CI / 发布工作流改动

## Pull Request 清单

- [ ] `gradle --no-daemon test build shadowJar` 在本地通过
- [ ] 协议/编解码/配置相关改动已补充对应单元测试
- [ ] 若涉及 `velocity-plugin.json` 或 `@Plugin` 描述，请保持纯 ASCII 字符以兼容不同系统默认编码
- [ ] 若修改了 Netty 管道行为，请在 PR 描述中注明已测试的 Velocity / Velocity-CTD 与 Forge 版本

## 报告问题

遇到连接或跨服问题时，请开启 `debug = true`（或执行 `/legate debug on`），并在 Issue 中同时附上**代理端日志**与**后端 Forge 控制台日志**。
