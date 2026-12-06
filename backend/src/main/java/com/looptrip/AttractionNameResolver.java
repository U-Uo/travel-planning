package com.looptrip;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

final class AttractionNameResolver {
    private final Map<String, Map<String, AttractionFact>> byCityAndName;

    AttractionNameResolver(List<AttractionFact> attractions) {
        Map<String, Map<String, AttractionFact>> index = new HashMap<>();
        Set<String> ids = new LinkedHashSet<>();
        for (AttractionFact fact : attractions) {
            if (!ids.add(fact.id())) {
                throw new TravelDataConfigurationException(
                        "facts/attractions.json 景点 id 重复：" + fact.id());
            }
            Map<String, AttractionFact> cityIndex =
                    index.computeIfAbsent(fact.city(), ignored -> new HashMap<>());
            Set<String> names = new LinkedHashSet<>(fact.aliases());
            names.add(fact.name());
            for (String name : names) {
                String key = normalize(name);
                if (key.isEmpty()) {
                    throw new TravelDataConfigurationException(
                            "facts/attractions.json 景点 " + fact.id() + " 包含空别名");
                }
                AttractionFact previous = cityIndex.putIfAbsent(key, fact);
                if (previous != null && !previous.id().equals(fact.id())) {
                    throw new TravelDataConfigurationException(
                            "facts/attractions.json 别名冲突：城市“" + fact.city()
                                    + "”中的“" + name + "”同时指向 "
                                    + previous.id() + " 和 " + fact.id());
                }
            }
        }
        Map<String, Map<String, AttractionFact>> immutable = new HashMap<>();
        index.forEach((city, names) -> immutable.put(city, Map.copyOf(names)));
        this.byCityAndName = Map.copyOf(immutable);
    }

    Optional<AttractionFact> resolve(String city, String name) {
        if (city == null || name == null) return Optional.empty();
        Map<String, AttractionFact> names = byCityAndName.get(city);
        return names == null ? Optional.empty() : Optional.ofNullable(names.get(normalize(name)));
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{P}\\p{S}]", "");
    }
}
