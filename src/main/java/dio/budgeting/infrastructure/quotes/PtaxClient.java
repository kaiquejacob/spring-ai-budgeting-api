package dio.budgeting.infrastructure.quotes;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import dio.budgeting.application.quotes.QuoteProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

@Component
class PtaxClient implements QuoteProvider {

    private static final String PERIOD_PATH =
            "/CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)";
    private static final DateTimeFormatter REQUEST_DATE = DateTimeFormatter.ofPattern("MM-dd-uuuu", Locale.ROOT);

    private final RestClient client;

    PtaxClient(RestClient.Builder builder,
               @Value("${app.ptax.base-url:https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata}") String baseUrl,
               @Value("${app.ptax.connect-timeout:2s}") Duration connectTimeout,
               @Value("${app.ptax.read-timeout:4s}") Duration readTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        client = builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public List<Point> closings(String currency, LocalDate from, LocalDate through) {
        try {
            var payload = client.get().uri(uri -> uri.path(PERIOD_PATH)
                            .queryParam("@moeda", quoted(currency))
                            .queryParam("@dataInicial", quoted(from.format(REQUEST_DATE)))
                            .queryParam("@dataFinalCotacao", quoted(through.format(REQUEST_DATE)))
                            .queryParam("$format", "json")
                            .build())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(Payload.class);
            return extract(currency, payload, from, through);
        } catch (RestClientException | IllegalArgumentException | java.time.DateTimeException failure) {
            throw unavailable(currency, failure);
        }
    }

    private static List<Point> extract(String currency, Payload payload, LocalDate from, LocalDate through) {
        if (payload == null || payload.value() == null || payload.nextLink() != null) {
            throw unavailable(currency, null);
        }
        var periods = new TreeMap<LocalDate, Closing>();
        for (var row : payload.value()) {
            if (row == null || row.tipoBoletim() == null) throw unavailable(currency, null);
            if (!"Fechamento".equals(row.tipoBoletim())) continue;
            if (row.dataHoraCotacao() == null || row.cotacaoVenda() == null || row.cotacaoVenda().signum() <= 0) {
                throw unavailable(currency, null);
            }
            var timestamp = LocalDateTime.parse(row.dataHoraCotacao().replace(' ', 'T'));
            var date = timestamp.toLocalDate();
            if (date.isBefore(from) || date.isAfter(through)) continue;
            periods.merge(date, new Closing(timestamp, row.cotacaoVenda()),
                    (first, second) -> second.timestamp().isAfter(first.timestamp()) ? second : first);
        }
        if (periods.isEmpty()) throw unavailable(currency, null);
        return periods.entrySet().stream().map(entry -> new Point(entry.getKey(), entry.getValue().value())).toList();
    }

    private static String quoted(String value) {
        return "'" + value + "'";
    }

    private static Unavailable unavailable(String currency, Throwable cause) {
        return new Unavailable("No complete closing series for " + currency, cause);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Payload(List<Rate> value, @JsonProperty("@odata.nextLink") String nextLink) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Rate(BigDecimal cotacaoVenda, String dataHoraCotacao, String tipoBoletim) {}

    private record Closing(LocalDateTime timestamp, BigDecimal value) {}
}
