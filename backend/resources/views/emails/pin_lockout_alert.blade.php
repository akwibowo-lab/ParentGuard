<!DOCTYPE html>
<html>
<head>
    <meta charset="utf-8">
    <title>{{ $copy['headline'] ?? 'Peringatan ParentGuard' }}</title>
</head>
<body style="font-family: sans-serif; line-height: 1.5; color: #333; padding: 20px;">
    <div style="max-width: 600px; margin: 0 auto; border: 1px solid #e2e8f0; border-radius: 8px; padding: 24px;">
        <h2 style="color: #dc2626; margin-top: 0;">{{ $copy['headline'] ?? 'Peringatan ParentGuard' }}</h2>
        <p>Halo Orang Tua,</p>
        <p>{{ $copy['intro'] ?? 'Terdapat peringatan baru pada perangkat anak:' }}</p>
        <table style="width: 100%; border-collapse: collapse; margin: 16px 0;">
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0; width: 110px;">Nama HP:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{{ $alert->device?->name ?? 'HP Anak' }}</td>
            </tr>
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0;">Pesan:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{{ $alert->message }}</td>
            </tr>
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0;">Waktu:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{{ ($alert->created_at ?? now())->timezone(config('app.timezone', 'Asia/Jakarta'))->format('d M Y H:i:s') }}</td>
            </tr>
        </table>
        <p>{{ $copy['action_note'] ?? 'Silakan buka dashboard orang tua untuk melihat detailnya:' }}</p>
        <p style="text-align: center; margin: 24px 0;">
            <a href="{{ url('/admin/devices/' . ($alert->device_id ?? '')) }}" style="background-color: #1c1917; color: #fff; padding: 10px 20px; text-decoration: none; border-radius: 6px; font-weight: bold; display: inline-block;">
                Buka Dashboard Orang Tua
            </a>
        </p>
        <p style="font-size: 12px; color: #64748b; margin-top: 32px; border-top: 1px solid #e2e8f0; padding-top: 12px;">
            Notifikasi otomatis dari ParentGuard Protection Service.
        </p>
    </div>
</body>
</html>
