package com.ecommerce.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class AssistantControllerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesCleanJsonOutput() {
        var parsed = AssistantController.parseModelOutput(
                mapper,
                "{\"reply\":\"推荐以下好物\",\"recommendedSkus\":[\"LM-001\",\"LM-002\"]}"
        );
        assertEquals("推荐以下好物", parsed.reply());
        assertEquals(List.of("LM-001", "LM-002"), parsed.skus());
    }

    @Test
    void parsesFencedJsonOutput() {
        var parsed = AssistantController.parseModelOutput(
                mapper,
                "```json\n{\"reply\":\"为你挑选了这款\",\"recommendedSkus\":[\"LM-003\"]}\n```"
        );
        assertEquals("为你挑选了这款", parsed.reply());
        assertEquals(List.of("LM-003"), parsed.skus());
    }

    @Test
    void fallsBackToPlainTextWhenNotJson() {
        var parsed = AssistantController.parseModelOutput(mapper, "你好，请问有什么可以帮您？");
        assertEquals("你好，请问有什么可以帮您？", parsed.reply());
        assertTrue(parsed.skus().isEmpty());
    }
}
