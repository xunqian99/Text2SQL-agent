package com.text2sql.agent.generation;

import com.text2sql.agent.budget.BudgetHttpRequestFactory;
import com.text2sql.agent.config.AgentProperties;
import com.text2sql.agent.cost.CostQuota;
import com.text2sql.agent.observability.LlmCallLog;
import com.text2sql.agent.retrieval.CatalogFixture;
import com.text2sql.agent.retrieval.SchemaContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.URI;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Exercise the production clients at former weekday cutoffs without a network call. */
class ModelAvailabilityTest {
    private static Clock beijingTime(String hhmm) {
        return Clock.fixed(OffsetDateTime.parse("2026-12-15T" + hhmm + ":00+08:00").toInstant(), ZoneOffset.UTC);
    }

    @ParameterizedTest
    @CsvSource({"generate,false,08:58", "correction,false,09:00", "messages,false,13:58", "tools,false,14:00",
            "generate,true,15:00", "correction,true,17:59", "messages,true,10:00", "tools,true,11:59"})
    void everyEntryPointStillReservesAndSettlesOneCall(String path, boolean byok, String time) {
        var props = new AgentProperties();
        props.getLlm().setApiKey(byok ? "" : "test-server-key");
        var quota = mock(CostQuota.class);
        var lease = mock(CostQuota.Lease.class);
        when(quota.reserve(anyString(), anyInt(), anyString())).thenReturn(lease);
        var reply = new ChatResponse(List.of(new Generation(new AssistantMessage("SELECT 1"))));
        var clock = beijingTime(time);
        try (var clocks = mockStatic(Clock.class, CALLS_REAL_METHODS);
             var clients = mockConstruction(OpenAiChatModel.class,
                     (model, ctx) -> when(model.call(any(Prompt.class))).thenReturn(reply))) {
            clocks.when(Clock::systemUTC).thenReturn(clock);
            var generator = new LlmSqlGenerator(props, new PromptTemplate(props), mock(LlmCallLog.class),
                    quota, CatalogFixture.healthy());
            var schema = new SchemaContext(List.of(), List.of(), "", "fixture");
            String key = byok ? "test-byok" : null;
            switch (path) {
                case "generate" -> generator.generate("fixture", schema, null, key);
                case "correction" -> generator.generateCorrection("fixture", schema, "SELECT 0", "retry", null, key);
                case "messages" -> generator.callMessages(List.of(new UserMessage("fixture")), "REWRITE", null, key);
                case "tools" -> generator.callWithTools(List.of(new UserMessage("fixture")), List.of(), "TOOLS", null, key);
                default -> throw new AssertionError(path);
            }
            verify(quota).reserve(anyString(), eq(1), anyString());
            verify(clients.constructed().getFirst()).call(any(Prompt.class));
            verify(lease).complete(reply);
            verify(lease).close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"08:58", "09:00", "11:59", "12:00", "13:58", "14:00", "17:59", "18:00"})
    void transportSendsOnceAcrossWeekdayBoundaries(String time) throws Exception {
        var clock = beijingTime(time);
        var endpoint = URI.create("https://api.deepseek.com/v1/chat/completions");
        var wire = mock(ClientHttpRequest.class);
        var response = mock(ClientHttpResponse.class);
        when(wire.execute()).thenReturn(response);
        try (var clocks = mockStatic(Clock.class, CALLS_REAL_METHODS);
             var transports = mockConstruction(JdkClientHttpRequestFactory.class,
                     (factory, ctx) -> when(factory.createRequest(endpoint, HttpMethod.POST)).thenReturn(wire))) {
            clocks.when(Clock::systemUTC).thenReturn(clock);
            var request = new BudgetHttpRequestFactory(60).createRequest(endpoint, HttpMethod.POST);
            assertThat(request.execute()).isSameAs(response);
            verify(wire).execute();
            assertThat(transports.constructed()).hasSize(1);
        }
    }
}
