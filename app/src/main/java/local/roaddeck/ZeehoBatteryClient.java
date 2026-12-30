package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import local.roaddeck.ZeehoCloud.Reply;
import static local.roaddeck.ZeehoCloud.Item.*;

import java.util.Locale;

/**
 * 只读 ZEEHO/CFMOTO 云端动力电池数据。
 *
 * 字段口径对照 zeeho-dashboard-next：
 * - SOC：vehicleHomePageV2.data.bmssoc（兼容 soc）
 * - 电压/电流/功率/温度：batteryInfo/{vin}，兼容 batteryInfoList[0] 与首页兜底字段
 * - 充电状态：首页 chargeState；batteryInfo.chargeCode 作为兜底
 *
 * 本类为阻塞实现，必须在后台线程调用；不打印 token。
 */
final class ZeehoBatteryClient {
    private static final String APP_SECRET = RoadDeckLocal.BATTERY_SECRET;
    private static final String OK_CODE = "10000";
    static final class Reading {
        boolean ok;
        boolean auth;
        String message = "";
        Integer soc;
        Double voltage;
        Double current;
        Double power;
        Double tempC;
        Double rangeKm;
        VehicleProfile profile;
        /** 1=充电中，2=已充满，0=未充电，null=未知。 */
        Integer chargeState;
        String chargeText = "";

        boolean hasMetric() {
            return soc != null || voltage != null || current != null || power != null || tempC != null;
        }

        static Reading fail(String msg) {
            Reading r = new Reading();
            r.message = msg;
            return r;
        }

        static Reading authFail(String msg) {
            Reading r = fail(msg);
            r.auth = true;
            return r;
        }
    }

    private ZeehoBatteryClient() {
    }

    static String normalizeVin(String raw) {
        if (raw == null) return "";
        return raw.trim().toUpperCase(Locale.US);
    }

    static boolean validVin(String vin) {
        return vin != null && vin.matches("[A-Z0-9]{10,20}");
    }

    static Reading fetch(String token, String vin) {
        return fetch(token, vin, false);
    }

    static Reading fetch(String token, String vin, boolean includeRides) {
        if (APP_SECRET.isEmpty()) return Reading.fail("此版本未配置车辆云服务密钥");
        if (VehicleInput.access(token).isEmpty()) return Reading.authFail("未配置有效授权");
        return read(ZeehoCloud.direct(token, APP_SECRET), vin, includeRides);
    }

    static Reading read(ZeehoCloud.Reader cloud, String vin, boolean includeRides) {
        vin = normalizeVin(vin);
        if (!validVin(vin)) return Reading.fail("VIN 格式不正确，请检查车架号后重试");

        Reply homeResp = cloud.read(HOME, vin, null);
        if (homeResp.auth) return Reading.authFail("授权已失效");
        if (homeResp.json == null) return Reading.fail("车况接口无响应：" + homeResp.error);
        if (!OK_CODE.equals(homeResp.json.optString("code", ""))) {
            String code = homeResp.json.optString("code", "");
            String msg = homeResp.json.optString("message", "");
            if (ZeehoCloud.isAuthText(code + " " + msg)) return Reading.authFail("授权已失效");
            return Reading.fail("车况数据暂不可用");
        }

        JSONObject home = dataObject(homeResp.json);
        if (home != null && home.has("vinNo") && !vin.equals(home.optString("vinNo")))
            return Reading.fail("返回 VIN 与当前车辆不一致，已丢弃");

        Reply batteryResp = cloud.read(BATTERY, vin, null);
        if (batteryResp.auth) return Reading.authFail("授权已失效");

        JSONObject battery = null;
        String batteryError = "";
        if (batteryResp.json != null && OK_CODE.equals(batteryResp.json.optString("code", ""))) {
            battery = firstBatteryObject(dataObject(batteryResp.json));
        } else if (batteryResp.json != null) {
            String code = batteryResp.json.optString("code", "");
            String msg = batteryResp.json.optString("message", "");
            batteryError = "电量详情暂不可用";
            if (ZeehoCloud.isAuthText(code + " " + msg)) return Reading.authFail("授权已失效");
        } else {
            batteryError = batteryResp.error;
        }

        Reading r = new Reading();
        r.ok = true;
        r.profile = VehicleProfile.read("zeeho",vin,null,home);
        r.soc = integer(firstNumber(home, "bmssoc", "soc"), 0, 100);
        if (r.soc == null && battery != null)
            r.soc = integer(firstNumber(battery, "bmssoc", "soc"), 0, 100);

        r.voltage = bounded(firstNumber(battery, "voltage", "bmsVoltage"), 0, 150);
        if (r.voltage == null)
            r.voltage = bounded(firstNumber(home, "voltage", "bmsVoltage"), 0, 150);

        r.current = bounded(firstNumber(battery, "current", "bmsCurrent"), -1000, 1000);
        r.power = bounded(firstNumber(battery, "power", "batteryPower"), -100000, 100000);
        if (r.power == null)
            r.power = bounded(firstNumber(home, "batteryPower", "power"), -100000, 100000);

        r.tempC = temperature(firstNumber(battery, "batteryTemp", "temp", "temperature"));
        if (r.tempC == null)
            r.tempC = temperature(firstNumber(home, "batteryTemp", "temp"));

        r.rangeKm = bounded(firstNumber(home,
                "remainMileage", "hmiRidableMile", "residueMileage", "remainingMileage"), 0, 1000);

        String chargeCode = home == null ? "" : home.optString("chargeState", "");
        r.chargeText = home == null ? "" : home.optString("chargeText",
                home.optString("chargeStatus", ""));
        if ((chargeCode == null || chargeCode.isEmpty()) && battery != null)
            chargeCode = battery.optString("chargeCode", battery.optString("chargeState", ""));
        r.chargeState = parseChargeState(chargeCode, r.chargeText);

        if (!r.hasMetric()) {
            r.ok = false;
            r.message = batteryError.isEmpty()
                    ? "车辆未返回可用电量字段（可能休眠或车型不支持）"
                    : "电量接口未返回数据：" + batteryError;
        } else if (battery == null && !batteryError.isEmpty()) {
            r.message = "电量详情暂不可用，已显示首页基础数据";
        }
        if (includeRides && r.profile.historyAllowed) attachRides(cloud, vin, r);
        return r;
    }

