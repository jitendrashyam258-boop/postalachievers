<?php
/* Installs: course access expiry (DB + access checks + admin page + dashboard), legal pages, small site fixes.
 * Run from bash:  php ~/pa_dep/deploy_expiry.php   (files already copied by the bash step). Aborts on any mismatch. */
$root = getenv('HOME') . '/domains/postalachievers.in/public_html';
chdir($root);
$_SERVER['HTTP_HOST'] = 'postalachievers.in'; $_SERVER['REQUEST_METHOD'] = 'GET'; $_SERVER['REMOTE_ADDR'] = '127.0.0.1';
require 'includes/bootstrap.php';
$pdo = db();
$out = [];
function fail(string $m): never { fwrite(STDERR, "ABORT: $m\n"); exit(1); }

/* ---------- 1. database ---------- */
function has_col(PDO $pdo, string $t, string $c): bool {
    $q = $pdo->prepare('SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?');
    $q->execute([$t, $c]); return (bool)$q->fetchColumn();
}
if (!has_col($pdo, 'enrollments', 'expires_at')) { $pdo->exec('ALTER TABLE enrollments ADD COLUMN expires_at DATETIME NULL DEFAULT NULL AFTER enrolled_at, ADD INDEX idx_en_expires (expires_at)'); $out[] = 'db: enrollments.expires_at added'; }
if (!has_col($pdo, 'courses', 'validity_days')) { $pdo->exec('ALTER TABLE courses ADD COLUMN validity_days INT UNSIGNED NULL DEFAULT NULL'); $out[] = 'db: courses.validity_days added'; }
if (!has_col($pdo, 'courses', 'valid_until')) { $pdo->exec('ALTER TABLE courses ADD COLUMN valid_until DATETIME NULL DEFAULT NULL'); $out[] = 'db: courses.valid_until added'; }

/* ---------- 2. file patches (all checked before anything is written) ---------- */
$LIVE = ' AND (e.expires_at IS NULL OR e.expires_at > NOW())';
$files = [];
function src(array &$files, string $f): string { if (!isset($files[$f])) { $s = file_get_contents($f); if ($s === false) fail("cannot read $f"); $files[$f] = $s; } return $files[$f]; }
function rep(array &$files, string $f, string $old, string $new, int $want = 1): void {
    $s = src($files, $f);
    if (str_contains($s, $new) && $new !== '' && !str_contains($new, $old)) { return; }      // already applied
    $n = substr_count($s, $old);
    if ($n !== $want) fail("$f: expected $want x [" . substr($old, 0, 70) . "], found $n");
    $files[$f] = str_replace($old, $new, $s);
}
function prep(array &$files, string $f, string $re, string $to, int $want = 1, string $done = ''): void {
    $s = src($files, $f);
    if ($done !== '' && str_contains($s, $done)) return;
    $r = preg_replace($re, $to, $s, -1, $n);
    if ($n !== $want) fail("$f: expected $want regex matches for $re, found $n");
    $files[$f] = $r;
}

// access checks
rep($files, 'includes/app.php', 'SELECT e.id AS enrollment_id, e.batch_id, e.enrolled_at,', 'SELECT e.id AS enrollment_id, e.batch_id, e.enrolled_at, e.expires_at,');
rep($files, 'includes/app.php', 'WHERE e.user_id = ? ORDER BY e.id DESC', 'WHERE e.user_id = ?' . $LIVE . ' ORDER BY e.id DESC');
prep($files, 'includes/app.php', '/(JOIN enrollments e ON e\.batch_id = [a-z]+\.batch_id AND e\.user_id = \?|JOIN enrollments e ON e\.batch_id = b\.id AND e\.user_id = \?)(?! AND \(e\.expires_at)/', '$1' . $LIVE, 3, 'e.user_id = ? AND (e.expires_at IS NULL OR e.expires_at > NOW()) WHERE');
if (!str_contains(src($files, 'includes/app.php'), "require_once __DIR__ . '/expiry.php';")) $files['includes/app.php'] .= "\nrequire_once __DIR__ . '/expiry.php';\n";

