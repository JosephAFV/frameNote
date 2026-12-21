<?php
declare(strict_types=1);

require_once __DIR__ . '/../src/Plans.php';

$plans = Plans::list();
if (count($plans) !== 3) {
    fwrite(STDERR, "Se esperaban 3 planes\n");
    exit(1);
}
$pro = Plans::find('pro');
if ($pro === null || $pro['priceCents'] !== 999 || $pro['price'] !== '9.99') {
    fwrite(STDERR, "Plan PRO incorrecto\n");
    exit(1);
}
if (Plans::find('inexistente') !== null) {
    fwrite(STDERR, "Plan inválido debía retornar null\n");
    exit(1);
}
if (strlen(Plans::uuidv4()) !== 36) {
    fwrite(STDERR, "UUID inválido\n");
    exit(1);
}
echo "OK: 4 pruebas de dominio PHP en servicio-pagos superadas\n";
