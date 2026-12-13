<?php
/* =====================================================================
   Postal Achievers – native app API (v1)
   Same database and same rules as the website: device lock, termination,
   scheduling (available_at), access checks, grading, cart/coupons/Razorpay.
   Auth: header X-Auth-Token (64 hex) + X-Device-Id (32 hex, fixed per install).
   ===================================================================== */

// ---- no PHP session files / cookies for the API (stateless) ----
final class PaApiNoSession implements SessionHandlerInterface {
    public function open(string $p, string $n): bool { return true; }
    public function close(): bool { return true; }
    public function read(string $id): string|false { return ''; }
    public function write(string $id, string $d): bool { return true; }
    public function destroy(string $id): bool { return true; }
    public function gc(int $m): int|false { return 0; }
}
if (session_status() === PHP_SESSION_NONE) {
    ini_set('session.use_cookies', '0'); ini_set('session.use_only_cookies', '1');
    ini_set('session.use_trans_sid', '0'); ini_set('session.cache_limiter', '');
    session_set_save_handler(new PaApiNoSession(), true);
    session_id('api' . bin2hex(random_bytes(10)));
    session_start();
}

// ---- device identity comes from the app, not from a cookie ----
$API_DID = strtolower((string)($_SERVER['HTTP_X_DEVICE_ID'] ?? ''));
if (!preg_match('/^[a-f0-9]{32}$/', $API_DID)) $API_DID = '';
if ($API_DID !== '') $_COOKIE['pa_did'] = $API_DID; else unset($_COOKIE['pa_did']);
if (stripos((string)($_SERVER['HTTP_USER_AGENT'] ?? ''), 'PostalAchieversApp') === false) {
    $_SERVER['HTTP_USER_AGENT'] = 'PostalAchieversApp/2 (Android) ' . (string)($_SERVER['HTTP_USER_AGENT'] ?? '');
}

require_once __DIR__ . '/../includes/bootstrap.php';

set_exception_handler(function (Throwable $e) {
    error_log('API ' . get_class($e) . ': ' . $e->getMessage() . ' @ ' . basename($e->getFile()) . ':' . $e->getLine());
    if (!headers_sent()) { http_response_code(500); header('Content-Type: application/json; charset=utf-8'); }
    echo json_encode(['ok' => false, 'code' => 'server_error', 'error' => 'Something went wrong. Please try again.']);
    exit;
});

const PA_API_DEVICE_LABEL = 'Postal Achievers App';

