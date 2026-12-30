# PureComic

PureComic 是一款基于 Jetpack Compose + Material 3 构建的原生 Android 规则驱动漫画阅读器（`com.purecomic.reader`），坚持零广告、零遥测、纯 JVM/Kotlin 构建与最小权限原则。

## 核心特性

- **通用规则引擎与安全沙箱**：`:core:domain` 与 `:core:rule-engine` 采用纯 Kotlin/JVM 模块，支持自定义 JSON 规则、CSS/JsonPath/模板 DSL 管线，以及带白名单 `ClassShutter` 与 5 秒超时熔断的 Mozilla Rhino 脚本沙箱。
- **零内置图源与订阅管理**：支持导入本地明文 JSON 规则文件，或添加自定义远程订阅源（支持多镜像自动回退与可选自定义 AES-CBC Key/IV 解密），内置 5 步可视化连通性诊断与并发测速。
- **阅读器核心体验**：
  - 支持**卷纸条漫（无缝上下章连续拼接 + 跨章图片预热）**、**普通翻页（LTR）**与**日漫翻页（RTL）**三种模式，并支持单本独立记忆。
  - 支持分块缩放、暖色护眼滤镜、3×3 自定义触控热区、音量键与键盘/手柄映射、自动滚动阅读、正序/倒序目录双向联动。
  - 深度适配手机与平板大屏（自适应网格列数、横竖屏独立卷纸幅宽约束、宽屏 `NavigationRail` 导航）。
- **离线与隐私资产**：
  - 支持离线分章下载（仅 Wi-Fi 开关、单页失败跳过与重试、`.nomedia` 隔离）与离线优先阅读。
  - 支持本地目录 / ZIP / CBZ 漫画导入（含 Zip Slip 路径防护）与局域网 Wi-Fi 传书。
  - 支持无痕阅读、生物识别应用锁、后台防截屏遮罩、AES-GCM 加密 JSON 备份与标准 WebDAV 同步。
- **换源不丢进度**：基于逻辑作品、图源绑定与阅读进度三表解耦设计，支持跨源聚合搜索与章节进度自动对齐。

## 权限声明（仅 4 项最小权限）

`app/src/main/AndroidManifest.xml` 显式声明 `android:allowBackup="false"`，并仅申请以下 4 项权限：

| 权限 | 用途 |
| --- | --- |
| `android.permission.INTERNET` | 请求用户自行导入的自定义订阅与图源、WebDAV 同步及局域网 Wi-Fi 传书 |
| `android.permission.ACCESS_NETWORK_STATE` | 判断 Wi-Fi 状态（用于“仅 Wi-Fi 下载”）与网络状态检测 |
| `android.permission.POST_NOTIFICATIONS` | 展示离线下载进度与完成通知（未授权时静默降级） |
| `android.permission.USE_BIOMETRIC` | 可选的生物识别应用锁 |

不申请设备标识、定位、应用列表读取或全盘存储权限；无任何广告 SDK、分析 SDK 或后台遥测；纯 JVM/Kotlin 构建（无 C++ NDK `.so`）。

## 模块结构

```text
:app               宿主应用（Compose UI、Navigation、Koin DI、下载与 Wi-Fi 传书）
:feature:reader    独立漫画阅读器（状态机、卷纸连续拼接、翻页缩放、手势与按键控制）
:core:data         Room 持久化、DataStore 偏好与 AES-GCM 备份序列化
:core:network      OkHttp、Per-Host 限流、自定义 DNS / DoH 兜底、Cookie/UA 同步与 WebDAV 客户端
:core:rule-engine  纯 JVM 通用规则解析引擎与 Rhino 白名单沙箱（无 Android SDK 依赖）
:core:domain       纯 JVM 领域模型、ComicSource 契约与错误定义（无框架依赖）
```

## 编译与测试

环境要求：JDK 17、Android SDK（API 35 / Build Tools 35.0.0）。

```bash
# 运行全部 6 个模块的单元测试
./gradlew :core:domain:test :core:rule-engine:test :core:network:testDebugUnitTest :core:data:testDebugUnitTest :feature:reader:testDebugUnitTest :app:testDebugUnitTest --no-daemon

# 构建 Debug 与 Release APK
./gradlew assembleDebug assembleRelease --no-daemon
```

如需正式签名打包，可在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略），配置 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`。

## 免责声明

PureComic 是一款**纯本地与自定义规则阅读器工具**，开源仓库及官方构建产物中**不内置任何图源、不提供任何密钥、不托管也不提供任何漫画内容**，仅供个人学习与技术交流使用。用户自行导入的本地文件、自定义规则或第三方订阅所涉及的内容版权与合法性由用户自行承担，请严格遵守所在地区法律法规及著作权相关规定。

## License

本项目基于 [MIT License](LICENSE) 开源。
