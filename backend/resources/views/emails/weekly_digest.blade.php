<!DOCTYPE html>
<html>
<head>
    <meta charset="utf-8">
    <title>Ringkasan Mingguan ParentGuard</title>
</head>
<body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; line-height: 1.5; color: #1e293b; background-color: #f8fafc; padding: 20px; margin: 0;">
    <div style="max-width: 650px; margin: 0 auto; background: #ffffff; border: 1px solid #e2e8f0; border-radius: 12px; padding: 28px; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.05);">
        
        <!-- Header -->
        <div style="border-bottom: 2px solid #3b82f6; padding-bottom: 16px; margin-bottom: 24px;">
            <h2 style="color: #1e40af; margin: 0 0 6px 0; font-size: 22px;">📊 ParentGuard — Ringkasan Mingguan</h2>
            <p style="color: #64748b; margin: 0; font-size: 14px;">
                Periode: <strong>{{ $digest['start_date']->format('d M Y') }}</strong> s/d <strong>{{ $digest['end_date']->format('d M Y') }}</strong>
            </p>
        </div>

        <p style="font-size: 15px; margin-top: 0;">Halo <strong>{{ $digest['user']->name ?? 'Orang Tua' }}</strong>,</p>
        <p style="font-size: 14px; color: #475569; margin-bottom: 24px;">
            Berikut adalah ringkasan berkala aktivitas perangkat anak Anda selama 7 hari terakhir, mencakup durasi penggunaan aplikasi, riwayat keamanan, dan deviasi perimeter.
        </p>

        @foreach($digest['devices'] as $dev)
            <div style="border: 1px solid #cbd5e1; border-radius: 8px; padding: 20px; margin-bottom: 24px; background-color: #ffffff;">
                <div style="display: flex; justify-content: space-between; align-items: center; border-bottom: 1px solid #f1f5f9; padding-bottom: 12px; margin-bottom: 16px;">
                    <h3 style="margin: 0; color: #0f172a; font-size: 17px;">📱 {{ $dev['name'] }}</h3>
                    <span style="font-size: 13px; color: #64748b;">
                        Baterai: <strong>{{ $dev['battery_level'] !== null ? $dev['battery_level'] . '%' : 'N/A' }}</strong>
                        @if($dev['is_charging']) ⚡(Mengisi) @endif
                    </span>
                </div>

                <!-- Screen Time Section -->
                <div style="margin-bottom: 18px;">
                    <div style="font-size: 14px; font-weight: bold; color: #334155; margin-bottom: 8px;">
                        ⏱️ Total Waktu Layar: <span style="color: #2563eb;">{{ $dev['total_screen_time_formatted'] }}</span>
                    </div>

                    @if(!empty($dev['top_apps']))
                        <table style="width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 8px;">
                            <thead>
                                <tr style="background-color: #f1f5f9; text-align: left;">
                                    <th style="padding: 8px 10px; border-radius: 4px 0 0 4px; color: #475569;">Aplikasi</th>
                                    <th style="padding: 8px 10px; text-align: right; border-radius: 0 4px 4px 0; color: #475569;">Durasi</th>
                                </tr>
                            </thead>
                            <tbody>
                                @foreach($dev['top_apps'] as $app)
                                    <tr style="border-bottom: 1px solid #f8fafc;">
                                        <td style="padding: 8px 10px; font-family: monospace; color: #334155;">{{ $app['package'] }}</td>
                                        <td style="padding: 8px 10px; text-align: right; font-weight: 600; color: #0f172a;">{{ $app['formatted'] }}</td>
                                    </tr>
                                @endforeach
                            </tbody>
                        </table>
                    @else
                        <p style="font-size: 13px; color: #94a3b8; font-style: italic; margin: 4px 0;">Belum ada laporan pemakaian aplikasi minggu ini.</p>
                    @endif
                </div>

                <!-- Alert Summary Section -->
                <div style="background-color: #f8fafc; border-radius: 6px; padding: 12px; margin-bottom: 16px;">
                    <div style="font-size: 14px; font-weight: bold; color: #334155; margin-bottom: 8px;">
                        🚨 Ringkasan Keamanan & Alert:
                    </div>
                    <div style="font-size: 13px; color: #475569; display: flex; gap: 12px; flex-wrap: wrap;">
                        <span>Total: <strong>{{ $dev['alert_counts']['total'] }}</strong></span> |
                        <span>PIN Lockout: <strong style="color: #dc2626;">{{ $dev['alert_counts']['pin_lockout'] }}</strong></span> |
                        <span>Deviasi Geofence: <strong style="color: #d97706;">{{ $dev['alert_counts']['geofence_breach'] }}</strong></span> |
                        <span>Baterai Lemah: <strong style="color: #e11d48;">{{ $dev['alert_counts']['low_battery'] }}</strong></span>
                    </div>

                    @if(!empty($dev['recent_alerts']))
                        <div style="margin-top: 10px; border-top: 1px solid #e2e8f0; padding-top: 8px;">
                            <div style="font-size: 12px; font-weight: 600; color: #64748b; margin-bottom: 4px;">Peringatan Terakhir:</div>
                            <ul style="margin: 0; padding-left: 20px; font-size: 12px; color: #475569;">
                                @foreach($dev['recent_alerts'] as $recent)
                                    <li>[{{ $recent['time'] }}] <strong>{{ $recent['type'] }}</strong>: {{ $recent['message'] }}</li>
                                @endforeach
                            </ul>
                        </div>
                    @endif
                </div>

                <!-- Location Status -->
                @if($dev['last_location'])
                    <div style="font-size: 12px; color: #64748b; margin-bottom: 16px;">
                        📍 Lokasi Terakhir: Lat {{ $dev['last_location']['latitude'] }}, Lon {{ $dev['last_location']['longitude'] }} ({{ $dev['last_location']['time'] }})
                    </div>
                @endif

                <!-- Button -->
                <div style="text-align: right;">
                    <a href="{{ url('/admin/devices/' . $dev['id']) }}" style="background-color: #2563eb; color: #ffffff; padding: 8px 16px; text-decoration: none; border-radius: 6px; font-size: 13px; font-weight: bold; display: inline-block;">
                        Lihat Dashboard &rarr;
                    </a>
                </div>
            </div>
        @endforeach

        <!-- Footer -->
        <div style="font-size: 12px; color: #94a3b8; border-top: 1px solid #e2e8f0; padding-top: 16px; margin-top: 32px; text-align: center;">
            <p style="margin: 0 0 4px 0;">ParentGuard — Solusi Kontrol Orang Tua Transparan & Mandiri.</p>
            <p style="margin: 0;">Laporan dikirim otomatis setiap minggu untuk akun terdaftar.</p>
        </div>
    </div>
</body>
</html>

