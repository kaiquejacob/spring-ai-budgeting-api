package dio.budgeting.infrastructure.http;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static dio.budgeting.infrastructure.http.AuthenticatedTestSession.authenticated;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:quotes;MODE=MySQL")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(QuotesHttpTest.FixedTime.class)
class QuotesHttpTest {

    private static final String ALICE = "00000000-0000-0000-0000-000000000001";
    private static final String BOB = "00000000-0000-0000-0000-000000000002";
    private static final Instant START = Instant.parse("2026-11-30T00:30:00Z");
    private static final AtomicReference<Instant> NOW = new AtomicReference<>(START);
    private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
    private static final HttpServer PTAX = startProvider();
    private static volatile Mode mode = Mode.VALID;

    @Autowired private MockMvc mvc;

    @DynamicPropertySource
    static void providerUrl(DynamicPropertyRegistry registry) {
        registry.add("app.ptax.base-url", () -> "http://127.0.0.1:" + PTAX.getAddress().getPort());
    }

    @AfterAll
    static void stopProvider() {
        PTAX.stop(0);
    }

    @Test
    void anonymousRequestRequiresSession() throws Exception {
        mvc.perform(get("/quotes")).andExpect(status().isUnauthorized());
    }

    @Test
    void filtersClosingsAndKeepsOnlyCompleteSnapshotsAcrossAccounts() throws Exception {
        mode = Mode.FAILURE;
        mvc.perform(get("/quotes").with(authenticated(ALICE))).andExpect(status().isServiceUnavailable());

        REQUESTS.clear();
        mode = Mode.VALID;
        mvc.perform(get("/quotes").with(authenticated(ALICE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PTAX"))
                .andExpect(jsonPath("$.base").value("BRL"))
                .andExpect(jsonPath("$.fetchedAt").value(START.toString()))
                .andExpect(jsonPath("$.status").value("REFRESHED"))
                .andExpect(jsonPath("$.quotes[*].code").value(contains("USD", "EUR", "GBP")))
                .andExpect(jsonPath("$.quotes[0].value").value(5.25))
                .andExpect(jsonPath("$.quotes[0].closingDate").value("2026-11-27"))
                .andExpect(jsonPath("$.quotes[0].changePercent").value(5.0))
                .andExpect(jsonPath("$.quotes[0].series[*].date").value(contains("2026-10-31", "2026-11-27")))
                .andExpect(jsonPath("$.quotes[0].series[*].value").value(contains(5, 5.25)))
                .andExpect(jsonPath("$.quotes[1].changePercent").value(-5.0))
                .andExpect(jsonPath("$.quotes[2].changePercent").value(nullValue()))
                .andDo(result -> System.out.println("PTAX JSON: " + result.getResponse().getContentAsString()));
        assertThat(REQUESTS).containsExactly(uri("USD"), uri("EUR"), uri("GBP"));

        NOW.set(START.plus(Duration.ofMinutes(59)));
        mvc.perform(get("/quotes").with(authenticated(BOB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CACHED"))
                .andExpect(jsonPath("$.fetchedAt").value(START.toString()));
        assertThat(REQUESTS).hasSize(3);

        NOW.set(START.plus(Duration.ofHours(1)));
        for (Mode failure : List.of(Mode.FAILURE, Mode.EMPTY, Mode.INVALID)) {
            mode = failure;
            REQUESTS.clear();
            mvc.perform(get("/quotes").with(authenticated(BOB)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CACHED"))
                    .andExpect(jsonPath("$.fetchedAt").value(START.toString()))
                    .andExpect(jsonPath("$.quotes[0].value").value(5.25));
            assertThat(REQUESTS).containsExactly(uri("USD"), uri("EUR"));
        }

        mode = Mode.VALID;
        mvc.perform(get("/quotes").with(authenticated(ALICE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REFRESHED"))
                .andExpect(jsonPath("$.fetchedAt").value(NOW.get().toString()));
    }

    private static String uri(String code) {
        return "/CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)"
                + "?@moeda='" + code + "'&@dataInicial='10-31-2026'&@dataFinalCotacao='11-29-2026'&$format=json";
    }

    private static HttpServer startProvider() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var uri = URLDecoder.decode(exchange.getRequestURI().toASCIIString(), StandardCharsets.UTF_8);
                    REQUESTS.add(uri);
                    boolean euro = uri.contains("@moeda='EUR'");
                    var body = uri.contains("@moeda='USD'") ? usd(mode == Mode.VALID ? "5.2500" : "5.5000") :
                            euro ? euro() : """
                            {"value":[{"cotacaoVenda":7.1,"dataHoraCotacao":"2026-11-27 13:00:00","tipoBoletim":"Fechamento"}]}
                            """;
                    var bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(euro && mode == Mode.FAILURE ? 502 : 200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String usd(String value) {
        return """
                {"value":[
                   {"cotacaoVenda":%s,"cotacaoCompra":42,"dataHoraCotacao":"2026-11-27 13:01:00.123456","tipoBoletim":"Fechamento"},
                   {"cotacaoVenda":8,"dataHoraCotacao":"2026-11-27 14:00:00","tipoBoletim":"Intermediario"},
                   {"cotacaoVenda":5,"dataHoraCotacao":"2026-10-31 13:00:00","tipoBoletim":"Fechamento"},
                   {"cotacaoVenda":4,"dataHoraCotacao":"2026-11-27 13:00:00","tipoBoletim":"Fechamento"},
                   {"cotacaoVenda":9,"dataHoraCotacao":"2026-10-30 13:00:00","tipoBoletim":"Fechamento"},
                   {"cotacaoVenda":9,"dataHoraCotacao":"2026-11-30 13:00:00","tipoBoletim":"Fechamento"}]}
                """.formatted(value);
    }

    private static String euro() {
        return switch (mode) {
            case VALID, FAILURE -> """
                    {"value":[
                      {"cotacaoVenda":6,"dataHoraCotacao":"2026-11-25 13:00:00","tipoBoletim":"Fechamento"},
                      {"cotacaoVenda":5.7,"dataHoraCotacao":"2026-11-27 13:00:00","tipoBoletim":"Fechamento"}]}
                    """;
            case EMPTY -> "{\"value\":[]}";
            case INVALID -> """
                    {"value":[{"cotacaoVenda":0,"dataHoraCotacao":"2026-11-27 13:00:00","tipoBoletim":"Fechamento"}]}
                    """;
        };
    }

    enum Mode { VALID, FAILURE, EMPTY, INVALID }

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock quoteTestClock() {
            return new Clock() {
                @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
                @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
                @Override public Instant instant() { return NOW.get(); }
            };
        }
    }
}
