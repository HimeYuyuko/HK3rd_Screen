package com.sky24.core;

/**
 * Weather categories + Open-Meteo WMO weathercode mapping + preset city coordinates.
 */
public final class WeatherState {
    public static final String MODE_AUTO = "auto";
    public static final String CLEAR = "clear";
    public static final String CLOUDY = "cloudy";
    public static final String RAIN = "rain";
    public static final String SNOW = "snow";

    public static final class City {
        public final String id;
        public final String label;
        public final double lat;
        public final double lon;

        public City(String id, String label, double lat, double lon) {
            this.id = id;
            this.label = label;
            this.lat = lat;
            this.lon = lon;
        }
    }

    public static final City[] CITIES = {
            new City("seoul", "서울 (Seoul)", 37.5665, 126.9780),
            new City("incheon", "인천 (Incheon)", 37.4563, 126.7052),
            new City("suwon", "수원 (Suwon)", 37.2636, 127.0286),
            new City("daejeon", "대전 (Daejeon)", 36.3504, 127.3845),
            new City("daegu", "대구 (Daegu)", 35.8714, 128.6014),
            new City("gwangju", "광주 (Gwangju)", 35.1595, 126.8526),
            new City("busan", "부산 (Busan)", 35.1796, 129.0756),
            new City("jeju", "제주 (Jeju)", 33.4996, 126.5312),
            new City("tokyo", "도쿄 (Tokyo)", 35.6762, 139.6503),
            new City("shizuoka", "시즈오카 (Shizuoka)", 34.9756, 138.3828),
    };

    private WeatherState() {}

    public static City findCity(String id) {
        if (id != null) {
            for (City c : CITIES) {
                if (c.id.equals(id)) return c;
            }
        }
        return CITIES[0];
    }

    /** Maps WMO weather interpretation code (Open-Meteo) to CLEAR / CLOUDY / RAIN / SNOW. */
    public static String fromWmoCode(int code) {
        if (code == 0 || code == 1) return CLEAR;
        if (code == 2 || code == 3 || code == 45 || code == 48) return CLOUDY;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) return RAIN;
        return CLEAR;
    }

    public static String displayBadge(String weather) {
        if (RAIN.equals(weather)) return "RAIN";
        if (SNOW.equals(weather)) return "SNOW";
        if (CLOUDY.equals(weather)) return "CLOUDY";
        return "CLEAR";
    }

    public static String displayKorean(String weather) {
        if (RAIN.equals(weather)) return "비";
        if (SNOW.equals(weather)) return "눈";
        if (CLOUDY.equals(weather)) return "흐림";
        if (MODE_AUTO.equals(weather)) return "실시간 자동";
        return "맑음";
    }
}
