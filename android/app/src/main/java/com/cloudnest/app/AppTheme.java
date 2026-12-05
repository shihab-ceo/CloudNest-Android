package com.cloudnest.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import java.util.ArrayList;
import java.util.List;

/** Small local theme palette stored on this device. */
final class AppTheme {
    final String id;
    final String name;
    final int background;
    final int surface;
    final int accent;
    final int accentSoft;
    final int text;
    final int muted;
    final int divider;

    private AppTheme(String id, String name, int background, int surface, int accent,
                     int accentSoft, int text, int muted, int divider) {
        this.id = id;
        this.name = name;
        this.background = background;
        this.surface = surface;
        this.accent = accent;
        this.accentSoft = accentSoft;
        this.text = text;
        this.muted = muted;
        this.divider = divider;
    }

    static AppTheme[] presets() {
        return new AppTheme[]{
                new AppTheme("midnight", "CloudNest Night", 0xFF071122, 0xFF0C1B2E, 0xFF35C5F4, 0xFF102F48, 0xFFEAF3FF, 0xFF91A4BC, 0xFF2D4662),
                new AppTheme("orchid", "Midnight Bloom", 0xFF100F1D, 0xFF1A1728, 0xFFCC84FF, 0xFF352342, 0xFFF5EDFF, 0xFFBBA8CC, 0xFF49375D),
                new AppTheme("forest", "Forest Glow", 0xFF081A16, 0xFF10271F, 0xFF62E6A7, 0xFF163D30, 0xFFE8FFF3, 0xFF9CB8AB, 0xFF2A4C3D),
                new AppTheme("sunset", "Warm Sunset", 0xFF1D1117, 0xFF2C1B24, 0xFFFFA066, 0xFF462633, 0xFFFFF1E8, 0xFFCDB1A7, 0xFF5D3B49),
                new AppTheme("light", "Cloud Light", 0xFFF1F7FC, 0xFFFFFFFF, 0xFF167EC4, 0xFFDDEFFC, 0xFF162B3D, 0xFF526D84, 0xFFC6D8E6)
        };
    }

    static AppTheme load(Context context) {
        SharedPreferences preferences = preferences(context);
        String selected = preferences.getString("theme_id", "midnight");
        if ("custom".equals(selected)) {
            String baseId = preferences.getString("custom_base", "midnight");
            int accent = preferences.getInt("custom_accent", 0xFF35C5F4);
            return find(baseId).withAccent(accent);
        }
        return find(selected);
    }

    static void selectPreset(Context context, String id) {
        preferences(context).edit().putString("theme_id", id).apply();
    }

    static void selectCustomAccent(Context context, AppTheme current, int accent) {
        SharedPreferences preferences = preferences(context);
        String baseId = "custom".equals(current.id)
                ? preferences.getString("custom_base", "midnight") : current.id;
        preferences.edit().putString("theme_id", "custom")
                .putString("custom_base", baseId)
                .putInt("custom_accent", accent).apply();
        rememberColor(context, accent);
    }

    static void rememberColor(Context context, int color) {
        SharedPreferences preferences = preferences(context);
        String encoded = String.format("%08X", color);
        String[] previous = preferences.getString("recent_colors", "").split(",");
        ArrayList<String> values = new ArrayList<>();
        values.add(encoded);
        for (String item : previous) {
            if (!item.isEmpty() && !item.equalsIgnoreCase(encoded) && values.size() < 8) values.add(item);
        }
        preferences.edit().putString("recent_colors", join(values)).apply();
    }

    static List<Integer> recentColors(Context context) {
        ArrayList<Integer> result = new ArrayList<>();
        String[] values = preferences(context).getString("recent_colors", "").split(",");
        for (String value : values) {
            try { if (!value.isEmpty()) result.add((int) Long.parseLong(value, 16)); }
            catch (NumberFormatException ignored) { }
        }
        return result;
    }

    AppTheme withAccent(int color) {
        int soft = blend(background, color, 0.20f);
        return new AppTheme("custom", "Custom", background, surface, color, soft, text, muted, divider);
    }

    private static AppTheme find(String id) {
        for (AppTheme theme : presets()) if (theme.id.equals(id)) return theme;
        return presets()[0];
    }

    private static int blend(int from, int to, float amount) {
        return Color.rgb(
                Math.round(Color.red(from) * (1f - amount) + Color.red(to) * amount),
                Math.round(Color.green(from) * (1f - amount) + Color.green(to) * amount),
                Math.round(Color.blue(from) * (1f - amount) + Color.blue(to) * amount));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("cloudnest_theme", Context.MODE_PRIVATE);
    }

    private static String join(List<String> values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (result.length() > 0) result.append(',');
            result.append(value);
        }
        return result.toString();
    }
}
