# AWAKEN 1.1.0

AWAKEN 仅供非商业使用，适用于 Android 8.0 及以上。下载 `AWAKEN-1.1.0.apk` 安装即可。已安装 1.0.0 正式版可直接覆盖升级，无需卸载。

- 新增 ESP32 仪表热点读取和蓝牙直连，覆盖上游 11 类电池设备、18 个控制器选项（含 APT 自动识别）。保留原 APT F400。新增协议待实车验证，详见[型号和限制](https://github.com/otsid/AWAKEN#保护板和控制器)。
- 从「设置 → 车辆连接 → 保护板 / 控制器 → 来源」选择型号或仪表热点。仅查询车况，不调参、不控车。热点使用局域网明文 HTTP，请仅连接可信仪表。
- 可在七套主题之间切换，支持标准页、大仪表、音乐控制和本地骑行记录。
- 支持车机投屏与五键映射。实际分辨率和帧率由接收端与手机协商。
- 支持调用手机地图，可选开启导航通知提示。完整地图和语音由外部地图应用提供。
- 极核只需车架号和车辆令牌。无需另填应用 ID 或接口密钥。胎压自动识别。同车更新令牌可进入「极核 → 设置 → 车辆与云同步」。要保留本地记录并移除令牌，点「设置 → 关闭云同步」。
- 支持小牛和九号账号密码登录，可按车辆授权读取车况。极核支持电量、骑行和胎压同步。

GitHub 自动生成的源码压缩包用于编译 AWAKEN Dev。手机用户请下载下方的 `AWAKEN-1.1.0.apk`，可用 `SHA256SUMS.txt` 校验。

不同车型、固件和账号的兼容性可能不同。请停车后设置和测试。反馈问题时请勿上传账号凭证、车架号、位置或未脱敏的日志。

## 协议移植与致谢

感谢以下项目的作者和贡献者分享协议资料、实现代码与测试经验。

- **极核仪表与车况**　AWAKEN 参考了 [lswlc33 的几何面板](https://github.com/lswlc33/zeeho-dashboard-next) 的仪表连接与投屏流程，并对照其实现核对电量、骑行和胎压字段。
- **智能车联与五键操作**　适配 OPPO Car+ 时，参考了 [xmz28/CarWithin](https://github.com/xmz28/CarWithin) 的 CarLife 音视频格式、仪表按键定义和极核投屏协商流程。
- **PXC 投屏**　6.2 英寸仪表的消息格式参考了 [gyqworld/ZYNPG_JH 的实现](https://github.com/gyqworld/ZYNPG_JH/commit/802bee75ea73e66fb41476ca183923639ec71cb5)。
- **九号车辆通信**　AWAKEN 将 [kxn/ninebot-recon](https://github.com/kxn/ninebot-recon) 的业务报文处理逻辑移植到 Java。该部分采用 MIT 许可证，版权归 kxn 所有。
- **蓝牙设备与仪表热点**　移植并修改 [wintsa123/esp32BMSGPS 的只读协议模块](https://github.com/wintsa123/esp32BMSGPS/tree/5db82a3ea0867c92b9f5575ac783db9376b72c97)，遵循 PolyForm Noncommercial 1.0.0。Required Notice: Copyright 2026 wintsa。许可全文随 APK 存放在 assets/licenses/esp32BMSGPS.txt。AWAKEN 仅供非商业使用。
- **蚂蚁保护板**　蓝牙只读状态解析依据 [syssi/esphome-ant-bms](https://github.com/syssi/esphome-ant-bms) 的公开报文说明独立实现。
- **二维码识别**　车机扫码使用 [ZXing Core 3.5.3](https://github.com/zxing/zxing)，采用 Apache 2.0 许可证。

九号协议移植和 ZXing 的版权与许可文本随 APK 提供，分别位于 `assets/licenses/LICENSE.kxn` 和 `assets/licenses/ZXing.txt`。

[安装说明](https://github.com/otsid/AWAKEN#readme) · [隐私说明](https://github.com/otsid/AWAKEN/blob/main/PRIVACY.md)
