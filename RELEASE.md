# AWAKEN 1.5.1

适用于 Android 8.0 及以上，仅供非商业使用。请停车后下载 **AWAKEN-1.5.1.apk** 并安装。已安装 1.0.0、1.1.0 或 1.3.5 正式版的用户可直接覆盖升级，无需卸载。

**请保留已绑定的车机热点。** 若 Android 互联要求核对序列号，请选择「连接已存热点」。清除旧绑定后，本版无法通过扫码重新录入序列号。

## 相比 1.3.5 的更新

- **SU7 座舱**　新增标准页和大仪表，可预览日夜配色和加速拖尾。标准页按投屏比例布局，避免拉伸图标和音乐封面。「智能」投屏也能看到加速拖尾。
- **挡位显示**　八套主题各有专属图标。标准页、大仪表和桌面投屏仅在收到有效挡位时显示，断开或数据过期后自动隐藏。
- **车速校准**　在「车辆连接 → 控制器 → 车速来源」对照转速、轮速和 GPS，可在 ±15% 内修正轮速。GPS 辅助校准收集 8 组稳定数据后，停车确认再生效。扩展蓝牙设备可分别保存参数。
- **控制器和保护板**　远驱 FarDriver、大泰、速牛和雁鑫可选「自动 · 设备优先」。改进速牛多通道识别、停车零速显示和多款控制器的长报文接收。设备超时会提示所在阶段。[查看型号与限制](https://github.com/otsid/AWAKEN/blob/v1.5.1/README.md#保护板和控制器)
- **投屏帧率**　新增「60 帧优先」。极核原生互联在负载升高时优先降低码率，投屏记录可查看各阶段耗时。实际帧率取决于仪表请求、编码能力、手机负载和网络。

本次已完成离线回归和模拟数据测试，实车表现仍待验证。车速和挡位读数仅供参考，请以原车仪表为准。

## 下载与校验

安装包 SHA-256 为 `D8A5CA519C48B68F226DFEE32849A6AE2C7F1ACC85CD6EBEDAC94C4E308A1096`。

用同一版本的 `SHA256SUMS.txt` 核对安装包。GitHub 自动生成的源码压缩包用于自行编译 AWAKEN Dev，与正式版使用独立包名和签名。反馈问题时请勿上传账号凭证、车架号、位置或未脱敏的日志。

[隐私说明](https://github.com/otsid/AWAKEN/blob/v1.5.1/PRIVACY.md) · [署名与许可](https://github.com/otsid/AWAKEN/blob/v1.5.1/NOTICE.md)

## 协议移植与致谢

感谢以下项目的作者和贡献者分享协议资料、实现代码与测试经验。

- **SU7 座舱**　视觉与动效参考 zeewho-labs 的 HyperMI 1.5.2，由 AWAKEN 使用 Android 原生绘图实现。
- **极核仪表与车况**　AWAKEN 参考了 [lswlc33 的几何面板](https://github.com/lswlc33/zeeho-dashboard-next) 的仪表连接与投屏流程，并对照其实现核对电量、骑行和胎压字段。
- **智能车联与五键操作**　适配 OPPO Car+ 时，参考了 [xmz28/CarWithin](https://github.com/xmz28/CarWithin) 的 CarLife 音视频格式、仪表按键定义和极核投屏协商流程。
- **PXC 投屏**　6.2 英寸仪表的消息格式参考了 [gyqworld/ZYNPG_JH 的实现](https://github.com/gyqworld/ZYNPG_JH/commit/802bee75ea73e66fb41476ca183923639ec71cb5)。
- **九号车辆通信**　AWAKEN 将 [kxn/ninebot-recon](https://github.com/kxn/ninebot-recon) 的业务报文处理逻辑移植到 Java。该部分采用 MIT 许可证，版权归 kxn 所有。
- **蓝牙设备与仪表热点**　移植并修改 [wintsa123/esp32BMSGPS 的只读协议模块](https://github.com/wintsa123/esp32BMSGPS/tree/5db82a3ea0867c92b9f5575ac783db9376b72c97)，遵循 PolyForm Noncommercial 1.0.0。Required Notice: Copyright 2026 wintsa。许可全文随 APK 存放在 assets/licenses/esp32BMSGPS.txt。AWAKEN 仅供非商业使用。
- **蚂蚁保护板**　蓝牙只读状态解析依据 [syssi/esphome-ant-bms](https://github.com/syssi/esphome-ant-bms) 的公开报文说明独立实现。

九号协议移植的版权与许可文本随 APK 提供，位于 `assets/licenses/LICENSE.kxn`。
