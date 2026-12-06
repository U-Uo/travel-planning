package com.looptrip;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@Configuration(proxyBeanMethods = false)
class ModelHttpClientConfiguration {

    @Bean
    RestClientCustomizer modelResponseTimeout(
            @Value("${looptrip.model-call-timeout:90s}") Duration timeout) {
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("looptrip.model-call-timeout 必须大于 0");
        }
        return builder -> {
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory();
            requestFactory.setReadTimeout(timeout);
            builder.requestFactory(requestFactory);
        };
    }
}