// shop: expired courses can be bought again (renewal); new and renewed enrolments get the course's expiry
rep($files, 'includes/shop.php', "'SELECT course_id FROM enrollments WHERE user_id = ?'", "'SELECT course_id FROM enrollments WHERE user_id = ? AND (expires_at IS NULL OR expires_at > NOW())'");
rep($files, 'includes/shop.php', "'INSERT IGNORE INTO enrollments (user_id, course_id, order_id, batch_id) VALUES (?, ?, ?, ?)'",
    "'INSERT INTO enrollments (user_id, course_id, order_id, batch_id, expires_at) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE order_id = VALUES(order_id), batch_id = COALESCE(batch_id, VALUES(batch_id)), expires_at = VALUES(expires_at)'");
rep($files, 'includes/shop.php', "'INSERT IGNORE INTO enrollments (user_id, course_id, order_id) VALUES (?, ?, ?)'",
    "'INSERT INTO enrollments (user_id, course_id, order_id, expires_at) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE order_id = VALUES(order_id), expires_at = VALUES(expires_at)'");
rep($files, 'includes/shop.php', '$en->execute($args);', "\$args[] = function_exists('course_expiry_for') ? course_expiry_for((int)\$r['course_id']) : null; \$en->execute(\$args);");

// notes library (website)
rep($files, 'notes.php', 'WHERE e.user_id = ?', 'WHERE e.user_id = ?' . $LIVE);

// admin: nav, course validity fields, students link
prep($files, 'admin/_layout.php', "/('batches\\.php' => \\['Batches', '[^']*'\\],)/u", "\$1 'enrollments.php' => ['Access & Expiry', '⏳'],", 1, "'enrollments.php'");
rep($files, 'admin/courses.php', "flash_set('success', 'Course updated.');", "if (function_exists('course_validity_save')) course_validity_save(\$pdo, (int)\$id); flash_set('success', 'Course updated.');");
rep($files, 'admin/courses.php', "flash_set('success', 'Course added.');", "if (function_exists('course_validity_save')) course_validity_save(\$pdo, (int)\$pdo->lastInsertId()); flash_set('success', 'Course added.');");
rep($files, 'admin/courses.php', '<div class="full" style="background:#fff8e6;', "<?= function_exists('course_validity_fields') ? course_validity_fields(\$e) : '' ?>\n<div class=\"full\" style=\"background:#fff8e6;");
rep($files, 'admin/students.php', "<td><?= (int)\$r['courses'] ?></td>", "<td><a href=\"enrollments.php?u=<?= (int)\$r['id'] ?>\" title=\"Course access &amp; expiry\"><?= (int)\$r['courses'] ?> · access</a></td>");

// website course list: show the access period before purchase
prep($files, 'courses.php', "/(<\\?php if \\(\\\$c\\['language'\\]\\): \\?><span>.*?<\\?= h\\(\\\$c\\['language'\\]\\) \\?><\\/span><\\?php endif; \\?>)/u",
    "\$1<?php if (function_exists('course_validity_text')): ?><span>⏳ <?= h(course_validity_text(\$c)) ?></span><?php endif; ?>", 1, 'course_validity_text');

// student dashboard: access chip on each course card + expired courses with Renew
rep($files, 'dashboard.php', "<?php if (\$left !== null): ?><span class=\"pb-left\"><?= \$left ?> days left</span><?php endif; ?>",
    "<?php if (\$left !== null): ?><span class=\"pb-left\"><?= \$left ?> days left</span><?php endif; ?>"
    . "<?php if (!empty(\$b['expires_at'])): \$xd = expiry_days_left(\$b['expires_at']); ?><span class=\"pb-exp<?= \$xd <= 7 ? ' soon' : '' ?>\">⏳ Access till <?= h(expiry_fmt(\$b['expires_at'])) ?><?= \$xd <= 7 ? ' · ' . max(0, \$xd) . ' day' . (\$xd == 1 ? '' : 's') . ' left' : '' ?></span><?php endif; ?>");
