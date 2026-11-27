package org.json;

import java.util.LinkedHashMap;
import java.util.Map;

public class JSONObject {
    public static final Object NULL = new Object() {
        @Override
        public String toString() {
            return "null";
        }
    };

    private final Map<String, Object> map = new LinkedHashMap<>();

    public JSONObject() {}

    public JSONObject(String jsonStr) throws Exception {
        if (jsonStr == null || jsonStr.trim().isEmpty()) return;
        String s = jsonStr.trim();
        if (s.startsWith("{") && s.endsWith("}")) {
            s = s.substring(1, s.length() - 1).trim();
            if (s.isEmpty()) return;
            // Simple robust key:value parser for test objects
            int i = 0;
            while (i < s.length()) {
                int colon = s.indexOf(':', i);
                if (colon == -1) break;
                String key = s.substring(i, colon).trim().replaceAll("^\"|\"$", "");
                int nextComma = findNextTopLevelComma(s, colon + 1);
                String valStr = (nextComma == -1 ? s.substring(colon + 1) : s.substring(colon + 1, nextComma)).trim();
                if (valStr.startsWith("\"") && valStr.endsWith("\"")) {
                    map.put(key, valStr.substring(1, valStr.length() - 1));
                } else if ("null".equalsIgnoreCase(valStr)) {
                    map.put(key, NULL);
                } else if ("true".equalsIgnoreCase(valStr)) {
                    map.put(key, Boolean.TRUE);
                } else if ("false".equalsIgnoreCase(valStr)) {
                    map.put(key, Boolean.FALSE);
                } else if (valStr.startsWith("{") && valStr.endsWith("}")) {
                    map.put(key, new JSONObject(valStr));
                } else if (valStr.startsWith("[") && valStr.endsWith("]")) {
                    map.put(key, new JSONArray(valStr));
                } else {
                    try {
                        if (valStr.contains(".")) {
                            map.put(key, Double.parseDouble(valStr));
                        } else {
                            map.put(key, Long.parseLong(valStr));
                        }
                    } catch (Exception e) {
                        map.put(key, valStr);
                    }
                }
                if (nextComma == -1) break;
                i = nextComma + 1;
            }
        }
    }

    private int findNextTopLevelComma(String s, int start) {
        boolean inQuote = false;
        int depth = 0;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\"') inQuote = !inQuote;
            else if (!inQuote) {
                if (c == '{' || c == '[') depth++;
                else if (c == '}' || c == ']') depth--;
                else if (c == ',' && depth == 0) return i;
            }
        }
        return -1;
    }

    public JSONObject put(String key, Object val) {
        map.put(key, val);
        return this;
    }

    public boolean has(String key) {
        return map.containsKey(key);
    }

    public java.util.Iterator<String> keys() {
        return map.keySet().iterator();
    }

    public boolean isNull(String key) {
        Object v = map.get(key);
        return v == null || v == NULL;
    }

    public JSONArray getJSONArray(String key) {
        Object v = map.get(key);
        if (v instanceof JSONArray) return (JSONArray) v;
        return new JSONArray();
    }

    public JSONArray optJSONArray(String key) {
        Object v = map.get(key);
        if (v instanceof JSONArray) return (JSONArray) v;
        return null;
    }

    public JSONObject getJSONObject(String key) {
        Object v = map.get(key);
        if (v instanceof JSONObject) return (JSONObject) v;
        return null;
    }

    public JSONObject optJSONObject(String key) {
        return getJSONObject(key);
    }

    public String optString(String key) {
        return optString(key, "");
    }

    public String optString(String key, String def) {
        Object v = map.get(key);
        return (v != null && v != NULL) ? String.valueOf(v) : def;
    }

    public int optInt(String key) {
        return optInt(key, 0);
    }

    public int optInt(String key, int def) {
        Object v = map.get(key);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v != null && v != NULL) {
            try { return Integer.parseInt(v.toString()); } catch (Exception ignored) {}
        }
        return def;
    }

    public long optLong(String key, long def) {
        Object v = map.get(key);
        if (v instanceof Number) return ((Number) v).longValue();
        if (v != null && v != NULL) {
            try { return Long.parseLong(v.toString()); } catch (Exception ignored) {}
        }
        return def;
    }

    public double optDouble(String key) {
        return optDouble(key, 0.0);
    }

    public double optDouble(String key, double def) {
        Object v = map.get(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v != null && v != NULL) {
            try { return Double.parseDouble(v.toString()); } catch (Exception ignored) {}
        }
        return def;
    }

    public boolean optBoolean(String key, boolean def) {
        Object v = map.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        if (v != null && v != NULL) return Boolean.parseBoolean(v.toString());
        return def;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("\"").append(e.getKey()).append("\":");
            Object val = e.getValue();
            if (val == null || val == NULL) {
                sb.append("null");
            } else if (val instanceof String) {
                sb.append("\"").append(val).append("\"");
            } else {
                sb.append(val);
            }
        }
        sb.append("}");
        return sb.toString();
    }

    public String toString(int indent) {
        return toString();
    }
}
