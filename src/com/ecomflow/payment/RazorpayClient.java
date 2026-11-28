package com.ecomflow.payment;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import com.ecomflow.exceptions.PaymentGatewayException;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.FieldNamingPolicy;
import com.google.gson.GsonBuilder;

public final class RazorpayClient {
    private static final String API_BASE_URL = "https://api.razorpay.com/v1";
    // Razorpay requires at least 15 minutes; the app's 5-minute timeout must cancel the link itself.
    // Any later paid status after app cancellation requires refund handling, not order placement.
    public static final long LINK_EXPIRY_MINUTES = 20;
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    private final String keyId;
    private final String keySecret;
    private final HttpClient httpClient;

    public RazorpayClient() {
        this(System.getenv("RAZORPAY_KEY_ID"), System.getenv("RAZORPAY_KEY_SECRET"));
    }

    private RazorpayClient(String keyId, String keySecret) {
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            throw new PaymentGatewayException(
                    "Razorpay is not configured. Set RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET environment variables.");
        }
        this.keyId = keyId.trim();
        this.keySecret = keySecret.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public PaymentLink createPaymentLink(
            long amountInPaise, String referenceId, String description, long expireByEpoch) {
        if (amountInPaise <= 0) {
            throw new IllegalArgumentException("Razorpay amount must be greater than zero paise.");
        }
        if (referenceId == null || referenceId.isBlank() || referenceId.length() > 40) {
            throw new IllegalArgumentException("Razorpay reference ID must contain 1 to 40 characters.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Razorpay payment description cannot be blank.");
        }
        if (expireByEpoch <= 0) {
            throw new IllegalArgumentException("Razorpay expiry must be a positive Unix timestamp.");
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("amount", amountInPaise);
        payload.addProperty("currency", "INR");
        payload.addProperty("accept_partial", false);
        payload.addProperty("reference_id", referenceId);
        payload.addProperty("description", description);
        payload.addProperty("expire_by", expireByEpoch);
        JsonObject notify = new JsonObject();
        notify.addProperty("email", false);
        notify.addProperty("sms", false);
        payload.add("notify", notify);

        HttpRequest request = requestBuilder(API_BASE_URL + "/payment_links")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload)))
                .build();
        return send(request, "create a Razorpay payment link");
    }

    public PaymentLink fetchPaymentLink(String id) {
        HttpRequest request = requestBuilder(paymentLinkUrl(id))
                .GET()
                .build();
        return send(request, "fetch the Razorpay payment link");
    }

    public PaymentLink cancelPaymentLink(String id) {
        HttpRequest request = requestBuilder(paymentLinkUrl(id) + "/cancel")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        return send(request, "cancel the Razorpay payment link");
    }

    private HttpRequest.Builder requestBuilder(String url) {
        String credentials = keyId + ":" + keySecret;
        String encodedCredentials = Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Basic " + encodedCredentials)
                .header("Accept", "application/json");
    }

    private String paymentLinkUrl(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Razorpay payment link ID cannot be blank.");
        }
        String encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20");
        return API_BASE_URL + "/payment_links/" + encodedId;
    }

    private PaymentLink send(HttpRequest request, String operation) {
        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new PaymentGatewayException(
                        "Could not " + operation + " (HTTP " + response.statusCode()
                                + "): " + apiErrorMessage(response.body()));
            }
            return parsePaymentLink(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentGatewayException("Interrupted while trying to " + operation + ".", e);
        } catch (IOException e) {
            throw new PaymentGatewayException("Could not " + operation + ": " + e.getMessage(), e);
        }
    }

    private PaymentLink parsePaymentLink(String body) {
        try {
            LinkResponse response = GSON.fromJson(body, LinkResponse.class);
            if (response == null || response.id == null || response.status == null) {
                throw new PaymentGatewayException("Razorpay returned an incomplete payment link response.");
            }
            return new PaymentLink(
                    response.id,
                    response.shortUrl,
                    response.status,
                    response.amount,
                    response.amountPaid,
                    response.referenceId,
                    response.expireBy);
        } catch (JsonParseException | IllegalStateException e) {
            throw new PaymentGatewayException("Razorpay returned an unreadable payment link response.", e);
        }
    }

    private String apiErrorMessage(String body) {
        if (body != null && !body.isBlank()) {
            try {
                JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                JsonObject error = root.getAsJsonObject("error");
                if (error != null) {
                    String description = stringValue(error.get("description"));
                    if (description != null) {
                        return description;
                    }
                    String reason = stringValue(error.get("reason"));
                    if (reason != null) {
                        return reason;
                    }
                    String code = stringValue(error.get("code"));
                    if (code != null) {
                        return code;
                    }
                }
            } catch (JsonParseException | IllegalStateException e) {
                return "Razorpay returned an unreadable error response.";
            }
        }
        return "Razorpay did not provide an error description.";
    }

    private String stringValue(JsonElement element) {
        return element != null && element.isJsonPrimitive()
                ? element.getAsString()
                : null;
    }

    private static final class LinkResponse {
        private String id;
        private String shortUrl;
        private String status;
        private long amount;
        private long amountPaid;
        private String referenceId;
        private long expireBy;
    }

    public static final class PaymentLink {
        private final String id;
        private final String shortUrl;
        private final String status;
        private final long amount;
        private final long amountPaid;
        private final String referenceId;
        private final long expireBy;

        private PaymentLink(
                String id,
                String shortUrl,
                String status,
                long amount,
                long amountPaid,
                String referenceId,
                long expireBy) {
            this.id = id;
            this.shortUrl = shortUrl;
            this.status = status;
            this.amount = amount;
            this.amountPaid = amountPaid;
            this.referenceId = referenceId;
            this.expireBy = expireBy;
        }

        public String getId() {
            return id;
        }

        public String getShortUrl() {
            return shortUrl;
        }

        public String getStatus() {
            return status;
        }

        public long getAmount() {
            return amount;
        }

        public long getAmountPaid() {
            return amountPaid;
        }

        public String getReferenceId() {
            return referenceId;
        }

        public long getExpireBy() {
            return expireBy;
        }
    }
}
