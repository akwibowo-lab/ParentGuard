<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

/**
 * Memblokir token tantangan 2FA sementara (2fa:pending / 2fa:pin_verified)
 * agar tidak bisa mengakses endpoint perangkat sebelum verifikasi selesai.
 */
class EnsureParentFullAccess
{
    public function handle(Request $request, Closure $next): Response
    {
        $user = $request->user();
        if (! $user) {
            return response()->json(['message' => 'Unauthenticated.'], 401);
        }

        $token = $user->currentAccessToken();
        if (
            $token
            && ! $token->can('parent:full')
            && ($token->can('2fa:pending') || $token->can('2fa:pin_verified'))
        ) {
            return response()->json([
                'message' => 'Verifikasi keamanan (2FA) diperlukan sebelum mengakses data perangkat.',
            ], 403);
        }

        return $next($request);
    }
}
