// The Android main looper owns one battery and one controller session.
// See assets/licenses/esp32BMSGPS.txt for attribution and license.
#include <limits.h>
#include <string.h>
#include "esp_bms_controller_protocol.h"
#include "esp_bms_ctrl_yanxin.h"
#include "esp_bms_jk_protocol.h"
#include "esp_bms_jbd_protocol.h"
#include "esp_bms_daly_protocol.h"
#include "esp_bms_yanyang_protocol.h"
#include "esp_bms_bluebabe_protocol.h"
#include "esp_bms_mingtang_protocol.h"
#include "esp_bms_em02_protocol.h"
#include "esp_bms_tianpower_protocol.h"
#include "esp_bms_xiaoha_protocol.h"

bool dl_decode(const uint8_t *, size_t, esp_bms_bms_telemetry_t *);
bool awaken_yanxin_ready(void);
void awaken_fardriver_begin_notification(void);
void awaken_suniu_begin_notification(void);
void awaken_yuanqu_foc_begin_notification(void);
void awaken_hobbywing_begin_notification(void);
void awaken_datai_begin_notification(void);
void awaken_zhike_begin_notification(void);
static uint8_t stream[2048];
static size_t used;
static bool em02;

static void reset(int id, const uint8_t *code, size_t n) {
    if (id >= 101) {
        memset(stream, 0, sizeof(stream));
        used = 0;
        em02 = false;
        esp_bms_jk_reset();
        esp_bms_bluebabe_set_matching_code(id == 105 && n == 6 ? code : NULL);
    } else {
        const esp_bms_ctrl_protocol_t *p = esp_bms_ctrl_protocol_get(id);
        if (p) p->reset();
        esp_bms_ctrl_yanxin_set_password(id == 7 && n == 4 ? code : NULL);
    }
}

static size_t request(int id, unsigned step, bool online, unsigned elapsed, uint8_t *out) {
    size_t n = 0;
    switch (id) {
        case 101: return esp_bms_jk_poll_request(step % 2, out) ? 20 : 0;
        case 102: return esp_bms_jbd_poll_request(0, out) ? 7 : 0;
        case 103: return esp_bms_daly_probe_request(step % 5, out, &n) ? n : 0;
        case 104: return esp_bms_yanyang_poll_request(step % 4, out) ? 8 : 0;
        case 105: return esp_bms_bluebabe_poll_request(step % 2, out) ? 19 : 0;
        case 106: return esp_bms_mingtang_poll_request(0, out, &n) ? n : 0;
        case 107: return esp_bms_em02_poll_request(em02 ? 1 : 0, out) ? 8 : 0;
        case 108: return esp_bms_tianpower_poll_request(step % 2, out) ? 4 : 0;
    }
    const esp_bms_ctrl_protocol_t *p = esp_bms_ctrl_protocol_get(id);
    if (!p) return 0;
    // Handshake-dependent parsers advance only on a valid reply.
    bool start = step == 0 || (!online && (id == 6 || id == 9 || id == 10 ||
                 id == 12 || id == 18));
    bool ok = start ? p->build_start(step, out, &n) : p->build_poll(step, elapsed, out, &n);
    if (id == 7 && start) esp_bms_ctrl_yanxin_set_password(NULL);
    return ok && n <= ESP_BMS_CTRL_FRAME_MAX_LEN ? n : 0;
}

static bool battery(int id, const uint8_t *data, size_t len, esp_bms_bms_telemetry_t *b) {
#define INPUT stream, &used, sizeof(stream), data, len
    switch (id) {
        case 101: return esp_bms_jk_feed(INPUT, b);
        case 102: return esp_bms_jbd_feed(INPUT, b);
        case 103: return esp_bms_daly_feed(INPUT, b);
        case 104: return esp_bms_yanyang_feed(INPUT, b);
        case 105: return esp_bms_bluebabe_feed(INPUT, b);
        case 106: return esp_bms_mingtang_feed(INPUT, b);
        case 107: {
            uint8_t page;
            while (esp_bms_em02_feed(INPUT, &page, &em02, b)) {
                if (page == 1 && em02) return true;
                data = NULL;
                len = 0;
            }
            return false;
        }
        case 108: return esp_bms_tianpower_feed(INPUT, b);
        case 109:
            b->partial = true;
            b->present_fields = ESP_BMS_BMS_FIELD_SOC;
            return esp_bms_xiaoha_advertised_soc(data, len, &b->soc_percent);
        case 110: return len <= 142 && dl_decode(data, len, b);
        default: return false;
    }
#undef INPUT
}

