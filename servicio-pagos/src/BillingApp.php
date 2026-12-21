<?php
declare(strict_types=1);

require_once __DIR__ . '/Plans.php';
require_once __DIR__ . '/PayPalGateway.php';

/**
 * Microservicio de Pagos implementado en PHP 8.3 + PostgreSQL (PDO).
 * Mantiene compatibilidad total con payment_records, espacios, notificaciones y frontend Angular.
 */
final class BillingApp
{
    private PDO $pdo;
    private PayPalGateway $gateway;
    private string $espaciosUrl;
    private string $notificacionesUrl;
    private string $identidadUrl;
    private string $internalToken;
    private string $appUrl;

    public function __construct()
    {
        $host = getenv('DB_HOST') ?: 'postgres';
        $port = getenv('DB_PORT') ?: '5432';
        $dbName = getenv('DB_NAME') ?: 'pagos';
        $user = getenv('DB_USERNAME') ?: 'framenote';
        $pass = getenv('DB_PASSWORD') ?: 'framenote_dev';

        $this->pdo = new PDO(
            "pgsql:host={$host};port={$port};dbname={$dbName}",
            $user,
            $pass,
            [
                PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION,
                PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
            ]
        );
        $this->ensureSchema();

        $this->gateway = new PayPalGateway();
        $this->espaciosUrl = rtrim((string)(getenv('ESPACIOS_URL') ?: 'http://servicio-espacios:8082'), '/');
        $this->notificacionesUrl = rtrim((string)(getenv('NOTIFICACIONES_URL') ?: 'http://servicio-notificaciones:8086'), '/');
        $this->identidadUrl = rtrim((string)(getenv('IDENTIDAD_URL') ?: 'http://servicio-identidad:8081'), '/');
        $this->internalToken = (string)(getenv('INTERNAL_TOKEN') ?: 'dev-only-internal-token-0123456789');
        $this->appUrl = rtrim((string)(getenv('APP_URL') ?: 'http://localhost:3000'), '/');
    }

    private function ensureSchema(): void
    {
        $this->pdo->exec(<<<'SQL'
            CREATE TABLE IF NOT EXISTS payment_records (
                id                varchar(255) PRIMARY KEY,
                workspace_id      varchar(255) NOT NULL,
                account_id        varchar(255) NOT NULL,
                plan              varchar(255) NOT NULL,
                amount_cents      integer NOT NULL,
                currency          varchar(255) NOT NULL,
                provider          varchar(255) NOT NULL,
                provider_order_id varchar(255),
                status            varchar(255) NOT NULL,
                created_at        timestamp(6) with time zone,
                completed_at      timestamp(6) with time zone
            );
            CREATE INDEX IF NOT EXISTS ix_payment_workspace ON payment_records (workspace_id, created_at);
            CREATE INDEX IF NOT EXISTS ix_payment_status ON payment_records (status);
        SQL);
    }

