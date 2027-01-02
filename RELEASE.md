# AWAKEN 1.6.14

适用于 Android 8.0 及以上，仅供非商业使用。请停车后下载 **AWAKEN-1.6.14.apk** 并安装。已安装 1.0.0、1.1.0、1.3.5、1.5.1 或 1.6.6 正式版的用户可直接覆盖升级，无需卸载。

**请保留已绑定的车机热点。** 若 Android 互联要求核对序列号，请选择「连接已存热点」。清除旧绑定后，本版无法通过扫码重新录入序列号。

## 相比 1.6.6 的更新

- **玄白 MIST · 蝶影**　更新启动动效、驾驶模式切换和消息岛。仪表根据实时功率显示动力输出或回充，功率不可用时显示车速刻度。
- **玄白投屏**　音乐、导航、应用和设置沿用桌面的深色侧栏和控制中心。缺少专辑图时显示山影封面，修复紧凑屏大仪表收起按钮偏移。
- **仪表消息提醒**　在「设置 → 设备 → 消息提醒」中预览或开启。支持微信、QQ、TIM、企业微信和默认短信应用，默认关闭。开启后，手机仪表和桌面投屏都会显示应用名、发送人和一行正文。锁屏或息屏后隐藏消息。
- **蓝牙绑定与重连**　保护板和控制器按类别推荐型号，保留手动查找。确认并读到有效数据后可自动读取和断线重连。蓝宝和雁鑫需要重新输入配对信息，小哈只恢复广播监听。
- **GPS 智能自学习**　在「设置 → 车辆连接 → 控制器 → 车速来源」启用。控制器有实时转速时可自动学习换算系数，断连或偏差持续过大时回退 GPS。只影响车速显示，里程与导航仍用 GPS。

本次通过离线回归、正式版签名校验和 Dev 构建测试。玄白界面已用个人版在 USB 模拟车机上检查。公开版尚未完成实车验证，车速和设备读数仅供参考。

## 下载与校验

安装包 SHA-256 为 `64C3F666D1237D6B7F0EA0D8B57D32E2DA31AB62B6A1BADA56C0AC4B301E1CEC`。

用同一版本的 `SHA256SUMS.txt` 核对安装包。GitHub 自动生成的源码压缩包用于自行编译 AWAKEN Dev，与正式版使用独立包名和签名。反馈问题时请勿上传账号凭证、车架号、位置或未脱敏的日志。

[隐私说明](https://github.com/otsid/AWAKEN/blob/v1.6.14/PRIVACY.md) · [署名与许可](https://github.com/otsid/AWAKEN/blob/v1.6.14/NOTICE.md)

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
