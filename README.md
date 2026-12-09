# Bydkz Mini

**影响端范围：仅 Android。**

单体 APK 车控应用：前端 UI 与业务服务在**同一进程**内运行，不监听端口、不使用 `127.0.0.1`、不使用局域网 IP、不依赖 Termux 或任何外部服务端。

---

## 1. 它是什么

| 角色 | 来源 | 处理方式 |
| --- | --- | --- |
| 业务后端 | `ccrr56/Bydkz-Linux` | Node.js 协议栈完整移植为 Kotlin，同进程直接函数调用 |
| 前端参考 | `Qcby/Bydkz` 的 APK | 参考功能集合与交互文案，UI 用 Jetpack Compose 重写，不复制其 DEX/资源 |
| 协议基础 | `linguo2625469/BYD-re`、`jkaberg/pyBYD` | 间接引用，WBSK 表与指令结构来自 Bydkz-Linux 中的实现 |

后端到比亚迪云端仍然走 HTTPS（`dilinksuperappserver-cn.byd.auto`）。这是远程控车的必要链路，**不属于** APP 与业务服务之间的本地 HTTP 调用。

---

## 2. 架构

```
┌─ 同一个 Android 进程 ─────────────────────────────┐
│  MainActivity (Compose)                            │
│      │ 同进程函数调用                              │
│      ▼                                             │
│  BydEngine ── Mappings ── BydClient ── Envelope    │
│      │                        │        └─ Wbsk     │
│      │                        └─ Transport(HTTPS)  │
│  ProximityService (BLE RSSI ──► BydEngine)         │
│  AppLogger ──► Download/BydkzMini/bydkz-mini.log   │
└────────────────────────────────────────────────────┘
              │
              ▼ HTTPS
      比亚迪云端（国内版协议）
```

关键点：
- 前端调后端是 `BydEngine.execute(id)`，不是 HTTP 请求。
- 没有 `ServerSocket`、没有 `HttpServer`、没有 `api_host` 配置。
- 账号、密码、控车 PIN、token/cookie 存在 `EncryptedSharedPreferences`（MasterKey / Android Keystore）。

---

## 3. 目录

```
app/src/main/java/com/example/bydkzmini/
├── MainActivity.kt          界面、账号配置、车控按钮
├── ProximityService.kt       BLE 近场前台服务
├── BydEngine.kt              进程内业务内核、安全存储
├── AppLogger.kt              文件日志与崩溃捕获
└── protocol/
    ├── Json.kt               保序 JSON 序列化/解析
    ├── Crypto.kt             MD5/SHA1Mixed/SHA256/AES-CBC
    ├── BydConfig.kt          协议设备参数
    ├── BydSession.kt         会话模型
    ├── WbskTables.kt         WBSK 白盒 AES 表（16 张）
    ├── Wbsk.kt               两层信封加解密
    ├── Envelope.kt           登录/车况/GPS/控车信封构造
    ├── Transport.kt          HTTPS POST + Cookie + 解壳
    ├── BydClient.kt          登录/会话恢复/车辆/车况/指令
    ├── Commands.kt           指令表与参数模型
    └── Mappings.kt           id → 云端指令分发、状态字段映射
```

---

## 4. 构建

### GitHub Actions（推荐）
1. 推送到 `main` 或手动触发 `workflow_dispatch`。
2. `.github/workflows/build.yml` 会：
   - 装 JDK 17 + Android SDK + Gradle 8.9；
   - 从仓库 Secret 还原**固定签名** keystore（`KEYSTORE_B64` / `KEYSTORE_PASSWORD` / `KEY_PASSWORD` / `KEYSTORE_ALIAS`）；
   - 执行 `gradle assembleRelease`；
   - `apksigner verify --print-certs` 校验证书指纹；
   - 上传 `bydkz-mini-release` artifact，里面有 `app-release.apk`。

**签名策略**：keystore 固定不变，每次发版只改 `versionCode`/`versionName`，因此新版本可以直接覆盖安装，不需要卸载。缺 Secret 时构建会直接失败，不会悄悄换成随机签名。

### 本地
用 Android Studio 打开目录，JDK 17，Gradle 8.9，AGP 8.7.3。需要签名时在环境变量里给：
`KEYSTORE_FILE`、`KEYSTORE_PASSWORD`、`KEYSTORE_ALIAS`、`KEY_PASSWORD`。

---

## 5. 使用

1. 安装 APK。
2. 授权：位置（Android 12 以下）、附近设备、通知（Android 13+）。Android 9 以下还需存储权限用于写日志。
3. 底部四个页签：**首页 / 车况 / 设备 / 设置**。
   - 首页顶部是车辆状态卡：锁状态、电量、纯电续航、总里程；电量下面一排是**充电信息**（充电中 / 功率 kW / 预计充满时间），右上角是刷新。
   - 首页「常用功能」固定**一排四个**（默认解锁、上锁、关全车窗、一键锁车），可在设置里增删和排序。
   - 常用功能下面按「车门与车窗 / 空调与座椅 / 车况与定位」列出其余全部指令，已在常用里的不重复。
   - 长按桌面图标出现的快捷方式，自动取「常用功能」的前四个。
   - 每次控车指令执行完，2.5 秒后自动回读一次车况，锁/窗/空调/后备箱状态自动更新，不用手刷。
   - 车况页：车门（开关·锁）、车窗与盖（四窗/天窗/前舱盖/后备箱）、空调（开关/温度/风量/循环）、充电、能量与里程、胎压、车辆状态。
   - 设备页开关近场感应、调阈值、绑定车辆蓝牙。