rep($files, 'dashboard.php', '.pb-wait .pb-cover img{', ".pb-exp{align-self:flex-start;margin-top:8px;background:#EEF0FF;color:#3B2FC9;font-size:.74rem;font-weight:800;border-radius:99px;padding:4px 11px}.pb-exp.soon{background:#FFE4E5;color:#B8323A}.pb-gone .pb-cover img{filter:grayscale(.85)}.pb-gone p{color:#5E5B7A;font-size:.86rem;margin:8px 0 0}\n.pb-wait .pb-cover img{");
prep($files, 'dashboard.php', '/<\?php endforeach; \?>\n<\/div>\s*\n\s*<\?php if \(\$subjects\): \?>/', str_replace('$', '\\$', "<?php endforeach; ?>\n</div>\n<?php \$expiredC = function_exists('user_expired_courses') ? user_expired_courses(\$uid) : []; if (\$expiredC): ?>\n"
    . "<div class=\"dx-h\" style=\"margin-top:18px\"><h2>Expired courses</h2></div>\n<div class=\"pb-list\">\n"
    . "<?php foreach (\$expiredC as \$i => \$x): ?><article class=\"pb-card pb-gone dx-in\" style=\"--i:<?= 6 + \$i ?>\"><div class=\"pb-cover\"><?php if (\$x['thumbnail']): ?><img src=\"<?= h(\$x['thumbnail']) ?>\" alt=\"\" loading=\"lazy\"><?php endif; ?><span class=\"pb-chips\"><span class=\"pb-tag\"><?= h((string)(\$x['category'] ?: 'Course')) ?></span><span class=\"pb-st\" style=\"background:#B8323A\">Expired</span></span></div>"
    . "<div class=\"pb-body\"><h3 class=\"pb-h\"><?= h(\$x['course_title']) ?></h3><span class=\"pb-exp soon\">Access ended <?= h(expiry_fmt(\$x['expires_at'])) ?></span><p>Renew to unlock lectures, notes and tests again. Your progress is saved.</p>"
    . "<?php if ((int)\$x['is_active']): ?><div class=\"pb-actions\" style=\"grid-template-columns:1fr\"><a class=\"pb-btn pri\" href=\"courses.php\">Renew course</a></div><?php endif; ?></div></article><?php endforeach; ?>\n</div>\n<?php endif; ?>\n<?php if (\$subjects): ?>"), 1, 'user_expired_courses');

// site fixes: wrong domain spelling, footer email, dead link, legal links; About page head
rep($files, 'includes/header.html', "\$siteUrl = 'https://postalachivers.in';", "\$siteUrl = 'https://postalachievers.in';");
rep($files, 'includes/footer.html', '<a href="mailto:Support@postalachivers.in">Support@postalachivers.in</a>', '<a href="mailto:support@postalachievers.in">support@postalachievers.in</a>');
rep($files, 'includes/footer.html', '<li><a href="mocktest.php">Mocktest</a></li>', '<li><a href="mock_tests.php">Mock tests</a></li>');
rep($files, 'includes/footer.html', '<li><a href="login.php">Student Login</a></li>', '<li><a href="login.php">Student Login</a></li>' . "\n" . '<li><a href="privacy.php">Privacy Policy</a></li>' . "\n" . '<li><a href="terms.php">Terms &amp; Conditions</a></li>');
prep($files, 'about.php', "/<body>\\s*<\\?php include __DIR__ \\. '\\/includes\\/header\\.html'; \\?>[ \\t]*\\r?\\n/", "<body>\n");
rep($files, 'about.php', "<?php include __DIR__ . '/includes/head.php'; ?>", "<?php include __DIR__ . '/includes/header.html'; ?>");

/* ---------- 3. write ---------- */
foreach ($files as $f => $s) {
    if ($s === file_get_contents($f)) continue;
    if (file_put_contents($f . '.tmp_exp', $s) === false || !rename($f . '.tmp_exp', $f)) fail("write $f");
    $out[] = "patched $f";
}
echo implode("\n", $out), "\nDONE\n";
