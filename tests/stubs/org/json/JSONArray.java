package org.json;

import java.util.ArrayList;
import java.util.List;

public class JSONArray {
    private final List<Object> list = new ArrayList<>();

    public JSONArray() {}

    public JSONArray(String jsonStr) {
        if (jsonStr == null || jsonStr.trim().isEmpty()) return;
        String s = jsonStr.trim();
        if (s.startsWith("[") && s.endsWith("]")) {
            s = s.substring(1, s.length() - 1).trim();
            if (s.isEmpty()) return;
            // Parse comma-separated elements
            int start = 0;
            boolean inQuote = false;
            int depth = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\"') inQuote = !inQuote;
                else if (!inQuote) {
                    if (c == '{' || c == '[') depth++;
                    else if (c == '}' || c == ']') depth--;
                    else if (c == ',' && depth == 0) {
                        addElement(s.substring(start, i).trim());
                        start = i + 1;
                    }
                }
            }
            if (start < s.length()) {
                addElement(s.substring(start).trim());
            }
        }
    }

    private void addElement(String item) {
        if (item.isEmpty()) return;
        if (item.startsWith("\"") && item.endsWith("\"")) {
            list.add(item.substring(1, item.length() - 1));
        } else if (item.startsWith("{") && item.endsWith("}")) {
            try {
                list.add(new JSONObject(item));
            } catch (Exception e) {
                list.add(item);
            }
        } else if (item.startsWith("[") && item.endsWith("]")) {
            list.add(new JSONArray(item));
        } else if ("true".equalsIgnoreCase(item)) {
            list.add(Boolean.TRUE);
        } else if ("false".equalsIgnoreCase(item)) {
            list.add(Boolean.FALSE);
        } else {
            try {
                if (item.contains(".")) list.add(Double.parseDouble(item));
                else list.add(Long.parseLong(item));
            } catch (Exception e) {
                list.add(item);
            }
        }
    }

    public JSONArray put(Object val) {
        list.add(val);
        return this;
    }

    public int length() {
        return list.size();
    }

    public Object get(int index) {
        return (index >= 0 && index < list.size()) ? list.get(index) : null;
    }

    public JSONObject getJSONObject(int index) {
        Object o = get(index);
        if (o instanceof JSONObject) return (JSONObject) o;
        return null;
    }

    public JSONObject optJSONObject(int index) {
        return getJSONObject(index);
    }

    public String optString(int index) {
        Object o = get(index);
        return o != null ? String.valueOf(o) : "";
    }

    public String optString(int index, String def) {
        Object o = get(index);
        return o != null ? String.valueOf(o) : def;
    }

    public double optDouble(int index, double def) {
        Object o = get(index);
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o != null) {
            try { return Double.parseDouble(o.toString()); } catch (Exception ignored) {}
        }
        return def;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(",");
            Object item = list.get(i);
            if (item instanceof String) {
                sb.append("\"").append(item).append("\"");
            } else {
                sb.append(item);
            }
        }
        sb.append("]");
        return sb.toString();
    }
}
