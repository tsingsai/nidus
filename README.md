# Nidus

私人的 Android 记事应用。以记事为脉络：一天一页，向上缩放到月、年。
只存在本机，不联网；整库加密，指纹上锁。
作者负责设计、取舍与验收，代码由 AI 编程 agent（DeepSeek Harness）编写。

> 个人项目 · 版本 0.1.0 · 仅中文

## 功能一览

- **记事** — 每天多条气泡；正面正文，背面是元数据（`×N` · 字数）；长按正面出圆环菜单，长按背面看编辑记录
- **日 / 月 / 年** — 三级缩放；历史某天只读；进入历史需指纹
- **待办** — 到期时间、三段（已逾期 / 未到期 / 无日期）、完成；跨天自动归档，归档列表只读可搜索
- **纪念（纪念碑谷）** — 每年一天，有周年数、版本记录
- **回收站** — 记事 / 待办 / 纪念删掉后进这里，可恢复或彻底删除
- **搜索** — 按住左下角按钮向右拖；五个范围（记事 / 待办 / 归档 / 纪念 / 回收站）
- **公告** — 页头「告」：红点 = 7 天内未完成的待办数；7 天内提醒弹窗 + 公告页（21 / 7 / 1 档）
- **备份** — `⋯` → 导出全部 / 恢复；`.nidus` 用口令加密，覆盖全部文字记录
- **其它** — 关于页；SQLCipher 整库加密 + Keystore 保管密钥；正式包禁止截屏

## 隐私与数据

- 只存本机：无网络请求、无账号、无云同步
- **整库加密**（SQLCipher），密钥由 Android Keystore 保管，不写在代码里
- **指纹锁**：启动、回前台、看历史；一切后台立刻上锁
- 删除先进回收站；备份文件用你自己设的口令加密 —— 口令不保存，忘了就打不开

## 怎么构建

环境：较新的 Android Studio（自带 JDK）+ Android SDK（Compile SDK 37）。

```
git clone <本仓库地址>
Android Studio → Open → 选择仓库里的 android/ 目录
等 Gradle sync 完成
```

- **调试包**：Build Variants 选 `debug` → Run（Shift+F10）。
  包名 `com.nidus.app.debug`，桌面名 **Nidus debug**；首次启动自动灌一套测试数据（只一次）。
- **正式包**：`Build → Generate Signed App Bundle or APK → APK`，用**你自己的 keystore** 签名（`Create new…`），选 `release` → Finish。
  仓库里不含任何 keystore 或口令。签名换了不能覆盖安装 —— 先「导出全部」，装好新包再「恢复」。
- 调试包与正式包可以并存，数据各自独立。

**单元测试**（62 个，其中 61 个为新增；另 1 个是模板自带的 ExampleUnitTest）：Android Studio 的 Gradle 面板 → `app → Tasks → verification → testDebugUnitTest`，
或在 `android/` 下 `gradlew testDebugUnitTest`。覆盖倒计时文案、时间分段、公告档位、备份加解密。

## 文档在哪

| 文件 | 内容 |
|---|---|
| `docs/ui-spec.md` | 产品规则：所有交互的出处 |
| `handover/` | 每日工作记录：做了什么、为什么、还差什么 |
| `AGENTS.md` | 给编码 agent 的工作规则 |
| `TODO.md` / `EXPERIENCE.txt` | 想法 / 作者的经验记录 |

## 已知限制

- 没有系统通知（应用外提醒）；提醒只在打开 App 时可见
- 没有设置页；公告的提醒档位（21 / 7 / 1）与弹出节奏不可配置
- 排版保持现状，没有多套主题
- 只有中文

## 许可

[MIT](LICENSE) © 2026 tsingsai
