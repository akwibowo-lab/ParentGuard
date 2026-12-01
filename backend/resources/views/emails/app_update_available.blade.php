<!DOCTYPE html>
<html>
<head>
    <meta charset="utf-8">
    <title>Pembaruan Aplikasi ParentGuard</title>
</head>
<body style="font-family: sans-serif; line-height: 1.5; color: #333; padding: 20px;">
    <div style="max-width: 600px; margin: 0 auto; border: 1px solid #e2e8f0; border-radius: 8px; padding: 24px;">
        <h2 style="color: #1c1917; margin-top: 0;">Pembaruan Aplikasi ParentGuard Tersedia</h2>
        <p>Halo Orang Tua,</p>
        <p>Versi baru aplikasi ParentGuard untuk perangkat anak telah tersedia untuk pembaruan OTA:</p>
        <table style="width: 100%; border-collapse: collapse; margin: 16px 0;">
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0;">Versi:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">v{{ $release->version_name }} (build {{ $release->version_code }})</td>
            </tr>
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0;">Channel:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{{ ucfirst($release->channel) }}</td>
            </tr>
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0;">Ukuran:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{{ number_format(($release->size ?? 0) / 1048576, 2) }} MB</td>
            </tr>
            @if(!empty($release->notes))
            <tr>
                <td style="padding: 8px; font-weight: bold; border-bottom: 1px solid #e2e8f0; vertical-align: top;">Catatan Rilis:</td>
                <td style="padding: 8px; border-bottom: 1px solid #e2e8f0;">{!! nl2br(e($release->notes)) !!}</td>
            </tr>
            @endif
        </table>
        <p>HP anak akan memeriksa dan memasang pembaruan ini secara otomatis (OTA). Anda juga dapat memicu pembaruan langsung melalui halaman Pembaruan Aplikasi di dashboard web:</p>
        <p style="text-align: center; margin: 24px 0;">
            <a href="{{ url('/admin/app-updates') }}" style="background-color: #1c1917; color: #fff; padding: 10px 20px; text-decoration: none; border-radius: 6px; font-weight: bold; display: inline-block;">
                Buka Pembaruan Aplikasi
            </a>
        </p>
        <p style="font-size: 12px; color: #64748b; margin-top: 32px; border-top: 1px solid #e2e8f0; padding-top: 12px;">
            Notifikasi otomatis dari ParentGuard Protection Service.
        </p>
    </div>
</body>
</html>
