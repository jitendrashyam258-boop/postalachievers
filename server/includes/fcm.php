<?php
/* Firebase Cloud Messaging (HTTP v1) for the Postal Achievers Android app.
   Turns on automatically once the Firebase service-account key is uploaded to
   storage/fcm/service-account.json (that folder is not reachable from the web). */

function fcm_sa(): ?array {
    static $sa = false;
    if ($sa !== false) return $sa;
    $f = __DIR__ . '/../storage/fcm/service-account.json';
    $j = is_file($f) ? json_decode((string)file_get_contents($f), true) : null;
    $sa = (is_array($j) && !empty($j['client_email']) && !empty($j['private_key']) && !empty($j['project_id'])) ? $j : null;
    return $sa;
}
function fcm_enabled(): bool { return fcm_sa() !== null && function_exists('curl_init') && function_exists('openssl_sign'); }

function fcm_b64u(string $s): string { return rtrim(strtr(base64_encode($s), '+/', '-_'), '='); }

function fcm_access_token(): ?string {
    $sa = fcm_sa(); if (!$sa) return null;
    $exp = (int)(setting_get('fcm_tok_exp') ?? 0);
    $tok = setting_get('fcm_tok');
    if ($tok && $exp > time() + 120) return $tok;
    $now = time();
    $h = fcm_b64u(json_encode(['alg' => 'RS256', 'typ' => 'JWT']));
    $c = fcm_b64u(json_encode(['iss' => $sa['client_email'], 'scope' => 'https://www.googleapis.com/auth/firebase.messaging',
        'aud' => 'https://oauth2.googleapis.com/token', 'iat' => $now, 'exp' => $now + 3600]));
    $sig = '';
    if (!openssl_sign($h . '.' . $c, $sig, $sa['private_key'], 'sha256WithRSAEncryption')) { error_log('fcm: cannot sign JWT'); return null; }
    $jwt = $h . '.' . $c . '.' . fcm_b64u($sig);
    $ch = curl_init('https://oauth2.googleapis.com/token');
    curl_setopt_array($ch, [CURLOPT_POST => true, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 15,
        CURLOPT_POSTFIELDS => http_build_query(['grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer', 'assertion' => $jwt])]);
    $res = json_decode((string)curl_exec($ch), true); curl_close($ch);
    if (empty($res['access_token'])) { error_log('fcm: token error ' . json_encode($res)); return null; }
    setting_set('fcm_tok', $res['access_token']);
    setting_set('fcm_tok_exp', (string)($now + (int)($res['expires_in'] ?? 3600)));
    return $res['access_token'];
}

/** Sends notification $notifId to the app on the phones of $userIds. */
function fcm_send_users(int $notifId, array $userIds): array {
    $out = ['devices' => 0, 'sent' => 0, 'failed' => 0];
    if (!fcm_enabled() || !$userIds) return $out;
    $pdo = db();
    $n = $pdo->prepare('SELECT title, body, url FROM notifications WHERE id = ?'); $n->execute([$notifId]); $note = $n->fetch();
    if (!$note) return $out;
    try { $pdo->query('SELECT fcm_token FROM app_tokens LIMIT 0'); } catch (Throwable $e) { return $out; }
    $tokens = [];
    foreach (array_chunk(array_map('intval', $userIds), 500) as $chunk) {
        $in = implode(',', $chunk);
        foreach ($pdo->query("SELECT id, fcm_token FROM app_tokens WHERE revoked_at IS NULL AND fcm_token IS NOT NULL AND user_id IN ($in)")->fetchAll() as $r) $tokens[(int)$r['id']] = $r['fcm_token'];
    }
    if (!$tokens) return $out;
    $access = fcm_access_token(); if (!$access) return $out;
    $url = 'https://fcm.googleapis.com/v1/projects/' . rawurlencode(fcm_sa()['project_id']) . '/messages:send';
    $out['devices'] = count($tokens);
    foreach (array_chunk($tokens, 25, true) as $batch) {
        $mh = curl_multi_init(); $hs = [];
        foreach ($batch as $tid => $t) {
            $msg = ['message' => ['token' => $t,
                'notification' => ['title' => (string)$note['title'], 'body' => (string)$note['body']],
                'data' => ['notification_id' => (string)$notifId, 'url' => (string)($note['url'] ?? '')],
                'android' => ['priority' => 'HIGH', 'notification' => ['channel_id' => 'pa_updates', 'color' => '#3B2FC9', 'icon' => 'ic_stat_pa']]]];
            $ch = curl_init($url);
            curl_setopt_array($ch, [CURLOPT_POST => true, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 15,
                CURLOPT_HTTPHEADER => ['Authorization: Bearer ' . $access, 'Content-Type: application/json'], CURLOPT_POSTFIELDS => json_encode($msg)]);
            curl_multi_add_handle($mh, $ch); $hs[$tid] = $ch;
        }
        do { $st = curl_multi_exec($mh, $running); if ($running) curl_multi_select($mh, 1.0); } while ($running && $st === CURLM_OK);
        foreach ($hs as $tid => $ch) {
            $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE); $body = (string)curl_multi_getcontent($ch);
            if ($code === 200) $out['sent']++;
            else {
                $out['failed']++;
                if ($code === 404 || ($code === 400 && str_contains($body, 'INVALID_ARGUMENT') && str_contains($body, 'token')) || str_contains($body, 'UNREGISTERED')) {
                    $pdo->prepare('UPDATE app_tokens SET fcm_token = NULL WHERE id = ?')->execute([$tid]);
                }
            }
            curl_multi_remove_handle($mh, $ch); curl_close($ch);
        }
        curl_multi_close($mh);
    }
    return $out;
}