/* ------------------------------ helpers ------------------------------ */
function api_out(array $a, int $code = 200): never {
    if (!headers_sent()) {
        http_response_code($code);
        header('Content-Type: application/json; charset=utf-8');
        header('Cache-Control: no-store, private');
        header('X-Content-Type-Options: nosniff');
    }
    if (!isset($a['ok'])) $a = ['ok' => true] + $a;
    echo json_encode($a, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_PRESERVE_ZERO_FRACTION);
    exit;
}
function api_fail(string $code, string $msg, int $http = 400, array $extra = []): never {
    api_out(['ok' => false, 'code' => $code, 'error' => $msg] + $extra, $http);
}
function api_in(): array {
    static $in = null;
    if ($in !== null) return $in;
    $raw = (string)file_get_contents('php://input');
    $j = $raw !== '' ? json_decode($raw, true) : null;
    $in = array_merge($_GET, $_POST, is_array($j) ? $j : []);
    return $in;
}
function api_post(): void { if (($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') api_fail('method', 'Invalid request.', 405); }
function api_abs(?string $p): ?string {
    $p = trim((string)$p);
    if ($p === '') return null;
    if (preg_match('#^https?://#i', $p)) return $p;
    return rtrim(SITE_URL, '/') . '/' . ltrim($p, '/');
}
function api_f($n): float { return round((float)$n, 2); }
function api_open_sql(string $alias): string { return " AND ($alias.available_at IS NULL OR $alias.available_at <= NOW())"; }

function api_schema(): void {
    if (setting_get('api_schema_v') === '2') return;
    $pdo = db();
    $pdo->exec("CREATE TABLE IF NOT EXISTS app_tokens (
        id INT UNSIGNED NOT NULL AUTO_INCREMENT,
        user_id INT UNSIGNED NOT NULL,
        token_hash CHAR(64) NOT NULL,
        device_uid CHAR(32) NOT NULL,
        device_label VARCHAR(80) NULL,
        app_version VARCHAR(20) NULL,
        fcm_token VARCHAR(255) NULL,
        created_at DATETIME NOT NULL,
        last_used_at DATETIME NOT NULL,
        revoked_at DATETIME NULL,
        PRIMARY KEY (id), UNIQUE KEY uq_tok (token_hash), KEY idx_tok_user (user_id, revoked_at), KEY idx_tok_dev (device_uid)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
    setting_set('api_schema_v', '2');
}

/** The logged-in student for this request (token + same device + device lock + not terminated). */
function api_user(): array {
    global $API_DID;
    static $u = null;
    if ($u !== null) return $u;
    if (PHP_SAPI === 'cli' && defined('PA_API_TEST') && isset($GLOBALS['PA_TEST_USER'])) return $u = $GLOBALS['PA_TEST_USER'];
    $tok = strtolower(trim((string)($_SERVER['HTTP_X_AUTH_TOKEN'] ?? '')));
    if ($tok === '' && preg_match('/Bearer\s+([a-f0-9]{64})/i', (string)($_SERVER['HTTP_AUTHORIZATION'] ?? $_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? ''), $m)) $tok = strtolower($m[1]);
    if (!preg_match('/^[a-f0-9]{64}$/', $tok) || $API_DID === '') api_fail('login_required', 'Please login to continue.', 401);
    $st = db()->prepare('SELECT t.id AS tid, t.device_uid, t.last_used_at, u.id, u.name, u.email, u.phone, u.email_verified_at, u.terminated_at, u.termination_reason
        FROM app_tokens t JOIN users u ON u.id = t.user_id WHERE t.token_hash = ? AND t.revoked_at IS NULL');
    $st->execute([hash('sha256', $tok)]);
    $r = $st->fetch();
    if (!$r || !hash_equals((string)$r['device_uid'], $API_DID)) api_fail('session_expired', 'Your session has ended. Please login again.', 401);
    if (!empty($r['terminated_at'])) {
        db()->prepare('UPDATE app_tokens SET revoked_at = NOW() WHERE id = ?')->execute([$r['tid']]);
        api_fail('terminated', 'Your account has been terminated.', 403, ['reason' => (string)$r['termination_reason'], 'contact' => MAIL_REPLY_TO]);
    }
    if (!$r['email_verified_at']) api_fail('session_expired', 'Please login again.', 401);
    if (!device_session_ok((int)$r['id'])) {
        db()->prepare('UPDATE app_tokens SET revoked_at = NOW() WHERE id = ?')->execute([$r['tid']]);
        api_fail('device_removed', 'You were signed out because this device is no longer allowed on your account. Please login again.', 401);
    }
    if (strtotime((string)$r['last_used_at']) < time() - 300) {
        db()->prepare('UPDATE app_tokens SET last_used_at = NOW() WHERE id = ?')->execute([$r['tid']]);
    }
    $u = ['id' => (int)$r['id'], 'name' => (string)$r['name'], 'email' => (string)$r['email'], 'phone' => (string)($r['phone'] ?? ''), 'tid' => (int)$r['tid']];
    return $u;
}
function api_user_public(array $u): array {
    return ['id' => $u['id'], 'name' => $u['name'], 'email' => $u['email'], 'phone' => $u['phone'],
        'initials' => mb_strtoupper(mb_substr(trim($u['name']) ?: 'S', 0, 1) . (preg_match('/\s(\S)/u', trim($u['name']), $mm) ? mb_substr($mm[1], 0, 1) : ''))];
}
function api_youtube_id(string $src): ?string {
    return preg_match('#youtube(?:-nocookie)?\.com/embed/([A-Za-z0-9_-]{11})#', $src, $m) ? $m[1] : null;
}
/** What the app should play for a lecture video. */
function api_video(?string $url, array $u): ?array {
    $url = trim((string)$url);
    if ($url === '') return null;
    $sv = secure_video($url, ['name' => $u['name'], 'email' => $u['email']]);
    if ($sv) {
        if (!empty($sv['error'])) return ['type' => 'error', 'message' => $sv['error']];
        return ['type' => 'embed', 'src' => $sv['src']];
    }
    $v = video_embed($url);
    if (!$v) return null;
    if ($v['type'] === 'iframe') {
        $yt = api_youtube_id($v['src']);
        return $yt ? ['type' => 'youtube', 'id' => $yt] : ['type' => 'embed', 'src' => $v['src']];
    }
    if ($v['type'] === 'video') return ['type' => 'file', 'src' => $v['src']];
    return ['type' => 'link', 'src' => $v['src']];
}
function api_watermark(array $u): string { return trim($u['name'] . ' · ' . $u['email'] . ($u['phone'] !== '' ? ' · ' . $u['phone'] : '')); }

/* ------------------------------ handlers ------------------------------ */
function h_config(): void {
    api_out([
        'site_url' => rtrim(SITE_URL, '/'),
        'support_email' => MAIL_REPLY_TO,
        'forgot_url' => rtrim(SITE_URL, '/') . '/forgot_password.php',
        'terms_url' => rtrim(SITE_URL, '/') . '/terms.php',
        'privacy_url' => rtrim(SITE_URL, '/') . '/privacy.php',
        'about_url' => rtrim(SITE_URL, '/') . '/about.php',
        'delete_account_url' => rtrim(SITE_URL, '/') . '/privacy.php#delete-account',
        'min_version' => (int)(setting_get('app_min_version') ?? 0),
        'payments' => defined('RZP_KEY_ID') && RZP_KEY_ID !== '',
        // same admin switches as the website (Admin → Security → Notes)
        'notes_download' => notes_dl_on() && !protect_nodl(),
        'notes_watermark' => notes_wm_on(),
        'notes_credit' => notes_credit(),
        'notes_logo' => rtrim(SITE_URL, '/') . '/assets/notes-wm.png?v=' . (int)(notes_cfg()['v'] ?? 1),
    ]);
}

function h_login(): void {
    global $API_DID;
    api_post();
    if ($API_DID === '') api_fail('device', 'This device could not be identified. Please reinstall the app.');
    $in = api_in();
    $email = strtolower(trim((string)($in['email'] ?? '')));
    $pass = (string)($in['password'] ?? '');
    if ($email === '' || $pass === '') api_fail('invalid', 'Please enter your email and password.');
    if (rate_hits('login', 15) >= 10) api_fail('rate_limited', 'Too many login attempts. Please wait 15 minutes and try again.', 429);
    $st = db()->prepare('SELECT id, name, email, phone, password_hash, email_verified_at FROM users WHERE email = ?');
    $st->execute([$email]);
    $row = $st->fetch();
    $hash = $row['password_hash'] ?? password_hash('dummy-password', PASSWORD_DEFAULT);
    if (!(password_verify($pass, (string)$hash) && $row)) { rate_add('login'); api_fail('bad_credentials', 'Incorrect email or password.', 401); }
    if (!$row['email_verified_at']) api_fail('unverified', 'Please verify your email first. We sent you a link when you registered.', 403, ['email' => $email]);
    $gate = device_gate((int)$row['id']);
    if ($gate['status'] === 'terminated') api_fail('terminated', 'Your account has been terminated.', 403, ['reason' => (string)($gate['reason'] ?? ''), 'contact' => MAIL_REPLY_TO]);
    if ($gate['status'] !== 'ok') api_fail('device_blocked', (string)($gate['message'] ?? 'Login is not allowed from this device.'), 403);
    $uid = (int)$row['id'];
    $label = mb_substr(trim((string)($in['device_name'] ?? '')), 0, 60) ?: 'Android phone';
    db()->prepare('UPDATE user_devices SET browser = ? WHERE user_id = ? AND device_uid = ?')->execute([mb_substr('App · ' . $label, 0, 30), $uid, $API_DID]);
    db()->prepare('UPDATE app_tokens SET revoked_at = NOW() WHERE user_id = ? AND device_uid = ? AND revoked_at IS NULL')->execute([$uid, $API_DID]);
    $token = bin2hex(random_bytes(32));
    db()->prepare('INSERT INTO app_tokens (user_id, token_hash, device_uid, device_label, app_version, created_at, last_used_at) VALUES (?,?,?,?,?,NOW(),NOW())')
        ->execute([$uid, hash('sha256', $token), $API_DID, $label, mb_substr((string)($in['app_version'] ?? ''), 0, 20)]);
    db()->prepare('UPDATE users SET last_login_at = NOW() WHERE id = ?')->execute([$uid]);
    sec_log($uid, 'app_login', 'App login · ' . $label);
    api_out(['token' => $token, 'user' => api_user_public(['id' => $uid, 'name' => (string)$row['name'], 'email' => (string)$row['email'], 'phone' => (string)($row['phone'] ?? '')])]);
}

function h_register(): void {
    api_post();
    $in = api_in();
    $name = trim((string)($in['name'] ?? ''));
    $email = strtolower(trim((string)($in['email'] ?? '')));
    $phone = preg_replace('/\D/', '', (string)($in['phone'] ?? ''));
    $pass = (string)($in['password'] ?? '');
    $errors = [];
    if (rate_hits('register', 60) >= 8) api_fail('rate_limited', 'Too many attempts. Please try again after some time.', 429);
    if (mb_strlen($name) < 2 || mb_strlen($name) > 100) $errors[] = 'Please enter your full name.';
    if (!filter_var($email, FILTER_VALIDATE_EMAIL) || strlen($email) > 150) $errors[] = 'Please enter a valid email address.';
    if ($phone !== '' && !preg_match('/^\d{10,15}$/', $phone)) $errors[] = 'Phone number must be 10 to 15 digits.';
    if (strlen($pass) < 8) $errors[] = 'Password must be at least 8 characters.';
    if ($errors) api_fail('invalid', implode("\n", $errors));
    rate_add('register');
    $st = db()->prepare('SELECT id, email_verified_at FROM users WHERE email = ?');
    $st->execute([$email]);
    $ex = $st->fetch();
    if ($ex && $ex['email_verified_at']) api_fail('exists', 'This email is already registered. Please login.');
    if ($ex) {
        db()->prepare('UPDATE users SET name = ?, phone = ?, password_hash = ? WHERE id = ?')->execute([$name, $phone ?: null, password_hash($pass, PASSWORD_DEFAULT), $ex['id']]);
        $uid = (int)$ex['id'];
    } else {
        db()->prepare('INSERT INTO users (name, email, phone, password_hash) VALUES (?,?,?,?)')->execute([$name, $email, $phone ?: null, password_hash($pass, PASSWORD_DEFAULT)]);
        $uid = (int)db()->lastInsertId();
    }
    $sent = send_verification_email($uid);
    api_out(['message' => $sent
        ? 'Account created! We sent a verification link to ' . $email . '. Open it, then login here.'
        : 'Account created, but the verification email could not be sent right now. Please try "Resend email" in a few minutes.', 'email' => $email]);
}

function h_resend(): void {
    api_post();
    $email = strtolower(trim((string)(api_in()['email'] ?? '')));
    if (rate_hits('resend', 30) >= 5) api_fail('rate_limited', 'Please wait a few minutes before trying again.', 429);
    rate_add('resend');
    $st = db()->prepare('SELECT id, email_verified_at FROM users WHERE email = ?');
    $st->execute([$email]);
    $r = $st->fetch();
    if ($r && !$r['email_verified_at']) send_verification_email((int)$r['id']);
    api_out(['message' => 'If this email is registered and not verified yet, a new verification link has been sent.']);
}

function h_logout(): void {
    api_post();
    $u = api_user();
    db()->prepare('UPDATE app_tokens SET revoked_at = NOW() WHERE id = ?')->execute([$u['tid']]);
    try { device_revoke_current($u['id']); } catch (Throwable $e) {}
    api_out(['message' => 'Logged out.']);
}

function h_push_token(): void {
    api_post();
    $u = api_user();
    $t = trim((string)(api_in()['token'] ?? ''));
    if ($t === '' || strlen($t) > 255) api_fail('invalid', 'Invalid token.');
    db()->prepare('UPDATE app_tokens SET fcm_token = NULL WHERE fcm_token = ? AND id <> ?')->execute([$t, $u['tid']]);
    db()->prepare('UPDATE app_tokens SET fcm_token = ? WHERE id = ?')->execute([$t, $u['tid']]);
    api_out([]);
}

function api_batch_cards(int $uid): array {
    $out = [];
    foreach (user_batches($uid) as $b) {
        $p = $b['batch_id'] ? batch_progress($uid, (int)$b['batch_id']) : null;
        $left = ($b['end_date'] && strtotime($b['end_date']) >= strtotime('today')) ? (int)ceil((strtotime($b['end_date']) - time()) / 86400) : null;
        $out[] = [
            'batch_id' => $b['batch_id'] ? (int)$b['batch_id'] : null,
            'course_id' => (int)$b['course_id'], 'course_title' => (string)$b['course_title'],
            'category' => (string)($b['category'] ?: 'Course'), 'thumbnail' => api_abs($b['thumbnail']),
            'batch_name' => (string)($b['batch_name'] ?? ''), 'status' => (string)($b['batch_status'] ?: 'running'),
            'start_date' => $b['start_date'], 'days_left' => $left, 'progress' => $p,
            'expires_at' => $b['expires_at'] ?? null,
            'access_days_left' => function_exists('expiry_days_left') ? expiry_days_left($b['expires_at'] ?? null) : null,
            'access_label' => function_exists('expiry_label') ? expiry_label($b['expires_at'] ?? null) : '',
        ];
    }
    return $out;
}

function h_dashboard(): void {
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $batches = api_batch_cards($uid);
    $bids = array_values(array_filter(array_map(fn($b) => $b['batch_id'], $batches)));
    // next lecture to watch
    $next = null;
    foreach ($bids as $bid) {
        $q = $pdo->prepare('SELECT l.id, l.title, l.duration_min, s.title AS subject FROM lectures l JOIN subjects s ON s.id = l.subject_id
            LEFT JOIN lecture_progress lp ON lp.lecture_id = l.id AND lp.user_id = ?
            WHERE l.batch_id = ? AND l.is_published = 1' . api_open_sql('l') . ' AND lp.lecture_id IS NULL
            ORDER BY s.sort_order, s.id, l.sort_order, l.id LIMIT 1');
        $q->execute([$uid, $bid]);
        if ($r = $q->fetch()) { $next = ['id' => (int)$r['id'], 'title' => $r['title'], 'subject' => $r['subject'], 'duration_min' => $r['duration_min'] ? (int)$r['duration_min'] : null, 'batch_id' => $bid]; break; }
    }
    // streak + this week
    $st = $pdo->prepare('SELECT d FROM (SELECT DATE(completed_at) AS d FROM lecture_progress WHERE user_id = ? UNION SELECT DATE(submitted_at) FROM test_attempts WHERE user_id = ? AND submitted_at IS NOT NULL) x');
    $st->execute([$uid, $uid]);
    $days = array_flip($st->fetchAll(PDO::FETCH_COLUMN));
    $streak = 0; $d = date('Y-m-d'); if (!isset($days[$d])) $d = date('Y-m-d', strtotime('-1 day'));
    while (isset($days[$d])) { $streak++; $d = date('Y-m-d', strtotime($d . ' -1 day')); }
    $week = [];
    for ($i = 6; $i >= 0; $i--) $week[date('Y-m-d', strtotime("-$i day"))] = 0;
    $q = $pdo->prepare('SELECT DATE(completed_at) d, COUNT(*) c FROM lecture_progress WHERE user_id = ? AND completed_at >= (CURDATE() - INTERVAL 6 DAY) GROUP BY DATE(completed_at)');
    $q->execute([$uid]); foreach ($q->fetchAll() as $r) if (isset($week[$r['d']])) $week[$r['d']] += (int)$r['c'];
    $q = $pdo->prepare('SELECT DATE(submitted_at) d, COUNT(*) c FROM test_attempts WHERE user_id = ? AND submitted_at >= (CURDATE() - INTERVAL 6 DAY) GROUP BY DATE(submitted_at)');
    $q->execute([$uid]); foreach ($q->fetchAll() as $r) if (isset($week[$r['d']])) $week[$r['d']] += (int)$r['c'];
    $weekOut = []; foreach ($week as $dd => $c) $weekOut[] = ['day' => date('D', strtotime($dd)), 'date' => $dd, 'count' => $c];
    // totals
    $tl = 0; $dl = 0; $tt = 0; $dt = 0; $avgs = [];
    foreach ($batches as $b) if ($b['progress']) { $tl += $b['progress']['lectures']; $dl += $b['progress']['lectures_done']; $tt += $b['progress']['tests']; $dt += $b['progress']['tests_done']; if ($b['progress']['tests_done']) $avgs[] = (float)$b['progress']['avg_score']; }
    // pending tests
    $pending = [];
    if ($bids) {
        $in = implode(',', array_map('intval', $bids));
        $pending = $pdo->query("SELECT t.id, t.title, t.duration_min, (SELECT COUNT(*) FROM questions q WHERE q.test_id = t.id) AS qn
            FROM tests t LEFT JOIN lectures l ON l.id = t.lecture_id
            WHERE t.batch_id IN ($in) AND t.is_published = 1" . api_open_sql('t') . " AND (t.lecture_id IS NULL OR (l.is_published = 1 AND (l.available_at IS NULL OR l.available_at <= NOW())))
            AND (SELECT COUNT(*) FROM questions q2 WHERE q2.test_id = t.id) > 0
            AND NOT EXISTS (SELECT 1 FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = $uid AND a.submitted_at IS NOT NULL)
            ORDER BY t.id DESC LIMIT 5")->fetchAll();
        $pending = array_map(fn($t) => ['id' => (int)$t['id'], 'title' => $t['title'], 'duration_min' => (int)$t['duration_min'], 'questions' => (int)$t['qn']], $pending);
    }
    $q = $pdo->prepare('SELECT a.id, a.score, a.total_marks, a.submitted_at, t.title FROM test_attempts a JOIN tests t ON t.id = a.test_id WHERE a.user_id = ? AND a.submitted_at IS NOT NULL ORDER BY a.id DESC LIMIT 3');
    $q->execute([$uid]);
    $recent = array_map(fn($r) => ['attempt_id' => (int)$r['id'], 'title' => $r['title'], 'score' => api_f($r['score']), 'total' => api_f($r['total_marks']),
        'pct' => $r['total_marks'] > 0 ? (int)round(max(0, (float)$r['score']) / (float)$r['total_marks'] * 100) : 0, 'submitted_at' => $r['submitted_at']], $q->fetchAll());
    api_out([
        'user' => api_user_public($u), 'unread' => unread_count($uid), 'banners' => api_banners(),
        'batches' => $batches, 'next_lecture' => $next, 'streak' => $streak, 'week' => $weekOut,
        'stats' => ['lectures' => $tl, 'lectures_done' => $dl, 'tests' => $tt, 'tests_done' => $dt, 'avg_score' => $avgs ? (int)round(array_sum($avgs) / count($avgs)) : 0],
        'pending_tests' => $pending, 'recent_results' => $recent,
        'expired' => array_map(fn($x) => ['course_id' => (int)$x['course_id'], 'course_title' => (string)$x['course_title'], 'thumbnail' => api_abs($x['thumbnail']),
            'category' => (string)($x['category'] ?: 'Course'), 'expired_at' => $x['expires_at'], 'label' => expiry_label($x['expires_at']), 'can_renew' => (bool)$x['is_active']],
            function_exists('user_expired_courses') ? user_expired_courses($uid) : []),
    ]);
}

function api_banners(): array {
    try {
        $rows = db()->query('SELECT id, title, subtitle, cta_text, link_url, image, bg_from, bg_to FROM banners WHERE is_active = 1
            AND (starts_at IS NULL OR starts_at <= NOW()) AND (ends_at IS NULL OR ends_at >= NOW()) ORDER BY sort_order, id LIMIT 6')->fetchAll();
    } catch (Throwable $e) { return []; }
    return array_map(fn($b) => ['id' => (int)$b['id'], 'title' => (string)$b['title'], 'subtitle' => (string)($b['subtitle'] ?? ''), 'cta' => (string)($b['cta_text'] ?? ''),
        'link' => api_abs($b['link_url']), 'image' => api_abs($b['image']), 'bg_from' => (string)($b['bg_from'] ?? ''), 'bg_to' => (string)($b['bg_to'] ?? '')], $rows);
}

function h_batch(): void {
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $bid = (int)(api_in()['id'] ?? 0);
    $batch = batch_access($uid, $bid);
    if (!$batch) api_fail('not_found', 'This batch is not available for your account.', 404);
    $subs = $pdo->prepare('SELECT id, title FROM subjects WHERE batch_id = ? ORDER BY sort_order, id'); $subs->execute([$bid]);
    $lq = $pdo->prepare('SELECT l.id, l.subject_id, l.title, l.duration_min, l.video_url, l.notes_file,
        (SELECT COUNT(*) FROM tests t WHERE t.lecture_id = l.id AND t.is_published = 1' . api_open_sql('t') . ') AS tests,
        (SELECT 1 FROM lecture_progress lp WHERE lp.lecture_id = l.id AND lp.user_id = ?) AS done
        FROM lectures l WHERE l.batch_id = ? AND l.is_published = 1' . api_open_sql('l') . ' ORDER BY l.sort_order, l.id');
    $lq->execute([$uid, $bid]);
    $by = [];
    foreach ($lq->fetchAll() as $l) $by[(int)$l['subject_id']][] = ['id' => (int)$l['id'], 'title' => $l['title'], 'duration_min' => $l['duration_min'] ? (int)$l['duration_min'] : null,
        'has_video' => trim((string)$l['video_url']) !== '', 'has_notes' => (string)$l['notes_file'] !== '', 'tests' => (int)$l['tests'], 'done' => (bool)$l['done']];
    $subjects = [];
    foreach ($subs->fetchAll() as $s) {
        $ls = $by[(int)$s['id']] ?? [];
        $subjects[] = ['id' => (int)$s['id'], 'title' => $s['title'], 'lectures' => $ls, 'done' => count(array_filter($ls, fn($x) => $x['done']))];
    }
    $tq = $pdo->prepare('SELECT t.id, t.title, t.duration_min, (SELECT COUNT(*) FROM questions q WHERE q.test_id = t.id) AS qn,
        (SELECT MAX(IF(a.total_marks > 0, a.score / a.total_marks * 100, 0)) FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = ? AND a.submitted_at IS NOT NULL) AS best
        FROM tests t WHERE t.batch_id = ? AND t.lecture_id IS NULL AND t.is_published = 1' . api_open_sql('t') . ' ORDER BY t.id');
    $tq->execute([$uid, $bid]);
    $full = array_map(fn($t) => ['id' => (int)$t['id'], 'title' => $t['title'], 'duration_min' => (int)$t['duration_min'], 'questions' => (int)$t['qn'], 'best' => $t['best'] !== null ? (int)round(max(0, (float)$t['best'])) : null], $tq->fetchAll());
    $c = $pdo->prepare('SELECT thumbnail, category FROM courses WHERE id = ?'); $c->execute([$batch['course_id']]); $cr = $c->fetch() ?: [];
    api_out(['batch' => ['id' => $bid, 'name' => $batch['name'], 'course_title' => $batch['course_title'], 'thumbnail' => api_abs($cr['thumbnail'] ?? null),
        'category' => (string)($cr['category'] ?? ''), 'status' => (string)$batch['status']], 'progress' => batch_progress($uid, $bid), 'subjects' => $subjects, 'full_tests' => $full]);
}

function h_lecture(): void {
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $lid = (int)(api_in()['id'] ?? 0);
    $lec = lecture_access($uid, $lid);
    if (!$lec) api_fail('not_found', 'This lecture is not available for your account.', 404);
    $done = $pdo->prepare('SELECT 1 FROM lecture_progress WHERE user_id = ? AND lecture_id = ?'); $done->execute([$uid, $lid]);
    $ord = $pdo->prepare('SELECT l.id FROM lectures l JOIN subjects s ON s.id = l.subject_id WHERE l.batch_id = ? AND l.is_published = 1' . api_open_sql('l') . ' ORDER BY s.sort_order, s.id, l.sort_order, l.id');
    $ord->execute([(int)$lec['batch_id']]); $ids = array_map('intval', $ord->fetchAll(PDO::FETCH_COLUMN));
    $pos = array_search($lid, $ids, true);
    $tq = $pdo->prepare('SELECT t.id, t.title, t.duration_min, (SELECT COUNT(*) FROM questions q WHERE q.test_id = t.id) AS qn,
        (SELECT COALESCE(SUM(q.marks),0) FROM questions q WHERE q.test_id = t.id) AS tm,
        (SELECT COUNT(*) FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = ? AND a.submitted_at IS NOT NULL) AS tries,
        (SELECT MAX(IF(a.total_marks > 0, a.score / a.total_marks * 100, 0)) FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = ? AND a.submitted_at IS NOT NULL) AS best
        FROM tests t WHERE t.lecture_id = ? AND t.is_published = 1' . api_open_sql('t') . ' ORDER BY t.id');
    $tq->execute([$uid, $uid, $lid]);
    $tests = array_map(fn($t) => ['id' => (int)$t['id'], 'title' => $t['title'], 'duration_min' => (int)$t['duration_min'], 'questions' => (int)$t['qn'], 'total_marks' => api_f($t['tm']),
        'tries' => (int)$t['tries'], 'best' => $t['best'] !== null ? (int)round(max(0, (float)$t['best'])) : null], $tq->fetchAll());
    api_out(['lecture' => [
        'id' => $lid, 'title' => $lec['title'], 'subject' => (string)($lec['subject_title'] ?? ''), 'batch_id' => (int)$lec['batch_id'],
        'description' => (string)($lec['description'] ?? ''), 'duration_min' => $lec['duration_min'] ? (int)$lec['duration_min'] : null,
        'done' => (bool)$done->fetchColumn(), 'video' => api_video($lec['video_url'], $u),
        'notes' => (string)$lec['notes_file'] !== '' ? ['title' => (string)($lec['notes_title'] ?: $lec['title'])] : null,
        'prev_id' => ($pos !== false && $pos > 0) ? $ids[$pos - 1] : null,
        'next_id' => ($pos !== false && $pos < count($ids) - 1) ? $ids[$pos + 1] : null,
        'position' => $pos !== false ? $pos + 1 : null, 'count' => count($ids),
    ], 'tests' => $tests, 'watermark' => api_watermark($u)]);
}

function h_progress(): void {
    api_post();
    $u = api_user(); $in = api_in();
    $lid = (int)($in['lecture_id'] ?? 0);
    $lec = lecture_access($u['id'], $lid);
    if (!$lec) api_fail('not_found', 'Not allowed.', 403);
    if (!empty($in['done'])) db()->prepare('INSERT IGNORE INTO lecture_progress (user_id, lecture_id, completed_at) VALUES (?,?,NOW())')->execute([$u['id'], $lid]);
    else db()->prepare('DELETE FROM lecture_progress WHERE user_id = ? AND lecture_id = ?')->execute([$u['id'], $lid]);
    api_out(['done' => !empty($in['done']), 'progress' => batch_progress($u['id'], (int)$lec['batch_id'])]);
}

/** Streams the PDF of a lecture's notes to the app (never cached, only for enrolled students). */
function h_notes_pdf(): void {
    $u = api_user();
    $lec = lecture_access($u['id'], (int)(api_in()['id'] ?? 0));
    if (!$lec || !$lec['notes_file']) api_fail('not_found', 'Notes not found.', 404);
    $file = __DIR__ . '/../storage/notes/' . basename((string)$lec['notes_file']);
    if (!is_file($file)) api_fail('not_found', 'The notes file is missing. Please tell the Postal Achievers team.', 404);
    header('Content-Type: application/pdf');
    header('Content-Length: ' . filesize($file));
    header('Cache-Control: no-store, private');
    header('X-Content-Type-Options: nosniff');
    header('X-PA-Watermark: ' . rawurlencode(api_watermark($u)));
    readfile($file);
    exit;
}

function h_notes(): void {
    $u = api_user();
    $st = db()->prepare("SELECT l.id, l.title, l.notes_title, l.duration_min, s.title AS subject, b.id AS bid, b.name AS batch, c.title AS course
        FROM enrollments e JOIN batches b ON b.id = e.batch_id JOIN courses c ON c.id = b.course_id
        JOIN lectures l ON l.batch_id = b.id AND l.is_published = 1" . api_open_sql('l') . " AND l.notes_file IS NOT NULL AND l.notes_file <> ''
        JOIN subjects s ON s.id = l.subject_id WHERE e.user_id = ? AND (e.expires_at IS NULL OR e.expires_at > NOW()) ORDER BY b.id, s.sort_order, s.id, l.sort_order, l.id");
    $st->execute([$u['id']]);
    $groups = [];
    foreach ($st->fetchAll() as $r) {
        $k = (int)$r['bid'];
        if (!isset($groups[$k])) $groups[$k] = ['batch_id' => $k, 'batch' => $r['batch'], 'course' => $r['course'], 'items' => []];
        $groups[$k]['items'][] = ['lecture_id' => (int)$r['id'], 'title' => (string)($r['notes_title'] ?: $r['title']), 'lecture' => $r['title'], 'subject' => $r['subject']];
    }
    api_out(['groups' => array_values($groups)]);
}

function h_tests(): void {
    $u = api_user(); $uid = $u['id'];
    $mine = array_values(array_filter(user_batches($uid), fn($b) => !empty($b['batch_id'])));
    if (!$mine) api_out(['batches' => [], 'batch_id' => null, 'lecture_wise' => [], 'full' => [], 'total' => 0, 'taken' => 0]);
    $bid = (int)(api_in()['batch'] ?? 0);
    $cur = null; foreach ($mine as $b) if ((int)$b['batch_id'] === $bid) $cur = $b;
    if (!$cur) { $cur = $mine[0]; $bid = (int)$cur['batch_id']; }
    $q = db()->prepare('SELECT t.id, t.title, t.duration_min, t.lecture_id, l.title AS lecture_title, s.title AS subject_title,
        (SELECT COUNT(*) FROM questions x WHERE x.test_id = t.id) AS qn,
        (SELECT COALESCE(SUM(x.marks),0) FROM questions x WHERE x.test_id = t.id) AS tm,
        (SELECT COUNT(*) FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = ? AND a.submitted_at IS NOT NULL) AS tries,
        (SELECT MAX(IF(a.total_marks > 0, a.score / a.total_marks * 100, 0)) FROM test_attempts a WHERE a.test_id = t.id AND a.user_id = ? AND a.submitted_at IS NOT NULL) AS best
        FROM tests t LEFT JOIN lectures l ON l.id = t.lecture_id LEFT JOIN subjects s ON s.id = l.subject_id
        WHERE t.batch_id = ? AND t.is_published = 1' . api_open_sql('t') . ' AND (t.lecture_id IS NULL OR (l.is_published = 1 AND (l.available_at IS NULL OR l.available_at <= NOW())))
        ORDER BY s.sort_order, s.id, l.sort_order, l.id, t.id');
    $q->execute([$uid, $uid, $bid]);
    $bySubj = []; $full = []; $total = 0; $taken = 0;
    foreach ($q->fetchAll() as $t) {
        $row = ['id' => (int)$t['id'], 'title' => $t['title'], 'lecture' => $t['lecture_title'], 'duration_min' => (int)$t['duration_min'], 'questions' => (int)$t['qn'],
            'total_marks' => api_f($t['tm']), 'tries' => (int)$t['tries'], 'best' => $t['best'] !== null ? (int)round(max(0, (float)$t['best'])) : null];
        $total++; if ($row['tries']) $taken++;
        if ($t['lecture_id']) $bySubj[(string)$t['subject_title']][] = $row; else $full[] = $row;
    }
    $lw = []; foreach ($bySubj as $sj => $list) $lw[] = ['subject' => $sj, 'tests' => $list];
    api_out(['batches' => array_map(fn($b) => ['batch_id' => (int)$b['batch_id'], 'name' => $b['batch_name'] . ' — ' . $b['course_title']], $mine),
        'batch_id' => $bid, 'lecture_wise' => $lw, 'full' => $full, 'total' => $total, 'taken' => $taken]);
}

function h_test(): void {
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $tid = (int)(api_in()['id'] ?? 0);
    $test = test_access($uid, $tid);
    if (!$test) api_fail('not_found', 'This test is not available for your account.', 404);
    $s = $pdo->prepare('SELECT COUNT(*) qn, COALESCE(SUM(marks),0) tm, COALESCE(MAX(negative),0) neg FROM questions WHERE test_id = ?'); $s->execute([$tid]); $info = $s->fetch();
    $h = $pdo->prepare('SELECT id, score, total_marks, submitted_at FROM test_attempts WHERE test_id = ? AND user_id = ? AND submitted_at IS NOT NULL ORDER BY id DESC LIMIT 5');
    $h->execute([$tid, $uid]);
    $o = $pdo->prepare('SELECT id, started_at FROM test_attempts WHERE test_id = ? AND user_id = ? AND submitted_at IS NULL ORDER BY id DESC LIMIT 1');
    $o->execute([$tid, $uid]); $open = $o->fetch();
    $resumable = $open && time() - strtotime($open['started_at']) < (int)$test['duration_min'] * 60;
    api_out(['test' => ['id' => $tid, 'title' => $test['title'], 'duration_min' => (int)$test['duration_min'], 'questions' => (int)$info['qn'],
        'total_marks' => api_f($info['tm']), 'negative' => (float)$info['neg'] > 0, 'lecture_id' => $test['lecture_id'] ? (int)$test['lecture_id'] : null, 'resumable' => (bool)$resumable],
        'history' => array_map(fn($r) => ['attempt_id' => (int)$r['id'], 'score' => api_f($r['score']), 'total' => api_f($r['total_marks']),
            'pct' => $r['total_marks'] > 0 ? (int)round(max(0, (float)$r['score']) / (float)$r['total_marks'] * 100) : 0, 'submitted_at' => $r['submitted_at']], $h->fetchAll())]);
}

function api_attempt_payload(array $a): array {
    $remaining = (int)$a['duration_min'] * 60 - (time() - strtotime($a['started_at']));
    $qs = db()->prepare('SELECT id, question, opt_a, opt_b, opt_c, opt_d, marks, negative FROM questions WHERE test_id = ? ORDER BY sort_order, id');
    $qs->execute([$a['test_id']]);
    $questions = array_map(function ($q) {
        $opts = [];
        foreach (['A' => 'opt_a', 'B' => 'opt_b', 'C' => 'opt_c', 'D' => 'opt_d'] as $k => $c) if ($q[$c] !== null && $q[$c] !== '') $opts[] = ['key' => $k, 'text' => $q[$c]];
        return ['id' => (int)$q['id'], 'text' => $q['question'], 'options' => $opts, 'marks' => (float)$q['marks'], 'negative' => (float)$q['negative']];
    }, $qs->fetchAll());
    return ['attempt' => ['id' => (int)$a['id'], 'test_id' => (int)$a['test_id'], 'title' => $a['title'], 'remaining_sec' => max(5, $remaining)], 'questions' => $questions];
}

function h_test_start(): void {
    api_post();
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $tid = (int)(api_in()['id'] ?? 0);
    $test = test_access($uid, $tid);
    if (!$test) api_fail('not_found', 'This test is not available for your account.', 404);
    $c = $pdo->prepare('SELECT COUNT(*) FROM questions WHERE test_id = ?'); $c->execute([$tid]);
    if (!(int)$c->fetchColumn()) api_fail('no_questions', 'Questions are not added to this test yet.');
    $o = $pdo->prepare('SELECT id, started_at FROM test_attempts WHERE test_id = ? AND user_id = ? AND submitted_at IS NULL ORDER BY id DESC LIMIT 1');
    $o->execute([$tid, $uid]); $open = $o->fetch();
    if ($open && time() - strtotime($open['started_at']) < (int)$test['duration_min'] * 60) $aid = (int)$open['id'];
    else {
        if ($open) grade_attempt((int)$open['id'], []);
        $pdo->prepare('INSERT INTO test_attempts (test_id, user_id, started_at) VALUES (?,?,NOW())')->execute([$tid, $uid]);
        $aid = (int)$pdo->lastInsertId();
    }
    $st = $pdo->prepare('SELECT a.*, t.title, t.duration_min FROM test_attempts a JOIN tests t ON t.id = a.test_id WHERE a.id = ?'); $st->execute([$aid]);
    api_out(api_attempt_payload($st->fetch()));
}

function h_test_submit(): void {
    api_post();
    $u = api_user(); $in = api_in();
    $aid = (int)($in['attempt'] ?? 0);
    $st = db()->prepare('SELECT a.*, t.duration_min FROM test_attempts a JOIN tests t ON t.id = a.test_id WHERE a.id = ? AND a.user_id = ?');
    $st->execute([$aid, $u['id']]);
    $a = $st->fetch();
    if (!$a) api_fail('not_found', 'Attempt not found.', 404);
    if (!$a['submitted_at']) {
        $elapsed = time() - strtotime($a['started_at']);
        $raw = is_array($in['answers'] ?? null) ? $in['answers'] : [];
        $answers = [];
        foreach ($raw as $qid => $k) { $k = strtoupper((string)$k); if (in_array($k, ['A', 'B', 'C', 'D'], true)) $answers[(string)(int)$qid] = $k; }
        if ($elapsed > (int)$a['duration_min'] * 60 + 120) $answers = []; // same 2-minute grace as the website
        grade_attempt($aid, $answers);
    }
    api_out(['attempt_id' => $aid]);
}

function h_result(): void {
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $st = $pdo->prepare('SELECT a.*, t.title, t.batch_id, t.lecture_id FROM test_attempts a JOIN tests t ON t.id = a.test_id WHERE a.id = ? AND a.user_id = ?');
    $st->execute([(int)(api_in()['attempt'] ?? 0), $uid]);
    $a = $st->fetch();
    if (!$a) api_fail('not_found', 'Result not found.', 404);
    if (!$a['submitted_at']) api_fail('not_submitted', 'This test is not submitted yet.', 409);
    $rows = $pdo->prepare('SELECT q.*, w.chosen, w.is_correct, w.marks_awarded FROM questions q LEFT JOIN attempt_answers w ON w.question_id = q.id AND w.attempt_id = ? WHERE q.test_id = ? ORDER BY q.sort_order, q.id');
    $rows->execute([$a['id'], $a['test_id']]);
    $r = $pdo->prepare('SELECT COUNT(*) FROM (SELECT user_id, MAX(score) s FROM test_attempts WHERE test_id = ? AND submitted_at IS NOT NULL GROUP BY user_id) x WHERE s > ?');
    $r->execute([$a['test_id'], $a['score']]); $rank = (int)$r->fetchColumn() + 1;
    $n = $pdo->prepare('SELECT COUNT(DISTINCT user_id) FROM test_attempts WHERE test_id = ? AND submitted_at IS NOT NULL'); $n->execute([$a['test_id']]);
    $pct = $a['total_marks'] > 0 ? (int)round(max(0, (float)$a['score']) / (float)$a['total_marks'] * 100) : 0;
    $review = array_map(function ($q) {
        $opts = [];
        foreach (['A' => 'opt_a', 'B' => 'opt_b', 'C' => 'opt_c', 'D' => 'opt_d'] as $k => $c) if ($q[$c] !== null && $q[$c] !== '') $opts[] = ['key' => $k, 'text' => $q[$c]];
        return ['id' => (int)$q['id'], 'text' => $q['question'], 'options' => $opts, 'correct' => (string)$q['correct'], 'chosen' => $q['chosen'] !== null ? (string)$q['chosen'] : null,
            'is_correct' => (bool)$q['is_correct'], 'marks_awarded' => api_f($q['marks_awarded'] ?? 0), 'explanation' => (string)($q['explanation'] ?? '')];
    }, $rows->fetchAll());
    api_out(['result' => ['attempt_id' => (int)$a['id'], 'test_id' => (int)$a['test_id'], 'title' => $a['title'], 'score' => api_f($a['score']), 'total' => api_f($a['total_marks']), 'pct' => $pct,
        'correct' => (int)$a['correct'], 'wrong' => (int)$a['wrong'], 'skipped' => (int)$a['skipped'], 'rank' => $rank, 'players' => (int)$n->fetchColumn(),
        'submitted_at' => $a['submitted_at'], 'lecture_id' => $a['lecture_id'] ? (int)$a['lecture_id'] : null, 'batch_id' => (int)$a['batch_id']], 'review' => $review]);
}

function h_results(): void {
    $u = api_user();
    $q = db()->prepare('SELECT a.id, a.score, a.total_marks, a.submitted_at, t.title FROM test_attempts a JOIN tests t ON t.id = a.test_id WHERE a.user_id = ? AND a.submitted_at IS NOT NULL ORDER BY a.id DESC LIMIT 50');
    $q->execute([$u['id']]);
    api_out(['results' => array_map(fn($r) => ['attempt_id' => (int)$r['id'], 'title' => $r['title'], 'score' => api_f($r['score']), 'total' => api_f($r['total_marks']),
        'pct' => $r['total_marks'] > 0 ? (int)round(max(0, (float)$r['score']) / (float)$r['total_marks'] * 100) : 0, 'submitted_at' => $r['submitted_at']], $q->fetchAll())]);
}

function h_notifications(): void {
    $u = api_user();
    $q = db()->prepare('SELECT n.id, n.title, n.body, n.url, n.created_at, un.read_at FROM user_notifications un JOIN notifications n ON n.id = un.notification_id WHERE un.user_id = ? ORDER BY n.id DESC LIMIT 60');
    $q->execute([$u['id']]);
    api_out(['unread' => unread_count($u['id']), 'items' => array_map(fn($r) => ['id' => (int)$r['id'], 'title' => $r['title'], 'body' => $r['body'], 'url' => api_abs($r['url']),
        'created_at' => $r['created_at'], 'read' => $r['read_at'] !== null], $q->fetchAll())]);
}
function h_notifications_read(): void {
    api_post();
    $u = api_user(); $id = (int)(api_in()['id'] ?? 0);
    if ($id) db()->prepare('UPDATE user_notifications SET read_at = NOW() WHERE user_id = ? AND notification_id = ? AND read_at IS NULL')->execute([$u['id'], $id]);
    else db()->prepare('UPDATE user_notifications SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL')->execute([$u['id']]);
    api_out(['unread' => unread_count($u['id'])]);
}

function h_profile(): void {
    global $API_DID;
    $u = api_user(); $pdo = db();
    $devices = [];
    try { foreach (active_devices($u['id']) as $d) $devices[] = ['id' => (int)$d['id'], 'name' => device_name($d), 'last_seen' => $d['last_seen'], 'current' => $d['device_uid'] === $API_DID]; } catch (Throwable $e) {}
    $o = $pdo->prepare("SELECT o.order_no, o.total, o.status, o.created_at, o.paid_at, GROUP_CONCAT(oi.course_title SEPARATOR ', ') AS items
        FROM orders o LEFT JOIN order_items oi ON oi.order_id = o.id WHERE o.user_id = ? AND o.status = 'paid' GROUP BY o.id ORDER BY o.id DESC LIMIT 20");
    $o->execute([$u['id']]);
    $s = $pdo->prepare('SELECT (SELECT COUNT(*) FROM lecture_progress WHERE user_id = ?) l, (SELECT COUNT(*) FROM test_attempts WHERE user_id = ? AND submitted_at IS NOT NULL) t');
    $s->execute([$u['id'], $u['id']]); $stats = $s->fetch();
    api_out(['user' => api_user_public($u), 'devices' => $devices, 'device_limit' => sec_on('dev_limit_enabled') ? max(1, sec_int('dev_limit')) : null,
        'orders' => array_map(fn($r) => ['order_no' => $r['order_no'], 'total' => api_f($r['total']), 'items' => (string)$r['items'], 'paid_at' => $r['paid_at'] ?: $r['created_at']], $o->fetchAll()),
        'stats' => ['lectures_done' => (int)$stats['l'], 'tests_taken' => (int)$stats['t']]]);
}
function h_device_remove(): void {
    global $API_DID;
    api_post();
    $u = api_user(); $id = (int)(api_in()['id'] ?? 0);
    $st = db()->prepare('SELECT device_uid FROM user_devices WHERE id = ? AND user_id = ? AND revoked_at IS NULL'); $st->execute([$id, $u['id']]);
    $did = $st->fetchColumn();
    if (!$did) api_fail('not_found', 'Device not found.', 404);
    if ($did === $API_DID) api_fail('current', 'This is the phone you are using. Use Logout instead.');
    db()->prepare('UPDATE user_devices SET revoked_at = NOW() WHERE id = ? AND user_id = ?')->execute([$id, $u['id']]);
    db()->prepare('UPDATE app_tokens SET revoked_at = NOW() WHERE user_id = ? AND device_uid = ? AND revoked_at IS NULL')->execute([$u['id'], $did]);
    sec_log($u['id'], 'device_removed', 'Removed by the student (app)');
    api_out(['message' => 'Device removed. It has been logged out.']);
}

/* ---------------- shop ---------------- */
function api_course_row(array $c, array $owned, array $cart): array {
    $p = course_pricing($c);
    return ['id' => (int)$c['id'], 'title' => $c['title'], 'category' => (string)($c['category'] ?? ''), 'short_desc' => (string)($c['short_desc'] ?? ''),
        'thumbnail' => api_abs($c['thumbnail']), 'duration' => (string)($c['duration'] ?? ''), 'language' => (string)($c['language'] ?? ''),
        'mrp' => api_f($p['mrp']), 'price' => api_f($p['final']), 'off_pct' => (int)$p['off_pct'], 'offer' => $p['offer'] ? offer_label($p['offer']) : null,
        'featured' => (bool)$c['is_featured'], 'coming_soon' => (bool)$c['coming_soon'], 'launch_text' => (string)($c['launch_text'] ?? ''),
        'owned' => in_array((int)$c['id'], $owned, true), 'in_cart' => in_array((int)$c['id'], $cart, true),
        'validity' => function_exists('course_validity_text') ? course_validity_text($c) : ''];
}
function api_optional_user(): ?array {
    if (empty($_SERVER['HTTP_X_AUTH_TOKEN'])) return null;
    return api_user();
}
function h_courses(): void {
    $u = api_optional_user();
    $owned = $u ? owned_course_ids($u['id']) : []; $cart = $u ? cart_course_ids($u['id']) : [];
    $rows = db()->query('SELECT * FROM courses WHERE is_active = 1 ORDER BY is_featured DESC, sort_order, id')->fetchAll();
    api_out(['courses' => array_map(fn($c) => api_course_row($c, $owned, $cart), $rows), 'cart_count' => count($cart)]);
}
function h_course(): void {
    $u = api_optional_user();
    $st = db()->prepare('SELECT * FROM courses WHERE id = ? AND is_active = 1'); $st->execute([(int)(api_in()['id'] ?? 0)]);
    $c = $st->fetch();
    if (!$c) api_fail('not_found', 'Course not found.', 404);
    $row = api_course_row($c, $u ? owned_course_ids($u['id']) : [], $u ? cart_course_ids($u['id']) : []);
    $row['description'] = (string)($c['description'] ?? '');
    $row['features'] = array_values(array_filter(array_map('trim', preg_split('/\r?\n/', (string)($c['features'] ?? '')))));
    api_out(['course' => $row]);
}
function api_cart_out(int $uid, ?string $coupon): never {
    $s = cart_summary($uid, $coupon);
    api_out(['items' => array_map(fn($it) => ['course_id' => (int)$it['course']['id'], 'title' => $it['course']['title'], 'thumbnail' => api_abs($it['course']['thumbnail']),
            'mrp' => api_f($it['pricing']['mrp']), 'price' => api_f($it['final']), 'coupon_discount' => api_f($it['coupon_disc']), 'pay' => api_f($it['pay'])], $s['items']),
        'mrp_total' => api_f($s['mrp_total']), 'subtotal' => api_f($s['subtotal']), 'coupon' => $s['coupon']['coupon_code'] ?? null,
        'coupon_error' => (string)$s['coupon_error'], 'coupon_discount' => api_f($s['coupon_discount']), 'total' => api_f($s['total'])]);
}
function h_cart(): void { $u = api_user(); api_cart_out($u['id'], (string)(api_in()['coupon'] ?? '') ?: null); }
function h_cart_add(): void {
    api_post();
    $u = api_user(); $cid = (int)(api_in()['course_id'] ?? 0);
    $st = db()->prepare('SELECT id, title, coming_soon FROM courses WHERE id = ? AND is_active = 1'); $st->execute([$cid]);
    $c = $st->fetch();
    if (!$c) api_fail('not_found', 'This course is not available.', 404);
    if ((int)$c['coming_soon']) api_fail('coming_soon', '"' . $c['title'] . '" is coming soon.');
    if (in_array($cid, owned_course_ids($u['id']), true)) api_fail('owned', 'You are already enrolled in "' . $c['title'] . '".');
    db()->prepare('INSERT IGNORE INTO cart_items (user_id, course_id) VALUES (?, ?)')->execute([$u['id'], $cid]);
    api_cart_out($u['id'], (string)(api_in()['coupon'] ?? '') ?: null);
}
function h_cart_remove(): void {
    api_post();
    $u = api_user();
    db()->prepare('DELETE FROM cart_items WHERE user_id = ? AND course_id = ?')->execute([$u['id'], (int)(api_in()['course_id'] ?? 0)]);
    api_cart_out($u['id'], (string)(api_in()['coupon'] ?? '') ?: null);
}
function h_checkout(): void {
    api_post();
    $u = api_user(); $uid = $u['id']; $pdo = db();
    $sum = cart_summary($uid, (string)(api_in()['coupon'] ?? '') ?: null);
    if (!$sum['items']) api_fail('empty', 'Your cart is empty.');
    $orderNo = generate_order_no();
    $pdo->beginTransaction();
    try {
        $pdo->prepare('INSERT INTO orders (order_no, user_id, subtotal, discount, total, coupon_code, status) VALUES (?,?,?,?,?,?,?)')
            ->execute([$orderNo, $uid, $sum['subtotal'], $sum['coupon_discount'], $sum['total'], $sum['coupon']['coupon_code'] ?? null, 'created']);
        $orderId = (int)$pdo->lastInsertId();
        $ins = $pdo->prepare('INSERT INTO order_items (order_id, course_id, course_title, mrp, price_paid) VALUES (?,?,?,?,?)');
        foreach ($sum['items'] as $it) $ins->execute([$orderId, $it['course']['id'], $it['course']['title'], $it['pricing']['mrp'], $it['pay']]);
        $pdo->commit();
    } catch (Throwable $e) { if ($pdo->inTransaction()) $pdo->rollBack(); throw $e; }
    if ($sum['total'] <= 0) {
        fulfil_order($orderId, null, null);
        api_out(['free' => true, 'order_no' => $orderNo, 'message' => 'Enrolled! Your course is now in My batches.']);
    }
    $amountPaise = (int)round($sum['total'] * 100);
    try {
        $rzp = rzp_request('POST', 'orders', ['amount' => $amountPaise, 'currency' => 'INR', 'receipt' => $orderNo, 'notes' => ['order_no' => $orderNo, 'user_id' => (string)$uid, 'source' => 'android_app']]);
    } catch (Throwable $e) { pay_log('app create_order: ' . $e->getMessage()); api_fail('payment_unavailable', 'Could not start the payment. Please try again in a moment.', 502); }
    $pdo->prepare('UPDATE orders SET rzp_order_id = ? WHERE id = ?')->execute([$rzp['id'], $orderId]);
    api_out(['free' => false, 'order_no' => $orderNo, 'key' => RZP_KEY_ID, 'rzp_order_id' => $rzp['id'], 'amount' => $amountPaise, 'currency' => 'INR',
        'description' => 'Order ' . $orderNo, 'name' => $u['name'], 'email' => $u['email'], 'contact' => $u['phone']]);
}
function h_checkout_verify(): void {
    api_post();
    $u = api_user(); $in = api_in();
    $rOrder = (string)($in['razorpay_order_id'] ?? ''); $rPay = (string)($in['razorpay_payment_id'] ?? ''); $rSig = (string)($in['razorpay_signature'] ?? '');
    if ($rOrder === '' || $rPay === '' || $rSig === '') api_fail('invalid', 'Incomplete payment data.');
    $st = db()->prepare('SELECT id, order_no, user_id FROM orders WHERE rzp_order_id = ?'); $st->execute([$rOrder]);
    $o = $st->fetch();
    if (!$o || (int)$o['user_id'] !== $u['id']) api_fail('not_found', 'Order not found.', 404);
    $expected = hash_hmac('sha256', $rOrder . '|' . $rPay, RZP_KEY_SECRET);
    if (!hash_equals($expected, $rSig)) { pay_log('app verify: signature mismatch for ' . $rOrder); api_fail('signature', 'Payment could not be verified.', 400); }
    if (!fulfil_order((int)$o['id'], $rPay, $rSig)) api_fail('fulfil', 'Payment received but the order update failed. Our team will confirm shortly.', 500);
    api_out(['order_no' => $o['order_no'], 'message' => 'Payment successful! Your course is now in My batches.']);
}
/** Safety net: if the app was closed during payment, this confirms paid orders with Razorpay. */
function h_orders_sync(): void {
    api_post();
    $u = api_user();
    $n = 0; try { $n = reconcile_user_orders($u['id']); } catch (Throwable $e) { error_log('orders_sync: ' . $e->getMessage()); }
    api_out(['confirmed' => $n]);
}

/* ------------------------------ router ------------------------------ */
if (defined('PA_API_NO_DISPATCH')) return;
api_schema();
$routes = [
    'config' => 'h_config', 'login' => 'h_login', 'register' => 'h_register', 'resend' => 'h_resend', 'logout' => 'h_logout', 'push_token' => 'h_push_token',
    'dashboard' => 'h_dashboard', 'batch' => 'h_batch', 'lecture' => 'h_lecture', 'progress' => 'h_progress', 'notes' => 'h_notes', 'notes_pdf' => 'h_notes_pdf',
    'tests' => 'h_tests', 'test' => 'h_test', 'test_start' => 'h_test_start', 'test_submit' => 'h_test_submit', 'result' => 'h_result', 'results' => 'h_results',
    'notifications' => 'h_notifications', 'notifications_read' => 'h_notifications_read', 'profile' => 'h_profile', 'device_remove' => 'h_device_remove',
    'courses' => 'h_courses', 'course' => 'h_course', 'cart' => 'h_cart', 'cart_add' => 'h_cart_add', 'cart_remove' => 'h_cart_remove',
    'checkout' => 'h_checkout', 'checkout_verify' => 'h_checkout_verify', 'orders_sync' => 'h_orders_sync',
];
$a = (string)($_GET['a'] ?? '');
if (!isset($routes[$a])) api_fail('unknown', 'Unknown request.', 404);
($routes[$a])();
