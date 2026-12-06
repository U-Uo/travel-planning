package com.looptrip;

@FunctionalInterface
interface PreferenceAdherenceJudge {
    boolean reflects(String preference, String planText);
}