enum { SOC, MV, CENTI_A, TEMP, DELTA, RPM, SPEED, GEAR, POWER, MOTOR, THROTTLE, FAULT, COUNT };
static bool decode(int id, const uint8_t *data, size_t len, int *v) {
    for (int i = 0; i < COUNT; i++) v[i] = INT_MIN;
    if (id >= 101) {
        // Consume the notification once, then drain complete pages without
        // appending bytes. Keep any trailing fragment for the next notification.
        size_t before;
        do {
            before = used + len;
            esp_bms_bms_telemetry_t b = {0};
            if (!battery(id, data, len, &b)) break;
            unsigned f = b.partial ? b.present_fields : UINT32_MAX;
            if (f & ESP_BMS_BMS_FIELD_SOC) v[SOC] = b.soc_percent;
            if (f & ESP_BMS_BMS_FIELD_PACK_VOLTAGE) v[MV] = b.pack_voltage_mv;
            if (f & ESP_BMS_BMS_FIELD_CURRENT) v[CENTI_A] = b.current_deci_amps * 10;
            if ((f & ESP_BMS_BMS_FIELD_DELTA_CELL) && (b.partial || b.min_cell_voltage_mv))
                v[DELTA] = b.delta_cell_voltage_mv;
            if (f & ESP_BMS_BMS_FIELD_TEMPERATURES) {
                v[TEMP] = INT_MIN;
                for (unsigned i = 0; i < ESP_BMS_BMS_PROTOCOL_TEMP_MAX_COUNT; i++)
                    if (b.temperature_valid[i] && b.temperatures_celsius[i] > v[TEMP])
                        v[TEMP] = b.temperatures_celsius[i];
            }
            len = 0;
        } while (id <= 108 && used && used < before);
        if (id == 107 && !em02) return false;
    } else {
        const esp_bms_ctrl_protocol_t *p = esp_bms_ctrl_protocol_get(id);
        switch (id) {
            case 1: awaken_fardriver_begin_notification(); break;
            case 3: awaken_yuanqu_foc_begin_notification(); break;
            case 6: awaken_suniu_begin_notification(); break;
            case 5: awaken_datai_begin_notification(); break;
            case 11: awaken_zhike_begin_notification(); break;
            case 16: awaken_hobbywing_begin_notification(); break;
        }
        if (!p || !p->feed(data, len) || (id == 7 && !awaken_yanxin_ready())) return false;
        esp_bms_ctrl_telemetry_t c = {0};
        p->telemetry(&c);
        if (c.voltage_valid) v[MV] = c.voltage_deci_v * 100;
        if (c.current_valid) v[CENTI_A] = c.current_centi_a;
        if (c.controller_temp_valid) v[TEMP] = c.controller_temp_c;
        if (c.rpm_valid) v[RPM] = c.rpm;
        // These three can drive device-priority speed. Reject fallback tires
        // and parameter-only pages. Datai carries a direct speed in its RTD page.
        bool derived = id == ESP_BMS_CTRL_TYPE_FARDRIVER || id == ESP_BMS_CTRL_TYPE_SUNIU ||
                       id == ESP_BMS_CTRL_TYPE_YANXIN;
        if (c.speed_valid && (!derived || (c.controller_speed_params_valid && c.rpm_valid)))
            v[SPEED] = c.speed_deci_kmh;
        // 256 is outside the wire byte range. See EspData.REVERSE.
        if (c.gear_valid) v[GEAR] = c.gear_reverse ? 256 : c.gear;
        if (c.power_valid) v[POWER] = c.power_w;
        if (c.motor_temp_valid) v[MOTOR] = c.motor_temp_c;
        if (c.throttle_valid) v[THROTTLE] = c.throttle_percent;
        if (c.fault_valid) v[FAULT] = c.fault_code;
    }
    for (int i = 0; i < COUNT; i++) if (v[i] != INT_MIN) return true;
    return false;
}

#ifndef TELEMETRY_TEST
#include <jni.h>
#define BRIDGE(name) JNIEXPORT JNICALL Java_local_roaddeck_EspLink_##name
void BRIDGE(resetProtocol)(JNIEnv *env, jclass cls, jint id, jbyteArray code) {
    uint8_t buf[6] = {0};
    int n = code ? (*env)->GetArrayLength(env, code) : 0;
    if (n > 0 && n <= 6) (*env)->GetByteArrayRegion(env, code, 0, n, (jbyte *)buf);
    reset(id, buf, n);
    memset(buf, 0, sizeof(buf));
}
jbyteArray BRIDGE(query)(JNIEnv *env, jclass cls, jint id, jint step, jboolean online, jint elapsed) {
    uint8_t buf[ESP_BMS_CTRL_FRAME_MAX_LEN] = {0};
    int n = request(id, step, online, elapsed, buf);
    if (!n) return NULL;
    jbyteArray out = (*env)->NewByteArray(env, n);
    if (out) (*env)->SetByteArrayRegion(env, out, 0, n, (jbyte *)buf);
    return out;
}
jintArray BRIDGE(feed)(JNIEnv *env, jclass cls, jint id, jbyteArray bytes) {
    uint8_t buf[AWAKEN_BLE_NOTIFICATION_MAX];
    int n = bytes ? (*env)->GetArrayLength(env, bytes) : 0;
    if (n <= 0 || n > sizeof(buf)) return NULL;
    (*env)->GetByteArrayRegion(env, bytes, 0, n, (jbyte *)buf);
    int v[COUNT];
    if (!decode(id, buf, n, v)) return NULL;
    jintArray out = (*env)->NewIntArray(env, COUNT);
    if (out) (*env)->SetIntArrayRegion(env, out, 0, COUNT, v);
    return out;
}
#endif
