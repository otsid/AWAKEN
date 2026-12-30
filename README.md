# AWAKEN

面向两轮车的 Android 骑行仪表，支持七套主题、车辆数据、音乐控制和车机投屏。

**[下载 AWAKEN 1.0.0](https://github.com/otsid/AWAKEN/releases/download/v1.0.0/AWAKEN-1.0.0.apk)**　·　[版本记录](https://github.com/otsid/AWAKEN/releases)　·　[校验值](https://github.com/otsid/AWAKEN/releases/download/v1.0.0/SHA256SUMS.txt)

适用于 Android 8.0 及以上。请停车后安装、配对和设置路线。

## 安装

1. 下载 `AWAKEN-1.0.0.apk`。本版仅提供一个通用 APK。可用同一版本的 `SHA256SUMS.txt` 校验文件。
2. 在手机上打开 APK，按 Android 提示确认安装。若系统报告签名不匹配，请取消并核对文件来源。
3. 打开「AWAKEN」。包名为 `io.github.otsid.awaken`，无需设为默认桌面。

安装过同包名 7.x 测试包的用户请手动下载本次 APK 覆盖安装。内部版本号已递增，原测试包的更新检查可能无法识别新的版本系列。包名为 `local.roaddeck` 的测试应用可并存，数据相互独立。

## 添加自己的车辆

进入「设置 → 车辆连接 → 车辆选择」，选择品牌。三种品牌都保留 JSON 导入，也可以直接填写。

- **极核**　点「绑定极核」，填写车架号和车辆令牌。只记录本地骑行时可只填车架号。
- **小牛**　点「登录小牛」，填写手机号或邮箱和密码。
- **九号**　点「登录九号」，填写中国大陆手机号和密码。

更换账号时点「账号 → 账号密码登录」。原有手填授权和 JSON 导入仍可在「账号」或「设置」中找到。

授权信息只使用品牌或获授权工具提供给本人的资料，请勿把密码、短信验证码当令牌填写。小牛和九号通过手填授权或账号密码登录时，读到车辆后才替换本机凭证。

### 极核云同步

极核只需车架号和车辆令牌。无需另填应用 ID 或接口密钥。胎压自动识别。同车更新令牌可进入「极核 → 设置 → 车辆与云同步」。要保留本地记录并移除令牌，点「设置 → 关闭云同步」。

AWAKEN 会先向极核核对车辆列表，验证通过后才替换原配置。可用数据取决于车辆、传感器和接口授权范围。「清除配置」会一并清除本机车架号和授权。

## 导航

- 先安装手机地图。进入「设置 → 导航 → 导航应用」，选择已安装的高德、百度、Google 地图或系统地图。无需填写地图 Key。
- 打开导航页，搜索目的地，或设置家和公司。请在外部地图中确认目的地、出行方式和路线。若当前地图不支持相关操作，请更换地图或直接在地图中操作。
- 可选的「导航提示」需要单独同意并授予通知使用权。启动导航后切回 AWAKEN，支持的地图通知可显示为文字提示。若通知格式不兼容或提示过期，可能不显示。请以地图应用的实际指引为准。
- 完整地图和声音由手机地图应用提供。AWAKEN 仪表投屏不会自动转播外部地图画面。本应用没有高德内嵌地图、在线天气或高德融合定位。

## 投屏和更新

- 在「设置 → 设备 → 车机连接」中选择所需画面，按仪表提示操作。尺寸和帧率取决于接收端协商与设备能力。实车和第三方车联兼容性因设备而异。
- AWAKEN 导航页的车把菜单可切换仪表、音乐与车况。无法用此菜单操控手机上的外部地图。仅识别旧包名的几何面板无法直接联动。
- 在「设置 → 设备 → 关于 AWAKEN」中手动检查 GitHub 更新。找到新版后可查看说明或在浏览器中下载，由 Android 确认安装。
- 详见 [隐私说明](PRIVACY.md) 和 [版本说明](RELEASE.md)。

签名证书 SHA-256 为 `FAF7AFCEAA4AB5BB0F4E91E967E72572F7D409CED2CD9A42FFFCC8853A143627`。

## 协议移植与致谢

感谢以下项目的作者和贡献者分享协议资料、实现代码与测试经验。

- **极核仪表与车况**　AWAKEN 参考了 [lswlc33 的几何面板](https://github.com/lswlc33/zeeho-dashboard-next) 的仪表连接与投屏流程，并对照其实现核对电量、骑行和胎压字段。
- **智能车联与五键操作**　适配 OPPO Car+ 时，参考了 [xmz28/CarWithin](https://github.com/xmz28/CarWithin) 的 CarLife 音视频格式、仪表按键定义和极核投屏协商流程。
- **PXC 投屏**　6.2 英寸仪表的消息格式参考了 [gyqworld/ZYNPG_JH 的实现](https://github.com/gyqworld/ZYNPG_JH/commit/802bee75ea73e66fb41476ca183923639ec71cb5)。
- **九号车辆通信**　AWAKEN 将 [kxn/ninebot-recon](https://github.com/kxn/ninebot-recon) 的业务报文处理逻辑移植到 Java。该部分采用 MIT 许可证，版权归 kxn 所有。
- **蚂蚁保护板**　蓝牙只读状态解析依据 [syssi/esphome-ant-bms](https://github.com/syssi/esphome-ant-bms) 的公开报文说明独立实现。
- **二维码识别**　车机扫码使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing)，采用 Apache 2.0 许可证。

九号协议移植和 ZXing 的版权与许可文本随 APK 提供，分别位于 `assets/licenses/LICENSE.kxn` 和 `assets/licenses/ZXing.txt`。
