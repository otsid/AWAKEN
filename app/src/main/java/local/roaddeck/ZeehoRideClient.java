package local.roaddeck;

import org.json.JSONArray;
import org.json.JSONObject;
import local.roaddeck.ZeehoCloud.Reply;
import static local.roaddeck.ZeehoCloud.Item.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 极核/ZEEHO 只读骑行月统计与行程轨迹接口。
 *
 * 端点和字段对照 Geometry-TireShare：
 * - myRideInfo：月骑行日历；
 * - ridetrack_v2：指定日期的行程列表，trajectory 为“经度,纬度,速度,时间,里程”编码串。
 *
 * 阻塞实现，只能在后台线程调用；不输出 token。
 */
final class ZeehoRideClient {
    private static final String APP_SECRET = RoadDeckLocal.BATTERY_SECRET;
    private static final String OK_CODE = "10000";
    private static final int MAX_ACTIVE_DAYS = 8;
    private static final DateTimeFormatter MONTH_DOT = DateTimeFormatter.ofPattern("yyyy.MM", Locale.ROOT);
    private static final DateTimeFormatter DAY_DASH = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);

    static final class Rides {
        boolean ok;
        boolean auth;
        String message = "";
        Double monthKm;
        final List<RideData> rides = new ArrayList<>();

        static Rides fail(String message) {
            Rides r = new Rides();
            r.message = message;
            return r;
        }

        static Rides authFail(String message) {
            Rides r = fail(message);
            r.auth = true;
            return r;
        }
    }

    private ZeehoRideClient() {
    }

    static Rides fetch(String token, String vin) {
        if (APP_SECRET.isEmpty()) return Rides.fail("此版本未配置车辆云服务密钥");
        if (VehicleInput.access(token).isEmpty()) return Rides.authFail("未配置有效授权");
        return read(ZeehoCloud.direct(token, APP_SECRET), vin);
    }

    static Rides read(ZeehoCloud.Reader cloud, String vin) {
        vin = ZeehoBatteryClient.normalizeVin(vin);
        if (!ZeehoBatteryClient.validVin(vin)) return Rides.fail("VIN 格式不正确");

        LocalDate today = LocalDate.now();
        List<String> activeDays = new ArrayList<>();
        List<RideData> collected = new ArrayList<>();
        Double currentMonthKm = null;
        String firstError = "";

        for (int offset = 0; offset < 2; offset++) {
            LocalDate month = today.minusMonths(offset).withDayOfMonth(1);
            String monthDot = month.format(MONTH_DOT);
            Reply monthResp = cloud.read(MONTH, vin, monthDot);
            if (monthResp.auth) return Rides.authFail("授权已失效");
            if (monthResp.json == null) {
                firstError = "月骑行接口无响应：" + monthResp.error;
                continue;
            }
            if (!OK_CODE.equals(monthResp.json.optString("code", ""))) {
                String code = monthResp.json.optString("code", "");
                String msg = monthResp.json.optString("message", "");
                if (ZeehoCloud.isAuthText(code + " " + msg)) return Rides.authFail("授权已失效");
                if (firstError.isEmpty()) firstError = "月骑行数据暂不可用";
                continue;
            }

            JSONObject data = dataObject(monthResp.json);
            JSONArray days = extractArray(data, "rideRecordList", "list", "days", "data");
            double sum = 0;
            boolean hasDistance = false;
            for (int i = 0; i < days.length(); i++) {
                JSONObject day = days.optJSONObject(i);
                if (day == null) continue;
                String date = dateOnly(firstText(day, "date", "rideDate", "day", "startTime"));
                Double km = number(day, "rideMileage", "mileage", "distance");
                if (km != null && km >= 0) {
                    hasDistance = true;
                    sum += km;
                }
                if (date != null && km != null && km > 0 && !activeDays.contains(date)) {
                    activeDays.add(date);
                }
            }
            if (offset == 0 && hasDistance) currentMonthKm = sum;
        }

        // 月接口只给日汇总；最近有骑行的日期再取行程轨迹，避免无意义地逐日请求。
        Collections.sort(activeDays, Collections.reverseOrder());
        int dayLimit = Math.min(activeDays.size(), MAX_ACTIVE_DAYS);
        for (int dayIndex = 0; dayIndex < dayLimit; dayIndex++) {
            String date = activeDays.get(dayIndex);
            Reply trackResp = cloud.read(DAY, vin, date);
            if (trackResp.auth) return Rides.authFail("授权已失效");
            if (trackResp.json == null) continue;
            if (!OK_CODE.equals(trackResp.json.optString("code", ""))) {
                if (ZeehoCloud.isAuthText(trackResp.json.optString("message", ""))) return Rides.authFail("授权已失效");
                continue;
            }

            JSONObject root = trackResp.json;
            Object data = root.opt("data");
            JSONArray dayRows = data instanceof JSONArray ? (JSONArray) data
                    : extractArray(dataObject(root), "data", "rideRecordList", "list");
            for (int i = 0; i < dayRows.length(); i++) {
                JSONObject day = dayRows.optJSONObject(i);
                if (day == null) continue;
                JSONArray trips = extractArray(day, "historyList", "rideList", "list", "records");
                for (int j = 0; j < trips.length(); j++) {
                    JSONObject trip = trips.optJSONObject(j);
                    RideData ride = trip == null ? null : RideFiles.cloudRow(trip);
                    addRide(collected, ride);
                }
            }
            // 某些账号/车型直接把 historyList 放在 data 对象中。
            JSONObject dataObject = dataObject(root);
            if (dataObject != null) {
                JSONArray direct = extractArray(dataObject, "historyList", "rideList", "list", "records");
                for (int j = 0; j < direct.length(); j++) {
                    JSONObject trip = direct.optJSONObject(j);
                    RideData ride = trip == null ? null : RideFiles.cloudRow(trip);
                    addRide(collected, ride);
                }
            }
        }

        Rides result = new Rides();
        result.ok = true;
        result.monthKm = currentMonthKm;
        result.rides.addAll(RideData.merge(collected, new ArrayList<>()));
        if (result.rides.isEmpty() && !firstError.isEmpty()) result.message = firstError;
        return result;
    }

    private static void addRide(List<RideData> target, RideData ride) {
        if (ride != null) target.add(ride);
    }

    private static String dateOnly(String raw) {
        if (raw == null) return null;
        String t = raw.trim().replace('.', '-');
        if (t.length() < 10) return null;
        String date = t.substring(0, 10);
        try {
            LocalDate.parse(date, DAY_DASH);
            return date;
        } catch (Exception invalid) {
            return null;
        }
    }

    private static String firstText(JSONObject o, String... keys) {
        for (String key : keys) {
            String value = o.optString(key, "");
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static Double number(JSONObject o, String... keys) {
        if (o == null) return null;
        for (String key : keys) {
            Object v = o.opt(key);
            double d;
            if (v instanceof Number) d = ((Number) v).doubleValue();
            else if (v instanceof String) {
                try {
                    d = Double.parseDouble(((String) v).trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
            } else continue;
            if (Double.isFinite(d) && d >= 0) return d;
        }
        return null;
    }

    private static JSONArray extractArray(JSONObject o, String... keys) {
        if (o == null) return new JSONArray();
        for (String key : keys) {
            JSONArray a = o.optJSONArray(key);
            if (a != null) return a;
        }
        return new JSONArray();
    }

    private static JSONObject dataObject(JSONObject root) {
        Object data = root == null ? null : root.opt("data");
        return data instanceof JSONObject ? (JSONObject) data : root;
    }
}
