package com.looptrip;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

@Component
public class ConstraintCatalogValidator implements SmartInitializingSingleton {
    private static final Set<String> REQUIRED_CODES = Set.of("C1", "C2", "C3", "C4", "C5", "C6", "C7");
    private final List<TripPlanCheck> checks;

    public ConstraintCatalogValidator(List<TripPlanCheck> checks) {
        this.checks = checks;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<String> codes = checks.stream().map(TripPlanCheck::code).toList();
        Set<String> actual = Set.copyOf(codes);
        if (codes.size() != REQUIRED_CODES.size() || !actual.equals(REQUIRED_CODES)) {
            Set<String> missing = REQUIRED_CODES.stream().filter(code -> !actual.contains(code)).collect(Collectors.toSet());
            throw new IllegalStateException("约束检查必须完整且唯一注册 C1-C7；缺少=" + missing + "，实际=" + codes);
        }
    }
}
