package com.looptrip;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

@Component
public class PlanningPreflightService implements PlanningPreflight {
    private final TravelDataService travelData;

    public PlanningPreflightService(TravelDataService travelData) {
        this.travelData = travelData;
    }

    @Override
    public PlanningPreflightResult check(PlanRequest request) {
        if (!travelData.supportsDestination(request.destination())) {
            return PlanningPreflightResult.stopped(TerminalState.UNSUPPORTED,
                    new StopReport("P0_UNSUPPORTED", "事实快照不覆盖该目的地",
                            "目的地=" + request.destination(), "请选择课程事实快照已覆盖的目的地"));
        }

        List<String> missing = request.mustVisit().stream()
                .filter(required -> travelData.resolveAttraction(request.destination(), required).isEmpty())
                .toList();
        if (!missing.isEmpty()) {
            return infeasible("必去景点在事实快照中查不到", "缺少=" + String.join("、", missing),
                    "删除无法核实的必去景点或选择快照内景点");
        }

        List<FlightFact> outbound = travelData.searchFlights(request.origin(), request.destination());
        List<FlightFact> inbound = travelData.searchFlights(request.destination(), request.origin());
        if (outbound.isEmpty() || inbound.isEmpty()) {
            return infeasible("没有可用的往返航班事实", "去程=" + outbound.size() + "，返程=" + inbound.size(),
                    "调整出发地或目的地，使往返航班均有课程快照数据");
        }
        List<HotelFact> hotels = travelData.searchHotels(request.destination(), request.maxNightlyPrice());
        if (hotels.isEmpty() && request.days() > 1) {
            return infeasible("酒店限价下没有可用住宿", "每晚限价=" + request.maxNightlyPrice(),
                    "提高酒店每晚限价或缩短行程");
        }

        BigDecimal flights = outbound.stream().map(FlightFact::price).min(BigDecimal::compareTo).orElseThrow()
                .add(inbound.stream().map(FlightFact::price).min(BigDecimal::compareTo).orElseThrow());
        BigDecimal lodging = request.days() <= 1 ? BigDecimal.ZERO
                : hotels.stream().map(HotelFact::nightlyPrice).min(BigDecimal::compareTo).orElseThrow()
                .multiply(BigDecimal.valueOf(request.days() - 1L));
        Set<String> counted = new HashSet<>();
        BigDecimal tickets = BigDecimal.ZERO;
        for (String required : request.mustVisit()) {
            AttractionFact match = travelData.resolveAttraction(request.destination(), required).orElseThrow();
            if (counted.add(match.id())) tickets = tickets.add(match.ticketPrice());
        }
        BigDecimal minimum = flights.add(lodging).add(tickets);
        if (request.budget().compareTo(minimum) < 0) {
            return infeasible("预算低于最低可行成本",
                    "最低往返机票=" + flights + "，最低住宿=" + lodging + "，必去门票=" + tickets
                            + "，合计=" + minimum + "，预算=" + request.budget(),
                    "将预算至少提高到 " + minimum + " 元，或减少住宿晚数和必去景点");
        }
        return PlanningPreflightResult.proceed();
    }

    private PlanningPreflightResult infeasible(String reason, String evidence, String suggestion) {
        return PlanningPreflightResult.stopped(TerminalState.INFEASIBLE,
                new StopReport("P1_INFEASIBLE", reason, evidence, suggestion));
    }

}
