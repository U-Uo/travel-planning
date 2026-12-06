package com.looptrip;

final class DeterministicPreferenceAdherenceJudge implements PreferenceAdherenceJudge {
    @Override
    public boolean reflects(String preference, String planText) {
        if (preference == null || planText == null) return false;
        if (preference.contains("民宿")) return planText.contains("民宿") && !planText.contains("连锁酒店");
        if (preference.contains("不爬山")) return !planText.contains("登山") && !planText.contains("爬山");
        if (preference.contains("博物馆")) return planText.contains("博物馆");
        return planText.contains(preference);
    }
}
