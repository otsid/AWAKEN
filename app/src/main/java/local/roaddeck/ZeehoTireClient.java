package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import local.roaddeck.ZeehoCloud.Reply;
import static local.roaddeck.ZeehoCloud.Item.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 只读 ZEEHO/CFMOTO 云端胎压客户端。
 *
 * 仅发送 GET：传感器类型探测 + tire/monitoring。签名/字段口径对照开源实现
 * zeeho-dashboard-next（ApiClient.java / CouiEndpoints.kt）。
 *
 * 本类为阻塞实现，必须在后台线程调用；不打印 token。
 */
final class ZeehoTireClient {
    private static final String APP_SECRET = RoadDeckLocal.TIRE_SECRET;
    private static final String OK_CODE = "10000";
    static final class Wheel {
        final int position; // 1=前 2=后
        final Double bar;
        final Double tempC;
        final boolean warning;
        final String sensorId;

        Wheel(int position, Double bar, Double tempC, boolean warning, String sensorId) {
            this.position = position;
            this.bar = bar;
            this.tempC = tempC;
            this.warning = warning;
            this.sensorId = sensorId;
        }
    }

    static final class Result {
        boolean ok;
        boolean auth;
        String message = "";
        String sensorType = "";
        final List<Wheel> wheels = new ArrayList<>();

        static Result fail(String msg) {
            Result r = new Result();
            r.message = msg;
            return r;
        }

        static Result authFail(String msg) {
            Result r = fail(msg);
            r.auth = true;
            return r;
        }

        Wheel position(int pos) {
            for (Wheel w : wheels) if (w.position == pos) return w;
            return null;
        }
    }

    private ZeehoTireClient() {
    }

    static String normalizeVin(String raw) {
        if (raw == null) return "";
        return raw.trim().toUpperCase(Locale.US);
    }

    static boolean validVin(String vin) {
        return vin != null && vin.matches("[A-Z0-9]{10,20}");
    }

    /** 阻塞拉取。sensorPref 为 AUTO/INTERNAL/EXTERNAL。 */
    static Result fetch(String token, String vin, String sensorPref) {
        if (APP_SECRET.isEmpty()) return Result.fail("此版本未配置车辆云服务密钥");
        if (VehicleInput.access(token).isEmpty()) return Result.authFail("未配置有效授权");
        return read(ZeehoCloud.direct(token, APP_SECRET), vin, sensorPref);
    }

