package android.content;

public interface SharedPreferences {
    String getString(String key, String defaultValue);
    Editor edit();

    interface Editor {
        Editor putString(String key, String value);
        void apply();
    }
}

