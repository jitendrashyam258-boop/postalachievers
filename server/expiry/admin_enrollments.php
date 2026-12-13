<?php
/* Admin → Access & Expiry: see and change every student's course access end date & time. */
require __DIR__ . '/_layout.php';
admin_require();
$pdo = db();

function enr_dt(?string $s): ?string { $s = trim((string)$s); if ($s === '') return null; $t = strtotime($s); return $t ? date('Y-m-d H:i:s', $t) : null; }

if (admin_post_guard()) {
    $a = (string)($_POST['a'] ?? '');
    $back = (string)($_POST['back'] ?? 'enrollments.php');
    if (!preg_match('#^enrollments\.php(\?[A-Za-z0-9_=&%.\-+@]*)?$#', $back)) $back = 'enrollments.php';
    try {
        if ($a === 'set') {                       // one student: exact date & time, quick extend, lifetime or end now
            $id = (int)($_POST['id'] ?? 0);
            $st = $pdo->prepare('SELECT expires_at FROM enrollments WHERE id = ?'); $st->execute([$id]);
            $cur = $st->fetchColumn();
            if ($cur === false) throw new RuntimeException('Enrolment not found.');
            $mode = (string)($_POST['mode'] ?? 'date');
            if ($mode === 'lifetime') $new = null;
            elseif ($mode === 'now') $new = date('Y-m-d H:i:s');
            elseif (preg_match('/^\+(\d{1,4})$/', $mode, $m)) {
                $base = ($cur && strtotime($cur) > time()) ? strtotime($cur) : time();   // extend from current end, or from now if already ended
                $new = date('Y-m-d H:i:s', $base + (int)$m[1] * 86400);
            } else {
                $new = enr_dt($_POST['expires_at'] ?? '');
                if ($new === null) throw new RuntimeException('Pick a date and time, or use Lifetime.');
            }
            $pdo->prepare('UPDATE enrollments SET expires_at = ? WHERE id = ?')->execute([$new, $id]);
            flash_set('success', $new ? 'Access now ends on ' . expiry_fmt($new) . '.' : 'Access set to lifetime.');
        } elseif ($a === 'bulk') {                // all students of a course (optionally one batch)
            $cid = (int)($_POST['course_id'] ?? 0); $bid = (int)($_POST['batch_id'] ?? 0);
            if (!$cid) throw new RuntimeException('Choose a course.');
            $where = 'course_id = ?' . ($bid ? ' AND batch_id = ?' : ''); $args = $bid ? [$cid, $bid] : [$cid];
            $how = (string)($_POST['how'] ?? '');
            if ($how === 'date') {
                $new = enr_dt($_POST['expires_at'] ?? ''); if (!$new) throw new RuntimeException('Pick a date and time.');
                $q = $pdo->prepare("UPDATE enrollments SET expires_at = ? WHERE $where"); $q->execute([$new, ...$args]);
            } elseif ($how === 'extend') {
                $days = max(1, min(3650, (int)($_POST['days'] ?? 0)));
                $q = $pdo->prepare("UPDATE enrollments SET expires_at = DATE_ADD(IF(expires_at IS NULL OR expires_at < NOW(), NOW(), expires_at), INTERVAL ? DAY)
                    WHERE $where" . (empty($_POST['incl_lifetime']) ? ' AND expires_at IS NOT NULL' : ''));
                $q->execute([$days, ...$args]);
            } elseif ($how === 'lifetime') {
                $q = $pdo->prepare("UPDATE enrollments SET expires_at = NULL WHERE $where"); $q->execute($args);
            } elseif ($how === 'default') {      // apply the course's validity setting, counted from each student's enrolment date
                $c = $pdo->prepare('SELECT validity_days, valid_until FROM courses WHERE id = ?'); $c->execute([$cid]); $c = $c->fetch();
                $n = 0; $rows = $pdo->prepare("SELECT id, enrolled_at FROM enrollments WHERE $where"); $rows->execute($args);
                $up = $pdo->prepare('UPDATE enrollments SET expires_at = ? WHERE id = ?');
                foreach ($rows->fetchAll() as $r) { $up->execute([course_expiry_for($cid, strtotime($r['enrolled_at'])), $r['id']]); $n++; }
                $q = null; flash_set('success', "Course validity applied to $n students.");
            } else throw new RuntimeException('Choose what to do.');
            if ($q) flash_set('success', $q->rowCount() . ' enrolments updated.');
        } elseif ($a === 'grant') {               // give a student access by hand (free / offline payment)
            $email = trim((string)($_POST['email'] ?? '')); $cid = (int)($_POST['course_id'] ?? 0);
            $u = $pdo->prepare('SELECT id FROM users WHERE email = ?'); $u->execute([$email]); $uid = (int)$u->fetchColumn();
            if (!$uid) throw new RuntimeException('No student with that email.');
            if (!$cid) throw new RuntimeException('Choose a course.');
            $exp = !empty($_POST['use_default']) ? course_expiry_for($cid) : enr_dt($_POST['expires_at'] ?? '');
            $bid = (int)($_POST['batch_id'] ?? 0) ?: (function_exists('assign_batch') ? assign_batch($cid) : null);
            $pdo->prepare('INSERT INTO enrollments (user_id, course_id, batch_id, expires_at) VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE batch_id = COALESCE(VALUES(batch_id), batch_id), expires_at = VALUES(expires_at)')->execute([$uid, $cid, $bid ?: null, $exp]);
            flash_set('success', 'Access granted' . ($exp ? ' till ' . expiry_fmt($exp) : ' (lifetime)') . '.');
        } elseif ($a === 'remove') {
            $pdo->prepare('DELETE FROM enrollments WHERE id = ?')->execute([(int)($_POST['id'] ?? 0)]);
            flash_set('success', 'Enrolment removed. The student no longer has this course.');
        }
    } catch (Throwable $e) { flash_set('error', $e->getMessage()); }
    redirect($back);
}

$courses = $pdo->query('SELECT id, title, validity_days, valid_until FROM courses ORDER BY title')->fetchAll();
$batches = $pdo->query('SELECT b.id, b.name, b.course_id FROM batches b ORDER BY b.id DESC')->fetchAll();
$f = ['q' => trim((string)($_GET['q'] ?? '')), 'course' => (int)($_GET['course'] ?? 0), 'st' => (string)($_GET['st'] ?? ''), 'u' => (int)($_GET['u'] ?? 0)];
$sql = 'SELECT e.id, e.enrolled_at, e.expires_at, e.batch_id, u.id AS uid, u.name, u.email, u.phone, c.id AS cid, c.title AS course, b.name AS batch
    FROM enrollments e JOIN users u ON u.id = e.user_id JOIN courses c ON c.id = e.course_id LEFT JOIN batches b ON b.id = e.batch_id WHERE 1';
$args = [];
if ($f['q'] !== '') { $sql .= ' AND (u.name LIKE ? OR u.email LIKE ? OR u.phone LIKE ?)'; $l = '%' . $f['q'] . '%'; array_push($args, $l, $l, $l); }
if ($f['course']) { $sql .= ' AND e.course_id = ?'; $args[] = $f['course']; }
if ($f['u']) { $sql .= ' AND e.user_id = ?'; $args[] = $f['u']; }
if ($f['st'] === 'active') $sql .= ' AND (e.expires_at IS NULL OR e.expires_at > NOW())';
elseif ($f['st'] === 'soon') $sql .= ' AND e.expires_at > NOW() AND e.expires_at <= NOW() + INTERVAL 7 DAY';
elseif ($f['st'] === 'expired') $sql .= ' AND e.expires_at <= NOW()';
elseif ($f['st'] === 'lifetime') $sql .= ' AND e.expires_at IS NULL';
$sql .= ' ORDER BY (e.expires_at IS NULL), e.expires_at ASC, e.id DESC LIMIT 500';
$st = $pdo->prepare($sql); $st->execute($args); $rows = $st->fetchAll();
$cnt = $pdo->query('SELECT SUM(expires_at IS NULL) lt, SUM(expires_at > NOW()) act, SUM(expires_at > NOW() AND expires_at <= NOW() + INTERVAL 7 DAY) soon, SUM(expires_at <= NOW()) gone FROM enrollments')->fetch();
$token = csrf_token();
$back = 'enrollments.php' . ($_SERVER['QUERY_STRING'] ?? '' ? '?' . $_SERVER['QUERY_STRING'] : '');
admin_header('Access & Expiry', 'enrollments.php');
?>
<style>
.ex-st{display:flex;gap:10px;flex-wrap:wrap;margin-bottom:14px}.ex-st a{flex:1;min-width:140px;text-decoration:none;color:inherit;background:#fff;border-radius:14px;padding:12px 14px;border:1px solid #e6e4f7}
.ex-st b{display:block;font-size:1.5rem}.ex-st a.on{border-color:#3B2FC9;box-shadow:0 0 0 2px rgba(59,47,201,.15)}
.ex-f{display:flex;gap:6px;align-items:center;flex-wrap:wrap}.ex-f input[type=datetime-local]{max-width:215px;padding:6px 8px}
.ex-q{border:1px solid #e6e4f7;background:#f6f5fe;border-radius:8px;padding:5px 9px;font-weight:700;cursor:pointer;font-size:.8rem}
.ex-q:hover{background:#ebe9fd}.ex-q.red{background:#ffecec;border-color:#ffd0d0;color:#b8323a}
.ex-b{font-size:.78rem;font-weight:800;border-radius:99px;padding:3px 10px;white-space:nowrap}.ex-b.lt{background:#e8f7f4;color:#0b6e64}.ex-b.ok{background:#eef0ff;color:#3B2FC9}.ex-b.soon{background:#fff3d6;color:#8a5a00}.ex-b.gone{background:#ffe4e5;color:#b8323a}
details.ex-box{background:#fff;border-radius:14px;padding:12px 16px;margin-bottom:12px;border:1px solid #e6e4f7}details.ex-box summary{font-weight:800;cursor:pointer}
</style>
<h1>Access &amp; Expiry</h1>
<p class="sub">Set when each student's course access ends, down to the minute. Lifetime = no end date. Expired students keep their progress and can renew from the course page.</p>
<div class="ex-st">
  <a href="enrollments.php?st=active" class="<?= $f['st'] === 'active' ? 'on' : '' ?>"><b><?= (int)$cnt['act'] + (int)$cnt['lt'] ?></b>Active</a>
  <a href="enrollments.php?st=soon" class="<?= $f['st'] === 'soon' ? 'on' : '' ?>"><b style="color:#8a5a00"><?= (int)$cnt['soon'] ?></b>Ending in 7 days</a>
  <a href="enrollments.php?st=expired" class="<?= $f['st'] === 'expired' ? 'on' : '' ?>"><b style="color:#b8323a"><?= (int)$cnt['gone'] ?></b>Expired</a>
  <a href="enrollments.php?st=lifetime" class="<?= $f['st'] === 'lifetime' ? 'on' : '' ?>"><b style="color:#0b6e64"><?= (int)$cnt['lt'] ?></b>Lifetime</a>
</div>

<details class="ex-box"><summary>Change expiry for a whole course or batch</summary>
<form method="post" class="ex-f" style="margin-top:10px"><input type="hidden" name="csrf" value="<?= h($token) ?>"><input type="hidden" name="a" value="bulk"><input type="hidden" name="back" value="<?= h($back) ?>">
<select name="course_id" required><option value="">Course…</option><?php foreach ($courses as $c): ?><option value="<?= (int)$c['id'] ?>"><?= h($c['title']) ?></option><?php endforeach; ?></select>
<select name="batch_id"><option value="0">All batches</option><?php foreach ($batches as $b): ?><option value="<?= (int)$b['id'] ?>"><?= h($b['name']) ?></option><?php endforeach; ?></select>
<select name="how" id="exHow"><option value="date">Set end date &amp; time</option><option value="extend">Extend by days</option><option value="default">Apply course validity (from each enrolment date)</option><option value="lifetime">Make lifetime</option></select>
<input type="datetime-local" name="expires_at" id="exDate"><input type="number" name="days" min="1" max="3650" placeholder="Days" id="exDays" style="max-width:90px;display:none">
<label id="exLt" style="display:none;margin:0"><input type="checkbox" name="incl_lifetime" value="1"> also lifetime students</label>
<button class="btn" onclick="return confirm('Change access for all selected students?')">Apply</button></form>
</details>

<details class="ex-box"><summary>Give a student access by hand</summary>
<form method="post" class="ex-f" style="margin-top:10px"><input type="hidden" name="csrf" value="<?= h($token) ?>"><input type="hidden" name="a" value="grant"><input type="hidden" name="back" value="<?= h($back) ?>">
<input type="email" name="email" placeholder="Student email" required style="max-width:240px">
<select name="course_id" required><option value="">Course…</option><?php foreach ($courses as $c): ?><option value="<?= (int)$c['id'] ?>"><?= h($c['title']) ?> (<?= h(course_validity_text($c)) ?>)</option><?php endforeach; ?></select>
<select name="batch_id"><option value="0">Batch: automatic</option><?php foreach ($batches as $b): ?><option value="<?= (int)$b['id'] ?>"><?= h($b['name']) ?></option><?php endforeach; ?></select>
<label style="margin:0"><input type="checkbox" name="use_default" value="1" checked> use course validity</label> or ends on <input type="datetime-local" name="expires_at">
<button class="btn">Give access</button></form>
<div class="hint">Leave "use course validity" unticked and the date empty for lifetime access.</div>
</details>

<div class="card"><form method="get" class="row" style="flex-wrap:wrap;gap:8px">
<input type="text" name="q" value="<?= h($f['q']) ?>" placeholder="Search name, email or phone" style="max-width:260px">
<select name="course"><option value="0">All courses</option><?php foreach ($courses as $c): ?><option value="<?= (int)$c['id'] ?>" <?= $f['course'] === (int)$c['id'] ? 'selected' : '' ?>><?= h($c['title']) ?></option><?php endforeach; ?></select>
<select name="st"><?php foreach (['' => 'Any status', 'active' => 'Active', 'soon' => 'Ending in 7 days', 'expired' => 'Expired', 'lifetime' => 'Lifetime'] as $k => $v): ?><option value="<?= $k ?>" <?= $f['st'] === $k ? 'selected' : '' ?>><?= $v ?></option><?php endforeach; ?></select>
<button class="btn dark">Filter</button><?php if ($f['q'] || $f['course'] || $f['st'] || $f['u']): ?><a class="btn line" href="enrollments.php">Clear</a><?php endif; ?></form></div>

<div class="card"><div class="tw"><table>
<tr><th>Student</th><th>Course / batch</th><th>Enrolled</th><th>Access</th><th>Change expiry (date &amp; time)</th></tr>
<?php foreach ($rows as $r): $ex = $r['expires_at']; $dl = expiry_days_left($ex);
  $cls = !$ex ? 'lt' : ($dl <= 0 && strtotime($ex) <= time() ? 'gone' : ($dl <= 7 ? 'soon' : 'ok')); ?>
<tr>
<td><b><?= h($r['name']) ?></b><div class="hint"><?= h($r['email']) ?><?= $r['phone'] ? ' · ' . h($r['phone']) : '' ?></div></td>
<td><?= h($r['course']) ?><div class="hint"><?= $r['batch'] ? h($r['batch']) : 'No batch yet' ?></div></td>
<td class="hint"><?= h(date('d M Y', strtotime($r['enrolled_at']))) ?></td>
<td><span class="ex-b <?= $cls ?>"><?= !$ex ? 'Lifetime' : ($cls === 'gone' ? 'Expired' : ($dl <= 1 ? 'Ends today' : $dl . ' days left')) ?></span><div class="hint"><?= $ex ? h(expiry_fmt($ex)) : '' ?></div></td>
<td><form method="post" class="ex-f"><input type="hidden" name="csrf" value="<?= h($token) ?>"><input type="hidden" name="a" value="set"><input type="hidden" name="id" value="<?= (int)$r['id'] ?>"><input type="hidden" name="back" value="<?= h($back) ?>">
<input type="datetime-local" name="expires_at" value="<?= $ex ? h(date('Y-m-d\TH:i', strtotime($ex))) : '' ?>"><button class="ex-q" name="mode" value="date">Save</button>
<button class="ex-q" name="mode" value="+30">+30d</button><button class="ex-q" name="mode" value="+90">+90d</button><button class="ex-q" name="mode" value="+365">+1y</button>
<button class="ex-q" name="mode" value="lifetime">Lifetime</button><button class="ex-q red" name="mode" value="now" onclick="return confirm('End access now?')">End now</button>
</form></td>
</tr>
<?php endforeach; ?>
<?php if (!$rows): ?><tr><td colspan="5" class="hint">No enrolments match.</td></tr><?php endif; ?>
</table></div><div class="hint" style="margin-top:8px">Times are India time (IST). Showing up to 500 rows; use the filters to narrow down.</div></div>
<script>(function(){var h=document.getElementById('exHow');function f(){var v=h.value;document.getElementById('exDate').style.display=v==='date'?'':'none';document.getElementById('exDays').style.display=v==='extend'?'':'none';document.getElementById('exLt').style.display=v==='extend'?'':'none';}h.onchange=f;f();})();</script>
<?php admin_footer();