    private static void attachRides(ZeehoCloud.Reader cloud, String vin, Reading r) {
        try {
            ZeehoRideClient.Rides rides = ZeehoRideClient.read(cloud, vin);
            if (rides.auth) {
                if (r.message == null || r.message.isEmpty()) r.message = "骑行记录登录态失效，请更新 token";
                return;
            }
            if (r.profile != null && rides.ok) {
                if (!rides.rides.isEmpty()) r.profile.rides = rides.rides;
                if (rides.monthKm != null && rides.monthKm >= 0) r.profile.monthKm = rides.monthKm;
                if (!rides.message.isEmpty() && (r.message == null || r.message.isEmpty()))
                    r.message = rides.message;
            }
        } catch (Exception ignored) {
            // 骑行接口失败不影响电量、胎压和定位主链路。
        }
    }

    private static Integer parseChargeState(String code, String text) {
        String c = code == null ? "" : code.trim();
        String t = text == null ? "" : text;
        if (t.contains("充满")) return 2;
        if ("1".equals(c)) return 1;
        if ("2".equals(c)) return 2;
        if ("0".equals(c)) return 0;
        return null;
    }

    private static Double temperature(Double value) {
        // 官方解析将 0 视为温度探头缺省值；真实 0℃ 环境温度在该接口上也难以与缺省区分。
        if (value == null || Math.abs(value) < 0.001) return null;
        return bounded(value, -50, 150);
    }

    private static JSONObject firstBatteryObject(JSONObject data) {
        if (data == null) return null;
        JSONObject direct = data.optJSONObject("batteryInfo");
        if (direct != null) return direct;
        JSONArray list = data.optJSONArray("batteryInfoList");
        if (list != null && list.length() > 0) {
            JSONObject first = list.optJSONObject(0);
            if (first != null) return first;
        }
        return data;
    }

    private static Double firstNumber(JSONObject o, String... keys) {
        if (o == null) return null;
        for (String key : keys) {
            Double v = number(o, key);
            if (v != null) return v;
        }
        return null;
    }

    private static Double number(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        if (v instanceof String) {
            try {
                double d = Double.parseDouble(((String) v).trim());
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private static Integer integer(Double value, int lo, int hi) {
        if (value == null || value < lo || value > hi) return null;
        return (int) Math.round(value);
    }

    private static Double bounded(Double value, double lo, double hi) {
        if (value == null || value < lo || value > hi) return null;
        return value;
    }

    private static JSONObject dataObject(JSONObject root) {
        Object data = root.opt("data");
        return data instanceof JSONObject ? (JSONObject) data : root;
    }
}