    public function handle(): void
    {
        $method = $_SERVER['REQUEST_METHOD'] ?? 'GET';
        $path = parse_url($_SERVER['REQUEST_URI'] ?? '/', PHP_URL_PATH) ?: '/';

        try {
            if ($method === 'GET' && ($path === '/actuator/health' || $path === '/health')) {
                $this->pdo->query('SELECT 1');
                $this->json(200, [
                    'status' => 'UP',
                    'language' => 'PHP 8.3',
                    'database' => 'PostgreSQL',
                    'provider' => $this->gateway->name(),
                ]);
                return;
            }

            if ($method === 'GET' && $path === '/v3/api-docs') {
                $this->json(200, [
                    'openapi' => '3.0.3',
                    'info' => [
                        'title' => 'FrameNote · Servicio Pagos (PHP 8.3 + PostgreSQL)',
                        'version' => '2.0.0',
                        'description' => 'Microservicio en PHP 8.3 para checkout, captura PayPal/simulador e historial de pagos.',
                    ],
                    'paths' => [
                        '/api/billing/plans' => ['get' => ['summary' => 'Listar planes comerciales']],
                        '/api/workspaces/{wid}/billing' => ['get' => ['summary' => 'Resumen de facturación e historial']],
                        '/api/workspaces/{wid}/billing/checkout' => ['post' => ['summary' => 'Iniciar orden de pago']],
                        '/api/billing/payments/{id}/capture' => ['post' => ['summary' => 'Confirmar pago y activar plan']],
                        '/api/billing/payments/{id}/cancel' => ['post' => ['summary' => 'Cancelar orden pendiente']],
                    ],
                ]);
                return;
            }

            if ($method === 'GET' && $path === '/api/billing/plans') {
                $this->json(200, Plans::list());
                return;
            }

            if ($method === 'GET' && preg_match('#^/api/workspaces/([^/]+)/billing$#', $path, $m)) {
                $accountId = $this->requireAccount();
                $wid = urldecode($m[1]);
                $workspace = $this->requireOwnerWorkspace($wid, $accountId);
                $stmt = $this->pdo->prepare('SELECT * FROM payment_records WHERE workspace_id = :wid ORDER BY created_at DESC');
                $stmt->execute(['wid' => $wid]);
                $history = array_map([$this, 'paymentView'], $stmt->fetchAll());
                $this->json(200, [
                    'workspaceId' => $wid,
                    'usage' => $workspace['usage'],
                    'plans' => Plans::list(),
                    'payments' => $history,
                    'provider' => $this->gateway->name(),
                ]);
                return;
            }

            if ($method === 'POST' && preg_match('#^/api/workspaces/([^/]+)/billing/checkout$#', $path, $m)) {
                $accountId = $this->requireAccount();
                $wid = urldecode($m[1]);
                $this->requireOwnerWorkspace($wid, $accountId);
                $body = $this->readJson();
                $plan = Plans::find($body['plan'] ?? null);
                if ($plan === null) {
                    $this->error(400, 'RULE_VIOLATION', 'Plan no reconocido');
                    return;
                }
                if ((int)$plan['priceCents'] <= 0) {
                    $this->error(400, 'RULE_VIOLATION', 'El plan Free no requiere pago');
                    return;
                }
                $paymentId = Plans::uuidv4();
                $returnUrl = $this->appUrl . '/#/billing?payment=' . $paymentId;
                $checkout = $this->gateway->createCheckout(
                    $paymentId,
                    'FrameNote ' . $plan['name'] . ' · 30 días',
                    (string)$plan['price'],
                    Plans::CURRENCY,
                    $returnUrl,
                    $returnUrl . '&cancelled=1'
                );
                $now = gmdate('Y-m-d\TH:i:s\Z');
                $stmt = $this->pdo->prepare(
                    'INSERT INTO payment_records (id, workspace_id, account_id, plan, amount_cents, currency, provider, provider_order_id, status, created_at)
                     VALUES (:id, :wid, :aid, :plan, :cents, :cur, :prov, :ord, :st, :cat)'
                );
                $stmt->execute([
                    'id' => $paymentId,
                    'wid' => $wid,
                    'aid' => $accountId,
                    'plan' => $plan['id'],
                    'cents' => $plan['priceCents'],
                    'cur' => Plans::CURRENCY,
                    'prov' => $this->gateway->name(),
                    'ord' => $checkout['providerOrderId'],
                    'st' => 'CREATED',
                    'cat' => $now,
                ]);
                $this->json(200, [
                    'paymentId' => $paymentId,
                    'approvalUrl' => $checkout['approvalUrl'],
                    'provider' => $this->gateway->name(),
                ]);
                return;
            }

            if ($method === 'POST' && preg_match('#^/api/billing/payments/([^/]+)/capture$#', $path, $m)) {
                $accountId = $this->requireAccount();
                $pid = urldecode($m[1]);
                $this->capturePayment($pid, $accountId);
                return;
            }

            if ($method === 'POST' && preg_match('#^/api/billing/payments/([^/]+)/cancel$#', $path, $m)) {
                $accountId = $this->requireAccount();
                $pid = urldecode($m[1]);
                $this->cancelPayment($pid, $accountId);
                return;
            }

            $this->error(404, 'NOT_FOUND', 'Recurso no encontrado');
        } catch (ApiError $e) {
            $this->error($e->status, $e->codeName, $e->getMessage());
        } catch (Throwable $e) {
            error_log('[servicio-pagos PHP] ' . $e->getMessage());
            $this->error(500, 'INTERNAL_ERROR', 'Ocurrió un error inesperado en el servicio de pagos.');
        }
    }

