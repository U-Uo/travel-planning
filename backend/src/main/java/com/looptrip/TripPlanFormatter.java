package com.looptrip;

import org.springframework.stereotype.Component;

@Component
public class TripPlanFormatter {

    public String toMarkdown(TripPlan plan) {
        if (plan == null) return "本轮未生成可解析的结构化行程。";
        StringBuilder markdown = new StringBuilder("# ")
                .append(plan.origin()).append(" → ").append(plan.destination()).append("旅行计划\n\n")
                .append("- 开始日期：").append(plan.startDate()).append("\n")
                .append("- 天数：").append(plan.days()).append("\n");
        appendFlights(markdown, plan.flights());
        for (int index = 0; index < plan.dailyPlans().size(); index++) {
            DailyPlan day = plan.dailyPlans().get(index);
            markdown.append("\n## 第 ").append(index + 1).append(" 天 · ").append(day.date()).append("\n");
            if (day.hotel() != null) {
                markdown.append("- 酒店：").append(day.hotel().name());
                if (hasText(day.hotel().area())) markdown.append("（").append(day.hotel().area()).append("）");
                if (day.hotel().nightlyPrice() != null) markdown.append("，每晚 ").append(day.hotel().nightlyPrice()).append(" 元");
                markdown.append("\n");
            }
            for (PlanActivity activity : day.activities()) {
                markdown.append("- ").append(activity.startTime()).append("-").append(activity.endTime())
                        .append(" ").append(activity.name()).append("（").append(activity.type()).append("，")
                        .append(activity.area()).append("）");
                if (activity.price() != null) markdown.append("，价格 ").append(activity.price()).append(" 元");
                markdown.append("\n");
            }
        }
        return markdown.toString().stripTrailing();
    }

    private void appendFlights(StringBuilder markdown, RoundTripFlights flights) {
        if (flights == null) return;
        appendFlight(markdown, "去程航班", flights.outbound());
        appendFlight(markdown, "返程航班", flights.returnFlight());
    }

    private void appendFlight(StringBuilder markdown, String label, TripFlight flight) {
        if (flight == null) return;
        markdown.append("- ").append(label).append("：").append(flight.flightNumber())
                .append("，").append(flight.departureTime()).append(" → ").append(flight.arrivalTime());
        if (flight.price() != null) markdown.append("，价格 ").append(flight.price()).append(" 元");
        markdown.append("\n");
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
