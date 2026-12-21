<?php
declare(strict_types=1);

/**
 * Reglas de dominio de planes comerciales de FrameNote (PHP 8.3).
 */
final class Plans
{
    public const BILLING_PERIOD_DAYS = 30;
    public const CURRENCY = 'USD';

    /** @return array<string, array<string, mixed>> */
    public static function catalog(): array
    {
        $mib = 1024 * 1024;
        return [
            'FREE' => [
                'id' => 'FREE',
                'name' => 'Free',
                'priceCents' => 0,
                'price' => '0.00',
                'currency' => self::CURRENCY,
                'maxStorageBytes' => 250 * $mib,
                'maxActiveProjects' => 1,
                'maxFileBytes' => 250 * $mib,
                'periodDays' => self::BILLING_PERIOD_DAYS,
            ],
            'PRO' => [
                'id' => 'PRO',
                'name' => 'Pro',
                'priceCents' => 999,
                'price' => '9.99',
                'currency' => self::CURRENCY,
                'maxStorageBytes' => 50 * 1024 * $mib,
                'maxActiveProjects' => 10,
                'maxFileBytes' => 2048 * $mib,
                'periodDays' => self::BILLING_PERIOD_DAYS,
            ],
            'STUDIO' => [
                'id' => 'STUDIO',
                'name' => 'Studio',
                'priceCents' => 2999,
                'price' => '29.99',
                'currency' => self::CURRENCY,
                'maxStorageBytes' => 200 * 1024 * $mib,
                'maxActiveProjects' => 50,
                'maxFileBytes' => 2048 * $mib,
                'periodDays' => self::BILLING_PERIOD_DAYS,
            ],
        ];
    }

    /** @return list<array<string, mixed>> */
    public static function list(): array
    {
        return array_values(self::catalog());
    }

    /** @return array<string, mixed>|null */
    public static function find(?string $code): ?array
    {
        if ($code === null) return null;
        $key = strtoupper(trim($code));
        return self::catalog()[$key] ?? null;
    }

    public static function uuidv4(): string
    {
        $data = random_bytes(16);
        $data[6] = chr((ord($data[6]) & 0x0f) | 0x40);
        $data[8] = chr((ord($data[8]) & 0x3f) | 0x80);
        return vsprintf('%s%s-%s-%s-%s-%s%s%s', str_split(bin2hex($data), 4));
    }
}