    private function capturePayment(string $paymentId, string $accountId): void
    {
        $this->pdo->beginTransaction();
        try {
            $stmt = $this->pdo->prepare('SELECT * FROM payment_records WHERE id = :id FOR UPDATE');
            $stmt->execute(['id' => $paymentId]);
            $payment = $stmt->fetch();
            if (!$payment) {
                $this->pdo->rollBack();
                throw new ApiError(404, 'NOT_FOUND', 'Pago no encontrado');
            }

            $workspace = $this->requireOwnerWorkspace((string)$payment['workspace_id'], $accountId);
            if ($payment['status'] === 'COMPLETED') {
                $this->pdo->commit();
                $this->json(200, [
                    'paymentId' => $payment['id'],
                    'status' => 'COMPLETED',
                    'plan' => $workspace['usage']['plan'] ?? $payment['plan'],
                    'planExpiresAt' => $workspace['usage']['planExpiresAt'] ?? null,
                    'message' => 'Pago ya confirmado',
                ]);
                return;
            }

            if ($payment['status'] === 'CREATED') {
                $plan = Plans::find((string)$payment['plan']);
                $result = $this->gateway->capture(
                    (string)$payment['provider_order_id'],
                    (string)$plan['price'],
                    Plans::CURRENCY
                );
                if (!$result['completed'] || (float)$result['amountDecimal'] !== (float)$plan['price']) {
                    $this->pdo->prepare('UPDATE payment_records SET status = :st WHERE id = :id')
                        ->execute(['st' => 'FAILED', 'id' => $paymentId]);
                    $this->pdo->commit();
                    $this->json(200, [
                        'paymentId' => $paymentId,
                        'status' => 'FAILED',
                        'plan' => $workspace['usage']['plan'] ?? null,
                        'planExpiresAt' => $workspace['usage']['planExpiresAt'] ?? null,
                        'message' => 'El pago no se completó: ' . $result['detail'],
                    ]);
                    return;
                }
                $this->pdo->prepare('UPDATE payment_records SET status = :st WHERE id = :id')
                    ->execute(['st' => 'CAPTURED', 'id' => $paymentId]);
            }

            // Activación idempotente del plan en servicio-espacios
            $activated = $this->internalRequest('POST', $this->espaciosUrl . '/internal/workspaces/' . rawurlencode((string)$payment['workspace_id']) . '/plan', [
                'plan' => $payment['plan'],
                'paymentId' => $payment['id'],
            ]);

            $now = gmdate('Y-m-d\TH:i:s\Z');
            $this->pdo->prepare('UPDATE payment_records SET status = :st, completed_at = :cat WHERE id = :id')
                ->execute(['st' => 'COMPLETED', 'cat' => $now, 'id' => $paymentId]);
            $this->pdo->commit();

            // Notificar al usuario a través de servicio-notificaciones (Go)
            try {
                $this->internalRequest('POST', $this->notificacionesUrl . '/internal/notifications', [
                    'recipientIds' => [$payment['account_id']],
                    'message' => 'Pago confirmado: plan ' . $payment['plan'] . ' activo por 30 días sin anuncios.',
                    'link' => '/billing',
                ]);
            } catch (Throwable) {
            }

            $this->json(200, [
                'paymentId' => $payment['id'],
                'status' => 'COMPLETED',
                'plan' => $activated['plan'] ?? $payment['plan'],
                'planExpiresAt' => $activated['planExpiresAt'] ?? null,
                'message' => 'Pago confirmado. ¡Plan activado sin anuncios!',
            ]);
        } catch (Throwable $e) {
            if ($this->pdo->inTransaction()) {
                $this->pdo->rollBack();
            }
            throw $e;
        }
    }

