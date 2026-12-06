package com.looptrip;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class LoopTripApplicationTests {

    @Autowired
    private ChatClient.Builder chatClientBuilder;

    @Test
    void contextLoadsWithChatClientBuilder() {
        assertThat(chatClientBuilder).isNotNull();
    }
}
