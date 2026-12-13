package com.glory.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class Preferences {
    private static final String NAME = "preferences";
    public static final String EMAIL = "EMAIL";
    public static final String FILES = "FILES";
    public static final String NICKNAME = "NICKNAME";
    public static final String IP = "IP";
    public static final String PORT = "PORT";
    public static final String NOTIFICATION = "NOTIFICATION";
    public static final String GRAPHICS = "GRAPHICS";
    public static final String GUIDE_SEEN = "GUIDE_SEEN";
    public static final String LAST_NEWS_VERSION = "LAST_NEWS_VERSION";
    public static String USER_FCM_KEY = "USER_FCM_REG_KEY";
    public static final String HUD_TYPE = "HUD_TYPE";
    public static final String FPS_LIMIT = "FPS_LIMIT";
    public static final String FPS_COUNTER = "FPS_COUNTER";
    public static final String FAST_CONNECT = "FAST_CONNECT";
    public static final String CHAT_FONT_SIZE = "CHAT_FONT_SIZE";
    public static final String CHAT_WIDTH_PERCENT = "CHAT_WIDTH_PERCENT";
    public static final String CHAT_LINES_COUNT = "CHAT_LINES_COUNT";
    // B6: baixar dados so no Wi-Fi (ligado por padrao)
    public static final String WIFI_ONLY_DOWNLOAD = "WIFI_ONLY_DOWNLOAD";
    // v1.21: tamanho e transparencia (opacidade) dos botoes do jogo,
    // em % (tamanho 70-130, padrao 100; opacidade 30-100, padrao 100).
    // Salvo aqui e espelhado no settings.ini (buttonscale/buttonopacity)
    // para o lado nativo (fileira e botoes do arco).
    public static final String BUTTON_SIZE_PERCENT = "BUTTON_SIZE_PERCENT";
    public static final String BUTTON_OPACITY_PERCENT = "BUTTON_OPACITY_PERCENT";
    // v1.22 L1: modo bateria/FPS adaptativo (desligado por padrao)
    public static final String BATTERY_SAVER_MODE = "BATTERY_SAVER_MODE";

    public static <T> void putObject(Context context, String str, T t) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putString(str, new Gson().toJson((Object) t));
        edit.apply();
    }

    public static <T> T getObject(Context context, String str, Class<T> cls) {
        SharedPreferences sharedPreferences = context.getSharedPreferences(NAME, 0);
        if (sharedPreferences.contains(str)) {
            return new Gson().fromJson(sharedPreferences.getString(str, ""), cls);
        }
        return null;
    }

    public static <T> void putList(Context context, String str, ArrayList<T> arrayList) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putString(str, new Gson().toJson((Object) arrayList));
        edit.apply();
    }

    public static <T> void restoreList(Context context, String str, ArrayList<T> arrayList, Class<T> cls) {
        SharedPreferences sharedPreferences = context.getSharedPreferences(NAME, 0);
        if (sharedPreferences.contains(str)) {
            arrayList.clear();
            arrayList.addAll((Collection) new Gson().fromJson(sharedPreferences.getString(str, ""), TypeToken.getParameterized(ArrayList.class, cls).getType()));
        }
    }

    public static void putFilesData(Context context, String str, HashMap<String, String> hashMap) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putString(str, new GsonBuilder().enableComplexMapKeySerialization().setPrettyPrinting().create().toJson((Object) hashMap, new TypeToken<HashMap<String, String>>() {
        }.getType()));
        edit.apply();
    }

    public static HashMap<String, String> restoreFilesData(Context context, String str) {
        HashMap<String, String> hashMap = new HashMap<>();
        SharedPreferences sharedPreferences = context.getSharedPreferences(NAME, 0);
        if (sharedPreferences.contains(str)) {
            hashMap.putAll((Map) new Gson().fromJson(sharedPreferences.getString(str, ""), new TypeToken<HashMap<String, String>>() {
            }.getType()));
        }
        return hashMap;
    }

    public static void putString(Context context, String str, String str2) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putString(str, str2);
        edit.apply();
    }

    public static String getString(Context context, String str) {
        return context.getSharedPreferences(NAME, 0).getString(str, "");
    }

    public static String getString(Context context, String str, String str2) {
        return context.getSharedPreferences(NAME, 0).getString(str, str2);
    }

    public static void putBoolean(Context context, String str, boolean z) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putBoolean(str, z);
        edit.apply();
    }

    public static boolean getBoolean(Context context, String str) {
        return context.getSharedPreferences(NAME, 0).getBoolean(str, false);
    }

    public static boolean getBoolean(Context context, String str, boolean z) {
        return context.getSharedPreferences(NAME, 0).getBoolean(str, z);
    }

    public static void putInt(Context context, String str, int value) {
        SharedPreferences.Editor edit = context.getSharedPreferences(NAME, 0).edit();
        edit.putInt(str, value);
        edit.apply();
    }

    public static int getInt(Context context, String str, int defaultValue) {
        return context.getSharedPreferences(NAME, 0).getInt(str, defaultValue);
    }

    public static void clear(Context context, String str) {
        context.getSharedPreferences(NAME, 0).edit().remove(str).apply();
    }

    public static boolean existKey(Context context, String str) {
        return context.getSharedPreferences(NAME, 0).contains(str);
    }
}