    private function cancelPayment(string $paymentId, string $accountId): void
    {
        $stmt = $this->pdo->prepare('SELECT * FROM payment_records WHERE id = :id');
        $stmt->execute(['id' => $paymentId]);
        $payment = $stmt->fetch();
        if (!$payment) {
            throw new ApiError(404, 'NOT_FOUND', 'Pago no encontrado');
        }
        $workspace = $this->requireOwnerWorkspace((string)$payment['workspace_id'], $accountId);
        if ($payment['status'] === 'CREATED') {
            $this->pdo->prepare('UPDATE payment_records SET status = :st WHERE id = :id')
                ->execute(['st' => 'CANCELLED', 'id' => $paymentId]);
            $payment['status'] = 'CANCELLED';
        }
        $this->json(200, [
            'paymentId' => $payment['id'],
            'status' => $payment['status'],
            'plan' => $workspace['usage']['plan'] ?? null,
            'planExpiresAt' => $workspace['usage']['planExpiresAt'] ?? null,
            'message' => 'Pago cancelado. No se realizó ningún cobro.',
        ]);
    }

    /** @return array<string, mixed> */
    private function requireOwnerWorkspace(string $workspaceId, string $accountId): array
    {
        return $this->internalRequest(
            'GET',
            $this->espaciosUrl . '/internal/workspaces/' . rawurlencode($workspaceId) . '/owner?accountId=' . rawurlencode($accountId)
        );
    }

    /** @return array<string, mixed> */
    private function internalRequest(string $method, string $url, ?array $payload = null): array
    {
        $ch = curl_init($url);
        $headers = ['X-Internal-Token: ' . $this->internalToken, 'Accept: application/json'];
        $opts = [
            CURLOPT_CUSTOMREQUEST => $method,
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_TIMEOUT => 8,
        ];
        if ($payload !== null) {
            $headers[] = 'Content-Type: application/json';
            $opts[CURLOPT_POSTFIELDS] = json_encode($payload);
        }
        $opts[CURLOPT_HTTPHEADER] = $headers;
        curl_setopt_array($ch, $opts);
        $raw = curl_exec($ch);
        $status = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
        curl_close($ch);

        $decoded = is_string($raw) ? json_decode($raw, true) : null;
        if ($status === 0 || $status >= 500) {
            throw new ApiError(503, 'SERVICE_UNAVAILABLE', 'Servicio interno temporalmente no disponible');
        }
        if ($status >= 400) {
            $msg = is_array($decoded) && !empty($decoded['error']) ? (string)$decoded['error'] : 'Operación rechazada';
            $code = is_array($decoded) && !empty($decoded['code']) ? (string)$decoded['code'] : 'RULE_VIOLATION';
            throw new ApiError($status, $code, $msg);
        }
        return is_array($decoded) ? $decoded : [];
    }

    private function paymentView(array $row): array
    {
        return [
            'id' => $row['id'],
            'plan' => $row['plan'],
            'amountCents' => (int)$row['amount_cents'],
            'currency' => $row['currency'],
            'provider' => $row['provider'],
            'status' => $row['status'],
            'createdAt' => $row['created_at'],
            'completedAt' => $row['completed_at'],
        ];
    }

    private function requireAccount(): string
    {
        $id = trim((string)($_SERVER['HTTP_X_ACCOUNT_ID'] ?? ''));
        if ($id === '') {
            throw new ApiError(401, 'AUTHENTICATION_FAILED', 'Acceso permitido únicamente a través del API Gateway autenticado');
        }
        return $id;
    }

    /** @return array<string, mixed> */
    private function readJson(): array
    {
        $raw = file_get_contents('php://input');
        $data = is_string($raw) ? json_decode($raw, true) : null;
        return is_array($data) ? $data : [];
    }

    private function error(int $status, string $code, string $message): void
    {
        $this->json($status, ['error' => $message, 'code' => $code]);
    }

    private function json(int $status, mixed $payload): void
    {
        http_response_code($status);
        header('Content-Type: application/json; charset=utf-8');
        echo json_encode($payload, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
    }
}

final class ApiError extends RuntimeException
{
    public function __construct(public readonly int $status, public readonly string $codeName, string $message)
    {
        parent::__construct($message);
    }
}
