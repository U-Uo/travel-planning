package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

class ModelHttpClientConfigurationTests {

    @Test
    void appliesConfiguredReadTimeoutToModelRestClient() {
        RestClient.Builder builder = mock(RestClient.Builder.class);
        RestClientCustomizer customizer = new ModelHttpClientConfiguration()
                .modelResponseTimeout(Duration.ofSeconds(90));

        customizer.customize(builder);

        ArgumentCaptor<ClientHttpRequestFactory> factory =
                ArgumentCaptor.forClass(ClientHttpRequestFactory.class);
        verify(builder).requestFactory(factory.capture());
        assertThat(factory.getValue()).isInstanceOf(JdkClientHttpRequestFactory.class);
        assertThat(ReflectionTestUtils.getField(factory.getValue(), "readTimeout"))
                .isEqualTo(Duration.ofSeconds(90));
    }

    @Test
    void rejectsNonPositiveTimeout() {
        assertThatThrownBy(() -> new ModelHttpClientConfiguration()
                .modelResponseTimeout(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("model-call-timeout");
    }
}
