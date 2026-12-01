<?php

namespace App\Http\Middleware;

use Closure;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\App;
use Illuminate\Support\Facades\Auth;
use Symfony\Component\HttpFoundation\Response;

class SetUserLocale
{
    public function handle(Request $request, Closure $next): Response
    {
        $user = Auth::user();
        if ($user && in_array($user->locale, ['id', 'en'], true)) {
            App::setLocale($user->locale);
        }

        return $next($request);
    }
}
