#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "esp_bms_controller_protocol.h"

#ifdef __cplusplus
extern "C" {
#endif

/* yanxin 控制器协议（移植自 Motexa 2.7.0 的 v6.h1）。
 *
 * 帧格式：0xAA | len(=payload+4) | seq | flags | payload[len-4] | crcLo | crcHi
 * - CRC 为 CRC16/MODBUS，覆盖 [1 .. payload+3]（即除帧头 0xAA 外的全部内容）。
 * - flags bit1(0x02) = 逻辑包后续还有分片，seq 逐片递增，首片 seq 必须为 0。
 * - 首帧为“密码握手”：payload = 01 | scheme | pw0..pw3 | custHi | custLo。
 *   AWAKEN 仅发送一次用户提供的密码，固定客户号 0、方案 0x1F。 */

void esp_bms_ctrl_yanxin_reset(void);
bool esp_bms_ctrl_yanxin_build_start(uint8_t attempt, uint8_t *out, size_t *out_len);
bool esp_bms_ctrl_yanxin_build_poll(uint16_t step, uint32_t elapsed_ms, uint8_t *out, size_t *out_len);
bool esp_bms_ctrl_yanxin_feed(const uint8_t *chunk, size_t len);
void esp_bms_ctrl_yanxin_telemetry(esp_bms_ctrl_telemetry_t *out);

void esp_bms_ctrl_yanxin_set_password(const uint8_t *ascii4);

#ifdef __cplusplus
}
#endif
