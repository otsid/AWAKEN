# AWAKEN 署名与许可

AWAKEN 自有代码适用 [PolyForm Noncommercial License 1.0.0](LICENSE)，仅限非商业使用。分发时请按许可证附上许可文本和所需声明。以下第三方组件遵循各自的许可。

Required Notice: Copyright 2026 otsid

## ESP32 协议

Required Notice: Copyright 2026 wintsa

[esp32BMSGPS 上游版本](https://github.com/wintsa123/esp32BMSGPS/tree/5db82a3ea0867c92b9f5575ac783db9376b72c97) 的协议代码位于 [esp32 目录](app/src/main/cpp/esp32)。AWAKEN 为 Android 的蓝牙只读查询、状态解析和 JNI 调用作了适配。该部分采用 [PolyForm Noncommercial 1.0.0](app/src/main/assets/licenses/esp32BMSGPS.txt)。

## 其他第三方组件

| 组件 | 用途 | 许可 |
| --- | --- | --- |
| [ninebot-recon](https://github.com/kxn/ninebot-recon) · Copyright (c) 2026 kxn | 九号业务报文的 Java 移植 | [MIT](app/src/main/assets/licenses/LICENSE.kxn) |
| [ZXing Core 3.5.3](https://github.com/zxing/zxing) · ZXing authors | 二维码识别 | [Apache License 2.0](app/src/main/assets/licenses/ZXing.txt) |
| [Oxanium](https://github.com/sevmeyer/oxanium) · Copyright 2019 The Oxanium Project Authors | 仪表字体 | [SIL Open Font License 1.1](app/src/main/assets/dials/mist/OFL.txt) |

开发 APK 的 `assets/licenses/` 包含项目、ESP32、九号和 ZXing 的许可文本。字体许可位于 `assets/dials/mist/OFL.txt`。仅用于运行本机测试的 Android JSON 不打包进应用。

更多协议资料来源见 [协议移植与致谢](README.md#协议移植与致谢)。