### 一键锁车（`yssc`）

依次下发 **关全车窗 → 下电（POWEROFF）→ 锁车**。其中 `POWEROFF` 在现有公开协议里没有可靠定义，失败只写日志、不中断流程，保证锁车一定执行；返回提示会写清三步各自的结果。
4. 在「设置」页填写手机号、登录密码、6 位控车 PIN，VIN 可留空，点**「保存并测试」**。会真实登录一次并读取车辆列表，成功后表单自动收起成一张配置摘要卡（显示手机号与 VIN），需要改动再点「修改」。
5. 首次操作会登录比亚迪云端（可能把官方 APP 踢下线一次）。按钮间隔小于 1.2 秒会被限流，避免云端返回「网络繁忙」。

---

## 5.1 常见云端错误码

| code | 含义 | 处理 |
| --- | --- | --- |
| `240` | 该功能需要车主认证 | **授权（共享）账号的 `identifierType` 必须是 1，车主账号才是 0**（Xposed 抓包结论，见参考来源）。客户端遇到 240 会自动切换标识重试一次，并按账号记住结论，设置页会显示「车主账号 / 授权账号」。两个标识都被拒，才说明该账号在官方 APP 里没拿到远程控制授权。 |
| `2` | 网络繁忙 | 自动重试一次；仍失败则稍后再点。连续快速点击也会触发。 |
| `283` | 需熄火才能远程关窗 | 车辆熄火后再执行「一键关窗」。 |
| `22/224/226` | 会话失效 | 自动重登录一次后重试。 |

> 换账号后会清掉旧会话再登录，避免拿上一个人的 token 打云端。同账号重复「保存并测试」不会重复登录（复用本地会话），减少被踢。

---

## 6. 日志

**位置：手机内部存储 `Download/BydkzMini/bydkz-mini.log`**（应用界面也会显示该路径）。

记录内容：
- 应用启动、日志系统初始化；
- 账号配置保存（手机号只记前 3 位）；
- 每个车控按钮点击、指令 id、返回结果或失败原因；
- 协议层登录/会话恢复/重登提示；
- BLE 触发解锁/锁车的时间、设备名、RSSI；
- 未捕获异常的完整堆栈（`CRASH` 标签）。

日志不记录密码、PIN、token、cookie 明文。

---

## 7. 已知限制与风险

- 项目基于非官方协议逆向，**仅供个人学习研究**，账号风控、车辆安全等风险自负。
- 与官方 APP 同账号会互踢：协议单会话机制所致。
- 车窗指令与车型/车辆状态强相关：云端返回 `283` 表示车辆未熄火，远程关窗被拒；`车窗透气` 依赖车型支持，原说明也提到部分车辆不支持。协议层对 `code=2 网络繁忙` 会自动重试一次，仍失败会在界面显示云端原文。
- 空调指令使用 `OPENAIR` / `CLOSEAIR`，部分车型会伴随上电/下电，这是云端指令行为，不是本地误调。空调下发后会额外读一次车况并写入日志（`vehicleState`），便于确认。
- 蓝牙只做 RSSI 距离感知，指令仍走云端；手机离开网络时无法控车。
- 车况字段是枚举而非布尔，取值容易搞反（v1.5.0 已修正）：车门锁 `0=不可用 / 1=未上锁 / 2=已上锁`，车窗 `1=关闭 / 2=打开`，车门与后备箱 `0=关闭 / 1=打开`，充电 `chargeState 1=充电中 / 0=未充电`。旧版把锁值 1 当已锁，导致官方 APP 显示已上锁、本应用显示未上锁。
- 充电功率与剩余时间依赖车型是否上报 `chargingPower` / `fullHour` / `fullMinute`；未上报时显示 `--`，日志 `STATUS 车况字段：…` 可看到本车实际返回了哪些键。
- `minSdk 24`，`targetSdk 35`。

---

## 8. 参考来源

- https://github.com/ccrr56/Bydkz-Linux （后端协议、WBSK 表、指令映射）
- https://github.com/Qcby/Bydkz （安卓 APP 功能集合与界面参考）
- https://github.com/linguo2625469/BYD-re （WBSK / 登录协议逆向）
- https://github.com/BeYourDreams/byd_china （国内版协议；`identifierType=1` 对应授权账号的抓包结论出自此处）
- https://github.com/jkaberg/pyBYD （车控参数模型，MIT）

比亚迪、BYD 等商标归各自所有者所有，本项目与比亚迪官方无关。
