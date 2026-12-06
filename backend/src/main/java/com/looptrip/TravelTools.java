package com.looptrip;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
public class TravelTools {

    private static final Logger log = LoggerFactory.getLogger(TravelTools.class);
    private final TravelDataService travelDataService;

    public TravelTools(TravelDataService travelDataService) {
        this.travelDataService = travelDataService;
    }

    @Tool(name = "searchFlights", description = "当旅行规划需要确认两个城市之间的航班号、起飞和到达时间或价格时调用。origin 和 destination 使用中文城市名，例如 origin=北京、destination=杭州。返回 flightNumber、origin、destination、departureTime、arrivalTime、price；只覆盖课程快照，范围外返回空列表，不得改用相似城市。")
    public List<FlightFact> searchFlights(
            @ToolParam(description = "出发城市，例如 北京 或 北京市") String origin,
            @ToolParam(description = "到达城市，例如 杭州、杭州市 或 浙江杭州") String destination) {
        List<FlightFact> result = travelDataService.searchFlights(origin, destination);
        log.info("travel_tool name=searchFlights origin={} destination={} resultCount={}", origin, destination, result.size());
        PlanningEventContext.emit(PlanningEventType.TOOL_CALLED, "searchFlights：" + origin + " → " + destination + "，返回 " + result.size() + " 条");
        return result;
    }

    @Tool(name = "searchHotels", description = "当旅行规划需要目的地酒店名称、区域、每晚价格或评分时调用。destination 使用中文城市名，例如 杭州；maxNightlyPrice 使用数值人民币元，例如 600，传 0 表示不限价。返回 name、city、area、nightlyPrice、rating；只覆盖课程快照，无匹配数据返回空列表。")
    public List<HotelFact> searchHotels(
            @ToolParam(description = "酒店所在目的城市，例如 杭州 或 浙江杭州") String destination,
            @ToolParam(description = "每晚最高价格，人民币元；例如 600；0 表示不限价") BigDecimal maxNightlyPrice) {
        List<HotelFact> result = travelDataService.searchHotels(destination, maxNightlyPrice);
        log.info("travel_tool name=searchHotels destination={} maxNightlyPrice={} resultCount={}", destination, maxNightlyPrice, result.size());
        PlanningEventContext.emit(PlanningEventType.TOOL_CALLED, "searchHotels：" + destination + "，限价 " + maxNightlyPrice + "，返回 " + result.size() + " 条");
        return result;
    }

    @Tool(name = "searchAttractions", description = "当旅行规划需要目的地景点、门票、开放时间、闭馆日或建议游玩时长时调用。destination 使用中文城市名，例如 杭州。返回 name、city、area、ticketPrice、openingTime、closingDays、recommendedDurationHours；只覆盖课程快照，范围外返回空列表。")
    public List<AttractionFact> searchAttractions(
            @ToolParam(description = "景点所在目的城市，例如 杭州、杭州市 或 浙江杭州") String destination) {
        List<AttractionFact> result = travelDataService.searchAttractions(destination);
        log.info("travel_tool name=searchAttractions destination={} resultCount={}", destination, result.size());
        PlanningEventContext.emit(PlanningEventType.TOOL_CALLED, "searchAttractions：" + destination + "，返回 " + result.size() + " 条");
        return result;
    }

    @Tool(name = "queryWeather", description = "当旅行规划需要确认目的地某一天的天气、最低和最高温度或降水概率时调用。destination 使用中文城市名，date 必须是 YYYY-MM-DD，例如 destination=杭州、date=2026-10-01。返回 city、date、condition、minTemperature、maxTemperature、precipitationProbability；只覆盖课程快照，城市或日期无匹配时返回空列表。")
    public List<WeatherFact> queryWeather(
            @ToolParam(description = "天气所在目的城市，例如 杭州 或 杭州市") String destination,
            @ToolParam(description = "查询日期，严格使用 YYYY-MM-DD 格式，例如 2026-10-01") String date) {
        LocalDate parsedDate;
        try {
            parsedDate = LocalDate.parse(date);
        } catch (DateTimeParseException | NullPointerException exception) {
            log.info("travel_tool name=queryWeather destination={} date={} resultCount=0", destination, date);
            PlanningEventContext.emit(PlanningEventType.TOOL_CALLED, "queryWeather：" + destination + "，日期 " + date + "，返回 0 条");
            return List.of();
        }
        List<WeatherFact> result = travelDataService.queryWeather(destination, parsedDate);
        log.info("travel_tool name=queryWeather destination={} date={} resultCount={}", destination, date, result.size());
        PlanningEventContext.emit(PlanningEventType.TOOL_CALLED, "queryWeather：" + destination + "，日期 " + date + "，返回 " + result.size() + " 条");
        return result;
    }
}
