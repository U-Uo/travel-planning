package com.looptrip;

public record Preference(String name, String value) {
    public Preference {
        name = name == null ? "" : name.strip();
        value = value == null ? "" : value.strip();
    }
}
