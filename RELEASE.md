# AWAKEN 1.3.5

适用于 Android 8.0 及以上，仅供非商业使用。手机用户请下载 **AWAKEN-1.3.5.apk**。已安装 1.0.0 或 1.1.0 正式版的用户可直接覆盖升级，无需卸载。请停车后操作。

**升级前请保留已绑定的热点。** 本版移除了扫码连接和从图片识别，不再申请相机权限。若 Android 互联要求核对序列号，请选择「连接已存热点」。没有匹配记录时投屏会停止。清除旧绑定后，本版无法重新录入序列号。

## 本次更新

- **车机投屏**　「手动连接」可直接选「Wi-Fi 直连」，也可使用当前 Wi-Fi。保留自动识别车机热点、已记住的仪表和投屏记录。
- **极核原生互联**　修复视频重置导致断开、同一连接重启媒体时重复发送首帧前缀的问题。已通过模拟测试，实车恢复表现待验证。
- **手机导航**　可在「设置 → 导航」配置并验证自己的高德 Web 服务 Key。查到地址后可选「高德导航」或「先看路线」，由手机高德处理语音与偏航。普通外部导航仍可免填 Key 使用。
- **转速估算车速**　在「车辆连接 → 控制器 → 车速来源」设置轮胎规格、减速比和极对数，可用 GPS 辅助校准。里程与导航继续使用 GPS。估算值仅供参考。
- **控制器和保护板**　改进 APT A8 读取 F400、智科双通道选择和部分保护板连续报文处理，修复短应答导致旧读数显示为最新的问题。[查看型号与限制](https://github.com/otsid/AWAKEN/blob/v1.3.5/README.md#保护板和控制器)

## 下载与校验

用同一版本的 `SHA256SUMS.txt` 核对安装包。GitHub 自动生成的源码压缩包用于自行编译 AWAKEN Dev，与正式版使用独立包名和签名。反馈问题时请勿上传账号凭证、车架号、位置或未脱敏的日志。

[隐私说明](https://github.com/otsid/AWAKEN/blob/v1.3.5/PRIVACY.md) · [署名与许可](https://github.com/otsid/AWAKEN/blob/v1.3.5/NOTICE.md)

## 协议移植与致谢

感谢以下项目的作者和贡献者分享协议资料、实现代码与测试经验。

- **极核仪表与车况**　AWAKEN 参考了 [lswlc33 的几何面板](https://github.com/lswlc33/zeeho-dashboard-next) 的仪表连接与投屏流程，并对照其实现核对电量、骑行和胎压字段。
- **智能车联与五键操作**　适配 OPPO Car+ 时，参考了 [xmz28/CarWithin](https://github.com/xmz28/CarWithin) 的 CarLife 音视频格式、仪表按键定义和极核投屏协商流程。
- **PXC 投屏**　6.2 英寸仪表的消息格式参考了 [gyqworld/ZYNPG_JH 的实现](https://github.com/gyqworld/ZYNPG_JH/commit/802bee75ea73e66fb41476ca183923639ec71cb5)。
- **九号车辆通信**　AWAKEN 将 [kxn/ninebot-recon](https://github.com/kxn/ninebot-recon) 的业务报文处理逻辑移植到 Java。该部分采用 MIT 许可证，版权归 kxn 所有。
- **蓝牙设备与仪表热点**　移植并修改 [wintsa123/esp32BMSGPS 的只读协议模块](https://github.com/wintsa123/esp32BMSGPS/tree/5db82a3ea0867c92b9f5575ac783db9376b72c97)，遵循 PolyForm Noncommercial 1.0.0。Required Notice: Copyright 2026 wintsa。许可全文随 APK 存放在 assets/licenses/esp32BMSGPS.txt。AWAKEN 仅供非商业使用。
- **蚂蚁保护板**　蓝牙只读状态解析依据 [syssi/esphome-ant-bms](https://github.com/syssi/esphome-ant-bms) 的公开报文说明独立实现。

九号协议移植的版权与许可文本随 APK 提供，位于 `assets/licenses/LICENSE.kxn`。
