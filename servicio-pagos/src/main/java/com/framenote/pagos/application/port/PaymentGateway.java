package com.framenote.pagos.application.port;

/** Contrato de la pasarela de pagos. PayPal y el simulador de desarrollo lo implementan. */
public interface PaymentGateway {
    /** Nombre corto del proveedor, por ejemplo "paypal". */
    String name();

    Checkout createCheckout(CheckoutRequest request);

    /** Captura el pago aprobado. Debe ser idempotente: repetirla no cobra dos veces. */
    CaptureResult capture(String providerOrderId, String paymentId);

    record CheckoutRequest(String paymentId, String description, String amountDecimal, String currency,
                           String returnUrl, String cancelUrl) {}

    record Checkout(String providerOrderId, String approvalUrl) {}

    /**
     * @param completed true solo si la pasarela confirmó el cobro
     * @param amountDecimal importe capturado según la pasarela
     */
    record CaptureResult(boolean completed, String amountDecimal, String currency, String detail) {}
}
