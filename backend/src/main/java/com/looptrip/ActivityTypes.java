package com.looptrip;

final class ActivityTypes {
    private ActivityTypes() {}

    static boolean isAttraction(String type) {
        if (type == null) return false;
        String value = type.strip();
        return value.equals("景点") || value.equals("文化景点") || value.equals("自然景点")
                || value.equalsIgnoreCase("ATTRACTION");
    }

    static boolean isTransfer(String type) {
        return type != null && (type.strip().equals("交通") || type.strip().equalsIgnoreCase("TRANSFER"));
    }

    static boolean isMeal(String type) {
        return type != null && (type.strip().equals("用餐") || type.strip().equals("餐饮")
                || type.strip().equalsIgnoreCase("MEAL"));
    }
}
