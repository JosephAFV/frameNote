<?php
declare(strict_types=1);

/**
 * Pasarela de pagos: PayPal Orders API v2 (sandbox/live) o simulador para demostración.
 */
final class PayPalGateway
{
    private string $provider;
    private string $clientId;
    private string $clientSecret;
    private string $baseUrl;

    public function __construct()
    {
        $configured = strtolower(trim((string)(getenv('PAYMENTS_PROVIDER') ?: 'simulated')));
        $this->clientId = trim((string)(getenv('PAYPAL_CLIENT_ID') ?: ''));
        $this->clientSecret = trim((string)(getenv('PAYPAL_CLIENT_SECRET') ?: ''));
        $mode = strtolower(trim((string)(getenv('PAYPAL_MODE') ?: 'sandbox')));
        $this->baseUrl = $mode === 'live' ? 'https://api-m.paypal.com' : 'https://api-m.sandbox.paypal.com';
        $this->provider = ($configured === 'paypal' && $this->clientId !== '' && $this->clientSecret !== '')
            ? 'paypal'
            : 'simulated';
    }

    public function name(): string
    {
        return $this->provider;
    }

    /** @return array{providerOrderId: string, approvalUrl: string} */
    public function createCheckout(string $paymentId, string $description, string $amountDecimal, string $currency, string $returnUrl, string $cancelUrl): array
    {
        if ($this->provider !== 'paypal') {
            return [
                'providerOrderId' => 'SIM-' . substr($paymentId, 0, 8),
                'approvalUrl' => $returnUrl,
            ];
        }

        $token = $this->accessToken();
        $payload = json_encode([
            'intent' => 'CAPTURE',
            'purchase_units' => [[
                'reference_id' => $paymentId,
                'description' => $description,
                'amount' => [
                    'currency_code' => $currency,
                    'value' => $amountDecimal,
                ],
            ]],
            'application_context' => [
                'return_url' => $returnUrl,
                'cancel_url' => $cancelUrl,
                'user_action' => 'PAY_NOW',
            ],
        ]);

        $res = $this->httpJson('POST', $this->baseUrl . '/v2/checkout/orders', $payload, [
            'Authorization: Bearer ' . $token,
            'Content-Type: application/json',
        ]);

        $approvalUrl = $returnUrl;
        foreach (($res['links'] ?? []) as $link) {
            if (($link['rel'] ?? '') === 'approve' && !empty($link['href'])) {
                $approvalUrl = (string)$link['href'];
                break;
            }
        }
        return [
            'providerOrderId' => (string)($res['id'] ?? $paymentId),
            'approvalUrl' => $approvalUrl,
        ];
    }

    /** @return array{completed: bool, amountDecimal: string, currency: string, detail: string} */
    public function capture(string $providerOrderId, string $expectedAmount, string $expectedCurrency): array
    {
        if ($this->provider !== 'paypal') {
            return [
                'completed' => true,
                'amountDecimal' => $expectedAmount,
                'currency' => $expectedCurrency,
                'detail' => 'Simulador confirmado',
            ];
        }

        try {
            $token = $this->accessToken();
            $res = $this->httpJson('POST', $this->baseUrl . '/v2/checkout/orders/' . rawurlencode($providerOrderId) . '/capture', '{}', [
                'Authorization: Bearer ' . $token,
                'Content-Type: application/json',
            ]);
            $status = (string)($res['status'] ?? '');
            $capture = $res['purchase_units'][0]['payments']['captures'][0] ?? null;
            $amt = (string)($capture['amount']['value'] ?? '0.00');
            $cur = (string)($capture['amount']['currency_code'] ?? $expectedCurrency);
            return [
                'completed' => $status === 'COMPLETED',
                'amountDecimal' => $amt,
                'currency' => $cur,
                'detail' => $status ?: 'Estado desconocido en PayPal',
            ];
        } catch (Throwable $e) {
            return [
                'completed' => false,
                'amountDecimal' => '0.00',
                'currency' => $expectedCurrency,
                'detail' => $e->getMessage(),
            ];
        }
    }

    private function accessToken(): string
    {
        $ch = curl_init($this->baseUrl . '/v1/oauth2/token');
        curl_setopt_array($ch, [
            CURLOPT_POST => true,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 12,
            CURLOPT_USERPWD => $this->clientId . ':' . $this->clientSecret,
            CURLOPT_POSTFIELDS => 'grant_type=client_credentials',
            CURLOPT_HTTPHEADER => ['Accept: application/json'],
        ]);
        $raw = curl_exec($ch);
        $code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);
        $json = is_string($raw) ? json_decode($raw, true) : null;
        if ($code >= 400 || empty($json['access_token'])) {
            throw new RuntimeException('No se pudo autenticar con PayPal');
        }
        return (string)$json['access_token'];
    }

    /** @return array<string, mixed> */
    private function httpJson(string $method, string $url, string $body, array $headers): array
    {
        $ch = curl_init($url);
        curl_setopt_array($ch, [
            CURLOPT_CUSTOMREQUEST => $method,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 15,
            CURLOPT_POSTFIELDS => $body,
            CURLOPT_HTTPHEADER => $headers,
        ]);
        $raw = curl_exec($ch);
        $code = curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);
        $decoded = is_string($raw) ? json_decode($raw, true) : null;
        if ($code >= 400 || !is_array($decoded)) {
            throw new RuntimeException('PayPal respondió HTTP ' . $code);
        }
        return $decoded;
    }
}
