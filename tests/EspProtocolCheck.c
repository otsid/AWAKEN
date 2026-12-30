#define TELEMETRY_TEST
#include "../app/src/main/cpp/telemetry.c"
#include "esp_fardriver_protocol.h"
#include <assert.h>
#include <stdio.h>

int main(void) {
    uint8_t out[ESP_BMS_CTRL_FRAME_MAX_LEN] = {0};
    int v[COUNT];
    const uint8_t digits[] = {1, 2, 3, 4, 5, 6};
    assert(esp_bms_ctrl_protocol_count() == 18);
    for (int id = 1; id <= 18; id++) {
        reset(id, NULL, 0);
        assert(esp_bms_ctrl_protocol_get(id));
        if (id == 7) {
            assert(!request(id, 0, false, 0, out));
            reset(id, (const uint8_t *)"test", 4);
            assert(request(id, 0, false, 0, out));
            assert(!request(id, 1, false, 0, out));
            assert(!request(id, 2, true, 0, out));
        } else {
            assert(request(id, 0, false, 0, out));
        }
        for (unsigned step = 0; step < 20; step++) {
            size_t n = request(id, step, step > 8, 2000, out);
            if (id == 1) assert(n == ESP_FARDRIVER_READ_REQUEST_LEN);
            if (id == 2) assert(n == 16 && out[7] == 0x40);
            if (id == 13 && step > 0) assert(n == 0);
            if (id == 14) assert(out[1] == 0xA2);
            if (id == 4 && step > 0) assert(out[3] == 0x20);
        }
        reset(id, NULL, 0);
    }
    for (int id = 101; id <= 110; id++) {
        reset(id, NULL, 0);
        if (id == 105) {
            assert(!request(id, 0, false, 0, out));
            reset(id, digits, sizeof(digits));
        }
        for (int j = 0; j < 10; j++) {
            size_t n = request(id, j, true, 0, out);
            assert((n > 0) == (id < 109));
            if (id == 106) assert(n == 9 && !memcmp(out, "stateread", 9));
            if (id == 102) assert(n == 7 && out[2] == 3);
        }
    }
    // Old FarDriver firmware: sum16, big endian, separate current and RPM pages.
    uint8_t voltage[16] = {0xaa, 1, 2, 0x58, 0, 4};
    voltage[14] = 1; voltage[15] = 9;
    reset(1, NULL, 0);
    assert(!decode(1, voltage, 7, v));
    assert(decode(1, voltage+7, 9, v) && v[MV] == 60000 && v[CENTI_A] == 100);
    uint8_t rpm[16] = {0xaa, 0, 0, 0, 0, 0, 0, 25};
    rpm[15] = 0xc3;
    assert(decode(1, rpm, 16, v) && v[MV] == INT_MIN && v[RPM] == 25);
    uint8_t hbb[] = "HBB123SOC100";
    assert(decode(109, hbb, sizeof(hbb)-1, v) && v[SOC] == 100 && v[MV] == INT_MIN);
    hbb[11] = '1';
    assert(!decode(109, hbb, sizeof(hbb)-1, v));
    uint8_t t[20] = {0x55, 0x14, 0x83, 0, 78, 0x17, 0x70};
    t[19] = 0xaa;
    reset(108, NULL, 0);
    assert(!decode(108, t, 13, v));
    assert(decode(108, t+13, 7, v) && v[MV] == 60000 && v[SOC] == 78);
    assert(!decode(108, t, 13, v));
    reset(108, NULL, 0);
    assert(!decode(108, t+13, 7, v));
    uint8_t x[25] = {0xec, 0x9f, 0, 65, 0x17, 0x70, 0, 10, 0x0b, 0xb8};
    x[14] = 30;
    for (unsigned i = 0; i < 24; i++) x[24] ^= x[i];
    reset(15, NULL, 0);
    assert(!decode(15, x, 18, v));
    assert(decode(15, x+18, 7, v) && v[RPM] == 100 && v[TEMP] == 25 && v[MV] == 60000);
    x[24] ^= 1;
    assert(!decode(15, x, 25, v));
    uint8_t dl[48] = {0, 1};
    dl[10] = 0x58; dl[11] = 2; dl[18] = 82; dl[46] = 0x10; dl[47] = 0x0e;
    assert(decode(110, dl, sizeof(dl), v) && v[SOC] == 82 && v[MV] == 60000);
    assert(!decode(110, dl, 47, v));
    puts("18 controller profiles, 10 battery extensions and synthetic frame checks passed");
}
