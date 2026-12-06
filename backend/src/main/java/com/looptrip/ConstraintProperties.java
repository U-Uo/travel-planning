package com.looptrip;

import java.time.LocalTime;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "looptrip.constraints")
public class ConstraintProperties {
    private final Route route = new Route();
    private final Pace pace = new Pace();

    public Route getRoute() { return route; }
    public Pace getPace() { return pace; }

    public static class Route {
        private int maxCrossAreaPerDay = 2;
        private long minCrossAreaGapMinutes = 40;
        public int getMaxCrossAreaPerDay() { return maxCrossAreaPerDay; }
        public void setMaxCrossAreaPerDay(int value) { this.maxCrossAreaPerDay = value; }
        public long getMinCrossAreaGapMinutes() { return minCrossAreaGapMinutes; }
        public void setMinCrossAreaGapMinutes(long value) { this.minCrossAreaGapMinutes = value; }
    }

    public static class Pace {
        private int minAttractionsPerDay = 2;
        private int maxAttractionsPerDay = 4;
        private long maxActivityHoursPerDay = 9;
        private LocalTime mealWindowStart = LocalTime.of(11, 0);
        private LocalTime mealWindowEnd = LocalTime.of(14, 0);
        public int getMinAttractionsPerDay() { return minAttractionsPerDay; }
        public void setMinAttractionsPerDay(int value) { this.minAttractionsPerDay = value; }
        public int getMaxAttractionsPerDay() { return maxAttractionsPerDay; }
        public void setMaxAttractionsPerDay(int value) { this.maxAttractionsPerDay = value; }
        public long getMaxActivityHoursPerDay() { return maxActivityHoursPerDay; }
        public void setMaxActivityHoursPerDay(long value) { this.maxActivityHoursPerDay = value; }
        public LocalTime getMealWindowStart() { return mealWindowStart; }
        public void setMealWindowStart(LocalTime value) { this.mealWindowStart = value; }
        public LocalTime getMealWindowEnd() { return mealWindowEnd; }
        public void setMealWindowEnd(LocalTime value) { this.mealWindowEnd = value; }
    }
}
