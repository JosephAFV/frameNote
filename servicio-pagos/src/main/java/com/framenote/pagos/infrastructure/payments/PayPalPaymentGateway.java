package com.framenote.pagos.infrastructure.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.framenote.pagos.application.port.PaymentGateway;
import com.framenote.pagos.config.PagosProperties;
import com.framenote.common.domain.RuleViolationException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adaptador de PayPal Checkout (Orders API v2): crea la orden, devuelve el enlace de aprobación y
 * captura el cobro desde el servidor. Funciona en sandbox o en producción según PAYPAL_MODE.
 */
public class PayPalPaymentGateway implements PaymentGateway {
    private static final Logger log = LoggerFactory.getLogger(PayPalPaymentGateway.class);

    private final PagosProperties.PayPal settings;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private String accessToken;
    private Instant accessTokenExpiry = Instant.EPOCH;

    public PayPalPaymentGateway(PagosProperties.PayPal settings, ObjectMapper json) {
        this.settings = settings;
        this.json = json;
    }

    @Override
    public String name() {
        return "paypal";
    }

    @Override
    public Checkout createCheckout(CheckoutRequest request) {
        ObjectNode body = json.createObjectNode();
        body.put("intent", "CAPTURE");
        ObjectNode unit = body.putArray("purchase_units").addObject();
        unit.put("reference_id", request.paymentId());
        unit.put("custom_id", request.paymentId());
        unit.put("description", request.description());
        unit.putObject("amount").put("currency_code", request.currency()).put("value", request.amountDecimal());
        ObjectNode context = body.putObject("payment_source").putObject("paypal").putObject("experience_context");
        context.put("brand_name", "FrameNote");
        context.put("shipping_preference", "NO_SHIPPING");
        context.put("user_action", "PAY_NOW");
        context.put("locale", "es-EC");
        context.put("return_url", request.returnUrl());
        context.put("cancel_url", request.cancelUrl());

        JsonNode order = send("POST", "/v2/checkout/orders", body.toString(), request.paymentId());
        String approval = null;
        for (JsonNode link : order.path("links")) {
            String rel = link.path("rel").asText();
            if ("payer-action".equals(rel) || "approve".equals(rel)) approval = link.path("href").asText();
        }
        if (approval == null) throw new RuleViolationException("PayPal no devolvió el enlace de pago");
        return new Checkout(order.path("id").asText(), approval);
    }

    @Override
    public CaptureResult capture(String providerOrderId, String paymentId) {
        JsonNode order;
        try {
            order = send("POST", "/v2/checkout/orders/" + providerOrderId + "/capture", "{}", paymentId + "-capture");
        } catch (PayPalException error) {
            // Si la orden ya fue capturada (reintento), se consulta su estado real.
            if (error.status != 422) return new CaptureResult(false, "0", "USD", error.getMessage());
            order = send("GET", "/v2/checkout/orders/" + providerOrderId, null, null);
        }
        String status = order.path("status").asText();
        JsonNode capture = order.path("purchase_units").path(0).path("payments").path("captures").path(0);
        JsonNode amount = capture.path("amount");
        boolean completed = "COMPLETED".equals(status) && "COMPLETED".equals(capture.path("status").asText());
        return new CaptureResult(completed, amount.path("value").asText("0"), amount.path("currency_code").asText(""),
                "Estado PayPal: " + status);
    }

    private synchronized String token() {
        if (accessToken != null && Instant.now().isBefore(accessTokenExpiry)) return accessToken;
        String credentials = Base64.getEncoder().encodeToString(
                (settings.clientId() + ":" + settings.clientSecret()).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/v1/oauth2/token"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Basic " + credentials)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials"))
                .build();
        JsonNode response = execute(request);
        accessToken = response.path("access_token").asText();
        accessTokenExpiry = Instant.now().plusSeconds(Math.max(60, response.path("expires_in").asLong(300) - 60));
        return accessToken;
    }

    private JsonNode send(String method, String path, String body, String requestId) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(settings.baseUrl() + path))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token())
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation");
        if (requestId != null) builder.header("PayPal-Request-Id", requestId);
        builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return execute(builder.build());
    }

    private JsonNode execute(HttpRequest request) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 300) {
                log.warn("PayPal respondió {} en {}: {}", response.statusCode(), request.uri().getPath(), response.body());
                throw new PayPalException(response.statusCode(), "PayPal rechazó la operación (" + response.statusCode() + ")");
            }
            return json.readTree(response.body());
        } catch (IOException error) {
            throw new RuleViolationException("No se pudo contactar a PayPal. Intenta de nuevo.");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new RuleViolationException("Operación con PayPal interrumpida");
        }
    }

    static final class PayPalException extends RuleViolationException {
        final int status;

        PayPalException(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
