package com.framenote.pagos.infrastructure.payments;

import com.framenote.pagos.application.port.PaymentGateway;
import java.util.UUID;

/**
 * Pasarela simulada para desarrollo y demostraciones sin credenciales. Nunca se activa en el perfil prod.
 * La aprobación ocurre en una pantalla del frontend que indica claramente que no hay cobro real.
 * El identificador de la orden incluye el importe para que la captura no dependa de memoria.
 */
public class SimulatedPaymentGateway implements PaymentGateway {
    @Override
    public String name() {
        return "simulated";
    }

    @Override
    public Checkout createCheckout(CheckoutRequest request) {
        String orderId = "SIM_" + request.amountDecimal() + "_" + request.currency() + "_" + UUID.randomUUID();
        return new Checkout(orderId, request.returnUrl() + "&simulated=1");
    }

    @Override
    public CaptureResult capture(String providerOrderId, String paymentId) {
        String[] parts = providerOrderId == null ? new String[0] : providerOrderId.split("_");
        if (parts.length != 4 || !"SIM".equals(parts[0]))
            return new CaptureResult(false, "0", "USD", "Orden simulada desconocida");
        return new CaptureResult(true, parts[1], parts[2], "Pago simulado");
    }
}