    static Result read(ZeehoCloud.Reader cloud, String vin, String sensorPref) {
        vin = normalizeVin(vin);
        if (!validVin(vin)) return Result.fail("VIN 格式不正确，请检查车架号后重试");

        String sensorType = sensorPref;
        if (sensorType == null || sensorType.isEmpty() || "AUTO".equals(sensorType)) {
            String[] detected = detectSensorType(cloud, vin);
            if (detected[0] == null) {
                Result r = Result.fail(detected[1] == null ? "无法确定胎压传感器类型" : detected[1]);
                if ("AUTH".equals(detected[1])) return Result.authFail("登录已过期，请重新填写 token");
                return r;
            }
            sensorType = detected[0];
        }

        if (!"INTERNAL".equals(sensorType) && !"EXTERNAL".equals(sensorType)) return Result.fail("传感器类型无效");
        Reply resp = cloud.read(TIRES, vin, sensorType);
        if (resp.auth) return Result.authFail("授权已失效");
        if (resp.json == null) return Result.fail("胎压接口无响应：" + resp.error);

        JSONObject json = resp.json;
        if (!OK_CODE.equals(json.optString("code", ""))) {
            String code = json.optString("code", "");
            String msg = json.optString("message", "");
            if (ZeehoCloud.isAuthText(code + " " + msg)) return Result.authFail("授权已失效");
            return Result.fail("胎压数据暂不可用");
        }

        JSONObject data = dataObject(json);
        if (data != null && data.has("vinNo") && !vin.equals(data.optString("vinNo")))
            return Result.fail("返回 VIN 与当前车辆不一致，已丢弃");

        JSONArray rows = extractRows(json);
        Result result = new Result();
        result.ok = true;
        result.sensorType = sensorType;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            int pos = (int) num(row, "sensorPosition", -1);
            if (pos != 1 && pos != 2) continue;
            Double bar = bounded(num(row, "tirePressure", Double.NaN), 0, 10);
            if (bar == null) bar = bounded(num(row, "pressure", Double.NaN), 0, 10);
            Double temp = bounded(num(row, "tireTemp", Double.NaN), -50, 150);
            if (temp == null) temp = bounded(num(row, "temp", Double.NaN), -50, 150);
            if (temp == null) temp = bounded(num(row, "temperature", Double.NaN), -50, 150);
            boolean warn = row.optInt("warningType", 0) >= 1
                    || (bar != null && bar < 1.0);
            String id = row.optString("sensorId", null);
            result.wheels.add(new Wheel(pos, bar, temp, warn, id));
        }
        if (result.wheels.isEmpty())
            result.message = "车辆未返回胎压轮位数据（可能未绑定胎压传感器）";
        return result;
    }

    /** 返回 [type, errorTag]；成功时 errorTag 为 null。 */
    private static String[] detectSensorType(ZeehoCloud.Reader cloud, String vin) {
        Reply home = cloud.read(HOME, vin, null);
        if (home.auth) return new String[]{null, "AUTH"};
        if (home.json == null) return new String[]{null, "车况接口请求失败"};
        if (!OK_CODE.equals(home.json.optString("code", ""))) {
            return new String[]{null, ZeehoCloud.isAuthText(home.json.optString("message", ""))?"AUTH":"车况校验失败"};
        }

        JSONObject homeData = dataObject(home.json);
        if (homeData != null && homeData.has("vinNo")
                && !vin.equals(homeData.optString("vinNo")))
            return new String[]{null, "车况 VIN 不匹配"};

        Reply items = cloud.read(FEATURES, vin, null);
        if (items.auth) return new String[]{null, "AUTH"};
        if (items.json == null) return new String[]{null, "车辆能力接口请求失败"};
        if (!OK_CODE.equals(items.json.optString("code", ""))) {
            return new String[]{null, ZeehoCloud.isAuthText(items.json.optString("message", ""))?"AUTH":"车辆能力校验失败"};
        }
        boolean internal = false, external = false;
        JSONArray list = extractArray(items.json, "items", "list", "data");
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null || item.opt("isSupport") != Boolean.TRUE) continue;
            String code = item.optString("functionCode", "");
            if ("TIRE_MONITORING_INTERNAL".equals(code)) internal = true;
            else if ("TIRE_MONITORING".equals(code)) external = true;
        }
        if (internal) return new String[]{"INTERNAL", null};
        if (external) return new String[]{"EXTERNAL", null};

        if (homeData != null
                && Boolean.TRUE.equals(homeData.opt("builtInTirePressure"))) {
            return new String[]{"INTERNAL", null};
        }
        return new String[]{null, "无法确认传感器类型，可在设置中手动指定内置/外置"};
    }

    private static JSONObject dataObject(JSONObject root) {
        Object data = root.opt("data");
        return data instanceof JSONObject ? (JSONObject) data : root;
    }

    private static JSONArray extractArray(JSONObject root, String... keys) {
        JSONObject data = dataObject(root);
        for (String k : keys) {
            JSONArray arr = data.optJSONArray(k);
            if (arr != null) return arr;
        }
        // data 本身是数组
        if (root.opt("data") instanceof JSONArray) return root.optJSONArray("data");
        return new JSONArray();
    }

    private static JSONArray extractRows(JSONObject root) {
        Object data = root.opt("data");
        if (data instanceof JSONArray) return (JSONArray) data;
        JSONObject obj = data instanceof JSONObject ? (JSONObject) data : root;
        for (String k : new String[]{"realTimeData", "wheels", "tireList"}) {
            JSONArray arr = obj.optJSONArray(k);
            if (arr != null) return arr;
        }
        return new JSONArray();
    }

    private static double num(JSONObject o, String key, double fallback) {
        Object v = o.opt(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof String) {
            try {
                return Double.parseDouble(((String) v).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static Double bounded(double value, double lo, double hi) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < lo || value > hi) return null;
        return value;
    }
}
