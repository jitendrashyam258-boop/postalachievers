<?php
// Installs the app API. Run from the home folder.
chdir(getenv('HOME') . '/domains/postalachievers.in/public_html');
$src = getenv('HOME') . '/pa_api_src';
@mkdir('api', 0755);
@mkdir('storage/fcm', 0750, true);
foreach (['api/v1.php', 'api/.htaccess', 'includes/fcm.php'] as $f) {
    if (!copy("$src/$f", $f)) exit("FAIL copy $f\n");
    echo "copied $f\n";
}
// hook FCM into notify_users() and load fcm.php
$f = 'includes/app.php'; $s = file_get_contents($f);
copy($f, getenv('HOME') . '/app.php.before_api.bak');
$anchor = "\$pdo->prepare('UPDATE notifications SET recipients = ?, pushed = ? WHERE id = ?')->execute([\$res['recipients'], \$res['sent'], \$notifId]);";
if (strpos($s, 'fcm_send_users') === false) {
    if (substr_count($s, $anchor) !== 1) exit("FAIL anchor count=" . substr_count($s, $anchor) . "\n");
    $hook = "    if (\$push && function_exists('fcm_send_users')) { try { \$fr = fcm_send_users(\$notifId, \$userIds); \$res['devices'] += \$fr['devices']; \$res['sent'] += \$fr['sent']; \$res['failed'] += \$fr['failed']; } catch (Throwable \$e) { error_log('fcm: ' . \$e->getMessage()); } }\n";
    $s = str_replace($anchor, $hook . $anchor, $s);
    $s = rtrim($s) . "\n\nrequire_once __DIR__ . '/fcm.php';\n";
    file_put_contents($f, $s);
    echo "hooked app.php\n";
} else echo "app.php already hooked\n";
