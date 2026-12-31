# AWAKEN 1.6.6

适用于 Android 8.0 及以上，仅供非商业使用。请停车后下载 **AWAKEN-1.6.6.apk** 并安装。已安装 1.0.0、1.1.0、1.3.5 或 1.5.1 正式版的用户可直接覆盖升级，无需卸载。

**请保留已绑定的车机热点。** 若 Android 互联要求核对序列号，请选择「连接已存热点」。清除旧绑定后，本版无法通过扫码重新录入序列号。

## 相比 1.5.1 的更新

- **SU7 标准页**　「都市夜航」加入跨海弯桥、城市夜景和摩托车尾灯。车道虚线随车速移动，点击公路或底栏「导航」进入导航页。画面仅作装饰，请以实际路况和地图指引为准。
- **投屏布局**　修复 SU7 投屏后手机两侧留白和底栏五键选框过高的问题，保留原有触控范围。
- **投屏动效**　修复智能模式下 SU7 大仪表波纹和雷霆光效停顿的问题。玄白在切换投屏状态或重新开启动效后会恢复刷新。极简流畅和低功耗模式仍会减少或关闭背景动画。
- **八套主题**　移除点击和悬停时遮挡内容的灰框，保留按钮按压反馈和五键选中提示。
- **骑行记录**　修复长轨迹压缩后偶尔跨断点连线的问题。导入行程时严格校验 14 位日期时间，避免把无效日期改成月末。已保存的历史记录不会被改写。

本次已通过离线回归和模拟数据测试，尚未完成实车验证。

## 下载与校验

安装包 SHA-256 为 `90809C421C978B3191AB7297CEF2F18EE96B7F26C3BB4907AEFD0FC8BDB65F4E`。

用同一版本的 `SHA256SUMS.txt` 核对安装包。GitHub 自动生成的源码压缩包用于自行编译 AWAKEN Dev，与正式版使用独立包名和签名。反馈问题时请勿上传账号凭证、车架号、位置或未脱敏的日志。

[隐私说明](https://github.com/otsid/AWAKEN/blob/v1.6.6/PRIVACY.md) · [署名与许可](https://github.com/otsid/AWAKEN/blob/v1.6.6/NOTICE.md)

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
