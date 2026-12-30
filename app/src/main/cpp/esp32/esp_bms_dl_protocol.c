#include "esp_bms_bms_protocol.h"
#define DL_MAX_PAYLOAD 142

static uint16_t dl_le16(const uint8_t *bytes)
{
    return (uint16_t)(bytes[0] | ((uint16_t)bytes[1] << 8U));
}

static uint32_t dl_le32(const uint8_t *bytes)
{
    return dl_le16(bytes) | ((uint32_t)dl_le16(bytes + 2) << 16U);
}

bool dl_decode(const uint8_t *payload, size_t length, esp_bms_bms_telemetry_t *out)
{
    if (length < 46U) {
        return false;
    }
    bool named = length >= 78U && payload[0] >= 32U && payload[0] <= 126U;
    for (size_t i = 1U; named && i < 32U; ++i) {
        named = payload[i] == 0U || (payload[i] >= 32U && payload[i] <= 126U);
    }
    const size_t offset = length == DL_MAX_PAYLOAD || named ? 32U : 0U;
    const uint8_t *basic = payload + offset;
    const uint8_t cells = basic[1];
    const uint8_t sensors = basic[20];
    const uint16_t voltage = dl_le16(basic + 10);
    if (cells == 0U || cells > 32U || sensors > 9U || voltage > 6500U ||
        length < offset + 46U + (size_t)cells * 2U) {
        return false;
    }
    *out = (esp_bms_bms_telemetry_t) {
        .partial = true,
        .present_fields = ESP_BMS_BMS_FIELD_PACK_VOLTAGE | ESP_BMS_BMS_FIELD_CURRENT |
                          ESP_BMS_BMS_FIELD_TEMPERATURES,
        .pack_voltage_mv = voltage * 100U,
        .current_deci_amps = (int16_t)dl_le16(basic + 12),
        .soc_percent = dl_le16(basic + 18),
    };
    if (out->soc_percent <= 100U) {
        out->present_fields |= ESP_BMS_BMS_FIELD_SOC;
    }
    const uint32_t capacity = dl_le32(basic + 2);
    const uint32_t remaining = dl_le32(basic + 6);
    if (capacity <= UINT32_MAX / 100U) {
        out->total_capacity_mah = capacity * 100U;
        out->present_fields |= ESP_BMS_BMS_FIELD_TOTAL_CAPACITY;
    }
    if (remaining <= UINT32_MAX / 100U) {
        out->capacity_remaining_mah = remaining * 100U;
        out->present_fields |= ESP_BMS_BMS_FIELD_CAPACITY_REMAINING;
    }
    if (offset != 0U) {
        const uint32_t cycle_capacity = dl_le32(payload + 70);
        if (cycle_capacity <= UINT32_MAX / 100U) {
            out->total_cycle_mah = cycle_capacity * 100U;
            out->total_cycle_valid = true;
        }
    }
    for (size_t i = 0U; i < sensors && i < ESP_BMS_BMS_PROTOCOL_TEMP_MAX_COUNT; ++i) {
        const int8_t temp = (int8_t)basic[21U + i];
        out->temperature_valid[i] = temp >= -50 && temp <= 120;
        out->temperatures_celsius[i] = temp;
    }
    uint32_t sum = 0U;
    uint8_t valid = 0U;
    uint16_t minimum = UINT16_MAX;
    uint16_t maximum = 0U;
    for (size_t i = 0U; i < cells; ++i) {
        uint16_t mv = dl_le16(basic + 46U + i * 2U);
        if (mv > 10000U && mv != UINT16_MAX) {
            mv = (uint16_t)(((uint32_t)mv * 10U + 67U) / 134U);
        }
        if (mv >= 500U && mv <= 6000U) {
            minimum = mv < minimum ? mv : minimum;
            maximum = mv > maximum ? mv : maximum;
            sum += mv;
            ++valid;
        }
    }
    if (valid != 0U) {
        out->min_cell_voltage_mv = minimum;
        out->max_cell_voltage_mv = maximum;
        out->average_cell_voltage_mv = (uint16_t)(sum / valid);
        out->delta_cell_voltage_mv = maximum - minimum;
        out->present_fields |= ESP_BMS_BMS_FIELD_MIN_CELL | ESP_BMS_BMS_FIELD_MAX_CELL |
                               ESP_BMS_BMS_FIELD_AVERAGE_CELL | ESP_BMS_BMS_FIELD_DELTA_CELL;
    }
    if (offset != 0U && dl_le16(payload + 68) <= 5500U) {
        out->delta_cell_voltage_mv = dl_le16(payload + 68);
        out->present_fields |= ESP_BMS_BMS_FIELD_DELTA_CELL;
    }
    return true;
}
