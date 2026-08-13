package com.chatbot.provider.gemini;

import com.chatbot.extraction.exception.DocumentExtractionException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class GeminiImageVisionProviderTest {

    private ObjectMapper objectMapper;
    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer mockServer;
    private GeminiImageVisionProvider visionProvider;

    @BeforeEach
    public void setUp() {
        objectMapper = new ObjectMapper();
        restClientBuilder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        RestClient restClient = restClientBuilder.build();

        visionProvider = new GeminiImageVisionProvider(
                objectMapper,
                "Describe this image in detail.",
                restClient
        );
        visionProvider.setApiKey("test-gemini-key");
        visionProvider.setVisionModel("gemini-2.5-flash");
    }

    @Test
    public void testDescribeImage_MissingApiKey_ThrowsException() {
        visionProvider.setApiKey("");
        assertThrows(DocumentExtractionException.class, () ->
                visionProvider.describeImage("dummy-bytes".getBytes(), "sample.png"));
    }

    @Test
    public void testDescribeImage_Success() throws Exception {
        String jsonResponse = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "A detailed summary of the chart showing annual revenue increase."
                          }
                        ]
                      }
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=test-gemini-key"))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.contents[0].parts[0].inline_data.mime_type").value("image/png"))
                .andExpect(jsonPath("$.contents[0].parts[1].text").value("Describe this image in detail."))
                .andRespond(withSuccess(jsonResponse, MediaType.APPLICATION_JSON));

        byte[] sampleImage = "fake-png-data".getBytes();
        String description = visionProvider.describeImage(sampleImage, "chart.png");

        assertNotNull(description);
        assertEquals("A detailed summary of the chart showing annual revenue increase.", description);
        mockServer.verify();
    }
}
