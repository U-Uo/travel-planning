package com.looptrip;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GraphController {
    private final TravelPlanningEngine engine;
    private final RuntimeGraphExporter exporter;

    public GraphController(TravelPlanningEngine engine, RuntimeGraphExporter exporter) {
        this.engine = engine;
        this.exporter = exporter;
    }

    @GetMapping("/api/graph")
    public RuntimeGraphView graph() {
        return exporter.export(engine.graphDefinition());
    }
}
