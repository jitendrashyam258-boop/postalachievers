<?php
/* ===================== Course access expiry =====================
 * enrollments.expires_at  NULL = lifetime access, otherwise access ends at that date & time (IST).
 * courses.validity_days   default access length after purchase/enrolment (NULL = no limit)
 * courses.valid_until     fixed last date & time of access for everyone (NULL = none)
 * When both are set the earlier one wins. Admin can change any student's expiry in Admin → Access & Expiry.
 */
function enr_live_sql(string $a = 'e'): string { return " AND ($a.expires_at IS NULL OR $a.expires_at > NOW())"; }

/** Expiry for a new or renewed enrolment of this course, counted from $from (default now). */
function course_expiry_for(int $courseId, ?int $from = null): ?string {
    try {
        $st = db()->prepare('SELECT validity_days, valid_until FROM courses WHERE id = ?'); $st->execute([$courseId]);
        $c = $st->fetch();
    } catch (Throwable $e) { return null; }
    if (!$c) return null;
    $from = $from ?? time(); $cand = [];
    if ((int)($c['validity_days'] ?? 0) > 0) $cand[] = $from + (int)$c['validity_days'] * 86400;
    if (!empty($c['valid_until'])) $cand[] = strtotime((string)$c['valid_until']);
    return $cand ? date('Y-m-d H:i:s', min($cand)) : null;
}

function expiry_fmt(?string $dt): string { return $dt ? date('d M Y, h:i A', strtotime($dt)) : ''; }
function expiry_days_left(?string $dt): ?int { return $dt ? (int)ceil((strtotime($dt) - time()) / 86400) : null; }
function expiry_label(?string $dt): string {
    if (!$dt) return 'Lifetime access';
    return (strtotime($dt) > time() ? 'Access till ' : 'Access ended ') . expiry_fmt($dt);
}

/** "Access for 365 days", "Access till 31 Mar 2027", "Lifetime access" — shown on course pages. */
function course_validity_text(array $c): string {
    $d = (int)($c['validity_days'] ?? 0); $u = $c['valid_until'] ?? null;
    if ($d > 0 && $u) return "Access for $d days (until " . date('d M Y', strtotime($u)) . ' at the latest)';
    if ($d > 0) return $d % 365 === 0 ? 'Access for ' . ($d / 365) . ' year' . ($d > 365 ? 's' : '') : "Access for $d days";
    if ($u) return 'Access till ' . date('d M Y, h:i A', strtotime($u));
    return 'Lifetime access';
}

/** Courses whose access has ended (to show "Renew" cards). */
function user_expired_courses(int $uid): array {
    try {
        $st = db()->prepare('SELECT e.id AS enrollment_id, e.batch_id, e.expires_at, c.id AS course_id, c.title AS course_title, c.thumbnail, c.category, c.is_active
            FROM enrollments e JOIN courses c ON c.id = e.course_id
            WHERE e.user_id = ? AND e.expires_at IS NOT NULL AND e.expires_at <= NOW() ORDER BY e.expires_at DESC');
        $st->execute([$uid]);
        return $st->fetchAll();
    } catch (Throwable $e) { return []; }
}

/** Saves the two validity fields of the admin course form. */
function course_validity_save(PDO $pdo, int $id): void {
    if ($id <= 0 || !isset($_POST['validity_days'])) return;
    $d = (int)($_POST['validity_days'] ?? 0);
    $u = trim((string)($_POST['valid_until'] ?? ''));
    $ut = $u !== '' ? strtotime($u) : false;
    $pdo->prepare('UPDATE courses SET validity_days = ?, valid_until = ? WHERE id = ?')
        ->execute([$d > 0 ? $d : null, $ut ? date('Y-m-d H:i:s', $ut) : null, $id]);
}

/** Admin course form fields (validity). */
function course_validity_fields(array $e): string {
    $d = (int)($e['validity_days'] ?? 0); $u = $e['valid_until'] ?? null;
    $uv = $u ? date('Y-m-d\TH:i', strtotime($u)) : '';
    return '<div class="full" style="background:#eef4ff;border:1px solid #c9d8ff;border-radius:10px;padding:12px">'
        . '<b>⏳ Course access validity</b><div class="hint" style="margin:4px 0 10px">Leave both empty for lifetime access. If both are set, access ends at whichever comes first. '
        . 'This applies to new purchases and renewals. To change students who are already enrolled, use <a href="enrollments.php">Access &amp; Expiry</a>.</div>'
        . '<div class="row" style="gap:14px;flex-wrap:wrap"><div><label>Access days after purchase</label><input type="number" min="0" name="validity_days" value="' . ($d > 0 ? $d : '') . '" placeholder="e.g. 365"></div>'
        . '<div><label>Access ends on (date &amp; time)</label><input type="datetime-local" name="valid_until" value="' . htmlspecialchars($uv) . '"></div></div></div>';
}
